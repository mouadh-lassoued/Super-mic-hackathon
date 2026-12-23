# Runbook — Admin Account Provisioning

All admin accounts have **equal permissions** (owner decision, 2026-12-21); jury members use separate logins with the same full access. There is no admin-management API by design — provisioning is internal.

## The five event accounts

| Display name | Email |
|---|---|
| Fedi | fadizarai122@gmail.com |
| Amine | medaminejd1@gmail.com |
| Ayoub | melkiayoub724@gmail.com |
| Mouadh | mlassoued14@gmail.com |
| Louay | louayrougui101@gmail.com |

Passwords were randomly generated (20-char URL-safe base64) on 2026-12-22 and shared by the owner out-of-band. **Plaintext passwords are never stored in this repository** — `admin-seed.sql` contains only BCrypt hashes (cost 10).

## Apply the seed

Local development:

```bash
docker compose exec -T postgres psql -U super_mario -d super_mario_hackathon < docs/runbooks/admin-seed.sql
```

Production (Supabase): paste the contents of `docs/runbooks/admin-seed.sql` into the Supabase SQL editor and run it. The statement is idempotent (`ON CONFLICT (lower(email)) DO NOTHING`).

The env-based bootstrap (`ADMIN_EMAIL` / `ADMIN_PASSWORD`) is optional and independent: it creates one extra admin at startup if configured and absent. For the event, prefer the seed and leave the bootstrap env unset.

## Set passwords with the script (Compose deployment)

On the server, from the repository root, with the `api` container running:

```bash
bash scripts/seed-admins.sh
```

It creates the accounts listed at the top of the script, or resets their password if they already exist. Each run generates a new random password per account and prints it once, so copy them straight away. It targets whatever database the running backend uses.

## Rotate a password

1. Generate a new BCrypt hash for the new password (any BCrypt tool; cost 10, `$2a$`), e.g. with the backend's own encoder via `jshell` and `spring-security-crypto`.
2. `UPDATE admins SET password_hash = '<new hash>', updated_at = now() WHERE lower(email) = lower('<email>');`
3. Share the new password out-of-band. Existing admin sessions remain valid until logout/expiry (12h); revoke them via the database if compromise is suspected (`DELETE FROM spring_session;` — Spring Session JDBC table).

## Deactivate an account

```sql
UPDATE admins SET is_active = FALSE, updated_at = now() WHERE lower(email) = lower('<email>');
```

## Add another organizer/jury account

Insert a row into `admins` with a fresh BCrypt hash (same shape as the seed). No role column exists — every active admin can do everything, including reading the audit log.
