# 로컬 LLM 런타임

생성·임베딩 모델을 외부 반출 없이 실행하는 구성이다. 보안 기준은 [LLM 보안 전략](../docs/local-llm/llm-security-strategy.md), 전체 구성은 [로컬 LLM 아키텍처](../docs/local-llm/local-llm-architecture.pdf)를 따른다.

## 1. 구축 검토 결과 (2026-12-02)

### 1.1 장비·환경 실측

| 항목 | 결과 |
|---|---|
| GPU | NVIDIA RTX Spark N1X, 통합 메모리 61,440MiB 표시, 드라이버 621.47 |
| WSL GPU | WSL2 Ubuntu 24.04(aarch64) 안에서 `nvidia-smi` 정상, `/usr/lib/wsl/lib/libcuda.so` 있음 |
| Docker(WSL) | 29.1.3, 런타임은 `runc`만 있음. **NVIDIA Container Toolkit 미설치**라 지금은 컨테이너에서 GPU를 못 씀 |
| WSL 메모리 | `.wslconfig` `memory=12GB`(다른 프로젝트 스택 7~8GB 기준으로 잡은 값), `networkingMode=mirrored` |
| 디스크(WSL) | 1007G 중 903G 여유 |
| Windows Ollama | 0.40.19 설치·실행 중(`ollama app`). 모델 `qwen3:8b`(5.2GB), `bge-m3`(1.2GB)가 이미 받아져 있음 |

### 1.2 결정

| 항목 | 결정 | 이유 |
|---|---|---|
| Ollama 위치 | **WSL Docker GPU 컨테이너** | 포트 비공개 격리 네트워크에 둘 수 있다. Windows Ollama는 같은 PC 프로세스가 11434를 직접 부를 수 있어 격리가 안 된다(보안 전략 5장) |
| Ollama 이미지 | `ollama/ollama` 버전 고정(Windows와 같은 0.40.19 우선, 태그 확인 후 digest 고정) | 잠금·재현성 |
| 검증 게이트웨이 | Python(FastAPI + httpx), 자체 TLS 종단 | Caddy 기본 기능으로는 HMAC 검증이 안 된다. 별도 프록시 없이 게이트웨이가 TLS까지 맡아 구성 요소를 줄인다 |
| 모델 반입 | Windows에 이미 받은 `qwen3:8b`, `bge-m3` blob을 복사해 반입하고 sha256으로 검증 | 새 다운로드 없이 checksum(파일 이름 = sha256)으로 무결성 확인 가능 |
| TLS 인증서 | WSL의 openssl로 로컬 CA와 게이트웨이 인증서 생성 | 추가 설치 없음. 운영은 사내 CA |
| Reranker | AI 서비스 안에서 ONNX Runtime으로 실행하는 방향을 우선 검토(연동 단계에서 확정) | Ollama는 rerank API가 없다. 프로세스 안 실행이면 통신 구간이 늘지 않는다 |
| Windows Ollama | 컨테이너 구성이 동작하면 종료하고 자동 시작을 끈다 | 격리를 우회하는 두 번째 Ollama가 남지 않게 |

### 1.3 사람 확인을 받은 작업 (2026-12-02 승인·완료)

1. WSL에 NVIDIA Container Toolkit 설치(apt, NVIDIA 공식 저장소) → `nvidia-ctk runtime configure --runtime=docker` → Docker 재시작
2. `.wslconfig` 메모리 `12GB → 24GB` → `wsl --shutdown`으로 재시작(실행 중인 WSL 컨테이너가 멈춤)
3. 이미지 받기: `ollama/ollama`(약 3~4GB), `python:3.12-slim`(게이트웨이용)과 그 안의 pip 패키지(fastapi, uvicorn, httpx)
4. Windows Ollama 종료와 자동 시작 해제(컨테이너 구성 확인 뒤)

## 2. 구성

```
AI 서비스 ──HTTPS + HMAC──▶ gateway (127.0.0.1:11443) ──ekl-llm-internal──▶ ollama (포트 비공개)
```

| 폴더 | 내용 |
|---|---|
| `runtime/` | compose. `ollama`는 `internal: true` 네트워크에만, `gateway`만 127.0.0.1:11443 공개 |
| `gateway/` | 검증 게이트웨이(서명·시각·nonce·허용 모델·허용 경로·크기·동시 처리) |
| `models/registry.json` | 승인 모델 목록과 checksum |
| `scripts/` | `llm.sh`(certs·keys·import·up·down·verify), `import_models.py`(sha256 검증 반입), `verify_offline.py`(보안 점검) |

## 3. 실행 절차 (WSL)

```sh
cd llm/scripts
bash llm.sh import   # Windows Ollama에 받아 둔 모델을 sha256 검증 후 ~/ekl-llm/models로 반입, manifest 변환 1회
bash llm.sh certs    # ~/ekl-llm/ca(CA 개인키, 마운트 안 함), ~/ekl-llm/certs(게이트웨이용)
bash llm.sh keys     # runtime/.env에 서명 키 생성 (git 제외, 값 출력 안 함)
bash llm.sh up       # ollama + gateway 시작
bash llm.sh verify   # verify_offline 보안 점검 17항목
python3 smoke.py     # GPU 적재·속도 측정
```

## 4. 단독 테스트 결과 (2026-12-02)

| 항목 | 결과 |
|---|---|
| 설치 | NVIDIA Container Toolkit 1.20.2(arm64), Docker 런타임에 `nvidia` 추가. WSL 메모리 12GB → 24GB |
| 이미지 | `ollama/ollama:0.40.19@sha256:7e8c7ba3…`(arm64), `python:3.12-slim@sha256:5b5fe805…`(arm64) |
| 모델 반입 | `qwen3:8b`, `bge-m3:latest` 전 파일 sha256 일치. 새 다운로드 없음 |
| GPU 적재 | `ollama ps` 기준 두 모델 모두 `100% GPU`, context 8192 (CUDA v13 경로, compute 12.1) |
| 생성 속도 | qwen3:8b, `think: false`, 입력 42토큰: 출력 약 49~53 tokens/s, 적재된 상태 응답 1.7초(출력 86토큰) |
| 임베딩 | bge-m3 32문장 1.1초, 1024차원 |
| 보안 점검 | `verify_offline` 17/17 통과 (11434 직접 연결 불가, 서명 없음·틀림·변조·만료 401, nonce 재전송 409, 허용 밖 모델·관리 API 403, 격리 네트워크 외부 연결 실패, Ollama 포트 비공개, 응답 서명 일치) |
| 게이트웨이 단위 시험 | 28개 통과 |
| Windows Ollama | 종료, 시작 프로그램 바로가기는 `backup/ollama-startup/`으로 이동 |

### 구축 중 확인한 점

- Ollama 0.40은 모델을 처음 읽을 때 `manifests-v2`·`metadata`를 만든다. 운영 마운트가 읽기 전용이라 `llm.sh import`가 네트워크 없는 1회용 컨테이너에서 변환을 끝내 둔다.
- Ollama 기본 context가 메모리 기준 262144로 잡혀 KV 캐시가 커진다. `OLLAMA_CONTEXT_LENGTH=8192`로 고정하고 게이트웨이 상한과 맞췄다.
- cuda_v12 경로는 이 GPU(compute 12.1)를 건너뛰고 cuda_v13 경로로 잡힌다(로그상 정상).
- 게이트웨이 이미지 의존성에 `opentelemetry-api`가 필요하다(fastapi 0.165).
- qwen3는 기본으로 생각 과정(think)을 출력한다. RAG 호출은 `think: false`로 보낸다(연동 단계에서 AI 서비스에 반영).
