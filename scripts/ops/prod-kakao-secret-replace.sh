#!/usr/bin/env bash
# 운영 서버에서 실행 (ssh stdin). 재학 승인 2026-12-11 17:56 KST
# 「카카오 비밀키 재발급할게. … 받으면 운영 prod.env 교체·재시작·카카오 로그인 점검까지 승인해.」
# 입력: 환경변수 KAKAO_NEW (러너가 ssh stdin 첫 줄로 전달 → 원격 read). 값은 argv/로그에 두지 않는다.
# 범위: /etc/mindgarden/prod.env 의 KAKAO_CLIENT_SECRET= 한 줄만 교체. 다른 키는 출력·변경하지 않는다.
# 순서: 사전점검 → 백업 → 교체 → 비활성 슬롯 재시작·health·실효값 → nginx 전환 → 구활성 재시작 → 로그 집계.
# 실패 시: 비활성 단계 실패면 백업 복원 + 비활성 재시작 후 exit 1 (트래픽 전환 없음).
set +x
set -uo pipefail

ENV_FILE=/etc/mindgarden/prod.env
KEY=KAKAO_CLIENT_SECRET
ACTIVE_FILE=/etc/mindgarden/active-backend
UPSTREAM_SNIP=/etc/nginx/snippets/mindgarden-core-backend-upstream.conf
HEALTH_TIMEOUT_SEC=240
HEALTH_POLL_SEC=5

kst() { TZ=Asia/Seoul date '+%F %T KST'; }
die() { echo "::error::$*"; exit 1; }

[ -n "${KAKAO_NEW:-}" ] || die "신규 값 미수신"
printf '%s' "$KAKAO_NEW" | grep -qE '^[A-Za-z0-9]{20,64}$' || die "신규 값 형식 이상(영숫자 20–64자 아님)"

# /proc/<pid>/environ 의 KEY 값과 KAKAO_NEW 비교 (값 미출력)
proc_match() {
  local pid="$1" v
  [ -n "$pid" ] && [ "$pid" != "0" ] || { echo "nopid"; return; }
  v=$(sudo -n sh -c 'tr "\\0" "\\n" < /proc/'"$pid"'/environ' 2>/dev/null | grep -m1 "^${KEY}=" | cut -d= -f2-)
  if [ -z "$v" ]; then echo "absent"; elif [ "$v" = "$KAKAO_NEW" ]; then echo "일치"; else echo "불일치"; fi
  unset v
}
file_value() { sudo -n awk -v k="$KEY" '{ sub(/\r$/,"") } index($0, k "=")==1 { print substr($0, length(k)+2) }' "$1" 2>/dev/null; }
strip_q() { local t="$1"; case "$t" in \"*\") t="${t#\"}"; t="${t%\"}";; \'*\') t="${t#\'}"; t="${t%\'}";; esac; printf '%s' "$t"; }

wait_health_up() {
  local port="$1" label="$2" elapsed=0 body=""
  while [ "$elapsed" -lt "$HEALTH_TIMEOUT_SEC" ]; do
    body="$(curl -sf --max-time 5 "http://127.0.0.1:${port}/actuator/health" 2>/dev/null || true)"
    if echo "$body" | grep -qiE '"status"[[:space:]]*:[[:space:]]*"UP"'; then
      echo "✅ ${label} health UP (${elapsed}s, $(kst))"; return 0
    fi
    sleep "$HEALTH_POLL_SEC"; elapsed=$((elapsed + HEALTH_POLL_SEC))
  done
  echo "::error::${label} health ${HEALTH_TIMEOUT_SEC}s 내 UP 아님"; return 1
}

echo "시작: $(kst)"
sudo -n true 2>/dev/null || die "sudo 비대화식 불가"
sudo -n test -f "$ENV_FILE" || die "$ENV_FILE 없음"

# ---- 0) 사전점검 ----
N_STRICT=$(sudo -n awk -v k="$KEY" 'BEGIN{c=0} { sub(/\r$/,"") } index($0, k "=")==1 {c++} END{print c}' "$ENV_FILE")
N_LOOSE=$(sudo -n awk -v k="$KEY" 'BEGIN{c=0} { sub(/\r$/,"") } $0 ~ "^[[:space:]]*(export[[:space:]]+)?" k "[[:space:]]*=" {c++} END{print c}' "$ENV_FILE")
echo "prod.env ${KEY} 라인 수: strict=${N_STRICT} loose=${N_LOOSE}"
[ "$N_STRICT" = "1" ] && [ "$N_LOOSE" = "1" ] || die "${KEY} 라인이 정확히 1개가 아님 — 중단(변경 없음)"

ACTIVE="$(sudo -n cat "$ACTIVE_FILE" 2>/dev/null | tr -d '\r\n' | awk '{print tolower($0)}')"
[ -z "$ACTIVE" ] && ACTIVE=blue
case "$ACTIVE" in blue|green) ;; *) die "active-backend 값 이상 — 중단(변경 없음)";; esac
if [ "$ACTIVE" = blue ]; then INACTIVE=green; A_PORT=8080; I_PORT=8081; else INACTIVE=blue; A_PORT=8081; I_PORT=8080; fi
A_UNIT="mindgarden-core-${ACTIVE}.service"; I_UNIT="mindgarden-core-${INACTIVE}.service"
echo "ACTIVE=${ACTIVE}(:${A_PORT}) INACTIVE=${INACTIVE}(:${I_PORT})"

