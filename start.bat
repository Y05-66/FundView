@echo off
setlocal enabledelayedexpansion

set "ROOT_DIR=%~dp0"
set "BACKEND_DIR=%ROOT_DIR%fund-analysis"
set "FRONTEND_DIR=%ROOT_DIR%fund-analysis\frontend"
set "MINIAPP_DIR=%ROOT_DIR%fund-analysis-miniapp"
set "LOG_DIR=%ROOT_DIR%logs"

if not exist "%LOG_DIR%" mkdir "%LOG_DIR%"

echo ========================================
echo   FundView - Starting...
echo ========================================
echo.

:: Auto detect local IP
echo [Init] Detecting local IP...
set "LOCAL_IP="
for /f "tokens=2 delims=:" %%a in ('ipconfig ^| findstr /R "IPv4.*[0-9]*\.[0-9]*\.[0-9]*\.[0-9]*"') do (
    for /f "tokens=1" %%b in ("%%a") do (
        set "IP=%%b"
        if not "!IP:~0,4!"=="127." if not "!IP:~0,4!"=="169." (
            if "!IP:~0,8!"=="192.168." set "LOCAL_IP=!IP!"
            if "!IP:~0,3!"=="10." if not defined LOCAL_IP set "LOCAL_IP=!IP!"
        )
    )
)

if defined LOCAL_IP (
    echo       Local IP: %LOCAL_IP%
    :: Update miniapp server config via sync-server.js
    echo [Init] Syncing miniapp server IP...
    cd /d "%MINIAPP_DIR%" && node sync-server.js >nul 2>&1
    echo       Miniapp config updated
) else (
    echo       [Warning] No local IP found, using default config
)

:: Check ports
echo.
echo [Check] Checking ports...
netstat -ano | findstr ":8080.*LISTEN" >nul 2>&1
if not errorlevel 1 (
    echo       [Error] Port 8080 is in use. Run stop.bat first.
    pause & exit /b 1
)
netstat -ano | findstr ":3000.*LISTEN" >nul 2>&1
if not errorlevel 1 (
    echo       [Error] Port 3000 is in use. Run stop.bat first.
    pause & exit /b 1
)
echo       Ports OK

:: Start backend
echo.
echo [Start] Backend starting...
powershell -Command "Start-Process -FilePath 'cmd.exe' -ArgumentList '/c','cd /d \"%BACKEND_DIR%\" && call .\mvnw.cmd spring-boot:run > \"%LOG_DIR%\backend.log\" 2>&1' -WindowStyle Hidden"

:: Start frontend
echo [Start] Frontend starting...
powershell -Command "Start-Process -FilePath 'cmd.exe' -ArgumentList '/c','cd /d \"%FRONTEND_DIR%\" && npm run dev > \"%LOG_DIR%\frontend.log\" 2>&1' -WindowStyle Hidden"

:: Wait for services
echo.
echo [Wait] Waiting for services to be ready...
set /a "WAIT=0"
:wait_loop
timeout /t 2 /nobreak >nul
set /a "WAIT+=2"

:: Check backend
netstat -ano | findstr ":8080.*LISTEN" >nul 2>&1
if not errorlevel 1 (
    if not exist "%LOG_DIR%\backend.pid" (
        for /f "tokens=5" %%a in ('netstat -ano ^| findstr ":8080.*LISTEN"') do (
            echo %%a > "%LOG_DIR%\backend.pid"
            echo       Backend ready (PID: %%a)
        )
    )
)

:: Check frontend
netstat -ano | findstr ":3000.*LISTEN" >nul 2>&1
if not errorlevel 1 (
    if not exist "%LOG_DIR%\frontend.pid" (
        for /f "tokens=5" %%a in ('netstat -ano ^| findstr ":3000.*LISTEN"') do (
            echo %%a > "%LOG_DIR%\frontend.pid"
            echo       Frontend ready (PID: %%a)
        )
    )
)

:: Both ready?
if exist "%LOG_DIR%\backend.pid" if exist "%LOG_DIR%\frontend.pid" goto started

:: Timeout check
if %WAIT% geq 60 (
    echo       [Warning] Timeout after 60s, services may still be starting...
    goto show_status
)
goto wait_loop

:started
echo.
echo ========================================
echo   All services started!
echo.

:show_status
echo ========================================
echo   Backend:  http://localhost:8080
echo   Frontend: http://localhost:3000
echo   API Docs: http://localhost:8080/doc.html
echo   Logs:     logs\backend.log, logs\frontend.log
echo ========================================
echo.
echo   Run stop.bat to stop all services.
echo.
timeout /t 5 /nobreak >nul
