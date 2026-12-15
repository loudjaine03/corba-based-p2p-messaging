@echo off
REM Starts one peer.  Usage: scripts\run-peer.bat <name> <ws-port> <ui-port> [more options]
REM Example:            scripts\run-peer.bat loudjaine 7001 8001
cd /d "%~dp0\.."
set NAME=%1
set WS=%2
set UI=%3
if "%NAME%"=="" (echo Usage: run-peer.bat name ws-port ui-port & exit /b 1)
if "%WS%"=="" set WS=7001
if "%UI%"=="" set UI=8001
shift & shift & shift
java -jar backend\target\directtalk-peer.jar --name %NAME% --ws-port %WS% --ui-port %UI% --ui-dir frontend\dist --data-dir data\%NAME% %1 %2 %3 %4 %5 %6 %7 %8 %9
