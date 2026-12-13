param(
    [string]$RuntimeDirectory = "",
    [string]$Maven = "mvn",
    [switch]$WithCompose
)

$ErrorActionPreference = "Stop"
$repository = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
if (!$RuntimeDirectory) { $RuntimeDirectory = Join-Path $repository '.adhya-demo' }
$runtime = [IO.Directory]::CreateDirectory($RuntimeDirectory).FullName

function Get-DemoSecret([string]$name) {
    $path = Join-Path $runtime $name
    if (!(Test-Path -LiteralPath $path)) {
        $bytes = New-Object byte[] 32
        $generator = [Security.Cryptography.RandomNumberGenerator]::Create()
        try { $generator.GetBytes($bytes) } finally { $generator.Dispose() }
        [IO.File]::WriteAllText($path, [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+','-').Replace('/','_'))
    }
    return [IO.File]::ReadAllText($path).Trim()
}

function Wait-ForHttp([string]$url, [string]$label) {
    for ($attempt = 1; $attempt -le 60; $attempt++) {
        try {
            $response = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 3
            if ($response.StatusCode -eq 200) { return }
        } catch { Start-Sleep -Seconds 1 }
    }
    throw "$label did not become ready. See the logs in $runtime."
}

function Invoke-DemoCommand([string]$program,[string[]]$arguments) {
    & $program @arguments
    if ($LASTEXITCODE -ne 0) { throw "$program failed with exit code $LASTEXITCODE." }
}

$env:ADHYA_DB_PASSWORD = Get-DemoSecret 'postgres-password'
$env:FHIR_DB_PASSWORD = Get-DemoSecret 'fhir-password'
$env:ADHYA_DEMO_GATEWAY_KEY = Get-DemoSecret 'gateway-key'
$env:ADHYA_DEMO_PASSWORD = Get-DemoSecret 'demo-password'
$env:ADHYA_IAM_KEY_FILE = Join-Path $runtime 'iam-signing.jwk'
$env:ADHYA_DEMO_SEED_FILE = Join-Path $runtime 'seed.json'
$env:ADHYA_DEMO_WEB_ORIGIN = 'http://127.0.0.1:3000'
$env:ADHYA_CLINICAL_DB = 'jdbc:postgresql://127.0.0.1:55432/adhya_clinical'
$env:ADHYA_OPS_DB = 'jdbc:postgresql://127.0.0.1:55432/adhya_ops'
$env:ADHYA_DB_USER = 'demo_manager'
$env:IAM_DB_URL = 'jdbc:postgresql://127.0.0.1:55432/adhya_iam'
$env:IAM_DB_USERNAME = $env:ADHYA_DB_USER
$env:IAM_DB_PASSWORD = $env:ADHYA_DB_PASSWORD

Push-Location $repository
try {
    if ($WithCompose) {
        Invoke-DemoCommand docker @('compose','--project-directory',$repository,'-p','adhya-demo',
            '-f','infra/fhir/compose.yaml','-f','infra/local/demo.compose.yml','up','-d')
    }
    Wait-ForHttp 'http://127.0.0.1:9090/health/ready' 'FHIR'
    if (!(Test-Path -LiteralPath 'apps/web/node_modules')) {
        Invoke-DemoCommand npm @('--prefix','apps/web','ci')
    }
    Invoke-DemoCommand node @('apps/web/scripts/export-demo-seed.mjs',$env:ADHYA_DEMO_SEED_FILE)
    Invoke-DemoCommand $Maven @('-B','-f','apps/iam/pom.xml','package')
    Invoke-DemoCommand $Maven @('-B','-f','apps/demo-api/pom.xml','package')
    Copy-Item -LiteralPath 'apps/iam/target/iam-service-0.1.0-SNAPSHOT.jar' -Destination (Join-Path $runtime 'iam.jar')
    Copy-Item -LiteralPath 'apps/demo-api/target/demo-api-0.1.0-SNAPSHOT.jar' -Destination (Join-Path $runtime 'api.jar')
    $java = (Get-Command java).Source
    $node = (Get-Command node).Source
    $iam = Start-Process -FilePath $java -ArgumentList @('-jar', 'iam.jar', '--spring.profiles.active=demo') -WorkingDirectory $runtime -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $runtime 'iam.log') -RedirectStandardError (Join-Path $runtime 'iam-error.log')
    Wait-ForHttp 'http://127.0.0.1:8081/actuator/health' 'IAM'
    $api = Start-Process -FilePath $java -ArgumentList @('-jar','api.jar') -WorkingDirectory $runtime -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $runtime 'api.log') -RedirectStandardError (Join-Path $runtime 'api-error.log')
    Wait-ForHttp 'http://127.0.0.1:8080/actuator/health' 'Demo API'
    $web = Start-Process -FilePath $node -ArgumentList @('node_modules/next/dist/bin/next','dev','--hostname','127.0.0.1','--port','3000') -WorkingDirectory (Join-Path $repository 'apps/web') -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $runtime 'web.log') -RedirectStandardError (Join-Path $runtime 'web-error.log')
    Wait-ForHttp 'http://127.0.0.1:3000/' 'Web'
    [pscustomobject]@{ Web = 'http://127.0.0.1:3000'; WebPid = $web.Id; ApiPid = $api.Id; IamPid = $iam.Id; Logs = $runtime }
} finally {
    Pop-Location
}
