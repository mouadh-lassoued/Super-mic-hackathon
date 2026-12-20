package com.supermariohackathon.admin.auth.api;

import java.util.UUID;

public record AdminMeResponse(UUID id, String email, String displayName) {
}
