@echo off
chcp 65001 >nul
echo ========================================
echo   同步小程序服务器地址
echo ========================================
echo.

:: 运行 sync-server.js 获取本机 IP 并写入配置
cd /d D:\Cursor_code\fund-analysis-miniapp
node sync-server.js

echo.
echo ========================================
echo 完成！请在微信开发者工具中重新编译小程序
echo ========================================
pause
