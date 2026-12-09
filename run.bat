@echo off
rem EchoDesk launcher (Windows). Build if the jar is missing, then run.
setlocal
cd /d "%~dp0"

rem --- 1) 端口已被占用时先提示，避免启动后才报错 ---
netstat -ano | findstr /R /C:":8000 .*LISTENING" >nul 2>&1
if not errorlevel 1 (
    echo [WARN] Port 8000 is already in use. Another instance may be running.
    echo        Find the PID:  netstat -ano ^| findstr :8000
    echo        Stop it:       taskkill /PID ^<pid^> /F
    echo.
    pause
)

rem --- 2) 没有可执行 jar 时编译 ---
if not exist "target\echodesk.jar" goto build
findstr /C:"Main-Class" "target\echodesk.jar" >nul 2>&1
if errorlevel 1 goto build
goto run

:build
echo [1/2] Building jar ...
call mvn -q -DskipTests clean package
if errorlevel 1 (
    echo Build failed. Check JDK 21, Maven and network access.
    echo If it says "Unable to rename ... echodesk.jar.original", stop the running app first.
    exit /b 1
)

:run
echo [2/2] Starting EchoDesk on http://localhost:8000/
echo       Configure DB_HOST / DB_PORT / DB_NAME / DB_USER / DB_PASSWORD before start if needed.
java -jar "target\echodesk.jar"
