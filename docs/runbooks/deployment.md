# Runbook — Deployment & Event-Day Operations (M8)

Topology decision (owner, 2026-12-22): **Option A — one parent domain** for all apps, e.g.
`register.<domain>`, `play.<domain>`, `admin.<domain>`, `api.<domain>`. Different origins but
**same-site**, so the existing `SameSite=Lax` cookies keep working; no `SameSite=None` redesign needed.

Scope decisions: the **admin platform is the event frontend**; the registration app is experimental
only; the participant experience will be built by other teams on top of the backend API. The backend
API contract is **frozen for external consumers** — only additive changes are allowed.

## Architecture

- Frontends: static builds (`npm run build` → `dist/`) on any static host with custom domains
  (Vercel / Netlify / Cloudflare Pages / S3+CDN). SPA fallback to `index.html`.
- Backend: **single instance** (owner decision) on an always-on host (Fly.io / Render / Railway / VPS).
  In-memory rate limiting and local download tokens are per-instance by design; do not scale
  horizontally without moving them to a shared store.
- Database: Supabase PostgreSQL (production). Local dev: `docker compose up -d postgres`.
- Storage: Supabase Storage private bucket when provisioned; until then `STORAGE_PROVIDER=local`
  (filesystem) — acceptable only for dev/testing, not for the event.
- Email: Resend (provisioned). Verify the sending domain (SPF/DKIM) before the event.

## Required production environment (backend)

| Variable | Production value |
|---|---|
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | Supabase connection (use the pooler host; `sslmode=require`) |
| `TEAM_CODE_PEPPER` | Strong random secret, **generated once** — rotating it invalidates all existing team codes |
| `TEAM_CODE_ENCRYPTION_KEY` | 32 random bytes, Base64 (`openssl rand -base64 32`) |
| `COOKIE_SECURE` | `true` (HTTPS everywhere) |
| `CORS_ALLOWED_ORIGINS` | Exact frontend origins, e.g. `https://admin.<domain>,https://play.<domain>,https://register.<domain>` |
| `FORWARD_HEADERS_STRATEGY` | `framework` (default) — only valid behind the platform proxy (see below) |
| `STORAGE_PROVIDER` | `supabase` once the bucket exists |
| `SUPABASE_PROJECT_URL` / `SUPABASE_SERVICE_ROLE_KEY` / `SUPABASE_STORAGE_BUCKET` | Backend-only secrets; bucket **private** |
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
2. **Request body size ≥ 21 MB** (e.g. nginx `client_max_body_size 21m;`) — Spring allows 20 MB files
   / 21 MB requests; proxy defaults (nginx: 1 MB) would reject uploads with 413.
3. Upload timeouts ≥ 60s for 20 MB files on slow connections.
4. TLS termination at the edge; forward `X-Forwarded-Proto: https` so secure-cookie handling is correct.

## Supabase Storage activation (when provisioned)

1. Create bucket `submissions`, **public access OFF**.
2. Set `STORAGE_PROVIDER=supabase` + project URL + service-role key; restart.
3. Privacy smoke test: upload a file via the API, then `GET` the raw object URL without a signature
   → must be denied; the admin `download-url` endpoint must return a working signed URL (~60s TTL).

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

- [ ] HTTPS on all four hostnames; `COOKIE_SECURE=true`
- [ ] `CORS_ALLOWED_ORIGINS` exact; login works from the admin frontend
- [ ] Real secrets set (pepper/encryption key/DB/Resend/Supabase); dev defaults absent
- [ ] Admin seed applied; all 5 organizers can log in
- [ ] Resend sending domain verified; test registration delivers a real email
- [ ] Storage private + signed downloads verified (or local mode consciously accepted for a dry run)
- [ ] Proxy body size ≥ 21 MB; a 20 MB PDF upload succeeds
- [ ] Rate limits behave per-client behind the proxy (failed logins from one IP don't lock others)
- [ ] DB backup + restore drill done
- [ ] Smoke journey: register → verify code → unlock phase → submit PDF → review → score → dashboard

## Smoke test (post-deploy)

Run the manual journeys from `docs/milestone-5-submissions.md` / `milestone-7-frontend-integration.md`
against the production URLs with a test team, then delete the test team via the admin UI
(full cascade incl. stored files) and confirm the audit record.
