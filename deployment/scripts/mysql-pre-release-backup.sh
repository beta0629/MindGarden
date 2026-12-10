#!/usr/bin/env bash
# 운영 반영 직전 1회 MySQL 백업 (deploy-production 안에서 실행).
# 읽기 전용 덤프 + 서버 로컬 파일 생성만. 실패 시 non-zero → 배포 step 중단.
# 시크릿·연결 정보·덤프 본문은 로그에 남기지 않는다.
set -euo pipefail
set +x
umask 077

RELEASE_SHA="${RELEASE_SHA:?RELEASE_SHA is required}"
# 경로 기본값은 기존 일일 백업·앱 루트와 동일 (계정 시크릿이 아님)
BACKUP_DIR="${MYSQL_PRERELEASE_BACKUP_DIR:-/var/backups/mindgarden/mysql/pre-release}"
DAILY_BACKUP_DIR="${MYSQL_BACKUP_DIR:-/var/backups/mindgarden/mysql}"
HELPER_DIR="${MG_DEPLOY_HELPER_DIR:-/var/www/mindgarden}"
RETENTION_DAYS="${MYSQL_PRERELEASE_RETENTION_DAYS:-14}"
AFFECTED_TABLES=(role_permissions permissions common_codes flyway_schema_history)
MIN_FULL_BYTES=$((1024 * 1024))
MIN_AFFECTED_BYTES=1024
START_EPOCH="$(date +%s)"

SIZE_TMP=""
DUMP_TAIL_TMP=""

cleanup() {
  if declare -F mysql_deploy_cleanup >/dev/null 2>&1; then
    mysql_deploy_cleanup || true
  fi
  rm -f "${SIZE_TMP:-}" "${DUMP_TAIL_TMP:-}"
}
trap cleanup EXIT

# DB_* 해석: 기존 헬퍼(값 echo 없음 — 헬퍼 자체 로그는 소스 태그 수준)
export MG_DEPLOY_ENV_FILE="${PROD_ENV_FILE:-/etc/mindgarden/prod.env}"
# sticky 세션 DB_* 가 prod.env 를 덮지 않도록 헬퍼가 먼저 비우고 다시 해석 (Flyway 게이트와 동일)
export MG_DEPLOY_CLEAR_PRESET=1
# shellcheck source=/dev/null
source "$HELPER_DIR/load-deploy-db-env.sh"
# shellcheck source=/dev/null
source "$HELPER_DIR/mysql-deploy-client.sh"
BACKUP_DB_NAME="${DB_NAME:?DB_NAME is required}"
case "$BACKUP_DB_NAME" in
  *[!A-Za-z0-9_]*) echo "::error::DB 이름 형식 오류 (영숫자·_ 만 허용)"; exit 1 ;;
esac
# cnf 의 [client] 에 database= 를 쓰지 않는다: mysqldump 는 이 옵션을 거부한다(unknown variable 'database').
# mysql_deploy_prepare 는 5번째 인자가 비면 DB_NAME 으로 폴백하므로 호출 동안만 DB_NAME 을 비운다.
DB_NAME=""
mysql_deploy_prepare "$DB_USERNAME" "$DB_PASSWORD" "$DB_HOST" "${DB_PORT:-3306}" ""
DB_NAME="$BACKUP_DB_NAME"
CNF="${MYSQL_DEPLOY_CNF:?mysql_deploy_prepare did not set MYSQL_DEPLOY_CNF}"
if grep -q '^database=' "$CNF"; then
  echo "::error::mysql cnf 에 database= 가 남아 있음 — 백업 중단"
  exit 1
fi

# 기본 DB 없이 접속하므로 사전 조회는 DB 이름을 명시한다.
q() {
  mysql --defaults-extra-file="$CNF" -N -B -e "$1"
}

mkdir -p "$BACKUP_DIR"
chmod 700 "$BACKUP_DIR"

STAMP="$(TZ=Asia/Seoul date +%Y%m%d-%H%M%S)"
BASE="prerelease_${DB_NAME}_${STAMP}KST_${RELEASE_SHA:0:9}"
FULL="$BACKUP_DIR/${BASE}_full.sql.gz"
AFF="$BACKUP_DIR/${BASE}_affected.sql.gz"
META="$BACKUP_DIR/${BASE}.meta.txt"
SHA_FILE="$BACKUP_DIR/${BASE}.sha256"

# --- 읽기 전용 상태 출력 (실패해도 배포를 막지 않음) ---
report_mysql_version() {
  local ver
  ver="$(q 'SELECT VERSION();' 2>/dev/null || true)"
  if [ -n "${ver:-}" ]; then
    echo "mysql_version=${ver}"
  else
    echo "mysql_version=(unavailable)"
  fi
}

