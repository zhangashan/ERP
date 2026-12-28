#Requires -Version 5.1
<#
.SYNOPSIS
    Smart ERP - Windows 本机 MySQL 8 一键初始化与重置脚本
.EXAMPLE
    .\scripts\init-mysql.ps1
    .\scripts\init-mysql.ps1 -Reset -DbUser root -DbPassword "your_password"
#>
param(
    [string]$DbHost = "127.0.0.1",
    [int]$DbPort = 3306,
    [string]$DbName = "smart_erp",
    [string]$DbUser = "smart_erp_user",
    [string]$DbPassword = "SmartErp@2026",
    [switch]$Reset
)

$ErrorActionPreference = "Stop"
$RootDir = Split-Path -Parent $PSScriptRoot
$SchemaFile = Join-Path $RootDir "database\schema.mysql.sql"
$SeedFile   = Join-Path $RootDir "database\seed.sql"

$MysqlCmd = Get-Command mysql -ErrorAction SilentlyContinue
if (-not $MysqlCmd) {
    $Candidate = Get-ChildItem -Path "G:\devenv" -Filter "mysql.exe" -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($Candidate) {
        $MysqlExe = $Candidate.FullName
    } else {
        throw "未找到 mysql.exe，请先运行 scripts\env.cmd 或将 MySQL 8 bin 目录加入 PATH。"
    }
} else {
    $MysqlExe = $MysqlCmd.Source
}

$env:MYSQL_PWD = $DbPassword

if ($Reset) {
    Write-Host "[WARN] 重置模式：重建数据库 $DbName ..." -ForegroundColor Yellow
    & $MysqlExe -h $DbHost -P $DbPort -u $DbUser -e "DROP DATABASE IF EXISTS ``$DbName``; CREATE DATABASE ``$DbName`` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
} else {
    & $MysqlExe -h $DbHost -P $DbPort -u $DbUser -e "CREATE DATABASE IF NOT EXISTS ``$DbName`` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
}

Write-Host "[STEP 1/2] 执行标准 MySQL 8 DDL: $SchemaFile" -ForegroundColor Cyan
Get-Content -Raw -Encoding UTF8 $SchemaFile | & $MysqlExe -h $DbHost -P $DbPort -u $DbUser --default-character-set=utf8mb4 $DbName

Write-Host "[STEP 2/2] 导入幂等种子数据: $SeedFile" -ForegroundColor Cyan
Get-Content -Raw -Encoding UTF8 $SeedFile | & $MysqlExe -h $DbHost -P $DbPort -u $DbUser --default-character-set=utf8mb4 $DbName

Write-Host "[DONE] Smart ERP 数据库 $DbName 初始化完成！" -ForegroundColor Green
