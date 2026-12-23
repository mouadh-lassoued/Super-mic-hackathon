#!/usr/bin/env bash
# Creates the admin accounts below in the deployed database, or resets their
# password if they already exist. Each run generates a new random password per
# account and prints it once; only the BCrypt hash is stored.
#
# Run on the server, from anywhere, while the `api` container is up:
#   bash scripts/seed-admins.sh
#
# The database connection is read from the running api container, so this always
# targets the same database as the backend (RDS or the Compose PostgreSQL).
set -euo pipefail

ADMINS=(
  "melkiayoub724@gmail.com|Ayoub"
  "louayrougui101@gmail.com|Louay"
  "medaminejd1@gmail.com|Amine"
  "mlassoued14@gmail.com|Mouadh"
  "fadizarai122@gmail.com|Fedi"
)

cd "$(dirname "${BASH_SOURCE[0]}")/.."

fail() { echo "ERROR: $*" >&2; exit 1; }

api_env() { docker compose exec -T api printenv "$1" </dev/null | tr -d '\r'; }

db_url=$(api_env DB_URL) || fail "could not read DB_URL; is the api container running? (docker compose ps)"
PGUSER=$(api_env DB_USERNAME)
PGPASSWORD=$(api_env DB_PASSWORD)

# jdbc:postgresql://host[:port]/database[?params]
[[ $db_url =~ ^jdbc:postgresql://([^:/?]+)(:([0-9]+))?/([^?]+)(\?(.*))?$ ]] \
  || fail "unsupported DB_URL format"
PGHOST=${BASH_REMATCH[1]}
PGPORT=${BASH_REMATCH[3]:-5432}
PGDATABASE=${BASH_REMATCH[4]}
params=${BASH_REMATCH[6]:-}
PGSSLMODE=prefer
[[ $params =~ (^|&)sslmode=(disable|allow|prefer|require) ]] && PGSSLMODE=${BASH_REMATCH[2]}
[[ $params =~ (^|&)sslmode=verify- ]] && PGSSLMODE=require
export PGHOST PGPORT PGDATABASE PGUSER PGPASSWORD PGSSLMODE

# One-off psql container on the Compose network; does not start or touch the postgres service.
run_psql() {
  docker compose run --rm --no-deps -T \
    -e PGHOST -e PGPORT -e PGDATABASE -e PGUSER -e PGPASSWORD -e PGSSLMODE \
    --entrypoint psql postgres -X -q -v ON_ERROR_STOP=1 "$@"
}

# BCrypt, cost 10 (same as the backend's encoder). Password goes via stdin, not argv.
hash_password() {
  printf '%s' "$1" | docker run --rm -i httpd:2.4-alpine htpasswd -niBC 10 x | tr -d '\r\n' | cut -d: -f2-
}

echo "Target database: $PGDATABASE on $PGHOST:$PGPORT"

# 120 random bits as 20 URL-safe characters.
generate_password() { head -c 15 /dev/urandom | base64 | tr '+/' '-_' | tr -d '\r\n'; }

# Prepare every password first, so a failure here changes nothing.
passwords=()
hashes=()
for entry in "${ADMINS[@]}"; do
  password=$(generate_password)
  [[ $password =~ ^[A-Za-z0-9_-]{20}$ ]] || fail "password generation failed; nothing was changed"
  hash=$(hash_password "$password")
  [[ $hash =~ ^\$2[aby]\$10\$.{53}$ ]] || fail "password hashing failed; nothing was changed"
  passwords+=("$password")
  hashes+=("$hash")
done

for i in "${!ADMINS[@]}"; do
  run_psql -t -A -v email="${ADMINS[$i]%%|*}" -v name="${ADMINS[$i]#*|}" -v hash="${hashes[$i]}" <<'SQL'
INSERT INTO admins (email, password_hash, display_name)
VALUES (lower(:'email'), :'hash', :'name')
ON CONFLICT (lower(email)) DO UPDATE
    SET password_hash = EXCLUDED.password_hash, updated_at = now()
RETURNING 'Saved ' || email || CASE WHEN is_active THEN '' ELSE ' (WARNING: account is deactivated)' END;
SQL
  # Shown only once this account is saved, so every password printed is live.
  echo "  Password: ${passwords[$i]}"
done
echo "Done. Copy the passwords now: they are not stored and cannot be shown again."
