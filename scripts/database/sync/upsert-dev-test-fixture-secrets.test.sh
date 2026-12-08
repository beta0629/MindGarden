#!/usr/bin/env bash
# upsert-dev-test-fixture-secrets.sh 단위 테스트 (네트워크 불필요, mock ssh)
set -euo pipefail

DIR="$(cd "$(dirname "$0")" && pwd)"
SCRIPT="$DIR/upsert-dev-test-fixture-secrets.sh"
fail=0

fail_msg() {
  echo "not ok - $*" >&2
  fail=1
}

ok() {
  echo "ok - $*"
}

WORK="$(mktemp -d "${TMPDIR:-/tmp}/mg-upsert-fixture-test.XXXXXX")"
# shellcheck disable=SC2317
cleanup() { rm -rf "$WORK"; }
trap cleanup EXIT

BIN="$WORK/bin"
mkdir -p "$BIN" "$WORK/etc" "$WORK/captured"
ENV_FILE="$WORK/etc/prod-to-dev-sync.env"

# mock sudo: 권한 상승 없이 인자 실행
cat >"$BIN/sudo" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
exec "$@"
EOF
chmod +x "$BIN/sudo"

# mock ssh: stdin 원격 스크립트 캡처 후 PATH에 mock sudo 두고 로컬 실행
cat >"$BIN/ssh" <<EOF
#!/usr/bin/env bash
set -euo pipefail
CAPTURE_DIR="${WORK}/captured"
mkdir -p "\$CAPTURE_DIR"
n=0
shopt -s nullglob
for _f in "\$CAPTURE_DIR"/remote.*.sh; do
  n=\$((n + 1))
done
shopt -u nullglob
n=\$((n + 1))
cap="\$CAPTURE_DIR/remote.\${n}.sh"
cat >"\$cap"
export PATH="${BIN}:\$PATH"
bash "\$cap"
EOF
chmod +x "$BIN/ssh"

# 테스트용 bcrypt 형태 값 (실제 비밀 아님). 출력에 본문이 없어야 함.
H_ADMIN='$2a$10$abcdefghijklmnopqrstuuADMINHASH000000000000000000000'
H_STAFF='$2b$10$abcdefghijklmnopqrstuuSTAFFHASH000000000000000000000'
H_CONS='$2y$10$abcdefghijklmnopqrstuuCONSULTHASH0000000000000000000'
H_CLIENT='$2a$10$abcdefghijklmnopqrstuuCLIENTHASH00000000000000000000'

export PATH="$BIN:$PATH"
export SSH_BIN="$BIN/ssh"
export SYNC_ENV_FILE="$ENV_FILE"
export DEV_SERVER_HOST="dev.example.test"
export DEV_SERVER_USER="deploy"
export DEV_SERVER_SSH_KEY="-----BEGIN TEST KEY-----
test
-----END TEST KEY-----"
unset PRODUCTION_HOST PROD_SERVER_HOST REQUIRE_ALL_HASHES GITHUB_ACTIONS || true

bash -n "$SCRIPT" || fail_msg "bash -n upsert script"

# --- 1) 빈 해시 → skip WARN exit 0 ---
export DEV_TEST_ADMIN_PW_HASH="$H_ADMIN"
export DEV_TEST_STAFF_PW_HASH=""
export DEV_TEST_CONSULTANT_PW_HASH="$H_CONS"
export DEV_TEST_CLIENT_PW_HASH="$H_CLIENT"
set +e
out="$(bash "$SCRIPT" 2>&1)"
rc=$?
set -e
if [[ "$rc" -eq 0 ]] && printf '%s\n' "$out" | grep -q '::warning::'; then
  ok "빈 해시 skip WARN exit 0"
else
  fail_msg "빈 해시 처리 실패 rc=$rc out=$out"
fi
if printf '%s\n' "$out" | grep -qE '\$2[aby]\$'; then
  fail_msg "빈 해시 경로 출력에 bcrypt 본문 노출: $out"
else
  ok "빈 해시 경로 — 출력에 \$2a/\$2b/\$2y 본문 없음"
fi
if [[ -f "$ENV_FILE" ]]; then
  fail_msg "빈 해시인데 env 파일이 생성됨"
else
  ok "빈 해시 — env 파일 미생성"
fi

# --- 2) PRODUCTION_HOST == DEV_SERVER_HOST → exit 1 ---
export DEV_TEST_STAFF_PW_HASH="$H_STAFF"
export PRODUCTION_HOST="dev.example.test"
set +e
out="$(bash "$SCRIPT" 2>&1)"
rc=$?
set -e
if [[ "$rc" -eq 1 ]] && printf '%s\n' "$out" | grep -qi 'PRODUCTION_HOST'; then
  ok "PRODUCTION_HOST==DEV_SERVER_HOST → exit 1"
else
  fail_msg "운영 호스트 가드 실패 rc=$rc out=$out"
fi
unset PRODUCTION_HOST

# --- 3) 정상 upsert + 마스킹 + 다른 키 보존 ---
printf 'OTHER_KEY="keep-me"\n' >"$ENV_FILE"
chmod 600 "$ENV_FILE"
export DEV_TEST_ADMIN_PW_HASH="$H_ADMIN"
export DEV_TEST_STAFF_PW_HASH="$H_STAFF"
export DEV_TEST_CONSULTANT_PW_HASH="$H_CONS"
export DEV_TEST_CLIENT_PW_HASH="$H_CLIENT"
set +e
out="$(bash "$SCRIPT" 2>&1)"
rc=$?
set -e
if [[ "$rc" -eq 0 ]]; then
  ok "정상 upsert exit 0"
