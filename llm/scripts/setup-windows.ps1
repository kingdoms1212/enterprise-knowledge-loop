# 개발 내역: [S041] 2026-12-02 로컬 LLM 구성 재현 스크립트
# 로컬 LLM 구성의 Windows 쪽 준비. 여러 번 실행해도 된다(있는 것은 건너뜀). 비밀 값은 출력하지 않는다.
#   .\llm\scripts\setup-windows.ps1            점검·준비 후 WSL 구성(setup-wsl.sh)까지 실행
#   .\llm\scripts\setup-windows.ps1 -CheckOnly 점검만
param([switch]$CheckOnly)
$ErrorActionPreference = "Stop"
$root = (Resolve-Path "$PSScriptRoot\..\..").Path
function Write-Ok([string]$m) { Write-Host "  [ok]   $m" }
function Write-Todo([string]$m) { Write-Host "  [todo] $m" -ForegroundColor Yellow }

Write-Host "`n== 1. WSL 설정 (.wslconfig)"
$wslconfig = "$env:USERPROFILE\.wslconfig"
$text = if (Test-Path $wslconfig) { Get-Content $wslconfig -Raw } else { "" }
$memory = if ($text -match '(?m)^\s*memory\s*=\s*(\d+)GB') { [int]$Matches[1] } else { 0 }
$mirrored = $text -match '(?m)^\s*networkingMode\s*=\s*mirrored'
if ($memory -ge 24 -and $mirrored) {
    Write-Ok "memory=${memory}GB, networkingMode=mirrored"
} elseif ($CheckOnly) {
    Write-Todo "memory 24GB 이상과 networkingMode=mirrored 필요 (현재 memory=${memory}GB, mirrored=$mirrored)"
} else {
    if (Test-Path $wslconfig) { Copy-Item $wslconfig "$wslconfig.bak-$(Get-Date -Format yyyyMMddHHmmss)" }
    if ($text -notmatch '(?m)^\[wsl2\]') { $text = "[wsl2]`r`n" + $text }
    if ($memory -lt 24) {
        if ($memory -gt 0) { $text = $text -replace '(?m)^\s*memory\s*=.*$', 'memory=24GB' }
        else { $text = $text -replace '(?m)^\[wsl2\]\s*$', "[wsl2]`r`n# EKL 로컬 LLM 모델 적재 여유`r`nmemory=24GB" }
    }
    if (-not $mirrored) {
        $text = $text -replace '(?m)^\[wsl2\]\s*$', "[wsl2]`r`n# Windows와 WSL이 localhost를 공유 (외부에는 열리지 않음)`r`nnetworkingMode=mirrored"
    }
    Set-Content -Path $wslconfig -Value $text -Encoding UTF8
    Write-Todo ".wslconfig를 고쳤다 (백업 .wslconfig.bak-*). wsl --shutdown 후 이 스크립트를 다시 실행"
    exit 0
}

Write-Host "`n== 2. 모델 원본 (Windows Ollama 저장소)"
$store = "$env:USERPROFILE\.ollama\models\manifests\registry.ollama.ai\library"
$missing = @()
foreach ($m in @(@("qwen3", "8b"), @("bge-m3", "latest"))) {
    if (Test-Path "$store\$($m[0])\$($m[1])") { Write-Ok "$($m[0]):$($m[1])" } else { $missing += "$($m[0]):$($m[1])" }
}
if ($missing) {
    Write-Todo "없음: $($missing -join ', '). Windows Ollama로 받은 뒤 다시 실행: ollama pull qwen3:8b; ollama pull bge-m3"
    Write-Todo "반입할 때 llm/models/registry.json의 sha256과 맞지 않으면 멈춘다 (다른 버전이면 registry 갱신 필요)"
    if (-not $CheckOnly) { exit 1 }
}
$ollama = Get-Process -Name "ollama*" -ErrorAction SilentlyContinue
if ($ollama) { Write-Todo "Windows Ollama가 실행 중이다. 이 프로젝트는 쓰지 않으니 모델을 받은 뒤 종료해도 된다" }
else { Write-Ok "Windows Ollama 꺼짐 (런타임은 WSL 컨테이너)" }

Write-Host "`n== 3. Core-AI 서명 키 (infra/.env, git 제외)"
$envFile = "$root\infra\.env"
if ((Test-Path $envFile) -and (Select-String -Path $envFile -Pattern '^EKL_AI_SIGNING_KEY=' -Quiet)) {
    Write-Ok "EKL_AI_SIGNING_KEY 있음"
} elseif ($CheckOnly) {
    Write-Todo "EKL_AI_SIGNING_KEY 없음"
} else {
    $bytes = New-Object byte[] 32
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    Add-Content -Path $envFile -Value ("EKL_AI_SIGNING_KEY=core-$(Get-Date -Format yyyyMM)=" + [Convert]::ToBase64String($bytes)) -Encoding ASCII
    Write-Ok "EKL_AI_SIGNING_KEY 생성 (값은 출력하지 않음)"
}

Write-Host "`n== 4. WSL 구성 (setup-wsl.sh)"
$wslRoot = (wsl -e wslpath -a ($root -replace '\\', '/')).Trim()
$mode = if ($CheckOnly) { "check" } else { "all" }
wsl -e bash "$wslRoot/llm/scripts/setup-wsl.sh" $mode
