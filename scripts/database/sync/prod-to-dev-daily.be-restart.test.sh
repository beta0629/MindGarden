#!/usr/bin/env bash
# prod-to-dev-daily.sh 의 .dev BE stop/start·marker·trap 헬퍼 단위 테스트 (네트워크/systemd 불필요)
set -euo pipefail

DIR="$(cd "$(dirname "$0")" && pwd)"
SYNC_SH="$DIR/prod-to-dev-daily.sh"
fail=0

fail_msg() {
  echo "not ok - $*" >&2
  fail=1
}

ok() {
  echo "ok - $*"
}

WORK="$(mktemp -d "${TMPDIR:-/tmp}/mg-be-restart-test.XXXXXX")"
# shellcheck disable=SC2317
cleanup() { rm -rf "$WORK"; }
trap cleanup EXIT

BIN="$WORK/bin"
mkdir -p "$BIN" "$WORK/log" "$WORK/run"
MARKER="$WORK/systemctl.calls"
LOG_FILE="$WORK/sync.log"
: >"$MARKER"
: >"$LOG_FILE"

# mock systemctl: 호출을 마커에 기록
cat >"$BIN/mock-systemctl" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
MARKER_FILE="${MOCK_SYSTEMCTL_MARKER:?}"
printf '%s\n' "$*" >>"$MARKER_FILE"
case "${1:-}" in
  restart) exit "${MOCK_SYSTEMCTL_RESTART_RC:-0}" ;;
  stop) exit "${MOCK_SYSTEMCTL_STOP_RC:-0}" ;;
  start) exit "${MOCK_SYSTEMCTL_START_RC:-0}" ;;
esac
exit 0
EOF
chmod +x "$BIN/mock-systemctl"

# mock curl: URL 별 HTTP 코드·본문 (prod-to-dev-daily.sh 호출 형태만 지원)
cat >"$BIN/mock-curl" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
url="${*: -1}"
want_body_stdout=0
for a in "$@"; do
  if [[ "$a" == "-" ]]; then
    want_body_stdout=1
  fi
done

code="000"
body=""
case "$url" in
  *'/actuator/health'*)
    code="${MOCK_CURL_HEALTH_CODE:-200}"
    if [[ -n "${MOCK_CURL_HEALTH_BODY:-}" ]]; then
      body="$MOCK_CURL_HEALTH_BODY"
    else
      body='{"status":"UP"}'
    fi
    ;;
  *'/actuator/flyway'*)
    code="${MOCK_CURL_FLYWAY_CODE:-200}"
    if [[ -n "${MOCK_CURL_FLYWAY_BODY:-}" ]]; then
      body="$MOCK_CURL_FLYWAY_BODY"
    else
      body='{"migrations":[]}'
    fi
    ;;
  *)
    code="${MOCK_CURL_OTHER_CODE:-404}"
    body=""
    ;;
esac

if [[ "$want_body_stdout" == "1" ]]; then
  printf '%s\n%s' "$body" "$code"
else
  printf '%s' "$code"
fi
exit 0
EOF
chmod +x "$BIN/mock-curl"

# 함수 로드
# shellcheck source=prod-to-dev-daily.sh
export PROD_TO_DEV_DAILY_LIB_ONLY=1
# shellcheck disable=SC1090
source "$SYNC_SH"

export MOCK_SYSTEMCTL_MARKER="$MARKER"
export SYSTEMCTL_BIN="$BIN/mock-systemctl"
export CURL_BIN="$BIN/mock-curl"
export DEV_BE_SYSTEMD_UNIT="mindgarden-dev.service"
export DEV_BE_HEALTH_URL="http://127.0.0.1:8080/actuator/health"
export DEV_BE_HEALTH_TIMEOUT_SEC=3
export DEV_BE_HEALTH_INTERVAL_SEC=1
export LOG_DIR="$WORK/log"
export LOG_FILE
export SYNC_INPROGRESS_MARKER="$WORK/run/prod-to-dev-sync.inprogress"
export POST_SYNC_RESTART_DEV_BE=1
export MOCK_CURL_HEALTH_CODE=200
export MOCK_CURL_FLYWAY_CODE=200
export MOCK_CURL_FLYWAY_BODY='{"contexts":{"application":{"flywayBeans":{"flyway":{"migrations":[{"state":"APPLIED"},{"state":"PENDING"}]}}}}}'
SYNC_BE_STOPPED=0