else
  fail_msg "정상 upsert 실패 rc=$rc out=$out"
fi
if printf '%s\n' "$out" | grep -qE '\$2[aby]\$'; then
  fail_msg "upsert 출력에 bcrypt 본문 노출: $out"
else
  ok "upsert 출력 — bcrypt 본문 없음 (mask/len only)"
fi
if grep -q 'OTHER_KEY="keep-me"' "$ENV_FILE"; then
  ok "다른 키 보존"
else
  fail_msg "OTHER_KEY 유실: $(cat "$ENV_FILE")"
fi
for k in DEV_TEST_ADMIN_PW_HASH DEV_TEST_STAFF_PW_HASH DEV_TEST_CONSULTANT_PW_HASH DEV_TEST_CLIENT_PW_HASH; do
  if grep -qE "^[[:space:]]*${k}=" "$ENV_FILE"; then
    ok "${k} 기록됨"
  else
    fail_msg "${k} 미기록"
  fi
done
perm="$(stat -c '%a' "$ENV_FILE" 2>/dev/null || stat -f '%OLp' "$ENV_FILE")"
if [[ "$perm" == "600" ]]; then
  ok "env mode 600"
else
  fail_msg "env mode=$perm (expected 600)"
fi
if [[ -f "$WORK/captured/remote.1.sh" ]] || ls "$WORK/captured"/remote.*.sh >/dev/null 2>&1; then
  ok "mock ssh 원격 스크립트 캡처"
else
  fail_msg "원격 스크립트 미캡처"
fi

# --- 4) 멱등 upsert (두 번째 no-op) ---
set +e
out2="$(bash "$SCRIPT" 2>&1)"
rc2=$?
set -e
if [[ "$rc2" -eq 0 ]] && printf '%s\n' "$out2" | grep -q 'no-op'; then
  ok "멱등 upsert — 두 번째 호출 no-op"
else
  fail_msg "멱등 실패 rc=$rc2 out=$out2"
fi
if printf '%s\n' "$out2" | grep -qE '\$2[aby]\$'; then
  fail_msg "멱등 출력에 bcrypt 본문 노출"
else
  ok "멱등 출력 — bcrypt 본문 없음"
fi

# --- 5) 비-bcrypt → skip WARN ---
export DEV_TEST_ADMIN_PW_HASH='plaintext-not-a-hash'
rm -f "$WORK/captured"/remote.*.sh
: >"$ENV_FILE"
printf 'OTHER_KEY="keep-me"\n' >"$ENV_FILE"
set +e
out="$(bash "$SCRIPT" 2>&1)"
rc=$?
set -e
if [[ "$rc" -eq 0 ]] && printf '%s\n' "$out" | grep -q '::warning::'; then
  ok "비-bcrypt skip WARN exit 0"
else
  fail_msg "비-bcrypt 처리 실패 rc=$rc out=$out"
fi
if grep -q 'plaintext' "$ENV_FILE" 2>/dev/null; then
  fail_msg "비-bcrypt 값이 env에 기록됨"
else
  ok "비-bcrypt 값 미기록"
fi
export DEV_TEST_ADMIN_PW_HASH="$H_ADMIN"

# --- 6) REQUIRE_ALL_HASHES=1 + 빈 값 → fail ---
export REQUIRE_ALL_HASHES=1
export DEV_TEST_CLIENT_PW_HASH=""
set +e
out="$(bash "$SCRIPT" 2>&1)"
rc=$?
set -e
if [[ "$rc" -ne 0 ]] && printf '%s\n' "$out" | grep -q '::error::'; then
  ok "REQUIRE_ALL_HASHES=1 빈 값 → fail"
else
  fail_msg "엄격 모드 실패 기대 rc=$rc out=$out"
fi
unset REQUIRE_ALL_HASHES
export DEV_TEST_CLIENT_PW_HASH="$H_CLIENT"

# --- 7) DEV_SERVER_HOST 공백 → fail ---
export DEV_SERVER_HOST=""
set +e
out="$(bash "$SCRIPT" 2>&1)"
rc=$?
set -e
if [[ "$rc" -ne 0 ]]; then
  ok "DEV_SERVER_HOST 공백 → fail"
else
  fail_msg "빈 HOST 인데 exit 0: $out"
fi
export DEV_SERVER_HOST="dev.example.test"

# --- 8) PROD_SERVER_HOST 가드 ---
export PROD_SERVER_HOST="dev.example.test"
set +e
out="$(bash "$SCRIPT" 2>&1)"
rc=$?
set -e
if [[ "$rc" -eq 1 ]] && printf '%s\n' "$out" | grep -qi 'PROD_SERVER_HOST'; then
  ok "PROD_SERVER_HOST==DEV_SERVER_HOST → exit 1"
else
  fail_msg "PROD_SERVER_HOST 가드 실패 rc=$rc out=$out"
fi
unset PROD_SERVER_HOST

if [[ "$fail" -eq 0 ]]; then
  echo "PASS upsert-dev-test-fixture-secrets"
  exit 0
fi
echo "FAIL upsert-dev-test-fixture-secrets" >&2
exit 1
