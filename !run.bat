@echo off
setlocal

cd /d "%~dp0"

if not exist "build\libs\launch.bat" (
  echo No build found yet. Running !build.bat first...
  call "!build.bat"
  if %ERRORLEVEL% NEQ 0 exit /b %ERRORLEVEL%
)

if not exist "build\libs\jdk25\bin\java.exe" (
  if exist ".\jdk25\bin\java.exe" (
    set "PATH=%CD%\jdk25\bin;%PATH%"
  ) else if exist "..\Severed Chains\jdk25\bin\java.exe" (
    for %%I in ("..\Severed Chains\jdk25\bin") do set "PATH=%%~fI;%PATH%"
  )
)

call "build\libs\launch.bat" %*
exit /b %ERRORLEVEL%
