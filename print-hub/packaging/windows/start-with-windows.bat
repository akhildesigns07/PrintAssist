@echo off
setlocal EnableExtensions
title Chithira Print Hub - start with Windows
rem ===========================================================================
rem  Runs the Print Hub in the background whenever this PC starts, with no
rem  window and nobody logged in. Uses Windows Task Scheduler, so no extra
rem  program and no Print Hub.exe are needed.
rem
rem  Put this file in the folder that holds print-hub.jar, for example
rem      C:\PrintHub\print-hub.jar
rem      C:\PrintHub\config\application.yml          optional settings
rem      C:\PrintHub\config\application.properties   spring.datasource.password=...
rem  then double-click it. It asks for administrator rights by itself.
rem
rem  Java 17 or newer must be installed, or a runtime folder must sit next to the jar.
rem
rem  Other actions, from a Command Prompt in this folder:
rem      start-with-windows.bat restart     restart after changing config
rem      start-with-windows.bat stop        stop it until the next restart of the PC
rem      start-with-windows.bat status      is it running?
rem      start-with-windows.bat uninstall   stop it and no longer start it with Windows
rem
rem  Log file: logs\print-hub.log in this folder.
rem ===========================================================================

net session >nul 2>&1
if errorlevel 1 (
  echo Asking for administrator rights...
  if "%~1"=="" (
    powershell -NoProfile -Command "Start-Process -FilePath '%~f0' -Verb RunAs"
  ) else (
    powershell -NoProfile -Command "Start-Process -FilePath '%~f0' -ArgumentList '%~1' -Verb RunAs"
  )
  exit /b
)

set "HUB_SCRIPT=%~f0"
set "HUB_MODE=%~1"
rem The rest of this file below the marker line is PowerShell, run from here.
powershell -NoProfile -ExecutionPolicy Bypass -Command "$text = [IO.File]::ReadAllText($env:HUB_SCRIPT); $marker = '#' + 'POWERSHELL-PART'; Invoke-Expression $text.Substring($text.IndexOf($marker) + $marker.Length)"
echo.
pause
exit /b

#POWERSHELL-PART
$ErrorActionPreference = 'Stop'
$taskName = 'Chithira Print Hub'
$baseFolder = Split-Path -Parent $env:HUB_SCRIPT
$mode = "$env:HUB_MODE".Trim().ToLower()
if ($mode -eq '') { $mode = 'install' }
$logFile = Join-Path $baseFolder 'logs\print-hub.log'

function Get-HubPort {
    # first "port:" line in config\application.yml (the server port), else 8080
    $configFile = Join-Path $baseFolder 'config\application.yml'
    if (Test-Path $configFile) {
        foreach ($line in Get-Content $configFile) {
            if ($line -match '^\s+port:\s*(\d+)\s*$') { return [int]$Matches[1] }
        }
    }
    return 8080
}

function Test-HubListening([int]$port) {
    $client = New-Object Net.Sockets.TcpClient
    try { $client.Connect('localhost', $port); return $true } catch { return $false } finally { $client.Close() }
}

function Get-HubProcesses {
    Get-CimInstance Win32_Process -Filter "Name='javaw.exe' OR Name='java.exe'" |
        Where-Object { $_.CommandLine -and $_.CommandLine.Contains($baseFolder) -and $_.CommandLine.Contains('print-hub') }
}

function Stop-Hub {
    if (Get-ScheduledTask -TaskName $taskName -ErrorAction SilentlyContinue) {
        Stop-ScheduledTask -TaskName $taskName -ErrorAction SilentlyContinue
    }
    # Java started by the task can outlive the task, so end it by its folder too
    foreach ($process in Get-HubProcesses) { Stop-Process -Id $process.ProcessId -Force -ErrorAction SilentlyContinue }
    Start-Sleep -Seconds 2
}

function Get-JavaMajorVersion([string]$javawPath) {
    $javaExe = Join-Path (Split-Path -Parent $javawPath) 'java.exe'
    if (-not (Test-Path $javaExe)) { return 0 }
    $ErrorActionPreference = 'Continue'
    $versionText = (& $javaExe -version 2>&1 | Out-String)
    if ($versionText -match 'version "(\d+)') { return [int]$Matches[1] }
    return 0
}

