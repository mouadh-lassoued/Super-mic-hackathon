package com.supermariohackathon.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.supermariohackathon.entity.Admin;
import com.supermariohackathon.entity.EmailDelivery;
import com.supermariohackathon.entity.FileRole;
import com.supermariohackathon.entity.LinkType;
import com.supermariohackathon.entity.PhaseCode;
import com.supermariohackathon.entity.PhaseScore;
import com.supermariohackathon.entity.ReviewDecision;
import com.supermariohackathon.entity.Submission;
import com.supermariohackathon.entity.SubmissionFile;
import com.supermariohackathon.entity.SubmissionLink;
import com.supermariohackathon.entity.SubmissionReview;
import com.supermariohackathon.entity.Team;
import com.supermariohackathon.entity.TeamMember;
import com.supermariohackathon.entity.TeamPhaseAccess;
import com.supermariohackathon.participant.auth.application.ParticipantSessionService;
import com.supermariohackathon.repository.AdminRepository;
import com.supermariohackathon.repository.EmailDeliveryRepository;
import com.supermariohackathon.repository.PhaseScoreRepository;
import com.supermariohackathon.repository.SubmissionFileRepository;
import com.supermariohackathon.repository.SubmissionLinkRepository;
import com.supermariohackathon.repository.SubmissionRepository;
import com.supermariohackathon.repository.SubmissionReviewRepository;
import com.supermariohackathon.repository.TeamMemberRepository;
import com.supermariohackathon.repository.TeamPhaseAccessRepository;
import com.supermariohackathon.repository.TeamRepository;
import com.supermariohackathon.security.RateLimitService;
import com.supermariohackathon.storage.FileStorage;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
class TeamDeletionIntegrationTest {

    private static final String ADMIN_EMAIL = "admin@example.com";
    private static final String ADMIN_PASSWORD = "correct-password";
    private static final String BUCKET = "submissions";
    private static final byte[] PDF_BYTES =
            "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\ntrailer\n<< /Root 1 0 R >>\n%%EOF"
                    .getBytes(StandardCharsets.US_ASCII);

    private static final Path STORAGE_ROOT;

