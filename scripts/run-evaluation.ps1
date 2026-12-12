# NotebookMind - evaluation RAGAS
# Cree le venv Python 3.12 (uv), installe les dependances et lance le harness.
# Arguments transmis tels quels : par exemple --modes RAG --limit 2 --skip-ragas

$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$venvPython = Join-Path $root '.venv-eval\Scripts\python.exe'
$evalDir = Join-Path $root 'evaluation'

if (-not (Get-Command uv -ErrorAction SilentlyContinue)) {
    Write-Error "uv est requis : https://docs.astral.sh/uv/"
    exit 1
}

# Charge .env (non versionne) comme les autres scripts de demarrage.
$envFile = Join-Path $root '.env'
if (Test-Path $envFile) {
    Get-Content $envFile | ForEach-Object {
        if ($_ -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)\s*$') {
            [Environment]::SetEnvironmentVariable($matches[1], $matches[2].Trim(), 'Process')
        }
    }
    Write-Host "Variables chargees depuis .env" -ForegroundColor DarkGray
}

if (-not (Test-Path $venvPython)) {
    Write-Host "Creation du venv d'evaluation (Python 3.12)..." -ForegroundColor Cyan
    uv venv --python 3.12 (Join-Path $root '.venv-eval')
    Write-Host "Installation des dependances d'evaluation..." -ForegroundColor Cyan
    uv pip install --python $venvPython -r (Join-Path $evalDir 'requirements.txt')
}

try {
    $health = Invoke-RestMethod -Uri 'http://localhost:8080/actuator/health' -TimeoutSec 2
    Write-Host "Backend : $($health.status)" -ForegroundColor Green
} catch {
    Write-Warning "Backend non joignable sur http://localhost:8080. Demarrez MongoDB, ChromaDB puis le backend."
}

Push-Location $root
try {
    & $venvPython (Join-Path $evalDir 'run_eval.py') @args
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
