param(
    [string]$Repository = "danielecamnasio/pixel-music",
    [string]$KeystorePath = (Join-Path $env:USERPROFILE ".pixel-music\pixel-music.p12"),
    [string]$KeyAlias = "pixel-music",
    [ValidateSet("PKCS12", "JKS")]
    [string]$StoreType = "PKCS12"
)

# Run once on your own Windows PC. The private key never enters the repository.
$ErrorActionPreference = "Stop"
if ($Repository -notmatch '^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$') {
    throw "Invalid repository name."
}
$ghCommand = Get-Command gh -ErrorAction SilentlyContinue
if (-not $ghCommand) {
    throw "GitHub CLI is not installed. Run: winget install --id GitHub.cli ; then reopen PowerShell."
}
$keytoolCommand = Get-Command keytool -ErrorAction SilentlyContinue
if (-not $keytoolCommand -and $env:JAVA_HOME) {
    $candidate = Join-Path $env:JAVA_HOME "bin\keytool.exe"
    if (Test-Path -LiteralPath $candidate) { $keytoolCommand = Get-Command $candidate }
}
if (-not $keytoolCommand) {
    throw "A JDK with keytool is required. Install JDK 17 or later and reopen PowerShell."
}
$gh = $ghCommand.Source
$keytool = $keytoolCommand.Source
$KeystorePath = [System.IO.Path]::GetFullPath($KeystorePath)
try {
    $ErrorActionPreference = "Continue"
    & $gh auth status --hostname github.com 2>$null
    $authenticated = $LASTEXITCODE -eq 0
} finally {
    $ErrorActionPreference = "Stop"
}
if (-not $authenticated) {
    & $gh auth login --hostname github.com --web
    if ($LASTEXITCODE -ne 0) { throw "GitHub sign-in did not complete." }
}

$existing = & $gh secret list --repo $Repository --json name --jq '.[].name'
if ($LASTEXITCODE -ne 0) { throw "Cannot read repository secret names." }
if ($existing -contains "MUSIC_SIGNING_KEYSTORE_B64") {
    Write-Host "Signing is already configured. No key will be replaced." -ForegroundColor Green
    & $gh workflow run build.yml --repo $Repository --ref main
    if ($LASTEXITCODE -ne 0) { throw "Could not start the build. Open GitHub Actions and use Run workflow." }
    return
}

function Reveal-SecureString([Security.SecureString]$Value) {
    $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($Value)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer) }
}

function Set-RepositorySecret([string]$Name, [string]$Value) {
    # Write directly to gh stdin; never pass the secret in a command-line argument.
    $info = New-Object System.Diagnostics.ProcessStartInfo
    $info.FileName = $gh
    $info.Arguments = "secret set $Name --repo $Repository"
    $info.UseShellExecute = $false
    $info.RedirectStandardInput = $true
    $process = [System.Diagnostics.Process]::Start($info)
    try {
        $process.StandardInput.Write($Value)
        $process.StandardInput.Close()
        $process.WaitForExit()
        if ($process.ExitCode -ne 0) { throw "Failed to configure $Name." }
    } finally { $process.Dispose() }
}

$password = Reveal-SecureString (Read-Host "Keystore password (keep it in your password manager)" -AsSecureString)
if ($password.Length -lt 12) { throw "Use a password of at least 12 characters." }

$keyPassword = $password
if ($StoreType -eq "JKS") {
    $keyPassword = Reveal-SecureString (Read-Host "Private key password" -AsSecureString)
}
$env:PIXEL_MUSIC_SETUP_STORE_PASSWORD = $password
$env:PIXEL_MUSIC_SETUP_KEY_PASSWORD = $keyPassword

try {
    if (-not (Test-Path -LiteralPath $KeystorePath)) {
        $confirm = Reveal-SecureString (Read-Host "Confirm keystore password" -AsSecureString)
        if ($confirm -cne $password) { throw "Passwords do not match." }
        $confirm = $null
        New-Item -ItemType Directory -Force -Path (Split-Path -Parent $KeystorePath) | Out-Null
        & $keytool -genkeypair -alias $KeyAlias -keystore $KeystorePath -storetype $StoreType             -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Pixel Music"             -storepass:env PIXEL_MUSIC_SETUP_STORE_PASSWORD -keypass:env PIXEL_MUSIC_SETUP_KEY_PASSWORD
        if ($LASTEXITCODE -ne 0) { throw "Key creation failed." }
    }

    & $keytool -list -alias $KeyAlias -keystore $KeystorePath -storetype $StoreType         -storepass:env PIXEL_MUSIC_SETUP_STORE_PASSWORD
    if ($LASTEXITCODE -ne 0) { throw "The keystore password, type or alias is incorrect." }

    # Set metadata and passwords first; the B64 secret is the final readiness marker.
    Set-RepositorySecret "MUSIC_SIGNING_STORE_PASSWORD" $password
    Set-RepositorySecret "MUSIC_SIGNING_KEY_PASSWORD" $keyPassword
    Set-RepositorySecret "MUSIC_SIGNING_KEY_ALIAS" $KeyAlias
    Set-RepositorySecret "MUSIC_SIGNING_STORE_TYPE" $StoreType
    Set-RepositorySecret "MUSIC_SIGNING_KEYSTORE_B64" ([Convert]::ToBase64String([IO.File]::ReadAllBytes($KeystorePath)))

    Write-Host "Permanent signing configured successfully." -ForegroundColor Green
    Write-Host "Keep the original keystore and its password safe: $KeystorePath"
    & $gh workflow run build.yml --repo $Repository --ref main
    if ($LASTEXITCODE -ne 0) {
        Write-Warning "Signing is configured, but the build could not be started. Use Run workflow on GitHub Actions."
    } else {
        Write-Host "Build started: https://github.com/$Repository/actions/workflows/build.yml" -ForegroundColor Green
    }
} finally {
    Remove-Item Env:PIXEL_MUSIC_SETUP_STORE_PASSWORD -ErrorAction SilentlyContinue
    Remove-Item Env:PIXEL_MUSIC_SETUP_KEY_PASSWORD -ErrorAction SilentlyContinue
    $password = $null
    $keyPassword = $null
}
