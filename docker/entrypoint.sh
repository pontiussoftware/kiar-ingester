#!/usr/bin/env bash
#
# Entrypoint for the KIAR Ingest container.
#
#  * Uses the configuration file at $KIAR_CONFIG if one is mapped in.
#  * Otherwise generates it from the KIAR_* environment variables (see Dockerfile / docker-compose.yml).
#  * Makes sure the folders it writes to exist and are writable for the user the container runs as, and stops
#    with a message naming the folder otherwise. Then it starts the server.
#
# The JVM is started directly (not via the Gradle start script) so that JAVA_OPTS fully controls the
# memory settings; the default -XX:MaxRAMPercentage=75.0 respects the container's memory limit.
set -euo pipefail

KIAR_CONFIG="${KIAR_CONFIG:-/config/config.json}"

# Makes sure folder $1 exists and that the user the container runs as can write to it, or stops the container with a
# message naming the folder and that user. A folder KIAR cannot write to would otherwise only fail later, in the
# middle of a request or a job. Ownership and permissions are never changed (ADR-0019).
check_writable() {
  local folder="$1" probe
  if mkdir -p "${folder}" 2> /dev/null && probe="$(mktemp -p "${folder}" .kiar-write-test.XXXXXX 2> /dev/null)"; then
    rm -f "${probe}"
    return 0
  fi
  echo "KIAR cannot write to ${folder} (running as UID:GID $(id -u):$(id -g))." >&2
  echo "Make the host folder mapped to ${folder} writable for this user, or start the container with --user set to its owner." >&2
  exit 1
}

if [ ! -f "${KIAR_CONFIG}" ]; then
  echo "No configuration found at ${KIAR_CONFIG}; generating one from environment variables."
  # Only checked when config.json has to be written: KIAR itself never writes there, so an existing configuration
  # may be mapped read-only.
  check_writable "$(dirname "${KIAR_CONFIG}")"
  cat > "${KIAR_CONFIG}" <<EOF
{
  "web": true,
  "webPort": ${KIAR_WEB_PORT:-7070},
  "dbPath": "${KIAR_DB_PATH:-/data/db/kiar.db}",
  "ingestPath": "${KIAR_INGEST_PATH:-/data/ingest}",
  "logPath": "${KIAR_LOG_PATH:-/data/logs}",
  "jobLogRetentionDays": ${KIAR_JOB_LOG_RETENTION_DAYS:-30},
  "inputRetentionCount": ${KIAR_INPUT_RETENTION_COUNT:-1},
  "secureCookies": ${KIAR_SECURE_COOKIES:-false},
  "trustForwardedHeaders": ${KIAR_TRUST_FORWARDED_HEADERS:-false}
}
EOF
fi

# Folders referenced by the configuration must exist and be writable before the server starts. SQLite creates the
# database file and its journal next to it, but not the folder; Log4j needs the log folder; uploads and harvests
# write to the ingest folder.
read_path() { sed -n "s/^[[:space:]]*\"$1\"[[:space:]]*:[[:space:]]*\"\([^\"]*\)\".*/\1/p" "${KIAR_CONFIG}" | head -n 1; }
DB_PATH="$(read_path dbPath)"
INGEST_PATH="$(read_path ingestPath)"
LOG_PATH="$(read_path logPath)"
if [ -n "${DB_PATH}" ]; then check_writable "$(dirname "${DB_PATH}")"; fi
if [ -n "${INGEST_PATH}" ]; then check_writable "${INGEST_PATH}"; fi
if [ -n "${LOG_PATH}" ]; then check_writable "${LOG_PATH}"; fi

echo "Starting KIAR Ingest with configuration ${KIAR_CONFIG} (JAVA_OPTS: ${JAVA_OPTS:-<none>})"
# shellcheck disable=SC2086
exec java ${JAVA_OPTS:-} -cp "/opt/kiar/lib/*" ch.pontius.kiar.ApplicationKt "${KIAR_CONFIG}" "$@"
