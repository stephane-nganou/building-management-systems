# A release (BM-38): builds the backend and frontend images for amd64 and
# arm64 and pushes them as <repository>:<version>-backend and -frontend.
#
#   scripts/release-windows.ps1 v1.1.0
#
# The backend runs Flyway itself on start, so publishing the images is the
# whole release step; docs/GO_LIVE.md "Every release" deploys them.
param(
    [Parameter(Mandatory = $true, Position = 0)]
    [string]$Version
)

$ErrorActionPreference = "Stop"
Set-Location (Join-Path $PSScriptRoot "..")

$repository = if ($env:BMS_IMAGE_REPOSITORY) { $env:BMS_IMAGE_REPOSITORY } else { "greatness/bms" }
$apiVersion = if ($env:API_VERSION) { $env:API_VERSION } else { "v1" }
$platforms = "linux/amd64,linux/arm64"

function Stop-Release([string]$Message) {
    Write-Host "release-windows.ps1: $Message" -ForegroundColor Red
    exit 1
}

function Invoke-Native([scriptblock]$Command) {
    & $Command
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}

# An image runs for months, so it names a commit: no uncommitted changes.
$dirty = Invoke-Native { git status --porcelain }
if ($dirty) { Stop-Release "the working tree has uncommitted changes" }

# What a release changes is written before it is public. -contains compares
# whole strings: a regex would read the dot in a version as a wildcard.
$notes = "docs/RELEASE_NOTES.md"
$documented = Select-String -Path $notes -Pattern '^## (\S+)' |
    ForEach-Object { $_.Matches[0].Groups[1].Value }
if ($documented -notcontains $Version) { Stop-Release "$notes has no '## $Version' section" }

# A tag someone deployed is never replaced under them. Only "no such manifest"
# means unpublished: a registry not reached tells nothing.
foreach ($part in @("backend", "frontend")) {
    $reference = "${repository}:${Version}-${part}"
    $ErrorActionPreference = "Continue"
    $answer = docker manifest inspect $reference 2>&1 | Out-String
    $published = ($LASTEXITCODE -eq 0)
    $ErrorActionPreference = "Stop"
    if ($published) { Stop-Release "$reference is already published" }
    if ($answer -notmatch 'no such manifest') { Stop-Release "cannot tell whether $Version is published: $answer" }
}

$commit = Invoke-Native { git rev-parse --short HEAD }

function Build-Image([string]$Part, [string[]]$Extra = @()) {
    Invoke-Native {
        docker buildx build --pull --platform $platforms `
            --label "org.opencontainers.image.version=$Version" `
            --label "org.opencontainers.image.revision=$commit" `
            -t "${repository}:${Version}-${Part}" @Extra $Part
    }
}

# Both built before either is pushed, so a failed build publishes nothing;
# `--pull` for the base images' current security updates.
Build-Image "backend"
Build-Image "frontend" @("--build-arg", "API_VERSION=$apiVersion")
Invoke-Native { docker push "${repository}:${Version}-backend" }
Invoke-Native { docker push "${repository}:${Version}-frontend" }
Write-Host "release-windows.ps1: pushed ${repository}:${Version}-backend and -frontend from $commit"
