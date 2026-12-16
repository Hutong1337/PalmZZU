#!/usr/bin/env bash
#
# PalmZZU 发版脚本
#
# 用法：
#   ./scripts/release.sh 1.2.10
#
# 自动完成：前置检查 → 单测 + lint → 构建 release → 打 tag + push → 建 Release + 传发行资产（APK / LICENSE / NOTICE）。
# 规则详见 docs/process/发版规范.md。
#
# 前置约定（脚本会校验，不满足就停）：
#   - 版本号已在 app/build.gradle.kts 改好（versionCode 已 +1、versionName 已定）
#   - 工作区干净（无未提交改动）
#   - 上一个 tag 的 versionCode < 当前 versionCode（防回退/跳号）
#   - 单测与 lint 全绿
#   - GitHub PAT 在 C:/Work/palmzzu_token.txt（Contents write 权限），可用 PALMZZU_TOKEN_FILE 覆盖

set -euo pipefail

# 中文正文必须全程 UTF-8。Windows 下 python 的 stdout/argv 默认走 GBK，
# 正文经 shell 变量转一手就会变成「Ã...」乱码（0.39.0 的 Release 页就是这样坏的）。
# PYTHONUTF8 让解释器统一按 UTF-8 读写；后面的正文/JSON 也改成落文件，不再走 argv。
export PYTHONUTF8=1
export PYTHONIOENCODING=utf-8

# ── 参数与路径 ──────────────────────────────────────────────
VERSION_NAME="${1:-}"
if [[ -z "$VERSION_NAME" ]]; then
  echo "用法: ./scripts/release.sh <versionName>  例如 1.2.10" >&2
  exit 1
fi
TAG_NAME="v${VERSION_NAME}"

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

# 发布目标仓库：tag 与 Release 都推到这里
OWNER_REPO="Hutong1337/PalmZZU"
# PAT 不进仓库；默认路径可按需用 PALMZZU_TOKEN_FILE 覆盖
TOKEN_FILE="${PALMZZU_TOKEN_FILE:-C:/Work/palmzzu_token.txt}"
APK_SRC="app/build/outputs/apk/release/app-release.apk"
APK_NAME="PalmZZU-${VERSION_NAME}.apk"
# MIT 要求许可与版权声明随副本包含；这两份随 Release 一同分发，不进 APK。
LICENSE_SRC="LICENSE"
NOTICE_SRC="NOTICE"

# 本机可复用已缓存的 Gradle（避免 wrapper 重新下载发行包）：
#   GRADLE_BIN="/path/to/gradle" ./scripts/release.sh 1.2.10
GRADLE_BIN="${GRADLE_BIN:-./gradlew}"
log()  { printf '\033[1;34m[release]\033[0m %s\n' "$*"; }
warn() { printf '\033[1;33m[release]\033[0m %s\n' "$*"; }
die()  { printf '\033[1;31m[release]\033[0m %s\n' "$*" >&2; exit 1; }

# ── 0. 前置检查 ──────────────────────────────────────────────
log "0/6 前置检查"

# 0.1 工作区干净
if ! git diff --quiet || ! git diff --cached --quiet; then
  die "工作区有未提交改动，请先 commit（版本号应在已提交状态）"
fi
# 0.1a 未跟踪的源码/构建配置同样算脏：否则发布包与 tag 源码不一致（git diff 看不见 untracked）
UNTRACKED="$(git ls-files --others --exclude-standard -- app/src app/build.gradle.kts build.gradle.kts settings.gradle.kts gradle.properties gradle scripts)"
if [[ -n "$UNTRACKED" ]]; then
  echo "$UNTRACKED" | head -20 >&2
  die "工作区有未跟踪的源码/配置，请先提交或移走"
fi

# 0.1b 许可文件齐备（放在打 tag 之前校验，避免 tag 已推却发版失败）
[[ -f "$LICENSE_SRC" ]] || die "缺少 $LICENSE_SRC —— 发行物必须随附许可全文"
[[ -f "$NOTICE_SRC" ]]  || die "缺少 $NOTICE_SRC —— 发行物必须随附第三方归属声明"

