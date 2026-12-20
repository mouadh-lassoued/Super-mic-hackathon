package com.supermariohackathon.email;

import com.supermariohackathon.config.EmailProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class EmailDispatchScheduler {

    private final EmailDispatchService emailDispatchService;
    private final EmailProperties emailProperties;

    public EmailDispatchScheduler(EmailDispatchService emailDispatchService, EmailProperties emailProperties) {
        this.emailDispatchService = emailDispatchService;
        this.emailProperties = emailProperties;
    }

    @Scheduled(fixedDelayString = "${app.email.dispatch-interval-ms:5000}")
    public void dispatchDueEmails() {
        if (emailProperties.schedulerEnabled()) {
            emailDispatchService.dispatchDue();
        }
    }
}
