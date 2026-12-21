package com.supermariohackathon.admin.score.api;

import com.supermariohackathon.admin.score.application.AdminScoreService;
import com.supermariohackathon.admin.team.api.PageResponse;
import com.supermariohackathon.security.AdminPrincipal;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminScoreController {

    private final AdminScoreService scoreService;

    public AdminScoreController(AdminScoreService scoreService) {
        this.scoreService = scoreService;
    }

    @GetMapping("/teams/{teamId}/scores")
    public TeamScoresResponse teamScores(@PathVariable UUID teamId) {
        return scoreService.teamScores(teamId);
    }

    @PutMapping("/teams/{teamId}/phases/{phaseCode}/score")
    public TeamScoresResponse updateScore(
            @PathVariable UUID teamId,
            @PathVariable String phaseCode,
            @Valid @RequestBody UpdateScoreRequest request,
            @AuthenticationPrincipal AdminPrincipal principal) {
        return scoreService.updateScore(teamId, phaseCode, request, principal);
    }

    @GetMapping("/scores")
    public PageResponse<TeamScoresResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return scoreService.list(page, size);
    }
}
