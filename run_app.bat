@echo off
setlocal
echo ===================================================
echo [Dreamin] Building and Running Ultra-Modern UI...
echo ===================================================

set "JAVA_HOME=C:\Users\shyan\.jdks\jbr-21.0.11"
set "PATH=%PATH%;C:\Users\shyan\AppData\Local\Android\Sdk\platform-tools;C:\Users\shyan\.jdks\jbr-21.0.11\bin"

rem Installs the fast release build by default. Run "run_app.bat debug" for a debuggable build.
rem Unless a release key is set in gradle.properties, both use this computer's debug key, so either one
rem installs over the other and keeps app data.
set "BUILD_TASK=installRelease"
set "BUILD_NAME=Release"
if /I "%~1"=="debug" (
    set "BUILD_TASK=installDebug"
    set "BUILD_NAME=Debug"
)

echo 1. Installing %BUILD_NAME% APK...
call gradlew.bat %BUILD_TASK%
if %ERRORLEVEL% NEQ 0 (
    echo [ERROR] Build or installation failed.
    pause
    exit /b %ERRORLEVEL%
)

echo 2. Setting up ADB port forwarding...
adb reverse tcp:8080 tcp:8080 >nul 2>&1

echo 3. Launching Dreamin App...
adb shell am start -n com.shyan.dreamin/.MainActivity

echo ===================================================
echo [SUCCESS] Dreamin is now running on your device!
echo ===================================================
endlocal
