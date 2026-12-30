# 快递取件（Phase B/C/D）交接说明

本文档记录 PalmZZU 快递取件功能在 B0–B6 之后的 Phase B/C/D 接入情况，供后续维护者接手使用。
协议与界面依据上游交接资料 `nigong-reverse/porting/PALMZZU-PICKUP-PORTING-REPORT-v3.md`、
`PALMZZU-PICKUP-UI-DESIGN.md` 及 `nigong-reverse/docs/protocols.md`；代码位于
`app/src/main/java/com/palmzzu/app/data/pickup`、`ui/pickup` 与 `notify`。当前应用版本保持 `1.2.11`（versionCode 167），
本轮改动保留在本地，未提交、未推送、未发版。

> 2026-12-18 登录方式收敛：全平台删除所有不受支持的登录方式（Cookie / 令牌粘贴、扫码登录、京东登录），
> 界面与协议层只保留 **拼多多、淘宝（菜鸟）、顺丰** 三个平台的 **手机号 + 短信验证码登录**；
> 三个平台的真实短信登录均已在真机上验证通过（详见第 4 节）。

## 1. 模块结构

| 层 | 关键文件 | 职责 |
| --- | --- | --- |
| 领域模型 | `domain/pickup/PickupModels.kt`、`PickupTrackingRules.kt`、`PickupGrouping.kt` | 包裹/查询结果/凭证/身份码模型，状态归一、取件码识别与按驿站分组；`PickupLoginMode` 仅剩 `SMS_CODE` / `SMS_AND_CAPTCHA`；`PickupSource.JD` 仅兼容历史本地数据，不参与登录与同步 |
| 凭证 | `data/pickup/PickupCredentialStore.kt` | 使用加密 SharedPreferences `pickup_secure_prefs` 保存各平台短信登录凭证，不进入云备份 |
| 仓库 | `data/pickup/PickupRepository.kt` | 账号短信登录/退出/身份码/单号查询、平台刷新节流、首次基线、新到提醒、`unseenArrivalIds`、`fetchDetail`；`PLATFORM_ORDER` 只含 PDD/TAOBAO/SF |
| 适配器接口 | `data/pickup/platform/PlatformAdapter.kt`、`PickupPlatformSupport.kt` | 统一接口，只保留 `sendSmsCode` / `loginWithSmsCode` 及只读查询；公共 OkHttp、JSON 扩展、MD5/SHA1、Cookie 工具 |
| 拼多多 | `platform/pdd/PddAdapter.kt`、`PddAntiContent.kt` | 短信验证码发送/登录（`postLogin` 对齐上游参数）、anti-content、包裹聚合、取件码、详情、身份码、单号查询 |
| 顺丰 | `platform/sf/SfAdapter.kt`、`SfMimpClient.kt`、`SfSigner.kt`、`SfCrypto.kt` | e-mini 签名/解密、短信 + 极验滑块验证码登录（`sendValidCode` 使用 `sendMobile` + `captcha_args` 嵌套体）、校园待取列表、单号查询（需手机尾号） |
| 淘宝 | `platform/taobao/TaobaoAdapter.kt`、`TaobaoClients.kt` | 短信登录（先 GET 登录页取 `csrf`，POST 携带 `commonFields()` 与移动 UA）、mtop h5 签名、驿站多类型包裹、身份码、详情、单号查询 |
| 通知/后台 | `notify/PickupArrivalNotifier.kt`、`data/work/PickupSyncWorker.kt` | 渠道 `pickup_arrival`、通知 id 3201、请求码 7501；每 2 小时唯一任务 `pickup_sync`，失败重试 3 次 |
| 装配 | `AppGraph.kt`、`HttpClients.kt`、`PalmZZUApp.kt` | 注入三平台适配器（PDD/TAOBAO/SF）与凭证存储；`HttpClients.pickup`；应用启动时调度同步 |
| 界面 | `ui/pickup/PickupScreen.kt`、`PickupAccountsScreen.kt`、`PickupSearchScreen.kt`、`PickupDetailSheet.kt`、`FullscreenCodeOverlay.kt`、`TodayPickupCard.kt`、`PickupAddressesScreen.kt`、`PickupPermissions.kt` | 列表/分组/高亮、账号与登录（仅短信表单）、单号查询、物流详情弹层、全屏亮码与身份码、首页卡片、地址本、可选权限引导 |
| 导航 | `AppRoutes.kt`、`ui/AppNav.kt`、`MainActivity.kt` | 路由 `pickup_accounts`、`pickup_search`，深链/通知携带 `EXTRA_PICKUP_HIGHLIGHT` |
| 资源 | `app/src/main/assets/pdd/module_8oxB.js`、`module_fbeZ.js`、`sf_geetest.html` | 拼多多 anti-content 计算模块；顺丰极验 WebView 页面 |