report_daily_cron_status() {
  local cron_hit=0
  local last_daily=""
  local last_mtime=""

  if crontab -l 2>/dev/null | grep -Eq 'mysql-daily-backup'; then
    echo "daily_backup_cron=user_crontab_active"
    cron_hit=1
  fi
  if [ "$cron_hit" -eq 0 ]; then
    if grep -REq 'mysql-daily-backup' /etc/cron.d /etc/cron.daily /etc/cron.hourly /etc/crontab 2>/dev/null; then
      echo "daily_backup_cron=system_cron_active"
      cron_hit=1
    fi
  fi
  if [ "$cron_hit" -eq 0 ]; then
    echo "daily_backup_cron=not_found (report only, non-fatal)"
  fi

  # 일일 백업 최신 파일 mtime (파일명·시각만)
  last_daily="$(find "$DAILY_BACKUP_DIR" -maxdepth 1 -type f -name 'core_solution_*.sql.gz' -printf '%T@ %p\n' 2>/dev/null | sort -nr | head -n1 | cut -d' ' -f2- || true)"
  if [ -n "${last_daily:-}" ] && [ -f "$last_daily" ]; then
    last_mtime="$(TZ=Asia/Seoul date -r "$last_daily" +%Y-%m-%dT%H:%M:%S%z 2>/dev/null || stat -c %y "$last_daily" 2>/dev/null || true)"
    echo "daily_backup_latest=$(basename "$last_daily") mtime_kst=${last_mtime:-unknown}"
  else
    echo "daily_backup_latest=(none)"
  fi
}

report_mysql_version
report_daily_cron_status

# --- (a) 디스크 게이트: information_schema 측정 크기 × 2 ---
SIZE_TMP="$(mktemp "${BACKUP_DIR}/.size.${BASE}.XXXXXX" 2>/dev/null || mktemp)"
chmod 600 "$SIZE_TMP"
q "SELECT COUNT(*),
          COALESCE(SUM(data_length + index_length), 0),
          ROUND(COALESCE(SUM(data_length + index_length), 0) / 1024 / 1024, 1),
          ROUND(COALESCE(SUM(data_length), 0) / 1024 / 1024, 1)
     FROM information_schema.tables
    WHERE table_schema = '${BACKUP_DB_NAME}'
      AND table_type = 'BASE TABLE';" >"$SIZE_TMP"
read -r TBL_CNT SIZE_BYTES TOTAL_MB DATA_MB <"$SIZE_TMP"
rm -f "$SIZE_TMP"
SIZE_TMP=""

: "${TBL_CNT:?}"
: "${SIZE_BYTES:?}"
TOTAL_MB="${TOTAL_MB:-0}"
DATA_MB="${DATA_MB:-0}"

