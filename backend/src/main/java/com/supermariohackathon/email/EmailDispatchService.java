package com.supermariohackathon.email;

import com.supermariohackathon.config.EmailProperties;
import com.supermariohackathon.entity.EmailDelivery;
import com.supermariohackathon.entity.EmailDeliveryStatus;
import com.supermariohackathon.entity.Team;
import com.supermariohackathon.repository.EmailDeliveryRepository;
import com.supermariohackathon.repository.TeamRepository;
import com.supermariohackathon.security.TeamCodeCrypto;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmailDispatchService {

    private static final long MAX_RETRY_DELAY_SECONDS = 3600;

    private final EmailDeliveryRepository emailDeliveryRepository;
    private final TeamRepository teamRepository;
    private final TeamCodeCrypto teamCodeCrypto;
    private final ResendEmailClient resendEmailClient;
    private final EmailProperties emailProperties;

    public EmailDispatchService(
            EmailDeliveryRepository emailDeliveryRepository,
            TeamRepository teamRepository,
            TeamCodeCrypto teamCodeCrypto,
            ResendEmailClient resendEmailClient,
            EmailProperties emailProperties) {
        this.emailDeliveryRepository = emailDeliveryRepository;
        this.teamRepository = teamRepository;
        this.teamCodeCrypto = teamCodeCrypto;
        this.resendEmailClient = resendEmailClient;
        this.emailProperties = emailProperties;
    }

    @Transactional
    public void dispatchDue() {
        List<EmailDelivery> deliveries = emailDeliveryRepository.findDueForUpdate(
                EmailDeliveryStatus.PENDING,
                Instant.now());
        for (EmailDelivery delivery : deliveries) {
            process(delivery);
        }
    }

    @Transactional
    public void dispatchDueForTeam(UUID teamId) {
        List<EmailDelivery> deliveries = emailDeliveryRepository.findDueForTeamForUpdate(
                teamId,
                EmailDeliveryStatus.PENDING,
                Instant.now());
        for (EmailDelivery delivery : deliveries) {
            process(delivery);
        }
    }

    private void process(EmailDelivery delivery) {
        Instant now = Instant.now();
        Team team = teamRepository.findById(delivery.getTeamId()).orElse(null);
        if (team == null) {
            delivery.markFailed(now, "Team not found");
            emailDeliveryRepository.save(delivery);
            return;
        }

        try {
            if (team.getVerificationCodeCiphertext() == null) {
                throw new EmailDeliveryException(false, "Verification code is no longer available");
            }
            String code = teamCodeCrypto.decrypt(team.getVerificationCodeCiphertext());
            String providerMessageId = resendEmailClient.sendTeamCode(
                    delivery.getRecipientEmail(),
                    team.getName(),
                    code,
                    "team-code-" + delivery.getId());
            delivery.markSent(providerMessageId, now);
            emailDeliveryRepository.save(delivery);
            emailDeliveryRepository.flush();

            long remaining = emailDeliveryRepository.countByTeamIdAndCodeGenerationAndStatusNot(
                    team.getId(),
                    delivery.getCodeGeneration(),
                    EmailDeliveryStatus.SENT);
            if (remaining == 0) {
                team.clearVerificationCodeCiphertext();
                teamRepository.save(team);
            }
        } catch (EmailDeliveryException exception) {
            handleFailure(delivery, now, exception.isRetryable(), exception.getMessage());
        } catch (RuntimeException exception) {
            handleFailure(delivery, now, false, "Unexpected email delivery error");
        }
    }

    private void handleFailure(EmailDelivery delivery, Instant now, boolean retryable, String error) {
        int attemptsAfterFailure = delivery.getAttemptCount() + 1;
        int maxAttempts = Math.max(1, emailProperties.maxAttempts());
        String safeError = truncate(error);

        if (retryable && attemptsAfterFailure < maxAttempts) {
            Instant nextAttemptAt = now.plusSeconds(backoffSeconds(attemptsAfterFailure));
            delivery.markRetry(now, nextAttemptAt, safeError);
        } else {
            delivery.markFailed(now, safeError);
        }
        emailDeliveryRepository.save(delivery);
    }

    private long backoffSeconds(int attempt) {
        long base = Math.max(0, emailProperties.retryBaseDelaySeconds());
        long multiplier = 1L << Math.min(attempt - 1, 10);
        return Math.min(MAX_RETRY_DELAY_SECONDS, base * multiplier);
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= 1000 ? value : value.substring(0, 1000);
    }
}
