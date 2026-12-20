package com.supermariohackathon.entity;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public class TeamPhaseAccessId implements Serializable {

    private UUID teamId;
    private String phaseCode;

    public TeamPhaseAccessId() {
    }

    public TeamPhaseAccessId(UUID teamId, String phaseCode) {
        this.teamId = teamId;
        this.phaseCode = phaseCode;
    }

    public UUID getTeamId() {
        return teamId;
    }

    public String getPhaseCode() {
        return phaseCode;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof TeamPhaseAccessId that)) {
            return false;
        }
        return Objects.equals(teamId, that.teamId) && Objects.equals(phaseCode, that.phaseCode);
    }

    @Override
    public int hashCode() {
        return Objects.hash(teamId, phaseCode);
    }
}
