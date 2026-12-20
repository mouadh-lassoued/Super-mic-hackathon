package com.supermariohackathon.admin.phase.api;

import com.supermariohackathon.admin.phase.application.AdminPhaseService;
import com.supermariohackathon.security.AdminPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminPhaseController {

    private final AdminPhaseService phaseService;

    public AdminPhaseController(AdminPhaseService phaseService) {
        this.phaseService = phaseService;
    }

    @GetMapping("/phases")
    public List<PhaseResponse> listPhases() {
        return phaseService.listPhases();
    }

    @GetMapping("/teams/{teamId}/phase-access")
    public List<PhaseAccessResponse> getTeamPhaseAccess(@PathVariable UUID teamId) {
        return phaseService.getTeamPhaseAccess(teamId);
    }

    @PutMapping("/teams/{teamId}/phases/{phaseCode}/access")
    public PhaseAccessResponse updatePhaseAccess(
            @PathVariable UUID teamId,
            @PathVariable String phaseCode,
            @Valid @RequestBody PhaseAccessUpdateRequest request,
            @AuthenticationPrincipal AdminPrincipal principal) {
        return phaseService.updatePhaseAccess(teamId, phaseCode, request, principal);
    }

    @PostMapping("/phases/{phaseCode}/access/bulk-unlock")
    public BulkUnlockResponse bulkUnlock(
            @PathVariable String phaseCode,
            @Valid @RequestBody BulkUnlockRequest request,
            @AuthenticationPrincipal AdminPrincipal principal) {
        return phaseService.bulkUnlock(phaseCode, request, principal);
    }
}
