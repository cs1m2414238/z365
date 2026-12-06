$ErrorActionPreference = 'Stop'
$workspace = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $workspace

# 1. Start PostgreSQL if not listening
$pgListening = (cmd.exe /c "netstat -ano | findstr LISTENING | findstr 5433")
if (-not $pgListening) {
    Write-Host "Starting PostgreSQL cluster on 127.0.0.1:5433..."
    & "C:\Program Files\PostgreSQL\18\bin\pg_ctl.exe" -D "$workspace\.tools\postgres-data" -l "$workspace\.tools\local-logs\postgres-5433.log" -o "-p 5433 -h 127.0.0.1" start
    Start-Sleep -Seconds 2
} else {
    Write-Host "PostgreSQL is already listening on port 5433."
}

# 2. Start Spring Boot Core API
$apiJar = "$workspace\apps\core-api\target\core-api-0.0.1-SNAPSHOT.jar"
Write-Host "Starting Core API on port 8082 with Java 25..."
$apiProcess = Start-Process -FilePath "F:\Software\jdk-25\bin\java.exe" -ArgumentList @('-jar', "`"$apiJar`"", '--server.address=127.0.0.1') -WorkingDirectory "$workspace\apps\core-api" -PassThru -RedirectStandardOutput "$workspace\.tools\local-logs\api-live.log" -RedirectStandardError "$workspace\.tools\local-logs\api-live.err.log"

Write-Host "Waiting for Core API to become ready..."
$apiReady = $false
for ($i = 0; $i -lt 90; $i++) {
    try {
        $res = Invoke-WebRequest -Uri 'http://127.0.0.1:8082/api/v1/auth/csrf' -UseBasicParsing -TimeoutSec 1
        if ($res.StatusCode -eq 200) {
            $apiReady = $true
            break
        }
    } catch {}
    Start-Sleep -Milliseconds 500
}

if ($apiReady) {
    Write-Host "Core API is READY on http://127.0.0.1:8082"
} else {
    Write-Host "Core API did not answer on /api/v1/auth/csrf yet, starting Vite anyway..."
}

# 3. Run Vite in foreground so the daemon stays alive
$env:PATH = "$workspace\.tools\node-v26.13.0-win-x64;$env:PATH"
$env:BACKEND_PROXY_URL = "http://127.0.0.1:8082"
Set-Location -LiteralPath "$workspace\apps\web"
Write-Host "Starting Vite frontend on http://127.0.0.1:5173..."
& "$workspace\.tools\node-v26.13.0-win-x64\node.exe" "$workspace\node_modules\vite\bin\vite.js" --host 127.0.0.1 --port 5173 --strictPort

