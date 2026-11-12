[CmdletBinding()]
param(
    [string]$PaperJar,
    [switch]$AcceptEula,
    [string]$JavaExecutable = 'java',
    [string]$GradleExecutable = 'gradle',
    [int]$TimeoutSeconds = 180
)

function Get-PluginName {
    param([string]$Content, [string]$Source)
    $match = [regex]::Match($Content, '(?m)^name:\s*[''"]?([A-Za-z0-9_.-]+)[''"]?\s*(?:#.*)?\r?$')
    if (-not $match.Success) {
        throw "Cannot read plugin name from $Source"
    }
    return $match.Groups[1].Value
}

function Get-PluginProjects {
    param([string]$Root)
    $projects = @()
    foreach ($directory in Get-ChildItem -LiteralPath $Root -Directory) {
        $resourceDir = Join-Path $directory.FullName 'src\main\resources'
        $descriptor = Join-Path $resourceDir 'plugin.yml'
        if (-not (Test-Path -LiteralPath $descriptor -PathType Leaf)) {
            $descriptor = Join-Path $resourceDir 'paper-plugin.yml'
        }
        if (-not (Test-Path -LiteralPath $descriptor -PathType Leaf)) {
            continue
        }
        $kotlinBuild = Join-Path $directory.FullName 'build.gradle.kts'
        $groovyBuild = Join-Path $directory.FullName 'build.gradle'
        if (-not (Test-Path -LiteralPath $kotlinBuild -PathType Leaf) -and
            -not (Test-Path -LiteralPath $groovyBuild -PathType Leaf)) {
            throw "Plugin project has no Gradle build: $($directory.FullName)"
        }
        $name = Get-PluginName -Content (Get-Content -LiteralPath $descriptor -Raw) -Source $descriptor
        if (@($projects | Where-Object { $_.Name -ieq $name }).Count -gt 0) {
            throw "Duplicate plugin name: $name"
        }
        $projects += [pscustomobject]@{ Name = $name; Path = $directory.FullName }
    }
    if ($projects.Count -eq 0) {
        throw "No Gradle plugin projects found in $Root"
    }
    return $projects
}

function Get-PluginJar {
    param([string]$ProjectPath, [string]$ExpectedName)
    Add-Type -AssemblyName System.IO.Compression
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $libs = Join-Path $ProjectPath 'build\libs'
    if (-not (Test-Path -LiteralPath $libs -PathType Container)) {
        throw "Build output directory not found: $libs"
    }
    $matches = @()
    foreach ($jar in Get-ChildItem -LiteralPath $libs -File -Filter '*.jar') {
        $archive = [System.IO.Compression.ZipFile]::OpenRead($jar.FullName)
        try {
            $entry = $archive.GetEntry('plugin.yml')
            if ($null -eq $entry) {
                $entry = $archive.GetEntry('paper-plugin.yml')
            }
            if ($null -ne $entry) {
                $reader = [System.IO.StreamReader]::new($entry.Open())
                try {
                    $name = Get-PluginName -Content $reader.ReadToEnd() -Source "$($jar.FullName)!$($entry.FullName)"
                } finally {
                    $reader.Dispose()
                }
                if ($name -ceq $ExpectedName) {
                    $matches += $jar.FullName
                }
            }
        } finally {
            $archive.Dispose()
        }
    }
    if ($matches.Count -ne 1) {
        throw "Expected exactly one built JAR for $ExpectedName; found $($matches.Count): $($matches -join ', ')"
    }
    return $matches[0]
}

function Assert-NoErrorLog {
    param([string]$Log)
    if ($Log -match '(?m)^\[[^\]\r\n]+\] \[[^\]\r\n]+/(ERROR|SEVERE)\]:') {
        throw 'Paper logged an ERROR or SEVERE message.'
    }
}

function Assert-StartupLog {
    param([string]$Log, [string[]]$ExpectedNames)
    Assert-NoErrorLog -Log $Log
    if ($Log -notmatch '\bDone \([^)]*\)!') {
        throw 'Paper did not report that it was ready.'
    }
    foreach ($name in $ExpectedNames) {
        $escaped = [regex]::Escape($name)
        if ($Log -notmatch "\bEnabling $escaped v") {
            throw "Plugin was not enabled: $name"
        }
        if ($Log -match "\bDisabling $escaped v") {
            throw "Plugin was disabled during startup: $name"
        }
    }
}

