@echo off
chcp 65001 >nul
echo ========================================
echo   基金分析系统 - 一键启动
echo ========================================
echo.

:: 1. 同步小程序服务器 IP
echo [1/3] 同步小程序服务器地址...
cd /d D:\Cursor_code\fund-analysis-miniapp
node sync-server.js
echo.

:: 2. 启动后端
echo [2/3] 启动后端服务 (端口 8080)...
cd /d D:\Cursor_code\fund-analysis
start "基金分析-后端" cmd /k "mvnw.cmd spring-boot:run"

:: 3. 启动前端
echo [3/3] 启动前端服务 (端口 3000)...
cd /d D:\Cursor_code\fund-analysis\frontend
start "基金分析-前端" cmd /k "npm run dev"

echo.
echo ========================================
echo   启动完成！
echo   后端: http://localhost:8080
echo   前端: http://localhost:3000
echo   请在微信开发者工具中重新编译小程序
echo ========================================
pause
