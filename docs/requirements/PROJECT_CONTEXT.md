# Project Context

## Product summary

The project is a Super Mario-themed hackathon platform for a 24-hour event. Participants interact with an immersive participant frontend containing four rooms:

- REGISTER
- PROBLEM?
- IDEATE + BUILD
- PITCH

The participant frontend contains the 3D world and visual effects. The current project owner is responsible for the registration system, backend, and admin platform, not for building the 3D world.

## Applications and architecture

There are three independent frontends connected to one shared backend:

1. **Registration frontend** — used before the event to register an entire team.
2. **Participant frontend** — the immersive Mario-themed experience used during the event.
3. **Admin frontend** — used by organizers to manage teams, phases, submissions, and scores.

The backend is the single source of truth for business rules, access decisions, submissions, evaluation, and team data.

A PostgreSQL database is the current database direction discussed by the team. Supabase-hosted PostgreSQL is a possible hosting option, not a confirmed requirement. Confirmed stack:
- **Backend:** Spring Boot (Java).
- **Frontend:** React, with three independent applications: registration, participant experience, and admin dashboard.
- **Database:** Supabase-hosted PostgreSQL.

The three React applications communicate with the Spring Boot REST API. Spring Boot owns business logic, authentication, authorization, validation, and database access. React applications must not connect directly to PostgreSQL or contain privileged Supabase keys.

Still to decide:
- Whether Supabase Storage will be used for submitted PDFs and Pitch Decks.
- Email delivery provider.
- Hosting/deployment targets for the backend and frontends.
- Java/Spring Boot versions and React tooling.

## Event context

- Duration: 24 hours.
- Expected scale: approximately 40 teams.
- Participants use their own laptops.
- Multiple organizers use the admin platform.
- All admins have equal permissions.
- Event closure is not currently in scope and must be discussed at a later team meeting.

## Participant journey

### Before the event

1. One member registers the entire team through the registration frontend.
2. A team must contain between 3 and 5 members, inclusive.
3. Each member has a full name, email, phone number, and optional university (phone added by owner 2026-12-24).
4. On successful registration, the team is created.
5. One shared six-digit code is generated for the team.
6. The same team code is emailed to every registered member.
7. Once registration is submitted, participants cannot edit team details or add members themselves. Only admins can make changes.

### On event day

1. Participants open the participant frontend.
2. The REGISTER room is always available.
3. The team enters its shared six-digit code.
4. Successful verification creates a device-scoped participant session.
5. That session persists across page refreshes and browser restarts.
6. The same team may authenticate on multiple devices simultaneously. Each device has its own session.
7. The other three rooms are controlled by admins on a per-team basis.

## Room behavior

- REGISTER is always accessible and cannot be locked by admins.
- PROBLEM?, IDEATE + BUILD, and PITCH are individually controllable for each team.
- Admins can unlock phases in any order, regardless of previous phase approvals.
- Admins can unlock a phase for one team or use a bulk unlock action.
- Bulk unlock must have a deliberate safety guard, such as a confirmation step that clearly states the scope and number of affected teams.
- Locking and unlocking are fully controlled by admins. Do not implement automatic locking based on deadlines.
- Submission deadlines are TBD.

## Evaluation overview

| Phase | Evaluator | Maximum score |
|---|---|---:|
| PROBLÉMATIQUE | Technical team | 20 |
| IDÉATION, MVP ET IMPLÉMENTATION | Technical team | 20 |
| PITCH | Jury | 60 |
| **Total** | | **100** |

Admins must be able to enter numerical scores in the admin dashboard. Scoring and submission approval are separate concepts.

## Scope boundary

The coding agent must not implement event-wide closure, automatic deadline locking, or a participant-facing 3D world unless explicitly instructed later.