# 유닛 Environment= 인라인 KAKAO 확인. EnvironmentFile= 이 Environment= 보다 우선(systemd.exec)임을
# 실측으로 증명할 때만 진행: 실행 중 값 == prod.env 값 이고 인라인 값 != prod.env 값.
OLD_FILE_V=$(strip_q "$(file_value "$ENV_FILE")")
for u in "$A_UNIT" "$I_UNIT"; do
  ef=$(systemctl show -p EnvironmentFiles --value "$u" 2>/dev/null | awk '{print $1}' | tr '\n' ' ')
  case " $ef " in *" $ENV_FILE "*|*" -$ENV_FILE "*) ;; *) die "$u EnvironmentFile 에 $ENV_FILE 없음 — 중단(변경 없음)";; esac
  for d in $(systemctl show -p DropInPaths --value "$u" 2>/dev/null); do
    if sudo -n grep -qE "^[[:space:]]*Environment(File)?=.*${KEY}" "$d" 2>/dev/null; then echo "drop-in 에 ${KEY} 언급: $d"; fi
  done
  IV=$(systemctl show -p Environment --value "$u" 2>/dev/null | tr ' ' '\n' | grep -m1 "^${KEY}=" | cut -d= -f2-)
  if [ -n "$IV" ]; then
    IV=$(strip_q "$IV")
    pid=$(systemctl show -p MainPID --value "$u")
    PV=$(sudo -n sh -c 'tr "\\0" "\\n" < /proc/'"$pid"'/environ' 2>/dev/null | grep -m1 "^${KEY}=" | cut -d= -f2-)
    s1=불일치; [ "$PV" = "$OLD_FILE_V" ] && s1=일치
    s2=불일치; [ "$IV" = "$OLD_FILE_V" ] && s2=일치
    echo "$u: 인라인 Environment= ${KEY} 있음 / 실행값↔prod.env=${s1} / 인라인↔prod.env=${s2}"
    if [ "$s1" = 일치 ] && [ "$s2" = 불일치 ]; then
      echo "  → 실행값이 prod.env 를 따름(EnvironmentFile 우선 실측 확인) — 진행"
    else
      unset IV PV OLD_FILE_V; die "$u 인라인 ${KEY} 우선순위 증명 불가 — 재시작 전 중단(변경 없음)"
    fi
    unset IV PV
  else
    echo "$u: 인라인 Environment= ${KEY} 없음"
  fi
done
NEW_EQ_OLD=불일치; [ "$OLD_FILE_V" = "$KAKAO_NEW" ] && NEW_EQ_OLD=일치
unset OLD_FILE_V
echo "신규값↔현재 prod.env 값: ${NEW_EQ_OLD}"

