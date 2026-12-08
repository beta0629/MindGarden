#!/usr/bin/env bash
#
# DEV ONLY — GitHub Actions runner → SSH → /etc/mindgarden/prod-to-dev-sync.env
# DEV_TEST_*_PW_HASH 4키만 upsert. 다른 키 보존. 해시/평문 로그 금지.
#
# 필수 env: DEV_SERVER_HOST, DEV_SERVER_USER, DEV_SERVER_SSH_KEY
# 해시 env: DEV_TEST_ADMIN_PW_HASH, DEV_TEST_STAFF_PW_HASH,
#           DEV_TEST_CONSULTANT_PW_HASH, DEV_TEST_CLIENT_PW_HASH
# 가드(선택): PRODUCTION_HOST, PROD_SERVER_HOST — DEV_SERVER_HOST 와 같으면 exit 1
#
# 기본: 해시 중 하나라도 비거나 bcrypt 가 아니면 upsert 전체 skip + ::warning:: (exit 0)
# 엄격: REQUIRE_ALL_HASHES=1 이면 빈/비-bcrypt 시 exit 1
#
# set -x / xtrace 금지. 값 echo·printf 금지 (길이 / value=*** / present=yes|no 만).
# sync.env 기록 형식: KEY='VALUE' (작은따옴표만). bcrypt $2a$… 를 source+set -u 해도 안전.
#
set -euo pipefail

SYNC_ENV_FILE="${SYNC_ENV_FILE:-/etc/mindgarden/prod-to-dev-sync.env}"
HASH_KEYS=(
  DEV_TEST_ADMIN_PW_HASH
  DEV_TEST_STAFF_PW_HASH
  DEV_TEST_CONSULTANT_PW_HASH
  DEV_TEST_CLIENT_PW_HASH
)

mask_secret() {
  local value="$1"
  [[ -n "$value" ]] || return 0
  # GitHub Actions 만 마스킹 등록. 단위 테스트 출력에 해시 본문이 남지 않게 한다.
  if [[ "${GITHUB_ACTIONS:-}" == "true" ]]; then
    echo "::add-mask::${value}"
  fi
}

log_present() {
  local name="$1" value="$2" len
  if [[ -n "$value" ]]; then
    len="$(printf '%s' "$value" | wc -c | tr -d ' ')"
    echo "${name}: present=yes len=${len}"
  else
    echo "${name}: present=no"
  fi
}

is_bcrypt_hash() {
  local value="$1"
  case "$value" in
    \$2a\$*|\$2b\$*|\$2y\$*) return 0 ;;
    *) return 1 ;;
  esac
}

fail_or_skip() {
  local msg="$1"
  if [[ "${REQUIRE_ALL_HASHES:-0}" == "1" ]]; then
    echo "::error::${msg}"
    exit 1
  fi
  echo "::warning::${msg} — fixture hash upsert skip (배포는 계속)"
  exit 0
}

assert_not_production_host() {
  if [[ -z "${DEV_SERVER_HOST:-}" ]]; then
    echo "::error::DEV_SERVER_HOST 가 비어 있습니다."
    exit 1
  fi
  if [[ -n "${PRODUCTION_HOST:-}" && "$DEV_SERVER_HOST" == "$PRODUCTION_HOST" ]]; then
    echo "::error::DEV_SERVER_HOST 가 PRODUCTION_HOST 와 같습니다. 운영 대상 upsert 거부."
    exit 1
  fi
  if [[ -n "${PROD_SERVER_HOST:-}" && "$DEV_SERVER_HOST" == "$PROD_SERVER_HOST" ]]; then
    echo "::error::DEV_SERVER_HOST 가 PROD_SERVER_HOST 와 같습니다. 운영 대상 upsert 거부."
    exit 1
  fi
}

# --- 진입: 해시 마스킹 → 존재 여부만 로그 (값 비출력) ---
for _key in "${HASH_KEYS[@]}"; do
  mask_secret "${!_key:-}"
done

echo "fixture hash keys: ${#HASH_KEYS[@]}"
for _key in "${HASH_KEYS[@]}"; do
  log_present "$_key" "${!_key:-}"
done

# 해시 검증을 SSH 자격 증명 검사보다 먼저 — 빈 해시 skip 이 배포를 깨지 않게 함
missing=0
invalid=0
for _key in "${HASH_KEYS[@]}"; do
  _val="${!_key:-}"
  _trimmed="$(printf '%s' "$_val" | tr -d '[:space:]')"
  if [[ -z "$_trimmed" ]]; then
    missing=$((missing + 1))
    continue
  fi
  if ! is_bcrypt_hash "$_trimmed"; then
    invalid=$((invalid + 1))
  fi
done
unset _key _val _trimmed

if [[ "$missing" -gt 0 ]]; then
  fail_or_skip "DEV_TEST_*_PW_HASH ${missing}개 비어 있음 (키 ${#HASH_KEYS[@]}개 중)"
fi
if [[ "$invalid" -gt 0 ]]; then
  fail_or_skip "DEV_TEST_*_PW_HASH ${invalid}개가 bcrypt(2a/2b/2y prefix)가 아님 — 값 미기록"
fi

# 작은따옴표는 KEY='…' 기록을 깨뜨리므로 거부 (값 본문 미출력 — present/len 만)
for _key in "${HASH_KEYS[@]}"; do
  _val="${!_key}"
  if [[ "$_val" == *"'"* ]]; then
    log_present "$_key" "$_val"
    echo "::error::${_key} 값에 작은따옴표가 포함되어 sync.env 기록이 거부되었습니다 (값 미출력)."
    exit 1
  fi
