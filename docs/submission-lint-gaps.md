# Submission Rules Not Implemented (submit-cli v1.0.0 gap list)

Rules from the proposed `submit-cli` spec (pasted 2026-12-22) that the platform's submission mechanism does **not** enforce, and why. The spec is unconfirmed material; the confirmed requirements in `docs/requirements/` remain authoritative. Nothing below was implemented.

> **Historical note (M9, 2026-12-22):** this analysis describes the PDF-upload mechanism, which the owner has since replaced with structured text blocks + links (see [milestone-9-text-submissions.md](milestone-9-text-submissions.md)). The six Phase 1 blocks are now required text fields (structural enforcement of rule #1's layout, not its content). All content/semantic rules below remain manual admin review.

## Not enforced — content/semantic rules (manual admin review covers them)

| # | Rule from the spec | Why it is not enforced |
|---|---|---|
| 1 | Phase 1 PDF must contain the 6 blocks: problem, reframed question, optimal impact, possible solutions, context/constraints, pitch | Backend validates the PDF container (type, magic bytes, size), not its content. Parsing/grading PDF semantics is out of scope; the 6 questions are displayed in the participant UI and judged by the technical team during review. |
| 2 | Question must be "How might we…"/"To what extent…" — reject yes/no questions | Content-level judgment; not machine-checkable from a PDF upload. Manual review. |
| 3 | Impact must contain quantifiable metrics ("Reduce X by Y%") | Content-level judgment. Manual review. |
| 4 | At least 3 divergent solutions listed | Content-level judgment. Manual review. |
| 5 | Pitch: exactly 1 paragraph, maximum 4 lines | Would require PDF text extraction + line counting (fragile, layout-dependent). Manual review; rejection note + permitted resubmission is the enforcement loop. |
| 6 | MVP must be deliverable in 24h with $0 budget | Content/business judgment. Manual evaluation (/20). |
| 7 | MVP must use no-code/low-code, AI wrappers, or concierge — reject custom backend coding | Content judgment **and conflicts with confirmed requirements** (see below). |
| 8 | Exactly 3 UN SDGs, each with a 1-sentence justification | Content-level judgment. The SDG question is shown in the UI; manual review. |
| 9 | Written pitch structured strictly as Problem → Solution → Value Prop | Content-level judgment. Manual review. |
| 10 | Realism: forced 6–18 month timeline with month-by-month dependencies | Invented structure, not in the owner's deliverables (see below). Manual review. |

## Not enforced — external link checks (forbidden by the security guardrail)

All of these would require **fetching submitted URLs**, which `SECURITY_AND_AUTH.md` explicitly forbids (SSRF avoidance: "Never fetch submitted URLs from the backend"). The backend validates URL syntax only; admins open the links and judge.

| # | Rule from the spec | Why it is not enforced |
|---|---|---|
| 11 | BMC Canva link must be "View Only / anyone with the link can view" | Permission state is not visible from the URL; checking it requires fetching the page. Manual review. |
| 12 | GitHub repository must be public | Requires fetching the repo page/API. Manual review. |
| 13 | Brand guidelines doc must contain logo, typography, hex codes, target persona | Requires fetching and reading the linked doc. Manual review. |
| 14 | Marketing plan must be structured M1: Acquisition / M2: Activation / M3: Retention | Requires fetching and reading the linked doc. Manual review. |
| 15 | Instagram page must have at least one published video (Reel/Post) | Requires fetching the IG page. Manual review. |
| 16 | Reject fake/hallucinated URLs beyond syntax | A syntactically valid URL pointing nowhere passes syntax validation; existence can only be proven by fetching. Manual review. |

## Conflicts with the confirmed requirements (would need an explicit owner decision)

| # | Spec rule | Conflict |
|---|---|---|
| 17 | "Reject any MVP requiring custom backend coding" | Phase 2 is *IDÉATION, MVP ET IMPLÉMENTATION*; the normal implementation deliverable is a **GitHub repository** (`SUBMISSIONS_AND_EVALUATION.md`). No no-code-only constraint exists in the confirmed requirements; enforcing it would reject legitimate submissions. |
| 18 | Forced 6–18 month time-to-startup structure | Not part of the owner's deliverables; the requirement only asks whether the idea is realistic and the average time to turn it into a startup. Inventing a fixed structure violates the "do not invent deliverables" rule. |
| 19 | "Perfect 20/20" coaching framing | A drafting tool's goal, not a platform rule; scoring is 20/20/60 with approval separate from scores. |

## Already enforced (for reference — no gap)

- Phase 1: single PDF, validated (extension, MIME, `%PDF-` magic bytes, ≤ 20 MB).
- Phase 2: PDF + all five named links; `IMPLEMENTATION` carries `GITHUB | VIDEO` kind; unknown link fields rejected.
- URL syntax validation (`http`/`https`, host, ≤ 2048 chars); URLs never fetched.
- Phase-lock enforcement, versioning, resubmission only after a rejection that permits it, immutable review history, audit trail.

## Possible follow-ups (not implemented, awaiting owner decision)

- **A (recommended):** participant-UI checklist hints (4-line pitch reminder, Canva view-only reminder, "publish an IG video first", etc.) — guidance only, review stays human.
- **B:** a separate `submit-cli`-style drafting assistant for teams, outside the platform's enforcement path.
- **C (discouraged):** hard content validation (PDF text extraction, link fetching) — fragile and violates the SSRF guardrail unless a sandboxed fetcher is explicitly approved.