# ---- 1) 백업 ----
TS=$(TZ=Asia/Seoul date +%Y%m%d%H%M%S)
BAK="${ENV_FILE}.bak-${TS}"
sudo -n cp -p "$ENV_FILE" "$BAK" || die "백업 실패"
sudo -n chown --reference="$ENV_FILE" "$BAK"; sudo -n chmod 600 "$BAK"
echo "백업: $BAK ($(sudo -n stat -c '%a %U:%G' "$BAK"))"
ORIG_MODE=$(sudo -n stat -c '%a %U:%G' "$ENV_FILE"); echo "prod.env 권한: $ORIG_MODE"

restore_backup() {
  sudo -n cp -p "$BAK" "$ENV_FILE" && sudo -n chown --reference="$BAK" "$ENV_FILE" && sudo -n chmod "${ORIG_MODE%% *}" "$ENV_FILE" \
    && echo "↩️ 백업 복원 완료 ($(kst))" || echo "::error::백업 복원 실패 — 수동 확인 필요: $BAK"
}

# ---- 2) 한 줄 교체 (값은 stdin 으로만 전달) ----
TMP="/etc/mindgarden/.prod.env.kakao.$$"
printf '%s\n' "$KAKAO_NEW" | sudo -n env K="$KEY" F="$ENV_FILE" T="$TMP" sh -c 'umask 077; awk -v k="$K" '"'"'BEGIN{ getline v < "/dev/stdin" } index($0, k "=")==1 { print k "=" v; next } { print }'"'"' "$F" > "$T"' \
  || { sudo -n rm -f "$TMP"; die "임시 파일 생성 실패 — 변경 없음"; }
sudo -n chown --reference="$ENV_FILE" "$TMP" && sudo -n chmod --reference="$ENV_FILE" "$TMP" || { sudo -n rm -f "$TMP"; die "권한 설정 실패 — 변경 없음"; }
# 키 목록·라인 수 동일성 (값 미출력)
K_OLD=$(sudo -n awk -F= '/^[A-Za-z_][A-Za-z0-9_]*=/{print $1}' "$ENV_FILE" | sha256sum | cut -c1-12)
K_NEW=$(sudo -n awk -F= '/^[A-Za-z_][A-Za-z0-9_]*=/{print $1}' "$TMP" | sha256sum | cut -c1-12)
L_OLD=$(sudo -n wc -l "$ENV_FILE" | awk "{print \$1}"); L_NEW=$(sudo -n wc -l "$TMP" | awk "{print \$1}")
D_LINES=$(sudo -n diff "$ENV_FILE" "$TMP" | grep -c '^[<>]' || true)
echo "검증: 키목록 동일=$([ "$K_OLD" = "$K_NEW" ] && echo yes || echo no) 라인수 ${L_OLD}→${L_NEW} 변경라인(</>)=${D_LINES}"
if [ "$K_OLD" != "$K_NEW" ] || [ "$L_OLD" != "$L_NEW" ] || { [ "$D_LINES" != "2" ] && [ "$D_LINES" != "0" ]; }; then
  sudo -n rm -f "$TMP"; die "교체 결과 검증 실패 — 변경 없음"
fi
sudo -n mv -f "$TMP" "$ENV_FILE" || { sudo -n rm -f "$TMP"; die "mv 실패 — 변경 없음"; }
NV=$(strip_q "$(file_value "$ENV_FILE")"); FM=불일치; [ "$NV" = "$KAKAO_NEW" ] && FM=일치; unset NV
echo "prod.env 교체 완료 ($(kst)) 권한=$(sudo -n stat -c '%a %U:%G' "$ENV_FILE") 파일값↔신규=${FM}"
[ "$FM" = 일치 ] || { restore_backup; die "파일값 불일치 — 복원"; }

RESTART_EPOCH=$(date +%s)

# ---- 3) 비활성 슬롯 재시작 ----
echo "🔄 1) INACTIVE ${I_UNIT} 재시작 ($(kst))"
if ! sudo -n systemctl restart "$I_UNIT" || ! wait_health_up "$I_PORT" "INACTIVE(${INACTIVE})"; then
  restore_backup; sudo -n systemctl restart "$I_UNIT"; wait_health_up "$I_PORT" "INACTIVE(${INACTIVE}) 복원후" || true
  die "INACTIVE 실패 — 백업 복원·트래픽 전환 없음 (ACTIVE=${ACTIVE} 유지)"
