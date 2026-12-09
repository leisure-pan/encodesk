@echo off
rem =====================================================================
rem  EchoDesk - run acceptance tests on Windows
rem  Finds Git Bash automatically, then runs scripts/acceptance.sh
rem
rem  Usage: double-click this file, or run: scripts\acceptance.bat
rem         custom host: set BASE=http://192.168.1.10:8000 && scripts\acceptance.bat
rem         check env only: scripts\acceptance.bat --check
rem =====================================================================
chcp 65001 >nul
setlocal

set "ROOT=%~dp0.."
set "ROOT=%ROOT:\=/%"
set "BASH="

rem --- 1) derive Git for Windows root from git.exe location ---
for /f "delims=" %%G in ('where git 2^>nul') do (
    if not defined BASH if exist "%%~dpG..\bin\bash.exe" set "BASH=%%~dpG..\bin\bash.exe"
)

rem --- 2) fall back to common install paths ---
if not defined BASH if exist "%ProgramFiles%\Git\bin\bash.exe" set "BASH=%ProgramFiles%\Git\bin\bash.exe"
if not defined BASH if exist "%ProgramFiles(x86)%\Git\bin\bash.exe" set "BASH=%ProgramFiles(x86)%\Git\bin\bash.exe"
if not defined BASH if exist "%LOCALAPPDATA%\Programs\Git\bin\bash.exe" set "BASH=%LOCALAPPDATA%\Programs\Git\bin\bash.exe"
if not defined BASH if exist "D:\Program Files\Git\bin\bash.exe" set "BASH=D:\Program Files\Git\bin\bash.exe"

if not defined BASH (
    echo.
    echo  [ERROR] bash.exe not found. Git Bash is required.
    echo.
    echo   1^) Install Git for Windows: https://git-scm.com/download/win
    echo   2^) Or open Git Bash manually and run: bash scripts/acceptance.sh
    echo.
    echo  Do NOT use WSL bash. Typing "bash" in PowerShell may launch WSL,
    echo  which cannot see this project path.
    echo.
    exit /b 1
)

echo bash  : %BASH%
echo root  : %ROOT%
echo.

rem --- 3) check environment only ---
if /i "%~1"=="--check" (
    echo [OK] environment ok, ready to run acceptance tests.
    exit /b 0
)

rem cmd window does not support ANSI colors
set "NO_COLOR=1"

"%BASH%" -c "cd '%ROOT%' && bash scripts/acceptance.sh"
set "RC=%ERRORLEVEL%"

echo.
if not "%RC%"=="0" echo ACCEPTANCE FAILED, exit code %RC%
if "%RC%"=="0" echo ACCEPTANCE PASSED.
echo.
pause
exit /b %RC%
