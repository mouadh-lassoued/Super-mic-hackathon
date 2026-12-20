package com.supermariohackathon.repository;

import com.supermariohackathon.entity.TeamMember;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TeamMemberRepository extends JpaRepository<TeamMember, UUID> {

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCaseAndIdNot(String email, UUID id);

    long countByTeamId(UUID teamId);

    Optional<TeamMember> findByIdAndTeamId(UUID id, UUID teamId);

    List<TeamMember> findByTeamIdOrderByCreatedAtAscIdAsc(UUID teamId);

    @Query("select m from TeamMember m where m.teamId in :teamIds order by m.teamId, m.createdAt, m.id")
    List<TeamMember> findAllByTeamIdIn(@Param("teamIds") Collection<UUID> teamIds);
}