fi
IM=$(proc_match "$(systemctl show -p MainPID --value "$I_UNIT")")
echo "INACTIVE(${INACTIVE}) 실행값↔신규: ${IM}"
if [ "$IM" != 일치 ]; then
  restore_backup; sudo -n systemctl restart "$I_UNIT"; wait_health_up "$I_PORT" "INACTIVE(${INACTIVE}) 복원후" || true
  die "INACTIVE 실행값 불일치 — 백업 복원·트래픽 전환 없음"
fi

# ---- 4) nginx 전환 (prod-core-be-rolling-restart.yml 과 동일 방식) ----
echo "🌐 2) nginx upstream → :${I_PORT}"
SNIP_BAK="/tmp/mg-upstream-snip.$$"; sudo -n cp -p "$UPSTREAM_SNIP" "$SNIP_BAK" 2>/dev/null || true
{ echo 'upstream mindgarden_core_backend {'; echo "    server 127.0.0.1:${I_PORT};"; echo '    keepalive 32;'; echo '}'; } | sudo -n tee "$UPSTREAM_SNIP" >/dev/null
if ! sudo -n nginx -t >/dev/null 2>&1; then
  [ -f "$SNIP_BAK" ] && sudo -n cp -p "$SNIP_BAK" "$UPSTREAM_SNIP"
  die "nginx -t 실패 — upstream 원복, 트래픽 ${ACTIVE} 유지 (prod.env 는 신규값, ${INACTIVE} 만 신규값)"
fi
sudo -n systemctl reload nginx || sudo -n nginx -s reload
echo "$INACTIVE" | sudo -n tee "$ACTIVE_FILE" >/dev/null
sudo -n rm -f "$SNIP_BAK"
echo "✅ 트래픽 → ${INACTIVE} ($(kst))"

# ---- 5) 구 ACTIVE 재시작 ----
echo "🔄 3) FORMER_ACTIVE ${A_UNIT} 재시작 ($(kst))"
if sudo -n systemctl restart "$A_UNIT" && wait_health_up "$A_PORT" "FORMER_ACTIVE(${ACTIVE})"; then :; else
  echo "::warning::FORMER_ACTIVE(${ACTIVE}) health 실패 — 트래픽은 ${INACTIVE}(신규값) 유지"
fi
AM=$(proc_match "$(systemctl show -p MainPID --value "$A_UNIT")")
echo "FORMER_ACTIVE(${ACTIVE}) 실행값↔신규: ${AM}"

# ---- 6) 요약 ----
echo "=== 요약 ($(kst)) ==="
echo "active-backend=$(sudo -n cat "$ACTIVE_FILE" | tr -d '\r\n')"
for p in 8080 8081; do echo "  :$p health $(curl -s -o /dev/null -w '%{http_code}' --max-time 5 "http://127.0.0.1:$p/actuator/health") $(curl -s --max-time 5 "http://127.0.0.1:$p/actuator/health" | head -c 40)"; done
for u in mindgarden-core-blue.service mindgarden-core-green.service; do
  echo "  $u MainPID 실행값↔신규: $(proc_match "$(systemctl show -p MainPID --value "$u")")"
done
# ---- 7) 로그 점검 (건수만) ----
sleep 20
for u in mindgarden-core-blue.service mindgarden-core-green.service; do
  J=$(sudo -n journalctl -u "$u" --since "@${RESTART_EPOCH}" --no-pager -o cat 2>/dev/null)
  echo "  $u 재시작 이후 로그: lines=$(printf '%s\n' "$J" | grep -c . ) invalid_client=$(printf '%s\n' "$J" | grep -ci 'invalid_client') KOE=$(printf '%s\n' "$J" | grep -cE 'KOE[0-9]{3}')"
  unset J
done
echo "백업 파일: $BAK"
echo "RESTART_EPOCH=$RESTART_EPOCH"
unset KAKAO_NEW
exit 0
