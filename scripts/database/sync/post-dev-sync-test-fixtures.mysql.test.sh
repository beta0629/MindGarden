#!/bin/bash
# post-dev-sync-test-fixtures.sql collation 회귀 — MySQL 8.0 기본 0900_ai_ci 연결에서
# utf8mb4_unicode_ci 컬럼과 비교해도 ERROR 1267 없이 픽스처가 적재되는지 검증한다.
# 필요 env: DB_HOST DB_USER DB_PASS, PROCEDURE_STAGING_TEST_DB=disposable
# 실서버 동기화 env(/etc/mindgarden/prod-to-dev-sync.env) 가 있으면 거부.
# 비밀번호 해시 값은 로그에 출력하지 않는다.
set -euo pipefail

MG_REPO=$(cd "$(dirname "$0")/../../.." && pwd)
FIXTURE_SQL="$MG_REPO/scripts/database/sync/post-dev-sync-test-fixtures.sql"
FIXTURE_DB="mg_fx_collation_test"

fail() {
    echo "FAIL: $*" >&2
    exit 1
}

[ "${PROCEDURE_STAGING_TEST_DB:-}" = "disposable" ] \
    || fail "PROCEDURE_STAGING_TEST_DB=disposable 일 때만 실행합니다 (일회용 컨테이너 DB 전용)."
[ ! -f /etc/mindgarden/prod-to-dev-sync.env ] \
    || fail "실서버 동기화 설정이 있는 머신에서는 실행하지 않습니다."
: "${DB_HOST:?DB_HOST 필요}"
: "${DB_USER:?DB_USER 필요}"
: "${DB_PASS:?DB_PASS 필요}"
[ -f "$FIXTURE_SQL" ] || fail "fixtures SQL 없음: $FIXTURE_SQL"

q() {
    MYSQL_PWD="$DB_PASS" mysql -h "$DB_HOST" -P "${DB_PORT:-3306}" -u "$DB_USER" -N --batch "$@"
}

WORK=$(mktemp -d "${TMPDIR:-/tmp}/mg-fx-collation.XXXXXX")
trap 'rm -rf "$WORK"; q -e "DROP DATABASE IF EXISTS ${FIXTURE_DB}" >/dev/null 2>&1 || true' EXIT

# 더미 bcrypt 유사 해시 — 값은 stdout/stderr 에 찍지 않는다.
export DEV_TEST_ADMIN_PW_HASH='$2a$10$abcdefghijklmnopqrstuuADMINHASH0000000000000000000'
export DEV_TEST_STAFF_PW_HASH='$2a$10$abcdefghijklmnopqrstuuSTAFFHASH0000000000000000000'
export DEV_TEST_CONSULTANT_PW_HASH='$2a$10$abcdefghijklmnopqrstuuCONSULTHASH00000000000000000'
export DEV_TEST_CLIENT_PW_HASH='$2a$10$abcdefghijklmnopqrstuuCLIENTHASH000000000000000000'

inject_hashes() {
    local src="$1" dest="$2"
    DEV_TEST_ADMIN_PW_HASH="$DEV_TEST_ADMIN_PW_HASH" \
    DEV_TEST_STAFF_PW_HASH="$DEV_TEST_STAFF_PW_HASH" \
    DEV_TEST_CONSULTANT_PW_HASH="$DEV_TEST_CONSULTANT_PW_HASH" \
    DEV_TEST_CLIENT_PW_HASH="$DEV_TEST_CLIENT_PW_HASH" \
    python3 - "$src" "$dest" <<'PY'
import os
import sys

src, dest = sys.argv[1], sys.argv[2]
text = open(src, "r", encoding="utf-8").read()
replacements = {
    "__DEV_TEST_ADMIN_PW_HASH__": os.environ["DEV_TEST_ADMIN_PW_HASH"],
    "__DEV_TEST_STAFF_PW_HASH__": os.environ["DEV_TEST_STAFF_PW_HASH"],
    "__DEV_TEST_CONSULTANT_PW_HASH__": os.environ["DEV_TEST_CONSULTANT_PW_HASH"],
    "__DEV_TEST_CLIENT_PW_HASH__": os.environ["DEV_TEST_CLIENT_PW_HASH"],
}
for key, value in replacements.items():
    if key not in text:
        raise SystemExit("placeholder missing: " + key)
    text = text.replace(key, value)
open(dest, "w", encoding="utf-8").write(text)
PY
}

umask 077
inject_hashes "$FIXTURE_SQL" "$WORK/fixtures.sql"

echo "=== create disposable DB with unicode_ci columns (server default stays 0900) ==="
q -e "DROP DATABASE IF EXISTS ${FIXTURE_DB}; CREATE DATABASE ${FIXTURE_DB};"