已删除的旧登录实现：`PddQrClient.kt`、`platform/jd/JdAdapter.kt`、`platform/jd/JcapCodec.kt`，以及
`PickupQrSession` / `PickupQrState` 模型、`PlatformAdapter` 的 `loginWithWebCookie` / `loginWithPastedToken` / `qrCreate` / `qrPoll`
与对应仓库、ViewModel、适配器覆盖方法。

## 2. 关键流程

1. **启动与后台同步**：`PalmZZUApp.onCreate` 调度 `PickupSyncWorker`；Worker 调用 `PickupRepository.refreshPlatforms(force=false)`。
   刷新按 10 分钟节流、每平台最多翻页 3 次；某平台首次成功拉取只建立基线不提醒，之后新到包裹写通知与红点。
   某一平台登录失效（`NeedsRelogin`）仅降级该平台并记录 `platformErrors`，不影响其他平台与本地提取。
2. **登录（仅短信）**：账号页只展示拼多多、淘宝、顺丰三张卡片；`PlatformLoginDialog` 直接展示手机号 + 验证码 + 获取验证码 + 登录，
   没有登录方式选择页、二维码、Cookie/令牌输入。
   - **拼多多**：直接调用 `sendSmsCode`（`/api/sigerus/mobile/code/request`）；请求体按上游 `PddAdapter.postLogin`：
     `mobile`、`code`（仅非空时带）、`anti_content`、`add_cookie=true`、`support_enhance_type=6`、`login_app_id=155`、
     `country_id=1`、`tel_code=86`，仅带 `anti-content`、`Referer`、`Content-Type` 请求头；登录走 `/api/sigerus/login_mobile`。
   - **淘宝**：发送验证码与登录前先 GET 登录页解析 `csrf`；POST 统一带 `commonFields()`（含 `_csrf`、`bizEntrance`、`pageTraceId` 等）
     与移动 UA；登录参数 `keepLogin=false`；`hasError=false` 的业务错误优先解析 `titleMsg` 显示（如“验证码错误”），
     登录成功后保留 `cookie2` / `unb` 会话并通过后台提供的 `trackbox` 接口读取待取件列表。
   - **顺丰**：点“获取验证码”先弹 `SfCaptchaDialog`，WebView 读取 `assets/sf_geetest.html` 后以
     `loadDataWithBaseURL("https://mcs-mimp-web.sf-express.com/", ...)` 加载，避免 `file://` 来源导致极验 `initGeetest4`
     报“网络错误”；滑块成功回调 `AndroidCaptcha.onCaptcha` 回传四件套。`SfMimpClient.sendValidCode` 请求体为
     `{"sendMobile": 手机号, "captcha_args": {lot_number, captcha_output, pass_token, gen_time}}`；请求头 `channel=weixin`、
     `platform=OTHER`、`Content-Type=application/json;charset=UTF-8`。登录接口请求体为
     `{"channel":"WEIXIN","mobile":手机号,"validCode":验证码,"from":"weixin"}`。
