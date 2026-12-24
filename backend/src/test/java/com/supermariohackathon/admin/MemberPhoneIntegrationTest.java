package com.supermariohackathon.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.supermariohackathon.entity.Admin;
import com.supermariohackathon.repository.AdminRepository;
import com.supermariohackathon.security.RateLimitService;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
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
class MemberPhoneIntegrationTest {

    private static final String ADMIN_EMAIL = "admin@example.com";
    private static final String ADMIN_PASSWORD = "correct-password";

    private static final String DEFAULT_PHONE = "+216 20 000 000";
    private static final List<String> INVALID_PHONE_FIELDS = List.of(
            "", "\"phone\":null", "\"phone\":\"   \"", "\"phone\":\"" + "1".repeat(31) + "\"");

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
    void registrationPersistsTrimmedPhones() throws Exception {
        UUID teamId = registerTeam("Team Phone", "phone", " +216 20 123 456 ");

        List<String> phones = jdbcTemplate.queryForList(
                "SELECT phone FROM team_members WHERE team_id = ?::uuid", String.class, teamId);
        assertThat(phones).containsExactlyInAnyOrder("+216 20 123 456", DEFAULT_PHONE, DEFAULT_PHONE);
    }

    @Test
    void registrationRejectsMissingBlankOrOversizedPhone() throws Exception {
        for (String phoneField : INVALID_PHONE_FIELDS) {
            mockMvc.perform(post("/api/v1/registration/teams")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(teamJson("Team Bad Phone", "bad", phoneField)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("members[0].phone"));
        }
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM teams", Long.class)).isZero();
    }

    @Test
    void universityStaysOptional() throws Exception {
        UUID teamId = registerTeam("Team No University", "nouni", "+216 20 123 456");

        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM team_members WHERE team_id = ?::uuid AND university IS NULL",
                Long.class, teamId)).isEqualTo(3);
    }

    @Test
    void adminAddsAndUpdatesMemberPhoneButCannotOmitIt() throws Exception {
        UUID teamId = registerTeam("Team Admin Phone", "adminphone", "+216 20 123 456");

        MvcResult added = mockMvc.perform(withCsrf(post("/api/v1/admin/teams/{teamId}/members", teamId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(memberJson("\"phone\":\"+216 99 888 777\"")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.phone").value("+216 99 888 777"))
                .andReturn();
        String memberId = JsonPath.read(added.getResponse().getContentAsString(), "$.id");

        mockMvc.perform(withCsrf(patch("/api/v1/admin/teams/{teamId}/members/{memberId}", teamId, memberId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(memberJson("\"phone\":\"+216 11 222 333\"")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("+216 11 222 333"));

        for (String phoneField : INVALID_PHONE_FIELDS) {
            mockMvc.perform(withCsrf(post("/api/v1/admin/teams/{teamId}/members", teamId))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(memberJson(phoneField)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("phone"));
            mockMvc.perform(withCsrf(patch("/api/v1/admin/teams/{teamId}/members/{memberId}", teamId, memberId))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(memberJson(phoneField)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("phone"));
        }

        assertThat(jdbcTemplate.queryForObject(
                "SELECT phone FROM team_members WHERE id = ?::uuid", String.class, memberId))
                .isEqualTo("+216 11 222 333");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT new_value->>'phone' FROM audit_logs WHERE action = 'MEMBER_UPDATED' AND entity_id = ?",
                String.class, memberId)).isEqualTo("+216 11 222 333");
    }

    @Test
    void databaseRejectsMissingOrBlankPhone() throws Exception {
        UUID teamId = registerTeam("Team Constraint", "constraint", "+216 20 123 456");

        for (String phone : new String[] {null, "  "}) {
            assertThatThrownBy(() -> jdbcTemplate.update(
                    "UPDATE team_members SET phone = ? WHERE team_id = ?::uuid", phone, teamId))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("chk_team_members_phone_required");
        }
    }

    @Test
    void teamDetailIncludesRegisteredPhones() throws Exception {
        UUID teamId = registerTeam("Team Detail Phone", "detailphone", "+216 55 111 222");

        mockMvc.perform(get("/api/v1/admin/teams/{teamId}", teamId).cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.members[0].phone").value("+216 55 111 222"));
    }

    private UUID registerTeam(String name, String slug, String firstPhone) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/registration/teams")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(teamJson(name, slug, "\"phone\":\"" + firstPhone + "\"")))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(JsonPath.read(result.getResponse().getContentAsString(), "$.teamId"));
    }

    private String teamJson(String name, String slug, String firstPhoneField) {
        String defaultPhoneField = "\"phone\":\"" + DEFAULT_PHONE + "\"";
        return "{\"name\":\"" + name + "\",\"members\":["
                + memberJson("Member 0", "m0-" + slug + "@example.com", firstPhoneField) + ","
                + memberJson("Member 1", "m1-" + slug + "@example.com", defaultPhoneField) + ","
                + memberJson("Member 2", "m2-" + slug + "@example.com", defaultPhoneField) + "]}";
    }

    private String memberJson(String phoneField) {
        return memberJson("New Member", "new-phone@example.com", phoneField);
    }

    private String memberJson(String fullName, String email, String phoneField) {
        return "{\"fullName\":\"" + fullName + "\",\"email\":\"" + email + "\""
                + (phoneField.isEmpty() ? "" : "," + phoneField) + "}";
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
        jdbcTemplate.execute("DELETE FROM submission_generic_links");
        jdbcTemplate.execute("DELETE FROM submission_texts");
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
