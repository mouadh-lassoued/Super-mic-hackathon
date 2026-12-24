# Runbook — Deployment & Event-Day Operations (M8)

Topology decision (owner, 2026-12-22): **Option A — one parent domain** for all apps, e.g.
`play.<domain>`, `admin.<domain>`, `api.<domain>` (plus any partner-team frontends). Different origins
but **same-site**, so the existing `SameSite=Lax` cookies keep working; no `SameSite=None` redesign needed.

Scope decisions: the **admin platform is the event frontend**; the experimental registration frontend
was removed 2026-12-22 (registration is API-only); the participant experience will be built by other
teams on top of the backend API. The backend
API contract is **frozen for external consumers** — only additive changes are allowed. (M9,
2026-12-22: owner-approved breaking revision before launch — PDF uploads replaced by text blocks +
links; the freeze applies to the M9 contract. M9b, 2026-12-25: member `phone` became required.)

## Architecture

- Frontends: static builds (`npm run build` → `dist/`) on any static host with custom domains
  (Vercel / Netlify / Cloudflare Pages / S3+CDN). SPA fallback to `index.html`.
- Backend: **single instance** (owner decision) on an always-on host (Fly.io / Render / Railway / VPS).
  In-memory rate limiting is per-instance by design; do not scale horizontally without moving it
  to a shared store.
- Database: Supabase PostgreSQL (production). Local dev: `docker compose up -d postgres`.
- No file storage: since M9 submissions are text blocks + links stored in PostgreSQL.
- Email: Resend (provisioned). Verify the sending domain (SPF/DKIM) before the event.

## EC2 deployment with Compose + Caddy + RDS (owner setup, 2026-12-22)

`compose.yaml` is the deployment unit: `postgres` + `api` (built from `backend/Dockerfile`) +
`caddy` (80/443, automatic Let's Encrypt HTTPS, mounts the root `Caddyfile`). The `api` service
publishes no ports — only Caddy can reach it.

1. EC2 instance with Docker + Compose v2; security group allows 80/443 from the internet and
   SSH from your IP only. Never open 8080 or 5432.
2. RDS PostgreSQL 17, **not publicly accessible**; its security group allows 5432 only from the
   EC2 security group. Note the RDS endpoint, database, and credentials.
3. Clone the repo on the instance; create the root `.env` with the production values below
   (`API_DB_URL=jdbc:postgresql://<rds-endpoint>:5432/<db>?sslmode=require`,
   `API_DB_USERNAME`, `API_DB_PASSWORD`, real pepper/encryption key, `COOKIE_SECURE=true`,
   exact `CORS_ALLOWED_ORIGINS`, Resend sender). Leave `ADMIN_EMAIL`/`ADMIN_PASSWORD` unset.
   The compose `api` service maps `API_DB_*` to the backend's `DB_*`; plain `DB_*` in `.env`
   is for host-run development only and is ignored by the container.
4. Point the `Caddyfile` hostname at the instance (DNS A record) — Caddy obtains certificates
   automatically on first start. Add frontend sites/static serving to the Caddyfile as needed.
5. `docker compose up -d --build`. Flyway migrates RDS on first boot. The bundled `postgres`
   service also starts but is unused when `DB_*` point at RDS (stop it with
   `docker compose stop postgres` if you prefer).
6. Apply `docs/runbooks/admin-seed.sql` against RDS (psql from the instance or a bastion).
7. Keep exactly one `api` replica (in-memory rate limiting). Verify the healthcheck:
   `docker compose ps` shows `api` healthy.

## Required production environment (backend)

| Variable | Production value |
|---|---|
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | Supabase connection (use the pooler host; `sslmode=require`) |
| `TEAM_CODE_PEPPER` | Strong random secret, **generated once** — rotating it invalidates all existing team codes |
| `TEAM_CODE_ENCRYPTION_KEY` | 32 random bytes, Base64 (`openssl rand -base64 32`) |
| `COOKIE_SECURE` | `true` (HTTPS everywhere) |
| `CORS_ALLOWED_ORIGINS` | Exact frontend origins, e.g. `https://admin.<domain>,https://play.<domain>` plus partner-team origins |
| `FORWARD_HEADERS_STRATEGY` | `framework` (default) — only valid behind the platform proxy (see below) |
| `RESEND_API_KEY` / `RESEND_FROM_EMAIL` | Verified sender on the event domain |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` | Leave unset; provision via `admin-seed.sql` instead |
| `REGISTRATION_MAX_ATTEMPTS` / `REGISTRATION_RATE_LIMIT_WINDOW` | Defaults `10` / `5m` per IP |

Frontends: `VITE_API_BASE_URL=https://api.<domain>` per app at build time. Never put backend secrets
in frontend env.

## Reverse proxy / platform requirements

1. **Overwrite, do not append, `X-Forwarded-For` / `X-Forwarded-Proto`** at the edge. The backend
   trusts these headers (`forward-headers-strategy: framework`) to resolve client IPs for rate
   limiting. Never expose the backend port directly to the internet — spoofed forwarded headers
   would defeat the per-IP limits.
2. Request body size: submissions are JSON (six blocks × 10 000 chars max ≈ 60 KB plus links);
   a 1 MB proxy limit is ample. No upload timeouts needed.
3. TLS termination at the edge; forward `X-Forwarded-Proto: https` so secure-cookie handling is correct.

## Backups & monitoring

- Enable Supabase PITR (or scheduled daily dumps). Perform one restore drill before the event.
- Failed email deliveries (teams that cannot receive their code):
  ```sql
  SELECT team_id, recipient_email, attempt_count, last_error
  FROM email_deliveries WHERE status = 'FAILED' ORDER BY updated_at DESC;
  ```
  Recovery: admin UI → team → **Resend code** (retries failed/pending deliveries; if the code was
  already fully delivered, a new code is generated and the old one stops working).
- Health: `GET /actuator/health` (public). Logs never contain codes, tokens, or passwords.
- Audit trail: admin UI → Audit logs (all actions, actors, old/new values).

## Event-day checklist

- [ ] HTTPS on all hostnames (admin, play, api, partner frontends); `COOKIE_SECURE=true`
- [ ] `CORS_ALLOWED_ORIGINS` exact; login works from the admin frontend
- [ ] Real secrets set (pepper/encryption key/DB/Resend); dev defaults absent
- [ ] Admin seed applied; all 5 organizers can log in
- [ ] Resend sending domain verified; test registration delivers a real email
- [ ] Rate limits behave per-client behind the proxy (failed logins from one IP don't lock others)
- [ ] DB backup + restore drill done
- [ ] Smoke journey: register → verify code → unlock phase → submit text blocks + links → review → score → dashboard

## Smoke test (post-deploy)

Run the manual journeys from `docs/milestone-9-text-submissions.md` (submission format) and
`milestone-7-frontend-integration.md` (app flows) against the production URLs with a test team,
then delete the test team via the admin UI (full cascade) and confirm the audit record.
