@echo off
echo.
echo ========================================
echo   FundView - Stopping...
echo ========================================
echo.

:: Kill backend (port 8080)
for /f "tokens=5" %%a in ('netstat -ano ^| findstr ":8080" ^| findstr "LISTEN"') do (
    taskkill /F /PID %%a >nul 2>&1 && echo   Backend stopped (PID: %%a)
)

:: Kill frontend (port 3000)
for /f "tokens=5" %%a in ('netstat -ano ^| findstr ":3000" ^| findstr "LISTEN"') do (
    taskkill /F /PID %%a >nul 2>&1 && echo   Frontend stopped (PID: %%a)
)

:: Clean PID files
set "LOG_DIR=%~dp0logs"
if exist "%LOG_DIR%\backend.pid" del "%LOG_DIR%\backend.pid" >nul 2>&1
if exist "%LOG_DIR%\frontend.pid" del "%LOG_DIR%\frontend.pid" >nul 2>&1

echo.
echo   All services stopped.
echo.
timeout /t 2 /nobreak >nul
