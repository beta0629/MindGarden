#!/usr/bin/env bash
# 운영 서버에서 실행 (ssh stdin). 읽기 전용. 재학 승인 2026-12-11 16:23 KST.
# 대상 키 2개(SMTP_PASSWORD, KAKAO_CLIENT_SECRET)만 읽고 sha256 만 stdout 으로 반환한다.
# 값·파일 내용은 출력하지 않는다. 수정·복사·재시작 없음.
# 출력 형식:
#   U|<unit>|<active>|<EnvironmentFiles>|<Environment= 에 대상 키 이름 개수>
#   K|<key>|<file>|<status>|<occurrences>|<nonempty>|<h_raw>|<h_trim>|<h_nospace>
#   D|<unit>|<key>|<drop-in 파일 경로(대상 키 이름이 있는 것만, grep -l)>
#   (r2) 실효 값: K|<key>|proc:<unit>:MainPID|... — /proc/<MainPID>/environ 에서 대상 키 1줄만
set +x
set -u
KEYS="SMTP_PASSWORD KAKAO_CLIENT_SECRET"
S() { sudo -n "$@" 2>/dev/null || "$@" 2>/dev/null; }
h() { printf '%s' "$1" | sha256sum | cut -d' ' -f1; }
FILES="/etc/mindgarden/prod.env"
for u in mindgarden-core-blue mindgarden-core-green; do
  st=$(systemctl is-active "$u" 2>/dev/null || true)
  ef=$(systemctl show -p EnvironmentFiles --value "$u" 2>/dev/null | tr '\n' ';' | tr '|' '/')
  # Environment= 속성: 대상 키 "이름" 개수만 센다 (값 미출력)
  ek=$(systemctl show -p Environment --value "$u" 2>/dev/null | tr ' ' '\n' | grep -cE '^(SMTP_PASSWORD|KAKAO_CLIENT_SECRET)=' || true)
  echo "U|$u|${st:-unknown}|${ef:-none}|${ek:-0}"
  for d in $(systemctl show -p DropInPaths --value "$u" 2>/dev/null); do
    for k in $KEYS; do
      S grep -lE "^[[:space:]]*Environment=.*${k}=" "$d" >/dev/null 2>&1 && echo "D|$u|$k|$d"
    done
  done
  for p in $(systemctl show -p EnvironmentFiles --value "$u" 2>/dev/null | awk '{print $1}' | sed 's/^-//'); do
    case " $FILES " in *" $p "*) ;; *) FILES="$FILES $p";; esac
  done
done
for f in $FILES; do
  for k in $KEYS; do
    if ! S test -f "$f"; then echo "K|$k|$f|nofile|0|no|-|-|-"; continue; fi
    n=$(S awk -v k="$k" 'BEGIN{c=0} { sub(/\r$/,"") } $0 ~ "^[[:space:]]*(export[[:space:]]+)?" k "[[:space:]]*=" {c++} END{print c}' "$f")
    if [ -z "$n" ]; then echo "K|$k|$f|unreadable|0|no|-|-|-"; continue; fi
    if [ "$n" = "0" ]; then echo "K|$k|$f|absent|0|no|-|-|-"; continue; fi
    # 마지막 정의(systemd 와 동일하게 뒤가 우선)의 '=' 이후만 변수로 보관
    raw=$(S awk -v k="$k" '{ sub(/\r$/,"") } $0 ~ "^[[:space:]]*(export[[:space:]]+)?" k "[[:space:]]*=" {l=$0} END{ i=index(l,"="); print substr(l,i+1) }' "$f")
    t="$raw"; t="${t#"${t%%[![:space:]]*}"}"; t="${t%"${t##*[![:space:]]}"}"
    case "$t" in \"*\") t="${t#\"}"; t="${t%\"}";; \'*\') t="${t#\'}"; t="${t%\'}";; esac
    ne=no; [ -n "$t" ] && ne=yes
    echo "K|$k|$f|present|$n|$ne|$(h "$raw")|$(h "$t")|$(h "${t// /}")"
    unset raw t
  done
done
# (r2) 실행 중 프로세스의 실효 값 (EnvironmentFile/Environment= 우선순위 반영)
emit_hash() {
  local k="$1" src="$2" raw="$3" t
  t="$raw"; t="${t#"${t%%[![:space:]]*}"}"; t="${t%"${t##*[![:space:]]}"}"
  case "$t" in \"*\") t="${t#\"}"; t="${t%\"}";; \'*\') t="${t#\'}"; t="${t%\'}";; esac
  local ne=no; [ -n "$t" ] && ne=yes
  echo "K|$k|$src|present|1|$ne|$(h "$raw")|$(h "$t")|$(h "${t// /}")"
}
for u in mindgarden-core-blue mindgarden-core-green; do
  pid=$(systemctl show -p MainPID --value "$u" 2>/dev/null)
  for k in $KEYS; do
    if [ -z "$pid" ] || [ "$pid" = "0" ]; then echo "K|$k|proc:$u:MainPID|nopid|0|no|-|-|-"; continue; fi
    n=$(S sh -c 'tr "\\0" "\\n" < /proc/'"$pid"'/environ' | grep -c "^${k}=" || true)
    if [ "${n:-0}" = "0" ]; then echo "K|$k|proc:$u:MainPID|absent|0|no|-|-|-"; continue; fi
    raw=$(S sh -c 'tr "\\0" "\\n" < /proc/'"$pid"'/environ' | grep -m1 "^${k}=" | cut -d= -f2-)
    emit_hash "$k" "proc:$u:MainPID" "$raw"
    unset raw
  done
done
