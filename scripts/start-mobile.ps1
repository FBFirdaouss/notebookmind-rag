# NotebookMind - demarrage de l'application mobile (Expo)
# Prerequis : Node.js 20+ et le backend sur http://localhost:8080.

$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$mobile = Join-Path $root 'mobile'

if (-not (Get-Command node -ErrorAction SilentlyContinue)) {
    Write-Error "Node.js est requis : https://nodejs.org/"
    exit 1
}
if (-not (Get-Command npm -ErrorAction SilentlyContinue)) {
    Write-Error "npm est requis avec Node.js."
    exit 1
}

if (-not (Test-Path (Join-Path $mobile 'node_modules'))) {
    Write-Host "Installation des dependances npm..." -ForegroundColor Cyan
    Push-Location $mobile
    try {
        npm install
    } finally {
        Pop-Location
    }
}

# Emulateur Android : reach 10.0.2.2:8080 par defaut (voir mobile/src/config.js).
# Appareil physique : definir EXPO_PUBLIC_API_BASE_URL=http://<IP-LAN>:8080 avant le lancement,
# ou copier mobile/.env.example vers mobile/.env.local.
if ($env:EXPO_PUBLIC_API_BASE_URL) {
    Write-Host "API : $env:EXPO_PUBLIC_API_BASE_URL" -ForegroundColor DarkGray
} else {
    Write-Host "API : defaut plateforme (Android emulateur 10.0.2.2:8080, sinon localhost:8080)" -ForegroundColor DarkGray
}

try {
    $health = Invoke-RestMethod -Uri 'http://localhost:8080/actuator/health' -TimeoutSec 2
    Write-Host "Backend : $($health.status)" -ForegroundColor Green
} catch {
    Write-Warning "Backend non joignable sur http://localhost:8080. Lancez scripts/start-backend.ps1 dans un autre terminal."
}

Write-Host "Expo : scannez le QR code avec Expo Go, ou appuyez sur a (Android) / i (iOS)." -ForegroundColor Cyan

Push-Location $mobile
try {
    npx expo start
} finally {
    Pop-Location
}
