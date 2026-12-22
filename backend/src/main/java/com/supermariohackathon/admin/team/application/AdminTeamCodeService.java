package com.supermariohackathon.admin.team.application;

import com.supermariohackathon.admin.audit.AuditLogWriter;
import com.supermariohackathon.admin.team.api.ResendCodeResponse;
import com.supermariohackathon.entity.EmailDelivery;
import com.supermariohackathon.entity.EmailDeliveryStatus;
import com.supermariohackathon.entity.Team;
import com.supermariohackathon.entity.TeamMember;
import com.supermariohackathon.exception.ApiException;
import com.supermariohackathon.registration.application.TeamRegisteredEvent;
import com.supermariohackathon.repository.EmailDeliveryRepository;
import com.supermariohackathon.repository.TeamMemberRepository;
import com.supermariohackathon.repository.TeamRepository;
import com.supermariohackathon.security.AdminPrincipal;
import com.supermariohackathon.security.TeamCodeCrypto;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminTeamCodeService {

    private static final int CODE_SPACE = 1_000_000;
    private static final int MAX_CODE_GENERATION_ATTEMPTS = 50;

    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final EmailDeliveryRepository emailDeliveryRepository;
    private final TeamCodeCrypto teamCodeCrypto;
    private final AuditLogWriter auditLogWriter;
    private final ApplicationEventPublisher eventPublisher;
    private final SecureRandom secureRandom = new SecureRandom();

    public AdminTeamCodeService(
            TeamRepository teamRepository,
            TeamMemberRepository teamMemberRepository,
            EmailDeliveryRepository emailDeliveryRepository,
            TeamCodeCrypto teamCodeCrypto,
            AuditLogWriter auditLogWriter,
            ApplicationEventPublisher eventPublisher) {
        this.teamRepository = teamRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.emailDeliveryRepository = emailDeliveryRepository;
        this.teamCodeCrypto = teamCodeCrypto;
        this.auditLogWriter = auditLogWriter;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public ResendCodeResponse resendCode(UUID teamId, AdminPrincipal principal) {
        Team team = teamRepository.findByIdForUpdate(teamId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TEAM_NOT_FOUND", "Team not found"));
        List<TeamMember> members = teamMemberRepository.findByTeamIdOrderByCreatedAtAscIdAsc(teamId);
        int previousGeneration = team.getVerificationCodeGeneration();
        int generation = previousGeneration;
        boolean regenerated = false;
        int queued = 0;
        Instant now = Instant.now();

        if (team.getVerificationCodeCiphertext() == null) {
            // The code was already delivered to everyone and its ciphertext cleared, so the
            // old code cannot be recovered or resent: generate a new one and bump the generation.
            String code = generateUniqueCode();
            generation = previousGeneration + 1;
            team.regenerateVerificationCode(teamCodeCrypto.hash(code), teamCodeCrypto.encrypt(code), generation);
            teamRepository.saveAndFlush(team);
            regenerated = true;
            for (TeamMember member : members) {
                emailDeliveryRepository.save(
                        new EmailDelivery(teamId, member.getId(), member.getEmail(), generation));
                queued++;
            }
            emailDeliveryRepository.flush();
        } else {
            Map<UUID, EmailDelivery> deliveriesByMember = emailDeliveryRepository
                    .findByTeamIdAndCodeGeneration(teamId, previousGeneration).stream()
                    .collect(Collectors.toMap(EmailDelivery::getTeamMemberId, Function.identity(), (a, b) -> a));
            for (TeamMember member : members) {
                EmailDelivery delivery = deliveriesByMember.get(member.getId());
                if (delivery == null) {
                    emailDeliveryRepository.save(new EmailDelivery(
                            teamId, member.getId(), member.getEmail(), previousGeneration));
                    queued++;
                } else if (delivery.getStatus() != EmailDeliveryStatus.SENT) {
                    delivery.requeue(now);
                    emailDeliveryRepository.save(delivery);
                    queued++;
                }
            }
            emailDeliveryRepository.flush();
        }

        Map<String, Object> oldValue = new LinkedHashMap<>();
        oldValue.put("codeGeneration", previousGeneration);
        Map<String, Object> newValue = new LinkedHashMap<>();
        newValue.put("codeGeneration", generation);
        newValue.put("regenerated", regenerated);
        newValue.put("queuedDeliveryCount", queued);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("teamId", teamId);
        metadata.put("memberCount", members.size());
        auditLogWriter.record(
                principal.adminId(),
                regenerated ? "CODE_REGENERATED" : "CODE_RESENT",
                "TEAM",
                teamId.toString(),
                oldValue,
                newValue,
                metadata);

        eventPublisher.publishEvent(new TeamRegisteredEvent(teamId));
        return new ResendCodeResponse(teamId, generation, regenerated, queued);
    }

    private String generateUniqueCode() {
        for (int attempt = 0; attempt < MAX_CODE_GENERATION_ATTEMPTS; attempt++) {
            String code = "%06d".formatted(secureRandom.nextInt(CODE_SPACE));
            if (!teamRepository.existsByVerificationCodeHash(teamCodeCrypto.hash(code))) {
                return code;
            }
        }
        throw new IllegalStateException("Unable to generate a unique verification code");
    }
}
