#!/usr/bin/env bash
# 개발 내역: [S074] 2026-12-28 앞단 HTTPS 프록시
# 개발용 앞단 프록시 TLS 인증서 (CA + 서버). 한 번만 만들면 된다. 개인키는 git에 올리지 않는다(*.key).
# 브라우저가 믿게 하려면 tls/ca.crt를 개발 PC 신뢰 저장소에 넣는다. 운영은 사내 CA가 발급한 인증서를 같은 이름으로 넣는다.
# 다른 PC에서 이름으로 접속하려면 EKL_PROXY_SAN에 추가한다 (예: EKL_PROXY_SAN="DNS:ekl.corp.local,IP:10.0.0.5").
set -euo pipefail
dir="$(cd "$(dirname "$0")" && pwd)/tls"
mkdir -p "$dir"
cd "$dir"
if [ -f proxy.crt ]; then echo "already: $dir"; exit 0; fi
san="DNS:localhost,IP:127.0.0.1${EKL_PROXY_SAN:+,$EKL_PROXY_SAN}"
openssl req -x509 -newkey rsa:3072 -nodes -days 825 -subj "/CN=EKL dev proxy CA" -keyout ca.key -out ca.crt 2>/dev/null
openssl req -newkey rsa:3072 -nodes -subj "/CN=localhost" -keyout proxy.key -out proxy.csr 2>/dev/null
printf "subjectAltName=%s\nextendedKeyUsage=serverAuth\n" "$san" > san.ext
openssl x509 -req -in proxy.csr -CA ca.crt -CAkey ca.key -CAcreateserial -days 825 -extfile san.ext -out proxy.crt 2>/dev/null
rm -f proxy.csr san.ext ca.srl ca.key
# 컨테이너의 nginx 작업 프로세스가 아니라 마스터(root)가 읽는다. 다른 사용자에게는 열지 않는다
chmod 600 proxy.key
echo "created: $dir (ca.crt, proxy.crt, proxy.key)  SAN=$san"