    static {
        try {
            STORAGE_ROOT = Files.createTempDirectory("mario-team-deletion-test");
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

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
    private EmailDeliveryRepository emailDeliveryRepository;

    @Autowired
    private SubmissionRepository submissionRepository;

    @Autowired
    private SubmissionFileRepository submissionFileRepository;

    @Autowired
    private SubmissionLinkRepository submissionLinkRepository;

    @Autowired
    private SubmissionReviewRepository submissionReviewRepository;

    @Autowired
    private PhaseScoreRepository phaseScoreRepository;

    @Autowired
    private ParticipantSessionService participantSessionService;

    @Autowired
    private FileStorage fileStorage;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private RateLimitService rateLimitService;

    private UUID adminId;
    private Cookie adminCookie;
    private CsrfResult csrf;

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("app.storage.local-root-dir", STORAGE_ROOT::toString);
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
    void deletesTeamWithAllRelatedDataAndStorageFiles() throws Exception {
        Team team = seedTeam("Team Doomed");
        String sessionToken = participantSessionService.create(team.getId());
        UUID sessionId = jdbcTemplate.queryForObject(
                "SELECT id FROM participant_sessions WHERE team_id = ?::uuid", UUID.class, team.getId());
        String storageKey = "teams/" + team.getId() + "/PROBLEM/test-file.pdf";
        seedSubmission(team.getId(), sessionId, storageKey);
        phaseScoreRepository.saveAndFlush(new PhaseScore(team.getId(), PhaseCode.PROBLEM, BigDecimal.TEN, adminId));
        TeamMember member = teamMemberRepository.findByTeamIdOrderByCreatedAtAscIdAsc(team.getId()).get(0);
        emailDeliveryRepository.saveAndFlush(
                new EmailDelivery(team.getId(), member.getId(), member.getEmail(), 1));

        List<UUID> submissionIds = jdbcTemplate.queryForList(
                "SELECT id FROM submissions WHERE team_id = ?::uuid", UUID.class, team.getId());
        assertThat(submissionIds).hasSize(1);

        mockMvc.perform(withCsrf(delete("/api/v1/admin/teams/{teamId}", team.getId())))
                .andExpect(status().isNoContent());

        assertThat(teamRepository.findById(team.getId())).isEmpty();
        for (String table : List.of(
                "team_members", "team_phase_access", "participant_sessions", "email_deliveries",
                "submissions", "phase_scores")) {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM " + table + " WHERE team_id = ?::uuid", Integer.class, team.getId());
            assertThat(count).as(table).isZero();
        }
        for (String table : List.of("submission_files", "submission_links", "submission_reviews")) {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM " + table + " WHERE submission_id = ?::uuid",
                    Integer.class, submissionIds.get(0));
            assertThat(count).as(table).isZero();
        }
        assertThat(Files.exists(STORAGE_ROOT.resolve(BUCKET).resolve(storageKey))).isFalse();

        Map<String, Object> audit = jdbcTemplate.queryForMap(
                "SELECT actor_admin_id, old_value->>'name' AS name, metadata->>'submissionCount' AS submission_count "
                        + "FROM audit_logs WHERE action = 'TEAM_DELETED' AND entity_id = ?", team.getId().toString());
        assertThat(audit.get("actor_admin_id")).isEqualTo(adminId);
        assertThat(audit.get("name")).isEqualTo("Team Doomed");
        assertThat(audit.get("submission_count")).isEqualTo("1");

        mockMvc.perform(get("/api/v1/participant/me")
                        .cookie(new Cookie("PARTICIPANT_SESSION", sessionToken)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deletesTeamWithoutSubmissions() throws Exception {
        Team team = seedTeam("Team Simple");
        mockMvc.perform(withCsrf(delete("/api/v1/admin/teams/{teamId}", team.getId())))
                .andExpect(status().isNoContent());
        assertThat(teamRepository.findById(team.getId())).isEmpty();
        Integer members = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM team_members WHERE team_id = ?::uuid", Integer.class, team.getId());
        assertThat(members).isZero();
    }

    @Test
    void returnsNotFoundForUnknownTeam() throws Exception {
        mockMvc.perform(withCsrf(delete("/api/v1/admin/teams/{teamId}", UUID.randomUUID())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));
    }

    @Test
    void requiresAdminAndCsrf() throws Exception {
        Team team = seedTeam("Team Guarded");
        String participantToken = participantSessionService.create(team.getId());

        MvcResult anonymousCsrf = mockMvc.perform(get("/api/v1/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn();
        String anonymousToken = JsonPath.read(anonymousCsrf.getResponse().getContentAsString(), "$.token");
        Cookie anonymousCsrfCookie = anonymousCsrf.getResponse().getCookie("XSRF-TOKEN");
        assertThat(anonymousCsrfCookie).isNotNull();
        mockMvc.perform(delete("/api/v1/admin/teams/{teamId}", team.getId())
                        .cookie(anonymousCsrfCookie)
                        .header("X-XSRF-TOKEN", anonymousToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/admin/teams/{teamId}", team.getId())
                        .cookie(new Cookie("PARTICIPANT_SESSION", participantToken)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/admin/teams/{teamId}", team.getId()).cookie(adminCookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        assertThat(teamRepository.findById(team.getId())).isPresent();
    }

    private void seedSubmission(UUID teamId, UUID sessionId, String storageKey) {
        Submission submission = new Submission(teamId, PhaseCode.PROBLEM, 1, sessionId);
        submissionRepository.saveAndFlush(submission);
        fileStorage.store(BUCKET, storageKey, PDF_BYTES, "application/pdf");
        submissionFileRepository.saveAndFlush(new SubmissionFile(
                submission.getId(),
                FileRole.PROBLEM_PDF,
                BUCKET,
                storageKey,
                "problem.pdf",
                "application/pdf",
                PDF_BYTES.length,
                "sha256-test"));
        submissionLinkRepository.saveAndFlush(new SubmissionLink(
                submission.getId(), LinkType.BMC_CANVA, null, "https://canva.com/x/view"));
        submissionReviewRepository.saveAndFlush(new SubmissionReview(
                submission.getId(), adminId, ReviewDecision.REJECTED, "note", true));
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
                    null));
        }
        teamMemberRepository.saveAllAndFlush(members);
        List<TeamPhaseAccess> accesses = new ArrayList<>();
        for (PhaseCode phaseCode : PhaseCode.values()) {
            accesses.add(new TeamPhaseAccess(team.getId(), phaseCode));
        }
        teamPhaseAccessRepository.saveAllAndFlush(accesses);
        return team;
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
        csrf = new CsrfResult(adminCookie, csrfCookie, token);
    }

    private MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder builder) {
        return builder.cookie(csrf.sessionCookie(), csrf.csrfCookie())
                .header("X-XSRF-TOKEN", csrf.token());
    }

    private void cleanDatabase() {
        jdbcTemplate.execute("DELETE FROM audit_logs");
        jdbcTemplate.execute("DELETE FROM phase_scores");
        jdbcTemplate.execute("DELETE FROM submission_reviews");
        jdbcTemplate.execute("DELETE FROM submission_links");
        jdbcTemplate.execute("DELETE FROM submission_files");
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
