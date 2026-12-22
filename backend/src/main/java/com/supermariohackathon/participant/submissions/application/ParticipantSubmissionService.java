package com.supermariohackathon.participant.submissions.application;

import com.supermariohackathon.entity.ImplementationKind;
import com.supermariohackathon.entity.LinkType;
import com.supermariohackathon.entity.PhaseCode;
import com.supermariohackathon.entity.Submission;
import com.supermariohackathon.entity.SubmissionGenericLink;
import com.supermariohackathon.entity.SubmissionLink;
import com.supermariohackathon.entity.SubmissionReview;
import com.supermariohackathon.entity.SubmissionStatus;
import com.supermariohackathon.entity.SubmissionText;
import com.supermariohackathon.entity.Team;
import com.supermariohackathon.entity.TeamPhaseAccess;
import com.supermariohackathon.entity.TextBlock;
import com.supermariohackathon.exception.ApiException;
import com.supermariohackathon.participant.submissions.api.GenericLink;
import com.supermariohackathon.participant.submissions.api.ParticipantSubmissionResponse;
import com.supermariohackathon.participant.submissions.api.SubmissionLinkSummary;
import com.supermariohackathon.participant.submissions.api.SubmissionRequest;
import com.supermariohackathon.participant.submissions.api.SubmissionReviewSummary;
import com.supermariohackathon.repository.SubmissionGenericLinkRepository;
import com.supermariohackathon.repository.SubmissionLinkRepository;
import com.supermariohackathon.repository.SubmissionRepository;
import com.supermariohackathon.repository.SubmissionReviewRepository;
import com.supermariohackathon.repository.SubmissionTextRepository;
import com.supermariohackathon.repository.TeamPhaseAccessRepository;
import com.supermariohackathon.repository.TeamRepository;
import com.supermariohackathon.security.ParticipantPrincipal;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class ParticipantSubmissionService {

    private static final int MAX_TEXT_LENGTH = 10_000;
    private static final int MAX_GENERIC_LINKS = 10;
    private static final int MAX_LABEL_LENGTH = 100;
    private static final int MAX_URL_LENGTH = 2048;

    private final TeamRepository teamRepository;
    private final TeamPhaseAccessRepository teamPhaseAccessRepository;
    private final SubmissionRepository submissionRepository;
    private final SubmissionTextRepository submissionTextRepository;
    private final SubmissionLinkRepository submissionLinkRepository;
    private final SubmissionGenericLinkRepository submissionGenericLinkRepository;
    private final SubmissionReviewRepository submissionReviewRepository;
    private final ObjectMapper objectMapper;

    public ParticipantSubmissionService(
            TeamRepository teamRepository,
            TeamPhaseAccessRepository teamPhaseAccessRepository,
            SubmissionRepository submissionRepository,
            SubmissionTextRepository submissionTextRepository,
            SubmissionLinkRepository submissionLinkRepository,
            SubmissionGenericLinkRepository submissionGenericLinkRepository,
            SubmissionReviewRepository submissionReviewRepository,
            ObjectMapper objectMapper) {
        this.teamRepository = teamRepository;
        this.teamPhaseAccessRepository = teamPhaseAccessRepository;
        this.submissionRepository = submissionRepository;
        this.submissionTextRepository = submissionTextRepository;
        this.submissionLinkRepository = submissionLinkRepository;
        this.submissionGenericLinkRepository = submissionGenericLinkRepository;
        this.submissionReviewRepository = submissionReviewRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public ParticipantSubmissionResponse submit(
            ParticipantPrincipal principal, String rawPhaseCode, SubmissionRequest request) {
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

        Map<TextBlock, String> texts = validateTexts(phase, request.texts());
        List<ParsedLink> links = phase == PhaseCode.IDEATE_BUILD
                ? parseLinks(request.links())
                : rejectNamedLinks(request.links());
        List<GenericLink> genericLinks = validateGenericLinks(phase, request.genericLinks());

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

        List<SubmissionText> textRows = texts.entrySet().stream()
                .map(entry -> new SubmissionText(submission.getId(), entry.getKey(), entry.getValue()))
                .toList();
        submissionTextRepository.saveAllAndFlush(textRows);

        List<SubmissionLink> linkRows = links.stream()
                .map(link -> new SubmissionLink(submission.getId(), link.linkType(), link.kind(), link.url()))
                .toList();
        submissionLinkRepository.saveAllAndFlush(linkRows);

        List<SubmissionGenericLink> genericLinkRows = new ArrayList<>();
        for (int position = 0; position < genericLinks.size(); position++) {
            GenericLink link = genericLinks.get(position);
            genericLinkRows.add(new SubmissionGenericLink(submission.getId(), link.label(), link.url(), position));
        }
        submissionGenericLinkRepository.saveAllAndFlush(genericLinkRows);

        return toResponse(submission, textRows, linkRows, genericLinkRows, null);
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
        Map<UUID, List<SubmissionText>> textsBySubmission = submissionTextRepository
                .findBySubmissionIdIn(submissionIds).stream()
                .collect(Collectors.groupingBy(SubmissionText::getSubmissionId));
        Map<UUID, List<SubmissionLink>> linksBySubmission = submissionLinkRepository
                .findBySubmissionIdIn(submissionIds).stream()
                .collect(Collectors.groupingBy(SubmissionLink::getSubmissionId));
        Map<UUID, List<SubmissionGenericLink>> genericLinksBySubmission = submissionGenericLinkRepository
                .findBySubmissionIdIn(submissionIds).stream()
                .collect(Collectors.groupingBy(SubmissionGenericLink::getSubmissionId));
        Map<UUID, SubmissionReview> reviewsBySubmission = submissionReviewRepository
                .findBySubmissionIdIn(submissionIds).stream()
                .collect(Collectors.toMap(SubmissionReview::getSubmissionId, Function.identity()));
        return submissions.stream()
                .map(submission -> toResponse(
                        submission,
                        textsBySubmission.getOrDefault(submission.getId(), List.of()),
                        linksBySubmission.getOrDefault(submission.getId(), List.of()),
                        genericLinksBySubmission.getOrDefault(submission.getId(), List.of()),
                        reviewsBySubmission.get(submission.getId())))
                .toList();
    }

    private boolean resubmissionAllowed(Submission latest) {
        return latest.getStatus() == SubmissionStatus.REJECTED
                && submissionReviewRepository.findBySubmissionId(latest.getId())
                        .map(SubmissionReview::isResubmissionAllowed)
                        .orElse(false);
    }

    private Map<TextBlock, String> validateTexts(PhaseCode phase, Map<String, String> rawTexts) {
        if (rawTexts == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TEXTS_INVALID", "The texts part is required");
        }
        List<Map<String, String>> errors = new ArrayList<>();
        for (String field : rawTexts.keySet()) {
            if (!isKnownBlock(field)) {
                errors.add(Map.of("field", field, "message", "Unknown text block"));
            }
        }
        Map<TextBlock, String> texts = new LinkedHashMap<>();
        for (TextBlock block : TextBlock.forPhase(phase)) {
            String raw = rawTexts.get(block.name());
            String content = raw == null ? null : raw.trim();
            if (content == null || content.isEmpty()) {
                errors.add(Map.of("field", block.name(), "message", "Text block is required"));
            } else if (content.length() > MAX_TEXT_LENGTH) {
                errors.add(Map.of(
                        "field", block.name(), "message", "Must be at most " + MAX_TEXT_LENGTH + " characters"));
            } else {
                texts.put(block, content);
            }
        }
        if (!errors.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "TEXTS_INVALID",
                    "Submission texts validation failed",
                    Map.of("errors", errors));
        }
        return texts;
    }

    private boolean isKnownBlock(String field) {
        try {
            TextBlock.valueOf(field);
            return true;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private List<ParsedLink> rejectNamedLinks(JsonNode links) {
        if (links != null && !links.isNull()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "LINKS_INVALID", "links is only accepted for IDEATE_BUILD");
        }
        return List.of();
    }

    private List<ParsedLink> parseLinks(JsonNode root) {
        if (root == null || root.isNull()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "LINKS_INVALID", "The links part is required for IDEATE_BUILD");
        }
        if (!root.isObject()) {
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

    private List<GenericLink> validateGenericLinks(PhaseCode phase, List<GenericLink> rawLinks) {
        if (rawLinks == null || rawLinks.isEmpty()) {
            return List.of();
        }
        if (phase == PhaseCode.IDEATE_BUILD) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "GENERIC_LINKS_INVALID",
                    "genericLinks is only accepted for PROBLEM and PITCH");
        }
        List<Map<String, String>> errors = new ArrayList<>();
        if (rawLinks.size() > MAX_GENERIC_LINKS) {
            errors.add(Map.of(
                    "field", "genericLinks", "message", "At most " + MAX_GENERIC_LINKS + " links are allowed"));
        }
        List<GenericLink> links = new ArrayList<>();
        for (int index = 0; index < rawLinks.size(); index++) {
            GenericLink raw = rawLinks.get(index);
            String field = "genericLinks[" + index + "]";
            if (raw == null) {
                errors.add(Map.of("field", field, "message", "Must be an object with label and url"));
                continue;
            }
            String label = raw.label() == null ? null : raw.label().trim();
            if (label != null && label.isEmpty()) {
                label = null;
            }
            if (label != null && label.length() > MAX_LABEL_LENGTH) {
                errors.add(Map.of(
                        "field", field + ".label",
                        "message", "Must be at most " + MAX_LABEL_LENGTH + " characters"));
                continue;
            }
            String url = raw.url() == null ? null : raw.url().trim();
            if (!isValidHttpUrl(url)) {
                errors.add(Map.of("field", field + ".url", "message", "Must be a valid http/https URL"));
                continue;
            }
            links.add(new GenericLink(label, url));
        }
        if (!errors.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "GENERIC_LINKS_INVALID",
                    "Submission generic links validation failed",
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
            List<SubmissionText> texts,
            List<SubmissionLink> links,
            List<SubmissionGenericLink> genericLinks,
            SubmissionReview review) {
        Map<TextBlock, String> contentByBlock = texts.stream()
                .collect(Collectors.toMap(SubmissionText::getBlockKey, SubmissionText::getContent));
        Map<String, String> textSummaries = new LinkedHashMap<>();
        for (TextBlock block : TextBlock.forPhase(PhaseCode.valueOf(submission.getPhaseCode()))) {
            String content = contentByBlock.get(block);
            if (content != null) {
                textSummaries.put(block.name(), content);
            }
        }
        List<SubmissionLinkSummary> linkSummaries = links.stream()
                .map(link -> new SubmissionLinkSummary(link.getLinkType(), link.getImplementationKind(), link.getUrl()))
                .toList();
        List<GenericLink> genericLinkSummaries = genericLinks.stream()
                .sorted(Comparator.comparingInt(SubmissionGenericLink::getPosition))
                .map(link -> new GenericLink(link.getLabel(), link.getUrl()))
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
                textSummaries,
                linkSummaries,
                genericLinkSummaries,
                reviewSummary);
    }

    private record ParsedLink(LinkType linkType, ImplementationKind kind, String url) {
    }
}
