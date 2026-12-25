@echo off
setlocal
cd /d "%~dp0"
set "JAVA=java.exe"
if exist "%APPDATA%\.minecraft\runtime\java-runtime-delta\bin\java.exe" set "JAVA=%APPDATA%\.minecraft\runtime\java-runtime-delta\bin\java.exe"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA=%JAVA_HOME%\bin\java.exe"
echo TaCZ Manhunt - Minecraft 1.21.1 - Please use Java 21
"%JAVA%" -version
"%JAVA%" @user_jvm_args.txt @libraries/net/neoforged/neoforge/21.1.268/win_args.txt nogui %*
set "CODE=%ERRORLEVEL%"
if not "%MANHUNT_NO_PAUSE%"=="1" pause
exit /b %CODE%