function Find-Javaw {
    $candidates = @()
    $candidates += Join-Path $baseFolder 'runtime\bin\javaw.exe'
    if ($env:JAVA_HOME) { $candidates += Join-Path $env:JAVA_HOME 'bin\javaw.exe' }
    $onPath = Get-Command javaw.exe -ErrorAction SilentlyContinue
    if ($onPath) { $candidates += $onPath.Source }
    foreach ($vendorFolder in 'Eclipse Adoptium', 'Java', 'Microsoft', 'Zulu', 'Amazon Corretto', 'BellSoft') {
        $folder = Join-Path $env:ProgramFiles $vendorFolder
        if (Test-Path $folder) {
            $candidates += Get-ChildItem $folder -Directory | Sort-Object Name -Descending |
                ForEach-Object { Join-Path $_.FullName 'bin\javaw.exe' }
        }
    }
    foreach ($candidate in $candidates) {
        if ((Test-Path $candidate) -and ((Get-JavaMajorVersion $candidate) -ge 17)) { return $candidate }
    }
    return $null
}

function Find-HubJar {
    foreach ($candidate in (Join-Path $baseFolder 'print-hub.jar'), (Join-Path $baseFolder 'app\print-hub.jar')) {
        if (Test-Path $candidate) { return $candidate }
    }
    $anyJar = Get-ChildItem $baseFolder -Filter 'print-hub*.jar' -File -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($anyJar) { return $anyJar.FullName }
    return $null
}

function Show-LogTail {
    if (Test-Path $logFile) {
        Write-Host ''
        Write-Host "Last lines of $logFile :"
        Get-Content $logFile -Tail 25 | ForEach-Object { Write-Host "   $_" }
    }
}

function Wait-ForHub([int]$port) {
    Write-Host "Waiting for the Print Hub on port $port (up to 3 minutes)..."
    for ($second = 0; $second -lt 180; $second += 3) {
        if (Test-HubListening $port) { return $true }
        if (-not (Get-HubProcesses)) {
            Start-Sleep -Seconds 3
            if (-not (Get-HubProcesses) -and -not (Test-HubListening $port)) { return $false }
        }
        Start-Sleep -Seconds 3
    }
    return $false
}

function Start-AndReport {
    $port = Get-HubPort
    Start-ScheduledTask -TaskName $taskName
    if (Wait-ForHub $port) {
        Write-Host ''
        Write-Host 'The Print Hub is running.'
        Write-Host "   On this PC:    http://localhost:$port"
        Write-Host "   On other PCs:  http://THIS-PC-IP:$port   (find the IP with: ipconfig)"
        $firstLogin = Join-Path $baseFolder 'FIRST-LOGIN.txt'
        if (Test-Path $firstLogin) { Start-Process notepad.exe $firstLogin }
        Start-Process "http://localhost:$port"
    } else {
        Write-Host ''
        Write-Host 'The Print Hub did not start. Most often: PostgreSQL is not running, or the database'
        Write-Host 'password in config\application.properties is wrong. Details are in the log:'
        Show-LogTail
    }
}