function Invoke-PaperCheck {
    param([string]$Java, [string]$Jar, [string]$ServerDir, [string[]]$Names, [int]$Timeout)
    $start = [System.Diagnostics.ProcessStartInfo]::new()
    $start.FileName = $Java
    $start.Arguments = '-jar "' + $Jar + '" --nogui'
    $start.WorkingDirectory = $ServerDir
    $start.UseShellExecute = $false
    $start.RedirectStandardInput = $true
    $start.RedirectStandardOutput = $true
    $start.RedirectStandardError = $true
    $server = [System.Diagnostics.Process]::new()
    $server.StartInfo = $start
    if (-not $server.Start()) {
        throw 'Could not start Paper.'
    }
    $stdout = $server.StandardOutput.ReadToEndAsync()
    $stderr = $server.StandardError.ReadToEndAsync()
    $logPath = Join-Path $ServerDir 'logs\latest.log'
    $stopError = $null
    try {
        $deadline = [DateTime]::UtcNow.AddSeconds($Timeout)
        $ready = $false
        while ([DateTime]::UtcNow -lt $deadline) {
            if (Test-Path -LiteralPath $logPath -PathType Leaf) {
                $log = Get-Content -LiteralPath $logPath -Raw
                if ($log -match '\bDone \([^)]*\)!') {
                    $ready = $true
                    break
                }
            }
            if ($server.HasExited) {
                break
            }
            Start-Sleep -Milliseconds 200
        }
        if (-not $ready) {
            throw "Paper did not become ready within $Timeout seconds."
        }
        Start-Sleep -Seconds 3
        if ($server.HasExited) {
            throw "Paper exited during startup with code $($server.ExitCode)."
        }
        Assert-StartupLog -Log (Get-Content -LiteralPath $logPath -Raw) -ExpectedNames $Names
    } finally {
        if (-not $server.HasExited) {
            try {
                $server.StandardInput.WriteLine('stop')
                $server.StandardInput.Flush()
                if (-not $server.WaitForExit(30000)) {
                    throw 'Paper did not stop within 30 seconds.'
                }
            } catch {
                $stopError = $_
                if (-not $server.HasExited) {
                    Stop-Process -Id $server.Id -Force
                    $server.WaitForExit()
                }
            }
        }
        $output = $stdout.GetAwaiter().GetResult()
        $errors = $stderr.GetAwaiter().GetResult()
        [System.IO.File]::WriteAllText((Join-Path $ServerDir 'console.log'), $output + $errors)
        if ($null -ne $stopError) {
            throw $stopError
        }
    }
    if ($server.ExitCode -ne 0) {
        throw "Paper did not shut down cleanly: exit $($server.ExitCode)"
    }
    Assert-NoErrorLog -Log (Get-Content -LiteralPath $logPath -Raw)
}

function Invoke-RuntimeCheck {
    if (-not $AcceptEula) {
        throw 'Read https://aka.ms/MinecraftEULA and pass -AcceptEula to confirm acceptance.'
    }
    if ($TimeoutSeconds -le 0) {
        throw '-TimeoutSeconds must be positive.'
    }
    if (-not $PaperJar -or -not (Test-Path -LiteralPath $PaperJar -PathType Leaf)) {
        throw "Paper server JAR not found: $PaperJar"
    }
    $jarPath = (Resolve-Path -LiteralPath $PaperJar).Path
    $root = Split-Path -Parent $PSScriptRoot
    $projects = @(Get-PluginProjects -Root $root)
    $jars = @()
    foreach ($project in $projects) {
        Write-Host "Building and testing $($project.Name)..."
        & $GradleExecutable -p $project.Path build --no-daemon
        if ($LASTEXITCODE -ne 0) {
            throw "Gradle failed for $($project.Name) with exit code $LASTEXITCODE."
        }
        $jars += [pscustomobject]@{
            Name = $project.Name
            Path = Get-PluginJar -ProjectPath $project.Path -ExpectedName $project.Name
        }
    }
    $serverDir = Join-Path ([System.IO.Path]::GetTempPath()) ("sinnermc-paper-check-" + [guid]::NewGuid().ToString())
    New-Item -ItemType Directory -Path $serverDir -ErrorAction Stop | Out-Null
    try {
        $pluginDir = Join-Path $serverDir 'plugins'
        New-Item -ItemType Directory -Path $pluginDir -ErrorAction Stop | Out-Null
        foreach ($jar in $jars) {
            Copy-Item -LiteralPath $jar.Path -Destination (Join-Path $pluginDir ($jar.Name + '.jar')) -ErrorAction Stop
        }
        [System.IO.File]::WriteAllText((Join-Path $serverDir 'eula.txt'), "eula=true`n")
        [System.IO.File]::WriteAllText((Join-Path $serverDir 'server.properties'),
            "server-ip=127.0.0.1`nserver-port=0`nonline-mode=false`nenable-query=false`nenable-rcon=false`nview-distance=3`nsimulation-distance=3`n")
        Write-Host "Starting isolated Paper server in $serverDir..."
        Invoke-PaperCheck -Java $JavaExecutable -Jar $jarPath -ServerDir $serverDir -Names @($projects.Name) -Timeout $TimeoutSeconds
        Write-Host "Runtime check passed: $($projects.Name -join ', ')"
    } catch {
        Write-Error "Runtime check failed. Server files and logs retained at $serverDir. $_"
        throw
    }
    Remove-Item -LiteralPath $serverDir -Recurse -Force -ErrorAction Stop
}

if ($MyInvocation.InvocationName -ne '.') {
    $ErrorActionPreference = 'Stop'
    try {
        Invoke-RuntimeCheck
    } catch {
        [Console]::Error.WriteLine($_.ToString())
        exit 1
    }
}
