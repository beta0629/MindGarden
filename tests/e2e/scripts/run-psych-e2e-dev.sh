#!/usr/bin/env bash
# 개발 서버 대상 심리검사 E2E (재로그인 후 목록 노출) 실행
# 비밀번호는 커밋하지 않음. E2E_TEST_PASSWORD 또는 TEST_PASSWORD 환경 변수(또는 CI Secrets) 필수.
# 이메일: E2E_TEST_EMAIL 또는 TEST_USERNAME (미설정 시 기본 테스트 이메일 사용 가능)

set -euo pipefail

cd "$(dirname "$0")/.."
export BASE_URL="${BASE_URL:-https://mindgarden.dev.core-solution.co.kr}"

if [[ -n "${E2E_TEST_EMAIL:-}" ]]; then
  export TEST_USERNAME="${TEST_USERNAME:-$E2E_TEST_EMAIL}"
else
  export TEST_USERNAME="${TEST_USERNAME:-agisunny@daum.net}"
fi

if [[ -n "${E2E_TEST_PASSWORD:-}" ]]; then
  export TEST_PASSWORD="$E2E_TEST_PASSWORD"
elif [[ -n "${TEST_PASSWORD:-}" ]]; then
  export TEST_PASSWORD
else
  echo "E2E_TEST_PASSWORD 또는 TEST_PASSWORD 환경 변수가 필요합니다. 평문 비밀번호는 스크립트에 커밋하지 않습니다." >&2
  exit 1
fi

exec npx playwright test tests/admin/psych-assessments-after-login.spec.ts \
  --config=playwright.manual.config.ts \
  --project=chromium \
  --reporter=list