3. **亮码与身份码**：本地/平台包裹均有取件码，点击进 `FullscreenCodeOverlay`（大号等宽字符 + Code128 条码）；
   快递页顶部按“未发货 / 在途 / 待取件 / 已签收”四分段展示（`PickupUiStatus.UNSHIPPED` 为未发货，默认定位待取件分段，卡片无运单号时仅展示待发货提示），
   在途包裹（`PickupUiStatus.IN_TRANSIT`）单独列出、可点开物流详情、菜单只提供“复制单号”，
   不计入首页待取件计数与“新到待取件”通知。快递页摘要卡下方提供“淘宝取件身份码”入口，淘宝账号卡也可亮身份码，
   按真实淘宝页展示 Code128 条码 + `XNST…` 明文（`IdentityCode(type="BARCODE")`），支持手动刷新，界面每秒检查过期时间并在临近/过期时显示提示；
   淘宝 MTOP 客户端按数组解析 `ret`，识别 `FAIL_SYS_TOKEN_EMPTY` 后保存 `Set-Cookie` 的 `_m_h5_tk` 并重试一次；
   身份码兼容顶层 `data.identityCode` 与嵌套 `data.data.identityCode`。
   - **平台同步**：摘要卡右侧“平台同步”可点击，同步中显示进度；完成后按各平台登录态提示结果，某一平台需重新登录不影响其他平台。
   - **订单卡片**：商品标题置顶并用主色高亮、来源状态 `StatusPill` 置右、取件码/运单号居中；底部只展示快递公司单号（`快递单号 xxx`），界面不展示平台订单号（`orderNo` 仅用于内部匹配与接口查询）；标题优先取带订单号条目的商品名。
   - **驿站与取件码**：菜鸟驿站包裹判定已取以 `status`/`signTime` 为准（实测 `status="3"` 为在站待取，`"4"` 为已取出库，`pickedWaybill` 字段不稳定不作唯一判据；`multiOneSearch` 单查同理，`codeOf` 过滤脱敏 `***`）；同 id 合并仅「手动标记已取（`manualPicked=true`）」或本地提取件拒绝被平台待取件回退，自动误标的已签收可随平台待取件恢复；已签收卡片与菜单隐藏取件码，仅展示并复制快递单号；取件码格式为 `前3位货架-中间层数-后4位序号`，货架号 ≤500 显示“松园驿站”，>500 显示“柳园驿站”（规则仅用于代码解析，不写入界面提示文案）；拼多多“取件出示单号后五位 …”提示语不作为取件码展示。
   - **淘宝订单**：`mtop.taobao.order.queryboughtlistV2` 读取 `data.result.mainOrders`（`orderInfo.id` / `subOrders[0].itemInfo.title` / `statusInfo.text`），
     待发货映射为未发货；已发货订单串行调用 `https://buyertrade.taobao.com/trade/json/transit_step.do?bizOrderId=<orderId>` 补运单/快递/轨迹，再与菜鸟驿站件按运单号合并。
   - **拼多多物流详情**：订单号存在时调用 `GET /proxy/api/order/{order_sn}/shipping?query_type=2&entry_source=2&ts=…`，读取 `shipping.traces`（`info` / `display_time` / `statusTag`）；
     无订单号或接口失败时回退 `POST /api/express/track/latest` 展示最新物流摘要；无运单号的未发货订单返回“待发货，等待商家发货”。
4. **单号查询**：`PickupSearchScreen` 调 `PickupRepository` 的查询接口，选择平台；顺丰必须填手机尾号 4 位。
5. **物流详情**：点击无取件码或已签收的包裹打开 `PickupDetailSheet`。仓库 `fetchDetail` 优先使用来源平台已登录且支持详情的适配器，
   否则对本地/手动单号走平台查询；失败时给出错误文案以及去登录 / 去单号查询 / 重试入口。
6. **通知与深链**：点击新到通知或首页卡片进入取件页并定位到对应包裹；`markArrivalsSeen` 清除首页红点。

## 3. 权限、配置与构建

- 可选权限：通知使用权、`READ_SMS`（仅用于近 3 天已读短信本地提取，拒绝不影响其他功能）。
- 可选通知渠道：`pickup_arrival`；可在系统或应用通知设置关闭。
- 凭证仅存放在 `pickup_secure_prefs`；包裹/地址/快照等在本机 DataStore，不进云备份。
- 构建环境：Windows + Git Bash，`JAVA_HOME=F:/jdk17`、`GRADLE_USER_HOME=F:/gradle-home`；
  `gradle :app:compileDebugKotlin --offline`、`:app:testDebugUnitTest --offline`、`bash tools/check-architecture.sh`。
- 当前不升级版本号（保持 `1.2.11` / 167），不自动提交或推送。

## 4. 验证记录（2026-12-18）

