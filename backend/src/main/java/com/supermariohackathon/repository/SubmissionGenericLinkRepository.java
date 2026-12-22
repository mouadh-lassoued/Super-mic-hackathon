package com.supermariohackathon.repository;

import com.supermariohackathon.entity.SubmissionGenericLink;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubmissionGenericLinkRepository extends JpaRepository<SubmissionGenericLink, UUID> {

    List<SubmissionGenericLink> findBySubmissionIdOrderByPositionAsc(UUID submissionId);

    List<SubmissionGenericLink> findBySubmissionIdIn(Collection<UUID> submissionIds);

    void deleteBySubmissionIdIn(Collection<UUID> submissionIds);
}
