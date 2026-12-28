<#
.SYNOPSIS
Imports command/run logs into ./logs/<source>/ and keeps only the latest 10 per source.

.EXAMPLE
powershell.exe -NoProfile -ExecutionPolicy Bypass -File tools\collect-log.ps1 -Source neoforge -Path temp\my-client-run.log

.NOTES
Sources: neoforge, fabric (game runs); build, compile, archive (Gradle command output).
The original file is moved and its modification time is preserved. Names get a timestamp prefix,
so old and new logs for the same version/task do not overwrite each other.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('neoforge', 'fabric', 'build', 'compile', 'archive')]
    [string]$Source,

    [Parameter(Mandatory = $true, ValueFromRemainingArguments = $true)]
    [string[]]$Path
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
$logRoot = Join-Path $repoRoot 'logs'
$sourceDir = Join-Path $logRoot $Source
$keep = 10

New-Item -ItemType Directory -Force -Path $sourceDir | Out-Null

foreach ($inputPath in $Path) {
    $item = Get-Item -LiteralPath $inputPath -ErrorAction Stop
    if ($item.PSIsContainer -or $item.Extension -ne '.log') {
        throw "Expected a .log file: $inputPath"
    }
    $resolved = [IO.Path]::GetFullPath($item.FullName)
    $localRoot = [IO.Path]::GetFullPath($sourceDir) + [IO.Path]::DirectorySeparatorChar
    if ($resolved.StartsWith($localRoot, [StringComparison]::OrdinalIgnoreCase)) {
        # Already imported (e.g. user re-runs a migration); pruning below still applies.
        continue
    }

    $base = [IO.Path]::GetFileNameWithoutExtension($item.Name) -replace '[^A-Za-z0-9._-]+', '-'
    $stamp = $item.LastWriteTime.ToString('yyyyMMdd-HHmmss')
    $leaf = "$stamp-$base.log"
    $destination = Join-Path $sourceDir $leaf
    $suffix = 2
    while (Test-Path -LiteralPath $destination) {
        $destination = Join-Path $sourceDir "$stamp-$base-$suffix.log"
        $suffix++
    }
    Move-Item -LiteralPath $resolved -Destination $destination
    Write-Output "$Source <- $inputPath => logs/$Source/$(Split-Path -Leaf $destination)"
}

$kept = @(Get-ChildItem -LiteralPath $sourceDir -File -Filter '*.log' |
        Sort-Object LastWriteTimeUtc, Name -Descending)
if ($kept.Count -gt $keep) {
    foreach ($old in $kept[$keep..($kept.Count - 1)]) {
        Write-Output "$Source prune: logs/$Source/$($old.Name)"
        Remove-Item -LiteralPath $old.FullName -Force
    }
}
