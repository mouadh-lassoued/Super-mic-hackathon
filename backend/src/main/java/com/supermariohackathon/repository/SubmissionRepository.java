package com.supermariohackathon.repository;

import com.supermariohackathon.entity.Submission;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SubmissionRepository extends JpaRepository<Submission, UUID>, JpaSpecificationExecutor<Submission> {

    List<Submission> findByTeamId(UUID teamId);

    List<Submission> findByTeamIdAndPhaseCodeOrderByVersionNumberDesc(UUID teamId, String phaseCode);

    Optional<Submission> findFirstByTeamIdAndPhaseCodeOrderByVersionNumberDesc(UUID teamId, String phaseCode);

    List<Submission> findByTeamIdInAndPhaseCode(List<UUID> teamIds, String phaseCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Submission s where s.id = :id")
    Optional<Submission> findByIdForUpdate(@Param("id") UUID id);

    @Query("select s.status, count(s) from Submission s group by s.status")
    List<Object[]> countGroupedByStatus();
}
