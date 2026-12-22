package com.supermariohackathon.admin.submissions.application;

import com.supermariohackathon.admin.audit.AuditLogWriter;
import com.supermariohackathon.admin.submissions.api.AdminSubmissionDetailResponse;
import com.supermariohackathon.admin.submissions.api.AdminSubmissionSummaryResponse;
import com.supermariohackathon.admin.submissions.api.ReviewRequest;
import com.supermariohackathon.admin.submissions.api.ReviewResponse;
import com.supermariohackathon.admin.submissions.api.SubmissionVersionSummary;
import com.supermariohackathon.admin.team.api.PageResponse;
import com.supermariohackathon.entity.PhaseCode;
import com.supermariohackathon.entity.ReviewDecision;
import com.supermariohackathon.entity.Submission;
import com.supermariohackathon.entity.SubmissionGenericLink;
import com.supermariohackathon.entity.SubmissionLink;
import com.supermariohackathon.entity.SubmissionReview;
import com.supermariohackathon.entity.SubmissionStatus;
import com.supermariohackathon.entity.SubmissionText;
import com.supermariohackathon.entity.Team;
import com.supermariohackathon.entity.TextBlock;
import com.supermariohackathon.exception.ApiException;
import com.supermariohackathon.participant.auth.api.TeamSummary;
import com.supermariohackathon.participant.submissions.api.GenericLink;
import com.supermariohackathon.participant.submissions.api.SubmissionLinkSummary;
import com.supermariohackathon.participant.submissions.api.SubmissionReviewSummary;
import com.supermariohackathon.repository.SubmissionGenericLinkRepository;
import com.supermariohackathon.repository.SubmissionLinkRepository;
import com.supermariohackathon.repository.SubmissionRepository;
import com.supermariohackathon.repository.SubmissionReviewRepository;
import com.supermariohackathon.repository.SubmissionTextRepository;
import com.supermariohackathon.repository.TeamRepository;
import com.supermariohackathon.security.AdminPrincipal;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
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

    private final SubmissionRepository submissionRepository;
    private final SubmissionTextRepository submissionTextRepository;
    private final SubmissionLinkRepository submissionLinkRepository;
    private final SubmissionGenericLinkRepository submissionGenericLinkRepository;
    private final SubmissionReviewRepository submissionReviewRepository;
    private final TeamRepository teamRepository;
    private final AuditLogWriter auditLogWriter;

    public AdminSubmissionService(
            SubmissionRepository submissionRepository,
            SubmissionTextRepository submissionTextRepository,
            SubmissionLinkRepository submissionLinkRepository,
            SubmissionGenericLinkRepository submissionGenericLinkRepository,
            SubmissionReviewRepository submissionReviewRepository,
            TeamRepository teamRepository,
            AuditLogWriter auditLogWriter) {
        this.submissionRepository = submissionRepository;
        this.submissionTextRepository = submissionTextRepository;
        this.submissionLinkRepository = submissionLinkRepository;
        this.submissionGenericLinkRepository = submissionGenericLinkRepository;
        this.submissionReviewRepository = submissionReviewRepository;
        this.teamRepository = teamRepository;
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
        List<SubmissionText> texts = submissionTextRepository.findBySubmissionId(submissionId);
        List<SubmissionLink> links = submissionLinkRepository.findBySubmissionId(submissionId);
        List<SubmissionGenericLink> genericLinks =
                submissionGenericLinkRepository.findBySubmissionIdOrderByPositionAsc(submissionId);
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
                toTextMap(submission.getPhaseCode(), texts),
                links.stream().map(this::toLinkSummary).toList(),
                genericLinks.stream().map(this::toGenericLinkSummary).toList(),
                toReviewSummary(review),
                versionSummaries);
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

    private Map<String, String> toTextMap(String phaseCode, List<SubmissionText> texts) {
        Map<TextBlock, String> contentByBlock = texts.stream()
                .collect(Collectors.toMap(SubmissionText::getBlockKey, SubmissionText::getContent));
        Map<String, String> textMap = new LinkedHashMap<>();
        for (TextBlock block : TextBlock.forPhase(PhaseCode.valueOf(phaseCode))) {
            String content = contentByBlock.get(block);
            if (content != null) {
                textMap.put(block.name(), content);
            }
        }
        return textMap;
    }

    private SubmissionLinkSummary toLinkSummary(SubmissionLink link) {
        return new SubmissionLinkSummary(link.getLinkType(), link.getImplementationKind(), link.getUrl());
    }

    private GenericLink toGenericLinkSummary(SubmissionGenericLink link) {
        return new GenericLink(link.getLabel(), link.getUrl());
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
