package com.supermariohackathon.registration.application;

import com.supermariohackathon.entity.EmailDelivery;
import com.supermariohackathon.entity.PhaseCode;
import com.supermariohackathon.entity.Team;
import com.supermariohackathon.entity.TeamMember;
import com.supermariohackathon.entity.TeamPhaseAccess;
import com.supermariohackathon.exception.ApiException;
import com.supermariohackathon.registration.api.RegisterTeamRequest;
import com.supermariohackathon.registration.api.RegistrationResponse;
import com.supermariohackathon.registration.api.TeamMemberRequest;
import com.supermariohackathon.repository.EmailDeliveryRepository;
import com.supermariohackathon.repository.TeamMemberRepository;
import com.supermariohackathon.repository.TeamPhaseAccessRepository;
import com.supermariohackathon.repository.TeamRepository;
import com.supermariohackathon.security.TeamCodeCrypto;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RegistrationService {

    private static final int MIN_MEMBERS = 3;
    private static final int MAX_MEMBERS = 5;
    private static final int CODE_SPACE = 1_000_000;
    private static final int MAX_CODE_GENERATION_ATTEMPTS = 50;

    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final TeamPhaseAccessRepository teamPhaseAccessRepository;
    private final EmailDeliveryRepository emailDeliveryRepository;
    private final TeamCodeCrypto teamCodeCrypto;
    private final ApplicationEventPublisher eventPublisher;
    private final SecureRandom secureRandom = new SecureRandom();

    public RegistrationService(
            TeamRepository teamRepository,
            TeamMemberRepository teamMemberRepository,
            TeamPhaseAccessRepository teamPhaseAccessRepository,
            EmailDeliveryRepository emailDeliveryRepository,
            TeamCodeCrypto teamCodeCrypto,
            ApplicationEventPublisher eventPublisher) {
        this.teamRepository = teamRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.teamPhaseAccessRepository = teamPhaseAccessRepository;
        this.emailDeliveryRepository = emailDeliveryRepository;
        this.teamCodeCrypto = teamCodeCrypto;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public RegistrationResponse register(RegisterTeamRequest request) {
        List<TeamMemberRequest> memberRequests = request.members();
        if (memberRequests == null || memberRequests.size() < MIN_MEMBERS || memberRequests.size() > MAX_MEMBERS) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "TEAM_SIZE_INVALID",
                    "A team must contain between 3 and 5 members");
        }

        String teamName = request.name().trim();
        if (teamRepository.existsByNameIgnoreCase(teamName)) {
            throw new ApiException(HttpStatus.CONFLICT, "TEAM_NAME_TAKEN", "Team name is already registered");
        }

        List<NormalizedMember> members = normalizeMembers(memberRequests);
        for (NormalizedMember member : members) {
            if (teamMemberRepository.existsByEmailIgnoreCase(member.email())) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "EMAIL_ALREADY_REGISTERED",
                        "A member email address is already registered");
            }
        }

        String code = generateUniqueCode();
        Team team = new Team(teamName, teamCodeCrypto.hash(code), teamCodeCrypto.encrypt(code));
        try {
            teamRepository.saveAndFlush(team);
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "TEAM_NAME_TAKEN", "Team name is already registered");
        }

        List<TeamMember> teamMembers = members.stream()
                .map(member -> new TeamMember(
                        team.getId(), member.fullName(), member.email(), member.university(), member.phone()))
                .toList();
        try {
            teamMemberRepository.saveAllAndFlush(teamMembers);
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "EMAIL_ALREADY_REGISTERED",
                    "A member email address is already registered");
        }

        List<TeamPhaseAccess> phaseAccesses = new ArrayList<>();
        for (PhaseCode phaseCode : PhaseCode.values()) {
            phaseAccesses.add(new TeamPhaseAccess(team.getId(), phaseCode));
        }
        teamPhaseAccessRepository.saveAll(phaseAccesses);

        List<EmailDelivery> deliveries = teamMembers.stream()
                .map(member -> new EmailDelivery(
                        team.getId(),
                        member.getId(),
                        member.getEmail(),
                        team.getVerificationCodeGeneration()))
                .toList();
        emailDeliveryRepository.saveAll(deliveries);

        eventPublisher.publishEvent(new TeamRegisteredEvent(team.getId()));

        return new RegistrationResponse(
                team.getId(),
                teamMembers.size(),
                "Registration received. The verification code is being sent to all members.");
    }

    private List<NormalizedMember> normalizeMembers(List<TeamMemberRequest> memberRequests) {
        Set<String> emails = new HashSet<>();
        List<NormalizedMember> members = new ArrayList<>();
        for (TeamMemberRequest memberRequest : memberRequests) {
            String fullName = memberRequest.fullName().trim();
            String email = memberRequest.email().trim().toLowerCase(Locale.ROOT);
            if (!emails.add(email)) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "EMAIL_ALREADY_REGISTERED",
                        "Each member must have a unique email address");
            }
            String university = memberRequest.university() == null || memberRequest.university().isBlank()
                    ? null
                    : memberRequest.university().trim();
            String phone = memberRequest.phone().trim();
            members.add(new NormalizedMember(fullName, email, university, phone));
        }
        return members;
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

    private record NormalizedMember(String fullName, String email, String university, String phone) {
    }
}
