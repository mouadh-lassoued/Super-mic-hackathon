# Suggested Implementation Plan

This is a proposed sequence. Confirm the technology stack and repository structure with the project owner before generating code.

## Stage 0 — Confirm technical decisions

Confirmed:
- Backend: Spring Boot (Java).
- Frontend: React, as three independent applications.
- Database: Supabase-hosted PostgreSQL.
- All three frontends communicate with one Spring Boot API.
- Spring Boot owns business logic, authentication, authorization, and database access.

Still confirm:
- Participant frontend integration contract with the 3D team.
- Whether to use Supabase Storage or another private object-storage provider.
- Email delivery provider.
- Admin authentication/session approach within Spring Security.
- Deployment target and environments.
- Java and Spring Boot versions.
- React tooling and versions.
- Repository layout (monorepo or separate repositories).

Do not allow React clients to connect directly to PostgreSQL. Do not expose Supabase service-role or other privileged keys in frontend bundles.

## Stage 1 — Project foundations

- Create repository structure.
- Configure environment-based settings.
- Configure database connection and migrations.
- Add health checks and structured logging.
- Establish API error format and validation conventions.
- Add automated tests and CI basics.

## Stage 2 — Core domain and registration

- Implement teams and members.
- Enforce 3–5 members.
- Implement registration transaction.
- Generate shared six-digit team code.
- Integrate email delivery to every member.
- Ensure email failures are handled safely and retryable.
- Add registration tests.

## Stage 3 — Authentication

- Implement participant code verification.
- Add rate limiting.
- Create persistent device-scoped sessions.
- Support multiple concurrent sessions per team.
- Implement admin authentication.
- Test authorization boundaries.

## Stage 4 — Phase access

- Seed the four known phases.
- Keep REGISTER permanently accessible.
- Implement team-specific lock/unlock.
- Implement bulk unlock with a safety confirmation in the admin UI.
- Ensure admins can unlock phases in any order.
- Add backend authorization tests.

## Stage 5 — Submissions and storage

- Implement Phase 1 PDF submission.
- Implement Phase 2 PDF and five named links.
- Implement Phase 3 Pitch Deck upload.
- Implement private file storage and authorized downloads.
- Implement version history.
- Implement review, rejection notes, and resubmission permission.
- Add file validation and tests.

## Stage 6 — Evaluation and monitoring

- Implement phase score entry and validation.
- Enforce 20/20/60 maximums.
- Calculate total out of 100.
- Keep scores separate from approval state.
- Implement admin dashboard statistics.
- Add live-update behavior.

## Stage 7 — Frontend integration

- Integrate registration frontend.
- Integrate participant frontend with code verification, team state, phase access, and submission APIs.
- Build admin frontend.
- Test the complete participant and organizer journeys.

## Stage 8 — Deployment and hardening

- Configure production secrets and environment variables.
- Configure HTTPS and CORS for the three frontends.
- Configure database backups.
- Verify private storage access.
- Test rate limits and authorization.
- Test simultaneous registrations, submissions, and admin operations.
- Prepare operational documentation.

## Definition of done

A feature is not complete merely because the happy path works. Include:
- Backend validation.
- Authorization tests.
- Failure-state handling.
- Relevant audit records.
- API documentation.
- Frontend loading, success, and error states.
- Automated tests for important business rules.
