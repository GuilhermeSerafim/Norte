param(
    [ValidateNotNullOrEmpty()]
    [string] $Serial
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$artifacts = @(
    'api\target\norte-api-0.1.0.jar'
    'android\build\outputs\apk\debug\Norte-debug.apk'
    'android\simulador\build\outputs\apk\debug\simulador-debug.apk'
)
$missing = @($artifacts | Where-Object {
    !(Test-Path -LiteralPath (Join-Path $root $_) -PathType Leaf)
})
if ($missing.Count) {
    throw "Artefatos ausentes ($($missing -join ', ')). Compile o projeto conforme o README."
}
$jar, $reader, $simulator = $artifacts | ForEach-Object { Join-Path $root $_ }

$adbCommand = Get-Command adb.exe -ErrorAction SilentlyContinue
$adb = if ($adbCommand) { $adbCommand.Source } else {
    @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, (Join-Path $env:LOCALAPPDATA 'Android\Sdk'),
        (Join-Path $env:LOCALAPPDATA 'SinalBuild\sdk')) |
        Where-Object { $_ } | ForEach-Object { Join-Path $_ 'platform-tools\adb.exe' } |
        Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } | Select-Object -First 1
}
if (!$adb) { throw 'Instale Android Platform Tools e disponibilize adb.exe no PATH ou em ANDROID_HOME.' }

if (!$Serial) {
    $devices = & $adb devices
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao listar dispositivos com o ADB.' }
    $available = @($devices | ForEach-Object {
        if ($_ -match '^(\S+)\s+device\s*$') { $Matches[1] }
    })
    if (!$available.Count) { throw 'Nenhum Android autorizado. Reconecte o aparelho e aceite a depuracao.' }
    if ($available.Count -gt 1) {
        throw "Ha mais de uma conexao. Execute com -Serial seguido de um destes identificadores: $($available -join ', ')"
    }
    $Serial = $available[0]
}

function Invoke-Phone {
    & $adb -s $Serial @args
    if ($LASTEXITCODE -ne 0) { throw "Falha do ADB ($($args[0])). Confira a conexao e a autorizacao do dispositivo." }
}

function Get-PreviousMapping {
    $rule = Invoke-Phone reverse --list | Select-String '^\S+\s+tcp:8080\s+(\S+)\s*$' | Select-Object -First 1
    if ($rule) { $rule.Matches[0].Groups[1].Value }
}

# USB and Wi-Fi can share the device's reverse mappings under different ADB serials.
$mutex = [Threading.Mutex]::new($false, 'Global\NortePilot')

$locked = $false
$server = $null
$linked = $false
try {
    try { $locked = $mutex.WaitOne(0) } catch [Threading.AbandonedMutexException] { $locked = $true }
    if (!$locked) { throw 'Ja existe uma sessao do Norte aberta neste PC.' }
    if ((Invoke-Phone get-state) -ne 'device') { throw 'Selecione um dispositivo Android autorizado.' }

    $java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' }
    if (!$java -or !(Test-Path -LiteralPath $java -PathType Leaf)) {
        # The Oracle PATH shim can spawn a child. Resolve the actual JVM for cleanup.
        $javaHome = cmd.exe /d /c 'java -XshowSettings:properties -version 2>&1' |
            Select-String '^\s*java\.home\s*=\s*(.+?)\s*$' | Select-Object -First 1
        if (!$javaHome) { throw 'Instale Java 21 ou superior e configure JAVA_HOME ou o PATH.' }
        $java = Join-Path $javaHome.Matches[0].Groups[1].Value 'bin\java.exe'
    }
    $portCheck = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, 0)
    $portCheck.Start()
    try { $port = $portCheck.LocalEndpoint.Port } finally { $portCheck.Stop() }
    $target = "tcp:$port"
    $serverArgs = @('-Xmx384m', '-jar', ('"{0}"' -f $jar), "--server.port=$port", '--server.address=127.0.0.1')

    $server = Start-Process -FilePath $java -ArgumentList $serverArgs -WorkingDirectory $root -PassThru -WindowStyle Hidden
    Write-Host 'Iniciando o servidor local do piloto...'
    $limit = (Get-Date).AddMinutes(2)
    while ($true) {
        if ($server.HasExited) { throw 'O servidor encerrou durante a inicializacao. Confira a versao do Java e o JAR.' }
        $listeners = Get-NetTCPConnection -LocalAddress '127.0.0.1' -LocalPort $port -State Listen -ErrorAction SilentlyContinue
        if ($listeners.OwningProcess -contains $server.Id) { break }
        if ($listeners) { throw "A porta local $port foi ocupada por outro processo." }
        if ((Get-Date) -gt $limit) { throw 'O servidor ficou indisponivel por dois minutos.' }
        Start-Sleep -Milliseconds 250
    }

    $previous = Get-PreviousMapping
    $linked = $true
    Invoke-Phone reverse tcp:8080 $target | Out-Null
    Invoke-Phone install -r $reader
    Invoke-Phone install -r $simulator
    Invoke-Phone shell am start -W -n br.com.norte.simulador/.OffersActivity
    Write-Host "Servidor em http://127.0.0.1:$port (PID $($server.Id))."
    Write-Host 'No Android, abra o Norte, inicie a leitura e compartilhe o simulador.'
    Write-Host 'Mantenha o ADB conectado. Pressione Ctrl+C para encerrar a bancada.'
    while (!$server.HasExited) { Start-Sleep -Seconds 1 }
} finally {
    try {
        if ($linked -and (Get-PreviousMapping) -eq $target) {
            if ($previous) {
                Invoke-Phone reverse tcp:8080 $previous | Out-Null
            } else {
                Invoke-Phone reverse --remove tcp:8080 | Out-Null
            }
        }
    } finally {
        try {
            if ($server) {
                if (!$server.HasExited) { $server.Kill() }
                $server.WaitForExit()
                $server.Dispose()
            }
        } finally {
            try {
                if ($locked) { $mutex.ReleaseMutex() }
            } finally {
                $mutex.Dispose()
            }
        }
    }
}
