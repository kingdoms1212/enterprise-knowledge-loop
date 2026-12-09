#!/usr/bin/env bash
# 개발 내역: [S039] 2026-12-02 로컬 LLM 격리 런타임과 검증 게이트웨이
#           [S040] 2026-12-02 AI 서비스 MODEL 생성과 Core–AI 서명 연동
#           [S047] 2026-12-09 재정렬 서버·임베딩 예열
# 로컬 LLM 런타임 관리 (WSL에서 실행)
#   llm.sh certs    로컬 CA와 게이트웨이 인증서 생성 (운영은 사내 CA)
#   llm.sh ai-certs [dir]  같은 CA로 AI 서비스 HTTPS 인증서 발급 (기본 Windows ~/.ekl/certs)
#   llm.sh keys     게이트웨이 서명 키 생성 → runtime/.env (값은 출력하지 않음)
#   llm.sh import   Windows Ollama에 받아 둔 모델을 sha256 검증 후 반입
#   llm.sh up|down  런타임 시작·중지 (up은 재정렬 모델 sha256 확인 후 기동하고 임베딩을 예열)
#   llm.sh warm     임베딩 모델 미리 적재(첫 질문 대기 제거), llm.sh rerank-check  재정렬 모델 sha256 확인
#   llm.sh verify   verify_offline 점검
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
LLM="$(dirname "$HERE")"
HOME_DIR="${EKL_LLM_HOME:-$HOME/ekl-llm}"
GATEWAY_UID=10001
export EKL_LLM_MODELS="$HOME_DIR/models" EKL_LLM_CERTS="$HOME_DIR/certs"
# 재정렬 모델(GGUF)은 llama.cpp 서버가 읽는다. 받은 파일은 registry.json의 sha256과 맞아야 서버가 뜬다(rerank-check).
export EKL_LLM_RERANK="$HOME_DIR/rerank"
SOURCE_MODELS="${EKL_OLLAMA_SOURCE:-/mnt/c/Users/$(cmd.exe /c 'echo %USERNAME%' 2>/dev/null | tr -d '\r')/.ollama/models}"
compose() { docker compose -f "$LLM/runtime/compose.yaml" "$@"; }

case "${1:-}" in
  certs)
    # CA 개인키는 마운트하지 않는 ca/에, 게이트웨이가 읽을 파일만 certs/에 둔다
    CA="$HOME_DIR/ca"; install -d -m 700 "$CA"; install -d -m 755 "$EKL_LLM_CERTS"
    openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:P-256 -nodes -days 825 \
      -subj "/CN=EKL Local LLM CA" -keyout "$CA/ca.key" -out "$CA/ca.crt" 2>/dev/null
    openssl req -newkey ec -pkeyopt ec_paramgen_curve:P-256 -nodes -subj "/CN=localhost" \
      -keyout "$EKL_LLM_CERTS/gateway.key" -out "$CA/gateway.csr" 2>/dev/null
    printf 'subjectAltName=DNS:localhost,IP:127.0.0.1\nextendedKeyUsage=serverAuth\n' > "$CA/san.ext"
    openssl x509 -req -in "$CA/gateway.csr" -CA "$CA/ca.crt" -CAkey "$CA/ca.key" -CAcreateserial -days 397 \
      -extfile "$CA/san.ext" -out "$EKL_LLM_CERTS/gateway.crt" 2>/dev/null
    rm -f "$CA/gateway.csr" "$CA/san.ext" "$CA/ca.srl"; cp "$CA/ca.crt" "$EKL_LLM_CERTS/ca.crt"
    chmod 600 "$CA/ca.key" "$EKL_LLM_CERTS/gateway.key"; chmod 644 "$EKL_LLM_CERTS/ca.crt" "$EKL_LLM_CERTS/gateway.crt"
    sudo -n chown "$GATEWAY_UID:$GATEWAY_UID" "$EKL_LLM_CERTS/gateway.key"   # 게이트웨이 전용 사용자만 읽음
    echo "certs: $EKL_LLM_CERTS (AI 서비스는 ca.crt로 게이트웨이를 검증한다)";;
  ai-certs)
    # AI 서비스(Windows, 127.0.0.1:8001) HTTPS 인증서를 같은 로컬 CA로 발급한다. Core와 AI 서비스는 ca.crt로 검증한다.
    CA="$HOME_DIR/ca"; [ -f "$CA/ca.key" ] || { echo "run certs first"; exit 1; }
    OUT="${2:-/mnt/c/Users/$(cmd.exe /c 'echo %USERNAME%' 2>/dev/null | tr -d '\r')/.ekl/certs}"; install -d "$OUT"
    openssl req -newkey ec -pkeyopt ec_paramgen_curve:P-256 -nodes -subj "/CN=localhost" \
      -keyout "$OUT/ai.key" -out "$CA/ai.csr" 2>/dev/null
    printf 'subjectAltName=DNS:localhost,IP:127.0.0.1\nextendedKeyUsage=serverAuth\n' > "$CA/san.ext"
    openssl x509 -req -in "$CA/ai.csr" -CA "$CA/ca.crt" -CAkey "$CA/ca.key" -CAcreateserial -days 397 \
      -extfile "$CA/san.ext" -out "$OUT/ai.crt" 2>/dev/null
    rm -f "$CA/ai.csr" "$CA/san.ext" "$CA/ca.srl"; cp "$CA/ca.crt" "$OUT/ca.crt"; chmod 600 "$OUT/ai.key" 2>/dev/null || true
    echo "ai certs: $OUT (ca.crt, ai.crt, ai.key)";;
  keys)
    ENV="$LLM/runtime/.env"
    [ -e "$ENV" ] && { echo "$ENV already exists; rotate by adding a second key id"; exit 1; }
    umask 077; echo "EKL_GW_KEYS=gen-$(date +%Y%m)=$(openssl rand -base64 32)" > "$ENV"
    echo "key written to $ENV (AI 서비스에는 같은 key id와 값을 EKL_LLM_GATEWAY_KEY로 넘긴다)";;
  import)
    install -d -m 755 "$EKL_LLM_MODELS"
    python3 "$HERE/import_models.py" "$SOURCE_MODELS" "$EKL_LLM_MODELS"
    # Ollama 0.40은 처음 읽을 때 manifests-v2·metadata를 만든다. 운영 마운트가 읽기 전용이라
    # 네트워크 없는 1회용 컨테이너에서 쓰기 가능하게 한 번 열어 변환을 끝내 둔다.
    image="$(grep -oP 'image: \Kollama/ollama\S+' "$LLM/runtime/compose.yaml")"
    docker run --rm --network none -e OLLAMA_MODELS=/models -e OLLAMA_NO_CLOUD=1 -v "$EKL_LLM_MODELS:/models" \
      --entrypoint sh "$image" -c 'ollama serve >/dev/null 2>&1 & sleep 4; ollama list';;
  rerank-check)
    # registry.json의 RERANKER 파일을 sha256으로 확인하고 읽기 전용으로 둔다. 내려받기는 하지 않는다.
    python3 - "$LLM/models/registry.json" "$EKL_LLM_RERANK" <<'PY'
