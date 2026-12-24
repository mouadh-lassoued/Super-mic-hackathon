# Security and Authentication Requirements

Security requirements apply to all three frontends and the shared backend.

## Participant code

- A team has one shared six-digit code.
- The same code is emailed to every registered member.
- A code entry creates a session for the device/browser that entered it.
- The same team can have multiple simultaneous device sessions.
- The code must not be exposed in URLs, logs, analytics, error messages, or public API responses.
- Apply rate limiting to code verification. Six-digit codes have a small search space.
- Consider code expiration, regeneration, revocation, and secure storage. These policy details require product confirmation before being finalized.
- Do not use the six-digit code as a long-lived bearer token. Exchange it for a stronger session credential.
- Session persistence must survive refreshes and browser restarts without storing sensitive credentials insecurely.

## Session handling

After verification:
- Issue a revocable, team-scoped session.
- Store session credentials using a secure mechanism appropriate to the chosen frontend/backend deployment.
- Use secure cookie attributes where cookie-based sessions are selected.
- Protect state-changing operations against CSRF where relevant.
- Provide a way for admins to revoke participant sessions if needed; confirm whether this is required in the product UI.

## Authorization

- Registration endpoints must not permit post-registration participant edits.
- Participant endpoints must only access the authenticated team's resources.
- Participants must not read or modify another team's data by changing IDs in requests.
- Participants cannot unlock phases, approve submissions, reject submissions, change scores, or grant resubmission permission.
- Admin endpoints require admin authentication.
- All admins have equal permissions.
- Never rely on hidden frontend routes or UI visibility as security controls.
- Enforce phase unlock state on every protected backend operation.

## Admin security

- Use a proper admin authentication mechanism.
- Do not rely on an obscure admin URL as protection.
- Do not ship server secrets or privileged database keys in frontend bundles.
- Protect admin sessions and apply sensible login rate limits.
- Consider multi-factor authentication if supported by the chosen identity provider.

## File upload security

- Validate file size, extension, and actual content/MIME type.
- Use generated storage keys; do not trust user-provided filenames as storage paths.
- Prevent path traversal and unsafe file handling.
- Restrict downloads to authorized admins and the owning team where participant access is required.
- Prefer private storage buckets and short-lived signed download URLs.
- Scan uploaded files if an appropriate scanning service is available.
- Do not render uploaded HTML or other active content inline.

## URL submissions

- Validate URL syntax.
- Treat submitted URLs as untrusted data.
- Do not automatically fetch arbitrary URLs from the backend without SSRF protections.
- Display links safely and open external links with appropriate browser protections.

## Auditability

Record admin actions for:
- Adding, editing, or removing team members.
- Locking/unlocking phases.
- Bulk phase operations.
- Approving/rejecting submissions.
- Resubmission permission changes.
- Score creation or modification.

## Privacy

Collect only the stated participant information: full name, email, phone number (added by owner 2026-12-24), and optional university, plus any team-level fields explicitly approved by the product owner. Do not invent extra personal data fields.