- **清理后静态与构建检查**：`:app:compileDebugKotlin`、`:app:assembleDebug` 通过；
  `:app:testDebugUnitTest --offline` **999 项、0 失败、0 错误、0 跳过**；`tools/check-architecture.sh` 通过；
  `:app:lintDebug --offline` 通过（`LINT_EXIT=0`）。
- **UI 清理核对**：`PickupAccountsScreen` 只渲染拼多多、淘宝、顺丰三张平台卡片，登录弹窗只有手机号 + 短信验证码；
  源码检索 `ui/pickup`、`data/pickup` 已无 Cookie/令牌粘贴、扫码登录、二维码登录会话、JD 适配器入口
  （仅保留 `PickupSource.JD` 历史数据枚举与颜色兜底、顺丰旧凭证的只读兼容分支）。
- **真机实测**（小米 24129PN74C，Android 17 / API 37，`adb` 序列号 `12271803`，原机已装正式签名 1.2.11(167)）：
  使用同一签名 debug APK 覆盖安装成功，原有数据保留；全程只操作 `com.palmzzu.app` 及其必要数据，
  第三方应用包名列表安装前后完全一致（114 个），未修改/删除手机里其他应用、文件或数据。
  - **拼多多**：真机输入测试手机号，点“获取验证码”显示“验证码已发送”，收到真实短信验证码后在真机完成登录，
    账号卡显示“已登录”；随后同步请求 `/proxy/api/api/express_trackbox/list`、`.../station/package` 均返回 HTTP 200。
  - **淘宝**：真机输入测试手机号，点“获取验证码”显示“验证码已发送”，收到真实短信验证码后在真机完成登录，
    账号卡显示“已登录”；随后 `trackbox` 待取件接口返回 HTTP 200；错误验证码路径已确认能正确显示“登录失败：验证码错误”。
  - **顺丰**：真机点“获取验证码”弹出极验滑块页面并正常显示拼图；在真机完成滑块验证后调用 `sendValidCode` 返回 HTTP 200，
    界面显示“验证码已发送”；收到真实短信验证码后在真机完成登录，账号卡显示“已登录”，
    `queryStudentWaittingWaybill` 接口返回 HTTP 200。
  - **最终页面**：三张平台卡片同时显示“已登录”；页面无 JD、无扫码、无 Cookie/令牌入口。
- **在途与身份码真机复测**（同一台小米真机，最新 debug APK 覆盖安装）：
  - **拼多多在途包裹**：手机本地已同步到在途包裹 `JT5558472700371`（`IN_TRANSIT` / `运输中`）；快递页由原“待取件 / 已签收”两段改为“待取件 / 在途 / 已签收”三段后，
    页面显示“待取件 0｜在途 1｜已签收 0”，切到“在途”可见该包裹、商品标题与最新物流摘要；点击可打开物流详情（当前拼多多轨迹接口返回空轨迹，
    显示“暂无物流轨迹，稍后重试或到单号查询查看”）。
  - **淘宝菜鸟身份码**：首次请求返回 `ret:["FAIL_SYS_TOKEN_EMPTY::令牌为空"]`、`data:{}`；修复 `ret` 数组解析后自动带 `_m_h5_tk` 重试，
    第二次请求 HTTP 200（312B）并成功解析身份码，全屏显示“菜鸟驿站身份码”、二维码与过期时间，二维码上方不再出现“（无取件码）”。
- **2026-12-18 下午真机实测**（同一测试手机号仅低频发送 1 次拼多多验证码完成重新登录）：
  - 点击快递页摘要卡“平台同步”，淘宝订单同步成功：在途出现“艾本 C-200A…调频耳机”（圆通 `YT7663033696189`、订单号 `5127974497251000911`），
    点开详情显示 9 条真实轨迹；淘宝身份码显示 Code128 条码 + 动态明文 `XNST…`，并带过期倒计时。
  - 拼多多同步后在途出现“爱国者TypeC数据线…”（运单 `79170658606858`、订单号 `261218-187317634662302`），待取件 1、在途 2；
    点开拼多多卡片详情显示中通快递 8 条真实轨迹（最新“已揽件 2026-12-18 12:57:09”，最早“您已提交订单 2026-12-18 01:18:27”）。
  - 订单卡片按“标题置顶高亮 / 状态右侧 / 单号中部”显示正常（底部只显示快递公司单号，不显示平台订单号）；首页“快递取件”入口阴影恢复。
  - 2026-12-18 17:12~17:16 复测：菜鸟驿站“添加包裹”的极兔运单 `JT5558472700371` 同步后待取件卡片显示“柳园驿站 · 极兔速递”、取件码 `617-4-5403`、快递单号 `JT5558472700371`；状态栏顺序为 未发货/在途/待取件/已签收，待取件默认选中；拼多多过期登录态用 1 次低频短信验证码重新登录后同步恢复。
