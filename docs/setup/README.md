# 실행 환경 구축 매뉴얼

EKL은 한 PC에서 업무 Core, 내부 AI 서비스, 로컬 LLM 런타임, DB, Web을 모두 띄워 시연·검증했습니다.
이 문서는 **검증한 환경**과, 같은 구성을 **다른 Windows·Linux PC에서 세우는 방법**을 정리합니다.

> **공개 범위**: 이 저장소는 개인 포트폴리오로, 코드 구성과 설계를 보여 주는 용도입니다. 기본 DB 스키마(`db/`: 마이그레이션 V1~V35와 스키마 점검 SQL)와 상세 기획서는 공개하지 않습니다. 대신 시험용 스키마(`core/src/test/schema/`, 마이그레이션 결과를 한 파일로 만든 것)가 있어 저장소만으로도 Core 통합 시험을 돌릴 수 있습니다. 실행용 JAR를 만들려면 비공개 마이그레이션이 필요하고, 아래 기동 절차는 그 환경 기준이며, 검증 결과는 README의 측정값과 실행 화면으로 확인할 수 있습니다.

## 1. 검증한 환경과 그 때문에 생긴 제약

| 항목 | 검증 환경 (2026-12-09) |
|---|---|
| 장비 | RTX Spark N1X PC, 통합 메모리 64GB (CPU·GPU가 같은 메모리를 나눠 씀) |
| OS | Windows 11 Pro **ARM64** + WSL2 Ubuntu 24.04 (Docker Engine은 WSL 안에서 실행) |
| GPU | NVIDIA 드라이버 620.85, CUDA 13.5, NVIDIA Container Toolkit |
| 런타임 | JDK 21, Node.js 22, Python 3.13 (Windows), Docker Compose v2 (WSL) |

이 환경 때문에 생긴 제약과, 다른 환경에서 달라지는 점입니다.

| 제약 | 이유 | 다른 환경에서 |
|---|---|---|
| LLM·DB 컨테이너는 WSL 안의 Docker에서, Core·AI 서비스·Web은 Windows에서 실행 | ARM64 Windows용 Docker Desktop GPU 지원이 없어 WSL Docker로 GPU 컨테이너를 띄움 | Linux에서는 전부 한 OS에서 실행. 아래 3장 |
| 실행 스크립트가 PowerShell(`scripts/local-stack.ps1`) | 검증 PC가 Windows | Linux는 3장의 명령을 차례로 실행 |
| 모델 파일은 Windows Ollama로 받아 sha256 확인 후 반입 | 격리망 런타임은 인터넷이 없어 모델을 직접 받지 않음 | Linux에서는 Ollama를 한 번 설치해 받거나 `EKL_OLLAMA_SOURCE`로 원본 위치 지정 |
| 재정렬 이미지가 CUDA 13 (`llama.cpp:server-cuda13`) | 검증 PC 드라이버가 CUDA 13 | 이미지 digest는 amd64·arm64 공용. 드라이버가 CUDA 13 미만이면 `server-cuda`(CUDA 12) 태그로 바꿈 |
| 동시 처리량 질문당 약 1초 | 생성 서버(Ollama)가 GPU 하나에서 한 번에 1건 | GPU·서버를 늘리면 개선. README "동시 질문 병목 측정과 튜닝" 참고 |

## 2. 필요한 것

| 구성 | 최소 | 권장 |
|---|---|---|
| GPU | NVIDIA, VRAM 12GB (qwen3:8b 약 6GB + bge-m3 약 1.2GB + 재정렬 약 0.6GB + 여유) | VRAM 16GB 이상 |
| 메모리 | 16GB | 32GB 이상 |
| 디스크 | 30GB (모델 약 8GB, 이미지 약 6GB, 빌드 캐시) | |
| 소프트웨어 | Docker Engine + Compose v2, NVIDIA Container Toolkit, JDK 21, Node.js 22, Python 3.12 이상, OpenSSL | |

GPU가 없으면 4장의 "모델 없이 화면만 보기"로 실행할 수 있습니다.

### 비밀값 파일 (저장소에 없음, 직접 만듦)

