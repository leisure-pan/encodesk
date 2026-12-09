@echo off
rem =====================================================================
rem  回声台 EchoDesk - 在 Windows 上一键跑冒烟脚本
rem  原理：只是找到本机的 Git Bash，再让它执行 scripts/smoke.sh
rem  用法：双击本文件，或在 cmd / PowerShell 里执行 scripts\smoke.bat
rem        指定地址：set BASE=http://192.168.1.10:8000/api/v1 && scripts\smoke.bat
rem =====================================================================
chcp 65001 >nul
setlocal

set "ROOT=%~dp0.."
set "ROOT=%ROOT:\=/%"
set "BASH="

rem --- 1) 由 git.exe 的位置反推 Git for Windows 的根目录（最可靠） ---
for /f "delims=" %%G in ('where git 2^>nul') do (
    if not defined BASH if exist "%%~dpG..\bin\bash.exe" set "BASH=%%~dpG..\bin\bash.exe"
)

rem --- 2) 常见安装位置兜底 ---
if not defined BASH if exist "%ProgramFiles%\Git\bin\bash.exe" set "BASH=%ProgramFiles%\Git\bin\bash.exe"
if not defined BASH if exist "%ProgramFiles(x86)%\Git\bin\bash.exe" set "BASH=%ProgramFiles(x86)%\Git\bin\bash.exe"
if not defined BASH if exist "%LOCALAPPDATA%\Programs\Git\bin\bash.exe" set "BASH=%LOCALAPPDATA%\Programs\Git\bin\bash.exe"
if not defined BASH if exist "D:\Program Files\Git\bin\bash.exe" set "BASH=D:\Program Files\Git\bin\bash.exe"

if not defined BASH (
    echo.
    echo  [错误] 没有找到 bash.exe，无法执行冒烟脚本。
    echo.
    echo  这个脚本需要 Git for Windows 自带的 Git Bash，请任选一种：
    echo    1^) 安装 Git for Windows: https://git-scm.com/download/win
    echo    2^) 手动打开 Git Bash，执行: bash scripts/smoke.sh
    echo.
    echo  注意：不要用 WSL 的 bash（PowerShell 里直接敲 bash 会进 WSL，
    echo        那里没有本项目的路径和 python）。
    echo.
    exit /b 1
)

echo 使用 bash: %BASH%
echo 项目目录 : %ROOT%
echo.

rem --- 3) 只检查环境、不执行（scripts\smoke.bat --check） ---
if /i "%~1"=="--check" (
    echo [OK] 环境检查通过，可以用这个 bash 执行冒烟脚本。
    exit /b 0
)

rem cmd 窗口不认 ANSI，关掉脚本里的颜色码
set "NO_COLOR=1"

"%BASH%" -c "cd '%ROOT%' && bash scripts/smoke.sh"
set "RC=%ERRORLEVEL%"

echo.
if not "%RC%"=="0" echo 冒烟未全部通过，退出码 %RC%
if "%RC%"=="0" echo 冒烟全部通过。
echo.
pause
exit /b %RC%
