package com.supermariohackathon.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.supermariohackathon.entity.Admin;
import com.supermariohackathon.entity.PhaseCode;
import com.supermariohackathon.entity.Team;
import com.supermariohackathon.entity.TeamMember;
import com.supermariohackathon.entity.TeamPhaseAccess;
import com.supermariohackathon.participant.auth.application.ParticipantSessionService;
import com.supermariohackathon.repository.AdminRepository;
import com.supermariohackathon.repository.TeamMemberRepository;
import com.supermariohackathon.repository.TeamPhaseAccessRepository;
import com.supermariohackathon.repository.TeamRepository;
import com.supermariohackathon.security.RateLimitService;
import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = {
        "app.email.auto-dispatch=false",
        "app.email.scheduler-enabled=false",
        "app.security.team-code-pepper=test-pepper-with-at-least-32-characters-long",
        "app.security.team-code-encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
})
@AutoConfigureMockMvc
@Testcontainers
class ScoringAndDashboardIntegrationTest {

    private static final String ADMIN_EMAIL = "admin@example.com";
    private static final String ADMIN_PASSWORD = "correct-password";
    private static final String PROBLEM_TEXTS = """
            {
              "PROBLEM": "Problème de test.",
              "REFRAMED_QUESTION": "Question de test ?",
              "OPTIMAL_IMPACT": "Impact de test.",
              "POSSIBLE_SOLUTIONS": "Solutions de test.",
              "CONTEXT_CONSTRAINTS": "Contraintes de test.",
              "PITCH": "Pitch de test."
            }
            """;
    private static final String PITCH_TEXTS = """
            { "PITCH": "Pitch de test." }
            """;

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AdminRepository adminRepository;

    @Autowired
    private TeamRepository teamRepository;

    @Autowired
    private TeamMemberRepository teamMemberRepository;

    @Autowired
    private TeamPhaseAccessRepository teamPhaseAccessRepository;

    @Autowired
    private ParticipantSessionService participantSessionService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private RateLimitService rateLimitService;

    private UUID adminId;
    private Cookie adminCookie;
    private CsrfResult adminCsrf;

    @DynamicPropertySource
    static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @BeforeEach
    void setUp() throws Exception {
        rateLimitService.clear();
        cleanDatabase();
        Admin admin = adminRepository.saveAndFlush(
                new Admin(ADMIN_EMAIL, passwordEncoder.encode(ADMIN_PASSWORD), "Test Admin"));
        adminId = admin.getId();
        loginAdmin();
    }

