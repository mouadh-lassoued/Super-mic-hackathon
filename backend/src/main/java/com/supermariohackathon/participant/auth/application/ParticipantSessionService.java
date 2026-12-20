package com.supermariohackathon.participant.auth.application;

import com.supermariohackathon.config.SecurityProperties;
import com.supermariohackathon.entity.ParticipantSession;
import com.supermariohackathon.entity.Team;
import com.supermariohackathon.exception.ApiException;
import com.supermariohackathon.repository.ParticipantSessionRepository;
import com.supermariohackathon.repository.TeamRepository;
import com.supermariohackathon.security.ParticipantPrincipal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ParticipantSessionService {

    private static final int TOKEN_BYTES = 32;
    private static final Duration DEFAULT_LIFETIME = Duration.ofDays(30);

    private final ParticipantSessionRepository sessionRepository;
    private final TeamRepository teamRepository;
    private final Duration sessionLifetime;
    private final SecureRandom secureRandom = new SecureRandom();

    public ParticipantSessionService(
            ParticipantSessionRepository sessionRepository,
            TeamRepository teamRepository,
            SecurityProperties properties) {
        this.sessionRepository = sessionRepository;
        this.teamRepository = teamRepository;
        this.sessionLifetime = properties.participantSessionCookieMaxAge() == null
                ? DEFAULT_LIFETIME
                : properties.participantSessionCookieMaxAge();
    }

    @Transactional
    public String create(UUID teamId) {
        String rawToken = generateToken();
        Instant expiresAt = Instant.now().plus(sessionLifetime);
        sessionRepository.save(new ParticipantSession(teamId, hashToken(rawToken), expiresAt));
        return rawToken;
    }

    @Transactional
    public Optional<ParticipantPrincipal> authenticate(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        Optional<ParticipantSession> found = sessionRepository.findByTokenHash(hashToken(rawToken));
        if (found.isEmpty()) {
            return Optional.empty();
        }
        ParticipantSession session = found.get();
        Instant now = Instant.now();
        if (!session.isActive(now)) {
            return Optional.empty();
        }
        Optional<Team> team = teamRepository.findById(session.getTeamId());
        if (team.isEmpty()) {
            return Optional.empty();
        }
        session.touch(now);
        return Optional.of(new ParticipantPrincipal(session.getId(), team.get().getId(), team.get().getName()));
    }

    @Transactional
    public void revoke(UUID sessionId) {
        sessionRepository.findById(sessionId).ifPresent(session -> session.revoke(Instant.now(), null));
    }

    @Transactional(readOnly = true)
    public List<ParticipantSession> listForTeam(UUID teamId) {
        if (!teamRepository.existsById(teamId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "TEAM_NOT_FOUND", "Team not found");
        }
        return sessionRepository.findByTeamIdOrderByCreatedAtDesc(teamId);
    }

    @Transactional
    public ParticipantSession revokeForTeam(UUID teamId, UUID sessionId, UUID adminId) {
        ParticipantSession session = sessionRepository.findByIdAndTeamId(sessionId, teamId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "Participant session not found"));
        session.revoke(Instant.now(), adminId);
        return session;
    }

    private String generateToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hashToken(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
