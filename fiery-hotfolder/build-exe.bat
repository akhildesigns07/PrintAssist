@echo off
setlocal
rem ======================================================================
rem  Builds the Windows app:  dist\Fiery Hot Folder\Fiery Hot Folder.exe
rem  Java is bundled inside, so the shop PC does NOT need Java installed.
rem
rem  Needs on the PC that BUILDS it (only once):
rem    - JDK 21 or newer, e.g. Eclipse Temurin 21  (provides "jpackage")
rem    - Apache Maven                              (provides "mvn")
rem    - for "installer" only: WiX Toolset 3.14    (provides candle/light)
rem      https://github.com/wixtoolset/wix3/releases  (JDK 21 needs WiX 3, not 4 or 5)
rem
rem  Usage:  double-click this file, or run  build-exe.bat  in a terminal.
rem          build-exe.bat installer   also makes a Setup .exe
rem ======================================================================

rem One place for the version: also change it in pom.xml.
set "APP_VERSION=1.0.0"
set "APP_NAME=Fiery Hot Folder"
set "APP_JAR=fiery-hotfolder-%APP_VERSION%-all.jar"
rem Never change this id: it lets a newer Setup replace the installed version.
set "UPGRADE_UUID=2B1F8654-04FC-419C-A4EA-82C7830B21A8"

cd /d "%~dp0"

where mvn >nul 2>nul
if errorlevel 1 (
    echo Maven was not found. Install Apache Maven and add its bin folder to PATH.
    goto :fail
)
where jpackage >nul 2>nul
if errorlevel 1 (
    echo jpackage was not found. Install JDK 21 and add its bin folder to PATH.
    goto :fail
)
call :check_jdk_version
if errorlevel 1 goto :fail
if /i "%~1"=="installer" (
    call :check_wix
    if errorlevel 1 goto :fail
)

echo [1/4] Building the jar with Maven...
call mvn -q -B package
if errorlevel 1 goto :fail

echo [2/4] Preparing files...
if exist target\jpackage-input rmdir /s /q target\jpackage-input
mkdir target\jpackage-input
copy /y "target\%APP_JAR%" target\jpackage-input\ >nul
if errorlevel 1 goto :fail
if exist "dist\%APP_NAME%" rmdir /s /q "dist\%APP_NAME%"

rem jdk.crypto.ec: TLS key exchange with the Fiery and the hub (not added by default on JDK 21).
echo [3/4] Creating %APP_NAME%.exe with bundled Java...
jpackage --type app-image ^
  --name "%APP_NAME%" ^
  --app-version %APP_VERSION% ^
  --vendor "Chithira Printers" ^
  --description "Hot folder for Xerox Fiery" ^
  --icon assets\app.ico ^
  --input target\jpackage-input ^
  --main-jar %APP_JAR% ^
  --main-class com.chithira.fierydesk.App ^
  --add-modules ALL-DEFAULT,jdk.crypto.ec,jdk.localedata,jdk.charsets,jdk.zipfs ^
  --jlink-options "--strip-debug --no-man-pages --no-header-files" ^
  --java-options "-Xmx2g" ^
  --dest dist
if errorlevel 1 goto :fail

rem The Setup is made BEFORE the properties file is added: the app creates the file on first start,
rem so uninstalling or upgrading never removes the shop's edited settings.
if /i "%~1"=="installer" (
    echo [4/4] Creating the Setup installer...
    if exist "dist\%APP_NAME%-%APP_VERSION%.exe" del /q "dist\%APP_NAME%-%APP_VERSION%.exe"
    jpackage --type exe ^
      --app-image "dist\%APP_NAME%" ^
      --name "%APP_NAME%" ^
      --app-version %APP_VERSION% ^
      --vendor "Chithira Printers" ^
      --description "Hot folder for Xerox Fiery" ^
      --win-per-user-install ^
      --win-upgrade-uuid %UPGRADE_UUID% ^
      --win-shortcut --win-menu --win-menu-group "Chithira Printers" --win-dir-chooser ^
      --dest dist
    if errorlevel 1 goto :fail
) else (
    echo [4/4] Skipping the Setup installer ^(run "build-exe.bat installer" to make it^).
)

copy /y fiery-hotfolder.properties "dist\%APP_NAME%\" >nul

echo.
echo ======================================================================
echo  Done:  dist\%APP_NAME%\%APP_NAME%.exe   (portable folder)
if /i "%~1"=="installer" echo         dist\%APP_NAME%-%APP_VERSION%.exe   (Setup)
echo.
echo  Portable: edit dist\%APP_NAME%\fiery-hotfolder.properties
echo     (Fiery address, API key, user, password, hot folder), copy the
echo     whole folder to the shop PC and double-click "%APP_NAME%.exe".
echo  Setup: run it on the shop PC (no admin needed), start the app from
echo     the Start menu, then use "Edit config" in the app.
echo  Start with Windows: Win+R, shell:startup, put a shortcut there.
echo ======================================================================
call :pause_unless_ci
exit /b 0

:fail
echo.
echo Build FAILED. See the messages above.
call :pause_unless_ci
exit /b 1

rem ---------------------------------------------------------------- helpers

:check_jdk_version
set "JDK_MAJOR="
for /f "tokens=1 delims=." %%v in ('jpackage --version') do set "JDK_MAJOR=%%v"
if not defined JDK_MAJOR (
    echo Could not read the jpackage version.
    exit /b 1
)
if %JDK_MAJOR% LSS 21 (
    echo jpackage is from JDK %JDK_MAJOR%; this app needs JDK 21 or newer on PATH.
    exit /b 1
)
exit /b 0

:check_wix
where candle.exe >nul 2>nul
if errorlevel 1 goto :wix_missing
where light.exe >nul 2>nul
if errorlevel 1 goto :wix_missing
exit /b 0
:wix_missing
echo WiX Toolset 3 was not found (candle.exe / light.exe). Install WiX 3.14 from
echo https://github.com/wixtoolset/wix3/releases and add its bin folder to PATH.
exit /b 1

:pause_unless_ci
if not defined CI pause
exit /b 0