# 0.2 当前在 main
CUR_BRANCH="$(git rev-parse --abbrev-ref HEAD)"
if [[ "$CUR_BRANCH" != "main" ]]; then
  warn "当前分支是 '$CUR_BRANCH'，不是 main；发版应基于 main。按 Ctrl-C 中断，或回车继续。"
  read -r _
fi

# 0.3 版本名特殊进制：主.次(0-9).修订(10-19)
# 1.1.19 的下一版是 1.2.10；规则见 docs/process/发版规范.md
if ! [[ "$VERSION_NAME" =~ ^[0-9]+\.[0-9]\.1[0-9]$ ]]; then
  die "版本名 '$VERSION_NAME' 不符合规则：主.次(0-9).修订(10-19)，例如 1.2.10"
fi

# 0.4 versionCode 单调递增校验（防回退/跳号）
cur_vc="$(grep -oE 'versionCode\s*=\s*[0-9]+' app/build.gradle.kts | grep -oE '[0-9]+')"
cur_vn="$(grep -oE 'versionName\s*=\s*"[^"]+"' app/build.gradle.kts | grep -oE '"[^"]+"' | tr -d '"')"
if [[ "$cur_vn" != "$VERSION_NAME" ]]; then
  warn "gradle 里 versionName='$cur_vn'，与传入的 '$VERSION_NAME' 不一致。请先改好版本号再跑。"
  die "版本名不一致，终止。"
fi

last_tag="$(git tag --sort=-creatordate | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' | head -1 || true)"
if [[ -n "$last_tag" ]]; then
  last_vc="$(git show "$last_tag:app/build.gradle.kts" 2>/dev/null | grep -oE 'versionCode\s*=\s*[0-9]+' | grep -oE '[0-9]+' || echo 0)"
  if [[ "$cur_vc" -le "$last_vc" ]]; then
    die "versionCode $cur_vc 未大于上一正式版 $last_tag 的 $last_vc —— 版本号回退/未+1，终止。"
  fi
  log "versionCode $cur_vc > 上一版 $last_tag($last_vc)，通过。"
fi

# ── 1. 单测 + lint ───────────────────────────────────────────
log "1/6 单测 + lint"
"$GRADLE_BIN" --console=plain :app:testDebugUnitTest :app:lintDebug

log "2/6 检查 lint 无 error"
LINT_TXT="app/build/intermediates/lint_intermediate_text_report/debug/lintReportDebug/lint-results-debug.txt"
# 报告缺失时 grep 返回 2，会被 if 当作 false 静默放行 —— 先确认文件存在
[[ -f "$LINT_TXT" ]] || die "找不到 lint 报告：$LINT_TXT（lintDebug 未产出？请检查 gradle 步骤）"
if grep -qE "Error:" "$LINT_TXT"; then
  die "lint 存在 error，请先修复："
  grep -E "Error:" "$LINT_TXT" | head -20 >&2
fi

# ── 2. 构建 release ──────────────────────────────────────────
log "3/6 构建 release APK"
"$GRADLE_BIN" --console=plain :app:assembleRelease
[[ -f "$APK_SRC" ]] || die "release APK 未产出：$APK_SRC"

# ── 3. 打 tag + push ─────────────────────────────────────────
log "4/6 打 tag $TAG_NAME 并推送"
if git tag --list | grep -qx "$TAG_NAME"; then
  warn "tag $TAG_NAME 已存在，跳过打 tag（如需重打请先手动删除）。"
else
  git tag -a "$TAG_NAME" -m "${VERSION_NAME} 正式版"
fi

push_retry() {
  local n
  for n in 1 2 3 4 5; do
    if git push "$@"; then return 0; fi
    warn "第 $n 次 push 失败，稍后重试…"
    sleep 2
  done
  return 1
}
push_retry origin main || die "push main 失败"
push_retry origin "$TAG_NAME" || die "push tag 失败"

# ── 4. 建 Release + 传发行资产 ───────────────────────────────
log "5/6 建 GitHub Release 并上传发行资产"
[[ -f "$TOKEN_FILE" ]] || die "未找到 PAT：$TOKEN_FILE（需 Contents write 权限）"
TOKEN="$(tr -d '\r\n' < "$TOKEN_FILE")"

