package com.supermariohackathon.registration.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record RegisterTeamRequest(
        @NotBlank @Size(max = 120) String name,
        @NotNull @Size(min = 3, max = 5) List<@Valid @NotNull TeamMemberRequest> members) {
}
