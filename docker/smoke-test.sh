#!/usr/bin/env bash
#
# Smoke test for the KIAR Ingest image: does it run as the user it is started with, and does it write to its
# folders as that user (doc/specs/62-published-docker-image.md)?
#
#   docker/smoke-test.sh <image> [<legacy image>]
#
# <image>         the image to test, e.g. kiar-ingest:dev or ghcr.io/pontiussoftware/kiar-ingester:1.6.0
# <legacy image>  optional: an image built before the user was set at runtime. When given, data created by it must
#                 keep working under <image> without changing ownership.
#
# Named volumes stand in for the host folders. Each is given an owner by a short-lived root container before the
# test, so the script runs the same way on Linux, on Docker Desktop and in CI. Everything it creates carries the
# label kiar-smoke-test and is removed on exit.
set -euo pipefail

# Git Bash on Windows would otherwise rewrite the container paths in -v arguments.
export MSYS_NO_PATHCONV=1

IMAGE="${1:?usage: $0 <image> [<legacy image>]}"
LEGACY_IMAGE="${2:-}"
RUN_ID="kiar-smoke-$$"
LABEL="kiar-smoke-test=${RUN_ID}"
FOLDERS=(/config /data/db /data/ingest /data/logs /data/media)
FAILURES=0

cleanup() {
  docker ps -aq --filter "label=${LABEL}" | xargs -r docker rm -f > /dev/null
  docker volume ls -q --filter "label=${LABEL}" | xargs -r docker volume rm > /dev/null
}
trap cleanup EXIT

pass() { echo "  PASS: $*"; }
fail() { echo "  FAIL: $*"; FAILURES=$((FAILURES + 1)); }

# The -v arguments that map one named volume per folder, for the test case named $1. 'nocopy' makes a named volume
# behave like a host folder: without it, Docker copies the owner of the image's folder onto the volume whenever the
# volume is mounted while still empty, which would undo prepare_volumes.
volume_args() {
  local case="$1" folder
  for folder in "${FOLDERS[@]}"; do
    printf -- '-v %s-%s-%s:%s:nocopy ' "${RUN_ID}" "${case}" "$(basename "${folder}")" "${folder}"
  done
}

# Creates the volumes of test case $1 and hands them to owner $2 (UID:GID).
prepare_volumes() {
  local case="$1" owner="$2" folder
  for folder in "${FOLDERS[@]}"; do
    docker volume create --label "${LABEL}" "${RUN_ID}-${case}-$(basename "${folder}")" > /dev/null
  done
  # shellcheck disable=SC2046
  docker run --rm --label "${LABEL}" --user 0:0 --entrypoint sh $(volume_args "${case}") "${IMAGE}" \
    -c "chown -R ${owner} ${FOLDERS[*]}"
}

# Starts the container of test case $1 from image $2 with further docker run arguments; prints its ID.
start() {
  local case="$1" image="$2"; shift 2
  # shellcheck disable=SC2046
  docker run -d --label "${LABEL}" $(volume_args "${case}") "$@" "${image}"
}

# Waits until the dashboard of container $1 answers, at most 120 seconds.
wait_ready() {
  local container="$1" i
  for i in $(seq 1 60); do
    if docker exec "${container}" curl -fsS -o /dev/null "http://localhost:7070/" 2> /dev/null; then
      return 0
    fi
    if [ "$(docker inspect -f '{{.State.Running}}' "${container}")" != "true" ]; then
      return 1
    fi
    sleep 2
  done
  return 1
}

# Prints every file and folder below the volumes of test case $1 that does not belong to owner $2 (UID:GID).
foreign_files() {
  local case="$1" uid="${2%%:*}" gid="${2##*:}"
  # shellcheck disable=SC2046
  docker run --rm --label "${LABEL}" --user 0:0 --entrypoint sh $(volume_args "${case}") "${IMAGE}" \
    -c "find ${FOLDERS[*]} \\( ! -uid ${uid} -o ! -gid ${gid} \\) -printf '%U:%G %p\\n'"
}

# Prints the files the application must have created below the volumes of test case $1 that are missing.
missing_files() {
  local case="$1"
  # shellcheck disable=SC2046
  docker run --rm --label "${LABEL}" --user 0:0 --entrypoint sh $(volume_args "${case}") "${IMAGE}" \
    -c 'for f in /config/config.json /data/db/kiar.db /data/logs/kiar.log; do [ -e "$f" ] || echo "$f"; done'
}

# A1: an arbitrary UID/GID without an /etc/passwd entry, on empty folders it owns.
test_runtime_user() {
  echo "A1: --user 1234:1234 on empty folders owned by 1234:1234"
  prepare_volumes a1 1234:1234
  local c; c="$(start a1 "${IMAGE}" --user 1234:1234)"
  if wait_ready "${c}"; then pass "the dashboard answers"; else fail "the dashboard does not answer"; docker logs "${c}" | tail -20; fi
  [ "$(docker exec "${c}" id -u):$(docker exec "${c}" id -g)" = "1234:1234" ] && pass "runs as 1234:1234" || fail "does not run as 1234:1234"
  local missing; missing="$(missing_files a1)"
  [ -z "${missing}" ] && pass "config.json, kiar.db and kiar.log were created" || fail "missing: ${missing}"
  docker stop "${c}" > /dev/null
  local foreign; foreign="$(foreign_files a1 1234:1234)"
  [ -z "${foreign}" ] && pass "everything created belongs to 1234:1234" || fail "files with another owner: ${foreign}"
}

# A3: no --user; the image's default user, which is numeric and not root.
test_default_user() {
  echo "A3: default user"
  local user; user="$(docker image inspect -f '{{.Config.User}}' "${IMAGE}")"
  [ "${user}" = "1000:1000" ] && pass "image user is 1000:1000" || fail "image user is '${user}'"
  prepare_volumes a3 1000:1000
  local c; c="$(start a3 "${IMAGE}")"
  if wait_ready "${c}"; then pass "the dashboard answers"; else fail "the dashboard does not answer"; docker logs "${c}" | tail -20; fi
  [ "$(docker exec "${c}" id -u)" = "1000" ] && pass "runs as UID 1000" || fail "does not run as UID 1000"
  docker stop "${c}" > /dev/null
}

# A11: data created by an image built before the user was set at runtime keeps working with the default user.
test_legacy_data() {
  echo "A11: data of ${LEGACY_IMAGE} under ${IMAGE}"
  prepare_volumes a11 1000:1000
  local c; c="$(start a11 "${LEGACY_IMAGE}")"
  if wait_ready "${c}"; then pass "the legacy image created its data"; else fail "the legacy image does not start"; fi
  docker rm -f "${c}" > /dev/null
  c="$(start a11 "${IMAGE}")"
  if wait_ready "${c}"; then pass "the new image starts on that data"; else fail "the new image does not start on that data"; docker logs "${c}" | tail -20; fi
  docker stop "${c}" > /dev/null
  local foreign; foreign="$(foreign_files a11 1000:1000)"
  [ -z "${foreign}" ] && pass "ownership is unchanged (1000:1000)" || fail "files with another owner: ${foreign}"
}

test_runtime_user
test_default_user
if [ -n "${LEGACY_IMAGE}" ]; then test_legacy_data; else echo "A11: skipped (no legacy image given)"; fi

if [ "${FAILURES}" -gt 0 ]; then
  echo "${FAILURES} check(s) failed."
  exit 1
fi
echo "All checks passed."
