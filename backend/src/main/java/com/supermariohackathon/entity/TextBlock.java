package com.supermariohackathon.entity;

import java.util.List;

public enum TextBlock {
    PROBLEM,
    REFRAMED_QUESTION,
    OPTIMAL_IMPACT,
    POSSIBLE_SOLUTIONS,
    CONTEXT_CONSTRAINTS,
    PITCH,
    MVP,
    SDG_INTERSECTION,
    WRITTEN_PITCH,
    FEASIBILITY_TIMELINE;

    public static List<TextBlock> forPhase(PhaseCode phase) {
        return switch (phase) {
            case PROBLEM -> List.of(
                    PROBLEM, REFRAMED_QUESTION, OPTIMAL_IMPACT, POSSIBLE_SOLUTIONS, CONTEXT_CONSTRAINTS, PITCH);
            case IDEATE_BUILD -> List.of(MVP, SDG_INTERSECTION, WRITTEN_PITCH, FEASIBILITY_TIMELINE);
            case PITCH -> List.of(PITCH);
        };
    }
}
