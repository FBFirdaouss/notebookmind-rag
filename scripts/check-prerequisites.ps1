# NotebookMind - verification de l'environnement local

$ErrorActionPreference = 'Continue'

function Write-Check {
    param([string]$Name, [bool]$Ok, [string]$Detail)
    if ($Ok) {
        Write-Host "[OK]   $Name - $Detail" -ForegroundColor Green
    } else {
        Write-Host "[KO]   $Name - $Detail" -ForegroundColor Red
    }
}

Write-Host "NotebookMind - verification des prerequis" -ForegroundColor Cyan
Write-Host ""

# Java 21 (chemin explicite, la JVM par defaut peut etre plus recente)
$jdk21 = 'C:\Program Files\Java\jdk-21'
$javaOk = Test-Path (Join-Path $jdk21 'bin\java.exe')
Write-Check "Java 21" $javaOk $(if ($javaOk) { "JAVA_HOME=$jdk21" } else { "installez Temurin 21 dans $jdk21" })

# Maven
$mvn = Get-Command mvn -ErrorAction SilentlyContinue
Write-Check "Maven" ([bool]$mvn) $(if ($mvn) { (mvn -v 2>&1 | Select-Object -First 1) } else { "mvn introuvable dans le PATH" })

# Node / npm
$node = Get-Command node -ErrorAction SilentlyContinue
Write-Check "Node.js" ([bool]$node) $(if ($node) { (node -v) } else { "node introuvable" })
$npm = Get-Command npm -ErrorAction SilentlyContinue
Write-Check "npm" ([bool]$npm) $(if ($npm) { (npm -v) } else { "npm introuvable" })

# Python 3.12 via uv (ChromaDB + evaluation RAGAS)
$uv = Get-Command uv -ErrorAction SilentlyContinue
Write-Check "uv" ([bool]$uv) $(if ($uv) { (uv --version) } else { "uv introuvable : https://docs.astral.sh/uv/" })

# MongoDB
$mongoService = Get-Service -Name MongoDB -ErrorAction SilentlyContinue
Write-Check "MongoDB" ([bool]$mongoService -and $mongoService.Status -eq 'Running') $(if ($mongoService) { "service $($mongoService.Status)" } else { "service MongoDB introuvable" })

# Cle Gemini (facultative a l'etape 1, obligatoire des l'etape 5)
Write-Check "GEMINI_API_KEY" ([bool]$env:GEMINI_API_KEY) $(if ($env:GEMINI_API_KEY) { "definie" } else { "non definie (requise pour l'IA)" })

Write-Host ""
Write-Host "Verdict :" -ForegroundColor Cyan
if ($javaOk -and $mvn -and $mongoService -and $mongoService.Status -eq 'Running') {
    Write-Host "Le socle backend peut demarrer." -ForegroundColor Green
} else {
    Write-Host "Corrigez les points [KO] avant de lancer le backend." -ForegroundColor Yellow
}
