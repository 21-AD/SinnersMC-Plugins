$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'check.ps1')
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

function Assert-Throws {
    param([scriptblock]$Action, [string]$Expected)
    try {
        & $Action
    } catch {
        if ($_.ToString() -like "*$Expected*") {
            return
        }
        throw
    }
    throw "Expected an error containing: $Expected"
}

$root = Join-Path ([System.IO.Path]::GetTempPath()) ("sinnermc-check-test-" + [guid]::NewGuid().ToString())
New-Item -ItemType Directory -Path $root | Out-Null
try {
    foreach ($name in @('Existing', 'Future')) {
        $project = Join-Path $root $name
        $resources = Join-Path $project 'src\main\resources'
        $libs = Join-Path $project 'build\libs'
        New-Item -ItemType Directory -Path $resources, $libs -Force | Out-Null
        [System.IO.File]::WriteAllText((Join-Path $resources 'plugin.yml'), "name: $name`n")
        New-Item -ItemType File -Path (Join-Path $project 'build.gradle.kts') | Out-Null
        $jarPath = Join-Path $libs "$name-1.jar"
        $jar = [System.IO.Compression.ZipFile]::Open($jarPath, [System.IO.Compression.ZipArchiveMode]::Create)
        try {
            $entry = $jar.CreateEntry('plugin.yml')
            $writer = [System.IO.StreamWriter]::new($entry.Open())
            try {
                $writer.Write("name: $name`n")
            } finally {
                $writer.Dispose()
            }
        } finally {
            $jar.Dispose()
        }
    }
    $projects = @(Get-PluginProjects -Root $root)
    if ($projects.Count -ne 2 -or @($projects | Where-Object Name -eq 'Future').Count -ne 1) {
        throw 'Plugin discovery did not include both current and future projects.'
    }
    $future = @($projects | Where-Object Name -eq 'Future')[0]
    if ((Get-PluginJar -ProjectPath $future.Path -ExpectedName $future.Name) -ne (Join-Path $future.Path 'build\libs\Future-1.jar')) {
        throw 'Plugin JAR was not selected from its descriptor.'
    }
    Assert-Throws { Get-PluginJar -ProjectPath $future.Path -ExpectedName 'Missing' } 'found 0'

    $ready = "[Server thread/INFO]: [Existing] Enabling Existing v1`n[Server thread/INFO]: Done (1.0s)!"
    Assert-StartupLog -Log $ready -ExpectedNames @('Existing')
    Assert-StartupLog -Log ($ready + "`n[00:00:00] [Worker/WARN]: Pdh call failed with error code 1") -ExpectedNames @('Existing')
    Assert-Throws { Assert-StartupLog -Log $ready -ExpectedNames @('Existing', 'Future') } 'Plugin was not enabled: Future'
    Assert-Throws { Assert-StartupLog -Log ($ready + "`n[Server thread/INFO]: [Existing] Disabling Existing v1") -ExpectedNames @('Existing') } 'Plugin was disabled'
    Assert-Throws { Assert-StartupLog -Log ($ready + "`n[00:00:00] [Server thread/ERROR]: Failure") -ExpectedNames @('Existing') } 'ERROR'
    Assert-Throws { Assert-NoErrorLog -Log ($ready + "`n[00:00:00] [Server thread/ERROR]: Shutdown failure") } 'ERROR'
    Assert-Throws { Assert-StartupLog -Log 'Enabling Existing v1' -ExpectedNames @('Existing') } 'did not report'
    Write-Host 'Runtime check tests passed.'
} finally {
    Remove-Item -LiteralPath $root -Recurse -Force
}