FLYWAY_BEFORE="$(q "SELECT version FROM \`${BACKUP_DB_NAME}\`.flyway_schema_history WHERE success = 1 ORDER BY installed_rank DESC LIMIT 1;" || true)"
FLYWAY_FAILED="$(q "SELECT COUNT(*) FROM \`${BACKUP_DB_NAME}\`.flyway_schema_history WHERE success = 0;" || true)"
FLYWAY_BEFORE="${FLYWAY_BEFORE:-unknown}"
FLYWAY_FAILED="${FLYWAY_FAILED:-unknown}"

# df -Pk: 가용 KiB (POSIX). 백업 디렉터리 파일시스템 기준.
AVAIL_KB="$(df -Pk "$BACKUP_DIR" | awk 'NR == 2 { print $4 }')"
AVAIL_BYTES=$((AVAIL_KB * 1024))
NEED_BYTES=$((SIZE_BYTES * 2))
AVAIL_MB="$(awk -v b="$AVAIL_BYTES" 'BEGIN { printf "%.1f", b / 1024 / 1024 }')"

echo "pre: tables=${TBL_CNT} size_bytes=${SIZE_BYTES} total_mb=${TOTAL_MB} data_mb=${DATA_MB} flyway_latest=${FLYWAY_BEFORE} flyway_failed=${FLYWAY_FAILED} disk_avail_mb=${AVAIL_MB} need_bytes=${NEED_BYTES}"

if [ "$AVAIL_BYTES" -lt "$NEED_BYTES" ]; then
  echo "::error::백업 디스크 여유 부족 (free=${AVAIL_BYTES}B < 2×db=${NEED_BYTES}B)"
  exit 1
fi

DUMP_COMMON=(
  --defaults-extra-file="$CNF"
  --single-transaction
  --quick
  --no-tablespaces
  --triggers
  --hex-blob
  --set-gtid-purged=OFF
  --default-character-set=utf8mb4
  --skip-routines
  --skip-events
)

# --- (b) 전체 덤프 ---
mysqldump "${DUMP_COMMON[@]}" "$DB_NAME" | gzip -1 >"$FULL"
chmod 600 "$FULL"

# --- (c) 영향 테이블 덤프 (부분 복원용) ---
mysqldump "${DUMP_COMMON[@]}" "$DB_NAME" "${AFFECTED_TABLES[@]}" | gzip -1 >"$AFF"
chmod 600 "$AFF"

# --- (d) 검증 ---
fail=0
DUMP_TAIL_TMP="$(mktemp "${BACKUP_DIR}/.tail.${BASE}.XXXXXX" 2>/dev/null || mktemp)"
chmod 600 "$DUMP_TAIL_TMP"

for F in "$FULL" "$AFF"; do
  if ! gzip -t "$F"; then
    echo "::error::gzip -t 실패 $(basename "$F")"
    fail=1
  fi
  # zcat|tail 은 파이프; pipefail 로 gzip 실패도 잡음. Dump completed 없으면 실패.
  if ! zcat "$F" | tail -n 3 >"$DUMP_TAIL_TMP"; then
    echo "::error::덤프 읽기 실패 $(basename "$F")"
    fail=1
  elif ! grep -q -- '-- Dump completed' "$DUMP_TAIL_TMP"; then
    echo "::error::Dump completed 없음 $(basename "$F")"
    fail=1
  fi
done
rm -f "$DUMP_TAIL_TMP"
DUMP_TAIL_TMP=""

DUMP_TBL="$(zcat "$FULL" | grep -c '^CREATE TABLE ' || true)"
if [ "$DUMP_TBL" != "$TBL_CNT" ]; then
  echo "::error::테이블 수 불일치 db=${TBL_CNT} dump=${DUMP_TBL}"
  fail=1
fi

# mysqldump CREATE TABLE 라인의 백틱 식별자를 그대로 매칭 (의도적 리터럴)
# shellcheck disable=SC2016
# grep -q 는 첫 매치에서 종료해 zcat 이 SIGPIPE(141)로 끝나고 pipefail 이 이를 실패로 만든다 → 전체를 읽는 grep -c 사용
FLYWAY_DDL="$(zcat "$FULL" | grep -c '^CREATE TABLE `flyway_schema_history`' || true)"
if [ "${FLYWAY_DDL:-0}" -lt 1 ]; then
  echo "::error::flyway_schema_history 누락"
  fail=1
fi

FULL_SZ="$(stat -c %s "$FULL")"
AFF_SZ="$(stat -c %s "$AFF")"
if [ "$FULL_SZ" -lt "$MIN_FULL_BYTES" ]; then
  echo "::error::전체 덤프 크기 미달 $(basename "$FULL") ${FULL_SZ}B (min=${MIN_FULL_BYTES})"
  fail=1
fi
if [ "$AFF_SZ" -lt "$MIN_AFFECTED_BYTES" ]; then
  echo "::error::영향 테이블 덤프 크기 미달 $(basename "$AFF") ${AFF_SZ}B (min=${MIN_AFFECTED_BYTES})"
  fail=1
fi

(
  cd "$BACKUP_DIR"
  sha256sum "$(basename "$FULL")" "$(basename "$AFF")" >"$(basename "$SHA_FILE")"
  sha256sum -c "$(basename "$SHA_FILE")" >/dev/null
) || {
  echo "::error::sha256 기록/검증 실패"
  fail=1
}
chmod 600 "$SHA_FILE" 2>/dev/null || true

ELAPSED_SEC=$(( $(date +%s) - START_EPOCH ))
RESULT_LABEL="FAIL"
if [ "$fail" -eq 0 ]; then
  RESULT_LABEL="PASS"
fi

{
  echo "created_kst=${STAMP}"
  echo "release_sha=${RELEASE_SHA}"
  echo "db=${DB_NAME}"
  echo "tables_db=${TBL_CNT} tables_dump=${DUMP_TBL}"
  echo "size_bytes=${SIZE_BYTES} total_mb=${TOTAL_MB} data_mb=${DATA_MB}"
  echo "flyway_latest_before=${FLYWAY_BEFORE} flyway_failed=${FLYWAY_FAILED}"
  echo "full=$(basename "$FULL") bytes=${FULL_SZ}"
  echo "affected=$(basename "$AFF") bytes=${AFF_SZ}"
  echo "sha256_file=$(basename "$SHA_FILE")"
  echo "elapsed_sec=${ELAPSED_SEC}"
  echo "result=${RESULT_LABEL}"
} >"$META"
chmod 600 "$META"
# BASE* 산출물 권한 일괄 고정
chmod 600 "$BACKUP_DIR/${BASE}"* 2>/dev/null || true

cat "$META"
echo "sha256:"
cat "$SHA_FILE"

# --- (e) 보관: prerelease_* 만 14일 초과 삭제 (일일 core_solution_*.sql.gz 는 건드리지 않음) ---
find "$BACKUP_DIR" -maxdepth 1 -type f -name 'prerelease_*' -mtime +"${RETENTION_DAYS}" -delete || true

if [ "$fail" -ne 0 ]; then
  echo "::error::운영 DB 백업 검증 실패 — 배포 중단"
  exit 1
fi

echo "✅ 운영 DB 백업 PASS elapsed_sec=${ELAPSED_SEC} full=$(basename "$FULL") affected=$(basename "$AFF")"
