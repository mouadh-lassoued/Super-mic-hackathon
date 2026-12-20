package com.supermariohackathon.registration.api;

import java.util.UUID;

public record RegistrationResponse(UUID teamId, int memberCount, String message) {
}
