function Get-PluginUpdateMessage {
    param([Parameter(Mandatory = $true)] $Event)

    $updates = foreach ($commit in $Event.commits) {
        $changedFiles = @(git diff-tree --root --no-commit-id --name-only -r -m $commit.id --)
        if ($LASTEXITCODE -ne 0) {
            throw 'Unable to inspect plugin changes in the pushed commit.'
        }
        $files = $changedFiles |
            Where-Object { $_ -match '^(SinnerChat|SinnerCred)/' -and $_ -notmatch '(^|/)Update/' -and $_ -notmatch '\.jar$' } |
            Sort-Object -Unique
        if ($files.Count -gt 0) {
            $subject = ($commit.message -split "`n", 2)[0].Trim()
            "- $subject`n  " + ($files -join ', ')
        }
    }
    if (-not $updates) {
        return $null
    }

    $header = "**Plugin updates**`n"
    $footer = "`n$($Event.compare)"
    $details = $updates -join "`n"
    $available = 1900 - $header.Length - $footer.Length
    if ($details.Length -gt $available) {
        $details = $details.Substring(0, [Math]::Max(0, $available - 3)) + '...'
    }
    return $header + $details + $footer
}

if ($MyInvocation.InvocationName -ne '.') {
    $ErrorActionPreference = 'Stop'
    $event = Get-Content -Raw -LiteralPath $env:GITHUB_EVENT_PATH | ConvertFrom-Json
    $message = Get-PluginUpdateMessage -Event $event
    if (-not $message) {
        Write-Host 'No non-jar plugin changes to report.'
        return
    }
    if ([string]::IsNullOrWhiteSpace($env:DISCORD_WEBHOOK_URL)) {
        throw 'Set the DISCORD_WEBHOOK_URL repository secret before running this workflow.'
    }
    $payload = @{ content = $message; allowed_mentions = @{ parse = @() } } | ConvertTo-Json -Depth 5 -Compress
    try {
        Invoke-RestMethod -Uri $env:DISCORD_WEBHOOK_URL -Method Post -ContentType 'application/json' -Body ([System.Text.Encoding]::UTF8.GetBytes($payload)) | Out-Null
    } catch {
        throw 'Discord notification failed. Check the webhook secret and workflow configuration.'
    }
}