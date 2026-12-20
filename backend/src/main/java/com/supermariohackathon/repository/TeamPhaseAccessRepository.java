package com.supermariohackathon.repository;

import com.supermariohackathon.entity.TeamPhaseAccess;
import com.supermariohackathon.entity.TeamPhaseAccessId;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TeamPhaseAccessRepository extends JpaRepository<TeamPhaseAccess, TeamPhaseAccessId> {

    List<TeamPhaseAccess> findByTeamId(UUID teamId);

    Optional<TeamPhaseAccess> findByTeamIdAndPhaseCode(UUID teamId, String phaseCode);

    List<TeamPhaseAccess> findByTeamIdIn(Collection<UUID> teamIds);

    List<TeamPhaseAccess> findByTeamIdInAndPhaseCode(Collection<UUID> teamIds, String phaseCode);
}
