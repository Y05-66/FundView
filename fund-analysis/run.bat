@echo off
echo ========================================
echo   基金分析系统 - Fund Analysis System
echo ========================================
echo.

echo [1/2] Compiling backend...
call mvnw.cmd clean compile -q
if %ERRORLEVEL% neq 0 (
    echo Compilation failed!
    pause
    exit /b 1
)
echo Backend compilation successful!

echo.
echo [2/2] Starting backend application...
echo.
echo Backend API: http://localhost:8080
echo API Docs:    http://localhost:8080/doc.html
echo.
echo ========================================
echo   前端访问方式:
echo   1. 启动 Nginx: cd nginx\nginx-1.26.2 && start.bat
echo   2. 访问: http://localhost
echo ========================================
echo.
call mvnw.cmd spring-boot:run
