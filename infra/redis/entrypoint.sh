#!/bin/sh
# 비밀번호를 명령줄에 남기지 않도록 ACL 파일을 해시로 만들고 Redis를 띄운다.
# Core 사용자 ekl_core: ekl: 키만, 관리 명령(CONFIG 등) 금지. 기본 사용자는 끈다.
set -eu
: "${EKL_REDIS_PASSWORD:?Set EKL_REDIS_PASSWORD}"
hash=$(printf %s "$EKL_REDIS_PASSWORD" | sha256sum | cut -d' ' -f1)
printf 'user default off\nuser ekl_core on #%s ~ekl:* &* +@all -@admin -@dangerous +info\n' "$hash" > /tmp/users.acl
unset EKL_REDIS_PASSWORD
exec redis-server --port 0 --tls-port 6379 \
  --tls-cert-file /tls/redis.crt --tls-key-file /tls/redis.key --tls-ca-cert-file /tls/ca.crt \
  --tls-auth-clients no --aclfile /tmp/users.acl \
  --notify-keyspace-events Egx --save "" --appendonly no
