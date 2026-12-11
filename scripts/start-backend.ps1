# NotebookMind - demarrage du backend Spring Boot

$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$jdk21 = 'C:\Program Files\Java\jdk-21'

# Charge .env (non versionne) dans l'environnement du processus courant.
$envFile = Join-Path $root '.env'
if (Test-Path $envFile) {
    Get-Content $envFile | ForEach-Object {
        if ($_ -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)\s*$') {
            [Environment]::SetEnvironmentVariable($matches[1], $matches[2].Trim(), 'Process')
        }
    }
    Write-Host "Variables chargees depuis .env" -ForegroundColor DarkGray
}

if (Test-Path (Join-Path $jdk21 'bin\java.exe')) {
    $env:JAVA_HOME = $jdk21
    $env:Path = "$jdk21\bin;$env:Path"
    Write-Host "JAVA_HOME=$jdk21" -ForegroundColor DarkGray
} else {
    Write-Warning "JDK 21 introuvable dans $jdk21. Maven utilisera la JVM par defaut."
}

if (-not $env:GEMINI_API_KEY) {
    Write-Warning "GEMINI_API_KEY n'est pas definie : les appels IA echoueront a l'etape 5."
}
if (-not $env:JWT_SECRET) {
    Write-Warning "JWT_SECRET n'est pas definie : l'authentification sera bloquee a l'etape 2."
}

Push-Location (Join-Path $root 'backend')
try {
    mvn -B -ntp spring-boot:run
} finally {
    Pop-Location
}
