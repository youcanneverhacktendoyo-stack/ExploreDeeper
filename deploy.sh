#!/usr/bin/env bash
#
# deploy.sh — ExploreDeeper 一键 build -> adb install 部署脚本（Linux 主机 / PICO 真机）
#
# 默认流程：环境预检 -> 设备在线检查 -> Gradle assembleDebug -> adb install -r -d -g
#
# 常用示例：
#   ./deploy.sh                      # 构建 debug 包并安装到唯一在线设备
#   ./deploy.sh --check              # 只做环境/设备预检，不构建不安装
#   ./deploy.sh --skip-build         # 跳过构建，直接安装已有 APK
#   ./deploy.sh --clean              # 安装前先卸载旧包（会清除应用数据）
#   ./deploy.sh --launch             # 安装成功后自动拉起应用
#   ./deploy.sh --connect 10.0.0.5:5555        # 先无线 adb connect 再部署
#   ./deploy.sh --serial <serial>             # 多设备时指定目标
#   ./deploy.sh --task :app:assembleRelease --apk app/build/outputs/apk/release/app-release.apk
#
# 可用环境变量覆盖默认值：
#   JAVA_HOME / ANDROID_HOME / PROJECT_DIR / ANDROID_SERIAL /
#   GRADLE_TASK / APK_PATH / PACKAGE_NAME / LAUNCH_ACTIVITY / INSTALL_TIMEOUT
#
set -euo pipefail

# ---------- 默认路径（均可用环境变量覆盖） ----------
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="${PROJECT_DIR:-$SCRIPT_DIR}"
JAVA_HOME="${JAVA_HOME:-$HOME/.local/jdk17}"
ANDROID_HOME="${ANDROID_HOME:-$HOME/android-sdk}"
ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$ANDROID_HOME}"
ADB="${ADB:-$ANDROID_HOME/platform-tools/adb}"
GRADLEW="$PROJECT_DIR/gradlew"
GRADLE_TASK="${GRADLE_TASK:-:app:assembleDebug}"
APK_PATH="${APK_PATH:-$PROJECT_DIR/app/build/outputs/apk/debug/app-debug.apk}"
PACKAGE_NAME="${PACKAGE_NAME:-com.picoxr.exploredeeper}"
LAUNCH_ACTIVITY="${LAUNCH_ACTIVITY:-com.picoxr.exploredeeper.platform.LaunchActivity}"
INSTALL_TIMEOUT="${INSTALL_TIMEOUT:-300}"          # 大 APK(约152MB) 无线安装兜底超时(秒)
GRADLE_USER_HOME="${GRADLE_USER_HOME:-$HOME/.gradle}"

# ---------- 参数解析 ----------
DO_CHECK=0; SKIP_BUILD=0; DO_CLEAN=0; DO_LAUNCH=0
CONNECT_ADDR=""; TARGET_SERIAL="${ANDROID_SERIAL:-}"
while [[ $# -gt 0 ]]; do
  case "$1" in
    --check)        DO_CHECK=1; shift ;;
    --skip-build)   SKIP_BUILD=1; shift ;;
    --clean)        DO_CLEAN=1; shift ;;
    --launch)       DO_LAUNCH=1; shift ;;
    --connect)      CONNECT_ADDR="${2:?--connect 需要 HOST:PORT 参数}"; shift 2 ;;
    --serial)       TARGET_SERIAL="${2:?--serial 需要设备序列号参数}"; shift 2 ;;
    --task)         GRADLE_TASK="${2:?--task 需要 Gradle task 参数}"; shift 2 ;;
    --apk)          APK_PATH="${2:?--apk 需要 APK 路径参数}"; shift 2 ;;
    -h|--help)      sed -n '2,30p' "$0"; exit 0 ;;
    *) echo "未知参数: $1（用 --help 查看用法）" >&2; exit 64 ;;
  esac
done

# ---------- 日志 ----------
if [[ -t 1 ]]; then
  C_RED=$'\033[31m'; C_GRN=$'\033[32m'; C_YEL=$'\033[33m'; C_BLU=$'\033[36m'; C_RST=$'\033[0m'
