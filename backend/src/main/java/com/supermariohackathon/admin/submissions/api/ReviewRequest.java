package com.supermariohackathon.admin.submissions.api;

import jakarta.validation.constraints.NotBlank;

public record ReviewRequest(
        @NotBlank String decision,
        String rejectionNote,
        Boolean resubmissionAllowed) {
}
