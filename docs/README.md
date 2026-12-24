# Project Documentation

This directory contains the approved architecture and implementation guidance for the Super Mario Hackathon platform.

- [Architecture](architecture.md)
- [Database design](database.md)
- [API contract](api-contract.md)
- [API Reference v1 (Markdown)](api-reference.md) — team-facing integration contract, M9 text + link submissions (updated 2026-12-25, member phone required)
- [Security architecture](security.md)
- [Implementation roadmap](roadmap.md)
- [Milestone 1 — Project foundation](milestone-1-foundation.md)
- [Milestone 2 — Registration and email delivery](milestone-2-registration.md)
- [Milestone 3 — Authentication and sessions](milestone-3-authentication.md)
- [Milestone 4 — Admin team and phase management](milestone-4-admin-management.md)
- [Milestone 5 — Submissions, storage, and review](milestone-5-submissions.md)
- [Milestone 6 — Scoring, dashboard, and audit log access](milestone-6-scoring-dashboard.md)
- [Milestone 7 — Frontend integration](milestone-7-frontend-integration.md)
- [Milestone 7b — Admin team deletion](milestone-7b-team-deletion.md)
- [Milestone 7c — Dark mode](milestone-7c-dark-mode.md)
- [Milestone 8 — Hardening](milestone-8-hardening.md)
- [Milestone 9 — Text + link submissions (PDFs removed)](milestone-9-text-submissions.md)
- [Milestone 9b — Member phone numbers](milestone-9b-member-phone.md)
- Runbooks: [deployment & event-day operations](runbooks/deployment.md), [admin provisioning](runbooks/admin-provisioning.md)
- [Requirements](requirements/README.md) — original product requirements, context, and open decisions

Milestones 1–8 implement the full backend (registration, authentication, team/phase management, submissions, review, scoring, dashboard, audit access) and the frontends. M9 replaces PDF submissions with structured text blocks + links (owner decision 2026-12-22, breaking change applied before launch) and removes the experimental registration frontend — the repo now ships the participant integration shell and the admin platform; registration is API-only for partner teams. Deployment and the participant 3D-world integration contract remain.
