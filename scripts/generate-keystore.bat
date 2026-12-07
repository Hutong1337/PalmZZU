@echo off
chcp 65001 >nul
title PalmZZU release signing - keystore generator
setlocal EnableExtensions EnableDelayedExpansion

set "REPO_ROOT=%~dp0.."
set "KS_DIR=F:\dsh work\PalmZZU\keystore"
set "KS_FILE=%KS_DIR%\palmzzu-release.jks"
set "PROPS=%REPO_ROOT%\keystore.properties"
set "KEYTOOL=F:\jdk17\bin\keytool.exe"

echo ============================================
echo  PalmZZU release signing (run once)
echo ============================================
echo.

if not exist "%KEYTOOL%" (
  echo [x] keytool not found: %KEYTOOL%
  echo     Please tell the assistant this message.
  pause
  exit /b 1
)
if exist "%KS_FILE%" (
  echo [!] Already exists: %KS_FILE%
  echo     Delete it manually first if you really want to regenerate.
  pause
  exit /b 1
)
if not exist "%KS_DIR%" mkdir "%KS_DIR%"

:askpw
set "PW="
set /p PW=Set a signing password (min 6 chars, remember it): 
if "!PW!"=="" goto askpw
for /f "delims=" %%A in ("!PW!") do set "PW=%%A"

echo.
echo Generating keystore (RSA 4096, 30 years)...
"%KEYTOOL%" -genkeypair -v -keystore "%KS_FILE%" -storetype PKCS12 -keyalg RSA -keysize 4096 -validity 10950 -alias palmzzu -storepass "!PW!" -keypass "!PW!" -dname "CN=PalmZZU, O=Lengzure233, C=CN"
if errorlevel 1 (
  echo.
  echo [x] keytool failed. Send the error above to the assistant.
  pause
  exit /b 1
)

(
  echo storeFile=F:/dsh work/PalmZZU/keystore/palmzzu-release.jks
  echo storePassword=!PW!
  echo keyAlias=palmzzu
  echo keyPassword=!PW!
) > "%PROPS%"

echo.
echo [OK] keystore: %KS_FILE%
echo [OK] properties: %PROPS%  (gitignored)
echo.
echo Back up the .jks file and the password. Needed for every future release.
pause
