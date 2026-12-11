# NotebookMind - demarrage du frontend Web (React + Vite)
# Prerequis : Node.js 20+ et le backend sur http://localhost:8080.

$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$web = Join-Path $root 'web'

if (-not (Get-Command node -ErrorAction SilentlyContinue)) {
    Write-Error "Node.js est requis : https://nodejs.org/"
    exit 1
}
if (-not (Get-Command npm -ErrorAction SilentlyContinue)) {
    Write-Error "npm est requis avec Node.js."
    exit 1
}

if (-not (Test-Path (Join-Path $web 'node_modules'))) {
    Write-Host "Installation des dependances npm..." -ForegroundColor Cyan
    Push-Location $web
    try {
        npm install
    } finally {
        Pop-Location
    }
}

$proxyTarget = if ($env:VITE_PROXY_TARGET) { $env:VITE_PROXY_TARGET } else { 'http://localhost:8080' }
Write-Host "Interface : http://localhost:5173" -ForegroundColor Cyan
Write-Host "API proxyfiée : $proxyTarget" -ForegroundColor DarkGray

try {
    $health = Invoke-RestMethod -Uri "$proxyTarget/actuator/health" -TimeoutSec 2
    Write-Host "Backend : $($health.status)" -ForegroundColor Green
} catch {
    Write-Warning "Backend non joignable sur $proxyTarget. Lancez scripts/start-backend.ps1 dans un autre terminal."
}

Push-Location $web
try {
    npm run dev
} finally {
    Pop-Location
}
