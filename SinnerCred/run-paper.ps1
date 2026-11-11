param(
    [string]$PaperUrl = "https://fill-data.papermc.io/v1/objects/4c734aeb4da98845934af1e5481f0df7c80ad3ca50d272319ffe2b0e8a187c8a/paper-26.3-249.jar",
    [string]$PaperJarName = "paper-26.3-249.jar"
)

$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$serverDir = Join-Path $root 'run'
$pluginsDir = Join-Path $serverDir 'plugins'
$paperJarPath = Join-Path $serverDir $PaperJarName
$pluginJarPath = Join-Path $root 'build\libs\SinnerCred-0.1.0.jar'

if (-not (Test-Path $pluginJarPath)) {
    throw "SinnerCred jar not found at $pluginJarPath. Run: gradlew build"
}

New-Item -ItemType Directory -Force -Path $serverDir | Out-Null
New-Item -ItemType Directory -Force -Path $pluginsDir | Out-Null

if (-not (Test-Path $paperJarPath)) {
    if (-not $PaperUrl) {
        Write-Host "No Paper jar was found at $paperJarPath."
        Write-Host "Place a valid Paper server jar there manually, or pass -PaperUrl to auto-download it."
        Write-Host "Example: .\run-paper.ps1 -PaperUrl \"https://example.com/paper.jar\""
        return
    }

    Write-Host "Downloading Paper server jar..."
    Invoke-WebRequest -Uri $PaperUrl -OutFile $paperJarPath
}

Copy-Item -Path $pluginJarPath -Destination $pluginsDir -Force

if (-not (Test-Path (Join-Path $serverDir 'eula.txt'))) {
    'eula=true' | Set-Content -Path (Join-Path $serverDir 'eula.txt') -Encoding ASCII
}

Write-Host "Starting Paper server..."
Write-Host "Plugin installed: $pluginJarPath -> $pluginsDir"
Write-Host "Server directory: $serverDir"

Push-Location $serverDir
try {
    java -jar $paperJarPath --nogui
} finally {
    Pop-Location
}
