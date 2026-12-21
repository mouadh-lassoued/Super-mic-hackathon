package com.supermariohackathon.repository;

import com.supermariohackathon.entity.SubmissionFile;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubmissionFileRepository extends JpaRepository<SubmissionFile, UUID> {

    List<SubmissionFile> findBySubmissionId(UUID submissionId);

    List<SubmissionFile> findBySubmissionIdIn(Collection<UUID> submissionIds);

    Optional<SubmissionFile> findByIdAndSubmissionId(UUID id, UUID submissionId);

    void deleteBySubmissionIdIn(Collection<UUID> submissionIds);
}
