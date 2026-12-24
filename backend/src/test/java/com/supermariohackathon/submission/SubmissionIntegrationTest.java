package com.supermariohackathon.submission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
class SubmissionIntegrationTest {

    private static final String ADMIN_EMAIL = "admin@example.com";
    private static final String ADMIN_PASSWORD = "correct-password";
    private static final String PROBLEM_TEXTS = """
            {
              "PROBLEM": "Les étudiants manquent d'espaces de travail abordables.",
              "REFRAMED_QUESTION": "Comment offrir un espace de travail abordable aux étudiants ?",
              "OPTIMAL_IMPACT": "Réduire l'isolement et améliorer la réussite académique.",
              "POSSIBLE_SOLUTIONS": "Plateforme de réservation, partenariats avec des cafés.",
              "CONTEXT_CONSTRAINTS": "Budget limité, délais courts, contraintes municipales.",
              "PITCH": "Un réseau d'espaces de travail étudiants, réservé en quelques clics."
            }
            """;
    private static final String IDEATE_TEXTS = """
            {
              "MVP": "Une page de réservation manuelle via formulaire, livrable en 24 h sans budget.",
              "SDG_INTERSECTION": "ODD 4, 8 et 11 : éducation, travail décent et villes durables.",
              "WRITTEN_PITCH": "Problème : pas d'espace. Solution : réservation mutualisée. Valeur : coût divisé.",
              "FEASIBILITY_TIMELINE": "Réaliste ; six à douze mois pour en faire une startup."
            }
            """;
    private static final String PITCH_TEXTS = """
            {
              "PITCH": "Notre solution connecte les étudiants à des espaces de travail abordables."
            }
            """;
    private static final String VALID_LINKS = """
            {
              "BMC_CANVA": "https://canva.com/design/abc/view",
              "IMPLEMENTATION": { "kind": "GITHUB", "url": "https://github.com/team/project" },
              "GRAPHIC_CHARTER": "https://charter.example.com",
              "MARKETING_PLAN": "https://plan.example.com",
              "INSTAGRAM": "https://instagram.com/team"
            }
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
    static void registerProperties(DynamicPropertyRegistry registry) {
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
    void submitsProblemTextsToUnlockedPhaseAndStoresBlocks() throws Exception {
        Team team = seedTeam("Team Mushroom");
        unlock(team.getId(), PhaseCode.PROBLEM);

        MvcResult result = submit(team.getId(), "PROBLEM", problemBody())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.phaseCode").value("PROBLEM"))
                .andExpect(jsonPath("$.versionNumber").value(1))
                .andExpect(jsonPath("$.status").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.texts.PROBLEM").exists())
                .andExpect(jsonPath("$.texts.PITCH").exists())
                .andExpect(jsonPath("$.links.length()").value(0))
                .andExpect(jsonPath("$.genericLinks.length()").value(0))
                .andExpect(jsonPath("$.review").doesNotExist())
                .andReturn();

        String submissionId = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        Integer blockCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM submission_texts WHERE submission_id = ?::uuid",
                Integer.class, UUID.fromString(submissionId));
        assertThat(blockCount).isEqualTo(6);
        Map<String, Object> submissionRow = jdbcTemplate.queryForMap(
                "SELECT status, version_number, submitted_by_session_id FROM submissions WHERE id = ?::uuid",
                UUID.fromString(submissionId));
        assertThat(submissionRow.get("status")).isEqualTo("PENDING_REVIEW");
        assertThat(submissionRow.get("submitted_by_session_id")).isNotNull();
    }

    @Test
    void rejectsSubmissionToLockedPhaseAndInvalidPhases() throws Exception {
        Team team = seedTeam("Team Locked");

        submit(team.getId(), "PROBLEM", problemBody())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PHASE_LOCKED"));

        unlock(team.getId(), PhaseCode.PROBLEM);
        submit(team.getId(), "REGISTER", problemBody())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PHASE_NOT_CONTROLLABLE"));
        submit(team.getId(), "UNKNOWN", problemBody())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PHASE"));
    }

    @Test
    void validatesTextBlocks() throws Exception {
        Team team = seedTeam("Team Validation");
        unlock(team.getId(), PhaseCode.PROBLEM);

        submit(team.getId(), "PROBLEM", "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEXTS_INVALID"));

        String missingBlock = PROBLEM_TEXTS.replace(
                "\"OPTIMAL_IMPACT\": \"Réduire l'isolement et améliorer la réussite académique.\",", "");
        submit(team.getId(), "PROBLEM", "{\"texts\":" + missingBlock + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEXTS_INVALID"));

        String blankBlock = PROBLEM_TEXTS.replace(
                "\"PROBLEM\": \"Les étudiants manquent d'espaces de travail abordables.\"",
                "\"PROBLEM\": \"   \"");
        submit(team.getId(), "PROBLEM", "{\"texts\":" + blankBlock + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEXTS_INVALID"));

        String unknownBlock = PROBLEM_TEXTS.replace(
                "\"PITCH\": \"Un réseau d'espaces de travail étudiants, réservé en quelques clics.\"",
                "\"PITCH\": \"Un réseau d'espaces.\", \"EXTRA\": \"bonus\"");
        submit(team.getId(), "PROBLEM", "{\"texts\":" + unknownBlock + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEXTS_INVALID"));

        String oversizedBlock = PROBLEM_TEXTS.replace(
                "\"PROBLEM\": \"Les étudiants manquent d'espaces de travail abordables.\"",
                "\"PROBLEM\": \"" + "x".repeat(10_001) + "\"");
        submit(team.getId(), "PROBLEM", "{\"texts\":" + oversizedBlock + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEXTS_INVALID"));
    }

    @Test
    void ideateBuildRequiresTextsAndAllFiveNamedLinks() throws Exception {
        Team team = seedTeam("Team Ideation");
        unlock(team.getId(), PhaseCode.IDEATE_BUILD);

        submit(team.getId(), "IDEATE_BUILD", "{\"texts\":" + IDEATE_TEXTS + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LINKS_INVALID"));

        String missingLink = VALID_LINKS.replace(
                "\"MARKETING_PLAN\": \"https://plan.example.com\",\n  \"INSTAGRAM\": \"https://instagram.com/team\"",
                "\"MARKETING_PLAN\": \"https://plan.example.com\"");
        submit(team.getId(), "IDEATE_BUILD", ideateBody(missingLink))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LINKS_INVALID"));

        String badUrl = VALID_LINKS.replace("https://charter.example.com", "not-a-url");
        submit(team.getId(), "IDEATE_BUILD", ideateBody(badUrl))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LINKS_INVALID"));

        String missingKind = VALID_LINKS.replace(
                "{ \"kind\": \"GITHUB\", \"url\": \"https://github.com/team/project\" }",
                "\"https://github.com/team/project\"");
        submit(team.getId(), "IDEATE_BUILD", ideateBody(missingKind))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LINKS_INVALID"));

        String unknownKey = VALID_LINKS.replace(
                "\"INSTAGRAM\": \"https://instagram.com/team\"",
                "\"INSTAGRAM\": \"https://instagram.com/team\", \"EXTRA\": \"https://extra.example.com\"");
        submit(team.getId(), "IDEATE_BUILD", ideateBody(unknownKey))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LINKS_INVALID"));

        submit(team.getId(), "IDEATE_BUILD", ideateBody(VALID_LINKS))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.texts.MVP").exists())
                .andExpect(jsonPath("$.texts.length()").value(4))
                .andExpect(jsonPath("$.links.length()").value(5))
                .andExpect(jsonPath("$.links[1].linkType").value("IMPLEMENTATION"))
                .andExpect(jsonPath("$.links[1].implementationKind").value("GITHUB"));
    }

    @Test
    void rejectsMismatchedLinkPartsPerPhase() throws Exception {
        Team team = seedTeam("Team Mismatch");
        unlock(team.getId(), PhaseCode.PROBLEM);
        unlock(team.getId(), PhaseCode.IDEATE_BUILD);

        submit(team.getId(), "PROBLEM", "{\"texts\":" + PROBLEM_TEXTS + ",\"links\":" + VALID_LINKS + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LINKS_INVALID"));

        submit(team.getId(), "IDEATE_BUILD", "{\"texts\":" + IDEATE_TEXTS + ",\"links\":" + VALID_LINKS
                        + ",\"genericLinks\":[{\"url\":\"https://extra.example.com\"}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GENERIC_LINKS_INVALID"));
    }

    @Test
    void pitchAcceptsOneTextBlockAndOptionalGenericLinks() throws Exception {
        Team team = seedTeam("Team Pitch");
        unlock(team.getId(), PhaseCode.PITCH);

        submit(team.getId(), "PITCH", "{\"texts\":" + PITCH_TEXTS + "}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.texts.length()").value(1))
                .andExpect(jsonPath("$.genericLinks.length()").value(0));
    }

    @Test
    void validatesGenericLinks() throws Exception {
        Team team = seedTeam("Team Generic");
        unlock(team.getId(), PhaseCode.PROBLEM);

        submit(team.getId(), "PROBLEM", "{\"texts\":" + PROBLEM_TEXTS
                        + ",\"genericLinks\":[{\"label\":\"Deck\",\"url\":\"not-a-url\"}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GENERIC_LINKS_INVALID"));

        StringBuilder tooMany = new StringBuilder("{\"texts\":" + PROBLEM_TEXTS + ",\"genericLinks\":[");
        for (int index = 0; index < 11; index++) {
            if (index > 0) {
                tooMany.append(',');
            }
            tooMany.append("{\"url\":\"https://link").append(index).append(".example.com\"}");
        }
        tooMany.append("]}");
        submit(team.getId(), "PROBLEM", tooMany.toString())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GENERIC_LINKS_INVALID"));

        String longLabel = "l".repeat(101);
        submit(team.getId(), "PROBLEM", "{\"texts\":" + PROBLEM_TEXTS
                        + ",\"genericLinks\":[{\"label\":\"" + longLabel
                        + "\",\"url\":\"https://deck.example.com\"}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GENERIC_LINKS_INVALID"));

        submit(team.getId(), "PROBLEM", "{\"texts\":" + PROBLEM_TEXTS
                        + ",\"genericLinks\":[{\"label\":\"Deck\",\"url\":\"https://deck.example.com\"},"
                        + "{\"url\":\"https://video.example.com\"}]}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.genericLinks.length()").value(2))
                .andExpect(jsonPath("$.genericLinks[0].label").value("Deck"))
                .andExpect(jsonPath("$.genericLinks[0].url").value("https://deck.example.com"))
                .andExpect(jsonPath("$.genericLinks[1].label").doesNotExist());
    }

    @Test
    void resubmissionOnlyAllowedAfterRejectionWithPermission() throws Exception {
        Team team = seedTeam("Team Resubmit");
        unlock(team.getId(), PhaseCode.PROBLEM);
        unlock(team.getId(), PhaseCode.PITCH);

        String problemId = submitAndReturnId(team.getId(), "PROBLEM", problemBody());
        submit(team.getId(), "PROBLEM", problemBody())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESUBMISSION_NOT_ALLOWED"));
        review(problemId, "{\"decision\":\"REJECTED\",\"rejectionNote\":\"Missing detail.\","
                        + "\"resubmissionAllowed\":false}")
                .andExpect(status().isCreated());
        submit(team.getId(), "PROBLEM", problemBody())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESUBMISSION_NOT_ALLOWED"));

        String pitchId = submitAndReturnId(team.getId(), "PITCH", pitchBody());
        review(pitchId, "{\"decision\":\"REJECTED\",\"rejectionNote\":\"Missing detail.\","
                        + "\"resubmissionAllowed\":true}")
                .andExpect(status().isCreated());
        String secondId = submitAndReturnId(team.getId(), "PITCH", pitchBody());
        assertThat(secondId).isNotEqualTo(pitchId);
        mockMvc.perform(get("/api/v1/participant/phases/PITCH/submissions")
                        .cookie(participantCookie(team.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].versionNumber").value(2))
                .andExpect(jsonPath("$[1].versionNumber").value(1))
                .andExpect(jsonPath("$[1].texts.PITCH").exists())
                .andExpect(jsonPath("$[1].review.decision").value("REJECTED"))
                .andExpect(jsonPath("$[1].review.rejectionNote").value("Missing detail."));
    }

    @Test
    void pendingOrApprovedSubmissionsBlockNewVersions() throws Exception {
        Team team = seedTeam("Team Approved");
        unlock(team.getId(), PhaseCode.PROBLEM);
        String submissionId = submitAndReturnId(team.getId(), "PROBLEM", problemBody());

        review(submissionId, "{\"decision\":\"APPROVED\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.decision").value("APPROVED"));
        submit(team.getId(), "PROBLEM", problemBody())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESUBMISSION_NOT_ALLOWED"));
        assertThat(phaseUnlocked(team.getId(), PhaseCode.PITCH)).isFalse();
    }

    @Test
    void reviewValidatesDecisionAndImmutableHistory() throws Exception {
        Team team = seedTeam("Team Review");
        unlock(team.getId(), PhaseCode.PROBLEM);
        String submissionId = submitAndReturnId(team.getId(), "PROBLEM", problemBody());

        review(submissionId, "{\"decision\":\"MAYBE\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        review(submissionId, "{\"decision\":\"APPROVED\",\"rejectionNote\":\"not allowed\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        review(submissionId, "{\"decision\":\"APPROVED\",\"resubmissionAllowed\":true}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        review(submissionId, "{\"decision\":\"REJECTED\",\"rejectionNote\":\"Fix the pitch.\","
                        + "\"resubmissionAllowed\":true}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.decision").value("REJECTED"))
                .andExpect(jsonPath("$.resubmissionAllowed").value(true));
        review(submissionId, "{\"decision\":\"APPROVED\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBMISSION_NOT_PENDING"));
        review(UUID.randomUUID().toString(), "{\"decision\":\"APPROVED\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SUBMISSION_NOT_FOUND"));

        Map<String, Object> audit = jdbcTemplate.queryForMap(
                "SELECT action, entity_id, new_value->>'resubmissionAllowed' AS resubmission_allowed "
                        + "FROM audit_logs WHERE action = 'SUBMISSION_REJECTED' AND entity_id = ?", submissionId);
        assertThat(audit.get("entity_id")).isEqualTo(submissionId);
        assertThat(audit.get("resubmission_allowed")).isEqualTo("true");
        Integer reviewCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM submission_reviews WHERE submission_id = ?::uuid",
                Integer.class, UUID.fromString(submissionId));
        assertThat(reviewCount).isEqualTo(1);
    }

    @Test
    void participantMeIncludesSubmissionStateAndReviewFeedback() throws Exception {
        Team team = seedTeam("Team State");
        unlock(team.getId(), PhaseCode.PROBLEM);
        Cookie participant = participantCookie(team.getId());

        mockMvc.perform(get("/api/v1/participant/me").cookie(participant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submissions.PROBLEM").doesNotExist());

        String submissionId = submitAndReturnId(team.getId(), "PROBLEM", problemBody());
        mockMvc.perform(get("/api/v1/participant/me").cookie(participant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submissions.PROBLEM.versionNumber").value(1))
                .andExpect(jsonPath("$.submissions.PROBLEM.status").value("PENDING_REVIEW"));

        review(submissionId, "{\"decision\":\"REJECTED\",\"rejectionNote\":\"Add context.\","
                + "\"resubmissionAllowed\":true}").andExpect(status().isCreated());
        mockMvc.perform(get("/api/v1/participant/me").cookie(participant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submissions.PROBLEM.status").value("REJECTED"))
                .andExpect(jsonPath("$.submissions.PROBLEM.rejectionNote").value("Add context."))
                .andExpect(jsonPath("$.submissions.PROBLEM.resubmissionAllowed").value(true));
    }

    @Test
    void participantsOnlySeeOwnTeamSubmissions() throws Exception {
        Team teamA = seedTeam("Team Alpha");
        Team teamB = seedTeam("Team Beta");
        unlock(teamA.getId(), PhaseCode.PROBLEM);
        submitAndReturnId(teamA.getId(), "PROBLEM", problemBody());

        mockMvc.perform(get("/api/v1/participant/phases/PROBLEM/submissions")
                        .cookie(participantCookie(teamB.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/v1/participant/phases/PROBLEM/submissions")
                        .cookie(participantCookie(teamA.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        mockMvc.perform(get("/api/v1/admin/submissions").cookie(participantCookie(teamA.getId())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void adminListsFiltersAndPaginatesSubmissions() throws Exception {
        Team teamA = seedTeam("Team Alpha");
        Team teamB = seedTeam("Team Beta");
        unlock(teamA.getId(), PhaseCode.PROBLEM);
        unlock(teamB.getId(), PhaseCode.PROBLEM);
        String rejectedId = submitAndReturnId(teamA.getId(), "PROBLEM", problemBody());
        submitAndReturnId(teamB.getId(), "PROBLEM", problemBody());
        review(rejectedId, "{\"decision\":\"REJECTED\",\"resubmissionAllowed\":true}")
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/admin/submissions").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].teamName").exists());
        mockMvc.perform(get("/api/v1/admin/submissions").param("status", "REJECTED").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(rejectedId))
                .andExpect(jsonPath("$.items[0].resubmissionAllowed").value(true));
        mockMvc.perform(get("/api/v1/admin/submissions").param("resubmissionAllowed", "true").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(get("/api/v1/admin/submissions").param("teamId", teamB.getId().toString()).cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].teamId").value(teamB.getId().toString()));
        mockMvc.perform(get("/api/v1/admin/submissions").param("phase", "IDEATE_BUILD").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/api/v1/admin/submissions").param("size", "1").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void adminDetailIncludesTextsLinksAndVersionHistory() throws Exception {
        Team team = seedTeam("Team Detail");
        unlock(team.getId(), PhaseCode.IDEATE_BUILD);
        String firstId = submitAndReturnId(team.getId(), "IDEATE_BUILD", ideateBody(VALID_LINKS));
        review(firstId, "{\"decision\":\"REJECTED\",\"rejectionNote\":\"v1 note\",\"resubmissionAllowed\":true}")
                .andExpect(status().isCreated());
        String secondId = submitAndReturnId(team.getId(), "IDEATE_BUILD", ideateBody(VALID_LINKS));

        mockMvc.perform(get("/api/v1/admin/submissions/{id}", secondId).cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.team.name").value("Team Detail"))
                .andExpect(jsonPath("$.versionNumber").value(2))
                .andExpect(jsonPath("$.texts.length()").value(4))
                .andExpect(jsonPath("$.texts.SDG_INTERSECTION").exists())
                .andExpect(jsonPath("$.links.length()").value(5))
                .andExpect(jsonPath("$.genericLinks.length()").value(0))
                .andExpect(jsonPath("$.versions.length()").value(2))
                .andExpect(jsonPath("$.versions[1].review.rejectionNote").value("v1 note"));
        mockMvc.perform(get("/api/v1/admin/submissions/{id}", UUID.randomUUID()).cookie(adminCookie))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SUBMISSION_NOT_FOUND"));
    }

    @Test
    void submitRequiresParticipantSessionAndCsrf() throws Exception {
        Team team = seedTeam("Team Security");
        unlock(team.getId(), PhaseCode.PROBLEM);

        CsrfResult anonymousCsrf = participantCsrf(new Cookie("PARTICIPANT_SESSION", "invalid-token"));
        mockMvc.perform(post("/api/v1/participant/phases/PROBLEM/submissions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(problemBody())
                        .cookie(anonymousCsrf.csrfCookie())
                        .header("X-XSRF-TOKEN", anonymousCsrf.token()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        Cookie participant = participantCookie(team.getId());
        mockMvc.perform(post("/api/v1/participant/phases/PROBLEM/submissions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(problemBody())
                        .cookie(participant))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void concurrentSubmissionsCreateOnlyOneVersion() throws Exception {
        Team team = seedTeam("Team Concurrent");
        unlock(team.getId(), PhaseCode.PROBLEM);
        int threads = 2;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int index = 0; index < threads; index++) {
            tasks.add(() -> {
                ready.countDown();
                start.await();
                return submit(team.getId(), "PROBLEM", problemBody())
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
        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM submissions WHERE team_id = ?::uuid", Integer.class, team.getId());
        assertThat(count).isEqualTo(1);
    }

    private String problemBody() {
        return "{\"texts\":" + PROBLEM_TEXTS + "}";
    }

    private String ideateBody(String links) {
        return "{\"texts\":" + IDEATE_TEXTS + ",\"links\":" + links + "}";
    }

    private String pitchBody() {
        return "{\"texts\":" + PITCH_TEXTS + "}";
    }

    private org.springframework.test.web.servlet.ResultActions submit(UUID teamId, String phase, String body)
            throws Exception {
        Cookie participant = participantCookie(teamId);
        CsrfResult csrf = participantCsrf(participant);
        return mockMvc.perform(post("/api/v1/participant/phases/{phase}/submissions", phase)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .cookie(csrf.sessionCookie(), csrf.csrfCookie())
                .header("X-XSRF-TOKEN", csrf.token()));
    }

    private String submitAndReturnId(UUID teamId, String phase, String body) throws Exception {
        MvcResult result = submit(teamId, phase, body)
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private org.springframework.test.web.servlet.ResultActions review(String submissionId, String body)
            throws Exception {
        return mockMvc.perform(withAdminCsrf(
                        post("/api/v1/admin/submissions/{id}/reviews", submissionId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private Cookie participantCookie(UUID teamId) {
        return new Cookie("PARTICIPANT_SESSION", participantSessionService.create(teamId));
    }

    private CsrfResult participantCsrf(Cookie participant) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/auth/csrf").cookie(participant))
                .andExpect(status().isOk())
                .andReturn();
        String token = JsonPath.read(result.getResponse().getContentAsString(), "$.token");
        Cookie csrfCookie = result.getResponse().getCookie("XSRF-TOKEN");
        assertThat(csrfCookie).isNotNull();
        return new CsrfResult(participant, csrfCookie, token);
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
