# Super Mario Hackathon — Agent Documentation

This folder contains the project context and implementation guidance for rebuilding the hackathon platform from zero.

> **Owner revisions 2026-12-22 (M9), superseding parts of these original requirements:**
> submissions are structured text blocks + links (no PDFs, no file storage — see
> `../milestone-9-text-submissions.md`); the experimental registration frontend was removed
> (registration is API-only for partner teams; the repo ships the participant shell and the admin
> platform). The backend registration API, team-code email flow, and all other requirements stand.

## Read these files in order

1. `PROJECT_CONTEXT.md` — the product overview and agreed operating model.
2. `FUNCTIONAL_REQUIREMENTS.md` — functional requirements and business rules.
3. `SUBMISSIONS_AND_EVALUATION.md` — exact deliverables and scoring.
4. `DOMAIN_MODEL.md` — suggested domain entities and relationships.
5. `API_CONTRACT.md` — conceptual API surface and expected behavior.
6. `SECURITY_AND_AUTH.md` — authentication, authorization, and security requirements.
7. `ADMIN_PLATFORM.md` — admin dashboard behavior.
8. `IMPLEMENTATION_PLAN.md` — suggested build sequence.
9. `OPEN_DECISIONS.md` — unresolved questions; do not silently invent answers.
10. `AGENT_INSTRUCTIONS.md` — instructions for the coding agent.

## Important project rules

- This is a greenfield rebuild. Do not reuse assumptions, code, schemas, or architecture from earlier implementations.
- There are three independent frontends: registration, participant experience, and admin dashboard.
- All three frontends communicate with one shared backend.
- Event closure is deliberately out of scope for now.
- Confirmed stack: Spring Boot backend, three independent React frontends, and Supabase-hosted PostgreSQL.
- Do not begin large-scale implementation until the human has approved the repository structure, API contract, and remaining infrastructure decisions.
- Treat requirements marked TBD or unresolved as unknown. Ask before making product-level decisions.

## Current scope

The product supports approximately 40 teams in a 24-hour hackathon. Each team has 3–5 members. Teams register before the event, receive a shared six-digit code by email, verify on the participant platform, submit phase deliverables, and have submissions reviewed by organizers.
