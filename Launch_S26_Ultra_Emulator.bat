@echo off
title Samsung Galaxy S26 Ultra Emulator & App Deployer
echo ========================================================
echo Checking for any background locks...
echo ========================================================
del /f /q "%USERPROFILE%\.android\avd\Samsung_galaxy_s26_ultra.avd\*.lock" 2>nul

echo ========================================================
echo Starting Samsung Galaxy S26 Ultra Emulator...
echo ========================================================
start "" "%LOCALAPPDATA%\Android\Sdk\emulator\emulator.exe" -avd Samsung_galaxy_s26_ultra

echo.
echo Waiting for emulator to connect via ADB...
"%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" wait-for-device

echo.
echo Waiting for Android system to finish booting...
:wait_boot
for /f "tokens=*" %%a in ('"%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" shell getprop sys.boot_completed 2^>nul') do set BOOT=%%a
if not "%BOOT%"=="1" (
    timeout /t 2 /nobreak >nul
    goto wait_boot
)

echo.
echo ========================================================
echo Installing freshly compiled clean APK (app-debug.apk)...
echo ========================================================
"%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" install -r "%~dp0android\app\build\outputs\apk\debug\app-debug.apk"

echo.
echo ========================================================
echo Launching ASL Translator on Emulator...
echo ========================================================
"%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" shell am start -n "com.thesis.asltranslator/.MainActivity"

echo.
echo ========================================================
echo Deployment Complete! The clean app is running.
echo ========================================================
echo.
pause