q "${FIXTURE_DB}" <<'SQL'
CREATE TABLE tenants (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id VARCHAR(36) NOT NULL,
    name VARCHAR(255) NOT NULL,
    is_deleted TINYINT(1) NOT NULL DEFAULT 0,
    UNIQUE KEY uk_tenants_tenant_id (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id VARCHAR(36) NOT NULL,
    user_id VARCHAR(64) NOT NULL,
    email VARCHAR(255) NULL,
    name VARCHAR(255) NULL,
    phone VARCHAR(50) NULL,
    password VARCHAR(255) NULL,
    role VARCHAR(32) NULL,
    is_active TINYINT(1) NOT NULL DEFAULT 1,
    is_email_verified TINYINT(1) NOT NULL DEFAULT 0,
    is_social_account TINYINT(1) NOT NULL DEFAULT 0,
    lifecycle_state VARCHAR(32) NULL,
    is_deleted TINYINT(1) NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0,
    counseling_enabled TINYINT(1) NOT NULL DEFAULT 0,
    created_at DATETIME NULL,
    updated_at DATETIME NULL,
    UNIQUE KEY uk_users_tenant_user (tenant_id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE consultants (
    id BIGINT PRIMARY KEY,
    specialty VARCHAR(100) NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE clients (
    id BIGINT PRIMARY KEY,
    tenant_id VARCHAR(36) NOT NULL,
    name VARCHAR(255) NULL,
    email VARCHAR(255) NULL,
    phone VARCHAR(50) NULL,
    engagement_type VARCHAR(50) NULL,
    is_deleted TINYINT(1) NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME NULL,
    updated_at DATETIME NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO tenants (tenant_id, name, is_deleted)
VALUES ('tenant-incheon-counseling-001', 'Incheon Counseling', 0);
SQL

col=$(q "${FIXTURE_DB}" -e "SELECT COLLATION_NAME FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA='${FIXTURE_DB}' AND TABLE_NAME='users' AND COLUMN_NAME='tenant_id'")
[ "$col" = "utf8mb4_unicode_ci" ] || fail "users.tenant_id collation 기대 utf8mb4_unicode_ci, 실제=$col"

assert_fixtures() {
    local users_n emails_n cons_n clients_n
    users_n=$(q "${FIXTURE_DB}" -e "SELECT COUNT(*) FROM users WHERE user_id LIKE 'devtest-%'")
    [ "$users_n" = "4" ] || fail "devtest-% 사용자 4명 기대, 실제=$users_n"
    emails_n=$(q "${FIXTURE_DB}" -e "SELECT COUNT(*) FROM users WHERE email LIKE '%@test.invalid'")
    [ "$emails_n" = "4" ] || fail "@test.invalid 이메일 4건 기대, 실제=$emails_n"
    cons_n=$(q "${FIXTURE_DB}" -e "SELECT COUNT(*) FROM consultants c
      INNER JOIN users u ON u.id = c.id WHERE u.user_id = 'devtest-consultant-001'")
    [ "$cons_n" = "1" ] || fail "consultants 자식 1건 기대, 실제=$cons_n"
    clients_n=$(q "${FIXTURE_DB}" -e "SELECT COUNT(*) FROM clients c
      INNER JOIN users u ON u.id = c.id WHERE u.user_id = 'devtest-client-001'")
    [ "$clients_n" = "1" ] || fail "clients 자식 1건 기대, 실제=$clients_n"
}

run_fixtures_under_0900() {
    local out_file="$1"
    # 연결을 의도적으로 0900_ai_ci 로 강제해 버그를 재현한 뒤, SQL 본문의 SET NAMES 가 맞춰야 한다.
    # 동일 세션에 SET NAMES + fixtures 를 넣기 위해 stdin 파이프 사용 (SOURCE -e 비신뢰).
    set +e
    {
        echo "SET NAMES utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
        cat "$WORK/fixtures.sql"
    } | MYSQL_PWD="$DB_PASS" mysql -h "$DB_HOST" -P "${DB_PORT:-3306}" -u "$DB_USER" \
        --default-character-set=utf8mb4 "${FIXTURE_DB}" \
        >"$out_file" 2>&1
    local rc=$?
    set -e
    if grep -qE '\$2a\$|\$2b\$|\$2y\$' "$out_file"; then
        fail "비밀번호 해시가 출력되었습니다."
    fi
    if [ "$rc" -ne 0 ]; then
        # 해시 문자열이 섞일 수 있으므로 원문 dump 대신 안전 요약만
        grep -E 'ERROR|Fail|Illegal mix|1267' "$out_file" >&2 || true
        fail "fixtures SQL 실행 실패 (rc=$rc)"
    fi
    if grep -qE 'Illegal mix of collations|ERROR 1267' "$out_file"; then
        fail "ERROR 1267 collation mix 가 발생했습니다."
    fi
}

echo "=== run fixtures under forced 0900_ai_ci connection (insert path) ==="
run_fixtures_under_0900 "$WORK/run1.out"
assert_fixtures

echo "=== re-run fixtures (idempotent UPDATE path) ==="
run_fixtures_under_0900 "$WORK/run2.out"
assert_fixtures

echo "PASS post-dev-sync-test-fixtures.mysql (collation)"
