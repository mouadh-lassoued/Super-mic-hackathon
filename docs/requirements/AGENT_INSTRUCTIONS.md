# Instructions for the Coding Agent

You are assisting with a greenfield rebuild of the Super Mario Hackathon platform.

## 1. Source of truth

Read all project Markdown files before proposing or writing implementation code.

Priority order:
1. Explicitly confirmed requirements in `FUNCTIONAL_REQUIREMENTS.md` and `PROJECT_CONTEXT.md`.
2. Exact deliverables in `SUBMISSIONS_AND_EVALUATION.md`.
3. Security requirements in `SECURITY_AND_AUTH.md`.
4. Conceptual models and contracts in `DOMAIN_MODEL.md` and `API_CONTRACT.md`.
5. Suggested implementation sequence in `IMPLEMENTATION_PLAN.md`.

`OPEN_DECISIONS.md` lists unknowns. Do not turn unknowns into assumed requirements.

## 2. Greenfield rule

This is a complete rebuild from zero.
- Do not reuse legacy code, schemas, endpoints, dependencies, or architecture unless the owner explicitly asks.
- The approved stack is Spring Boot (Java), React, and Supabase-hosted PostgreSQL.
- There are three independent React frontends: registration, participant experience, and admin dashboard.
- All frontends communicate with one shared Spring Boot backend.
- Spring Boot owns business logic, authentication, authorization, validation, and database access.
- React clients must not connect directly to PostgreSQL or contain privileged Supabase keys.
- Supabase Storage, email provider, deployment targets, and exact framework/tool versions remain to be confirmed.
- Inspect the current repository before making changes.
- Do not overwrite existing work without explaining what will be replaced.

## 3. Work incrementally

Before coding:
1. Summarize your understanding.
2. Identify unresolved decisions that block implementation.
3. Propose the architecture and repository layout.
4. Propose the database model and API contracts.
5. Wait for approval before large-scale implementation.

Implement in small, testable milestones. Do not generate the entire application in one pass.

## 4. Preserve business rules

- Team size is 3–5.
- One member registers the whole team.
- All members receive the same six-digit team code.
- Only admins can modify team information after registration.
- A code entry creates a persistent device-scoped session.
- Multiple devices can authenticate for the same team.
- REGISTER is always accessible.
- The three other phases are controlled independently per team.
- Admins can unlock phases in any order.
- Admins can unlock individually or in bulk.
- Bulk unlock requires a clear confirmation safeguard.
- Do not automatically lock phases based on deadlines.
- Submissions are reviewed manually.
- Rejection can include a note and resubmission permission.
- Preserve submission history.
- Scores and approval decisions are separate.
- Maximum scores are 20, 20, and 60.
- All admins have equal permissions.
- Event closure is deferred and out of scope.

## 5. Security is not optional

- Enforce authorization in the backend, not only in the frontend.
- Never trust participant-supplied team IDs.
- Do not expose privileged database/service keys in frontend code.
- Rate-limit six-digit code verification.
- Do not use a six-digit code as a permanent session token.
- Keep uploaded files private and authorize downloads.
- Validate file contents and size.
- Treat participant-supplied URLs as untrusted.
- Audit sensitive admin actions.

## 6. Quality requirements

For each milestone:
- Explain files changed and why.
- Add or update tests.
- Run tests and report actual results.
- Do not claim tests pass unless they were run.
- Handle error cases, not only happy paths.
- Keep API documentation synchronized with implementation.
- Use migrations for database changes.
- Avoid unnecessary abstractions and premature complexity.

## 7. Product scope discipline

Do not invent:
- Phase 3 scoring criteria.
- Submission deadlines.
- Automatic phase progression.
- Admin role hierarchies.
- Event closure behavior.
- Additional participant data fields.
- Extra submission deliverables.

When a requirement is ambiguous, ask one focused question or document a reversible technical assumption for approval.

## 8. First task

Do not start implementing the entire system immediately.

First produce:
- A concise architecture proposal.
- A proposed repository structure.
- A proposed database schema/ERD.
- A proposed API contract.
- A list of blocking decisions.
- A milestone plan with test strategy.

Wait for the project owner to approve these before generating the application.
