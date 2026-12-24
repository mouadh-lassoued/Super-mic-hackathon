package com.supermariohackathon.registration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.supermariohackathon.security.RateLimitService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = {
        "app.email.auto-dispatch=false",
        "app.email.scheduler-enabled=false",
        "app.security.team-code-pepper=test-pepper-with-at-least-32-characters-long",
        "app.security.team-code-encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "app.security.registration-max-attempts=2"
})
@AutoConfigureMockMvc
@Testcontainers
class RegistrationRateLimitIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private RateLimitService rateLimitService;

    @DynamicPropertySource
    static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @BeforeEach
    void setUp() {
        rateLimitService.clear();
        jdbcTemplate.execute("DELETE FROM email_deliveries");
        jdbcTemplate.execute("DELETE FROM team_phase_access");
        jdbcTemplate.execute("DELETE FROM team_members");
        jdbcTemplate.execute("DELETE FROM teams");
    }

    @Test
    void limitsRegistrationAttemptsPerIp() throws Exception {
        register("Team One", "one").andExpect(status().isCreated());
        register("Team Two", "two").andExpect(status().isCreated());
        register("Team Three", "three")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    @Test
    void failedAttemptsAlsoCountTowardTheLimit() throws Exception {
        register("Team One", "one").andExpect(status().isCreated());
        register("Team One", "dup")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_NAME_TAKEN"));
        register("Team Two", "two")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    private org.springframework.test.web.servlet.ResultActions register(String name, String slug)
            throws Exception {
        return mockMvc.perform(post("/api/v1/registration/teams")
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
                        """.formatted(name, slug, slug, slug)));
    }
}