# --- 1) stop → start 성공 경로 ---
: >"$MARKER"
SYNC_BE_STOPPED=0
stop_dev_backend_before_sync >"$WORK/stop.out" 2>&1 || {
  fail_msg "stop 경로 exit non-zero: $(cat "$WORK/stop.out")"
}
if grep -q 'stop mindgarden-dev.service' "$MARKER" && [[ "${SYNC_BE_STOPPED:-0}" == "1" ]]; then
  ok "stop_dev_backend_before_sync systemctl stop + SYNC_BE_STOPPED=1"
else
  fail_msg "stop 호출/플래그 이상: $(cat "$MARKER") SYNC_BE_STOPPED=${SYNC_BE_STOPPED:-}"
fi

ensure_dev_backend_up_after_sync 1 >"$WORK/ensure.out" 2>&1 || {
  fail_msg "ensure 성공 경로 exit non-zero: $(cat "$WORK/ensure.out")"
}
out="$(cat "$WORK/ensure.out")"
if grep -q 'start mindgarden-dev.service' "$MARKER"; then
  ok "ensure_dev_backend_up_after_sync systemctl start"
else
  fail_msg "start 호출 없음: $(cat "$MARKER")"
fi
if printf '%s\n' "$out" | grep -q 'start/ensure 완료'; then
  ok "ensure 완료 로그"
else
  fail_msg "ensure 완료 로그 없음: $out"
fi
if printf '%s\n' "$out" | grep -q 'PENDING count=1'; then
  ok "Flyway PENDING 파싱"
else
  fail_msg "Flyway PENDING 파싱 실패: $out"
fi
if [[ "${SYNC_BE_STOPPED:-1}" == "0" ]]; then
  ok "ensure 후 SYNC_BE_STOPPED=0"
else
  fail_msg "ensure 후에도 SYNC_BE_STOPPED=${SYNC_BE_STOPPED:-}"
fi

# --- 2) 헬스 실패 → non-zero ---
: >"$MARKER"
export MOCK_CURL_HEALTH_CODE=503
SYNC_BE_STOPPED=1
set +e
out="$(ensure_dev_backend_up_after_sync 1 2>&1)"
rc=$?
set -e
export MOCK_CURL_HEALTH_CODE=200
if [[ "$rc" -ne 0 ]]; then
  ok "헬스 실패 시 non-zero (rc=$rc)"
else
  fail_msg "헬스 실패인데 exit 0: $out"
fi
if printf '%s\n' "$out" | grep -qi 'health timeout\|ERROR'; then
  ok "헬스 실패 에러 메시지"
else
  fail_msg "헬스 실패 메시지 없음: $out"
fi

# --- 3) POST_SYNC_RESTART_DEV_BE=0 skip stop/start ---
: >"$MARKER"
export POST_SYNC_RESTART_DEV_BE=0
SYNC_BE_STOPPED=0
out="$(stop_dev_backend_before_sync 2>&1; ensure_dev_backend_up_after_sync 1 2>&1)" || {
  fail_msg "skip 경로 exit non-zero: $out"
  out=""
}
calls="$(grep -c . "$MARKER" || true)"
if [[ "$calls" == "0" ]]; then
  ok "POST_SYNC_RESTART_DEV_BE=0 이면 systemctl 0회"
else
  fail_msg "skip 인데 systemctl 호출됨: $(cat "$MARKER")"
fi
if printf '%s\n' "$out" | grep -q 'stop skip' && printf '%s\n' "$out" | grep -q 'start skip'; then
  ok "stop/start skip 로그"
else
  fail_msg "skip 로그 없음: $out"
fi
export POST_SYNC_RESTART_DEV_BE=1

