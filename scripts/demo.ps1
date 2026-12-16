# Demonstracao de ponta a ponta. Requer "docker compose up -d" e o arquivo .env preenchido.
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)

# 127.0.0.1 em vez de localhost: no Windows, localhost tenta IPv6 antes e atrasa cada chamada
$ApiUrl = 'http://127.0.0.1:8080'
$DemoUrl = 'http://127.0.0.1:8081/demo'
$Namespace = 'demo'
$Environment = 'dev'
$ApiService = 'config-service-api'
$DemoContainer = 'config-demo-app'
$WaitSeconds = 30

$settings = @{}
Get-Content .env | Where-Object { $_ -match '^\s*[A-Z_]+=' } | ForEach-Object {
    $name, $value = $_ -split '=', 2
    $settings[$name.Trim()] = $value.Trim()
}
$pair = '{0}:{1}' -f $settings.CONFIG_ADMIN_USERNAME, $settings.CONFIG_ADMIN_PASSWORD
$headers = @{ Authorization = 'Basic ' + [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($pair)) }

function Invoke-Api($Method, $Path, $Body, $ContentType = 'application/json') {
    $request = @{ Method = $Method; Uri = "$ApiUrl$Path"; Headers = $headers }
    if ($null -ne $Body) {
        $request.Body = [Text.Encoding]::UTF8.GetBytes($Body)
        $request.ContentType = "$ContentType; charset=utf-8"
    }
    Invoke-RestMethod @request
}

function Get-NamespaceId {
    $found = (Invoke-Api GET '/namespaces/list?size=100').data.content | Where-Object name -eq $Namespace
    if ($found) { return $found.id }
    (Invoke-Api POST '/namespaces/create' (@{ name = $Namespace } | ConvertTo-Json)).data.id
}

function Get-EnvironmentId($NamespaceId) {
    $found = (Invoke-Api GET "/namespaces/$NamespaceId/environments?size=100").data.content | Where-Object name -eq $Environment
    if ($found) { return $found.id }
    (Invoke-Api POST '/environment/create' (@{ name = $Environment; namespaceId = $NamespaceId } | ConvertTo-Json)).data.id
}

function Set-Config($EnvironmentId, $Key, $Value) {
    try {
        Invoke-Api POST '/data-config/create' (@{ key = $Key; value = $Value; environmentId = $EnvironmentId } | ConvertTo-Json) | Out-Null
    } catch {
        if ([int]$_.Exception.Response.StatusCode -ne 409) { throw }
        Invoke-Api PUT "/data-config/$Namespace/$Environment/configs/$Key" $Value 'text/plain' | Out-Null
    }
}

function Show-Demo($Title) {
    $state = Invoke-RestMethod $DemoUrl
    Write-Host ('{0,-38} {1}' -f $Title, ($state | ConvertTo-Json -Compress))
}

function Wait-Greeting($Expected) {
    $watch = [Diagnostics.Stopwatch]::StartNew()
    while ($watch.Elapsed.TotalSeconds -lt $WaitSeconds) {
        if ((Invoke-RestMethod $DemoUrl).greeting -eq $Expected) { return $watch.ElapsedMilliseconds }
        Start-Sleep -Milliseconds 100
    }
    throw "A demo nao recebeu o valor '$Expected' em $WaitSeconds s"
}

$startedAt = docker inspect -f '{{.State.StartedAt}}' $DemoContainer
$environmentId = Get-EnvironmentId (Get-NamespaceId)
Show-Demo '1. Antes'

$greeting = "Promocao $(Get-Date -Format HH:mm:ss)"
Set-Config $environmentId 'demo.max-items' '25'
Set-Config $environmentId 'demo.new-checkout' 'true'
Set-Config $environmentId 'demo.greeting' $greeting
$elapsed = Wait-Greeting $greeting
Show-Demo "2. Valores criados (em $elapsed ms)"

$updated = "Atualizado $(Get-Date -Format HH:mm:ss)"
Set-Config $environmentId 'demo.greeting' $updated
$elapsed = Wait-Greeting $updated
Show-Demo "3. Valor alterado (em $elapsed ms)"

docker compose stop $ApiService
Show-Demo '4. API desligada'
Show-Demo '5. API desligada, nova chamada'

docker compose start $ApiService
do { Start-Sleep -Seconds 2 } until ((docker inspect -f '{{.State.Health.Status}}' $ApiService) -eq 'healthy')

Invoke-Api DELETE "/data-config/$Namespace/$Environment/configs/demo.greeting" | Out-Null
Start-Sleep -Seconds 3
Show-Demo '6. API religada, saudacao excluida'

if ((docker inspect -f '{{.State.StartedAt}}' $DemoContainer) -ne $startedAt) { throw 'A app demo foi reiniciada' }
Write-Host "A app demo nao foi reiniciada (iniciada em $startedAt)."
