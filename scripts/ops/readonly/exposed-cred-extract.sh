#!/usr/bin/env bash
# 레포 히스토리에서 노출 후보 3건을 추출해 sha256 만 stdout 으로 낸다 (러너 전용, 값 미출력).
# 출력: <label>|<form>|<sha256>  — 호출 측이 즉시 ::add-mask:: 하고 변수로만 보관.
# label: MAIL_OLD / MAIL_REGEN / KAKAO, form: asis / nospace
set +x
set -euo pipefail
OLD_SHA=d47d682287406ad504ce120f6f94bbff26e557be   # f21fbe032^ (EMAIL_STATUS_SUMMARY.md 삭제 직전)
NEW_SHA=79b69d39411e82dc347b77e23cda3a0af234cf8e   # 30c2751b^1 (PR #2048 마스킹 직전)
h() { printf '%s' "$1" | sha256sum | cut -d' ' -f1; }
emit() {
  local label="$1" v="$2"
  [ -n "$v" ] || { echo "$label|missing|-"; return; }
  echo "$label|asis|$(h "$v")"
  echo "$label|nospace|$(h "${v// /}")"
}
v=$(git show "$OLD_SHA:docs/project-management/2025-12-12/EMAIL_STATUS_SUMMARY.md" \
  | grep -m1 'MAIL_PASSWORD="' | sed -E 's/.*MAIL_PASSWORD="([^"]*)".*/\1/')
emit MAIL_OLD "$v"
v=$(git show "$NEW_SHA:docs/project-management/2025-12-12/EMAIL_AUTHENTICATION_ISSUE.md" \
  | grep -m1 '\*\*MAIL_PASSWORD\*\*: `' | sed -E 's/.*\*\*MAIL_PASSWORD\*\*: `([^`]*)`.*/\1/')
emit MAIL_REGEN "$v"
v=$(git show "$NEW_SHA:docs/archive/legacy-docs-backup-2025-10-14/OAUTH2_DESIGN.md" \
  | sed -n '69p' | sed -E 's/^client-secret:[[:space:]]*//; s/[[:space:]]+$//; s/^"(.*)"$/\1/')
emit KAKAO "$v"
unset v
