package com.supermariohackathon.repository;

import com.supermariohackathon.entity.SubmissionText;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubmissionTextRepository extends JpaRepository<SubmissionText, UUID> {

    List<SubmissionText> findBySubmissionId(UUID submissionId);

    List<SubmissionText> findBySubmissionIdIn(Collection<UUID> submissionIds);

    void deleteBySubmissionIdIn(Collection<UUID> submissionIds);
}