    @Test
    void unscoredTeamReturnsUnscoredPhasesAndIncompleteTotal() throws Exception {
        Team team = seedTeam("Team Unscored");

        mockMvc.perform(get("/api/v1/admin/teams/{teamId}/scores", team.getId()).cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phases.PROBLEM.scored").value(false))
                .andExpect(jsonPath("$.phases.PROBLEM.score").doesNotExist())
                .andExpect(jsonPath("$.phases.PROBLEM.maxScore").value(20))
                .andExpect(jsonPath("$.phases.IDEATE_BUILD.maxScore").value(20))
                .andExpect(jsonPath("$.phases.PITCH.maxScore").value(60))
                .andExpect(jsonPath("$.total.score").doesNotExist())
                .andExpect(jsonPath("$.total.maxScore").value(100))
                .andExpect(jsonPath("$.total.complete").value(false));
        mockMvc.perform(get("/api/v1/admin/teams/{teamId}/scores", UUID.randomUUID()).cookie(adminCookie))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));
    }

    @Test
    void entersScoresWithAttributionAndCompleteTotal() throws Exception {
        Team team = seedTeam("Team Scored");

        putScore(team.getId(), "PROBLEM", "17.5")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phases.PROBLEM.scored").value(true))
                .andExpect(jsonPath("$.phases.PROBLEM.score").value(17.5))
                .andExpect(jsonPath("$.phases.PROBLEM.enteredByAdminId").value(adminId.toString()))
                .andExpect(jsonPath("$.total.score").value(17.5))
                .andExpect(jsonPath("$.total.complete").value(false));
        putScore(team.getId(), "IDEATE_BUILD", "20").andExpect(status().isOk());
        putScore(team.getId(), "PITCH", "60")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total.score").value(97.5))
                .andExpect(jsonPath("$.total.complete").value(true));

        Integer enteredAudits = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = 'SCORE_ENTERED' AND entity_id = ?",
                Integer.class, team.getId() + ":PROBLEM");
        assertThat(enteredAudits).isEqualTo(1);
    }

    @Test
    void rejectsOutOfRangeAndInvalidScores() throws Exception {
        Team team = seedTeam("Team Bounds");

        putScore(team.getId(), "PROBLEM", "-0.1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SCORE_OUT_OF_RANGE"));
        putScore(team.getId(), "PROBLEM", "20.01")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SCORE_OUT_OF_RANGE"));
        putScore(team.getId(), "PITCH", "60.01")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SCORE_OUT_OF_RANGE"));
        putScore(team.getId(), "PROBLEM", "60")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SCORE_OUT_OF_RANGE"));
        putScore(team.getId(), "PROBLEM", "17.555")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(withAdminCsrf(put("/api/v1/admin/teams/{teamId}/phases/PROBLEM/score", team.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        putScore(team.getId(), "REGISTER", "10")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PHASE_NOT_CONTROLLABLE"));
        putScore(team.getId(), "UNKNOWN", "10")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PHASE"));
        putScore(UUID.randomUUID(), "PROBLEM", "10")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));

        Integer scoreRows = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM phase_scores WHERE team_id = ?::uuid", Integer.class, team.getId());
        assertThat(scoreRows).isZero();
    }

    @Test
    void updatesScoreWithOldNewAuditAndIdempotency() throws Exception {
        Team team = seedTeam("Team Update");
        putScore(team.getId(), "PROBLEM", "10").andExpect(status().isOk());
        putScore(team.getId(), "PROBLEM", "12.5")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phases.PROBLEM.score").value(12.5))
                .andExpect(jsonPath("$.phases.PROBLEM.updatedByAdminId").value(adminId.toString()))
                .andExpect(jsonPath("$.phases.PROBLEM.enteredByAdminId").value(adminId.toString()));

        String oldValue = jdbcTemplate.queryForObject(
                "SELECT old_value->>'score' FROM audit_logs WHERE action = 'SCORE_UPDATED' AND entity_id = ?",
                String.class, team.getId() + ":PROBLEM");
        assertThat(new BigDecimal(oldValue)).isEqualByComparingTo("10");
        String newValue = jdbcTemplate.queryForObject(
                "SELECT new_value->>'score' FROM audit_logs WHERE action = 'SCORE_UPDATED' AND entity_id = ?",
                String.class, team.getId() + ":PROBLEM");
        assertThat(new BigDecimal(newValue)).isEqualByComparingTo("12.5");

        putScore(team.getId(), "PROBLEM", "12.50").andExpect(status().isOk());
        Integer auditCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE entity_id = ?",
                Integer.class, team.getId() + ":PROBLEM");
        assertThat(auditCount).isEqualTo(2);
    }

    @Test
    void scoresAreSeparateFromApprovalAndPhaseAccess() throws Exception {
        Team team = seedTeam("Team Separation");
        unlock(team.getId(), PhaseCode.PROBLEM);
        String submissionId = submitAndReturnId(team.getId(), "PROBLEM");

        putScore(team.getId(), "PROBLEM", "15").andExpect(status().isOk());
        String status = jdbcTemplate.queryForObject(
                "SELECT status FROM submissions WHERE id = ?::uuid", String.class, UUID.fromString(submissionId));
        assertThat(status).isEqualTo("PENDING_REVIEW");

        review(submissionId, "{\"decision\":\"APPROVED\"}").andExpect(status().isCreated());
        mockMvc.perform(get("/api/v1/admin/teams/{teamId}/scores", team.getId()).cookie(adminCookie))
                .andExpect(jsonPath("$.phases.PROBLEM.score").value(15));
        assertThat(phaseUnlocked(team.getId(), PhaseCode.PITCH)).isFalse();
        assertThat(phaseUnlocked(team.getId(), PhaseCode.PROBLEM)).isTrue();
    }

    @Test
    void scoresOverviewPaginates() throws Exception {
        Team teamA = seedTeam("Team Alpha");
        seedTeam("Team Beta");
        putScore(teamA.getId(), "PROBLEM", "10").andExpect(status().isOk());
        putScore(teamA.getId(), "IDEATE_BUILD", "10").andExpect(status().isOk());
        putScore(teamA.getId(), "PITCH", "10").andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/admin/scores").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].teamName").value("Team Alpha"))
                .andExpect(jsonPath("$.items[0].total.complete").value(true))
                .andExpect(jsonPath("$.items[0].total.score").value(30))
                .andExpect(jsonPath("$.items[1].total.complete").value(false));
        mockMvc.perform(get("/api/v1/admin/scores").param("size", "1").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void dashboardAggregatesTeamsAccessSubmissionsScoresAndSessions() throws Exception {
        Team teamA = seedTeam("Team Alpha");
        Team teamB = seedTeam("Team Beta");
        unlock(teamA.getId(), PhaseCode.PROBLEM);
        unlock(teamB.getId(), PhaseCode.PROBLEM);
        unlock(teamB.getId(), PhaseCode.IDEATE_BUILD);
        unlock(teamB.getId(), PhaseCode.PITCH);

        submitAndReturnId(teamA.getId(), "PROBLEM");
        String rejectedId = submitAndReturnId(teamB.getId(), "PROBLEM");
        review(rejectedId, "{\"decision\":\"REJECTED\",\"resubmissionAllowed\":true}")
                .andExpect(status().isCreated());
        String approvedId = submitAndReturnId(teamB.getId(), "PITCH");
        review(approvedId, "{\"decision\":\"APPROVED\"}").andExpect(status().isCreated());

        putScore(teamA.getId(), "PROBLEM", "10").andExpect(status().isOk());
        putScore(teamA.getId(), "IDEATE_BUILD", "10").andExpect(status().isOk());
        putScore(teamA.getId(), "PITCH", "10").andExpect(status().isOk());
        participantSessionService.create(teamA.getId());

        mockMvc.perform(get("/api/v1/admin/dashboard").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teams.totalTeams").value(2))
                .andExpect(jsonPath("$.teams.totalMembers").value(6))
                .andExpect(jsonPath("$.phaseAccessUnlocked.PROBLEM").value(2))
                .andExpect(jsonPath("$.phaseAccessUnlocked.IDEATE_BUILD").value(1))
                .andExpect(jsonPath("$.phaseAccessUnlocked.PITCH").value(1))
                .andExpect(jsonPath("$.submissions.pendingReview").value(1))
                .andExpect(jsonPath("$.submissions.approved").value(1))
                .andExpect(jsonPath("$.submissions.rejected").value(1))
                .andExpect(jsonPath("$.submissions.resubmissionAllowed").value(1))
                .andExpect(jsonPath("$.scores.fullyScoredTeams").value(1))
                .andExpect(jsonPath("$.scores.averageTotal").value(30.0))
                .andExpect(jsonPath("$.sessions.activeParticipantSessions").value(4));
    }

    @Test
    void dashboardSupportsEtagPolling() throws Exception {
        Team team = seedTeam("Team Etag");

        MvcResult first = mockMvc.perform(get("/api/v1/admin/dashboard").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(header().exists("ETag"))
                .andReturn();
        String etag = first.getResponse().getHeader("ETag");
        assertThat(etag).isNotBlank();

        mockMvc.perform(get("/api/v1/admin/dashboard").cookie(adminCookie).header("If-None-Match", etag))
                .andExpect(status().isNotModified());

        unlock(team.getId(), PhaseCode.PROBLEM);
        MvcResult changed = mockMvc.perform(get("/api/v1/admin/dashboard").cookie(adminCookie)
                        .header("If-None-Match", etag))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(changed.getResponse().getHeader("ETag")).isNotEqualTo(etag);
    }

    @Test
    void auditLogsAreReadableByAdminsWithFilters() throws Exception {
        Team team = seedTeam("Team Audit");
        mockMvc.perform(withAdminCsrf(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .patch("/api/v1/admin/teams/{teamId}", team.getId()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Team Audit Renamed\"}"))
                .andExpect(status().isOk());
        unlock(team.getId(), PhaseCode.PROBLEM);
        putScore(team.getId(), "PROBLEM", "17.5").andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/admin/audit-logs").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].action").value("SCORE_ENTERED"))
                .andExpect(jsonPath("$.items[0].actorAdminId").value(adminId.toString()));
        mockMvc.perform(get("/api/v1/admin/audit-logs").param("action", "TEAM_UPDATED").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].oldValue.name").value("Team Audit"))
                .andExpect(jsonPath("$.items[0].newValue.name").value("Team Audit Renamed"));
        mockMvc.perform(get("/api/v1/admin/audit-logs").param("entityType", "PHASE_SCORE").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].newValue.score").value(17.5));
        mockMvc.perform(get("/api/v1/admin/audit-logs")
                        .param("actorAdminId", adminId.toString()).cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
        mockMvc.perform(get("/api/v1/admin/audit-logs").param("size", "1").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void scoringDashboardAndAuditRequireAdminAndCsrf() throws Exception {
        Team team = seedTeam("Team Security");
        Cookie participant = new Cookie("PARTICIPANT_SESSION", participantSessionService.create(team.getId()));

        mockMvc.perform(get("/api/v1/admin/dashboard"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mockMvc.perform(get("/api/v1/admin/dashboard").cookie(participant))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(get("/api/v1/admin/teams/{teamId}/scores", team.getId()).cookie(participant))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/audit-logs").cookie(participant))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/admin/teams/{teamId}/phases/PROBLEM/score", team.getId())
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":10}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void concurrentScoreUpdatesSerialize() throws Exception {
        Team team = seedTeam("Team Concurrent");
        int threads = 2;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        String[] scores = {"10", "12.5"};
        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int index = 0; index < threads; index++) {
            String score = scores[index];
            tasks.add(() -> {
                ready.countDown();
                start.await();
                return putScore(team.getId(), "PROBLEM", score)
                        .andReturn().getResponse().getStatus();
            });
        }
        List<Future<Integer>> futures = new ArrayList<>();
        for (Callable<Integer> task : tasks) {
            futures.add(executor.submit(task));
        }
        ready.await();
        start.countDown();
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> future : futures) {
            statuses.add(future.get(30, TimeUnit.SECONDS));
        }
        executor.shutdown();
        assertThat(statuses).containsOnly(200);

        BigDecimal finalScore = jdbcTemplate.queryForObject(
                "SELECT score FROM phase_scores WHERE team_id = ?::uuid AND phase_code = 'PROBLEM'",
                BigDecimal.class, team.getId());
        assertThat(finalScore.compareTo(new BigDecimal("10")) == 0
                || finalScore.compareTo(new BigDecimal("12.5")) == 0).isTrue();
        Integer auditCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE entity_id = ?",
                Integer.class, team.getId() + ":PROBLEM");
        assertThat(auditCount).isEqualTo(2);
    }

    private ResultActions putScore(UUID teamId, String phase, String score) throws Exception {
        return mockMvc.perform(withAdminCsrf(
                        put("/api/v1/admin/teams/{teamId}/phases/{phase}/score", teamId, phase))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"score\":" + score + "}"));
    }

    private String submitAndReturnId(UUID teamId, String phase) throws Exception {
        Cookie participant = new Cookie("PARTICIPANT_SESSION", participantSessionService.create(teamId));
        MvcResult csrfResult = mockMvc.perform(get("/api/v1/auth/csrf").cookie(participant))
                .andExpect(status().isOk())
                .andReturn();
        String token = JsonPath.read(csrfResult.getResponse().getContentAsString(), "$.token");
        Cookie csrfCookie = csrfResult.getResponse().getCookie("XSRF-TOKEN");
        assertThat(csrfCookie).isNotNull();
        String texts = "PITCH".equals(phase) ? PITCH_TEXTS : PROBLEM_TEXTS;
        MvcResult result = mockMvc.perform(
                        post("/api/v1/participant/phases/{phase}/submissions", phase)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"texts\":" + texts + "}")
                                .cookie(participant, csrfCookie)
                                .header("X-XSRF-TOKEN", token))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private ResultActions review(String submissionId, String body) throws Exception {
        return mockMvc.perform(withAdminCsrf(post("/api/v1/admin/submissions/{id}/reviews", submissionId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private void loginAdmin() throws Exception {
        MvcResult login = mockMvc.perform(post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + ADMIN_EMAIL + "\",\"password\":\"" + ADMIN_PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        adminCookie = login.getResponse().getCookie("ADMIN_SESSION");
        assertThat(adminCookie).isNotNull();
        MvcResult csrfResult = mockMvc.perform(get("/api/v1/auth/csrf").cookie(adminCookie))
                .andExpect(status().isOk())
                .andReturn();
        String token = JsonPath.read(csrfResult.getResponse().getContentAsString(), "$.token");
        Cookie csrfCookie = csrfResult.getResponse().getCookie("XSRF-TOKEN");
        assertThat(csrfCookie).isNotNull();
        adminCsrf = new CsrfResult(adminCookie, csrfCookie, token);
    }

    private MockHttpServletRequestBuilder withAdminCsrf(MockHttpServletRequestBuilder builder) {
        return builder.cookie(adminCsrf.sessionCookie(), adminCsrf.csrfCookie())
                .header("X-XSRF-TOKEN", adminCsrf.token());
    }

    private Team seedTeam(String name) {
        Team team = new Team(name, "hash-" + UUID.randomUUID().toString().substring(0, 8), null);
        teamRepository.saveAndFlush(team);
        List<TeamMember> members = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            members.add(new TeamMember(
                    team.getId(),
                    "Member " + index,
                    "member" + index + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com",
                    null,
                    "+216 20 000 000"));
        }
        teamMemberRepository.saveAllAndFlush(members);
        List<TeamPhaseAccess> accesses = new ArrayList<>();
        for (PhaseCode phaseCode : PhaseCode.values()) {
            accesses.add(new TeamPhaseAccess(team.getId(), phaseCode));
        }
        teamPhaseAccessRepository.saveAllAndFlush(accesses);
        return team;
    }

    private void unlock(UUID teamId, PhaseCode phaseCode) {
        TeamPhaseAccess access = teamPhaseAccessRepository
                .findByTeamIdAndPhaseCode(teamId, phaseCode.name())
                .orElseThrow();
        access.setUnlocked(true, adminId, Instant.now());
        teamPhaseAccessRepository.saveAndFlush(access);
    }

    private boolean phaseUnlocked(UUID teamId, PhaseCode phaseCode) {
        return teamPhaseAccessRepository.findByTeamIdAndPhaseCode(teamId, phaseCode.name())
                .orElseThrow()
                .isUnlocked();
    }

    private void cleanDatabase() {
        jdbcTemplate.execute("DELETE FROM audit_logs");
        jdbcTemplate.execute("DELETE FROM phase_scores");
        jdbcTemplate.execute("DELETE FROM submission_reviews");
        jdbcTemplate.execute("DELETE FROM submission_texts");
        jdbcTemplate.execute("DELETE FROM submission_links");
        jdbcTemplate.execute("DELETE FROM submission_generic_links");
        jdbcTemplate.execute("DELETE FROM submissions");
        jdbcTemplate.execute("DELETE FROM spring_session_attributes");
        jdbcTemplate.execute("DELETE FROM spring_session");
        jdbcTemplate.execute("DELETE FROM participant_sessions");
        jdbcTemplate.execute("DELETE FROM email_deliveries");
        jdbcTemplate.execute("DELETE FROM team_phase_access");
        jdbcTemplate.execute("DELETE FROM team_members");
        jdbcTemplate.execute("DELETE FROM teams");
        jdbcTemplate.execute("DELETE FROM admins");
    }

    private record CsrfResult(Cookie sessionCookie, Cookie csrfCookie, String token) {
    }
}