# --- 4) marker 생성·제거 ---
rm -f "$SYNC_INPROGRESS_MARKER"
mark_sync_inprogress
if [[ -f "$SYNC_INPROGRESS_MARKER" ]]; then
  ok "mark_sync_inprogress 생성"
else
  fail_msg "marker 미생성: $SYNC_INPROGRESS_MARKER"
fi
clear_sync_inprogress_marker
if [[ ! -e "$SYNC_INPROGRESS_MARKER" ]]; then
  ok "clear_sync_inprogress_marker 제거"
else
  fail_msg "marker 잔존"
fi

# --- 5) trap: stop 후 실패 시 start 보장 + marker 제거 ---
: >"$MARKER"
rm -f "$SYNC_INPROGRESS_MARKER"
export MOCK_CURL_HEALTH_CODE=200
export POST_SYNC_RESTART_DEV_BE=1
set +e
(
  set -euo pipefail
  # shellcheck disable=SC1090
  source "$SYNC_SH"
  export MOCK_SYSTEMCTL_MARKER="$MARKER"
  export SYSTEMCTL_BIN="$BIN/mock-systemctl"
  export CURL_BIN="$BIN/mock-curl"
  export DEV_BE_SYSTEMD_UNIT="mindgarden-dev.service"
  export DEV_BE_HEALTH_URL="http://127.0.0.1:8080/actuator/health"
  export DEV_BE_HEALTH_TIMEOUT_SEC=3
  export DEV_BE_HEALTH_INTERVAL_SEC=1
  export LOG_DIR="$WORK/log"
  export LOG_FILE="$WORK/sync.log"
  export SYNC_INPROGRESS_MARKER="$WORK/run/prod-to-dev-sync.inprogress"
  export POST_SYNC_RESTART_DEV_BE=1
  export MOCK_CURL_HEALTH_CODE=200
  SYNC_BE_STOPPED=0
  trap prod_to_dev_sync_cleanup EXIT
  mark_sync_inprogress
  stop_dev_backend_before_sync
  die "stub sync failed after stop"
) >"$WORK/fail-flow.out" 2>&1
rc=$?
set -e
if [[ "$rc" -ne 0 ]]; then
  ok "동기화 실패 stub non-zero"
else
  fail_msg "동기화 실패 stub 가 exit 0"
fi
if grep -q 'stop mindgarden-dev.service' "$MARKER" && grep -qE 'start mindgarden-dev.service|restart mindgarden-dev.service' "$MARKER"; then
  ok "trap 경로 stop 후 start/restart 보장"
else
  fail_msg "trap 경로 systemctl 이상: $(cat "$MARKER")"
fi
if [[ ! -e "$SYNC_INPROGRESS_MARKER" ]]; then
  ok "trap 경로 marker 제거"
else
  fail_msg "trap 후에도 marker 잔존"
fi

# --- 6) 본문 호출 순서: stop → DROP → fixtures → redeploy → ensure → 완료 ---
if awk '
  /stop_dev_backend_before_sync$/ { stop_call=NR }
  /개발 DB 초기화 \(DROP\/CREATE\) 후 복원/ { drop_log=NR }
  /run_post_sync_test_fixtures$/ { fixtures_call=NR }
  /redeploy_dev_procedures_from_repo$/ { redeploy_call=NR }
  /ensure_dev_backend_up_after_sync 1$/ { ensure_call=NR }
  /=== 완료:/ { done_log=NR }
  END {
    if (stop_call && drop_log && fixtures_call && redeploy_call && ensure_call && done_log \
        && stop_call < drop_log \
        && drop_log < fixtures_call \
        && fixtures_call < redeploy_call \
        && redeploy_call < ensure_call \
        && ensure_call < done_log) exit 0
    exit 1
  }
' "$SYNC_SH"; then
  ok "호출 순서: stop → DROP → fixtures → redeploy → ensure → 완료"
else
  fail_msg "본문 호출 순서 불일치"
fi

