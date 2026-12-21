package com.supermariohackathon.admin.score.api;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record UpdateScoreRequest(@NotNull BigDecimal score) {
}
