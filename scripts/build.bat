@echo off
REM Builds the web UI and the Java peer service.
cd /d "%~dp0\.."
echo == Building web UI ==
pushd frontend
call npm install || exit /b 1
call npm run build || exit /b 1
popd
echo == Building peer service (runs all tests) ==
pushd backend
call mvn package || exit /b 1
popd
echo Done: backend\target\directtalk-peer.jar and frontend\dist\