# --- 7) 운영 가드 (호스트 정규화 + 동일 호스트일 때만 금지 스키마) ---
# 7a) same name + different host → pass (.dev 동명 스키마 허용)
export DEV_MYSQL_HOST=dev.example
export PROD_MYSQL_HOST=prod.example
export DEV_DB_NAME=mind_garden
export PROD_DB_NAME=mind_garden
export FORBIDDEN_PROD_LIKE_DB_NAMES=mind_garden
set +e
out="$(assert_dev_target_safe 2>&1)"
rc=$?
set -e
if [[ "$rc" -eq 0 ]]; then
  ok "assert_dev_target_safe same name + different host pass"
else
  fail_msg "same name + different host 는 pass 여야 함 rc=$rc out=$out"
fi

# 7b) same host + same name → die (pre-PR-H 의미, 대소문자·공백 정규화)
export DEV_MYSQL_HOST='  Db.Example  '
export PROD_MYSQL_HOST='db.example'
export DEV_DB_NAME=mind_garden
export PROD_DB_NAME=mind_garden
set +e
out="$(assert_dev_target_safe 2>&1)"
rc=$?
set -e
if [[ "$rc" -ne 0 ]] && printf '%s\n' "$out" | grep -q '호스트·스키마가 운영과 같습니다'; then
  ok "assert_dev_target_safe same host + same name die"
else
  fail_msg "same host + same name 는 die 여야 함 rc=$rc out=$out"
fi

# 7c) empty DEV host → die (값 미출력)
unset DEV_MYSQL_HOST || true
export PROD_MYSQL_HOST=prod.example
export DEV_DB_NAME=mind_garden_dev
export PROD_DB_NAME=mind_garden
set +e
out="$(assert_dev_target_safe 2>&1)"
rc=$?
set -e
if [[ "$rc" -ne 0 ]] && printf '%s\n' "$out" | grep -q '비어 있습니다' \
  && ! printf '%s\n' "$out" | grep -Eq 'prod\.example|mind_garden'; then
  ok "assert_dev_target_safe empty DEV host die"
else
  fail_msg "empty DEV host 가드 실패 rc=$rc out=$out"
fi

# 7d) empty PROD host → die (값 미출력)
export DEV_MYSQL_HOST=dev.example
export PROD_MYSQL_HOST=
export DEV_DB_NAME=mind_garden_dev
export PROD_DB_NAME=mind_garden
set +e
out="$(assert_dev_target_safe 2>&1)"
rc=$?
set -e
if [[ "$rc" -ne 0 ]] && printf '%s\n' "$out" | grep -q '비어 있습니다' \
  && ! printf '%s\n' "$out" | grep -Eq 'dev\.example|mind_garden'; then
  ok "assert_dev_target_safe empty PROD host die"
else
  fail_msg "empty PROD host 가드 실패 rc=$rc out=$out"
fi

# 7e) 금지 스키마명 + 동일 호스트 → die (호스트 값 미출력)
export DEV_MYSQL_HOST=db.example
export PROD_MYSQL_HOST=db.example
export DEV_DB_NAME=mind_garden
export PROD_DB_NAME=mind_garden_prod
export FORBIDDEN_PROD_LIKE_DB_NAMES=mind_garden
set +e
out="$(assert_dev_target_safe 2>&1)"
rc=$?
set -e
if [[ "$rc" -ne 0 ]] && printf '%s\n' "$out" | grep -q '운영 금지 목록' \
  && ! printf '%s\n' "$out" | grep -Eq 'db\.example|mind_garden'; then
  ok "assert_dev_target_safe 금지 스키마명(동일 호스트)"
else
  fail_msg "금지 스키마 가드(동일 호스트) 실패 rc=$rc out=$out"
fi

# 7f) 금지 스키마명 + 다른 호스트 → pass (기존 기대값 수정)
export DEV_MYSQL_HOST=dev.example
export PROD_MYSQL_HOST=prod.example
export DEV_DB_NAME=mind_garden
export PROD_DB_NAME=mind_garden_prod
export FORBIDDEN_PROD_LIKE_DB_NAMES=mind_garden
set +e
out="$(assert_dev_target_safe 2>&1)"
rc=$?
set -e
if [[ "$rc" -eq 0 ]]; then
  ok "assert_dev_target_safe 금지 스키마명(다른 호스트) pass"
