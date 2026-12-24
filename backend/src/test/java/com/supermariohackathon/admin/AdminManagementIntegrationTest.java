package com.supermariohackathon.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.supermariohackathon.admin.team.application.AdminTeamService;
import com.supermariohackathon.admin.team.api.AdminTeamMemberRequest;
import com.supermariohackathon.entity.Admin;
import com.supermariohackathon.entity.ParticipantSession;
import com.supermariohackathon.entity.PhaseCode;
import com.supermariohackathon.entity.Team;
import com.supermariohackathon.entity.TeamMember;
import com.supermariohackathon.entity.TeamPhaseAccess;
import com.supermariohackathon.exception.ApiException;
import com.supermariohackathon.participant.auth.application.ParticipantSessionService;
import com.supermariohackathon.repository.AdminRepository;
import com.supermariohackathon.repository.ParticipantSessionRepository;
import com.supermariohackathon.repository.TeamMemberRepository;
import com.supermariohackathon.repository.TeamPhaseAccessRepository;
import com.supermariohackathon.repository.TeamRepository;
import com.supermariohackathon.security.AdminPrincipal;
import com.supermariohackathon.security.RateLimitService;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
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
class AdminManagementIntegrationTest {

    private static final String ADMIN_EMAIL = "admin@example.com";
    private static final String ADMIN_PASSWORD = "correct-password";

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
    private ParticipantSessionRepository participantSessionRepository;

    @Autowired
    private ParticipantSessionService participantSessionService;

    @Autowired
    private AdminTeamService adminTeamService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private RateLimitService rateLimitService;

