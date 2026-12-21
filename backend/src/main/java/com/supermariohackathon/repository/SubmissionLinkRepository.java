package com.supermariohackathon.repository;

import com.supermariohackathon.entity.SubmissionLink;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubmissionLinkRepository extends JpaRepository<SubmissionLink, UUID> {

    List<SubmissionLink> findBySubmissionId(UUID submissionId);

    List<SubmissionLink> findBySubmissionIdIn(Collection<UUID> submissionIds);

    void deleteBySubmissionIdIn(Collection<UUID> submissionIds);
}
