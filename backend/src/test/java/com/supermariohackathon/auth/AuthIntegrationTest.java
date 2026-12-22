package com.supermariohackathon.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.supermariohackathon.admin.auth.application.AdminBootstrap;
import com.supermariohackathon.config.SecurityProperties;
import com.supermariohackathon.entity.Admin;
import com.supermariohackathon.entity.PhaseCode;
import com.supermariohackathon.entity.Team;
import com.supermariohackathon.entity.TeamPhaseAccess;
import com.supermariohackathon.repository.AdminRepository;
import com.supermariohackathon.repository.TeamPhaseAccessRepository;
import com.supermariohackathon.repository.TeamRepository;
import com.supermariohackathon.security.RateLimitService;
import com.supermariohackathon.security.TeamCodeCrypto;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = {
        "app.email.auto-dispatch=false",
        "app.email.scheduler-enabled=false",
        "app.security.team-code-pepper=test-pepper-with-at-least-32-characters-long",
        "app.security.team-code-encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "app.security.admin-login-max-attempts=3",
        "app.security.admin-login-rate-limit-window=1m",
        "app.security.participant-verify-max-attempts=3",
        "app.security.participant-verify-rate-limit-window=1m"
})
@AutoConfigureMockMvc
@Testcontainers
class AuthIntegrationTest {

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
    private TeamPhaseAccessRepository teamPhaseAccessRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private TeamCodeCrypto teamCodeCrypto;

    @Autowired
    private RateLimitService rateLimitService;

    @DynamicPropertySource
    static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @BeforeEach
    void cleanDatabase() {
        rateLimitService.clear();
        jdbcTemplate.execute("DELETE FROM spring_session_attributes");
        jdbcTemplate.execute("DELETE FROM spring_session");
        jdbcTemplate.execute("DELETE FROM participant_sessions");
        jdbcTemplate.execute("DELETE FROM team_phase_access");
        jdbcTemplate.execute("DELETE FROM team_members");
        jdbcTemplate.execute("DELETE FROM email_deliveries");
        jdbcTemplate.execute("DELETE FROM teams");
        jdbcTemplate.execute("DELETE FROM admins");
        adminRepository.save(new Admin(ADMIN_EMAIL, passwordEncoder.encode(ADMIN_PASSWORD), "Test Admin"));
    }

    @Test
    void bootstrapCreatesAdminOnceWithHashedPassword() {
        SecurityProperties properties = new SecurityProperties(
                "test-pepper-with-at-least-32-characters-long",
                "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
                "Bootstrap@Example.com",
                "bootstrap-password",
                false,
                Duration.ofDays(30),
                10,
                Duration.ofMinutes(5),
                100,
                Duration.ofMinutes(5),
                10,
                Duration.ofMinutes(5));
        AdminBootstrap bootstrap = new AdminBootstrap(adminRepository, passwordEncoder, properties);

        bootstrap.run(null);
        bootstrap.run(null);

        Admin created = adminRepository.findByEmailIgnoreCase("bootstrap@example.com").orElseThrow();
        assertThat(created.isActive()).isTrue();
        assertThat(created.getPasswordHash()).isNotEqualTo("bootstrap-password");
        assertThat(passwordEncoder.matches("bootstrap-password", created.getPasswordHash())).isTrue();
        assertThat(adminRepository.findAll()).hasSize(2);
    }

    @Test
    void adminCanLoginUsePersistentJdbcSessionAndLogout() throws Exception {
        MvcResult login = performAdminLogin(ADMIN_EMAIL, ADMIN_PASSWORD, "192.0.2.10");
        assertThat(login.getResponse().getStatus()).isEqualTo(200);
        assertThat(login.getResponse().getContentAsString())
                .contains("\"email\":\"admin@example.com\"")
                .contains("\"displayName\":\"Test Admin\"");

        Cookie sessionCookie = login.getResponse().getCookie("ADMIN_SESSION");
        assertThat(sessionCookie).isNotNull();
        assertThat(sessionCookie.isHttpOnly()).isTrue();

        mockMvc.perform(get("/api/v1/admin/auth/me").cookie(sessionCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(ADMIN_EMAIL))
                .andExpect(jsonPath("$.displayName").value("Test Admin"));

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM spring_session", Integer.class))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT principal_name FROM spring_session", String.class))
                .isEqualTo(ADMIN_EMAIL);

