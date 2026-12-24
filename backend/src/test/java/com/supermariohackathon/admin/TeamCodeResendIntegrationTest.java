package com.supermariohackathon.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.supermariohackathon.entity.Admin;
import com.supermariohackathon.repository.AdminRepository;
import com.supermariohackathon.security.RateLimitService;
import com.supermariohackathon.security.TeamCodeCrypto;
import jakarta.servlet.http.Cookie;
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
class TeamCodeResendIntegrationTest {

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
    private PasswordEncoder passwordEncoder;

    @Autowired
    private RateLimitService rateLimitService;

    @Autowired
    private TeamCodeCrypto teamCodeCrypto;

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
        adminRepository.saveAndFlush(new Admin(ADMIN_EMAIL, passwordEncoder.encode(ADMIN_PASSWORD), "Test Admin"));
        loginAdmin();
    }

    @Test
    void requeuesFailedDeliveriesAndAddsDeliveriesForNewMembers() throws Exception {
        UUID teamId = registerTeam("Team Resend", "resend");
        UUID failedDeliveryId = jdbcTemplate.queryForObject(
                "SELECT id FROM email_deliveries WHERE team_id = ?::uuid ORDER BY created_at LIMIT 1",
                UUID.class, teamId);
        jdbcTemplate.update("UPDATE email_deliveries SET status = 'FAILED', attempt_count = 5, "
                + "last_error = 'mailbox unavailable' WHERE id = ?::uuid", failedDeliveryId);

        mockMvc.perform(withCsrf(post("/api/v1/admin/teams/{teamId}/members", teamId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"New Member\",\"email\":\"new-resend@example.com\",\"phone\":\"+216 20 000 000\"}"))
                .andExpect(status().isCreated());

        mockMvc.perform(withCsrf(post("/api/v1/admin/teams/{teamId}/code/resend", teamId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teamId").value(teamId.toString()))
                .andExpect(jsonPath("$.codeGeneration").value(1))
                .andExpect(jsonPath("$.regenerated").value(false))
                .andExpect(jsonPath("$.queuedDeliveryCount").value(4));

        Map<String, Object> requeued = jdbcTemplate.queryForMap(
                "SELECT status, attempt_count, last_error FROM email_deliveries WHERE id = ?::uuid",
                failedDeliveryId);
        assertThat(requeued.get("status")).isEqualTo("PENDING");
        assertThat(((Number) requeued.get("attempt_count")).intValue()).isZero();
        assertThat(requeued.get("last_error")).isNull();
        Integer newMemberDeliveries = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM email_deliveries WHERE team_id = ?::uuid "
                        + "AND recipient_email = 'new-resend@example.com' AND status = 'PENDING'",
                Integer.class, teamId);
        assertThat(newMemberDeliveries).isEqualTo(1);
        Integer audits = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = 'CODE_RESENT' AND entity_id = ?",
                Integer.class, teamId.toString());
        assertThat(audits).isEqualTo(1);
    }

    @Test
    void doesNotResendToMembersAlreadySent() throws Exception {
        UUID teamId = registerTeam("Team Partial", "partial");
        UUID sentDeliveryId = jdbcTemplate.queryForObject(
                "SELECT id FROM email_deliveries WHERE team_id = ?::uuid ORDER BY created_at LIMIT 1",
                UUID.class, teamId);
        jdbcTemplate.update("UPDATE email_deliveries SET status = 'SENT', sent_at = now() WHERE id = ?::uuid",
                sentDeliveryId);

        mockMvc.perform(withCsrf(post("/api/v1/admin/teams/{teamId}/code/resend", teamId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.regenerated").value(false))
                .andExpect(jsonPath("$.queuedDeliveryCount").value(2));

        String status = jdbcTemplate.queryForObject(
                "SELECT status FROM email_deliveries WHERE id = ?::uuid", String.class, sentDeliveryId);
        assertThat(status).isEqualTo("SENT");
    }

    @Test
    void regeneratesCodeWhenCiphertextWasCleared() throws Exception {
        UUID teamId = registerTeam("Team Regenerate", "regen");
        byte[] ciphertext = jdbcTemplate.queryForObject(
                "SELECT verification_code_ciphertext FROM teams WHERE id = ?::uuid", byte[].class, teamId);
        String oldCode = teamCodeCrypto.decrypt(ciphertext);
        String oldHash = jdbcTemplate.queryForObject(
                "SELECT verification_code_hash FROM teams WHERE id = ?::uuid", String.class, teamId);
        jdbcTemplate.update("UPDATE email_deliveries SET status = 'SENT', sent_at = now() WHERE team_id = ?::uuid",
                teamId);
        jdbcTemplate.update("UPDATE teams SET verification_code_ciphertext = NULL WHERE id = ?::uuid", teamId);

        mockMvc.perform(withCsrf(post("/api/v1/admin/teams/{teamId}/code/resend", teamId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.codeGeneration").value(2))
                .andExpect(jsonPath("$.regenerated").value(true))
                .andExpect(jsonPath("$.queuedDeliveryCount").value(3));

        String newHash = jdbcTemplate.queryForObject(
                "SELECT verification_code_hash FROM teams WHERE id = ?::uuid", String.class, teamId);
        assertThat(newHash).isNotEqualTo(oldHash);
        Integer generationTwoDeliveries = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM email_deliveries WHERE team_id = ?::uuid "
                        + "AND code_generation = 2 AND status = 'PENDING'",
                Integer.class, teamId);
        assertThat(generationTwoDeliveries).isEqualTo(3);
        Integer audits = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = 'CODE_REGENERATED' AND entity_id = ?",
                Integer.class, teamId.toString());
        assertThat(audits).isEqualTo(1);

        mockMvc.perform(post("/api/v1/participant/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + oldCode + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TEAM_CODE"));

        byte[] newCiphertext = jdbcTemplate.queryForObject(
                "SELECT verification_code_ciphertext FROM teams WHERE id = ?::uuid", byte[].class, teamId);
        String newCode = teamCodeCrypto.decrypt(newCiphertext);
        mockMvc.perform(post("/api/v1/participant/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + newCode + "\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void requiresAdminCsrfAndKnownTeam() throws Exception {
        UUID teamId = registerTeam("Team Guarded", "guarded");

        MvcResult anonymousCsrf = mockMvc.perform(get("/api/v1/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn();
        String anonymousToken = JsonPath.read(anonymousCsrf.getResponse().getContentAsString(), "$.token");
        Cookie anonymousCsrfCookie = anonymousCsrf.getResponse().getCookie("XSRF-TOKEN");
        assertThat(anonymousCsrfCookie).isNotNull();
        mockMvc.perform(post("/api/v1/admin/teams/{teamId}/code/resend", teamId)
                        .cookie(anonymousCsrfCookie)
                        .header("X-XSRF-TOKEN", anonymousToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/admin/teams/{teamId}/code/resend", teamId).cookie(adminCookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(withCsrf(post("/api/v1/admin/teams/{teamId}/code/resend", UUID.randomUUID())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));
    }

    private UUID registerTeam(String name, String slug) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/registration/teams")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "members": [
                                    {"fullName": "Member A", "email": "a-%s@example.com", "phone": "+216 20 000 000"},
                                    {"fullName": "Member B", "email": "b-%s@example.com", "phone": "+216 20 000 000"},
                                    {"fullName": "Member C", "email": "c-%s@example.com", "phone": "+216 20 000 000"}
                                  ]
                                }
                                """.formatted(name, slug, slug, slug)))
                .andExpect(status().isCreated())
                .andReturn();
        String teamId = JsonPath.read(result.getResponse().getContentAsString(), "$.teamId");
        return UUID.fromString(teamId);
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