# Release 正文：从 CHANGELOG.md 的对应条目里提炼**要点**，不整段照搬。
#
# 取舍：CHANGELOG 是完整账本（含技术细节、子项、内部重构）；Release 页是给用户看的，
# 只要「这一版带来什么 + 装之前要知道什么」。所以：
#   - 只取顶层 `- ` 条目（缩进的子项属于细节，不放进 Release）
#   - 跳过「内部」开头的条目（重构、测试数这类与用户无关）
#   - 升级提示（Room 迁移 / 数据保留）单独提到最前
# Release 正文：从 CHANGELOG.md 的对应条目里提炼要点，不整段照搬。
#
# 取舍：CHANGELOG 是完整账本（含技术细节、子项、内部重构）；Release 页是给用户看的,
# 只要「这一版带来什么 + 装之前要知道什么」。所以只取顶层条目、跳过「内部」、
# 把升级提示（Room 迁移 / 数据保留）单独提到最前面。
BODY_FILE="$(mktemp)"
PAYLOAD_FILE="$(mktemp)"
trap 'rm -f "$BODY_FILE" "$PAYLOAD_FILE"' EXIT

python - "$VERSION_NAME" CHANGELOG.md "$BODY_FILE" <<'PYEOF'
import re
import sys

version, path, out_path = sys.argv[1], sys.argv[2], sys.argv[3]
try:
    text = open(path, encoding="utf-8").read()
except OSError:
    open(out_path, "w", encoding="utf-8").write(f"见 CHANGELOG.md 中「{version}」条目。\n")
    raise SystemExit

pattern = re.compile(
    r"^## " + re.escape(version) + r".*?$(.*?)(?=^## |\Z)",
    re.MULTILINE | re.DOTALL,
)
match = pattern.search(text)
section = match.group(1).strip() if match else ""
# 去掉下一条目前的分隔线（`---`），它不是正文
section = re.sub(r"(?m)^-{3,}\s*$", "", section).strip()
if not section:
    open(out_path, "w", encoding="utf-8").write(f"见 CHANGELOG.md 中「{version}」条目。\n")
    raise SystemExit

# 顶层条目：行首没有缩进的 `- `；`  - ` 是子项（丢掉），普通缩进行是上一条的续行（接上）。
top_level = []
current = None
for line in section.splitlines():
    if re.match(r"^- ", line):
        if current:
            top_level.append(current)
        current = line[2:].strip()
    elif re.match(r"^\s+-\s", line):
        continue  # 子项：Release 正文不要
    elif current and line.strip():
        # 中文续行不该多出空格：上一条以中文标点结尾时直接拼接，否则补一个空格
        piece = line.strip()
        current += piece if current and current[-1] in "，、；：。！？）》」』" else " " + piece
if current:
    top_level.append(current)

upgrade = next(
    (t for t in top_level
     if any(k in t for k in ("Room", "数据库", "数据保留", "覆盖安装"))),
    "",
)

# 「内部」条目写给维护者，升级提示已单独提前，两者都不进「本次更新」。
highlights = [t for t in top_level if not t.startswith("内部") and t != upgrade]

parts = ["> 下载下方 APK 直接覆盖安装（Android 12+），数据保留。"]
if upgrade:
    parts += ["", "**升级**：" + upgrade]
if highlights:
    parts += ["", "**本次更新**", ""]
    parts += ["- " + t for t in highlights]
open(out_path, "w", encoding="utf-8", newline="\n").write("\n".join(parts) + "\n")
PYEOF

# 正文和请求体都走文件：既避免 shell 变量把多字节字符转坏，也避免 argv 被按 GBK 解码。
python - "$TAG_NAME" "$BODY_FILE" "$PAYLOAD_FILE" <<'PYEOF'
import json
import sys

tag, body_path, out_path = sys.argv[1], sys.argv[2], sys.argv[3]
body = open(body_path, encoding="utf-8").read()
payload = {
    "tag_name": tag,
    "name": tag,
    "body": body,
    "draft": False,
    "prerelease": False,
}
with open(out_path, "w", encoding="utf-8") as fh:
    json.dump(payload, fh, ensure_ascii=False)
