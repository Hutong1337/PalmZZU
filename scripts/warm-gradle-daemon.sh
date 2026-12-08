#!/usr/bin/env bash
# 让 Gradle 守护进程脱离当前 shell / 任务树存活，后续构建直接复用。
#
# 背景（2026-12-08 实测）：本机在 DSH/终端里跑 gradle 时，命令结束会把整棵进程树回收，
# Gradle 守护进程随之变成 STOPPED；于是**每次**构建都要重新启动 JVM、加载 AGP/KSP，
# 单次多付 10~12s。把守护进程交给 Windows WMI（Win32_Process.Create）拉起后，
# 它不属于当前任务树，可以跨命令存活：实测 UP-TO-DATE 构建 14s → 2s。
#
# 用法：
#   scripts/warm-gradle-daemon.sh start     # 确保有一个存活的守护进程（幂等）
#   scripts/warm-gradle-daemon.sh stop      # 停掉所有守护进程
#   scripts/warm-gradle-daemon.sh status    # 查看状态
#   scripts/warm-gradle-daemon.sh restart   # 先停再起
#
# 可用环境变量覆盖（默认值即本机现状）：
#   GRADLE_BIN         gradle.bat 路径，默认 F:/gradle-8.10/bin/gradle.bat
#   JAVA_HOME          JDK 目录，默认 F:/jdk17
#   GRADLE_USER_HOME   Gradle 用户目录，默认 F:/gradle-home（必须纯 ASCII，见发版踩坑记录）
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
GRADLE_BIN="${GRADLE_BIN:-F:/gradle-8.10/bin/gradle.bat}"
export JAVA_HOME="${JAVA_HOME:-F:/jdk17}"
export GRADLE_USER_HOME="${GRADLE_USER_HOME:-F:/gradle-home}"
export MSYS2_ARG_CONV_EXCL='*'

to_win() { cygpath -w "$1"; }

# 当前存活的 Gradle 守护进程数量（按命令行里的 GradleDaemon 识别，Kotlin 守护进程不算）
daemon_count() {
  powershell.exe -NoProfile -Command \
    "(Get-CimInstance Win32_Process -Filter \"name='java.exe'\" | Where-Object { \$_.CommandLine -like '*GradleDaemon*' } | Measure-Object).Count" \
    2>/dev/null | tr -d '\r\n '
}

start_daemon() {
  local n; n="$(daemon_count)"
  if [ "${n:-0}" -gt 0 ]; then
    echo "Gradle 守护进程已在运行（${n} 个），无需启动"
    return 0
  fi
  local bat="$PROJECT_DIR/build/warm-daemon.bat"
  local log="$PROJECT_DIR/build/warm-daemon.log"
  local log_win bat_win
  mkdir -p "$PROJECT_DIR/build"
  rm -f "$log"                       # 清掉上次的 EXIT，避免误判本次已完成
  log_win="$(to_win "$log")"
  bat_win="$(to_win "$bat")"
  {
    echo '@echo off'
    echo "set \"JAVA_HOME=$(to_win "$JAVA_HOME")\""
    echo "set \"GRADLE_USER_HOME=$(to_win "$GRADLE_USER_HOME")\""
    echo "cd /d \"$(to_win "$PROJECT_DIR")\""
    echo "call \"$(to_win "$GRADLE_BIN")\" --offline --console=plain -q help > \"$log_win\" 2>&1"
    echo 'echo EXIT=%ERRORLEVEL% >> "%s"' "$log_win"
  } > "$bat"
  powershell.exe -NoProfile -Command \
    "Invoke-CimMethod -ClassName Win32_Process -MethodName Create -Arguments @{CommandLine='cmd.exe /c \"$bat_win\"'} | Out-Null"
  # 等 help 构建真正跑完（EXIT= 落盘），否则守护进程仍是 busy，紧接着的构建会另起一个
  # 新守护进程（于是又回到"构建结束但任务卡不退出"的老问题）。
  for _ in $(seq 1 90); do
    if grep -q '^EXIT=' "$log" 2>/dev/null; then
      if ! grep -q '^EXIT=0' "$log"; then
        echo "预热构建失败，详见 $log" >&2
        return 1
      fi
      if [ "$(daemon_count)" -gt 0 ]; then
        sleep 1
        echo "Gradle 守护进程已就绪（脱离任务树，空闲可复用）"
        return 0
      fi
    fi
    sleep 1
  done
  echo "启动超时，请查看 $log" >&2
  return 1
}

case "${1:-start}" in
  start)   start_daemon ;;
  stop)    cmd.exe /c "$(to_win "$GRADLE_BIN") --stop" || true ;;
  status)  cmd.exe /c "$(to_win "$GRADLE_BIN") --status" || true ;;
  restart) case "$(daemon_count)" in 0) ;; *) cmd.exe /c "$(to_win "$GRADLE_BIN") --stop" >/dev/null 2>&1 || true ;; esac; sleep 2; start_daemon ;;
  *) echo "用法: $0 [start|stop|status|restart]" >&2; exit 2 ;;
esac
