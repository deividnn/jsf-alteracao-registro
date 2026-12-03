<#
.SYNOPSIS
    Script idempotente de instalação e verificação de pré-requisitos no Windows (JDK 25 LTS e Kiri).
.DESCRIPTION
    Verifica e instala o Eclipse Temurin JDK 25 via winget, configura JAVA_HOME e instala o Kiri
    consultando o manifesto oficial em https://runkiri.com/downloads.js.
    Use -SkipInstall para apenas validar o ambiente sem instalar nada.
#>
param(
    # Quando informado, pula etapas de instalação e executa apenas a verificação do ambiente.
    [switch]$SkipInstall
)

# Interrompe a execução em caso de erro de cmdlets PowerShell.
$ErrorActionPreference = "Stop"

# Executa um comando nativo isolando saída em stderr (comum em java -version no PowerShell 5.1).
function Invoke-NativeCommand {
    param(
        [Parameter(Mandatory = $true)]
        [string]$FilePath,
        [string[]]$Arguments = @()
    )
    $previousPreference = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        $output = & $FilePath @Arguments 2>&1
        $exitCode = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previousPreference
    }
    return [PSCustomObject]@{
        ExitCode = $exitCode
        Output   = ($output | Out-String).Trim()
    }
}

# Detecta a versão principal do Java instalada atualmente no PATH ou em JAVA_HOME.
function Get-InstalledJavaMajorVersion {
    $javaCmd = Get-Command java -ErrorAction SilentlyContinue
    if (-not $javaCmd -and $env:JAVA_HOME) {
        $candidate = Join-Path $env:JAVA_HOME "bin\java.exe"
        if (Test-Path $candidate) {
            $javaCmd = Get-Item $candidate
        }
    }
    if (-not $javaCmd) {
        return $null
    }
    $javaPath = if ($javaCmd.Source) { $javaCmd.Source } else { $javaCmd.FullName }
    $result = Invoke-NativeCommand -FilePath $javaPath -Arguments @("-version")
    if ($result.ExitCode -ne 0) {
        return $null
    }
    if ($result.Output -match 'version "(\d+)') {
        return [int]$Matches[1]
    }
    return $null
}

# Localiza a pasta de instalação do Temurin JDK 25 e configura JAVA_HOME na sessão e no usuário.
function Set-JavaHomeForJdk25 {
    $searchRoots = @(
        "C:\Program Files\Eclipse Adoptium",
        "C:\Program Files\Java"
    )
    foreach ($root in $searchRoots) {
        if (Test-Path $root) {
            $jdkDir = Get-ChildItem -Path $root -Directory -Filter "jdk-25*" |
                Sort-Object Name -Descending |
                Select-Object -First 1
            if ($jdkDir) {
                $env:JAVA_HOME = $jdkDir.FullName
                if (-not $SkipInstall) {
                    [Environment]::SetEnvironmentVariable("JAVA_HOME", $jdkDir.FullName, "User")
                }
                $binPath = Join-Path $jdkDir.FullName "bin"
                if ($env:PATH -notlike "*$binPath*") {
                    $env:PATH = "$binPath;$env:PATH"
                }
                Write-Host "[OK] JAVA_HOME configurado para: $($jdkDir.FullName)" -ForegroundColor Green
                return
            }
        }
    }
}

# Instala o Eclipse Temurin JDK 25 via winget caso ainda não esteja presente.
function Ensure-Jdk25 {
    $major = Get-InstalledJavaMajorVersion
    if ($major -ge 25) {
        Write-Host "[OK] JDK $major já está instalado." -ForegroundColor Green
        Set-JavaHomeForJdk25
        return
    }

    if ($SkipInstall) {
        throw "JDK 25 não encontrado (modo -SkipInstall ativo)."
    }

    Write-Host "[INFO] Instalando Eclipse Temurin JDK 25 via winget..." -ForegroundColor Cyan
    $winget = Get-Command winget -ErrorAction SilentlyContinue
    if (-not $winget) {
        throw "winget não encontrado. Instale o App Installer na Microsoft Store ou instale o Temurin JDK 25 manualmente."
    }

    $installResult = Invoke-NativeCommand -FilePath "winget" -Arguments @(
        "install",
        "--id", "EclipseAdoptium.Temurin.25.JDK",
        "--exact",
        "--silent",
        "--accept-package-agreements",
        "--accept-source-agreements"
    )
    if ($installResult.ExitCode -ne 0) {
        throw "Falha ao instalar Temurin JDK 25 via winget: $($installResult.Output)"
    }

    Set-JavaHomeForJdk25
}

# Consulta o manifesto oficial do Kiri e instala o pacote MSI compatível com a arquitetura Windows.
function Ensure-Kiri {
    $kiriCmd = Get-Command kiri -ErrorAction SilentlyContinue
    $dockerCmd = Get-Command docker -ErrorAction SilentlyContinue
    if ($kiriCmd -or $dockerCmd) {
        Write-Host "[OK] CLI do Kiri/Docker já está disponível." -ForegroundColor Green
        return
    }

    if ($SkipInstall) {
        throw "Kiri não encontrado (modo -SkipInstall ativo)."
    }

    # Identifica a arquitetura do processador para selecionar o instalador MSI correto.
    $arch = if ($env:PROCESSOR_ARCHITECTURE -eq "ARM64") { "windows-arm64" } else { "windows-x86_64" }
    Write-Host "[INFO] Consultando manifesto oficial do Kiri para arquitetura $arch..." -ForegroundColor Cyan

    $manifestContent = (Invoke-WebRequest -Uri "https://runkiri.com/downloads.js" -UseBasicParsing).Content
    $pattern = "https://[^`"']+?$arch[^`"']*?\.msi"
    $match = [regex]::Match($manifestContent, $pattern)
    if (-not $match.Success) {
        throw "Não foi possível localizar o link de download do Kiri (.msi) para $arch em https://runkiri.com/downloads.js."
    }

    $downloadUrl = $match.Value
    $tempMsi = Join-Path $env:TEMP "kiri-setup-$arch.msi"
    Write-Host "[INFO] Baixando Kiri de $downloadUrl..." -ForegroundColor Cyan
    Invoke-WebRequest -Uri $downloadUrl -OutFile $tempMsi -UseBasicParsing

    Write-Host "[INFO] Instalando Kiri via msiexec..." -ForegroundColor Cyan
    $process = Start-Process -FilePath "msiexec.exe" -ArgumentList "/i", "`"$tempMsi`"", "/passive", "/norestart" -Wait -PassThru
    if ($process.ExitCode -ne 0) {
        throw "Falha ao instalar o Kiri (msiexec exit code: $($process.ExitCode))."
    }

    Write-Host "[OK] Kiri instalado com sucesso." -ForegroundColor Green
}

# Executa a sequência de instalação/verificação do ambiente.
Write-Host "=== Verificação de Ambiente (Windows) ===" -ForegroundColor Yellow
Ensure-Jdk25
Ensure-Kiri

# Exibe resumo final das ferramentas validadas.
$javaVersion = Invoke-NativeCommand -FilePath "java" -Arguments @("-version")
Write-Host "`n[INFO] Java ativo:`n$($javaVersion.Output)" -ForegroundColor Gray
Write-Host "`n[OK] Ambiente Windows pronto para compilar e executar o projeto com Kiri." -ForegroundColor Green