done
unset _key _val

# 실제 upsert 직전에만 호스트 가드·SSH 필수값 검사
assert_not_production_host

if [[ -z "${DEV_SERVER_USER:-}" ]]; then
  echo "::error::DEV_SERVER_USER 가 비어 있습니다."
  exit 1
fi
if [[ -z "${DEV_SERVER_SSH_KEY:-}" ]]; then
  echo "::error::DEV_SERVER_SSH_KEY 가 비어 있습니다."
  exit 1
fi

KEY_FILE="$(mktemp)"
REMOTE_SCRIPT="$(mktemp)"
trap 'rm -f "$KEY_FILE" "$REMOTE_SCRIPT"' EXIT
printf '%s\n' "$DEV_SERVER_SSH_KEY" > "$KEY_FILE"
chmod 600 "$KEY_FILE"

# 원격: printf %q 로만 전달. 원격 로그도 길이/*** 만.
{
  printf 'set -euo pipefail\n'
  printf 'SYNC_ENV_FILE=%q\n' "$SYNC_ENV_FILE"
  printf 'DEV_TEST_ADMIN_PW_HASH=%q\n' "$DEV_TEST_ADMIN_PW_HASH"
  printf 'DEV_TEST_STAFF_PW_HASH=%q\n' "$DEV_TEST_STAFF_PW_HASH"
  printf 'DEV_TEST_CONSULTANT_PW_HASH=%q\n' "$DEV_TEST_CONSULTANT_PW_HASH"
  printf 'DEV_TEST_CLIENT_PW_HASH=%q\n' "$DEV_TEST_CLIENT_PW_HASH"
  cat <<'REMOTE'
sudo mkdir -p "$(dirname "$SYNC_ENV_FILE")"
if [ ! -f "$SYNC_ENV_FILE" ]; then
  echo "::notice title=prod-to-dev-sync.env 생성::파일이 없어 생성합니다."
  sudo touch "$SYNC_ENV_FILE"
fi
sudo chmod 600 "$SYNC_ENV_FILE"

upsert_hash_key() {
  KEY="$1"
  VALUE="$2"
  LEN=$(printf '%s' "$VALUE" | wc -c | tr -d ' ')

  # KEY='VALUE' 형식만 허용 — 값에 작은따옴표가 있으면 거부 (본문 미출력)
  case "$VALUE" in
    *"'"*)
      echo "::error::${KEY} 값에 작은따옴표 포함 — 거부 (len=${LEN}, present=yes)"
      exit 1
      ;;
  esac

  EXPECTED_LINE="${KEY}='${VALUE}'"
  # 키 부재 시 grep -c exit 1 + pipefail 방지
  KEY_LINE_COUNT=$(sudo grep -cE "^[[:space:]]*${KEY}=" "$SYNC_ENV_FILE" 2>/dev/null || true)
  # no-op: 정확히 KEY='VALUE' 한 줄일 때만 (큰따옴표·무따옴표·중복은 값 일치해도 교정)
  if [ "$KEY_LINE_COUNT" = "1" ] && sudo grep -qxF "$EXPECTED_LINE" "$SYNC_ENV_FILE" 2>/dev/null; then
    echo "✅ ${KEY} 변경 없음 — no-op (len=${LEN}, value=***)"
    return 0
  fi

  # sed in-place 값 치환 금지 — 기존 KEY= 라인 삭제 후 append
  if [ "$KEY_LINE_COUNT" != "0" ]; then
    TMP_ENV=$(mktemp)
    sudo grep -vE "^[[:space:]]*${KEY}=" "$SYNC_ENV_FILE" >"$TMP_ENV" || true
    sudo cp "$TMP_ENV" "$SYNC_ENV_FILE"
    rm -f "$TMP_ENV"
  fi
  printf "%s='%s'\n" "$KEY" "$VALUE" | sudo tee -a "$SYNC_ENV_FILE" >/dev/null
  sudo chmod 600 "$SYNC_ENV_FILE"
  echo "✅ ${KEY} upsert 완료 (len=${LEN}, value=***)"
}

upsert_hash_key DEV_TEST_ADMIN_PW_HASH "${DEV_TEST_ADMIN_PW_HASH}"
upsert_hash_key DEV_TEST_STAFF_PW_HASH "${DEV_TEST_STAFF_PW_HASH}"
upsert_hash_key DEV_TEST_CONSULTANT_PW_HASH "${DEV_TEST_CONSULTANT_PW_HASH}"
upsert_hash_key DEV_TEST_CLIENT_PW_HASH "${DEV_TEST_CLIENT_PW_HASH}"
echo "✅ prod-to-dev-sync.env 테스트 픽스처 해시 4키 upsert 완료 (다른 키 보존, mode 600)"

# source + set -u 안전성 검증 (bcrypt $2a$… 큰따옴표 기록 시 unbound 재발 방지). OK/FAIL 만.
if ! sudo env "SYNC_ENV_FILE=$SYNC_ENV_FILE" bash -c 'set -euo pipefail; source "$SYNC_ENV_FILE"; echo OK'; then
  echo "::error::prod-to-dev-sync.env source 검증 FAIL (set -euo pipefail)"
  exit 1
fi
REMOTE
} > "$REMOTE_SCRIPT"

SSH_BIN="${SSH_BIN:-ssh}"
"$SSH_BIN" -i "$KEY_FILE" -o IdentitiesOnly=yes \
  "${DEV_SERVER_USER}@${DEV_SERVER_HOST}" \
  "bash -s" < "$REMOTE_SCRIPT"
