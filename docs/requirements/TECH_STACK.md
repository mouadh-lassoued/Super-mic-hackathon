# Technology Stack Decision

## Confirmed

| Layer | Technology | Responsibility |
|---|---|---|
| Backend | Spring Boot (Java) | REST API, business logic, authentication, authorization, validation, orchestration |
| Registration frontend | React | Team registration before the event |
| Participant frontend | React | Participant-facing Mario-themed experience integration |
| Admin frontend | React | Organizer dashboard |
| Database | Supabase-hosted PostgreSQL | Persistent application data |

## Architecture

Three independent React applications communicate with one shared Spring Boot backend.

```text
Registration React ─┐
Participant React ──┼── HTTPS/REST ──> Spring Boot API ──> Supabase PostgreSQL
Admin React ────────┘
```

Spring Boot is the only application layer that accesses the database. React clients must not connect directly to PostgreSQL.

## Supabase boundary

Supabase is currently selected as the hosted PostgreSQL platform.

Not yet decided:
- Whether Supabase Storage will store PDFs and Pitch Decks.
- Whether another private object-storage service will be used.
- Email delivery provider.

Do not assume Supabase Auth will be used. The current architecture assigns application authentication and authorization to Spring Boot. Any change to that boundary requires explicit approval.

Never expose a Supabase service-role key or database credentials in React code. Store secrets in backend environment configuration or a secret manager.

## Backend responsibilities

Spring Boot owns:
- Team registration and member management.
- Six-digit shared team-code generation and verification.
- Device-scoped participant sessions.
- Admin authentication and authorization.
- Team-specific phase access.
- Submission creation, versioning, and review.
- Resubmission permissions.
- Scores and totals.
- File-storage integration (provider TBD).
- Email delivery integration (provider TBD).
- Audit records.

## Frontend responsibilities

Each React application owns its own user experience and communicates through documented backend APIs.

- Registration React: collect team and member details; show registration status.
- Participant React: integrate with the 3D experience; verify the team code; display phase access and submission instructions; submit deliverables.
- Admin React: manage teams, members, phase access, submissions, reviews, and scores.

Frontend visibility is never a substitute for backend authorization.

## Decisions still required

1. Supabase Storage or alternative private file storage.
2. Email provider (for example, Resend; not yet selected).
3. Hosting for Spring Boot and all three React applications.
4. Java and Spring Boot versions.
5. React build tooling and package manager.
6. Monorepo versus separate repositories.
7. Exact participant frontend API integration contract.