PYEOF

create_resp="$(curl -s -X POST "https://api.github.com/repos/${OWNER_REPO}/releases" \
  -H "Authorization: token ${TOKEN}" \
  -H "Accept: application/vnd.github+json" \
  -H "Content-Type: application/json; charset=utf-8" \
  --data-binary "@${PAYLOAD_FILE}")"

release_id="$(echo "$create_resp" | python -c 'import sys,json; print(json.load(sys.stdin).get("id",""))')"
[[ -n "$release_id" ]] || { echo "$create_resp" >&2; die "建 Release 失败"; }
log "Release 已建，id=$release_id"

# 校验落库正文不是乱码：UTF-8 被按 Latin-1/GBK 二次解码的典型特征是 Ã / ï¿½ / U+FFFD。
BODY_JSON_FILE="$(mktemp)"
curl -s "https://api.github.com/repos/${OWNER_REPO}/releases/${release_id}" \
  -H "Authorization: token ${TOKEN}" \
  -H "Accept: application/vnd.github+json" > "$BODY_JSON_FILE"
python - "$BODY_JSON_FILE" "$BODY_FILE" <<'PYEOF'
import json
import sys

remote_path, local_path = sys.argv[1], sys.argv[2]
remote = json.load(open(remote_path, encoding="utf-8")).get("body", "")
local = open(local_path, encoding="utf-8").read()
bad_markers = ("Ã", "ï¿½", "\ufffd")
if any(m in remote for m in bad_markers):
    print("Release 正文疑似乱码：落库内容含二次解码特征字符", file=sys.stderr)
    sys.exit(1)
if "**本次更新**" in local and "**本次更新**" not in remote:
    print("Release 正文与本地生成结果不一致（缺少「本次更新」小节）", file=sys.stderr)
    sys.exit(1)
PYEOF

log "6/6 上传发行资产（含 state=uploaded 校验）"

# 每个资产都走同一套校验，避免「只建了 starter 空占位、下载 404」的老问题。
upload_asset() {
  local src="$1" name="$2" ctype="$3"
  [[ -f "$src" ]] || die "待上传资产不存在：$src"

  local resp code body state digest
  resp="$(curl -s -w '\n%{http_code}' -X POST \
    "https://uploads.github.com/repos/${OWNER_REPO}/releases/${release_id}/assets?name=${name}" \
    -H "Authorization: token ${TOKEN}" \
    -H "Content-Type: ${ctype}" \
    -H "Accept: application/vnd.github+json" \
    --data-binary "@${src}")"
  code="$(echo "$resp" | tail -1)"
  body="$(echo "$resp" | sed '$d')"

  state="$(echo "$body" | python -c 'import sys,json; d=json.load(sys.stdin); print(d.get("state",""))' 2>/dev/null || echo "")"
  digest="$(echo "$body" | python -c 'import sys,json; d=json.load(sys.stdin); print(d.get("digest") or "")' 2>/dev/null || echo "")"

  if [[ "$code" != "201" || "$state" != "uploaded" || -z "$digest" ]]; then
    echo "上传返回: HTTP $code, state=$state, digest=$digest" >&2
    echo "$body" >&2
    die "资产 ${name} 上传未真正成功（判据：HTTP 201 + state=uploaded + 带 digest）。请删除 Release 里的空占位资产后重试。"
  fi
  log "已上传 ${name}"
}

upload_asset "$APK_SRC"     "$APK_NAME" "application/vnd.android.package-archive"
upload_asset "$LICENSE_SRC" "LICENSE"   "text/plain"
upload_asset "$NOTICE_SRC"  "NOTICE"    "text/plain"

log "完成 ✅"
log "Release 页: https://github.com/${OWNER_REPO}/releases/tag/${TAG_NAME}"
log "下载链接: https://github.com/${OWNER_REPO}/releases/download/${TAG_NAME}/${APK_NAME}"
log "许可文件: https://github.com/${OWNER_REPO}/releases/download/${TAG_NAME}/LICENSE"
log "归属声明: https://github.com/${OWNER_REPO}/releases/download/${TAG_NAME}/NOTICE"
