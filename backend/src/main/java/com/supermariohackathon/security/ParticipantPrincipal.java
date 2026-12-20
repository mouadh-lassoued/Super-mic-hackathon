package com.supermariohackathon.security;

import java.io.Serializable;
import java.security.Principal;
import java.util.UUID;

public record ParticipantPrincipal(UUID sessionId, UUID teamId, String teamName)
        implements Principal, Serializable {

    @Override
    public String getName() {
        return teamId.toString();
    }
}
