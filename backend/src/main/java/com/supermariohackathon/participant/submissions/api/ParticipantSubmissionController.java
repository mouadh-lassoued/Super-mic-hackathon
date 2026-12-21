package com.supermariohackathon.participant.submissions.api;

import com.supermariohackathon.participant.submissions.application.ParticipantSubmissionService;
import com.supermariohackathon.security.ParticipantPrincipal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/participant/phases/{phaseCode}/submissions")
public class ParticipantSubmissionController {

    private final ParticipantSubmissionService submissionService;

    public ParticipantSubmissionController(ParticipantSubmissionService submissionService) {
        this.submissionService = submissionService;
    }

    @GetMapping
    public List<ParticipantSubmissionResponse> list(
            @PathVariable String phaseCode,
            @AuthenticationPrincipal ParticipantPrincipal principal) {
        return submissionService.list(principal.teamId(), phaseCode);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ParticipantSubmissionResponse submit(
            @PathVariable String phaseCode,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "links", required = false) String links,
            @AuthenticationPrincipal ParticipantPrincipal principal) {
        return submissionService.submit(principal, phaseCode, file, links);
    }
}
