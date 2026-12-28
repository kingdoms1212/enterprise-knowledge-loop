# 개발 내역: [S043] 2026-12-07 로컬 전체 실행 스크립트
# 로컬 LLM까지 포함한 전체 개발 환경을 한 번에 띄우고 내린다. 비밀 값은 파일에서 읽어 환경 변수로만 넘긴다.
#   .\scripts\local-stack.ps1           기동: WSL 유지 → LLM 런타임(GPU 확인) → DB → AI 서비스 → Core → Web
#   .\scripts\local-stack.ps1 -Status   상태만
#   .\scripts\local-stack.ps1 -Stop     Core·AI·Web·WSL 유지 프로세스 종료 (DB·LLM 컨테이너와 데이터는 남김)
# 사전 구성은 llm/scripts/setup-windows.ps1 (llm/README.md 6장). 로그는 %LOCALAPPDATA%\ekl\logs.
param([switch]$Stop, [switch]$Status, [int]$DbPort = 55432)
# docker·wsl·gradle은 정상 로그도 stderr로 쓴다. Windows PowerShell 5.1이 이를 오류로 보고 멈추지 않게 한다.
$ErrorActionPreference = "Continue"
$root = (Resolve-Path "$PSScriptRoot\..").Path
$logs = "$env:LOCALAPPDATA\ekl\logs"
New-Item -ItemType Directory -Force $logs | Out-Null
$wslRoot = (wsl -e wslpath -a ($root -replace '\\', '/')).Trim()

function Read-EnvValue([string]$file, [string]$name) {
    $line = Get-Content $file | Where-Object { $_ -like "$name=*" } | Select-Object -First 1
    if (-not $line) { throw "$name is missing in $file" }
    return $line.Substring($name.Length + 1)
}
function Test-Port([int]$port) {
    # Vite는 localhost를 IPv6(::1)로만 열 수 있어 두 주소를 모두 본다
    foreach ($address in "127.0.0.1", "::1") {
        $client = New-Object Net.Sockets.TcpClient([Net.Sockets.AddressFamily]::InterNetwork)
        if ($address -eq "::1") { $client = New-Object Net.Sockets.TcpClient([Net.Sockets.AddressFamily]::InterNetworkV6) }
        try { $client.Connect($address, $port); return $true } catch { } finally { $client.Close() }
    }
    return $false
}
function Wait-Port([int]$port, [string]$name, [int]$seconds, [string]$log) {
    $deadline = (Get-Date).AddSeconds($seconds)
    while (-not (Test-Port $port)) {
        if ((Get-Date) -gt $deadline) { throw "$name did not start on $port. log: $log" }
        Start-Sleep -Seconds 2
    }
    Write-Host "  [ok]   $name 127.0.0.1:$port"
}
function Get-StackProcess {
    Get-CimInstance Win32_Process | Where-Object {
        ($_.Name -eq "python.exe" -and $_.CommandLine -like "*uvicorn app.main:main*") -or
        ($_.Name -eq "java.exe" -and $_.CommandLine -like "*enterprise-knowledge-loop*core*") -or
        ($_.Name -eq "node.exe" -and $_.CommandLine -like "*enterprise-knowledge-loop*web*vite*") -or
        ($_.Name -eq "wsl.exe" -and $_.CommandLine -like "*sleep infinity*")
    }
}
function Show-Status {
    foreach ($p in @(@(5173, "Web"), @(8080, "Core"), @(8001, "AI 서비스"), @(11443, "LLM 게이트웨이"), @($DbPort, "DB"))) {
        $state = if (Test-Port $p[0]) { "[up]  " } else { "[down]" }
        Write-Host "  $state $($p[1]) 127.0.0.1:$($p[0])"
    }
}

if ($Status) { Show-Status; exit 0 }
if ($Stop) {
    Get-StackProcess | ForEach-Object { Stop-Process -Id $_.ProcessId -Force -Confirm:$false -ErrorAction SilentlyContinue }
    Write-Host "Core·AI·Web·WSL 유지 프로세스를 종료했다. DB와 LLM 컨테이너는 WSL이 꺼질 때 함께 멈춘다."
    exit 0
}

Write-Host "`n== 1. WSL 유지 (열린 프로세스가 없으면 WSL이 꺼져 컨테이너도 멈춘다)"
if (-not (Get-StackProcess | Where-Object Name -eq "wsl.exe")) {
    Start-Process wsl.exe -ArgumentList "-e", "sleep", "infinity" -WindowStyle Hidden
}
Write-Host "  [ok]   wsl sleep infinity"

