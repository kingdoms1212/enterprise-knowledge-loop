#!/bin/sh
# 개발 내역: [S074] 2026-12-28 앞단 HTTPS 프록시
# 내부망 허용 목록(EKL_PROXY_ALLOW, 쉼표로 나눈 주소·대역)을 nginx allow 규칙으로 만들고 nginx를 띄운다.
# 목록에 없는 주소는 모두 403. 잘못된 항목이 있으면 띄우지 않는다.
set -eu
allow="${EKL_PROXY_ALLOW:-127.0.0.1/32,::1/128,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16}"
out=/etc/nginx/ekl/allow.conf
mkdir -p /etc/nginx/ekl
: > "$out"
for entry in $(echo "$allow" | tr ',' ' '); do
  case "$entry" in
    *[!0-9a-fA-F.:/]*|"") echo "EKL_PROXY_ALLOW: not an address or range: $entry" >&2; exit 1 ;;
  esac
  echo "allow $entry;" >> "$out"
done
echo "deny all;" >> "$out"
# Core 주소: 기본은 같은 PC(WSL mirrored 네트워크)의 Core
: "${EKL_PROXY_CORE:=127.0.0.1:8080}"
case "$EKL_PROXY_CORE" in *[!0-9a-zA-Z.:-]*) echo "EKL_PROXY_CORE: host:port only" >&2; exit 1 ;; esac
echo "server $EKL_PROXY_CORE;" > /etc/nginx/ekl/core.conf
: "${EKL_PROXY_PORT:=8443}"
case "$EKL_PROXY_PORT" in *[!0-9]*|"") echo "EKL_PROXY_PORT: a port number" >&2; exit 1 ;; esac
echo "listen $EKL_PROXY_PORT ssl;" > /etc/nginx/ekl/listen.conf
echo "listen [::]:$EKL_PROXY_PORT ssl;" >> /etc/nginx/ekl/listen.conf
nginx -t -q
exec nginx -g 'daemon off;'
