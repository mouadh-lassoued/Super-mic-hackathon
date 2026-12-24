# Open Decisions and Unknowns

The coding agent must not silently decide these product questions. Keep the implementation flexible where possible and ask the project owner before a decision becomes necessary.

## Confirmed to be deferred

### Event-wide closure
The owner explicitly postponed event closure until a later team meeting. Do not implement a global close-event operation, global submission shutdown, or event closure workflow now.

## Product questions still open

1. **Technology stack:** Backend framework, frontend frameworks, storage provider, email provider, hosting, and deployment approach are not yet confirmed for this rebuild.
2. **Team-level registration fields:** Team name is likely useful, but the exact team-level fields have not been explicitly listed.
3. **Team code lifecycle:** Expiration, regeneration, revocation, and whether a code can be manually resent need confirmation. Apply rate limiting regardless.
4. **Participant session lifecycle:** Exact session lifetime, logout behavior, and admin session revocation UI are not specified. Session must persist across browser restarts and multiple devices must be supported.
5. **Deadlines:** Submission deadlines are TBD. Do not implement deadline-based locking.
6. **Phase 3 file constraints:** Accepted Pitch Deck formats and maximum file size are TBD.
7. **Phase 3 rubric:** Jury evaluation is out of 60, but detailed criteria and score breakdown are not provided.
8. **Jury access:** It is not yet clear whether jury members use the same admin accounts and permissions or a separate evaluation interface. Current confirmed rule: multiple admins have equal permissions.
9. **Scoring permissions:** Admins can enter scores. It is not specified whether scores can be edited after finalization or whether a score requires a comment.
10. **Review behavior:** Approval is required before a submission counts as approved. Admins can override progression by unlocking any phase. Confirm whether a rejected submission that is not eligible for resubmission can still be overridden by an admin unlocking a later phase (the general override rule suggests yes).
11. **Team member changes:** Admins can add members after registration. Exact rules for removing members and handling a team that would fall below three members need confirmation.
12. **Registration duplicate handling:** Rules for duplicate email addresses across teams and duplicate team names are not specified.
13. **Email delivery failures:** Decide whether registration remains pending, is committed with retry, or requires admin intervention when one or more member emails fail.
14. **File retention:** Retention period and deletion policy are not specified.
15. **Realtime expectations:** The dashboard should provide a live overview, but the acceptable update latency and implementation mechanism are not specified.

## Confirmed facts not to reopen without reason

- Three independent frontends, one shared backend.
- Approximately 40 teams.
- 24-hour event.
- Participants use personal laptops.
- Teams contain 3–5 members.
- One member registers the whole team.
- Member fields: full name, email, phone number, optional university (phone added by owner 2026-12-24).
- Same six-digit team code is emailed to every member.
- Only admins can edit team data after registration.
- Team code creates a device-scoped session.
- Session persists across refreshes and browser restarts.
- Multiple devices can use the same team code simultaneously.
- REGISTER is always open.
- Other phases are controlled per team by admins.
- Admins can unlock phases in any order.
- Individual and bulk unlock are required; bulk unlock needs a safety guard.
- Admins manually control locks; no automatic deadline locking.
- Phase 1 requires a PDF.
- Phase 2 requires a PDF and five named links.
- Phase 3 requires a Pitch Deck.
- Admin review is required.
- Rejection can include a note and a resubmission permission decision.
- Admins can download submissions.
- Multiple admins have equal permissions.
- Admins can enter scores.
- Scores are 20 + 20 + 60 = 100.
- Scores and approval decisions are separate.