else
  C_RED=""; C_GRN=""; C_YEL=""; C_BLU=""; C_RST=""
fi
ts() { date '+%H:%M:%S'; }
log()  { echo "${C_BLU}[$(ts)]${C_RST} $*"; }
ok()   { echo "${C_GRN}[$(ts)] OK${C_RST} $*"; }
warn() { echo "${C_YEL}[$(ts)] WARN${C_RST} $*" >&2; }
die()  { echo "${C_RED}[$(ts)] ERROR${C_RST} $*" >&2; exit "${2:-1}"; }

LOG_FILE="$PROJECT_DIR/app/build/deploy-$(date '+%Y%m%d-%H%M%S').log"
mkdir -p "$(dirname "$LOG_FILE")"
exec > >(tee -a "$LOG_FILE") 2>&1
log "完整日志写入: $LOG_FILE"

START_TS=$(date +%s)
elapsed() { echo "$(( $(date +%s) - START_TS ))s"; }

# ---------- 1. 主机工具链预检 ----------
preflight_host() {
  log "== 1/4 主机环境预检 =="
  [[ -x "$JAVA_HOME/bin/java" ]] || die "JAVA_HOME 无效，找不到可执行 java: $JAVA_HOME/bin/java（可用 JAVA_HOME=... 覆盖）" 2
  [[ -x "$ADB" ]] || die "找不到 adb: $ADB（可用 ANDROID_HOME=... 覆盖）" 2
  [[ -x "$GRADLEW" ]] || die "找不到可执行 gradlew: $GRADLEW（可用 PROJECT_DIR=... 覆盖）" 2
  [[ -f "$PROJECT_DIR/local.properties" ]] || warn "local.properties 不存在，Gradle 将依赖 ANDROID_HOME 环境变量"
  ok "java: $("$JAVA_HOME/bin/java" -version 2>&1 | head -1)"
  ok "adb:  $("$ADB" --version | head -1)"
  ok "工程目录: $PROJECT_DIR"
}

# ---------- 2. 设备在线检查（强制，绝不带着零设备往下走） ----------
resolve_device() {
  log "== 2/4 设备连接检查 =="
  if [[ -n "$CONNECT_ADDR" ]]; then
    log "无线连接 $CONNECT_ADDR ..."
    "$ADB" connect "$CONNECT_ADDR" || warn "adb connect 返回非零，继续尝试发现设备"
  fi
  "$ADB" start-server >/dev/null 2>&1 || true

  # unauthorized / offline 设备单独提示，避免被静默忽略
  local unauthorized offline
  unauthorized="$("$ADB" devices | awk '$2=="unauthorized"{print $1}')"
  [[ -z "$unauthorized" ]] || die "设备未授权 USB 调试，请在头显上点击「允许调试」: $unauthorized" 3
  offline="$("$ADB" devices | awk '$2=="offline"{print $1}')"
  [[ -z "$offline" ]] || die "设备处于 offline 状态，请重插 USB / 重启头显调试开关后重试: $offline" 3

  local online
  online="$("$ADB" devices | awk '$2=="device"{print $1}')"
  local count
  count=$(printf '%s\n' "$online" | grep -c . || true)
  [[ "$count" -ge 1 ]] || die "没有在线设备。请用 USB 连接 PICO 头显并开启 USB 调试，或用 --connect HOST:PORT 无线连接" 3

  if [[ -z "$TARGET_SERIAL" ]]; then
    if [[ "$count" -eq 1 ]]; then
      TARGET_SERIAL="$online"
    else
      echo "检测到多台在线设备:" >&2
      printf '  - %s\n' $online >&2
      die "请用 --serial <序列号> 或 ANDROID_SERIAL=<序列号> 指定目标设备" 3
    fi
  else
    printf '%s\n' "$online" | grep -qx "$TARGET_SERIAL" \
      || die "指定设备 $TARGET_SERIAL 不在线，当前在线: $(echo $online | tr '\n' ' ')" 3
  fi
  ok "目标设备: $TARGET_SERIAL"
  "$ADB" -s "$TARGET_SERIAL" shell getprop ro.product.model 2>/dev/null \
    | xargs -I{} log "设备型号: {}" || true
}