    private UUID adminId;
    private Cookie adminCookie;
    private CsrfResult csrf;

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
    void listsSearchesAndPaginatesTeamsWithAccessAndSessionCounts() throws Exception {
        Team mushroom = seedTeam(
                "Team Mushroom",
                member("Mario Rossi", "mario@example.com"),
                member("Luigi Bianchi", "luigi@example.com"),
                member("Peach Moreau", "peach@example.com"));
        seedTeam("Team Star", member("Toad", "toad@example.com"), member("Yoshi", "yoshi@example.com"), member("Birdo", "birdo@example.com"));
        seedTeam("Team Flower", member("Rosalina", "rosalina@example.com"), member("Daisy", "daisy@example.com"), member("Waluigi", "waluigi@example.com"));
        setPhaseUnlocked(mushroom.getId(), PhaseCode.PROBLEM, true);
        ParticipantSession active = new ParticipantSession(
                mushroom.getId(), "active-" + shortId(), Instant.now().plusSeconds(3600));
        participantSessionRepository.saveAndFlush(active);
        ParticipantSession revoked = new ParticipantSession(
                mushroom.getId(), "revoked-" + shortId(), Instant.now().plusSeconds(3600));
        revoked.revoke(Instant.now(), adminId);
        participantSessionRepository.saveAndFlush(revoked);

        mockMvc.perform(get("/api/v1/admin/teams").cookie(adminCookie).param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Team Flower"))
                .andExpect(jsonPath("$.items[1].name").value("Team Mushroom"))
                .andExpect(jsonPath("$.items[1].memberCount").value(3))
                .andExpect(jsonPath("$.items[1].phases.PROBLEM").value(true))
                .andExpect(jsonPath("$.items[1].phases.IDEATE_BUILD").value(false))
                .andExpect(jsonPath("$.items[1].activeParticipantSessionCount").value(1));

        mockMvc.perform(get("/api/v1/admin/teams").cookie(adminCookie).param("q", "mario@example.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Team Mushroom"));

        mockMvc.perform(get("/api/v1/admin/teams").cookie(adminCookie).param("q", "STAR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Team Star"));

        mockMvc.perform(get("/api/v1/admin/teams").cookie(adminCookie).param("q", "missing"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/v1/admin/teams").cookie(adminCookie).param("page", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(get("/api/v1/admin/teams").cookie(adminCookie).param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void returnsTeamDetailAndRejectsUnknownTeam() throws Exception {
        Team team = seedTeam(
                "Team Mushroom",
                member("Mario Rossi", "mario@example.com"),
                member("Luigi Bianchi", "luigi@example.com"),
                member("Peach Moreau", "peach@example.com"));
        setPhaseUnlocked(team.getId(), PhaseCode.PITCH, true);
        participantSessionService.create(team.getId());

        mockMvc.perform(get("/api/v1/admin/teams/{teamId}", team.getId()).cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(team.getId().toString()))
                .andExpect(jsonPath("$.name").value("Team Mushroom"))
                .andExpect(jsonPath("$.memberCount").value(3))
                .andExpect(jsonPath("$.members.length()").value(3))
                .andExpect(jsonPath("$.members[0].email").value("mario@example.com"))
                .andExpect(jsonPath("$.phases.length()").value(3))
                .andExpect(jsonPath("$.phases[0].phaseCode").value("PROBLEM"))
                .andExpect(jsonPath("$.phases[2].phaseCode").value("PITCH"))
                .andExpect(jsonPath("$.phases[2].unlocked").value(true))
                .andExpect(jsonPath("$.activeParticipantSessionCount").value(1));

        mockMvc.perform(get("/api/v1/admin/teams/{teamId}", UUID.randomUUID()).cookie(adminCookie))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));
    }

    @Test
    void updatesTeamNameAndWritesAuditLog() throws Exception {
        Team team = seedTeam(
                "Team Mushroom",
                member("Mario Rossi", "mario@example.com"),
                member("Luigi Bianchi", "luigi@example.com"),
                member("Peach Moreau", "peach@example.com"));
        seedTeam(
                "Team Star",
                member("Toad", "toad@example.com"),
                member("Yoshi", "yoshi@example.com"),
                member("Birdo", "birdo@example.com"));

        mockMvc.perform(withCsrf(patch("/api/v1/admin/teams/{teamId}", team.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  Team Mushroom Renamed  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Team Mushroom Renamed"));

        assertThat(auditCount("TEAM_UPDATED")).isEqualTo(1);
        assertThat((String) JsonPath.read(auditText("TEAM_UPDATED", "old_value"), "$.name"))
                .isEqualTo("Team Mushroom");
        assertThat((String) JsonPath.read(auditText("TEAM_UPDATED", "new_value"), "$.name"))
                .isEqualTo("Team Mushroom Renamed");
        assertThat(auditActor("TEAM_UPDATED")).isEqualTo(adminId);

        mockMvc.perform(withCsrf(patch("/api/v1/admin/teams/{teamId}", team.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"team mushroom renamed\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("team mushroom renamed"));
        assertThat(auditCount("TEAM_UPDATED")).isEqualTo(2);

        mockMvc.perform(withCsrf(patch("/api/v1/admin/teams/{teamId}", team.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"team star\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_NAME_TAKEN"));
        assertThat(auditCount("TEAM_UPDATED")).isEqualTo(2);
    }

    @Test
    void addsEditsAndRemovesMembersWithLimitsAndAudit() throws Exception {
        Team team = seedTeam(
                "Team Mushroom",
                member("Mario Rossi", "mario@example.com"),
                member("Luigi Bianchi", "luigi@example.com"),
                member("Peach Moreau", "peach@example.com"));

        String addedResponse = mockMvc.perform(withCsrf(post("/api/v1/admin/teams/{teamId}/members", team.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"  Toad  \",\"email\":\"TOAD@Example.com\",\"university\":\"  \",\"phone\":\"+216 20 000 000\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fullName").value("Toad"))
                .andExpect(jsonPath("$.email").value("toad@example.com"))
                .andExpect(jsonPath("$.university").value(nullValue()))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String toadId = JsonPath.read(addedResponse, "$.id");
        assertThat(teamMemberRepository.countByTeamId(team.getId())).isEqualTo(4);
        assertThat(auditCount("MEMBER_ADDED")).isEqualTo(1);
        assertThat(auditText("MEMBER_ADDED", "old_value")).isNull();
        assertThat((String) JsonPath.read(auditText("MEMBER_ADDED", "new_value"), "$.email"))
                .isEqualTo("toad@example.com");

        mockMvc.perform(withCsrf(post("/api/v1/admin/teams/{teamId}/members", team.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Yoshi\",\"email\":\"yoshi@example.com\",\"phone\":\"+216 20 000 000\"}"))
                .andExpect(status().isCreated());
        assertThat(teamMemberRepository.countByTeamId(team.getId())).isEqualTo(5);

        mockMvc.perform(withCsrf(post("/api/v1/admin/teams/{teamId}/members", team.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Bowser\",\"email\":\"bowser@example.com\",\"phone\":\"+216 20 000 000\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_MEMBER_LIMIT_REACHED"));
        assertThat(teamMemberRepository.countByTeamId(team.getId())).isEqualTo(5);

        mockMvc.perform(withCsrf(patch("/api/v1/admin/teams/{teamId}/members/{memberId}", team.getId(), toadId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Toadstool\",\"email\":\"toadstool@example.com\",\"university\":\"Uni\",\"phone\":\"+216 20 000 000\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Toadstool"))
                .andExpect(jsonPath("$.email").value("toadstool@example.com"))
                .andExpect(jsonPath("$.university").value("Uni"));
        assertThat(auditCount("MEMBER_UPDATED")).isEqualTo(1);
        assertThat((String) JsonPath.read(auditText("MEMBER_UPDATED", "old_value"), "$.email"))
                .isEqualTo("toad@example.com");
        assertThat((String) JsonPath.read(auditText("MEMBER_UPDATED", "new_value"), "$.email"))
                .isEqualTo("toadstool@example.com");

        mockMvc.perform(withCsrf(patch("/api/v1/admin/teams/{teamId}/members/{memberId}", team.getId(), toadId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Toadstool\",\"email\":\"mario@example.com\",\"phone\":\"+216 20 000 000\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_REGISTERED"));

        mockMvc.perform(withCsrf(delete("/api/v1/admin/teams/{teamId}/members/{memberId}", team.getId(), toadId)))
                .andExpect(status().isNoContent());
        assertThat(teamMemberRepository.countByTeamId(team.getId())).isEqualTo(4);

        List<TeamMember> remaining = teamMemberRepository.findByTeamIdOrderByCreatedAtAscIdAsc(team.getId());
        mockMvc.perform(withCsrf(delete("/api/v1/admin/teams/{teamId}/members/{memberId}", team.getId(), remaining.getFirst().getId())))
                .andExpect(status().isNoContent());
        assertThat(teamMemberRepository.countByTeamId(team.getId())).isEqualTo(3);

        mockMvc.perform(withCsrf(delete("/api/v1/admin/teams/{teamId}/members/{memberId}", team.getId(), remaining.get(1).getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_MEMBER_MINIMUM_REQUIRED"));
        assertThat(teamMemberRepository.countByTeamId(team.getId())).isEqualTo(3);
        assertThat(auditCount("MEMBER_REMOVED")).isEqualTo(2);
        assertThat(auditText("MEMBER_REMOVED", "new_value")).isNull();

        mockMvc.perform(withCsrf(delete("/api/v1/admin/teams/{teamId}/members/{memberId}", team.getId(), UUID.randomUUID())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));
        mockMvc.perform(withCsrf(post("/api/v1/admin/teams/{teamId}/members", UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Ghost\",\"email\":\"ghost@example.com\",\"phone\":\"+216 20 000 000\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));
    }

    @Test
    void concurrentMemberAddsRespectMaximum() throws Exception {
        Team team = seedTeam(
                "Team Mushroom",
                member("Mario Rossi", "mario@example.com"),
                member("Luigi Bianchi", "luigi@example.com"),
                member("Peach Moreau", "peach@example.com"),
                member("Toad", "toad@example.com"));
        AdminPrincipal principal = principal();

        List<String> outcomes = runConcurrently(
                () -> addMemberOutcome(team.getId(), new AdminTeamMemberRequest("Yoshi", "yoshi@example.com", null, "+216 20 000 000"), principal),
                () -> addMemberOutcome(team.getId(), new AdminTeamMemberRequest("Bowser", "bowser@example.com", null, "+216 20 000 000"), principal));

        assertThat(outcomes).containsExactlyInAnyOrder("OK", "TEAM_MEMBER_LIMIT_REACHED");
        assertThat(teamMemberRepository.countByTeamId(team.getId())).isEqualTo(5);
        assertThat(auditCount("MEMBER_ADDED")).isEqualTo(1);
    }

    @Test
    void concurrentMemberRemovalsRespectMinimum() throws Exception {
        Team team = seedTeam(
                "Team Mushroom",
                member("Mario Rossi", "mario@example.com"),
                member("Luigi Bianchi", "luigi@example.com"),
                member("Peach Moreau", "peach@example.com"),
                member("Toad", "toad@example.com"));
        List<TeamMember> members = teamMemberRepository.findByTeamIdOrderByCreatedAtAscIdAsc(team.getId());
        UUID firstId = members.get(0).getId();
        UUID secondId = members.get(1).getId();
        AdminPrincipal principal = principal();

        List<String> outcomes = runConcurrently(
                () -> removeMemberOutcome(team.getId(), firstId, principal),
                () -> removeMemberOutcome(team.getId(), secondId, principal));

        assertThat(outcomes).containsExactlyInAnyOrder("OK", "TEAM_MEMBER_MINIMUM_REQUIRED");
        assertThat(teamMemberRepository.countByTeamId(team.getId())).isEqualTo(3);
        assertThat(auditCount("MEMBER_REMOVED")).isEqualTo(1);
    }

    @Test
    void rejectsUnauthenticatedParticipantAndCsrfInvalidRequests() throws Exception {
        mockMvc.perform(get("/api/v1/admin/teams"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        Team team = seedTeam(
                "Team Mushroom",
                member("Mario Rossi", "mario@example.com"),
                member("Luigi Bianchi", "luigi@example.com"),
                member("Peach Moreau", "peach@example.com"));
        String participantToken = participantSessionService.create(team.getId());
        mockMvc.perform(get("/api/v1/admin/teams").cookie(new Cookie("PARTICIPANT_SESSION", participantToken)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mockMvc.perform(patch("/api/v1/admin/teams/{teamId}", team.getId())
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"No CSRF\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mockMvc.perform(withCsrf(patch("/api/v1/admin/teams/{teamId}", team.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"With CSRF\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("With CSRF"));
    }

    @Test
    void listsPhaseMetadataAndTeamPhaseAccess() throws Exception {
        mockMvc.perform(get("/api/v1/admin/phases").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].code").value("REGISTER"))
                .andExpect(jsonPath("$[0].maxScore").value(nullValue()))
                .andExpect(jsonPath("$[0].controllable").value(false))
                .andExpect(jsonPath("$[1].code").value("PROBLEM"))
                .andExpect(jsonPath("$[1].maxScore").value(20))
                .andExpect(jsonPath("$[1].controllable").value(true))
                .andExpect(jsonPath("$[2].code").value("IDEATE_BUILD"))
                .andExpect(jsonPath("$[2].maxScore").value(20))
                .andExpect(jsonPath("$[3].code").value("PITCH"))
                .andExpect(jsonPath("$[3].maxScore").value(60));

        Team team = seedTeam(
                "Team Mushroom",
                member("Mario Rossi", "mario@example.com"),
                member("Luigi Bianchi", "luigi@example.com"),
                member("Peach Moreau", "peach@example.com"));
        mockMvc.perform(get("/api/v1/admin/teams/{teamId}/phase-access", team.getId()).cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].phaseCode").value("PROBLEM"))
                .andExpect(jsonPath("$[0].unlocked").value(false))
                .andExpect(jsonPath("$[1].phaseCode").value("IDEATE_BUILD"))
                .andExpect(jsonPath("$[2].phaseCode").value("PITCH"));

        mockMvc.perform(get("/api/v1/admin/teams/{teamId}/phase-access", UUID.randomUUID()).cookie(adminCookie))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));
    }

    @Test
    void unlocksAndLocksPhasesIndependentlyWithAuditAndParticipantVisibility() throws Exception {
        Team team = seedTeam(
                "Team Mushroom",
                member("Mario Rossi", "mario@example.com"),
                member("Luigi Bianchi", "luigi@example.com"),
                member("Peach Moreau", "peach@example.com"));

        mockMvc.perform(withCsrf(put("/api/v1/admin/teams/{teamId}/phases/PITCH/access", team.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unlocked\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phaseCode").value("PITCH"))
                .andExpect(jsonPath("$.unlocked").value(true))
                .andExpect(jsonPath("$.unlockedAt").isString())
                .andExpect(jsonPath("$.updatedByAdminId").value(adminId.toString()));

        mockMvc.perform(withCsrf(put("/api/v1/admin/teams/{teamId}/phases/PROBLEM/access", team.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unlocked\":true}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/admin/teams/{teamId}/phase-access", team.getId()).cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].phaseCode").value("PROBLEM"))
                .andExpect(jsonPath("$[0].unlocked").value(true))
                .andExpect(jsonPath("$[1].phaseCode").value("IDEATE_BUILD"))
                .andExpect(jsonPath("$[1].unlocked").value(false))
                .andExpect(jsonPath("$[2].phaseCode").value("PITCH"))
                .andExpect(jsonPath("$[2].unlocked").value(true));

        String participantToken = participantSessionService.create(team.getId());
        mockMvc.perform(get("/api/v1/participant/me").cookie(new Cookie("PARTICIPANT_SESSION", participantToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phases.PROBLEM.unlocked").value(true))
                .andExpect(jsonPath("$.phases.IDEATE_BUILD.unlocked").value(false))
                .andExpect(jsonPath("$.phases.PITCH.unlocked").value(true));

        mockMvc.perform(withCsrf(put("/api/v1/admin/teams/{teamId}/phases/PITCH/access", team.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unlocked\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unlocked").value(false))
                .andExpect(jsonPath("$.unlockedAt").value(nullValue()));

        assertThat(auditCount("PHASE_UNLOCKED")).isEqualTo(2);
        assertThat(auditCount("PHASE_LOCKED")).isEqualTo(1);
        assertThat(auditActor("PHASE_UNLOCKED")).isEqualTo(adminId);
        assertThat((Boolean) JsonPath.read(auditText("PHASE_LOCKED", "old_value"), "$.unlocked"))
                .isTrue();
        assertThat((Boolean) JsonPath.read(auditText("PHASE_LOCKED", "new_value"), "$.unlocked"))
                .isFalse();

        mockMvc.perform(withCsrf(put("/api/v1/admin/teams/{teamId}/phases/PITCH/access", team.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unlocked\":false}"))
                .andExpect(status().isOk());
        assertThat(auditCount("PHASE_LOCKED")).isEqualTo(1);

        mockMvc.perform(withCsrf(put("/api/v1/admin/teams/{teamId}/phases/REGISTER/access", team.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unlocked\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PHASE_NOT_CONTROLLABLE"));
        mockMvc.perform(withCsrf(put("/api/v1/admin/teams/{teamId}/phases/UNKNOWN/access", team.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unlocked\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PHASE"));
        mockMvc.perform(withCsrf(put("/api/v1/admin/teams/{teamId}/phases/PROBLEM/access", UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unlocked\":true}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));
    }

    @Test
    void bulkUnlockSelectedTeamsCountsOnlyNewlyUnlockedTeams() throws Exception {
        Team first = seedTeam("Team Mushroom", member("Mario", "mario@example.com"), member("Luigi", "luigi@example.com"), member("Peach", "peach@example.com"));
        Team second = seedTeam("Team Star", member("Toad", "toad@example.com"), member("Yoshi", "yoshi@example.com"), member("Birdo", "birdo@example.com"));
        Team third = seedTeam("Team Flower", member("Rosalina", "rosalina@example.com"), member("Daisy", "daisy@example.com"), member("Waluigi", "waluigi@example.com"));
        setPhaseUnlocked(first.getId(), PhaseCode.PROBLEM, true);

        mockMvc.perform(withCsrf(post("/api/v1/admin/phases/PROBLEM/access/bulk-unlock"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "teamIds": ["%s", "%s"],
                                  "allTeams": false,
                                  "expectedAffectedCount": 1
                                }
                                """.formatted(first.getId(), second.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phaseCode").value("PROBLEM"))
                .andExpect(jsonPath("$.allTeams").value(false))
                .andExpect(jsonPath("$.affectedCount").value(1))
                .andExpect(jsonPath("$.affectedTeamIds[0]").value(second.getId().toString()));

        assertThat(phaseUnlocked(first.getId(), PhaseCode.PROBLEM)).isTrue();
        assertThat(phaseUnlocked(second.getId(), PhaseCode.PROBLEM)).isTrue();
        assertThat(phaseUnlocked(third.getId(), PhaseCode.PROBLEM)).isFalse();
        assertThat(auditCount("PHASE_UNLOCKED")).isEqualTo(1);
        assertThat(auditCount("PHASE_BULK_UNLOCKED")).isEqualTo(1);
        String bulkMetadata = auditText("PHASE_BULK_UNLOCKED", "metadata");
        assertThat((Boolean) JsonPath.read(bulkMetadata, "$.allTeams")).isFalse();
        assertThat((Integer) JsonPath.read(bulkMetadata, "$.expectedAffectedCount")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(bulkMetadata, "$.affectedCount")).isEqualTo(1);
        assertThat((Boolean) JsonPath.read(auditText("PHASE_UNLOCKED", "metadata"), "$.bulk")).isTrue();

        mockMvc.perform(withCsrf(post("/api/v1/admin/phases/PROBLEM/access/bulk-unlock"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "teamIds": ["%s"],
                                  "allTeams": false,
                                  "expectedAffectedCount": 0
                                }
                                """.formatted(third.getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BULK_COUNT_MISMATCH"))
                .andExpect(jsonPath("$.currentAffectedCount").value(1))
                .andExpect(jsonPath("$.phaseCode").value("PROBLEM"));
        assertThat(phaseUnlocked(third.getId(), PhaseCode.PROBLEM)).isFalse();
        assertThat(auditCount("PHASE_BULK_UNLOCKED")).isEqualTo(1);

        mockMvc.perform(withCsrf(post("/api/v1/admin/phases/PROBLEM/access/bulk-unlock"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "teamIds": ["%s"],
                                  "allTeams": false,
                                  "expectedAffectedCount": 0
                                }
                                """.formatted(first.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedCount").value(0));
        assertThat(auditCount("PHASE_BULK_UNLOCKED")).isEqualTo(1);

        mockMvc.perform(withCsrf(post("/api/v1/admin/phases/PROBLEM/access/bulk-unlock"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "teamIds": ["%s"],
                                  "allTeams": false,
                                  "expectedAffectedCount": 1
                                }
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));
    }

    @Test
    void bulkUnlockAllTeamsUsesLockedCountAndValidatesScope() throws Exception {
        Team first = seedTeam("Team Mushroom", member("Mario", "mario@example.com"), member("Luigi", "luigi@example.com"), member("Peach", "peach@example.com"));
        Team second = seedTeam("Team Star", member("Toad", "toad@example.com"), member("Yoshi", "yoshi@example.com"), member("Birdo", "birdo@example.com"));
        setPhaseUnlocked(first.getId(), PhaseCode.PROBLEM, true);

        mockMvc.perform(withCsrf(post("/api/v1/admin/phases/PROBLEM/access/bulk-unlock"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allTeams\":true,\"expectedAffectedCount\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allTeams").value(true))
                .andExpect(jsonPath("$.affectedCount").value(1))
                .andExpect(jsonPath("$.affectedTeamIds[0]").value(second.getId().toString()));

        mockMvc.perform(withCsrf(post("/api/v1/admin/phases/PROBLEM/access/bulk-unlock"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allTeams\":true,\"expectedAffectedCount\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BULK_COUNT_MISMATCH"))
                .andExpect(jsonPath("$.currentAffectedCount").value(0));

        mockMvc.perform(withCsrf(post("/api/v1/admin/phases/PROBLEM/access/bulk-unlock"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allTeams\":true,\"teamIds\":[\"" + first.getId() + "\"],\"expectedAffectedCount\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BULK_SCOPE_INVALID"));
        mockMvc.perform(withCsrf(post("/api/v1/admin/phases/PROBLEM/access/bulk-unlock"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allTeams\":false,\"expectedAffectedCount\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BULK_SCOPE_INVALID"));
        mockMvc.perform(withCsrf(post("/api/v1/admin/phases/REGISTER/access/bulk-unlock"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allTeams\":true,\"expectedAffectedCount\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PHASE_NOT_CONTROLLABLE"));
    }

    @Test
    void bulkUnlockMismatchIsAtomic() throws Exception {
        Team first = seedTeam("Team Mushroom", member("Mario", "mario@example.com"), member("Luigi", "luigi@example.com"), member("Peach", "peach@example.com"));
        Team second = seedTeam("Team Star", member("Toad", "toad@example.com"), member("Yoshi", "yoshi@example.com"), member("Birdo", "birdo@example.com"));

        mockMvc.perform(withCsrf(post("/api/v1/admin/phases/PROBLEM/access/bulk-unlock"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "teamIds": ["%s", "%s"],
                                  "allTeams": false,
                                  "expectedAffectedCount": 1
                                }
                                """.formatted(first.getId(), second.getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BULK_COUNT_MISMATCH"))
                .andExpect(jsonPath("$.currentAffectedCount").value(2));

        assertThat(phaseUnlocked(first.getId(), PhaseCode.PROBLEM)).isFalse();
        assertThat(phaseUnlocked(second.getId(), PhaseCode.PROBLEM)).isFalse();
        assertThat(auditCount("PHASE_UNLOCKED")).isZero();
        assertThat(auditCount("PHASE_BULK_UNLOCKED")).isZero();
    }

    @Test
    void requiresAdminAndCsrfForPhaseMutations() throws Exception {
        mockMvc.perform(get("/api/v1/admin/phases"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        Team team = seedTeam("Team Mushroom", member("Mario", "mario@example.com"), member("Luigi", "luigi@example.com"), member("Peach", "peach@example.com"));
        String participantToken = participantSessionService.create(team.getId());
        mockMvc.perform(get("/api/v1/admin/phases").cookie(new Cookie("PARTICIPANT_SESSION", participantToken)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mockMvc.perform(put("/api/v1/admin/teams/{teamId}/phases/PROBLEM/access", team.getId())
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unlocked\":true}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mockMvc.perform(withCsrf(put("/api/v1/admin/teams/{teamId}/phases/PROBLEM/access", team.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unlocked\":true}"))
                .andExpect(status().isOk());
    }

    private void cleanDatabase() {
        jdbcTemplate.execute("DELETE FROM audit_logs");
        jdbcTemplate.execute("DELETE FROM spring_session_attributes");
        jdbcTemplate.execute("DELETE FROM spring_session");
        jdbcTemplate.execute("DELETE FROM participant_sessions");
        jdbcTemplate.execute("DELETE FROM email_deliveries");
        jdbcTemplate.execute("DELETE FROM team_phase_access");
        jdbcTemplate.execute("DELETE FROM team_members");
        jdbcTemplate.execute("DELETE FROM teams");
        jdbcTemplate.execute("DELETE FROM admins");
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

    private Team seedTeam(String name, MemberSeed... members) {
        Team team = new Team(name, "hash-" + shortId(), null);
        teamRepository.saveAndFlush(team);
        List<TeamMember> teamMembers = Arrays.stream(members)
                .map(member -> new TeamMember(team.getId(), member.fullName(), member.email(), member.university(), "+216 20 000 000"))
                .toList();
        teamMemberRepository.saveAllAndFlush(teamMembers);
        List<TeamPhaseAccess> accesses = new ArrayList<>();
        for (PhaseCode phaseCode : PhaseCode.values()) {
            accesses.add(new TeamPhaseAccess(team.getId(), phaseCode));
        }
        teamPhaseAccessRepository.saveAllAndFlush(accesses);
        return team;
    }

    private MemberSeed member(String fullName, String email) {
        return new MemberSeed(fullName, email, null);
    }

    private void setPhaseUnlocked(UUID teamId, PhaseCode phaseCode, boolean unlocked) {
        TeamPhaseAccess access = teamPhaseAccessRepository
                .findByTeamIdAndPhaseCode(teamId, phaseCode.name())
                .orElseThrow();
        access.setUnlocked(unlocked, adminId, Instant.now());
        teamPhaseAccessRepository.saveAndFlush(access);
    }

    private boolean phaseUnlocked(UUID teamId, PhaseCode phaseCode) {
        return teamPhaseAccessRepository.findByTeamIdAndPhaseCode(teamId, phaseCode.name())
                .orElseThrow()
                .isUnlocked();
    }

    private AdminPrincipal principal() {
        return new AdminPrincipal(adminId, ADMIN_EMAIL, "Test Admin");
    }

    private String addMemberOutcome(UUID teamId, AdminTeamMemberRequest request, AdminPrincipal principal) {
        try {
            adminTeamService.addMember(teamId, request, principal);
            return "OK";
        } catch (ApiException exception) {
            return exception.getCode();
        }
    }

    private String removeMemberOutcome(UUID teamId, UUID memberId, AdminPrincipal principal) {
        try {
            adminTeamService.removeMember(teamId, memberId, principal);
            return "OK";
        } catch (ApiException exception) {
            return exception.getCode();
        }
    }

    private List<String> runConcurrently(Callable<String> first, Callable<String> second) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<String> firstFuture = executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return first.call();
            });
            Future<String> secondFuture = executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return second.call();
            });
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            return List.of(
                    firstFuture.get(15, TimeUnit.SECONDS),
                    secondFuture.get(15, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    private int auditCount(String action) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = ?", Integer.class, action);
        return count == null ? 0 : count;
    }

    private UUID auditActor(String action) {
        return jdbcTemplate.queryForObject(
                "SELECT actor_admin_id FROM audit_logs WHERE action = ? ORDER BY id DESC LIMIT 1",
                UUID.class,
                action);
    }

    private String auditText(String action, String column) {
        return jdbcTemplate.queryForObject(
                "SELECT " + column + "::text FROM audit_logs WHERE action = ? ORDER BY id DESC LIMIT 1",
                String.class,
                action);
    }

    private String shortId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private record MemberSeed(String fullName, String email, String university) {
    }

    private record CsrfResult(Cookie sessionCookie, Cookie csrfCookie, String token) {
    }
}
