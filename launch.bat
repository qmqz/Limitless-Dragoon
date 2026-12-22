@echo off
setlocal

set "compiled=@false@"

if not "%compiled%"=="true" (
  echo You are trying to run the Limitless Dragoon source template. Double-click !run.bat in the main folder instead.
  pause
  exit /b 1
)

cd /d "%~dp0"

set "CUR_DIR=%CD%"
if not "%CUR_DIR:;=%"=="%CUR_DIR%" (
  echo Java cannot launch with a semicolon ^(^;^) in the path. Please rename the directory or move Limitless Dragoon to a different directory.
  echo Current directory: "%CD%"
  pause
  exit /b 1
)

set "JAVA="
if exist ".\jdk25\bin\java.exe" (
  set "JAVA=.\jdk25\bin\java.exe"
  goto LAUNCH
)

for /d %%D in (".\jdk25*") do (
  if /i not "%%~nxD"=="jdk25_tmp" (
    if exist "%%~fD\bin\java.exe" (
      set "JAVA=%%~fD\bin\java.exe"
      goto LAUNCH
    )
  )
)

if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" (
  set "JAVA=%JAVA_HOME%\bin\java.exe"
  goto LAUNCH
)
call :CHECK_PATH_JAVA
if defined JAVA goto LAUNCH

:DOWNLOAD_JAVA
if exist ".\jdk25\" (
  rmdir /S /Q ".\jdk25"
)
if exist ".\jdk25_tmp\" (
  rmdir /S /Q ".\jdk25_tmp"
)
if exist ".\jdk.zip" (
  del /Q ".\jdk.zip"
)

echo Downloading java...
powershell -NoProfile -Command "$ErrorActionPreference = 'Stop'; $ProgressPreference = 'SilentlyContinue'; Invoke-WebRequest -Uri 'https://corretto.aws/downloads/resources/25.0.0.36.2/amazon-corretto-25.0.0.36.2-windows-x64-jdk.zip' -OutFile '.\jdk.zip'" || goto DOWNLOAD_FAILED

echo Extracting java...
powershell -NoProfile -Command "$ErrorActionPreference = 'Stop'; $ProgressPreference = 'SilentlyContinue'; Expand-Archive -LiteralPath '.\jdk.zip' -DestinationPath '.\jdk25_tmp' -Force" || goto DOWNLOAD_FAILED

echo Cleaning up...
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
if exist ".\jdk25_tmp\" (
  rmdir /S /Q ".\jdk25_tmp"
)
if exist ".\jdk.zip" (
  del /Q ".\jdk.zip"
)
if not exist ".\jdk25\bin\java.exe" (
  goto DOWNLOAD_FAILED
)
set "JAVA=.\jdk25\bin\java.exe"

:LAUNCH
"%JAVA%" -Xmx2G -ea -Djoml.fastmath -Djoml.sinLookup -Djoml.useMathFma --add-opens java.base/java.util=ALL-UNNAMED --add-exports java.base/jdk.internal.misc=ALL-UNNAMED --enable-native-access=ALL-UNNAMED -cp "lod-game-@version@.jar;@libs@" legend.game.MainWindows %*
set "EXIT_CODE=%ERRORLEVEL%"
if %EXIT_CODE% NEQ 0 (
  pause
  exit /b %EXIT_CODE%
)
exit /b 0

:CHECK_PATH_JAVA
where java >nul 2>&1 || exit /b 0
set "JAVA_VERSION_STR="
for /f "tokens=2,3" %%A in ('java -version 2^>^&1') do (
  if /i "%%A"=="version" if not defined JAVA_VERSION_STR set "JAVA_VERSION_STR=%%~B"
)
if not defined JAVA_VERSION_STR exit /b 0
set "JAVA_MAJOR="
for /f "tokens=1 delims=.-_+" %%M in ("%JAVA_VERSION_STR%") do set "JAVA_MAJOR=%%M"
if not defined JAVA_MAJOR exit /b 0
for /f "delims=0123456789" %%C in ("%JAVA_MAJOR%") do exit /b 0
if "%JAVA_MAJOR:~0,1%"=="0" exit /b 0
if %JAVA_MAJOR% GEQ 25 set "JAVA=java"
exit /b 0

:DOWNLOAD_FAILED
if exist ".\jdk25_tmp\" (
  rmdir /S /Q ".\jdk25_tmp"
)
if exist ".\jdk.zip" (
  del /Q ".\jdk.zip"
)
echo Java download failed
pause
exit /b 2