# ---------- 3. Gradle 构建 ----------
run_build() {
  [[ "$SKIP_BUILD" -eq 1 ]] && { warn "已跳过构建（--skip-build），使用现有 APK"; return; }
  log "== 3/4 Gradle 构建: $GRADLE_TASK =="
  export JAVA_HOME ANDROID_HOME ANDROID_SDK_ROOT GRADLE_USER_HOME
  # /tmp 在本机挂载为 noexec，统一把 JVM 临时目录放到可执行的数据盘
  mkdir -p "$GRADLE_USER_HOME/tmp"
  export GRADLE_OPTS="${GRADLE_OPTS:-} -Djava.io.tmpdir=$GRADLE_USER_HOME/tmp"
  # 默认 --no-daemon，规避 TRAE 沙箱 sbox.so 注入导致的残留 daemon 文件锁问题
  local daemon_args=(--no-daemon --console=plain)
  [[ "${USE_DAEMON:-0}" == "1" ]] && daemon_args=(--console=plain)
  "$GRADLEW" "${daemon_args[@]}" "$GRADLE_TASK" || die "Gradle 构建失败，详见日志: $LOG_FILE" 4
  ok "构建成功"
}

# ---------- 4. 安装（可选卸载/启动） ----------
run_install() {
  log "== 4/4 部署到设备 =="
  [[ -f "$APK_PATH" ]] || die "APK 不存在: $APK_PATH（可用 --apk 或 APK_PATH 覆盖）" 5
  local size_mb
  size_mb=$(awk "BEGIN{printf \"%.1f\", $(stat -c %s "$APK_PATH")/1048576}")
  log "APK: $APK_PATH (${size_mb} MB)"

  if [[ "$DO_CLEAN" -eq 1 ]]; then
    log "卸载旧包 $PACKAGE_NAME（--clean，应用数据将被清除）..."
    "$ADB" -s "$TARGET_SERIAL" uninstall "$PACKAGE_NAME" >/dev/null 2>&1 \
      && ok "旧包已卸载" || warn "旧包不存在或卸载失败，继续安装"
  fi

  # -r 覆盖安装  -d 允许降级  -g 安装时授予所有运行时权限
  local install_cmd=("$ADB" -s "$TARGET_SERIAL" install -r -d -g "$APK_PATH")
  if command -v timeout >/dev/null 2>&1; then
    timeout "$INSTALL_TIMEOUT" "${install_cmd[@]}" || die "adb install 失败或超时(${INSTALL_TIMEOUT}s)，详见日志: $LOG_FILE" 5
  else
    "${install_cmd[@]}" || die "adb install 失败，详见日志: $LOG_FILE" 5
  fi
  ok "安装完成: $PACKAGE_NAME"

  if [[ "$DO_LAUNCH" -eq 1 ]]; then
    log "拉起应用 $PACKAGE_NAME/$LAUNCH_ACTIVITY ..."
    if ! "$ADB" -s "$TARGET_SERIAL" shell am start -n "$PACKAGE_NAME/$LAUNCH_ACTIVITY" >/dev/null 2>&1; then
      warn "显式 Activity 启动失败，回退 monkey 方式"
      "$ADB" -s "$TARGET_SERIAL" shell monkey -p "$PACKAGE_NAME" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 \
        || die "应用拉起失败，可手动在头显中启动" 5
    fi
    ok "应用已启动"
  fi
}

# ---------- 主流程 ----------
preflight_host
resolve_device
[[ "$DO_CHECK" -eq 1 ]] && { ok "预检通过（--check，未执行构建与安装），总耗时 $(elapsed)"; exit 0; }
run_build
run_install
ok "全部完成，总耗时 $(elapsed) | 设备: $TARGET_SERIAL | 包名: $PACKAGE_NAME"
