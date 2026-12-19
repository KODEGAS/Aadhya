param(
    [string]$RuntimeDirectory = (Join-Path $env:LOCALAPPDATA 'Adhya\workspace'),
    [string]$Maven = 'mvn',
    [string]$AdminEmail = 'admin@adhya.local',
    [string]$PreviewGatewayKeyFile = '',
    [int]$WebPort = 3000,
    [int]$ApiPort = 8083,
    [int]$IamPort = 8084,
    [int]$CareOperationsPort = 8085
)

$ErrorActionPreference = 'Stop'
$repository = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$workspaceRuntime = [IO.Directory]::CreateDirectory($RuntimeDirectory).FullName

function Get-LocalCredential([string]$file) {
    $path = Join-Path $workspaceRuntime $file
    if (!(Test-Path -LiteralPath $path)) {
        $bytes = New-Object byte[] 32
        $random = [Security.Cryptography.RandomNumberGenerator]::Create()
        try { $random.GetBytes($bytes) } finally { $random.Dispose() }
        [IO.File]::WriteAllText($path, [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_'))
    }
    return [IO.File]::ReadAllText($path).Trim()
}

function Wait-ForWorkspaceService([string]$url, [string]$label, [Diagnostics.Process]$process) {
    for ($attempt = 1; $attempt -le 48; $attempt++) {
        if ($process -and $process.HasExited) { break }
        try {
            $response = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 2
            if ($response.StatusCode -eq 200) { return }
        } catch { Start-Sleep -Seconds 1 }
    }
    throw "$label did not start. Check the logs in $workspaceRuntime."
}

function Invoke-WorkspaceBuild([string]$program, [string[]]$arguments) {
    & $program @arguments
    if ($LASTEXITCODE -ne 0) { throw "$program exited with code $LASTEXITCODE." }
}

function Start-WorkspaceProcess(
    [string]$Executable,
    [string[]]$Arguments,
    [string]$LogName,
    [string[]]$ExcludeEnvironment,
    [string]$WorkingDirectory = $workspaceRuntime
) {
    $saved = @{}
    try {
        foreach ($name in $ExcludeEnvironment) {
            $saved[$name] = [Environment]::GetEnvironmentVariable($name)
            [Environment]::SetEnvironmentVariable($name, $null)
        }
        return Start-Process -FilePath $Executable -ArgumentList $Arguments -WorkingDirectory $WorkingDirectory -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $workspaceRuntime "$LogName.log") -RedirectStandardError (Join-Path $workspaceRuntime "$LogName-error.log")
    } finally {
        foreach ($name in $saved.Keys) {
            [Environment]::SetEnvironmentVariable($name, $saved[$name])
        }
    }
}

foreach ($name in @('IAM_DB_URL', 'IAM_DB_USERNAME', 'IAM_DB_PASSWORD', 'ADHYA_CLINICAL_DB',
    'ADHYA_CLINICAL_DB_USER', 'ADHYA_CLINICAL_DB_PASSWORD', 'ADHYA_OPS_DB', 'ADHYA_OPS_DB_USER',
    'ADHYA_OPS_DB_PASSWORD', 'ADHYA_FHIR_URL', 'ADHYA_KAFKA')) {
    if ([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($name))) {
        throw "Set the $name environment variable for the workspace dependencies."
    }
}

foreach ($port in @($WebPort, $ApiPort, $IamPort, $CareOperationsPort)) {
    if (Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue) {
        throw "Local port $port is already in use."
    }
}

$env:ADHYA_GATEWAY_KEY = Get-LocalCredential 'gateway-key'
$env:ADHYA_INTERNAL_SERVICE_KEY = Get-LocalCredential 'care-operations-key'
$env:ADHYA_BOOTSTRAP_PASSWORD = Get-LocalCredential 'initial-admin-password.txt'
$env:ADHYA_BOOTSTRAP_EMAIL = $AdminEmail
$env:ADHYA_IAM_KEY_FILE = Join-Path $workspaceRuntime 'iam-signing.jwk'
$env:ADHYA_WEB_ORIGIN = "http://localhost:$WebPort"
$env:ADHYA_CLINICAL_PORT = "$ApiPort"
$env:ADHYA_CLINICAL_URL = "http://127.0.0.1:$ApiPort"
$env:ADHYA_CARE_OPS_PORT = "$CareOperationsPort"
$env:ADHYA_CARE_OPS_URL = "http://127.0.0.1:$CareOperationsPort"
$env:IAM_SERVER_PORT = "$IamPort"
$env:ADHYA_IAM_URL = "http://127.0.0.1:$IamPort"
if ($PreviewGatewayKeyFile) {
    $env:ADHYA_PREVIEW_GATEWAY_KEY = [IO.File]::ReadAllText((Resolve-Path -LiteralPath $PreviewGatewayKeyFile).Path).Trim()
} else {
    Remove-Item Env:ADHYA_PREVIEW_GATEWAY_KEY -ErrorAction SilentlyContinue
}

Push-Location $repository
try {
    if (!(Test-Path -LiteralPath 'apps/web/node_modules')) {
        Invoke-WorkspaceBuild npm @('--prefix', 'apps/web', 'ci')
    }
    Invoke-WorkspaceBuild $Maven @('-B', '-f', 'apps/iam/pom.xml', 'package')
    Invoke-WorkspaceBuild $Maven @('-B', '-f', 'apps/maternal-clinical/pom.xml', 'package')
    Invoke-WorkspaceBuild $Maven @('-B', '-f', 'apps/care-ops/pom.xml', 'package')

    Copy-Item -LiteralPath 'apps/iam/target/iam-service-0.1.0-SNAPSHOT.jar' -Destination (Join-Path $workspaceRuntime 'iam.jar')
    Copy-Item -LiteralPath 'apps/maternal-clinical/target/maternal-clinical-0.1.0-SNAPSHOT.jar' -Destination (Join-Path $workspaceRuntime 'clinical.jar')
    Copy-Item -LiteralPath 'apps/care-ops/target/care-ops-0.1.0-SNAPSHOT.jar' -Destination (Join-Path $workspaceRuntime 'care-operations.jar')
    $java = (Get-Command java).Source
    $node = (Get-Command node).Source
    $clinicalCredentials = @('ADHYA_CLINICAL_DB','ADHYA_CLINICAL_DB_USER','ADHYA_CLINICAL_DB_PASSWORD')
    $operationsCredentials = @('ADHYA_OPS_DB','ADHYA_OPS_DB_USER','ADHYA_OPS_DB_PASSWORD')
    $iamCredentials = @('IAM_DB_URL','IAM_DB_USERNAME','IAM_DB_PASSWORD')
    $sharedCredentials = @('ADHYA_DB_USER','ADHYA_DB_PASSWORD','ADHYA_PREVIEW_GATEWAY_KEY')
    $iam = Start-WorkspaceProcess $java @('-jar', 'iam.jar', '--spring.profiles.active=workspace') 'iam' ($clinicalCredentials + $operationsCredentials + $sharedCredentials + @('ADHYA_INTERNAL_SERVICE_KEY'))
    Wait-ForWorkspaceService "$env:ADHYA_IAM_URL/actuator/health" 'Identity service' $iam
    Remove-Item Env:ADHYA_BOOTSTRAP_PASSWORD
    $api = Start-WorkspaceProcess $java @('-jar', 'clinical.jar') 'clinical' ($operationsCredentials + $iamCredentials + $sharedCredentials + @('ADHYA_INTERNAL_SERVICE_KEY'))
    Wait-ForWorkspaceService "$env:ADHYA_CLINICAL_URL/healthz" 'Clinical API' $api
    $ops = Start-WorkspaceProcess $java @('-jar', 'care-operations.jar') 'care-operations' ($clinicalCredentials + $iamCredentials + $sharedCredentials)
    Wait-ForWorkspaceService "$env:ADHYA_CARE_OPS_URL/healthz" 'Care Operations API' $ops
    $web = Start-WorkspaceProcess $node @('node_modules/next/dist/bin/next', 'dev', '--hostname', '127.0.0.1', '--port', "$WebPort") 'web' ($clinicalCredentials + $operationsCredentials + $iamCredentials + @('ADHYA_DB_USER','ADHYA_DB_PASSWORD','ADHYA_INTERNAL_SERVICE_KEY')) (Join-Path $repository 'apps/web')
    Wait-ForWorkspaceService "http://127.0.0.1:$WebPort/login" 'Web portal' $web
    [pscustomobject]@{
        Web = "http://localhost:$WebPort/login"
        InitialAdmin = $AdminEmail
        InitialPasswordFile = Join-Path $workspaceRuntime 'initial-admin-password.txt'
        IamPid = $iam.Id
        ApiPid = $api.Id
        CareOperationsPid = $ops.Id
        WebPid = $web.Id
        Logs = $workspaceRuntime
    }
} catch {
    foreach ($process in @($web, $ops, $api, $iam)) {
        if ($process -and !$process.HasExited) { $process | Stop-Process }
    }
    throw
} finally {
    Pop-Location
}
