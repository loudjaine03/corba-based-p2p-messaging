@echo off
REM Starts 4 peers on this computer, each in its own window:
REM   loudjaine -> http://127.0.0.1:8001
REM   user1     -> http://127.0.0.1:8002
REM   user2     -> http://127.0.0.1:8003
REM   user3     -> http://127.0.0.1:8004
cd /d "%~dp0\.."
start "DirectTalk loudjaine" cmd /k scripts\run-peer.bat loudjaine 7001 8001 --host 127.0.0.1
start "DirectTalk user1"     cmd /k scripts\run-peer.bat user1     7002 8002 --host 127.0.0.1
start "DirectTalk user2"     cmd /k scripts\run-peer.bat user2     7003 8003 --host 127.0.0.1
start "DirectTalk user3"     cmd /k scripts\run-peer.bat user3     7004 8004 --host 127.0.0.1
echo Started. Open http://127.0.0.1:8001  :8002  :8003  :8004