- 模拟器（AVD `palmzzu`）本轮用于极验 WebView 加载验证与拼多多/淘宝发码流程的辅助检查；最终短信登录结论以真机实测为准。
- 2026-12-18 17:40 模拟器验证基线：在 `F:\doubaodata\avd` 新建手机比例 AVD `palmzzu_verify`（Android 14 / API 34，1080×2340，440dpi），安装 debug 包并打开首页与快递页；四段状态顺序、默认待取件与“淘宝取件身份码”入口显示正常（`F:\doubaodata\emu_home.png`、`F:\doubaodata\emu_pickup.png`）。模拟器无真实登录态，仅用于界面与功能冒烟，不替代手机端手机体验验收；平板恢复后仅做最小生效确认。

## 5. 已知限制与后续风险

- **已实测范围**：三平台短信验证码发送、真机短信登录、登录后的包裹同步、拼多多在途包裹展示、淘宝身份码请求与全屏显示已实测通过。
  已在途列表复制单号、已签收分段、取件码接口、单号查询、新到包裹通知与首页红点等路径未逐项验证，仍需后续补充（淘宝/拼多多订单物流轨迹与淘宝身份码已于 2026-12-18 补测通过）。
- **拼多多**：仅保留短信登录与只读查询；扫码登录入口与 `PddQrClient` 已删除。物流详情已改为按订单号请求 `GET /proxy/api/order/{order_sn}/shipping` 并真机验证（`79170658606858` 中通快递 8 条轨迹），旧的 `shipping/track` 请求（返回 `非法参数 (1000)`）已移除；未发货订单列表 `order_list_v4` 的解析规则已实现，但当前测试账号无待发货订单，仍待真实订单复核；单号查询的拼多多轨迹回退接口尚未实测。
- **顺丰**：`sendValidCode` 与 `loginByMobile` 的请求体/请求头已按上游 dexdump 修正并真机验证；身份码不支持；
  `PATH_LOGIN_USER_INFO`、`getWaybillPickupCode` 请求体尚未完全还原；`timeSlice` 目前仅提供工具方法未被请求使用。
  旧版本遗留的 `extra["mimp"] != "1"` Cookie 凭证只读兼容分支保留，但已无任何新的 Cookie 登录入口。
- **淘宝**：多处响应字段采用通配/近似解析；身份码 `ret` 数组解析、`_m_h5_tk` 重试与嵌套 `identityCode` 解析已修复并真机验证；登录页 csrf/UA/commonFields 修复已真机验证。
- **京东**：登录方式与适配器、状态维护代码已全部删除；`PickupSource.JD` 仅用于兼容读取旧本地数据，不再显示入口或参与同步。
- **历史日志文件**（`.compile.log`、`.test*.log` 等）位于仓库根，来源未确认，未擅自删除。

拼多多登录与风控补充（2026-12-30）：业务请求带 `accesstoken` 头与 Cookie 双通道，URL `pdduid` 带真实用户 id（无则 `0`），全部业务与短信请求走串行 `requestGate`（间隔 ≥700ms）；网络异常（超时/断连）自动指数退避重试最多 2 次且绝不标记 `needRelogin`，HTTP 403 / 54001 / 54002 / 56001 映射 `PickupError.RiskControl`（不踢登录）。新增拼多多 App 扫码授权登录（`api/cupid/query_qr_code` → `check_qr_code` → `sigerus/auth/ticket`），同机通过存相册 + 跳拼多多 App + 2.5s 轮询完成；重登支持记住手机号 + 主动点击后 60s 内轮询收件箱自动提取登录验证码提交（排除取件码），「掉线后自动抢回会话」开关默认关闭，开启后掉线自动重登并限制 30 分钟最多 2 次自动发码。