        Csrf csrf = csrf();
        mockMvc.perform(post("/api/v1/admin/auth/logout")
                        .cookie(sessionCookie, csrf.cookie())
                        .header(csrf.headerName(), csrf.token()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/admin/auth/me").cookie(sessionCookie))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM spring_session", Integer.class))
                .isZero();
    }

    @Test
    void adminLoginRejectsInvalidCredentialsAndInactiveAccounts() throws Exception {
        MvcResult wrongPassword = performAdminLogin(ADMIN_EMAIL, "wrong-password", "192.0.2.11");
        assertThat(wrongPassword.getResponse().getStatus()).isEqualTo(401);
        assertThat(wrongPassword.getResponse().getContentAsString()).contains("\"code\":\"INVALID_CREDENTIALS\"");

        MvcResult unknownEmail = performAdminLogin("unknown@example.com", ADMIN_PASSWORD, "192.0.2.12");
        assertThat(unknownEmail.getResponse().getStatus()).isEqualTo(401);
        assertThat(unknownEmail.getResponse().getContentAsString()).contains("\"code\":\"INVALID_CREDENTIALS\"");

        Admin inactive = new Admin("inactive@example.com", passwordEncoder.encode(ADMIN_PASSWORD), "Inactive");
        inactive.deactivate();
        adminRepository.save(inactive);

        MvcResult inactiveLogin = performAdminLogin("inactive@example.com", ADMIN_PASSWORD, "192.0.2.13");
        assertThat(inactiveLogin.getResponse().getStatus()).isEqualTo(401);
        assertThat(inactiveLogin.getResponse().getContentAsString()).contains("\"code\":\"INVALID_CREDENTIALS\"");
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM spring_session", Integer.class)).isZero();
    }

    @Test
    void adminLoginIsRateLimitedAfterConfiguredAttempts() throws Exception {
        for (int attempt = 0; attempt < 3; attempt++) {
            MvcResult result = performAdminLogin(ADMIN_EMAIL, "wrong-password", "192.0.2.14");
            assertThat(result.getResponse().getStatus()).isEqualTo(401);
        }

        MvcResult limited = performAdminLogin(ADMIN_EMAIL, ADMIN_PASSWORD, "192.0.2.14");
        assertThat(limited.getResponse().getStatus()).isEqualTo(429);
        assertThat(limited.getResponse().getContentAsString()).contains("\"code\":\"RATE_LIMITED\"");
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM spring_session", Integer.class)).isZero();
    }

    @Test
    void participantVerificationCreatesHashedDeviceSessionAndReturnsState() throws Exception {
        Team team = createTeam("Team Mushroom", "123456");

        MvcResult result = performVerify("123456", "192.0.2.20");
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        String body = result.getResponse().getContentAsString();
        assertThat(body)
                .contains(team.getId().toString())
                .contains("\"name\":\"Team Mushroom\"")
                .contains("\"PROBLEM\":{\"unlocked\":false}")
                .contains("\"IDEATE_BUILD\":{\"unlocked\":false}")
                .contains("\"PITCH\":{\"unlocked\":false}")
                .doesNotContain("123456");

        Cookie sessionCookie = result.getResponse().getCookie("PARTICIPANT_SESSION");
        assertThat(sessionCookie).isNotNull();
        assertThat(sessionCookie.isHttpOnly()).isTrue();
        assertThat(sessionCookie.getValue()).isNotBlank();
        assertThat(result.getResponse().getHeader("Set-Cookie"))
                .contains("PARTICIPANT_SESSION=")
                .contains("HttpOnly")
                .contains("SameSite=Lax")
                .contains("Path=/")
                .contains("Max-Age=");

        String storedHash = jdbcTemplate.queryForObject(
                "SELECT token_hash FROM participant_sessions WHERE team_id = ?", String.class, team.getId());
        assertThat(storedHash).hasSize(64).isNotEqualTo(sessionCookie.getValue());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM participant_sessions WHERE team_id = ? AND revoked_at IS NULL",
                Integer.class,
                team.getId())).isEqualTo(1);

        mockMvc.perform(get("/api/v1/participant/me").cookie(sessionCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.team.id").value(team.getId().toString()))
                .andExpect(jsonPath("$.phases.PROBLEM.unlocked").value(false));

        jdbcTemplate.update(
                "UPDATE team_phase_access SET is_unlocked = TRUE, unlocked_at = now() "
                        + "WHERE team_id = ? AND phase_code = 'PROBLEM'",
                team.getId());
        mockMvc.perform(get("/api/v1/participant/me").cookie(sessionCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phases.PROBLEM.unlocked").value(true))
                .andExpect(jsonPath("$.phases.IDEATE_BUILD.unlocked").value(false));
    }

    @Test
    void participantVerificationRejectsUnknownCodeAndRateLimitsAttempts() throws Exception {
        createTeam("Team Star", "654321");

        MvcResult invalid = performVerify("000000", "192.0.2.30");
        assertThat(invalid.getResponse().getStatus()).isEqualTo(401);
        assertThat(invalid.getResponse().getContentAsString()).contains("\"code\":\"INVALID_TEAM_CODE\"");
        assertThat(invalid.getResponse().getCookie("PARTICIPANT_SESSION")).isNull();

        assertThat(performVerify("000001", "192.0.2.30").getResponse().getStatus()).isEqualTo(401);
        assertThat(performVerify("000002", "192.0.2.30").getResponse().getStatus()).isEqualTo(401);

        MvcResult limited = performVerify("654321", "192.0.2.30");
        assertThat(limited.getResponse().getStatus()).isEqualTo(429);
        assertThat(limited.getResponse().getContentAsString()).contains("\"code\":\"RATE_LIMITED\"");
        assertThat(limited.getResponse().getCookie("PARTICIPANT_SESSION")).isNull();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM participant_sessions", Integer.class)).isZero();
    }

    @Test
    void participantVerificationRejectsInvalidCodeFormatWithoutCreatingSession() throws Exception {
        createTeam("Team Flower", "123456");

        MvcResult tooShort = performVerify("12345", "192.0.2.31");
        assertThat(tooShort.getResponse().getStatus()).isEqualTo(400);
        assertThat(tooShort.getResponse().getContentAsString()).contains("\"code\":\"VALIDATION_FAILED\"");

        MvcResult nonNumeric = performVerify("abcdef", "192.0.2.31");
        assertThat(nonNumeric.getResponse().getStatus()).isEqualTo(400);
        assertThat(nonNumeric.getResponse().getContentAsString()).contains("\"code\":\"VALIDATION_FAILED\"");

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM participant_sessions", Integer.class)).isZero();
    }

    @Test
    void participantSessionsSupportMultipleDevicesAndIndependentLogout() throws Exception {
        createTeam("Team Yoshi", "111111");

        MvcResult first = performVerify("111111", "192.0.2.40");
        MvcResult second = performVerify("111111", "192.0.2.41");
        Cookie firstCookie = first.getResponse().getCookie("PARTICIPANT_SESSION");
        Cookie secondCookie = second.getResponse().getCookie("PARTICIPANT_SESSION");
        assertThat(firstCookie).isNotNull();
        assertThat(secondCookie).isNotNull();
        assertThat(firstCookie.getValue()).isNotEqualTo(secondCookie.getValue());
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM participant_sessions", Integer.class))
                .isEqualTo(2);

        Csrf csrf = csrf();
        mockMvc.perform(post("/api/v1/participant/auth/logout")
                        .cookie(firstCookie, csrf.cookie())
                        .header(csrf.headerName(), csrf.token()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/participant/me").cookie(firstCookie))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/participant/me").cookie(secondCookie))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM participant_sessions WHERE revoked_at IS NOT NULL", Integer.class))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM participant_sessions WHERE revoked_at IS NULL", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void logoutRequiresCsrfToken() throws Exception {
        createTeam("Team Luigi", "222222");
        Cookie participantCookie = performVerify("222222", "192.0.2.50")
                .getResponse()
                .getCookie("PARTICIPANT_SESSION");

        mockMvc.perform(post("/api/v1/participant/auth/logout").cookie(participantCookie))
                .andExpect(status().isForbidden());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM participant_sessions WHERE revoked_at IS NOT NULL", Integer.class))
                .isZero();

        Cookie adminCookie = performAdminLogin(ADMIN_EMAIL, ADMIN_PASSWORD, "192.0.2.51")
                .getResponse()
                .getCookie("ADMIN_SESSION");
        mockMvc.perform(post("/api/v1/admin/auth/logout").cookie(adminCookie))
                .andExpect(status().isForbidden());
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM spring_session", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void adminAndParticipantRolesAreIsolated() throws Exception {
        mockMvc.perform(get("/api/v1/admin/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mockMvc.perform(get("/api/v1/participant/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        createTeam("Team Peach", "333333");
        Cookie participantCookie = performVerify("333333", "192.0.2.60")
                .getResponse()
                .getCookie("PARTICIPANT_SESSION");
        Cookie adminCookie = performAdminLogin(ADMIN_EMAIL, ADMIN_PASSWORD, "192.0.2.61")
                .getResponse()
                .getCookie("ADMIN_SESSION");

        mockMvc.perform(get("/api/v1/admin/auth/me").cookie(participantCookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(get("/api/v1/participant/me").cookie(adminCookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void adminCanListAndRevokeParticipantSessionsWithinTeamScope() throws Exception {
        Team teamA = createTeam("Team A", "444444");
        Team teamB = createTeam("Team B", "555555");
        Cookie participantA = performVerify("444444", "192.0.2.70")
                .getResponse()
                .getCookie("PARTICIPANT_SESSION");
        Cookie participantB = performVerify("555555", "192.0.2.71")
                .getResponse()
                .getCookie("PARTICIPANT_SESSION");
        MvcResult adminLogin = performAdminLogin(ADMIN_EMAIL, ADMIN_PASSWORD, "192.0.2.72");
        Cookie adminCookie = adminLogin.getResponse().getCookie("ADMIN_SESSION");
        String adminId = JsonPath.read(adminLogin.getResponse().getContentAsString(), "$.id");

        String sessionsA = mockMvc.perform(get("/api/v1/admin/teams/{teamId}/sessions", teamA.getId())
                        .cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].active").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String sessionsB = mockMvc.perform(get("/api/v1/admin/teams/{teamId}/sessions", teamB.getId())
                        .cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String sessionAId = JsonPath.read(sessionsA, "$[0].id");
        String sessionBId = JsonPath.read(sessionsB, "$[0].id");

        Csrf csrf = csrf();
        mockMvc.perform(delete("/api/v1/admin/teams/{teamId}/sessions/{sessionId}", teamA.getId(), sessionBId)
                        .cookie(adminCookie, csrf.cookie())
                        .header(csrf.headerName(), csrf.token()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_FOUND"));

        mockMvc.perform(delete("/api/v1/admin/teams/{teamId}/sessions/{sessionId}", teamA.getId(), sessionAId)
                        .cookie(adminCookie, csrf.cookie())
                        .header(csrf.headerName(), csrf.token()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/participant/me").cookie(participantA))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/participant/me").cookie(participantB))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT revoked_by_admin_id FROM participant_sessions WHERE id = ?",
                UUID.class,
                UUID.fromString(sessionAId)))
                .isEqualTo(UUID.fromString(adminId));
    }

    private MvcResult performAdminLogin(String email, String password, String clientIp) throws Exception {
        String body = """
                {"email":"%s","password":"%s"}
                """.formatted(email, password);
        return mockMvc.perform(post("/api/v1/admin/auth/login")
                        .with(remoteAddr(clientIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn();
    }

    private MvcResult performVerify(String code, String clientIp) throws Exception {
        return mockMvc.perform(post("/api/v1/participant/auth/verify")
                        .with(remoteAddr(clientIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\"}"))
                .andReturn();
    }

    private Team createTeam(String name, String code) {
        Team team = teamRepository.save(new Team(name, teamCodeCrypto.hash(code), teamCodeCrypto.encrypt(code)));
        for (PhaseCode phase : PhaseCode.values()) {
            teamPhaseAccessRepository.save(new TeamPhaseAccess(team.getId(), phase));
        }
        return team;
    }

    private Csrf csrf() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn();
        String response = result.getResponse().getContentAsString();
        String headerName = JsonPath.read(response, "$.headerName");
        String token = JsonPath.read(response, "$.token");
        Cookie cookie = result.getResponse().getCookie("XSRF-TOKEN");
        assertThat(cookie).isNotNull();
        return new Csrf(headerName, token, cookie);
    }

    private static RequestPostProcessor remoteAddr(String clientIp) {
        return request -> {
            request.setRemoteAddr(clientIp);
            return request;
        };
    }

    private record Csrf(String headerName, String token, Cookie cookie) {
    }
}
