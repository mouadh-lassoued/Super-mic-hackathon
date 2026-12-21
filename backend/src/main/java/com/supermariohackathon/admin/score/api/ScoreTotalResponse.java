package com.supermariohackathon.admin.score.api;

import java.math.BigDecimal;

public record ScoreTotalResponse(BigDecimal score, int maxScore, boolean complete) {
}
