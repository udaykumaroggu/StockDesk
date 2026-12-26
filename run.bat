@echo off
setlocal
cd /d "%~dp0"
where java >nul 2>&1
if errorlevel 1 (
  echo Java not found. Install JDK 17 or later and add Java to PATH.
  pause
  exit /b 1
)
where mvn >nul 2>&1
if errorlevel 1 (
  echo Maven not found. Install Apache Maven and add its bin folder to PATH.
  pause
  exit /b 1
)
echo Building StockDesk...
call mvn -q clean package
if errorlevel 1 (
  echo Build failed. Check the error above.
  pause
  exit /b 1
)
java -jar target\stockdesk.jar %*
if errorlevel 1 pause
endlocal
