package com.supermariohackathon.admin.submissions.application;

import com.supermariohackathon.admin.audit.AuditLogWriter;
import com.supermariohackathon.admin.submissions.api.AdminSubmissionDetailResponse;
import com.supermariohackathon.admin.submissions.api.AdminSubmissionSummaryResponse;
import com.supermariohackathon.admin.submissions.api.DownloadUrlResponse;
import com.supermariohackathon.admin.submissions.api.ReviewRequest;
import com.supermariohackathon.admin.submissions.api.ReviewResponse;
import com.supermariohackathon.admin.submissions.api.SubmissionVersionSummary;
import com.supermariohackathon.admin.team.api.PageResponse;
import com.supermariohackathon.config.StorageProperties;
import com.supermariohackathon.entity.PhaseCode;
import com.supermariohackathon.entity.ReviewDecision;
import com.supermariohackathon.entity.Submission;
import com.supermariohackathon.entity.SubmissionFile;
import com.supermariohackathon.entity.SubmissionLink;
import com.supermariohackathon.entity.SubmissionReview;
import com.supermariohackathon.entity.SubmissionStatus;
import com.supermariohackathon.entity.Team;
import com.supermariohackathon.exception.ApiException;
import com.supermariohackathon.participant.auth.api.TeamSummary;
import com.supermariohackathon.participant.submissions.api.SubmissionFileSummary;
import com.supermariohackathon.participant.submissions.api.SubmissionLinkSummary;
import com.supermariohackathon.participant.submissions.api.SubmissionReviewSummary;
import com.supermariohackathon.repository.SubmissionFileRepository;
import com.supermariohackathon.repository.SubmissionLinkRepository;
import com.supermariohackathon.repository.SubmissionRepository;
import com.supermariohackathon.repository.SubmissionReviewRepository;
import com.supermariohackathon.repository.TeamRepository;
import com.supermariohackathon.security.AdminPrincipal;
import com.supermariohackathon.storage.FileStorage;
import com.supermariohackathon.storage.StorageException;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminSubmissionService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Duration DEFAULT_SIGNED_URL_TTL = Duration.ofSeconds(60);

    private final SubmissionRepository submissionRepository;
    private final SubmissionFileRepository submissionFileRepository;
    private final SubmissionLinkRepository submissionLinkRepository;
    private final SubmissionReviewRepository submissionReviewRepository;
    private final TeamRepository teamRepository;
    private final FileStorage fileStorage;
    private final StorageProperties storageProperties;
    private final AuditLogWriter auditLogWriter;

    public AdminSubmissionService(
            SubmissionRepository submissionRepository,
            SubmissionFileRepository submissionFileRepository,
            SubmissionLinkRepository submissionLinkRepository,
            SubmissionReviewRepository submissionReviewRepository,
            TeamRepository teamRepository,
            FileStorage fileStorage,
            StorageProperties storageProperties,
            AuditLogWriter auditLogWriter) {
        this.submissionRepository = submissionRepository;
        this.submissionFileRepository = submissionFileRepository;
        this.submissionLinkRepository = submissionLinkRepository;
        this.submissionReviewRepository = submissionReviewRepository;
        this.teamRepository = teamRepository;
        this.fileStorage = fileStorage;
        this.storageProperties = storageProperties;
        this.auditLogWriter = auditLogWriter;
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminSubmissionSummaryResponse> list(
            PhaseCode phase, SubmissionStatus status, UUID teamId, Boolean resubmissionAllowed, int page, int size) {
        if (page < 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "page must be greater than or equal to 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_FAILED",
                    "size must be between 1 and " + MAX_PAGE_SIZE);
        }

        Specification<Submission> specification = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (phase != null) {
                predicates.add(cb.equal(root.get("phaseCode"), phase.name()));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (teamId != null) {
                predicates.add(cb.equal(root.get("teamId"), teamId));
            }
            if (resubmissionAllowed != null) {
                Subquery<UUID> subquery = query.subquery(UUID.class);
                Root<SubmissionReview> reviewRoot = subquery.from(SubmissionReview.class);
                subquery.select(reviewRoot.get("submissionId"));
                subquery.where(
                        cb.equal(reviewRoot.get("submissionId"), root.get("id")),
                        cb.equal(reviewRoot.get("resubmissionAllowed"), resubmissionAllowed));
                predicates.add(cb.exists(subquery));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Submission> submissions = submissionRepository.findAll(
                specification,
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "submittedAt").and(Sort.by("id"))));
        List<Submission> content = submissions.getContent();
        if (content.isEmpty()) {
            return new PageResponse<>(
                    List.of(), submissions.getNumber(), submissions.getSize(),
                    submissions.getTotalElements(), submissions.getTotalPages());
        }

        List<UUID> teamIds = content.stream().map(Submission::getTeamId).distinct().toList();
        Map<UUID, String> teamNames = teamRepository.findAllById(teamIds).stream()
                .collect(Collectors.toMap(Team::getId, Team::getName));
        List<UUID> submissionIds = content.stream().map(Submission::getId).toList();
        Map<UUID, SubmissionReview> reviews = submissionReviewRepository.findBySubmissionIdIn(submissionIds).stream()
                .collect(Collectors.toMap(SubmissionReview::getSubmissionId, Function.identity()));

        List<AdminSubmissionSummaryResponse> items = content.stream()
                .map(submission -> {
                    SubmissionReview review = reviews.get(submission.getId());
                    return new AdminSubmissionSummaryResponse(
                            submission.getId(),
                            submission.getTeamId(),
                            teamNames.get(submission.getTeamId()),
                            submission.getPhaseCode(),
                            submission.getVersionNumber(),
                            submission.getStatus(),
                            submission.getSubmittedAt(),
                            review == null ? null : review.isResubmissionAllowed(),
                            review == null ? null : review.getReviewedAt());
                })
                .toList();
        return new PageResponse<>(
                items, submissions.getNumber(), submissions.getSize(),
                submissions.getTotalElements(), submissions.getTotalPages());
    }

    @Transactional(readOnly = true)
    public AdminSubmissionDetailResponse detail(UUID submissionId) {
        Submission submission = submissionRepository.findById(submissionId)
                .orElseThrow(this::submissionNotFound);
        Team team = teamRepository.findById(submission.getTeamId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TEAM_NOT_FOUND", "Team not found"));
        List<SubmissionFile> files = submissionFileRepository.findBySubmissionId(submissionId);
        List<SubmissionLink> links = submissionLinkRepository.findBySubmissionId(submissionId);
        SubmissionReview review = submissionReviewRepository.findBySubmissionId(submissionId).orElse(null);

        List<Submission> versions = submissionRepository.findByTeamIdAndPhaseCodeOrderByVersionNumberDesc(
                submission.getTeamId(), submission.getPhaseCode());
        Map<UUID, SubmissionReview> versionReviews = submissionReviewRepository
                .findBySubmissionIdIn(versions.stream().map(Submission::getId).toList()).stream()
                .collect(Collectors.toMap(SubmissionReview::getSubmissionId, Function.identity()));
        List<SubmissionVersionSummary> versionSummaries = versions.stream()
                .map(version -> new SubmissionVersionSummary(
                        version.getId(),
                        version.getVersionNumber(),
                        version.getStatus(),
                        version.getSubmittedAt(),
                        toReviewSummary(versionReviews.get(version.getId()))))
                .toList();

        return new AdminSubmissionDetailResponse(
                submission.getId(),
                new TeamSummary(team.getId(), team.getName()),
                submission.getPhaseCode(),
                submission.getVersionNumber(),
                submission.getStatus(),
                submission.getSubmittedAt(),
                files.stream().map(this::toFileSummary).toList(),
                links.stream().map(this::toLinkSummary).toList(),
                toReviewSummary(review),
                versionSummaries);
    }

    @Transactional(readOnly = true)
    public DownloadUrlResponse downloadUrl(UUID submissionId, UUID fileId) {
        submissionRepository.findById(submissionId).orElseThrow(this::submissionNotFound);
        SubmissionFile file = submissionFileRepository.findByIdAndSubmissionId(fileId, submissionId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "FILE_NOT_FOUND", "Submission file not found"));
        Duration ttl = storageProperties.signedUrlTtl() == null
                ? DEFAULT_SIGNED_URL_TTL
                : storageProperties.signedUrlTtl();
        try {
            FileStorage.DownloadUrl downloadUrl = fileStorage.downloadUrl(
                    file.getStorageBucket(),
                    file.getStorageKey(),
                    file.getOriginalFilename(),
                    file.getMimeType(),
                    ttl);
            return new DownloadUrlResponse(downloadUrl.url(), downloadUrl.expiresAt());
        } catch (StorageException exception) {
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_ERROR", "Unable to create a download URL");
        }
    }

    @Transactional
    public ReviewResponse review(UUID submissionId, ReviewRequest request, AdminPrincipal principal) {
        Submission submission = submissionRepository.findByIdForUpdate(submissionId)
                .orElseThrow(this::submissionNotFound);
        if (submission.getStatus() != SubmissionStatus.PENDING_REVIEW) {
            throw new ApiException(
                    HttpStatus.CONFLICT, "SUBMISSION_NOT_PENDING", "Only pending submissions can be reviewed");
        }
        ReviewDecision decision = parseDecision(request.decision());
        String rejectionNote = request.rejectionNote() == null || request.rejectionNote().isBlank()
                ? null
                : request.rejectionNote().trim();
        boolean resubmissionAllowed = Boolean.TRUE.equals(request.resubmissionAllowed());
        if (decision == ReviewDecision.APPROVED && (rejectionNote != null || resubmissionAllowed)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_FAILED",
                    "Approved reviews cannot include a rejection note or resubmission permission");
        }

        SubmissionReview review = new SubmissionReview(
                submissionId, principal.adminId(), decision, rejectionNote, resubmissionAllowed);
        try {
            submissionReviewRepository.saveAndFlush(review);
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(
                    HttpStatus.CONFLICT, "SUBMISSION_NOT_PENDING", "Only pending submissions can be reviewed");
        }
        submission.markReviewed(decision == ReviewDecision.APPROVED
                ? SubmissionStatus.APPROVED
                : SubmissionStatus.REJECTED);
        submissionRepository.saveAndFlush(submission);

        Map<String, Object> oldValue = new LinkedHashMap<>();
        oldValue.put("status", SubmissionStatus.PENDING_REVIEW.name());
        Map<String, Object> newValue = new LinkedHashMap<>();
        newValue.put("status", submission.getStatus().name());
        newValue.put("rejectionNote", rejectionNote);
        newValue.put("resubmissionAllowed", resubmissionAllowed);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("teamId", submission.getTeamId());
        metadata.put("phaseCode", submission.getPhaseCode());
        metadata.put("versionNumber", submission.getVersionNumber());
        auditLogWriter.record(
                principal.adminId(),
                decision == ReviewDecision.APPROVED ? "SUBMISSION_APPROVED" : "SUBMISSION_REJECTED",
                "SUBMISSION",
                submissionId.toString(),
                oldValue,
                newValue,
                metadata);

        return new ReviewResponse(
                review.getId(),
                submissionId,
                decision,
                rejectionNote,
                resubmissionAllowed,
                principal.adminId(),
                review.getReviewedAt());
    }

    private ReviewDecision parseDecision(String rawDecision) {
        try {
            return ReviewDecision.valueOf(rawDecision.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "decision must be APPROVED or REJECTED");
        }
    }

    private SubmissionFileSummary toFileSummary(SubmissionFile file) {
        return new SubmissionFileSummary(
                file.getId(),
                file.getFileRole(),
                file.getOriginalFilename(),
                file.getMimeType(),
                file.getSizeBytes(),
                file.getSha256(),
                file.getUploadedAt());
    }

    private SubmissionLinkSummary toLinkSummary(SubmissionLink link) {
        return new SubmissionLinkSummary(link.getLinkType(), link.getImplementationKind(), link.getUrl());
    }

    private SubmissionReviewSummary toReviewSummary(SubmissionReview review) {
        if (review == null) {
            return null;
        }
        return new SubmissionReviewSummary(
                review.getDecision(),
                review.getRejectionNote(),
                review.isResubmissionAllowed(),
                review.getReviewedByAdminId(),
                review.getReviewedAt());
    }

    private ApiException submissionNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "SUBMISSION_NOT_FOUND", "Submission not found");
    }
}
