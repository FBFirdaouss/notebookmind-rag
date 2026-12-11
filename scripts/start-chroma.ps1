# NotebookMind - demarrage de ChromaDB en local
# ChromaDB est installe dans un venv dedie (Python 3.12 manage par uv).

$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$venv = Join-Path $root '.venv-chroma'
$chromaExe = Join-Path $venv 'Scripts\chroma.exe'
$dataPath = Join-Path $root 'backend\data\chroma'

if (-not (Get-Command uv -ErrorAction SilentlyContinue)) {
    Write-Error "uv est requis pour creer l'environnement Python 3.12 : https://docs.astral.sh/uv/"
    exit 1
}

if (-not (Test-Path $chromaExe)) {
    Write-Host "Creation du venv ChromaDB (Python 3.12)..." -ForegroundColor Cyan
    uv venv --python 3.12 $venv
    Write-Host "Installation de chromadb==1.5.9..." -ForegroundColor Cyan
    & (Join-Path $venv 'Scripts\python.exe') -m pip install --quiet 'chromadb==1.5.9'
}

New-Item -ItemType Directory -Force -Path $dataPath | Out-Null

Write-Host "ChromaDB : http://127.0.0.1:8000 (donnees : $dataPath)" -ForegroundColor Cyan
& $chromaExe run --host 127.0.0.1 --port 8000 --path $dataPath
