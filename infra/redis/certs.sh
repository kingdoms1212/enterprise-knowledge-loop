#!/usr/bin/env bash
# 개발용 Redis TLS 인증서 (CA + 서버). 한 번만 만들면 된다. 개인키는 git에 올리지 않는다(*.key).
# 운영은 사내 CA가 발급한 인증서를 같은 이름으로 넣는다.
set -euo pipefail
dir="$(cd "$(dirname "$0")" && pwd)/tls"
mkdir -p "$dir"
cd "$dir"
if [ -f redis.crt ]; then echo "already: $dir"; exit 0; fi
openssl req -x509 -newkey rsa:3072 -nodes -days 825 -subj "/CN=EKL dev Redis CA" -keyout ca.key -out ca.crt 2>/dev/null
openssl req -newkey rsa:3072 -nodes -subj "/CN=localhost" -keyout redis.key -out redis.csr 2>/dev/null
printf "subjectAltName=DNS:localhost,IP:127.0.0.1\nextendedKeyUsage=serverAuth\n" > san.ext
openssl x509 -req -in redis.csr -CA ca.crt -CAkey ca.key -CAcreateserial -days 825 -extfile san.ext -out redis.crt 2>/dev/null
rm -f redis.csr san.ext ca.srl
# 컨테이너의 redis 사용자(uid 999)가 읽을 수 있게
chmod 644 redis.key
echo "created: $dir (ca.crt, redis.crt, redis.key)"
