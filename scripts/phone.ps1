# Run the phone app's debug build against the running compose stack, the
# development one or bms-e2e's (docker compose -p bms-e2e up -d --build --wait).
#
# Keycloak names itself http://localhost:8081 whatever address asks it
# (KC_HOSTNAME), and the backend checks every token against that issuer. So the
# phone reaches the stack only through adb reverse, which makes its localhost
# the host's; 10.0.2.2 or a network address breaks the sign-in. A real phone is
# plugged in by USB. A reverse is lost when the device restarts: run this again.
#
# Arguments go to flutter run. With --setup first, it stops before it and prints
# the device's serial as its last line (flutter_mobile_app/tool/e2e.mjs). The
# same as scripts/phone.sh.
$ErrorActionPreference = 'Stop'

$setup = $args.Count -gt 0 -and $args[0] -eq '--setup'
if ($setup) { $args = @($args | Select-Object -Skip 1) }

Set-Location (Join-Path $PSScriptRoot '..')

$issuer = 'http://localhost:8081/realms/bms'

foreach ($arg in $args) {
    if ($arg -match 'API_ORIGIN=|KEYCLOAK_ISSUER=|10\.0\.2\.2') {
        Write-Host "Refused: $arg"
        Write-Host "The phone reaches the stack through adb reverse, as http://localhost:4200 and"
        Write-Host "$issuer. Keycloak names itself localhost:8081 to every"
        Write-Host 'client (KC_HOSTNAME), so a sign-in through 10.0.2.2 or a network address posts'
        Write-Host "the password to the phone's own localhost and never finishes."
        exit 1
    }
}

$sdk = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, "$env:LOCALAPPDATA\Android\Sdk") |
    Where-Object { $_ -and (Test-Path (Join-Path $_ 'platform-tools\adb.exe')) } |
    Select-Object -First 1
if ($sdk) {
    $env:PATH = (Join-Path $sdk 'platform-tools') + ';' + (Join-Path $sdk 'emulator') + ';' + $env:PATH
}
if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
    Write-Host 'No adb: install the Android SDK, or set ANDROID_HOME.'
    exit 1
}

# The two stacks share their ports, so whichever is up answers here.
function Stop-StackDown([string]$Reason) {
    $project = docker ps --filter 'name=^bms-backend$' --format '{{.Label "com.docker.compose.project"}}' 2>$null
    Write-Host $Reason
    if ($project) { Write-Host "The running stack is `"$project`"." }
    Write-Host 'Start one and wait for it:'
    Write-Host '  scripts/start-windows.ps1                         the development stack'
    Write-Host '  docker compose -p bms-e2e up -d --build --wait    the end to end stack'
    exit 1
}
try { Invoke-WebRequest 'http://localhost:4200/health' -UseBasicParsing -TimeoutSec 5 | Out-Null }
catch { Stop-StackDown 'The frontend does not answer at http://localhost:4200.' }
try { $health = Invoke-RestMethod 'http://localhost:8080/actuator/health' -TimeoutSec 5 }
catch { Stop-StackDown 'The backend is not healthy at http://localhost:8080.' }
if ($health.status -ne 'UP') { Stop-StackDown 'The backend is not healthy at http://localhost:8080.' }
try { $discovery = Invoke-RestMethod "$issuer/.well-known/openid-configuration" -TimeoutSec 5 }
catch { Stop-StackDown "Keycloak does not answer at $issuer." }
if ($discovery.issuer -ne $issuer) {
    Write-Host "Keycloak names itself `"$($discovery.issuer)`", not $issuer, which the backend expects."
    exit 1
}

$serials = @(adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '\tdevice$' } |
    ForEach-Object { ($_ -split '\t')[0] })
if ($env:ANDROID_SERIAL) {
    $serial = $env:ANDROID_SERIAL
} elseif ($serials.Count -eq 0) {
    $avd = if (Get-Command emulator -ErrorAction SilentlyContinue) { @(emulator -list-avds) | Select-Object -First 1 }
    if (-not $avd) { $avd = '<name>' }
    Write-Host 'No device. Start an emulator and run this again:'
    Write-Host "  emulator -avd $avd -gpu swiftshader_indirect"
    Write-Host 'or plug in a phone with USB debugging on.'
    exit 1
} elseif ($serials.Count -gt 1) {
    Write-Host 'More than one device; name one with ANDROID_SERIAL:'
    $serials | ForEach-Object { Write-Host $_ }
    exit 1
} else {
    $serial = $serials[0]
}

adb -s $serial reverse tcp:4200 tcp:4200 | Out-Null
adb -s $serial reverse tcp:8081 tcp:8081 | Out-Null
Write-Host "On $serial, localhost:4200 and localhost:8081 now reach this machine."
if ($setup) {
    Write-Output $serial
    exit 0
}
Write-Host 'Sign in as owner / owner-demo-pass.'

Set-Location flutter_mobile_app
flutter run -d $serial @args
exit $LASTEXITCODE
