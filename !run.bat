@echo off
setlocal

cd /d "%~dp0"

set "CUR_DIR=%CD%"
if not "%CUR_DIR:;=%"=="%CUR_DIR%" (
  echo Java cannot launch with a semicolon ^(^;^) in the path. Please rename or move this folder.
  echo Current directory: "%CD%"
  pause
  exit /b 1
)

call :FIND_GAME_JAR
rem The extracted release is playable before the first local build.
if not defined GAME_JAR if exist "lod-game-*.jar" if exist "libs\" goto PACKAGED
if not defined GAME_JAR (
  echo No build found yet. Running !build.bat first...
  call "!build.bat"
  if %ERRORLEVEL% NEQ 0 exit /b %ERRORLEVEL%
  call :FIND_GAME_JAR
)

if not defined GAME_JAR (
  echo Could not find built game jar in build\libs.
  pause
  exit /b 1
)

set "JAVA="
if exist ".\jdk25\bin\java.exe" set "JAVA=.\jdk25\bin\java.exe"
if not defined JAVA if exist ".\build\libs\jdk25\bin\java.exe" set "JAVA=.\build\libs\jdk25\bin\java.exe"
if not defined JAVA if exist "..\Severed Chains\jdk25\bin\java.exe" (
  for %%I in ("..\Severed Chains\jdk25\bin\java.exe") do set "JAVA=%%~fI"
)
if not defined JAVA if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA=%JAVA_HOME%\bin\java.exe"
if not defined JAVA (
  where java >nul 2>&1 && set "JAVA=java"
)

if not defined JAVA (
  echo Java 25 not found. Running !build.bat to download JDK 25...
  call "!build.bat"
  if %ERRORLEVEL% NEQ 0 exit /b %ERRORLEVEL%
  if exist ".\jdk25\bin\java.exe" set "JAVA=.\jdk25\bin\java.exe"
)

if not defined JAVA (
  echo Java 25 was not found.
  pause
  exit /b 1
)

"%JAVA%" -Xmx2G -ea -Djoml.fastmath -Djoml.sinLookup -Djoml.useMathFma --add-opens java.base/java.util=ALL-UNNAMED --add-exports java.base/jdk.internal.misc=ALL-UNNAMED --enable-native-access=ALL-UNNAMED -cp "%GAME_JAR%;build\libs\libs\*" legend.game.MainWindows %*
set "EXIT_CODE=%ERRORLEVEL%"
if %EXIT_CODE% NEQ 0 (
  pause
  exit /b %EXIT_CODE%
)
exit /b 0

:PACKAGED
launch.bat %*

:FIND_GAME_JAR
set "GAME_JAR="
for %%F in ("build\libs\lod-game-*.jar") do (
  echo "%%~nxF" | findstr /i /e /c:"-sources.jar\"" >nul
  if errorlevel 1 set "GAME_JAR=%%~fF"
)
exit /b 0
