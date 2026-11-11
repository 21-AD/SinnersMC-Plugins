function Get-PluginUpdateMessage {
    param([Parameter(Mandatory = $true)] $Event, [string] $Plugin = '')

    $updates = foreach ($commit in $Event.commits) {
        $changedFiles = @(git diff-tree --root --no-commit-id --name-only -r -m $commit.id --)
        if ($LASTEXITCODE -ne 0) {
            throw 'Unable to inspect plugin changes in the pushed commit.'
        }
        $files = $changedFiles |
            Where-Object { $_ -match '^(SinnerChat|SinnerCred)/' -and $_ -notmatch '(^|/)Update/' -and $_ -notmatch '\.jar$' -and (-not $Plugin -or $_ -like "$Plugin/*") } |
            Sort-Object -Unique
        if ($files.Count -gt 0) {
            $subject = ($commit.message -split "`n", 2)[0].Trim()
            "- $subject`n  " + ($files -join ', ')
        }
    }
    if (-not $updates) {
        return $null
    }

    $details = $updates -join "`n"
    $available = 1900
    if ($details.Length -gt $available) {
        $details = $details.Substring(0, [Math]::Max(0, $available - 3)) + '...'
    }
    return $details
}

function New-DiscordPayload {
    param([Parameter(Mandatory = $true)][string] $Message, [string] $CompareUrl, [string] $Plugin = '')

    $title = if ($Plugin) { "$Plugin update" } else { 'Plugin updates' }
    $embed = @{ title = $title; description = $Message; color = 3066993 }
    if ($CompareUrl) {
        $embed.url = $CompareUrl
    }
    return @{ embeds = @($embed); allowed_mentions = @{ parse = @() } } | ConvertTo-Json -Depth 6 -Compress
}

function Get-LatestPluginEvent {
    param([Parameter(Mandatory = $true)][ValidateSet('SinnerCred', 'SinnerChat')][string] $Plugin)

    $commitId = git log -1 --format=%H -- "$Plugin/" ":(exclude,glob)$Plugin/Update/**" ":(exclude,glob)$Plugin/**/*.jar"
    if ($LASTEXITCODE -ne 0 -or -not $commitId) {
        throw "Unable to find a source update for $Plugin."
    }
    $subject = git show -s --format=%s $commitId
    if ($LASTEXITCODE -ne 0) {
        throw "Unable to inspect the latest source update for $Plugin."
    }
    return [pscustomobject]@{
        commits = @([pscustomobject]@{ id = $commitId; message = $subject })
        compare = "$($env:GITHUB_SERVER_URL)/$($env:GITHUB_REPOSITORY)/commit/$commitId"
    }
}

if ($MyInvocation.InvocationName -ne '.') {
    $ErrorActionPreference = 'Stop'
    $event = Get-Content -Raw -LiteralPath $env:GITHUB_EVENT_PATH | ConvertFrom-Json
    $plugin = ''
    if ($env:GITHUB_EVENT_NAME -eq 'workflow_dispatch') {
        $plugin = $event.inputs.plugin
        $event = Get-LatestPluginEvent -Plugin $plugin
    }
    $message = Get-PluginUpdateMessage -Event $event -Plugin $plugin
    if (-not $message) {
        Write-Host 'No non-jar plugin changes to report.'
        return
    }
    if ([string]::IsNullOrWhiteSpace($env:DISCORD_WEBHOOK_URL)) {
        throw 'Set the DISCORD_WEBHOOK_URL repository secret before running this workflow.'
    }
    $payload = New-DiscordPayload -Message $message -CompareUrl $event.compare -Plugin $plugin
    try {
        Invoke-RestMethod -Uri $env:DISCORD_WEBHOOK_URL -Method Post -ContentType 'application/json' -Body ([System.Text.Encoding]::UTF8.GetBytes($payload)) | Out-Null
    } catch {
        throw 'Discord notification failed. Check the webhook secret and workflow configuration.'
    }
}