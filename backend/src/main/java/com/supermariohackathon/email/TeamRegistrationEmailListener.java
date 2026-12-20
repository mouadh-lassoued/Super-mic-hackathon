package com.supermariohackathon.email;

import com.supermariohackathon.config.EmailProperties;
import com.supermariohackathon.registration.application.TeamRegisteredEvent;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class TeamRegistrationEmailListener {

    private final EmailDispatchService emailDispatchService;
    private final EmailProperties emailProperties;

    public TeamRegistrationEmailListener(
            EmailDispatchService emailDispatchService,
            EmailProperties emailProperties) {
        this.emailDispatchService = emailDispatchService;
        this.emailProperties = emailProperties;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTeamRegistered(TeamRegisteredEvent event) {
        if (emailProperties.autoDispatch()) {
            emailDispatchService.dispatchDueForTeam(event.teamId());
        }
    }
}