import hashlib, json, os, stat, sys
registry, root = json.load(open(sys.argv[1], encoding="utf-8")), sys.argv[2]
for model in (m for m in registry["models"] if m["role"] == "RERANKER"):
    path = os.path.join(root, model["file"]["path"])
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    if digest.hexdigest() != model["file"]["sha256"]:
        sys.exit(f"checksum mismatch: {path}")
    os.chmod(path, stat.S_IRUSR | stat.S_IRGRP | stat.S_IROTH)
    print(f"  ok {model['name']}")
PY
    ;;
  warm)
    # 첫 질문이 모델 적재(임베딩 약 35초)를 기다리지 않게 기동 직후 한 번 불러 둔다. 내부망 안에서 게이트웨이 컨테이너가 부른다.
    docker exec -i ekl-llm-gateway-1 python - <<'PY'
import time, httpx, json
registry = json.load(open("/etc/ekl/registry.json", encoding="utf-8"))
for model in (m for m in registry["models"] if m["role"] == "EMBEDDING"):
    started = time.time()
    # 짧은 입력 하나로는 GPU 커널이 다 준비되지 않아 다음 실제 묶음이 다시 10초 넘게 걸렸다. 청크 크기 묶음으로 두 번 부른다.
    texts = [("사내 규정과 처리 결과를 검색하기 위한 예열 문장입니다. " * 12)[:1000]] * 8
    for _ in range(2):
        response = httpx.post("http://ollama:11434/api/embed", json={"model": model["name"], "input": texts,
                              "truncate": True, "keep_alive": "24h"}, timeout=180)
    # 질문 길이(짧은 입력)는 처음 보는 길이마다 GPU 준비가 다시 들어가 첫 질문이 10초 걸렸다. 흔한 질문 길이를 미리 지나간다.
    for words in range(1, 25):
        httpx.post("http://ollama:11434/api/embed", json={"model": model["name"], "input": " ".join(["휴가"] * words),
                   "truncate": True, "keep_alive": "24h"}, timeout=60)
    print(f"  warm {model['name']} {response.status_code} {time.time() - started:.1f}s")
started = time.time()
response = httpx.get("http://reranker:8080/health", timeout=30)
print(f"  warm reranker {response.status_code} {time.time() - started:.1f}s")
PY
    ;;
  up)   bash "$0" rerank-check && compose up -d --build --wait && bash "$0" warm;;
  down) compose down;;
  verify) python3 "$HERE/verify_offline.py";;
  *) sed -n '4,11p' "$0"; exit 1;;
esac
