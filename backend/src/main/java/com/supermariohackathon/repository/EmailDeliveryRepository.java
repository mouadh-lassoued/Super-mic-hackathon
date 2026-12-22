package com.supermariohackathon.repository;

import com.supermariohackathon.entity.EmailDelivery;
import com.supermariohackathon.entity.EmailDeliveryStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmailDeliveryRepository extends JpaRepository<EmailDelivery, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select delivery
            from EmailDelivery delivery
            where delivery.status = :status
              and delivery.nextAttemptAt <= :now
            order by delivery.nextAttemptAt
            """)
    List<EmailDelivery> findDueForUpdate(
            @Param("status") EmailDeliveryStatus status,
            @Param("now") Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select delivery
            from EmailDelivery delivery
            where delivery.teamId = :teamId
              and delivery.status = :status
              and delivery.nextAttemptAt <= :now
            order by delivery.nextAttemptAt
            """)
    List<EmailDelivery> findDueForTeamForUpdate(
            @Param("teamId") UUID teamId,
            @Param("status") EmailDeliveryStatus status,
            @Param("now") Instant now);

    long countByTeamIdAndCodeGenerationAndStatusNot(
            UUID teamId,
            int codeGeneration,
            EmailDeliveryStatus status);

    List<EmailDelivery> findByTeamIdAndCodeGeneration(UUID teamId, int codeGeneration);
}
