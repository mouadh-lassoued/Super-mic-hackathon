package com.supermariohackathon.repository;

import com.supermariohackathon.entity.ParticipantSession;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ParticipantSessionRepository extends JpaRepository<ParticipantSession, UUID> {

    Optional<ParticipantSession> findByTokenHash(String tokenHash);

    List<ParticipantSession> findByTeamIdOrderByCreatedAtDesc(UUID teamId);

    Optional<ParticipantSession> findByIdAndTeamId(UUID id, UUID teamId);

    @Query("select count(s) from ParticipantSession s where s.teamId = :teamId "
            + "and s.revokedAt is null and (s.expiresAt is null or s.expiresAt > :now)")
    long countActiveByTeamId(@Param("teamId") UUID teamId, @Param("now") Instant now);

    @Query("select s.teamId, count(s) from ParticipantSession s where s.teamId in :teamIds "
            + "and s.revokedAt is null and (s.expiresAt is null or s.expiresAt > :now) group by s.teamId")
    List<Object[]> countActiveByTeamIds(@Param("teamIds") Collection<UUID> teamIds, @Param("now") Instant now);

    @Query("select count(s) from ParticipantSession s "
            + "where s.revokedAt is null and (s.expiresAt is null or s.expiresAt > :now)")
    long countActive(@Param("now") Instant now);
}