Write-Host "`n== 2. LLM 런타임 (기동, GPU 적재 확인, 보안 점검)"
wsl -e bash "$wslRoot/llm/scripts/setup-wsl.sh" start

Write-Host "`n== 3. DB (점검용 별도 볼륨 ekl-local, 포트 $DbPort)와 세션 저장소 Redis (TLS, 포트 6379)"
wsl -e bash "$wslRoot/infra/redis/certs.sh"
wsl -e bash -lc "cd '$wslRoot' && set -a && . <(tr -d '\r' < infra/.env) && set +a && EKL_DB_PORT=$DbPort docker compose -p ekl-local -f infra/compose.core.yaml up -d --wait 2>&1 | tail -1"
Wait-Port $DbPort "DB" 60 "docker logs ekl-local-db-1"

Write-Host "`n== 4. AI 서비스 (HTTPS, MODEL)"
if (-not (Test-Port 8001)) {
    Start-Process powershell.exe -ArgumentList "-NoProfile", "-File", "$root\ai\run.ps1" -WindowStyle Hidden `
        -RedirectStandardOutput "$logs\ai.out.log" -RedirectStandardError "$logs\ai.err.log"
}
Wait-Port 8001 "AI 서비스" 60 "$logs\ai.err.log"

Write-Host "`n== 5. Core (AI 연결, 시연 조직)"
if (-not (Test-Port 8080)) {
    foreach ($n in "EKL_DB_OWNER_PASSWORD", "EKL_DB_APP_PASSWORD", "EKL_AI_SIGNING_KEY", "EKL_REDIS_PASSWORD") {
        Set-Item "env:$n" (Read-EnvValue "$root\infra\.env" $n)
    }
    $env:EKL_DB_URL = "jdbc:postgresql://127.0.0.1:$DbPort/ekl"
    $env:EKL_BLOB_ROOT = "$env:LOCALAPPDATA\ekl\blobs"
    $env:EKL_DEMO_ENABLED = "true"
    $env:EKL_DEMO_PASSWORD = Read-EnvValue "$root\web\.env.local" "EKL_LOCAL_DEMO_PASSWORD"
    $env:EKL_AI_ENABLED = "true"
    # [S076] VOC 처리 도우미(개발 환경에서만 켠다. 기본값은 꺼짐)
    $env:EKL_ASSISTANT_ENABLED = "true"
    $env:EKL_AI_BASE_URL = "https://127.0.0.1:8001"
    $env:EKL_AI_CA_FILE = "$env:USERPROFILE\.ekl\certs\ca.crt"
    # 세션은 Redis(rediss://127.0.0.1:6379, 사용자 ekl_core)에. 개발용 CA를 신뢰 저장소로 쓴다
    $env:SPRING_SSL_BUNDLE_PEM_REDIS_TRUSTSTORE_CERTIFICATE = "file:$root\infra\redis\tls\ca.crt"
    $env:SPRING_DATA_REDIS_SSL_BUNDLE = "redis"
    $env:JAVA_HOME = (Get-ChildItem -Path "$root\core\.jdk\jdk-*" -Directory | Select-Object -First 1).FullName
    $env:GRADLE_USER_HOME = "$root\core\.jdk\gradle-cache"
    # Gradle 데몬은 이전 환경 변수를 들고 있을 수 있어 --no-daemon으로 띄운다
    Start-Process "$root\core\gradlew.bat" -ArgumentList "bootRun", "--console=plain", "--no-daemon" `
        -WorkingDirectory "$root\core" -WindowStyle Hidden `
        -RedirectStandardOutput "$logs\core.out.log" -RedirectStandardError "$logs\core.err.log"
}
Wait-Port 8080 "Core" 300 "$logs\core.out.log"

Write-Host "`n== 6. Web (Vite 개발 서버)"
if (-not (Test-Port 5173)) {
    Start-Process cmd.exe -ArgumentList "/c", "npm run dev" -WorkingDirectory "$root\web" -WindowStyle Hidden `
        -RedirectStandardOutput "$logs\web.out.log" -RedirectStandardError "$logs\web.err.log"
}
Wait-Port 5173 "Web" 60 "$logs\web.out.log"

Write-Host "`n접속: https://localhost:5173  (시연 계정 00101~00105, 비밀번호는 web/.env.local)"
Write-Host "첫 질의는 모델을 GPU에 올리느라 20초 정도 걸릴 수 있다."
