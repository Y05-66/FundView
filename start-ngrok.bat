@echo off
chcp 65001 >nul
echo ========================================
echo   启动 ngrok 隧道（免费方案）
echo ========================================
echo.
echo 首次使用需要注册: https://dashboard.ngrok.com/signup
echo 注册后获取 authtoken: https://dashboard.ngrok.com/get-started/your-authtoken
echo.
echo 如果还没安装 ngrok，请先下载: https://ngrok.com/download
echo 解压后把 ngrok.exe 放到 D:\ngrok\ 目录下
echo.

:: 检查 ngrok 是否存在
if not exist "D:\ngrok\ngrok.exe" (
    echo [错误] 未找到 ngrok.exe
    echo 请从 https://ngrok.com/download 下载，放到 D:\ngrok\ 目录
    pause
    exit /b 1
)

:: 检查是否已配置 authtoken
D:\ngrok\ngrok.exe config check 2>nul
if errorlevel 1 (
    echo [提示] 请先配置 authtoken：
    echo D:\ngrok\ngrok.exe config add-authtoken 你的token
    echo.
    pause
    exit /b 1
)

echo 正在启动隧道，映射本地 8080 端口...
echo 启动后会显示一个公网地址，类似: https://xxxx.ngrok-free.app
echo 把这个地址填入小程序的服务器配置中
echo.
echo 按 Ctrl+C 停止隧道
echo ========================================
echo.

D:\ngrok\ngrok.exe http 8080
