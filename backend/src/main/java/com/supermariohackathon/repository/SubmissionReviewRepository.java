package com.supermariohackathon.repository;

import com.supermariohackathon.entity.SubmissionReview;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubmissionReviewRepository extends JpaRepository<SubmissionReview, UUID> {

    Optional<SubmissionReview> findBySubmissionId(UUID submissionId);

    List<SubmissionReview> findBySubmissionIdIn(Collection<UUID> submissionIds);

    long countByResubmissionAllowedTrue();

    void deleteBySubmissionIdIn(Collection<UUID> submissionIds);
}
