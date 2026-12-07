@echo off
chcp 65001 >nul
setlocal
set "REPO_ROOT=%~dp0.."
set "KS_DIR=F:\dsh work\PalmZZU\keystore"
set "KS_FILE=%KS_DIR%\palmzzu-release.jks"
set "PROPS=%REPO_ROOT%\keystore.properties"

echo ============================================
echo  PalmZZU 发版签名生成（只需做一次）
echo ============================================
echo.
if exist "%KS_FILE%" (
  echo [!] 已存在 %KS_FILE%
  echo     如确认要覆盖重生成，请先手动删除该文件再运行本脚本。
  pause
  exit /b 1
)

if not exist "%KS_DIR%" mkdir "%KS_DIR%"

:askpw
set "PW="
set /p PW=请输入签名密码（自定，记住它；至少 6 位，输入时不显示）:
if "%PW%"=="" goto askpw
if "%PW%"==" " goto askpw

echo.
echo 正在生成 keystore（RSA 4096，有效期 30 年）...
"F:\jdk17\bin\keytool.exe" -genkeypair -v ^
  -keystore "%KS_FILE%" -storetype PKCS12 -keyalg RSA -keysize 4096 -validity 10950 ^
  -alias palmzzu -storepass "%PW%" -keypass "%PW%" ^
  -dname "CN=PalmZZU, O=Lengzure233, C=CN"
if errorlevel 1 (
  echo.
  echo [x] 生成失败，请把上面的报错发给我。
  pause
  exit /b 1
)

(
  echo storeFile=F:/dsh work/PalmZZU/keystore/palmzzu-release.jks
  echo storePassword=%PW%
  echo keyAlias=palmzzu
  echo keyPassword=%PW%
) > "%PROPS%"

echo.
echo [√] keystore 已生成: %KS_FILE%
echo [√] 已写入: %PROPS%（该文件不会进 git）
echo.
echo 请把 keystore 文件和密码自己备份好：以后每次发版都要用它，丢了就无法覆盖升级。
pause