switch ($mode) {

    'install' {
        if (Get-Service -Name 'PrintHub' -ErrorAction SilentlyContinue) {
            Write-Host 'The Print Hub is already installed as a Windows service (install-service.bat).'
            Write-Host 'Run uninstall-service.bat as administrator first, so the two do not fight over the port.'
            exit 1
        }
        $jarPath = Find-HubJar
        if (-not $jarPath) {
            Write-Host "print-hub.jar was not found in $baseFolder"
            Write-Host 'Put this file in the same folder as print-hub.jar (from print-hub\target after mvn package).'
            exit 1
        }
        $javawPath = Find-Javaw
        if (-not $javawPath) {
            Write-Host 'Java 17 or newer was not found.'
            Write-Host 'Install Java 21 (for example Eclipse Temurin from https://adoptium.net) and run this again.'
            exit 1
        }
        Write-Host "Program: $jarPath"
        Write-Host "Java:    $javawPath"

        New-Item -ItemType Directory -Force -Path (Join-Path $baseFolder 'logs') | Out-Null
        New-Item -ItemType Directory -Force -Path (Join-Path $baseFolder 'config') | Out-Null
        if (-not (Test-Path (Join-Path $baseFolder 'config\application.properties'))) {
            Write-Host ''
            Write-Host 'NOTE: config\application.properties is missing, so the database login built into'
            Write-Host '      the program is used. If the hub cannot reach PostgreSQL, create that file with:'
            Write-Host '          spring.datasource.username=postgres'
            Write-Host '          spring.datasource.password=YOUR-POSTGRES-PASSWORD'
            Write-Host ''
        }

        Stop-Hub

        # Full paths everywhere: a task started at boot runs from C:\Windows\System32.
        # Hikari keeps retrying the database for 5 minutes, so a PostgreSQL that starts late is fine.
        $slashFolder = $baseFolder -replace '\\', '/'
        $quote = [char]34
        $javaArguments = '-Xmx1g -Dfile.encoding=UTF-8 ' +
            '-Dspring.datasource.hikari.initialization-fail-timeout=300000 ' +
            $quote + '-Dspring.config.additional-location=optional:file:' + $slashFolder + '/config/' + $quote + ' ' +
            $quote + '-Dlogging.file.name=' + $slashFolder + '/logs/print-hub.log' + $quote + ' ' +
            '-jar ' + $quote + $jarPath + $quote

        $action = New-ScheduledTaskAction -Execute $javawPath -Argument $javaArguments -WorkingDirectory $baseFolder
        $trigger = New-ScheduledTaskTrigger -AtStartup
        $trigger.Delay = 'PT30S'
        # ExecutionTimeLimit zero = never stopped by Windows (the default would stop it after 3 days)
        $settings = New-ScheduledTaskSettingsSet -ExecutionTimeLimit ([TimeSpan]::Zero) `
            -RestartCount 5 -RestartInterval (New-TimeSpan -Minutes 1) `
            -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -StartWhenAvailable -MultipleInstances IgnoreNew
        $principal = New-ScheduledTaskPrincipal -UserId 'SYSTEM' -LogonType ServiceAccount -RunLevel Highest
        Register-ScheduledTask -TaskName $taskName -Action $action -Trigger $trigger -Settings $settings `
            -Principal $principal -Description 'Chithira Print Hub web application (runs in the background).' -Force | Out-Null
        Write-Host "Registered '$taskName' to start with Windows."

        $port = Get-HubPort
        Get-NetFirewallRule -DisplayName $taskName -ErrorAction SilentlyContinue | Remove-NetFirewallRule
        New-NetFirewallRule -DisplayName $taskName -Direction Inbound -Action Allow -Protocol TCP `
            -LocalPort $port -Profile Private | Out-Null
        Write-Host "Firewall: port $port open on Private networks (Windows must treat the shop network as Private)."
        Write-Host ''

        Start-AndReport
    }

    'restart' {
        if (-not (Get-ScheduledTask -TaskName $taskName -ErrorAction SilentlyContinue)) {
            Write-Host 'Not installed yet: double-click start-with-windows.bat first.'
            exit 1
        }
        Write-Host 'Stopping the Print Hub...'
        Stop-Hub
        Start-AndReport
    }

    'stop' {
        Stop-Hub
        Write-Host 'Stopped. It starts again when the PC restarts (or run: start-with-windows.bat restart).'
    }

    'status' {
        $port = Get-HubPort
        $task = Get-ScheduledTask -TaskName $taskName -ErrorAction SilentlyContinue
        if ($task) { Write-Host "Start with Windows: yes (task state: $($task.State))" }
        else { Write-Host 'Start with Windows: no (not installed)' }
        if (Get-HubProcesses) { Write-Host 'Program running:    yes' } else { Write-Host 'Program running:    no' }
        if (Test-HubListening $port) { Write-Host "Web page:           http://localhost:$port answers" }
        else { Write-Host "Web page:           nothing on port $port" }
        Show-LogTail
    }

    'uninstall' {
        Stop-Hub
        Unregister-ScheduledTask -TaskName $taskName -Confirm:$false -ErrorAction SilentlyContinue
        Get-NetFirewallRule -DisplayName $taskName -ErrorAction SilentlyContinue | Remove-NetFirewallRule
        Write-Host 'Removed: the Print Hub no longer starts with Windows. Your data stays in PostgreSQL.'
    }

    default {
        Write-Host "Unknown action '$mode'. Use: install (default), restart, stop, status or uninstall."
        exit 1
    }
}
