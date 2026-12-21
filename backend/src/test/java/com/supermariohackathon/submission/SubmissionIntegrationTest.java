package com.supermariohackathon.submission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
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
        "app.security.team-code-encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "app.storage.max-file-size=1KB"
})
@AutoConfigureMockMvc
@Testcontainers
class SubmissionIntegrationTest {

    private static final String ADMIN_EMAIL = "admin@example.com";
    private static final String ADMIN_PASSWORD = "correct-password";
    private static final byte[] PDF_BYTES =
            "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\ntrailer\n<< /Root 1 0 R >>\n%%EOF"
                    .getBytes(StandardCharsets.US_ASCII);
    private static final String VALID_LINKS = """
            {
              "BMC_CANVA": "https://canva.com/design/abc/view",
              "IMPLEMENTATION": { "kind": "GITHUB", "url": "https://github.com/team/project" },
              "GRAPHIC_CHARTER": "https://charter.example.com",
              "MARKETING_PLAN": "https://plan.example.com",
              "INSTAGRAM": "https://instagram.com/team"
            }
            """;

    private static final Path STORAGE_ROOT;

    static {
        try {
            STORAGE_ROOT = Files.createTempDirectory("mario-submissions-test");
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
    void submitsProblemPdfToUnlockedPhaseAndStoresFile() throws Exception {
        Team team = seedTeam("Team Mushroom");
        unlock(team.getId(), PhaseCode.PROBLEM);

        MvcResult result = submit(team.getId(), "PROBLEM", pdfFile(), null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.phaseCode").value("PROBLEM"))
                .andExpect(jsonPath("$.versionNumber").value(1))
                .andExpect(jsonPath("$.status").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.files[0].fileRole").value("PROBLEM_PDF"))
                .andExpect(jsonPath("$.files[0].originalFilename").value("problem.pdf"))
                .andExpect(jsonPath("$.review").doesNotExist())
                .andReturn();

        String submissionId = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        Map<String, Object> fileRow = jdbcTemplate.queryForMap(
                "SELECT storage_bucket, storage_key, sha256, size_bytes FROM submission_files WHERE submission_id = ?::uuid",
                UUID.fromString(submissionId));
        String storageKey = (String) fileRow.get("storage_key");
        assertThat(storageKey).doesNotContain("problem.pdf");
        assertThat(Files.exists(STORAGE_ROOT.resolve((String) fileRow.get("storage_bucket")).resolve(storageKey)))
                .isTrue();
        assertThat(((Number) fileRow.get("size_bytes")).longValue()).isEqualTo(PDF_BYTES.length);
        Map<String, Object> submissionRow = jdbcTemplate.queryForMap(
                "SELECT status, version_number, submitted_by_session_id FROM submissions WHERE id = ?::uuid",
                UUID.fromString(submissionId));
        assertThat(submissionRow.get("status")).isEqualTo("PENDING_REVIEW");
        assertThat(submissionRow.get("submitted_by_session_id")).isNotNull();
    }

    @Test
    void rejectsSubmissionToLockedPhaseAndInvalidPhases() throws Exception {
        Team team = seedTeam("Team Locked");

        submit(team.getId(), "PROBLEM", pdfFile(), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PHASE_LOCKED"));

        unlock(team.getId(), PhaseCode.PROBLEM);
        submit(team.getId(), "REGISTER", pdfFile(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PHASE_NOT_CONTROLLABLE"));
        submit(team.getId(), "UNKNOWN", pdfFile(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PHASE"));
    }

    @Test
    void validatesFileContentExtensionTypeAndSize() throws Exception {
        Team team = seedTeam("Team Validation");
        unlock(team.getId(), PhaseCode.PROBLEM);

        MockMultipartFile fakePdf = new MockMultipartFile(
                "file", "fake.pdf", "application/pdf", "not a pdf at all".getBytes(StandardCharsets.US_ASCII));
        submit(team.getId(), "PROBLEM", fakePdf, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FILE_INVALID"));

        MockMultipartFile wrongExtension = new MockMultipartFile(
                "file", "deck.txt", "application/pdf", PDF_BYTES);
        submit(team.getId(), "PROBLEM", wrongExtension, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FILE_INVALID"));

        MockMultipartFile wrongType = new MockMultipartFile(
                "file", "deck.pdf", "text/plain", PDF_BYTES);
        submit(team.getId(), "PROBLEM", wrongType, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FILE_INVALID"));

        MockMultipartFile empty = new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]);
        submit(team.getId(), "PROBLEM", empty, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FILE_INVALID"));

        MockMultipartFile oversized = new MockMultipartFile(
                "file", "big.pdf", "application/pdf", new byte[2048]);
        submit(team.getId(), "PROBLEM", oversized, null)
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"));
    }

    @Test
    void ideateBuildRequiresPdfAndAllFiveNamedLinks() throws Exception {
        Team team = seedTeam("Team Ideation");
        unlock(team.getId(), PhaseCode.IDEATE_BUILD);

        submit(team.getId(), "IDEATE_BUILD", pdfFile(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LINKS_INVALID"));

        String missingLink = VALID_LINKS.replace(
                "\"MARKETING_PLAN\": \"https://plan.example.com\",\n  \"INSTAGRAM\": \"https://instagram.com/team\"",
                "\"MARKETING_PLAN\": \"https://plan.example.com\"");
        submit(team.getId(), "IDEATE_BUILD", pdfFile(), missingLink)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LINKS_INVALID"));

        String badUrl = VALID_LINKS.replace("https://charter.example.com", "not-a-url");
        submit(team.getId(), "IDEATE_BUILD", pdfFile(), badUrl)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LINKS_INVALID"));

        String missingKind = VALID_LINKS.replace(
                "{ \"kind\": \"GITHUB\", \"url\": \"https://github.com/team/project\" }",
                "\"https://github.com/team/project\"");
        submit(team.getId(), "IDEATE_BUILD", pdfFile(), missingKind)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LINKS_INVALID"));

        String unknownKey = VALID_LINKS.replace(
                "\"INSTAGRAM\": \"https://instagram.com/team\"",
                "\"INSTAGRAM\": \"https://instagram.com/team\", \"EXTRA\": \"https://extra.example.com\"");
        submit(team.getId(), "IDEATE_BUILD", pdfFile(), unknownKey)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LINKS_INVALID"));

        submit(team.getId(), "IDEATE_BUILD", pdfFile(), VALID_LINKS)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.files[0].fileRole").value("IDEATION_PDF"))
                .andExpect(jsonPath("$.links.length()").value(5))
                .andExpect(jsonPath("$.links[1].linkType").value("IMPLEMENTATION"))
                .andExpect(jsonPath("$.links[1].implementationKind").value("GITHUB"));
    }

    @Test
    void resubmissionOnlyAllowedAfterRejectionWithPermission() throws Exception {
        Team team = seedTeam("Team Resubmit");
        unlock(team.getId(), PhaseCode.PROBLEM);
        unlock(team.getId(), PhaseCode.PITCH);

        String problemId = submitAndReturnId(team.getId(), "PROBLEM", pdfFile(), null);
        submit(team.getId(), "PROBLEM", pdfFile(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESUBMISSION_NOT_ALLOWED"));
        review(problemId, "{\"decision\":\"REJECTED\",\"rejectionNote\":\"Missing detail.\","
                        + "\"resubmissionAllowed\":false}")
                .andExpect(status().isCreated());
        submit(team.getId(), "PROBLEM", pdfFile(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESUBMISSION_NOT_ALLOWED"));

        String pitchId = submitAndReturnId(team.getId(), "PITCH", pdfFile(), null);
        review(pitchId, "{\"decision\":\"REJECTED\",\"rejectionNote\":\"Missing detail.\","
                        + "\"resubmissionAllowed\":true}")
                .andExpect(status().isCreated());
        String secondId = submitAndReturnId(team.getId(), "PITCH", pdfFile(), null);
        assertThat(secondId).isNotEqualTo(pitchId);
        mockMvc.perform(get("/api/v1/participant/phases/PITCH/submissions")
                        .cookie(participantCookie(team.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].versionNumber").value(2))
                .andExpect(jsonPath("$[1].versionNumber").value(1))
                .andExpect(jsonPath("$[1].review.decision").value("REJECTED"))
                .andExpect(jsonPath("$[1].review.rejectionNote").value("Missing detail."));
    }

    @Test
    void pendingOrApprovedSubmissionsBlockNewVersions() throws Exception {
        Team team = seedTeam("Team Approved");
        unlock(team.getId(), PhaseCode.PROBLEM);
        String submissionId = submitAndReturnId(team.getId(), "PROBLEM", pdfFile(), null);

        review(submissionId, "{\"decision\":\"APPROVED\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.decision").value("APPROVED"));
        submit(team.getId(), "PROBLEM", pdfFile(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESUBMISSION_NOT_ALLOWED"));
        assertThat(phaseUnlocked(team.getId(), PhaseCode.PITCH)).isFalse();
    }

    @Test
    void reviewValidatesDecisionAndImmutableHistory() throws Exception {
        Team team = seedTeam("Team Review");
        unlock(team.getId(), PhaseCode.PROBLEM);
        String submissionId = submitAndReturnId(team.getId(), "PROBLEM", pdfFile(), null);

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

        String submissionId = submitAndReturnId(team.getId(), "PROBLEM", pdfFile(), null);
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
        submitAndReturnId(teamA.getId(), "PROBLEM", pdfFile(), null);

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
        String rejectedId = submitAndReturnId(teamA.getId(), "PROBLEM", pdfFile(), null);
        submitAndReturnId(teamB.getId(), "PROBLEM", pdfFile(), null);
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
    void adminDetailIncludesFilesLinksAndVersionHistory() throws Exception {
        Team team = seedTeam("Team Detail");
        unlock(team.getId(), PhaseCode.IDEATE_BUILD);
        String firstId = submitAndReturnId(team.getId(), "IDEATE_BUILD", pdfFile(), VALID_LINKS);
        review(firstId, "{\"decision\":\"REJECTED\",\"rejectionNote\":\"v1 note\",\"resubmissionAllowed\":true}")
                .andExpect(status().isCreated());
        String secondId = submitAndReturnId(team.getId(), "IDEATE_BUILD", pdfFile(), VALID_LINKS);

        mockMvc.perform(get("/api/v1/admin/submissions/{id}", secondId).cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.team.name").value("Team Detail"))
                .andExpect(jsonPath("$.versionNumber").value(2))
                .andExpect(jsonPath("$.files.length()").value(1))
                .andExpect(jsonPath("$.links.length()").value(5))
                .andExpect(jsonPath("$.versions.length()").value(2))
                .andExpect(jsonPath("$.versions[1].review.rejectionNote").value("v1 note"));
        mockMvc.perform(get("/api/v1/admin/submissions/{id}", UUID.randomUUID()).cookie(adminCookie))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SUBMISSION_NOT_FOUND"));
    }

    @Test
    void downloadUrlIsAdminOnlyAndLocalLinkIsOneTime() throws Exception {
        Team team = seedTeam("Team Download");
        unlock(team.getId(), PhaseCode.PROBLEM);
        String submissionId = submitAndReturnId(team.getId(), "PROBLEM", pdfFile(), null);
        String fileId = jdbcTemplate.queryForObject(
                "SELECT id FROM submission_files WHERE submission_id = ?::uuid",
                String.class, UUID.fromString(submissionId));

        mockMvc.perform(get("/api/v1/admin/submissions/{id}/files/{fileId}/download-url", submissionId, fileId)
                        .cookie(participantCookie(team.getId())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/submissions/{id}/files/{fileId}/download-url", submissionId, fileId))
                .andExpect(status().isUnauthorized());

        MvcResult result = mockMvc.perform(
                        get("/api/v1/admin/submissions/{id}/files/{fileId}/download-url", submissionId, fileId)
                                .cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.url").exists())
                .andReturn();
        String url = JsonPath.read(result.getResponse().getContentAsString(), "$.url");
        assertThat(url).startsWith("/api/v1/files/local/");

        MvcResult download = mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("attachment")))
                .andReturn();
        assertThat(download.getResponse().getContentAsByteArray()).isEqualTo(PDF_BYTES);

        mockMvc.perform(get(url))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("FILE_NOT_FOUND"));
        mockMvc.perform(get("/api/v1/admin/submissions/{id}/files/{fileId}/download-url",
                        submissionId, UUID.randomUUID()).cookie(adminCookie))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("FILE_NOT_FOUND"));
    }

    @Test
    void submitRequiresParticipantSessionAndCsrf() throws Exception {
        Team team = seedTeam("Team Security");
        unlock(team.getId(), PhaseCode.PROBLEM);

        CsrfResult anonymousCsrf = participantCsrf(new Cookie("PARTICIPANT_SESSION", "invalid-token"));
        mockMvc.perform(multipart("/api/v1/participant/phases/PROBLEM/submissions")
                        .file(pdfFile())
                        .cookie(anonymousCsrf.csrfCookie())
                        .header("X-XSRF-TOKEN", anonymousCsrf.token()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        Cookie participant = participantCookie(team.getId());
        mockMvc.perform(multipart("/api/v1/participant/phases/PROBLEM/submissions")
                        .file(pdfFile())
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
                return submit(team.getId(), "PROBLEM", pdfFile(), null)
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

    private MockMultipartFile pdfFile() {
        return new MockMultipartFile("file", "problem.pdf", "application/pdf", PDF_BYTES);
    }

    private org.springframework.test.web.servlet.ResultActions submit(
            UUID teamId, String phase, MockMultipartFile file, String links) throws Exception {
        Cookie participant = participantCookie(teamId);
        CsrfResult csrf = participantCsrf(participant);
        org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder builder =
                multipart("/api/v1/participant/phases/{phase}/submissions", phase)
                .file(file)
                .cookie(csrf.sessionCookie(), csrf.csrfCookie())
                .header("X-XSRF-TOKEN", csrf.token());
        if (links != null) {
            builder.param("links", links);
        }
        return mockMvc.perform(builder);
    }

    private String submitAndReturnId(UUID teamId, String phase, MockMultipartFile file, String links)
            throws Exception {
        MvcResult result = submit(teamId, phase, file, links)
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private org.springframework.test.web.servlet.ResultActions review(String submissionId, String body)
            throws Exception {
        return mockMvc.perform(withAdminCsrf(
                        post("/api/v1/admin/submissions/{id}/reviews", submissionId))
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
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
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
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