| 파일 | 내용 | 예시 파일 |
|---|---|---|
| `infra/.env` | DB 관리자·소유자·앱 비밀번호, Core–AI 서명 키, Redis(세션 저장소) 비밀번호 | [`infra/.env.example`](../../infra/.env.example) |
| `web/.env.local` | 로컬 시연 계정 비밀번호 | [`web/.env.local.example`](../../web/.env.local.example) |
| `llm/runtime/.env` | AI 서비스–게이트웨이 서명 키 | `llm/scripts/llm.sh keys`가 생성 |
| 인증서 | 로컬 CA, 게이트웨이·AI 서비스 HTTPS 인증서 | `llm/scripts/llm.sh certs`, `ai-certs`가 생성 |
| Redis 인증서 | 개발용 Redis TLS CA·서버 인증서 (`infra/redis/tls/`) | `infra/redis/certs.sh`가 생성 |
| 앞단 프록시 인증서 | 개발용 nginx TLS CA·서버 인증서 (`infra/proxy/tls/`, CA 개인키는 만든 뒤 지움) | `infra/proxy/certs.sh`가 생성 |

## 3. 설치

### 3.1 Windows 11 (x64 또는 ARM64) + NVIDIA GPU

검증한 방식 그대로입니다. x64 PC도 같은 스크립트로 됩니다.

