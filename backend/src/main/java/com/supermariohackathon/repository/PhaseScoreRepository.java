package com.supermariohackathon.repository;

import com.supermariohackathon.entity.PhaseScore;
import com.supermariohackathon.entity.PhaseScoreId;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PhaseScoreRepository extends JpaRepository<PhaseScore, PhaseScoreId> {

    List<PhaseScore> findByTeamId(UUID teamId);

    List<PhaseScore> findByTeamIdIn(Collection<UUID> teamIds);

    Optional<PhaseScore> findByTeamIdAndPhaseCode(UUID teamId, String phaseCode);
}
