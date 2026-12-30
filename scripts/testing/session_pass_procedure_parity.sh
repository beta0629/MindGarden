#!/bin/bash

# SyncAllMappings / ValidateMappingIntegrity 회기권 결과 비교 (변경 전 vs 변경 후)
#
# 임시 MySQL 8 을 직접 띄워 같은 fixture 에 두 버전을 실행한다. 기존 DB 에는 접속하지 않는다.
# 필요: MySQL 8 의 mysqld·mysql, BASE_REF 가 있는 git 이력
#
# 사용법:
#   ./scripts/testing/session_pass_procedure_parity.sh
#   AFTER_REF=<커밋> ./scripts/testing/session_pass_procedure_parity.sh   # 작업 트리 대신 특정 커밋을 비교
#
# 실패한 검사가 있으면 종료 코드 1.

set -euo pipefail

BASE_REF=${BASE_REF:-0ff33be9}
AFTER_REF=${AFTER_REF:-}

REPO_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
FIXTURE="${REPO_DIR}/scripts/testing/session_pass_procedure_parity_fixture.sql"
MIGRATIONS="src/main/resources/db/migration"
STANDARDIZED="database/schema/procedures_standardized"
BASE_SYNC="${MIGRATIONS}/V20260424_001__recreate_SyncAllMappings_multitenant.sql"
COLUMNS="${MIGRATIONS}/V20261229_001__add_monthly_subscription_mapping_columns.sql"
AFTER_SYNC="${MIGRATIONS}/V20261229_002__sync_all_mappings_respect_monthly_subscription.sql"
AFTER_VALIDATE="${MIGRATIONS}/V20261229_003__validate_mapping_integrity_respect_expired_sessions.sql"

WORK="$(mktemp -d /tmp/session-parity.XXXXXX)"
SOCK="${WORK}/s.sock"
MYSQLD_PID=""

cleanup() {
    if [ -n "$MYSQLD_PID" ]; then
        kill "$MYSQLD_PID" 2>/dev/null || true
        wait "$MYSQLD_PID" 2>/dev/null || true
    fi
    rm -rf "$WORK"
}
trap cleanup EXIT

sql() { mysql --no-defaults --default-character-set=utf8mb4 -uparity -S "$SOCK" "$@"; }

from_ref() { git -C "$REPO_DIR" show "$1:$2"; }

from_after() {
    if [ -n "$AFTER_REF" ]; then
        from_ref "$AFTER_REF" "$1"
    else
        cat "${REPO_DIR}/$1"
    fi
}

mysqld --no-defaults --initialize-insecure --secure-file-priv= --datadir="${WORK}/data" \
    --log-error="${WORK}/init.log"
cat > "${WORK}/init.sql" <<'SQL'
CREATE USER parity@localhost;
GRANT ALL ON *.* TO parity@localhost;
SQL
mysqld --no-defaults --init-file="${WORK}/init.sql" --datadir="${WORK}/data" --socket="$SOCK" --pid-file="${WORK}/m.pid" \
    --skip-networking --mysqlx=OFF --secure-file-priv= --log-error="${WORK}/mysqld.log" \
    --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci &
MYSQLD_PID=$!
for _ in $(seq 1 60); do
    sql -e 'SELECT 1' >/dev/null 2>&1 && break
    if ! kill -0 "$MYSQLD_PID" 2>/dev/null; then
        cat "${WORK}/mysqld.log" >&2
        exit 1
    fi
    sleep 1
done

echo "MySQL $(sql -N -e 'SELECT VERSION()')"
echo "변경 전: ${BASE_REF} / 변경 후: ${AFTER_REF:-작업 트리}"

for db in parity_before parity_after parity_standardized parity_deploy; do
    sql -e "CREATE DATABASE ${db}"
    sql "$db" < "$FIXTURE"
    from_after "$COLUMNS" | sql "$db"
done

from_ref "$BASE_REF" "$BASE_SYNC" | sql parity_before
from_ref "$BASE_REF" "${STANDARDIZED}/ValidateMappingIntegrity_standardized.sql" | sql parity_before
from_after "$AFTER_SYNC" | sql parity_after
from_after "$AFTER_VALIDATE" | sql parity_after
for proc in SyncAllMappings ValidateMappingIntegrity; do
    from_after "${STANDARDIZED}/${proc}_standardized.sql" | sql parity_standardized
    from_after "${STANDARDIZED}/deployment/${proc}_deploy.sql" | sql parity_deploy
done

for db in parity_before parity_after; do
    sql "$db" -e "CALL LoadParityFixture(); CALL RunParity();"
done

echo
echo "[시나리오별 used/remaining — 1회 동기화 후]"
sql -t -e "
SELECT c.scenario AS '시나리오', c.mapping_id, IFNULL(m.usage_type, 'NULL(회기권)') AS usage_type,
       CONCAT(i.used_sessions, '/', i.remaining_sessions) AS '초기값',
       CONCAT(b.used_sessions, '/', b.remaining_sessions) AS '변경 전',
       CONCAT(a.used_sessions, '/', a.remaining_sessions) AS '변경 후',
       CONCAT(c.expected_used, '/', c.expected_remaining) AS '기대(변경 후)',
       c.description AS '설명'
