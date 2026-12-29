@echo off
setlocal
if "%~1"=="" goto usage
if "%~2"=="" goto usage
call "%~dp0..\james.cmd" gui "%~f1" --out "%~f2"
exit /b %errorlevel%
:usage
echo Usage: "Open Project in James.cmd" "Android project folder" "Output folder"
exit /b 2
