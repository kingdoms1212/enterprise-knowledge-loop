#!/usr/bin/env bash
# 개발 내역: [S041] 2026-12-02 로컬 LLM 구성 재현 스크립트
# 로컬 LLM 런타임을 새 장비(WSL2 Ubuntu + Docker)에 처음부터 구성한다. 여러 번 실행해도 된다(있는 것은 건너뜀).
#   bash llm/scripts/setup-wsl.sh          점검 → Toolkit → 모델 반입 → 인증서·키 → 기동 → 보안 점검
#   bash llm/scripts/setup-wsl.sh check    점검만 (단계별: toolkit | models | secrets | start)
# 먼저 Windows에서 llm/scripts/setup-windows.ps1을 실행해 .wslconfig와 모델 원본을 준비한다.
# 시스템을 바꾸는 단계(Toolkit 설치, Docker 설정)는 sudo가 필요하다. 비밀 값은 출력하지 않는다.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
LLM="$(dirname "$HERE")"
HOME_DIR="${EKL_LLM_HOME:-$HOME/ekl-llm}"
WIN_USER="$(cmd.exe /c 'echo %USERNAME%' 2>/dev/null | tr -d '\r')"
ok()   { printf '  [ok]   %s\n' "$1"; }
todo() { printf '  [todo] %s\n' "$1"; }
fail() { printf '  [fail] %s\n' "$1"; exit 1; }
step() { printf '\n== %s\n' "$1"; }

check() {
  step "1. 사전 점검"
  grep -qi microsoft /proc/version && ok "WSL2" || fail "WSL2 안에서 실행해야 한다"
  [ "$(ps -p 1 -o comm=)" = systemd ] && ok "systemd" || fail "/etc/wsl.conf에 [boot] systemd=true 후 wsl --shutdown"
  command -v docker >/dev/null && docker info >/dev/null 2>&1 && ok "Docker" || fail "Docker Engine 설치·기동 필요"
  [ -e /dev/dxg ] && ok "/dev/dxg (Windows GPU 통로)" || fail "Windows NVIDIA 드라이버(WSL 지원) 필요"
  nvidia-smi -L >/dev/null 2>&1 && ok "$(nvidia-smi -L | head -1 | cut -d'(' -f1)" || fail "nvidia-smi 실패"
  local mem; mem=$(awk '/MemTotal/ {printf "%d", $2/1024/1024}' /proc/meminfo)
  [ "$mem" -ge 20 ] && ok "WSL 메모리 ${mem}GB" || todo "WSL 메모리 ${mem}GB, 24GB 권장 (setup-windows.ps1)"
  command -v nvidia-ctk >/dev/null && ok "NVIDIA Container Toolkit $(nvidia-ctk --version | head -1 | awk '{print $NF}')" \
    || todo "NVIDIA Container Toolkit 없음"
  docker info --format '{{json .Runtimes}}' | grep -q nvidia && ok "Docker nvidia 런타임" || todo "Docker nvidia 런타임 없음"
}

toolkit() {
  step "2. NVIDIA Container Toolkit (컨테이너가 /dev/dxg와 WSL CUDA 라이브러리를 쓰게 한다)"
  if ! command -v nvidia-ctk >/dev/null; then
    curl -fsSL https://nvidia.github.io/libnvidia-container/gpgkey \
      | sudo gpg --batch --yes --dearmor -o /usr/share/keyrings/nvidia-container-toolkit-keyring.gpg
    curl -fsSL https://nvidia.github.io/libnvidia-container/stable/deb/nvidia-container-toolkit.list \
      | sed 's#deb https://#deb [signed-by=/usr/share/keyrings/nvidia-container-toolkit-keyring.gpg] https://#g' \
      | sudo tee /etc/apt/sources.list.d/nvidia-container-toolkit.list >/dev/null
    sudo apt-get update -qq
    sudo apt-get install -y -qq nvidia-container-toolkit
  fi
  ok "nvidia-ctk $(nvidia-ctk --version | head -1 | awk '{print $NF}')"
  if ! docker info --format '{{json .Runtimes}}' | grep -q nvidia; then
    sudo nvidia-ctk runtime configure --runtime=docker
    sudo systemctl restart docker
  fi
  ok "Docker nvidia 런타임"
  docker run --rm --gpus all ubuntu:24.04 ls /dev/dxg >/dev/null 2>&1 && ok "컨테이너에서 GPU 장치 보임" \
    || todo "컨테이너 GPU 점검 실패 (ubuntu:24.04 이미지를 받을 수 없으면 건너뛰어도 된다)"
}

models() {
  step "3. 모델 반입 (registry.json sha256 검증, 새로 받지 않음)"
  local source="${EKL_OLLAMA_SOURCE:-/mnt/c/Users/$WIN_USER/.ollama/models}"
  if [ -d "$HOME_DIR/models/blobs" ] && [ -n "$(ls -A "$HOME_DIR/models/blobs")" ]; then
    ok "이미 반입됨: $HOME_DIR/models (다시 하려면 bash llm.sh import)"
  else
    [ -d "$source/blobs" ] || fail "모델 원본 없음: $source (Windows에서 ollama pull qwen3:8b, bge-m3 후 다시 실행)"
    bash "$HERE/llm.sh" import
  fi
}

secrets() {
  step "4. 인증서·서명 키"
  [ -f "$HOME_DIR/ca/ca.key" ] && ok "로컬 CA·게이트웨이 인증서 있음" || bash "$HERE/llm.sh" certs
  [ -f "/mnt/c/Users/$WIN_USER/.ekl/certs/ai.crt" ] && ok "AI 서비스 인증서 있음 (Windows ~/.ekl/certs)" \
    || bash "$HERE/llm.sh" ai-certs
  [ -f "$LLM/runtime/.env" ] && ok "게이트웨이 서명 키 있음 (llm/runtime/.env)" || bash "$HERE/llm.sh" keys
}

start() {
  step "5. 기동과 점검"
  bash "$HERE/llm.sh" up
  # 컨테이너를 새로 만든 직후 CUDA 초기화가 실패해 CPU로 도는 경우가 있었다. 한 번 적재해 보고 GPU가 아니면 재시작한다.
  for attempt in 1 2; do
    docker exec ekl-llm-ollama-1 ollama run qwen3:8b --think=false "ok" >/dev/null 2>&1 || true
    if docker exec ekl-llm-ollama-1 ollama ps | grep -q "100% GPU"; then ok "qwen3:8b 100% GPU"; break; fi
    [ "$attempt" = 2 ] && todo "GPU 적재 실패: docker logs ekl-llm-ollama-1 확인" && break
    docker restart ekl-llm-ollama-1 >/dev/null; sleep 8
  done
  python3 "$HERE/verify_offline.py"
}

case "${1:-all}" in
  check|toolkit|models|secrets|start) "$1";;
  all) check; toolkit; models; secrets; start
       printf '\n다음: Windows에서 ai\\run.ps1 (AI 서비스), Core는 EKL_AI_* 설정 후 실행 (ai/README.md)\n';;
  *) sed -n '3,7p' "$0"; exit 1;;
esac