else
  fail_msg "금지 스키마+다른 호스트는 pass 여야 함 rc=$rc out=$out"
fi

# --- 8) fixtures-only 정적: run_post_sync_test_fixtures 만, DROP/BE stop 없음 ---
# 주석이 아닌 본문 if 부터 블록 종료(exit 0/fi) 까지만 추출
fixtures_block="$(awk '
  /PROD_TO_DEV_FIXTURES_ONLY:-0/ { capture=1 }
  capture { print }
  capture && /^fi$/ { exit }
' "$SYNC_SH")"
if printf '%s\n' "$fixtures_block" | grep -q 'run_post_sync_test_fixtures'; then
  ok "fixtures-only 블록에 run_post_sync_test_fixtures"
else
  fail_msg "fixtures-only 블록에 run_post_sync_test_fixtures 없음"
fi
if printf '%s\n' "$fixtures_block" | grep -q 'DROP DATABASE'; then
  fail_msg "fixtures-only 블록이 DROP DATABASE 를 포함"
else
  ok "fixtures-only 블록에 DROP DATABASE 없음"
fi
if printf '%s\n' "$fixtures_block" | grep -qE 'stop_dev_backend_before_sync|mysqldump_prod|redeploy_dev_procedures'; then
  fail_msg "fixtures-only 블록이 sync/BE/redeploy 경로를 포함"
else
  ok "fixtures-only 블록에 BE stop/dump/redeploy 없음"
fi
if printf '%s\n' "$fixtures_block" | grep -q '03:30'; then
  ok "fixtures-only KST 야간 구간 가드 존재"
else
  fail_msg "fixtures-only KST 가드 문구 없음"
fi

# --- 9) post-dev-sync-test-fixtures.sql 소유권 fail-closed 정적 검사 ---
FIXTURES_SQL="${DIR}/post-dev-sync-test-fixtures.sql"
if [[ ! -f "$FIXTURES_SQL" ]]; then
  fail_msg "post-dev-sync-test-fixtures.sql 없음: $FIXTURES_SQL"
else
  if grep -qE 'ON[[:space:]]+DUPLICATE[[:space:]]+KEY[[:space:]]+UPDATE' "$FIXTURES_SQL"; then
    fail_msg "fixtures SQL 에 unguarded ON DUPLICATE KEY UPDATE 잔존"
  else
    ok "fixtures SQL 에 unguarded users ODKU 없음"
  fi
  if grep -qE "WARN: skip fixture update — non-fixture collision" "$FIXTURES_SQL"; then
    ok "fixtures SQL 에 ownership WARN skip 패턴 존재"
  else
    fail_msg "fixtures SQL 에 WARN skip 패턴 없음"
  fi
  if grep -qE "@test\.invalid" "$FIXTURES_SQL" && grep -qE "devtest-" "$FIXTURES_SQL"; then
    ok "fixtures SQL 에 @test.invalid / devtest- 소유권 마커 존재"
  else
    fail_msg "fixtures SQL 에 @test.invalid 또는 devtest- 마커 없음"
  fi
  if grep -qiE 'INSERT[[:space:]]+INTO[[:space:]]+users[[:space:]]*\([^)]*\bid\b' "$FIXTURES_SQL"; then
    fail_msg "fixtures SQL users INSERT 에 id 컬럼 포함(금지)"
  else
    ok "fixtures SQL users INSERT 에 id 컬럼 없음"
  fi
  if grep -qF 'information_schema.COLUMNS' "$FIXTURES_SQL" \
      && grep -qE "SET NAMES utf8mb4 COLLATE|CONCAT\('SET NAMES utf8mb4 COLLATE" "$FIXTURES_SQL"; then
    ok "fixtures SQL 에 collation 정렬(information_schema + SET NAMES) 존재"
  else
    fail_msg "fixtures SQL 에 information_schema.COLUMNS / SET NAMES utf8mb4 COLLATE 패턴 없음"
  fi
fi

if [[ "$fail" -eq 0 ]]; then
  echo "PASS prod-to-dev-daily.be-restart"
  exit 0
fi
echo "FAIL prod-to-dev-daily.be-restart" >&2
exit 1
