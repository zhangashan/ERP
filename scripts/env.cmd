@echo off
REM ============================================================================
REM Smart ERP - Windows 本机 JDK 17 / MySQL 8 / Maven 环境变量切换脚本
REM 适配本机 G:\devenv 开发环境（仅作用于当前终端，不修改系统全局 JDK 8）
REM ============================================================================

set "FOUND_JDK="
set "FOUND_MYSQL="
set "FOUND_MAVEN="

if exist "G:\devenv\jdk-17\bin\java.exe" set "FOUND_JDK=G:\devenv\jdk-17"
if not defined FOUND_JDK (
  for /d %%D in ("G:\devenv\jdk*17*" "G:\devenv\zulu*17*" "G:\devenv\temurin*17*" "G:\devenv\openjdk*17*") do (
    if exist "%%~fD\bin\java.exe" set "FOUND_JDK=%%~fD"
  )
)

for /d %%D in ("G:\devenv\mysql*" "G:\devenv\MySQL*") do (
  if exist "%%~fD\bin\mysql.exe" set "FOUND_MYSQL=%%~fD\bin"
)

for /d %%D in ("G:\devenv\apache-maven*" "G:\devenv\maven*") do (
  if exist "%%~fD\bin\mvn.cmd" set "FOUND_MAVEN=%%~fD\bin"
)

if defined FOUND_JDK (
  set "JAVA_HOME=%FOUND_JDK%"
  set "PATH=%FOUND_JDK%\bin;%PATH%"
)
if defined FOUND_MYSQL set "PATH=%FOUND_MYSQL%;%PATH%"
if defined FOUND_MAVEN set "PATH=%FOUND_MAVEN%;%PATH%"

set "FOUND_JDK="
set "FOUND_MYSQL="
set "FOUND_MAVEN="

echo [Smart ERP] Environment configured:
where java >nul 2>&1 && java -version
where mvn >nul 2>&1 && mvn -version
where mysql >nul 2>&1 && mysql --version
