package com.supermariohackathon.participant.submissions.application;

import com.supermariohackathon.config.StorageProperties;
import com.supermariohackathon.entity.FileRole;
import com.supermariohackathon.entity.ImplementationKind;
import com.supermariohackathon.entity.LinkType;
import com.supermariohackathon.entity.PhaseCode;
import com.supermariohackathon.entity.Submission;
import com.supermariohackathon.entity.SubmissionFile;
import com.supermariohackathon.entity.SubmissionLink;
import com.supermariohackathon.entity.SubmissionReview;
import com.supermariohackathon.entity.SubmissionStatus;
import com.supermariohackathon.entity.Team;
import com.supermariohackathon.entity.TeamPhaseAccess;
import com.supermariohackathon.exception.ApiException;
import com.supermariohackathon.participant.submissions.api.ParticipantSubmissionResponse;
import com.supermariohackathon.participant.submissions.api.SubmissionFileSummary;
import com.supermariohackathon.participant.submissions.api.SubmissionLinkSummary;
import com.supermariohackathon.participant.submissions.api.SubmissionReviewSummary;
import com.supermariohackathon.repository.SubmissionFileRepository;
import com.supermariohackathon.repository.SubmissionLinkRepository;
import com.supermariohackathon.repository.SubmissionRepository;
import com.supermariohackathon.repository.SubmissionReviewRepository;
import com.supermariohackathon.repository.TeamPhaseAccessRepository;
import com.supermariohackathon.repository.TeamRepository;
import com.supermariohackathon.security.ParticipantPrincipal;
import com.supermariohackathon.storage.FileStorage;
import com.supermariohackathon.storage.StorageException;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class ParticipantSubmissionService {

    private static final long DEFAULT_MAX_FILE_SIZE_BYTES = 20L * 1024 * 1024;
    private static final int MAX_URL_LENGTH = 2048;

    private final TeamRepository teamRepository;
    private final TeamPhaseAccessRepository teamPhaseAccessRepository;
    private final SubmissionRepository submissionRepository;
    private final SubmissionFileRepository submissionFileRepository;
    private final SubmissionLinkRepository submissionLinkRepository;
    private final SubmissionReviewRepository submissionReviewRepository;
    private final FileStorage fileStorage;
    private final StorageProperties storageProperties;
    private final ObjectMapper objectMapper;

    public ParticipantSubmissionService(
            TeamRepository teamRepository,
            TeamPhaseAccessRepository teamPhaseAccessRepository,
            SubmissionRepository submissionRepository,
            SubmissionFileRepository submissionFileRepository,
            SubmissionLinkRepository submissionLinkRepository,
            SubmissionReviewRepository submissionReviewRepository,
            FileStorage fileStorage,
            StorageProperties storageProperties,
            ObjectMapper objectMapper) {
        this.teamRepository = teamRepository;
        this.teamPhaseAccessRepository = teamPhaseAccessRepository;
        this.submissionRepository = submissionRepository;
        this.submissionFileRepository = submissionFileRepository;
        this.submissionLinkRepository = submissionLinkRepository;
        this.submissionReviewRepository = submissionReviewRepository;
        this.fileStorage = fileStorage;
        this.storageProperties = storageProperties;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public ParticipantSubmissionResponse submit(
            ParticipantPrincipal principal, String rawPhaseCode, MultipartFile file, String linksJson) {
        PhaseCode phase = parseControllablePhase(rawPhaseCode);
        Team team = teamRepository.findByIdForUpdate(principal.teamId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TEAM_NOT_FOUND", "Team not found"));
        boolean unlocked = teamPhaseAccessRepository
                .findByTeamIdAndPhaseCode(team.getId(), phase.name())
                .map(TeamPhaseAccess::isUnlocked)
                .orElse(false);
        if (!unlocked) {
            throw new ApiException(HttpStatus.FORBIDDEN, "PHASE_LOCKED", "This phase is locked for your team");
        }

        Optional<Submission> latest = submissionRepository
                .findFirstByTeamIdAndPhaseCodeOrderByVersionNumberDesc(team.getId(), phase.name());
        if (latest.isPresent() && !resubmissionAllowed(latest.get())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RESUBMISSION_NOT_ALLOWED",
                    "A new version is only allowed after a rejection that permits resubmission");
        }

        ValidatedFile validated = validateFile(file);
        List<ParsedLink> links = phase == PhaseCode.IDEATE_BUILD ? parseLinks(linksJson) : List.of();

        int version = latest.map(submission -> submission.getVersionNumber() + 1).orElse(1);
        Submission submission = new Submission(team.getId(), phase, version, principal.sessionId());
        try {
            submissionRepository.saveAndFlush(submission);
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RESUBMISSION_NOT_ALLOWED",
                    "A new version is only allowed after a rejection that permits resubmission");
        }

        FileRole fileRole = fileRole(phase);
        String bucket = storageProperties.bucket();
        String storageKey = "teams/" + team.getId() + "/" + phase.name() + "/" + submission.getId()
                + "/" + fileRole.name() + "-" + UUID.randomUUID() + ".pdf";
        SubmissionFile submissionFile = new SubmissionFile(
                submission.getId(),
                fileRole,
                bucket,
                storageKey,
                validated.filename(),
                MediaType.APPLICATION_PDF_VALUE,
                validated.bytes().length,
                validated.sha256());
        submissionFileRepository.saveAndFlush(submissionFile);

        List<SubmissionLink> linkRows = links.stream()
                .map(link -> new SubmissionLink(submission.getId(), link.linkType(), link.kind(), link.url()))
                .toList();
        submissionLinkRepository.saveAllAndFlush(linkRows);

        try {
            fileStorage.store(bucket, storageKey, validated.bytes(), MediaType.APPLICATION_PDF_VALUE);
        } catch (StorageException exception) {
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "STORAGE_ERROR",
                    "File storage failed; the submission was not saved");
        }

        return toResponse(submission, List.of(submissionFile), linkRows, null);
    }

    @Transactional(readOnly = true)
    public List<ParticipantSubmissionResponse> list(UUID teamId, String rawPhaseCode) {
        PhaseCode phase = parseControllablePhase(rawPhaseCode);
        List<Submission> submissions =
                submissionRepository.findByTeamIdAndPhaseCodeOrderByVersionNumberDesc(teamId, phase.name());
        if (submissions.isEmpty()) {
            return List.of();
        }
        List<UUID> submissionIds = submissions.stream().map(Submission::getId).toList();
        Map<UUID, List<SubmissionFile>> filesBySubmission = submissionFileRepository
                .findBySubmissionIdIn(submissionIds).stream()
                .collect(Collectors.groupingBy(SubmissionFile::getSubmissionId));
        Map<UUID, List<SubmissionLink>> linksBySubmission = submissionLinkRepository
                .findBySubmissionIdIn(submissionIds).stream()
                .collect(Collectors.groupingBy(SubmissionLink::getSubmissionId));
        Map<UUID, SubmissionReview> reviewsBySubmission = submissionReviewRepository
                .findBySubmissionIdIn(submissionIds).stream()
                .collect(Collectors.toMap(SubmissionReview::getSubmissionId, Function.identity()));
        return submissions.stream()
                .map(submission -> toResponse(
                        submission,
                        filesBySubmission.getOrDefault(submission.getId(), List.of()),
                        linksBySubmission.getOrDefault(submission.getId(), List.of()),
                        reviewsBySubmission.get(submission.getId())))
                .toList();
    }

    private boolean resubmissionAllowed(Submission latest) {
        return latest.getStatus() == SubmissionStatus.REJECTED
                && submissionReviewRepository.findBySubmissionId(latest.getId())
                        .map(SubmissionReview::isResubmissionAllowed)
                        .orElse(false);
    }

    private ValidatedFile validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FILE_INVALID", "A non-empty PDF file is required");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FILE_INVALID", "Unable to read the uploaded file");
        }
        long maxBytes = storageProperties.maxFileSize() == null
                ? DEFAULT_MAX_FILE_SIZE_BYTES
                : storageProperties.maxFileSize().toBytes();
        if (bytes.length > maxBytes) {
            throw new ApiException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "FILE_TOO_LARGE",
                    "File exceeds the maximum allowed size of " + maxBytes + " bytes");
        }
        String filename = sanitizeFilename(file.getOriginalFilename());
        if (!filename.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FILE_INVALID", "Only PDF files are accepted");
        }
        String contentType = file.getContentType();
        String normalizedContentType = contentType == null ? "" : contentType.split(";")[0].trim();
        if (!MediaType.APPLICATION_PDF_VALUE.equalsIgnoreCase(normalizedContentType)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "FILE_INVALID", "Declared content type must be application/pdf");
        }
        if (bytes.length < 5 || !"%PDF-".equals(new String(bytes, 0, 5, StandardCharsets.US_ASCII))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FILE_INVALID", "File content is not a PDF");
        }
        return new ValidatedFile(bytes, filename, sha256(bytes));
    }

    private List<ParsedLink> parseLinks(String linksJson) {
        if (linksJson == null || linksJson.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "LINKS_INVALID", "The links part is required for IDEATE_BUILD");
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(linksJson);
        } catch (RuntimeException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "LINKS_INVALID", "links must be a valid JSON object");
        }
        if (root == null || !root.isObject()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "LINKS_INVALID", "links must be a JSON object");
        }
        Map<String, JsonNode> fields = objectMapper.convertValue(root, new TypeReference<Map<String, JsonNode>>() { });

        List<Map<String, String>> errors = new ArrayList<>();
        for (String field : fields.keySet()) {
            if (!isKnownLinkType(field)) {
                errors.add(Map.of("field", field, "message", "Unknown link type"));
            }
        }
        List<ParsedLink> links = new ArrayList<>();
        for (LinkType linkType : LinkType.values()) {
            JsonNode node = fields.get(linkType.name());
            if (node == null || node.isNull()) {
                errors.add(Map.of("field", linkType.name(), "message", "Link is required"));
                continue;
            }
            if (linkType == LinkType.IMPLEMENTATION) {
                if (!node.isObject()) {
                    errors.add(Map.of(
                            "field", linkType.name(), "message", "Must be an object with kind and url"));
                    continue;
                }
                JsonNode kindNode = node.get("kind");
                JsonNode urlNode = node.get("url");
                ImplementationKind kind = null;
                if (kindNode != null && kindNode.isTextual()) {
                    try {
                        kind = ImplementationKind.valueOf(kindNode.stringValue().trim().toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException exception) {
                        kind = null;
                    }
                }
                if (kind == null) {
                    errors.add(Map.of(
                            "field", linkType.name() + ".kind", "message", "kind must be GITHUB or VIDEO"));
                }
                String url = urlNode != null && urlNode.isTextual() ? urlNode.stringValue().trim() : null;
                if (!isValidHttpUrl(url)) {
                    errors.add(Map.of(
                            "field", linkType.name() + ".url", "message", "Must be a valid http/https URL"));
                }
                if (kind != null && isValidHttpUrl(url)) {
                    links.add(new ParsedLink(linkType, kind, url));
                }
            } else {
                String url = node.isTextual() ? node.stringValue().trim() : null;
                if (!isValidHttpUrl(url)) {
                    errors.add(Map.of("field", linkType.name(), "message", "Must be a valid http/https URL"));
                    continue;
                }
                links.add(new ParsedLink(linkType, null, url));
            }
        }
        if (!errors.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "LINKS_INVALID",
                    "Submission links validation failed",
                    Map.of("errors", errors));
        }
        return links;
    }

    private boolean isKnownLinkType(String field) {
        for (LinkType linkType : LinkType.values()) {
            if (linkType.name().equals(field)) {
                return true;
            }
        }
        return false;
    }

    private boolean isValidHttpUrl(String url) {
        if (url == null || url.isBlank() || url.length() > MAX_URL_LENGTH) {
            return false;
        }
        try {
            URI uri = new URI(url);
            String scheme = uri.getScheme();
            return ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    && uri.getHost() != null;
        } catch (URISyntaxException exception) {
            return false;
        }
    }

    private String sanitizeFilename(String originalFilename) {
        String name = originalFilename == null ? "" : originalFilename.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.trim();
        if (name.isEmpty()) {
            name = "submission.pdf";
        }
        if (name.length() > 255) {
            name = name.substring(name.length() - 255);
        }
        return name;
    }

    private String sha256(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private FileRole fileRole(PhaseCode phase) {
        return switch (phase) {
            case PROBLEM -> FileRole.PROBLEM_PDF;
            case IDEATE_BUILD -> FileRole.IDEATION_PDF;
            case PITCH -> FileRole.PITCH_DECK;
        };
    }

    private PhaseCode parseControllablePhase(String rawPhaseCode) {
        if (rawPhaseCode == null || rawPhaseCode.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PHASE", "Unknown phase");
        }
        String normalized = rawPhaseCode.trim().toUpperCase(Locale.ROOT);
        if ("REGISTER".equals(normalized)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "PHASE_NOT_CONTROLLABLE",
                    "REGISTER does not accept submissions");
        }
        try {
            return PhaseCode.valueOf(normalized);
        } catch (IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PHASE", "Unknown phase");
        }
    }

    private ParticipantSubmissionResponse toResponse(
            Submission submission,
            List<SubmissionFile> files,
            List<SubmissionLink> links,
            SubmissionReview review) {
        List<SubmissionFileSummary> fileSummaries = files.stream()
                .map(file -> new SubmissionFileSummary(
                        file.getId(),
                        file.getFileRole(),
                        file.getOriginalFilename(),
                        file.getMimeType(),
                        file.getSizeBytes(),
                        file.getSha256(),
                        file.getUploadedAt()))
                .toList();
        List<SubmissionLinkSummary> linkSummaries = links.stream()
                .map(link -> new SubmissionLinkSummary(link.getLinkType(), link.getImplementationKind(), link.getUrl()))
                .toList();
        SubmissionReviewSummary reviewSummary = review == null
                ? null
                : new SubmissionReviewSummary(
                        review.getDecision(),
                        review.getRejectionNote(),
                        review.isResubmissionAllowed(),
                        review.getReviewedByAdminId(),
                        review.getReviewedAt());
        return new ParticipantSubmissionResponse(
                submission.getId(),
                submission.getPhaseCode(),
                submission.getVersionNumber(),
                submission.getStatus(),
                submission.getSubmittedAt(),
                fileSummaries,
                linkSummaries,
                reviewSummary);
    }

    private record ValidatedFile(byte[] bytes, String filename, String sha256) {
    }

    private record ParsedLink(LinkType linkType, ImplementationKind kind, String url) {
    }
}
