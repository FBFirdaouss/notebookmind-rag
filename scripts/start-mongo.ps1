# NotebookMind - demarrage de MongoDB

$ErrorActionPreference = 'Stop'

$service = Get-Service -Name MongoDB -ErrorAction SilentlyContinue
if (-not $service) {
    Write-Error "Le service MongoDB n'est pas installe. Installez MongoDB Community (9.x) puis relancez ce script."
    exit 1
}

if ($service.Status -eq 'Running') {
    Write-Host "[OK] MongoDB est deja demarre." -ForegroundColor Green
    exit 0
}

Write-Host "Demarrage du service MongoDB..." -ForegroundColor Cyan
try {
    Start-Service -Name MongoDB
} catch {
    Write-Error "Impossible de demarrer le service. Ouvrez un terminal administrateur puis executez : Start-Service MongoDB"
    exit 1
}

$service.WaitForStatus('Running', [TimeSpan]::FromSeconds(30))
Write-Host "[OK] MongoDB demarre." -ForegroundColor Green
