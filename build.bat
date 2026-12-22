@echo off
setlocal

cd /d "%~dp0"

set "RUN_TESTS=-x test"
if /i "%~1"=="--test" set "RUN_TESTS="
if /i "%~1"=="test" set "RUN_TESTS="

if defined JAVA_HOME (
  if exist "%JAVA_HOME%\bin\java.exe" goto FOUND_JAVA
)

if exist ".\jdk25\bin\java.exe" (
  set "JAVA_HOME=%CD%\jdk25"
  goto FOUND_JAVA
)

for /d %%D in (".\jdk25*") do (
  if /i not "%%~nxD"=="jdk25_tmp" (
    if exist "%%~fD\bin\java.exe" (
      set "JAVA_HOME=%%~fD"
      goto FOUND_JAVA
    )
  )
)

if exist "..\Severed Chains\jdk25\bin\java.exe" (
  for %%I in ("..\Severed Chains\jdk25") do set "JAVA_HOME=%%~fI"
  goto FOUND_JAVA
)

call :CHECK_PATH_JAVA
if defined FOUND_PATH_JAVA goto FOUND_JAVA

echo Java 25 not found. Downloading Amazon Corretto JDK 25 into .\jdk25...
if exist ".\jdk25\" rmdir /S /Q ".\jdk25"
if exist ".\jdk25_tmp\" rmdir /S /Q ".\jdk25_tmp"
if exist ".\jdk.zip" del /Q ".\jdk.zip"

powershell -NoProfile -Command "$ErrorActionPreference = 'Stop'; $ProgressPreference = 'SilentlyContinue'; Invoke-WebRequest -Uri 'https://corretto.aws/downloads/resources/25.0.0.36.2/amazon-corretto-25.0.0.36.2-windows-x64-jdk.zip' -OutFile '.\jdk.zip'" || goto DOWNLOAD_FAILED
powershell -NoProfile -Command "$ErrorActionPreference = 'Stop'; $ProgressPreference = 'SilentlyContinue'; Expand-Archive -LiteralPath '.\jdk.zip' -DestinationPath '.\jdk25_tmp' -Force" || goto DOWNLOAD_FAILED

if exist ".\jdk25_tmp\bin\java.exe" (
  move ".\jdk25_tmp" ".\jdk25" >nul || goto DOWNLOAD_FAILED
) else (
  for /d %%D in (".\jdk25_tmp\*") do (
    if exist "%%~fD\bin\java.exe" (
      move "%%~fD" ".\jdk25" >nul || goto DOWNLOAD_FAILED
      goto CLEANUP_JDK
    )
  )
)

:CLEANUP_JDK
if exist ".\jdk25_tmp\" rmdir /S /Q ".\jdk25_tmp"
if exist ".\jdk.zip" del /Q ".\jdk.zip"
if not exist ".\jdk25\bin\java.exe" goto DOWNLOAD_FAILED
set "JAVA_HOME=%CD%\jdk25"

:FOUND_JAVA
echo Building Severed Chains...
if defined JAVA_HOME echo Using JAVA_HOME=%JAVA_HOME%

call .\gradlew.bat build %RUN_TESTS%
if %ERRORLEVEL% NEQ 0 (
  echo.
  echo Build failed.
  pause
  exit /b %ERRORLEVEL%
)

if not exist "build\libs\isos" mkdir "build\libs\isos"
if not exist "build\libs\mods" mkdir "build\libs\mods"

echo.
echo Build complete!
echo Output folder: %CD%\build\libs
echo Drop your disc images into build\libs\isos and run build\libs\launch.bat
exit /b 0

:CHECK_PATH_JAVA
where java >nul 2>&1 || exit /b 0
for /f "tokens=2,3" %%A in ('java -version 2^>^&1') do (
  if /i "%%A"=="version" (
    for /f "tokens=1 delims=.-_+" %%M in ("%%~B") do (
      if "%%M"=="25" set "FOUND_PATH_JAVA=1"
    )
  )
)
exit /b 0

:DOWNLOAD_FAILED
echo Failed to download or extract Java 25 automatically.
echo Please install Java 25 manually and re-run build.bat.
pause
exit /b 1
