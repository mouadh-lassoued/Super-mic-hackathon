package com.supermariohackathon.admin.submissions.api;

import com.supermariohackathon.admin.submissions.application.AdminSubmissionService;
import com.supermariohackathon.admin.team.api.PageResponse;
import com.supermariohackathon.entity.PhaseCode;
import com.supermariohackathon.entity.SubmissionStatus;
import com.supermariohackathon.security.AdminPrincipal;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/submissions")
public class AdminSubmissionController {

    private final AdminSubmissionService submissionService;

    public AdminSubmissionController(AdminSubmissionService submissionService) {
        this.submissionService = submissionService;
    }

    @GetMapping
    public PageResponse<AdminSubmissionSummaryResponse> list(
            @RequestParam(required = false) PhaseCode phase,
            @RequestParam(required = false) SubmissionStatus status,
            @RequestParam(required = false) UUID teamId,
            @RequestParam(required = false) Boolean resubmissionAllowed,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return submissionService.list(phase, status, teamId, resubmissionAllowed, page, size);
    }

    @GetMapping("/{submissionId}")
    public AdminSubmissionDetailResponse detail(@PathVariable UUID submissionId) {
        return submissionService.detail(submissionId);
    }

    @GetMapping("/{submissionId}/files/{fileId}/download-url")
    public ResponseEntity<DownloadUrlResponse> downloadUrl(
            @PathVariable UUID submissionId, @PathVariable UUID fileId) {
        DownloadUrlResponse response = submissionService.downloadUrl(submissionId, fileId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(response);
    }

    @PostMapping("/{submissionId}/reviews")
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewResponse review(
            @PathVariable UUID submissionId,
            @Valid @RequestBody ReviewRequest request,
            @AuthenticationPrincipal AdminPrincipal principal) {
        return submissionService.review(submissionId, request, principal);
    }
}
