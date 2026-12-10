# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S040] 2026-12-02 AI 서비스 MODEL 생성과 Core–AI 서명 연동
# AI 서비스를 HTTPS(127.0.0.1:8001)로 띄운다. 비밀 값은 파일에서 읽어 환경 변수로만 넘기고 출력하지 않는다.
#   .\run.ps1            MODEL 모드 (게이트웨이 https://127.0.0.1:11443 필요, llm.sh up)
#   .\run.ps1 -Dummy     DUMMY 모드
param([switch]$Dummy, [string]$CertDir = "$env:USERPROFILE\.ekl\certs")
$ErrorActionPreference = "Stop"
$root = Split-Path $PSScriptRoot -Parent

function Read-EnvValue([string]$file, [string]$name) {
    $line = Get-Content $file | Where-Object { $_ -like "$name=*" } | Select-Object -First 1
    if (-not $line) { throw "$name is missing in $file" }
    return $line.Substring($name.Length + 1)
}

foreach ($file in "ca.crt", "ai.crt", "ai.key") {
    if (-not (Test-Path "$CertDir\$file")) { throw "$CertDir\$file is missing (wsl: llm/scripts/llm.sh ai-certs)" }
}
$env:EKL_AI_SIGNING_KEY = Read-EnvValue "$root\infra\.env" "EKL_AI_SIGNING_KEY"
if ($Dummy) {
    $env:EKL_AI_GENERATION_MODE = "DUMMY"
} else {
    $env:EKL_AI_GENERATION_MODE = "MODEL"
    # [S059] 2026-12-09 생성 대기 4 → 8 (게이트웨이와 같은 값, 동시 생성은 1건)
    $env:EKL_AI_GENERATION_QUEUE = "8"
    $env:EKL_LLM_GATEWAY_CA = "$CertDir\ca.crt"
    # 게이트웨이 키 목록의 첫 키(key_id=base64)를 쓴다
    $env:EKL_LLM_GATEWAY_KEY = (Read-EnvValue "$root\llm\runtime\.env" "EKL_GW_KEYS").Split(",")[0]
}
# [S063] 2026-12-10 kiwipiepy has no Windows ARM64 build: run Kiwi in a helper on x64 Python (Anaconda)
$kiwiPython = "$env:USERPROFILE\anaconda3\python.exe"
if (-not $env:EKL_KIWI_PYTHON -and (Test-Path $kiwiPython)) { $env:EKL_KIWI_PYTHON = $kiwiPython }
$env:PYTHONPATH = "$PSScriptRoot\.venv\deps;$PSScriptRoot"
Set-Location $PSScriptRoot
# uvicorn은 로그를 stderr로 쓴다. Windows PowerShell 5.1이 이를 오류로 보고 멈추지 않게 한다.
$ErrorActionPreference = "Continue"
python -m uvicorn app.main:main --factory --host 127.0.0.1 --port 8001 --no-access-log --no-server-header `
    --ssl-certfile "$CertDir\ai.crt" --ssl-keyfile "$CertDir\ai.key"
