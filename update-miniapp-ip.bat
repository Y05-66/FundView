@echo off
chcp 65001 >nul

:: Sync miniapp server IP
cd /d D:\Cursor_code\fund-analysis-miniapp
node sync-server.js

echo.
echo Done! Recompile miniapp in WeChat DevTools.
pause
