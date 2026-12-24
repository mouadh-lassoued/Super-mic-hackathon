package com.supermariohackathon.registration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.supermariohackathon.email.EmailDeliveryException;
import com.supermariohackathon.email.EmailDispatchService;
import com.supermariohackathon.email.ResendEmailClient;
import com.supermariohackathon.entity.EmailDelivery;
import com.supermariohackathon.entity.EmailDeliveryStatus;
import com.supermariohackathon.entity.Team;
import com.supermariohackathon.exception.ApiException;
import com.supermariohackathon.registration.api.RegisterTeamRequest;
import com.supermariohackathon.registration.api.RegistrationResponse;
import com.supermariohackathon.registration.api.TeamMemberRequest;
import com.supermariohackathon.registration.application.RegistrationService;
import com.supermariohackathon.repository.EmailDeliveryRepository;
import com.supermariohackathon.repository.TeamMemberRepository;
import com.supermariohackathon.repository.TeamPhaseAccessRepository;
import com.supermariohackathon.repository.TeamRepository;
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
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = {
        "app.email.auto-dispatch=false",
        "app.email.scheduler-enabled=false",
        "app.email.retry-base-delay-seconds=0",
        "app.security.team-code-pepper=test-pepper-with-at-least-32-characters-long",
        "app.security.team-code-encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
})
@AutoConfigureMockMvc
@Testcontainers
class RegistrationIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TeamRepository teamRepository;

    @Autowired
    private TeamMemberRepository teamMemberRepository;

    @Autowired
    private EmailDeliveryRepository emailDeliveryRepository;

    @Autowired
    private EmailDispatchService emailDispatchService;

    @Autowired
    private RegistrationService registrationService;

    @MockitoBean
    private ResendEmailClient resendEmailClient;

    @MockitoSpyBean
    private TeamPhaseAccessRepository teamPhaseAccessRepository;

    @DynamicPropertySource
    static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    private com.supermariohackathon.security.RateLimitService rateLimitService;

    @BeforeEach
    void cleanDatabase() {
        reset(resendEmailClient);
        reset(teamPhaseAccessRepository);
        rateLimitService.clear();
        jdbcTemplate.execute("DELETE FROM email_deliveries");
        jdbcTemplate.execute("DELETE FROM team_phase_access");
        jdbcTemplate.execute("DELETE FROM team_members");
        jdbcTemplate.execute("DELETE FROM teams");
    }

    @Test
    void registersTeamAndCreatesPendingEmailDeliveries() throws Exception {
        String response = mockMvc.perform(post("/api/v1/registration/teams")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "  Team Mushroom  ",
                                  "members": [
                                    {"fullName": "Mario Rossi", "email": "Mario@Example.com", "university": "Uni", "phone": "+216 20 000 000"},
                                    {"fullName": "Luigi Bianchi", "email": "luigi@example.com", "phone": "+216 20 000 000"},
                                    {"fullName": "Peach Moreau", "email": "peach@example.com", "university": "  ", "phone": "+216 20 000 000"}
                                  ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.teamId").isString())
                .andExpect(jsonPath("$.memberCount").value(3))
                .andExpect(jsonPath("$.verificationCode").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String teamIdValue = JsonPath.read(response, "$.teamId");
        UUID teamId = UUID.fromString(teamIdValue);

        Team team = teamRepository.findById(teamId).orElseThrow();
        assertThat(team.getName()).isEqualTo("Team Mushroom");
        assertThat(team.getVerificationCodeHash()).hasSize(64);
        assertThat(team.getVerificationCodeCiphertext()).isNotEmpty();
        assertThat(response).doesNotContain("\"code\"");

        Integer memberCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM team_members WHERE team_id = ?", Integer.class, teamId);
        assertThat(memberCount).isEqualTo(3);

        String storedUniversity = jdbcTemplate.queryForObject(
                "SELECT university FROM team_members WHERE email = ?", String.class, "peach@example.com");
        assertThat(storedUniversity).isNull();

        Integer accessCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM team_phase_access WHERE team_id = ?", Integer.class, teamId);
        assertThat(accessCount).isEqualTo(3);
        Integer unlockedCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM team_phase_access WHERE team_id = ? AND is_unlocked = TRUE",
                Integer.class,
                teamId);
        assertThat(unlockedCount).isZero();

        List<EmailDelivery> deliveries = emailDeliveryRepository.findAll();
        assertThat(deliveries).hasSize(3);
        assertThat(deliveries).allSatisfy(delivery -> {
            assertThat(delivery.getTeamId()).isEqualTo(teamId);
            assertThat(delivery.getStatus()).isEqualTo(EmailDeliveryStatus.PENDING);
            assertThat(delivery.getAttemptCount()).isZero();
        });
        assertThat(deliveries)
                .extracting(EmailDelivery::getRecipientEmail)
                .containsExactlyInAnyOrder("mario@example.com", "luigi@example.com", "peach@example.com");
    }

    @Test
    void rejectsTeamWithInvalidMemberCount() throws Exception {
        mockMvc.perform(post("/api/v1/registration/teams")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Too Small",
                                  "members": [
                                    {"fullName": "Mario", "email": "mario@example.com", "phone": "+216 20 000 000"},
                                    {"fullName": "Luigi", "email": "luigi@example.com", "phone": "+216 20 000 000"}
                                  ]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mockMvc.perform(post("/api/v1/registration/teams")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Too Large",
                                  "members": [
                                    {"fullName": "One", "email": "one@example.com", "phone": "+216 20 000 000"},
                                    {"fullName": "Two", "email": "two@example.com", "phone": "+216 20 000 000"},
                                    {"fullName": "Three", "email": "three@example.com", "phone": "+216 20 000 000"},
                                    {"fullName": "Four", "email": "four@example.com", "phone": "+216 20 000 000"},
                                    {"fullName": "Five", "email": "five@example.com", "phone": "+216 20 000 000"},
                                    {"fullName": "Six", "email": "six@example.com", "phone": "+216 20 000 000"}
                                  ]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void rejectsInvalidMemberData() throws Exception {
        mockMvc.perform(post("/api/v1/registration/teams")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Invalid Email",
                                  "members": [
                                    {"fullName": "Mario", "email": "not-an-email", "phone": "+216 20 000 000"},
                                    {"fullName": "Luigi", "email": "luigi@example.com", "phone": "+216 20 000 000"},
                                    {"fullName": "Peach", "email": "peach@example.com", "phone": "+216 20 000 000"}
                                  ]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void rejectsDuplicateTeamNamesAndEmails() throws Exception {
        register("Team Mushroom", "mario@example.com", "luigi@example.com", "peach@example.com")
                .andExpect(status().isCreated());

        register("team mushroom", "toad@example.com", "yoshi@example.com", "bowser@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_NAME_TAKEN"));

        register("Team Star", "MARIO@example.com", "yoshi@example.com", "bowser@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_REGISTERED"));

        register("Team Flower", "same@example.com", "SAME@example.com", "other@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_REGISTERED"));
    }

    @Test
    void dispatchesSameCodeToEveryMemberAndClearsCiphertext() throws Exception {
        UUID teamId = registerAndGetTeamId("Team Mushroom", "mario@example.com", "luigi@example.com", "peach@example.com");
        when(resendEmailClient.sendTeamCode(anyString(), eq("Team Mushroom"), anyString(), anyString())).thenReturn("msg-1");

        emailDispatchService.dispatchDueForTeam(teamId);

        ArgumentCaptor<String> recipientCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
        verify(resendEmailClient, times(3))
                .sendTeamCode(recipientCaptor.capture(), eq("Team Mushroom"), codeCaptor.capture(), anyString());

        assertThat(recipientCaptor.getAllValues())
                .containsExactlyInAnyOrder("mario@example.com", "luigi@example.com", "peach@example.com");
        assertThat(codeCaptor.getAllValues()).allMatch(code -> code.matches("\\d{6}"));
        assertThat(codeCaptor.getAllValues()).containsOnly(codeCaptor.getAllValues().getFirst());

        List<EmailDelivery> deliveries = emailDeliveryRepository.findAll();
        assertThat(deliveries).allSatisfy(delivery -> {
            assertThat(delivery.getStatus()).isEqualTo(EmailDeliveryStatus.SENT);
            assertThat(delivery.getProviderMessageId()).isEqualTo("msg-1");
            assertThat(delivery.getAttemptCount()).isEqualTo(1);
            assertThat(delivery.getSentAt()).isNotNull();
        });
        assertThat(teamRepository.findById(teamId).orElseThrow().getVerificationCodeCiphertext()).isNull();
    }

    @Test
    void retriesRetryableEmailFailuresWithSameCode() throws Exception {
        UUID teamId = registerAndGetTeamId("Team Mushroom", "mario@example.com", "luigi@example.com", "peach@example.com");
        when(resendEmailClient.sendTeamCode(eq("mario@example.com"), anyString(), anyString(), anyString()))
                .thenThrow(new EmailDeliveryException(true, "rate limited"))
                .thenReturn("msg-retry");
        when(resendEmailClient.sendTeamCode(eq("luigi@example.com"), anyString(), anyString(), anyString())).thenReturn("msg-luigi");
        when(resendEmailClient.sendTeamCode(eq("peach@example.com"), anyString(), anyString(), anyString())).thenReturn("msg-peach");

        emailDispatchService.dispatchDueForTeam(teamId);

        EmailDelivery marioAfterFirstAttempt = deliveryFor("mario@example.com");
        assertThat(marioAfterFirstAttempt.getStatus()).isEqualTo(EmailDeliveryStatus.PENDING);
        assertThat(marioAfterFirstAttempt.getAttemptCount()).isEqualTo(1);
        assertThat(marioAfterFirstAttempt.getLastError()).isEqualTo("rate limited");
        assertThat(teamRepository.findById(teamId).orElseThrow().getVerificationCodeCiphertext()).isNotNull();

        emailDispatchService.dispatchDueForTeam(teamId);

        EmailDelivery marioAfterRetry = deliveryFor("mario@example.com");
        assertThat(marioAfterRetry.getStatus()).isEqualTo(EmailDeliveryStatus.SENT);
        assertThat(marioAfterRetry.getAttemptCount()).isEqualTo(2);
        assertThat(marioAfterRetry.getProviderMessageId()).isEqualTo("msg-retry");
        verify(resendEmailClient, times(2)).sendTeamCode(eq("mario@example.com"), eq("Team Mushroom"), anyString(), anyString());
        verify(resendEmailClient, times(1)).sendTeamCode(eq("luigi@example.com"), eq("Team Mushroom"), anyString(), anyString());
        verify(resendEmailClient, times(1)).sendTeamCode(eq("peach@example.com"), eq("Team Mushroom"), anyString(), anyString());
        assertThat(teamRepository.findById(teamId).orElseThrow().getVerificationCodeCiphertext()).isNull();
    }

    @Test
    void marksNonRetryableEmailFailureAsFailed() throws Exception {
        UUID teamId = registerAndGetTeamId("Team Mushroom", "mario@example.com", "luigi@example.com", "peach@example.com");
        when(resendEmailClient.sendTeamCode(eq("mario@example.com"), anyString(), anyString(), anyString()))
                .thenThrow(new EmailDeliveryException(false, "invalid recipient"));
        when(resendEmailClient.sendTeamCode(eq("luigi@example.com"), anyString(), anyString(), anyString())).thenReturn("msg-luigi");
        when(resendEmailClient.sendTeamCode(eq("peach@example.com"), anyString(), anyString(), anyString())).thenReturn("msg-peach");

        emailDispatchService.dispatchDueForTeam(teamId);

        EmailDelivery mario = deliveryFor("mario@example.com");
        assertThat(mario.getStatus()).isEqualTo(EmailDeliveryStatus.FAILED);
        assertThat(mario.getAttemptCount()).isEqualTo(1);
        assertThat(mario.getLastError()).isEqualTo("invalid recipient");
        assertThat(teamRepository.findById(teamId).orElseThrow().getVerificationCodeCiphertext()).isNotNull();
    }

    @Test
    void rollsBackTeamWhenLaterRegistrationStepFails() throws Exception {
        doThrow(new RuntimeException("simulated phase access failure"))
                .when(teamPhaseAccessRepository)
                .saveAll(any());

        mockMvc.perform(post("/api/v1/registration/teams")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Rollback Team",
                                  "members": [
                                    {"fullName": "Mario", "email": "mario@example.com", "phone": "+216 20 000 000"},
                                    {"fullName": "Luigi", "email": "luigi@example.com", "phone": "+216 20 000 000"},
                                    {"fullName": "Peach", "email": "peach@example.com", "phone": "+216 20 000 000"}
                                  ]
                                }
                                """))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));

        assertThat(teamRepository.count()).isZero();
        assertThat(teamMemberRepository.count()).isZero();
        assertThat(emailDeliveryRepository.count()).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM team_phase_access", Integer.class)).isZero();
    }

    @Test
    void concurrentRegistrationsWithSameEmailCreateOnlyOneTeam() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Callable<Object> first = () -> {
                start.await();
                return registerConcurrently("Team One");
            };
            Callable<Object> second = () -> {
                start.await();
                return registerConcurrently("Team Two");
            };
            Future<Object> firstResult = executor.submit(first);
            Future<Object> secondResult = executor.submit(second);
            start.countDown();

            List<Object> outcomes = List.of(
                    firstResult.get(10, TimeUnit.SECONDS),
                    secondResult.get(10, TimeUnit.SECONDS));

            assertThat(outcomes).filteredOn(RegistrationResponse.class::isInstance).hasSize(1);
            ApiException conflict = outcomes.stream()
                    .filter(ApiException.class::isInstance)
                    .map(ApiException.class::cast)
                    .findFirst()
                    .orElseThrow();
            assertThat(conflict.getStatus()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(conflict.getCode()).isEqualTo("EMAIL_ALREADY_REGISTERED");

            assertThat(teamRepository.count()).isEqualTo(1);
            assertThat(teamMemberRepository.count()).isEqualTo(3);
            assertThat(emailDeliveryRepository.count()).isEqualTo(3);
            assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM team_phase_access", Integer.class))
                    .isEqualTo(3);
        } finally {
            executor.shutdownNow();
        }
    }

    private Object registerConcurrently(String teamName) {
        String slug = teamName.toLowerCase().replace(" ", "");
        RegisterTeamRequest request = new RegisterTeamRequest(
                teamName,
                List.of(
                        new TeamMemberRequest("Member One", "same@example.com", null, "+216 20 000 000"),
                        new TeamMemberRequest("Member Two", slug + "-two@example.com", null, "+216 20 000 000"),
                        new TeamMemberRequest("Member Three", slug + "-three@example.com", null, "+216 20 000 000")));
        try {
            return registrationService.register(request);
        } catch (ApiException exception) {
            return exception;
        }
    }

    private org.springframework.test.web.servlet.ResultActions register(
            String teamName,
            String firstEmail,
            String secondEmail,
            String thirdEmail) throws Exception {
        String body = """
                {
                  "name": "%s",
                  "members": [
                    {"fullName": "Member One", "email": "%s", "phone": "+216 20 000 000"},
                    {"fullName": "Member Two", "email": "%s", "phone": "+216 20 000 000"},
                    {"fullName": "Member Three", "email": "%s", "phone": "+216 20 000 000"}
                  ]
                }
                """.formatted(teamName, firstEmail, secondEmail, thirdEmail);
        return mockMvc.perform(post("/api/v1/registration/teams")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private UUID registerAndGetTeamId(
            String teamName,
            String firstEmail,
            String secondEmail,
            String thirdEmail) throws Exception {
        String response = register(teamName, firstEmail, secondEmail, thirdEmail)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return UUID.fromString(JsonPath.read(response, "$.teamId"));
    }

    private EmailDelivery deliveryFor(String recipientEmail) {
        return emailDeliveryRepository.findAll().stream()
                .filter(delivery -> delivery.getRecipientEmail().equals(recipientEmail))
                .findFirst()
                .orElseThrow();
    }
}