1. 미리 준비: NVIDIA 드라이버(WSL 지원), WSL2 Ubuntu 24.04(`/etc/wsl.conf`에 `systemd=true`), WSL 안에 Docker Engine, JDK 21, Node.js, Python.
2. 모델 원본 받기 (Windows PowerShell, 한 번):
   ```powershell
   ollama pull qwen3:8b
   ollama pull bge-m3
   ```
   재정렬 모델 `bge-reranker-v2-m3-Q8_0.gguf`는 [gpustack/bge-reranker-v2-m3-GGUF](https://huggingface.co/gpustack/bge-reranker-v2-m3-GGUF)에서 받아 WSL `~/ekl-llm/rerank/`에 둡니다. `llm/models/registry.json`의 sha256과 같아야 합니다.
3. 구성 스크립트 (저장소 루트, 여러 번 실행해도 됨):
   ```powershell
   .\llm\scripts\setup-windows.ps1
   ```
   `.wslconfig` 확인, `infra/.env` 서명 키 생성, WSL 안의 NVIDIA Container Toolkit 설치, 모델 sha256 검증 반입, 인증서·키 생성, LLM 런타임 기동과 GPU 적재 확인까지 합니다. 자세한 단계는 [llm/README.md](../../llm/README.md) 6장.
4. `infra/.env.example`, `web/.env.local.example`을 복사해 비밀번호를 채웁니다.
5. 전체 기동·확인·종료:
   ```powershell
   .\scripts\local-stack.ps1
   .\scripts\local-stack.ps1 -Status
   .\scripts\local-stack.ps1 -Stop
   ```
   접속: `https://localhost:5173` (시연 계정 00101~00105, 비밀번호는 `web/.env.local`)

### 3.2 Linux (Ubuntu 22.04·24.04, x86_64 또는 ARM64) + NVIDIA GPU

Linux에서는 WSL 경계가 없어 더 단순합니다. `local-stack.ps1`이 하는 일을 명령으로 나눠 실행합니다.

1. Docker Engine, [NVIDIA Container Toolkit](https://docs.nvidia.com/datacenter/cloud-native/container-toolkit/latest/install-guide.html), JDK 21, Node.js 22, Python 3.12 이상을 설치하고 `docker run --rm --gpus all ubuntu nvidia-smi`로 GPU가 보이는지 확인합니다.
2. 모델 받기: Linux용 Ollama를 설치해 `ollama pull qwen3:8b`, `ollama pull bge-m3`를 실행하고, 재정렬 GGUF는 3.1의 2번처럼 `~/ekl-llm/rerank/`에 둡니다.
3. LLM 런타임 (저장소 루트):
   ```bash
   export EKL_OLLAMA_SOURCE=$HOME/.ollama/models   # Windows 경로 대신 Linux Ollama 저장소
   bash llm/scripts/llm.sh certs                    # 로컬 CA, 게이트웨이 인증서
   bash llm/scripts/llm.sh ai-certs $HOME/.ekl/certs
   bash llm/scripts/llm.sh keys                     # llm/runtime/.env
   bash llm/scripts/llm.sh import                   # sha256 확인 후 반입
   bash llm/scripts/llm.sh up                       # 기동, 재정렬 모델 확인, 모델 GPU 적재
   bash llm/scripts/llm.sh verify                   # 외부 통신·포트 노출 점검
   ```
4. DB와 세션 저장소 Redis:
   ```bash
   cp infra/.env.example infra/.env   # 값 채우기
   bash infra/redis/certs.sh          # 개발용 Redis TLS 인증서 (한 번)
   set -a; . infra/.env; set +a
   EKL_DB_PORT=55432 docker compose -p ekl-local -f infra/compose.core.yaml up -d --wait
   ```
   세션은 DB가 아니라 Redis에 둡니다. Redis는 TLS로만 받고(`rediss://`), Core는 관리·위험 명령(CONFIG, FLUSHALL, KEYS 등)이 막힌 ACL 사용자 `ekl_core`로 붙습니다. 세션 만료 알림(`notify-keyspace-events Egx`)은 Redis 서버 쪽에서 켭니다(`infra/redis/entrypoint.sh`). 저장은 하지 않으므로 Redis를 다시 띄우면 모두 다시 로그인합니다.
5. AI 서비스 (새 터미널):
   ```bash
   cd ai && python -m venv .venv && . .venv/bin/activate && pip install -r requirements.lock
   export EKL_AI_SIGNING_KEY=$(grep ^EKL_AI_SIGNING_KEY= ../infra/.env | cut -d= -f2-)
   export EKL_AI_GENERATION_MODE=MODEL EKL_AI_GENERATION_QUEUE=8
   export EKL_LLM_GATEWAY_CA=$HOME/.ekl/certs/ca.crt
   export EKL_LLM_GATEWAY_KEY=$(grep ^EKL_GW_KEYS= ../llm/runtime/.env | cut -d= -f2- | cut -d, -f1)
   python -m uvicorn app.main:main --factory --host 127.0.0.1 --port 8001 --no-access-log \
     --ssl-certfile $HOME/.ekl/certs/ai.crt --ssl-keyfile $HOME/.ekl/certs/ai.key
   ```
6. Core (새 터미널):
   ```bash
   set -a; . infra/.env; set +a
   export EKL_DB_URL=jdbc:postgresql://127.0.0.1:55432/ekl EKL_BLOB_ROOT=$HOME/.ekl/blobs
   export EKL_DEMO_ENABLED=true EKL_DEMO_PASSWORD=$(grep ^EKL_LOCAL_DEMO_PASSWORD= web/.env.local | cut -d= -f2-)
   export EKL_AI_ENABLED=true EKL_AI_BASE_URL=https://127.0.0.1:8001 EKL_AI_CA_FILE=$HOME/.ekl/certs/ca.crt
   export SPRING_SSL_BUNDLE_PEM_REDIS_TRUSTSTORE_CERTIFICATE=file:$PWD/infra/redis/tls/ca.crt SPRING_DATA_REDIS_SSL_BUNDLE=redis
   cd core && ./gradlew bootRun
   ```
7. Web (새 터미널): `cd web && npm ci && npm run dev` → `https://localhost:5173`
8. (선택) 다른 PC에서 접속할 때의 앞단 HTTPS 프록시 (nginx, `infra/compose.proxy.yaml`):
   ```bash
   bash infra/proxy/certs.sh                 # 한 번. 다른 이름·주소로 접속하면 EKL_PROXY_SAN="DNS:...,IP:..."
   (cd web && npm run build)                 # 프록시는 web/dist 정적 파일을 준다
   docker compose -p ekl-local -f infra/compose.proxy.yaml up -d --wait
   ```
   `https://localhost:8443`(포트 `EKL_PROXY_PORT`). TLS 1.2 이상만, 평문 HTTP는 열지 않습니다. `EKL_PROXY_ALLOW`(쉼표로 나눈 주소·대역, 기본 이 PC와 10/8·172.16/12·192.168/16) 밖의 주소는 403, 요청 본문은 1MB(파일 올리기 경로만 11MB)를 넘으면 413입니다. `/api/v1/`만 Core(`EKL_PROXY_CORE`, 기본 127.0.0.1:8080)로 넘기고 나머지는 화면 파일입니다. 실제 접속 주소를 보려고 호스트 네트워크를 쓰므로(브리지 포트 공개는 주소가 Docker 게이트웨이로 바뀜) Docker Desktop이 아닌 Linux·WSL Docker에서 씁니다. 브라우저 경고 없이 쓰려면 `infra/proxy/tls/ca.crt`를 신뢰 저장소에 넣습니다.

## 4. 모델 없이 화면만 보기 (GPU 없음)

GPU가 없거나 모델을 받기 어려우면 AI 서비스를 더미 모드로 띄웁니다. 문서 파싱·업무 흐름·권한·검색 검증 화면은 그대로 동작하고,
임베딩·재정렬은 키워드 검색과 규칙 정렬로 후퇴(화면에 품질 저하 표시), 답변은 고정 문장입니다.

- Windows: `local-stack.ps1`은 LLM 런타임을 먼저 띄우므로 쓰지 않고, DB(3.2의 4번을 WSL에서), `ai\run.ps1 -Dummy`, Core(3.2의 6번과 같은 환경 변수로 `core\gradlew.bat bootRun`), Web(`npm run dev`)을 차례로 띄웁니다
- Linux: 3.2의 3번(LLM 런타임)을 건너뛰고, 5번에서 `EKL_AI_GENERATION_MODE=DUMMY`로 실행

## 5. 시험 실행

| 대상 | 명령 | 필요한 것 |
|---|---|---|
| Core 통합 시험 | `cd core && ./gradlew test` | JDK 21, Docker (Testcontainers가 `pgvector/pgvector:0.8.1-pg16`과 `redis:7.4-alpine`을 임시로 띄움). `db/`가 없으면 시험용 스키마로 돌고 스키마 점검 SQL 시험은 건너뜀 (`-PtestSchema`로 강제) |
| AI 서비스 | `cd ai && python -m pytest -q tests` | Python 의존성 (`requirements.lock`) |
| 게이트웨이 | `cd llm/gateway && python -m pytest -q tests` | |
| Web 화면 (모의 API) | `cd web && npx playwright test e2e/web.spec.ts` | Node.js, Playwright Chromium |
| Web 실제 연동 | `EKL_LIVE_URL=https://localhost:5173 EKL_LIVE_PASSWORD=… npm run test:live` | 전체 기동 상태 |
| 동시 질문 부하 | `EKL_LIVE_URL=… EKL_LIVE_PASSWORD=… npx playwright test e2e/load.spec.ts` | 전체 기동 상태 (MODEL) |

JDK를 설치하지 않고 Core 시험을 돌리려면 Gradle 컨테이너를 씁니다(검증 PC에서 쓴 방식).

```bash
docker run --rm --network host -e TESTCONTAINERS_HOST_OVERRIDE=127.0.0.1 \
  -v /var/run/docker.sock:/var/run/docker.sock -v ekl-core-gradle-cache:/home/gradle/.gradle \
  -v "$PWD":/src -w /src/core gradle:8.14.3-jdk21 ./gradlew test --console=plain
```

## 6. 자주 막히는 곳

| 증상 | 확인할 것 |
|---|---|
| `llm.sh up`이 재정렬 모델에서 멈춤 | `~/ekl-llm/rerank/`의 GGUF sha256이 `registry.json`과 같은지 (`llm.sh rerank-check`) |
| 모델이 CPU로 돎 (`ollama ps`에 GPU 0%) | `docker run --rm --gpus all ubuntu nvidia-smi`, Docker `nvidia` 런타임 등록 |
| 재정렬 컨테이너가 바로 종료 | 드라이버 CUDA 버전. 13 미만이면 compose의 이미지를 `server-cuda`로 |
| AI 서비스 401 | Core와 AI 서비스의 `EKL_AI_SIGNING_KEY`가 같은지, 시계 차이(±30초) |
| AI 서비스 → 게이트웨이 502·인증서 오류 | `EKL_LLM_GATEWAY_CA`가 `llm.sh certs`로 만든 `ca.crt`인지, `EKL_LLM_GATEWAY_KEY`가 `llm/runtime/.env`의 첫 키인지 |
| 질문 답변이 "근거 없음"만 나옴 | 운영 관리 > 파이프라인·평가 관문에서 활성 구성이 있는지, 문서 색인이 끝났는지 |