FROM parity_after.parity_case c
JOIN parity_after.consultant_client_mappings m ON m.id = c.mapping_id
JOIN parity_after.parity_snapshot i ON i.mapping_id = c.mapping_id AND i.phase = 'initial'
JOIN parity_before.parity_snapshot b ON b.mapping_id = c.mapping_id AND b.phase = 'sync1'
JOIN parity_after.parity_snapshot a ON a.mapping_id = c.mapping_id AND a.phase = 'sync1'
WHERE c.expected_used IS NOT NULL
ORDER BY c.mapping_id"

FAILED=0
# $1 설명, $2 어긋난 행 수를 돌려주는 SQL
check_zero() {
    local count
    count="$(sql -N -e "$2")"
    if [ "$count" = "0" ]; then
        echo "PASS  $1"
    else
        echo "FAIL  $1 (불일치 ${count}건)"
        FAILED=1
    fi
}

echo
echo "[검사]"
sql -N -e "
SELECT CONCAT('비교 대상 회기권 매핑(월 정액 없는 쌍): ', COUNT(*), '개, 그중 동기화가 값을 바꾼 매핑 ',
              SUM(b.updated_by IS NOT NULL), '개, remaining 음수 ', SUM(b.remaining_sessions < 0), '개')
FROM parity_before.parity_case c
JOIN parity_before.parity_snapshot b ON b.mapping_id = c.mapping_id AND b.phase = 'sync1'
WHERE c.parity"

check_zero "월 정액 없는 쌍: used·remaining·status·updated_by 변경 전과 동일 (1·2회 동기화)" "
SELECT COUNT(*) FROM parity_before.parity_case c
JOIN parity_before.parity_snapshot b ON b.mapping_id = c.mapping_id
JOIN parity_after.parity_snapshot a ON a.mapping_id = b.mapping_id AND a.phase = b.phase
WHERE c.parity AND NOT (a.used_sessions <=> b.used_sessions AND a.remaining_sessions <=> b.remaining_sessions
    AND a.status <=> b.status AND a.updated_by <=> b.updated_by AND a.expired_sessions <=> b.expired_sessions)"

check_zero "월 정액 없는 쌍: ValidateMappingIntegrity 성공·메시지·JSON 변경 전과 동일" "
SELECT COUNT(*) FROM parity_before.parity_case c
JOIN parity_before.parity_validation b ON b.mapping_id = c.mapping_id
JOIN parity_after.parity_validation a ON a.mapping_id = b.mapping_id AND a.phase = b.phase
WHERE c.parity AND NOT (a.success <=> b.success AND a.message <=> b.message AND a.results <=> b.results)"

check_zero "시나리오 1~6: 변경 후 used·remaining 이 기대값과 일치 (1·2회 동기화)" "
SELECT COUNT(*) FROM parity_after.parity_case c
JOIN parity_after.parity_snapshot a ON a.mapping_id = c.mapping_id AND a.phase <> 'initial'
WHERE c.expected_used IS NOT NULL
  AND NOT (a.used_sessions <=> c.expected_used AND a.remaining_sessions <=> c.expected_remaining)"

check_zero "소멸 완료 월 정액(TERMINATED/MONTHLY_PERIOD_EXPIRED): 초기값 그대로" "
SELECT COUNT(*) FROM parity_after.consultant_client_mappings m
JOIN parity_after.parity_snapshot i ON i.mapping_id = m.id AND i.phase = 'initial'
WHERE m.usage_type = 'MONTHLY_SUBSCRIPTION' AND m.termination_reason = 'MONTHLY_PERIOD_EXPIRED'
  AND NOT (m.used_sessions <=> i.used_sessions AND m.remaining_sessions <=> i.remaining_sessions
    AND m.expired_sessions <=> i.expired_sessions AND m.status <=> i.status AND m.updated_by IS NULL)"

check_zero "동기화 대상 매핑은 1회 동기화 뒤 모두 검증 통과 (변경 후)" "
SELECT COUNT(*) FROM parity_after.parity_validation v
JOIN parity_after.consultant_client_mappings m ON m.id = v.mapping_id
WHERE v.phase = 'sync1' AND m.status IN ('ACTIVE', 'COMPLETED') AND m.is_deleted = FALSE AND NOT v.success"

check_zero "SyncAllMappings 실행 성공 (변경 전·후)" "
SELECT 4 - COUNT(*) FROM (SELECT success FROM parity_before.parity_sync
    UNION ALL SELECT success FROM parity_after.parity_sync) s WHERE success"

check_zero "Flyway·standardized·deployment 프로시저 본문 일치" "
SELECT COUNT(*) FROM information_schema.routines f
JOIN information_schema.routines o ON o.routine_name = f.routine_name
    AND o.routine_schema IN ('parity_standardized', 'parity_deploy')
WHERE f.routine_schema = 'parity_after' AND f.routine_name IN ('SyncAllMappings', 'ValidateMappingIntegrity')
  AND BINARY f.routine_definition <> BINARY o.routine_definition"

echo
if [ "$FAILED" -ne 0 ]; then
    echo "결과: FAIL"
    exit 1
fi
echo "결과: PASS"
