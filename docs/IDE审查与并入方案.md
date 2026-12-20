# IDE 审查与并入方案报告

日期：2026-12-20。状态：**只审查出报告，未实施语言中心，等大王点头。**
基线：原生 GitHub 安卓客户端 v0.28.0（`versionCode 32`，minSdk 31 / targetSdk 34 / compileSdk 34，权限仅 INTERNET、ACCESS_NETWORK_STATE、POST_NOTIFICATIONS、FOREGROUND_SERVICE(+DATA_SYNC)、REQUEST_INSTALL_PACKAGES、RECEIVE_BOOT_COMPLETED）。IDE-1 编辑器已完成。
大王硬规格（本报告全程按此判定）：语言运行时**不内置**、应用内针对性下载安装（Node.js 为主，Python 等可选）；只下官方来源、钉死 SHA-256 不符拒绝、来源标注、安装前安全审查（文件清单/异常外连遥测）、沙箱隔离最小权限网络受控、可卸载回滚、更新同校验；安卓 W^X 下下载二进制 exec 受限，优先可加载原生库包进程内运行，不可行语言如实标注走云端编译兜底，**不降 targetSdk、不绕系统限制**。

## 结论先行

1. **AIDE+ 本体不可采用**：现行闭源只发 APK，历史 AGPL 代码衍生仍受 AGPLv3 约束。只 clean-room 复刻功能形态，不看其历史源码、不反编译、不引入其 APK/插件/工具链二进制。
2. **WebCat 本体未核实到**：任务写 `webct.top`，但大王此前已纠正为 **x.webcat.top（WebCat，非 webct.top）**；2026-12-20 本次两址文本抓取均失败、公开搜索无该工具本体记录。下方映射按大王描述的「HTML 编程工具」形态推定，**非本体核实**，需大王截图/完整路径补核。
3. **W^X 决定形态**：下载的普通可执行文件在 targetSdk 34 下不能 exec；只有「原生共享库（.so）+ 脚本/标准库」经 APK 内预置 JNI 桥 `System.load()` 进程内加载这一条合规路线（详见 §4.1）。linker64 间接执行、proot loader 等变通**按硬规格排除**。
4. **逐语言分档**：本机可运行——Python（官方包，条件最干净）、Node.js（技术可行但**无官方安卓包**，与「只下官方」字面冲突，须大王裁决三选一，见 §5.1）；云端兜底——Java、Kotlin、Go、Rust、PHP（PHP 理论可自建 libphp.so，列远期评估）。无一语言判「完全不可行」，云端走已有 Actions 闭环。
5. **沙箱如实标注**：同 UID 独立进程只防崩溃，**不是**文件/网络隔离；真隔离的 `isolatedProcess` 无权限无网络，但与 Node 服务/端口预览/项目文件访问冲突且下载 .so 加载未验证。报告给两档方案与残余风险，不假装隔离（§4.5）。
6. 分期：IDE-2 语言中心（先 Python 验证全链，Node 待裁决后接入）→ IDE-3 运行调试控制台/端口预览/断点 → IDE-4 Actions 云构建闭环+模板。

---

## 一、AIDE+ 审查

来源：官方仓 README，2026-12-20 抓取（https://github.com/AndroidIDE-CN/AIDE-Plus ，仓创建 2025-08-02，18 个 Release；设备要求 Android 8.0+、arm64-v8a；当前均为 alpha 版）。上轮记录最新版 2.3.5.8-alpha6（2026-12-18）、APK 约 77.8MB，本次未复核 Release 附件体积，不作现行数字。

### 1.1 功能清单（据官方 README 自述，未装机实测）

- **编辑与预览**：语法高亮、代码折叠、粘性滚动、括号配对、书签、本地历史、软换行；符号栏/快捷工具栏/快捷键可自定义；布局 XML 实时预览+可视化设计器，Compose/Markdown/HTML/矢量图预览；大屏分屏。
- **代码分析**：Java/Kotlin 补全、实时错误、快速修复、参数提示、格式化；跨语言跳转/查找用法/重命名、查找实现、调用层次、移动类、改签名、内联；XML/Gradle/AIDL/CMake/C++ 补全与检查；Python、TS/JS、Go、Rust、PHP、Dart/Flutter、Swift、Lua 语言服务靠官方插件。
- **构建**：读 Groovy/Kotlin DSL Gradle 项目（版本目录、多模块、变体、Maven 依赖与依赖树）；自有流程用 aapt2、D8/R8，支持 Java/Kotlin 混编、KSP、注解处理、ViewBinding/DataBinding、Compose、核心库脱糖；CMake/ndk-build，NDK（r17–r31）/CMake/SDK 构建工具/LLVM 应用内下载；出 APK/AAR/JAR，插件出 AAB。**默认不运行 Gradle 插件**，完整 Gradle 转内置 Linux 环境执行。
- **调试与日志**：Android 9+ 断点/条件断点/异常断点/单步/变量查看修改/表达式求值；LogCat 浏览器页+悬浮窗（root/Shizuku/自有通道），支持 Android Studio 筛选写法。
- **终端与 Linux 环境**：系统 Shell、Termux 环境、Ubuntu/Debian/Arch（无 root，proot 路线）；Python/Node/Go/Rust/PHP/Dart 项目在内置 Linux 运行，缺依赖先安装。
- **Git**：有克隆与「Git 管理」，README 未展开覆盖面，不可宣称等价桌面 Git。
- **AI 助手**：自备接口地址与密钥（OpenAI 兼容/Responses、Anthropic、Gemini），读/搜/改项目、diff 显示、改动可撤回、写入与执行命令默认先征同意；技能/远程 MCP/子代理/长期记忆；自身可作本机 MCP 服务。
- **插件与工具**：Java/Lua 写插件扩展模板/构建步骤/预览/语言/编辑器动作/AI 工具；官方插件含多语言服务、AAB、libGDX 预览、radare2、PDF/SQLite/音视频预览、StringFog/BlackObfuscator/DexVMP/DPT Shell 等应用保护；另有 APK 分析、反编译、资源与多语言管理、图标库、Java 转 Kotlin。
- **分发与校验**：官网或 GitHub Releases 下载，三种包名可共存；应用内检查更新、下载后自动校验；每版附件 `SHA256SUMS.txt`，官方签名证书 SHA-256 公布于 README。

### 1.2 协议与闭源边界（判定：本体不采用）

- 官方自述：曾以 AGPLv3 开源，因被违规使用并以 VMP 加固 DEX 规避公开义务，**源代码不再公开，仓库只发布编译后的 APK**；基于历史 AGPL 版本的衍生作品仍必须完全公开源码、声明来源、保持 AGPLv3。
- 现行 APK **无代码复用许可**，且闭源二进制不可审计——属大王规矩「读不出源码的二进制不准搞」+ 安全审查「严重威胁整项抛弃」的适用面（不可审计即无法排除后门/遥测/异常外连）。
- **不可碰**：现行 APK 与插件二进制、历史 AGPL 源码（看了即污染 clean-room 且衍生受 AGPL 约束）、其工具链下载包（NDK/CMake/SDK/LLVM 的 arm64 重打包件，来源与校验未公开）、资产与图标。
- **可 clean-room 复刻的功能面**（只学形态、自己写）：编辑器交互（折叠/粘性滚动/书签/本地历史/符号栏自定义）、布局 XML 预览、补全与诊断的呈现方式、断点调试 UI、LogCat 筛选 UI、工具链/语言中心的管理 UI（版本/占用/安装卸载）、模板与项目向导、diff 审批式改动确认。aapt2/D8/R8/CMake/NDK/LSP/tree-sitter 等公开工具链本身按各自许可逐项审查后可用，但**本地构建不进近期分期**（维护面巨大、与 CI 不一致，正式构建走 Actions，见 §3.3）。
- 风险面（仅就「装它本人用」而言，本项目不引入）：alpha 稳定性（官方自警重要项目另行备份）、AI 外连与密钥存储未公开、插件权限面未公开、工具链下载校验未公开、MCP 服务鉴权未公开。积极面：每版 SHA256SUMS、签名公布、更新自动校验——这套校验形态值得语言中心借鉴。

---

## 二、WebCat（x.webcat.top）审查与 Node 映射

### 2.1 核实状态：本体未核实到

- 域名口径：任务文本写 `webct.top`；大王 2026-12-20 此前已纠正为 **x.webcat.top（WebCat，非 webct.top）**并补过截图（截图不在本报告可读材料内）。本报告以 x.webcat.top 为准、webct.top 为误写备查。
- 2026-12-20 本次核查：两址页面文本抓取均失败（无可确认状态码，不据此断言站点存活与否）；公开搜索「x.webcat.top WebCat HTML 编程」「"webcat.top" 编程 HTML」均无该工具本体记录（命中为无关同名项目）。**查不到，如实标注，不编造其功能清单。**
- 待大王补：本体截图或完整路径（登录后路径亦可，只看形态不代登），补到后另行核对差异、修订本节。

### 2.2 HTML 形态 → Node.js 映射（形态推定，非本体核实）

按「手机上写 HTML、点运行即预览」这类工具的通行形态，映射到 Node 运行时的对应面：

| HTML 工具形态（推定） | Node 对应（本客户端设计） |
|---|---|
| 项目列表 / 模板新建 | Node 项目列表；模板带 `package.json`+入口+启动脚本（空项目 / HTTP 服务 / Express 类 / CLI / 定时任务） |
| index.html / css / js 多标签 | 文件树+多标签（index.js / package.json / .env / README）；`node_modules` 折叠只显大小与依赖状态，不逐文件展开 |
| 编辑器：高亮/查找/格式化/符号栏 | JS/TS/JSON/MD 编辑（IDE-1 已有高亮/查找替换/符号键/补全）；符号栏补反引号、`$`、`{}`、`=>`；模块路径与 package.json 字段提示（待补） |
| 点运行 → WebView 预览、实时刷新 | 运行 = 启动**有状态进程**（非逐键刷新）；文件变化手动重启或 watch 重启二选一，默认手动 |
| 预览区（设备宽度切换） | **端口预览**：检测进程监听端口，WebView 打开 `127.0.0.1:端口`；非 HTTP 程序显「无 Web 服务，只看控制台」 |
| 浏览器控制台（console/错误行号） | **进程控制台**：stdout/stderr 分色、退出码、stdin 输入、堆栈点击跳文件行号、日志截断落盘 |
| CDN 引库 | 包管理：依赖增删、安装进度/取消/失败原因、版本锁定；原生模块（需编译）明确标不兼容，不假装能装 |
| 导出 ZIP / 分享 / 一键发布 | 导出 ZIP（默认排除 node_modules 与密钥/.env）、提交到仓库、Actions 部署包 |
| 示例教程 | Node 示例一键建项目直接运行 |

信息架构建议：**项目 / 代码 / 运行 / 预览** 四主区，包管理/环境变量/语言中心收进项目菜单与设置。先定边界：进程生命周期（后台/锁屏/被系统杀）、端口冲突策略、日志上限、依赖安装取消、环境变量隔离不随导出、代码权限面（读写文件/联网/子进程）可见可停。HTML 预览本身（静态页 WebView 渲染）可作附带面保留，与 Node 端口预览共用预览区。

---

## 三、并入方案：编辑器已有面 vs 待补面

### 3.1 IDE-1 已有面（v0.28.0，代码实查）

`core/EditorLogic.kt`（548 行）+ `ui/EditorScreens.kt`（1482 行）：

- 多标签会话（本地文件 / SAF 文件 / 仓库文件 / 草稿四类文档，脏标记、关其他标签）、文件树（本地/SAF/仓库三源，排序、隐藏文件、文件名校验、二进制识别）。
- 语法高亮（复用代码阅读高亮）、补全（前缀提取+候选）、查找替换（大小写/全词/正则、逐个/全部替换）、符号键栏、行注释切换、复制行/移动行、自动缩进、撤销重做历史（合并窗口）。
- 自动保存（本地文件；仓库文件只存草稿不自动提交）、草稿落盘恢复、仓库文件编辑后手动提交（commit message 弹窗）、同步拉取。
- 状态行（行列/语言）、行号槽。

### 3.2 待补面（按分期归属）

| 待补面 | 归属 | 说明 |
|---|---|---|
| 语言中心（下载/校验/审查记录/安装/卸载/回滚/占用） | IDE-2 | §四设计；首批 Python，Node 待裁决 |
| JNI 桥（预置小桥 .so 随 APK，`System.load` 下载的运行时 .so） | IDE-2 | 桥本身是自研代码、随包审计；运行时不内置 |
| 项目模型（项目目录、模板建项目、package.json/requirements 识别） | IDE-2/4 | 与仓库双向同步复用现有文件读写与原子提交 |
| 运行控制台（stdout/stderr/stdin、退出码、堆栈跳行、日志截断） | IDE-3 | 独立 `:lang` 进程，崩溃不拖主界面 |
| 端口预览（监听检测、WebView 打开 127.0.0.1、端口冲突提示） | IDE-3 | 仅本机回环，默认不对外暴露 |
| 断点调试（Node inspector / Python pdb 类协议、变量查看） | IDE-3 | 先做 Node `--inspect` 协议子集；做不到的如实降级为日志调试 |
| 包管理（npm/pip 依赖增删、进度取消、原生模块不兼容提示） | IDE-3 | 安装脚本默认不执行（§4.6） |
| Actions 云构建闭环（编辑→触发→日志→产物下载安装一键链） | IDE-4 | 复用签名档案/工作流生成器/下载中心 |
| 语言模板（Node/Python/Java/Kotlin/Go/Rust/PHP 项目模板+云运行 workflow） | IDE-4 | 云端语言靠模板+workflow 闭环 |
| 代码折叠/粘性滚动/书签/本地历史/格式化/LSP 级补全 | 远期可选 | AIDE+ 形态参考，工作量与收益另行评估 |
| 本地安卓构建（aapt2/D8）、插件系统、AI 助手、内置 Linux/proot | **不做** | 维护面/闭源污染/W^X 变通/外连面，与硬规格冲突；AI 若做须自备密钥+diff 审批+默认关，另行裁决 |

### 3.3 本地构建 vs Actions 云构建（取舍）

Actions 为正式构建主线：与桌面 CI 一致、签名/Release/下载安装闭环已建成、手机端体积小；代价是推送+排队+下载往返、私有仓免费额度约 2000 分钟/月（标准 Linux runner，上轮记录口径）。本地构建（AIDE+ 式）增量反馈快但不跑 Gradle 插件、复杂项目易与 CI 不一致、工具链百 MB 级且维护面巨大。结论不变：**云构建为正，本地只运行脚本语言（Node/Python），不做本地编译安卓工程。**

---

## 四、语言运行时下载中心设计

### 4.1 平台硬线 W^X（依据）

- AOSP sepolicy `app_neverallows.te` 原文：禁止对应用 home 目录文件 `execute_no_trans`（execve），注释明言这是 W^X 违规（从可写 home 加载可执行代码），仅 targetApi ≤28 兼容豁免；`app_exec_data_file` 类共享库可被 dlopen，但必须对应用不可写。来源：https://android.googlesource.com/platform/system/sepolicy/+/f83e395a4af513017c9dbaadb0ea91c0edf09ae4/private/app_neverallows.te （2026-12-20 检索）。
- 即：**下载的普通二进制（node/python/go/rustc 等可执行文件形态）在 targetSdk 34 下 exec 必被 SELinux 拒**；官方 Linux arm64 包还是 glibc 链接、与安卓 Bionic 不兼容，双重跑不了。Termux 靠 targetSdk 28 保 exec，linker64 间接执行是未获背书的口子——两者均违反硬规格，排除。
- 合规路线只有一条：**语言包 = Bionic 构建的原生共享库（.so）+ 脚本/标准库文件**，下载到应用专属目录，由 APK 内预置的自研 JNI 小桥 `System.load()` 在独立进程内加载运行。`app_data_file` 的 `execute`（dlopen 映射）权限保留，与 `execute_no_trans`（execve）是两回事。
- 前瞻：Android 17 起 targetSdk ≥37 的应用经 `System.load()` 加载的 .so 必须只读、否则拒绝（Safer Dynamic Code Loading 扩展到原生库，DEX/JAR 自 Android 14/targetSdk 34 已如此）。设计上从第一天就按此做：**下载文件先建只读、写入后落只读权限再加载**，避免将来升 targetSdk 时返工。（来源为第三方实测文，2026-12-20 检索：https://www.mobilehackinglab.com/blog/android-17-safer-dynamic-code-loading ；实施前以官方行为变更文档复核。）
- Play 政策另禁下载可执行代码；本客户端侧载分发不受政策约束，但 W^X 系统层照样生效——不以「不上 Play」为由绕系统限制。

### 4.2 逐语言官方分发渠道与安卓 arm64 可用性

| 语言 | 官方分发渠道 | 安卓 arm64 官方包 | 包形态 | 体积（核实口径） |
|---|---|---|---|---|
| Node.js | nodejs.org/dist（linux-arm64 等，SHASUMS256.txt + GPG 签名） | **无**。官方只有 glibc Linux 包，安卓不可用 | 官方为可执行文件形态；安卓可用形态只有社区 nodejs-mobile 的 `libnode.so`（Bionic） | libnode.so 样本约 62MB（62,475,584 字节，第三方实测 2026-12-17）；上轮记录 zip 约 54MB |
| Python | python.org/downloads/android（官方 Android embeddable package，aarch64/x86_64，带 Sigstore 签名与 SHA-256） | **有**。3.14 起官方二进制发布；PEP 738 Tier 3，官方明言只支持 libpython 嵌入、不支持 python 可执行文件形态 | `libpython3.x.so` + 标准库 + 外部库 .so（OpenSSL 等） | 3.14.11 aarch64 包 21.9MB（python.org 发布页 2026-12-08，SHA-256 公布于发布页）；解压后占用未实测 |
| Java | adoptium.net（Temurin，linux aarch64 tarball + SHA-256）、openjdk.org | **无官方安卓包**。Linux 包 glibc+exec 形态双重不可用 | JDK 为可执行工具链；纯 jar 编译器（ECJ）为字节码形态，安卓 ART 不能直接跑 jar，须 dex 转换，未验证 | 未核实（云端路线不下载，不估） |
| Kotlin | kotlinlang.org 文档指引 JetBrains GitHub Releases（kotlin-compiler-x.y.z.zip，带 SHA-256） | **无**。编译器是 JVM 工具链，需 JDK 运行，产物为 JVM 字节码 | jar 集合+启动脚本 | 未核实（同上） |
| Go | go.dev 下载（linux-arm64 工具链）；`GOOS=android GOARCH=arm64` 是**交叉编译目标**，不是安卓宿主工具链分发 | **无安卓宿主工具链包** | 可执行工具链 | 未核实（同上） |
| Rust | rust-lang.org / static.rust-lang.org（rustup 分发） | `aarch64-linux-android` 为 Tier 2 **目标**（std 可用），但 **host_tools=false**——无安卓版 rustc/cargo 官方分发 | 目标 std 库有、宿主编译器无 | 未核实（同上） |
| PHP | php.net/downloads（官方只发源码与 Windows 二进制，明言不为各 Linux 平台编译预编译包） | **无官方安卓包** | 源码含 embed SAPI，可自建 `libphp.so`（第三方 NativePHP 已证 ARM64 交叉编译可行，但其二进制非官方、不用） | 源码包约 15–25MB（php.net 2026-12-17 版）；自建 libphp 体积未实测 |

来源（2026-12-20 检索）：Python https://www.python.org/downloads/android/ 、https://www.python.org/downloads/release/python-31411/ 、https://docs.python.org/3/using/android.html 、https://peps.python.org/pep-0738/ ；Node https://nodejs.org/dist/v18.20.4/（官方目录无 android 项）；Kotlin https://kotlinlang.org/docs/command-line.html ；Go https://go.dev/doc/install/source ；Rust https://dev-doc.rust-lang.org/beta/rustc/platform-support/android.html ；PHP https://www.php.net/downloads.php?source=Y 、https://www.php.net/obtaining 。

### 4.3 下载中心形态（设置内「语言中心」）

每语言一张卡，全部可见可直接操作（不藏功能）：

- **标注**：语言、形态徽标（本机运行 / 云端运行）、版本、来源（官方域名+发布页）、包大小、已占用空间、SHA-256（短显+可复制全值）、审查日期与审查结论、许可。
- **操作**：下载安装 / 更新 / 卸载 / 回滚到上一版；下载进度、取消、断网续传（复用现有下载中心断点续传）；运行中禁止替换/卸载该语言。
- **目录**（应用专属 noBackup 区，与用户项目、令牌物理分开）：
  - `lang/<语言>/<版本>/` 运行时本体（只读落盘）
  - `lang/<语言>/current` 当前版本指针（原子切换，回滚即切指针）
  - `projects/<项目>/` 用户项目（与运行时分离，卸载语言不删项目）
  - 临时下载区 `lang/.tmp/`（校验通过才移入正式目录，失败即删）
- **更新**：新版与首装同校验（哈希钉死+审查记录齐备才可装）；版本单调防回滚降级攻击（回滚只允许回到本机已装过的上一版，不接受远程指定旧版）；升级失败自动保持旧版可用。
- **卸载**：一键删该语言全部版本目录释放空间，项目文件保留并提示「该语言已卸载，项目不可运行」。

### 4.4 哈希钉死与安装前审查流程

1. **来源白名单**：每语言只认 §4.2 官方域名（python.org 等）与经裁决的指定仓库；代码层 host 精确校验、拒绝重定向到白名单外；不收第三方镜像、网盘、个人站点包。注意：这与现有 GitHub 官方域名白名单是**两套**——语言中心域名须单独列册、逐项标注，不混入 GitHub 白名单、不给语言进程 GitHub 令牌。
2. **哈希钉死**：每包 SHA-256+大小+版本**预置在应用内**（随应用更新钉新哈希），不接受服务端远程下发哈希（防远程开关）；下载后校验不符立即删除并报错。Python 另验官方 Sigstore 签名；Node 若走自建路线验自有 Release 哈希+构建记录。
3. **入库前人工审查**（每包版本过一遍，记录随包元数据展示）：包内文件清单与预期一致、无多余可执行文件；ELF 检查（arm64、Bionic 链接、依赖库清单、16KB 页对齐）；字符串扫描异常外连域名/遥测端点；许可可接受。审查分寸按大王定：投入与敏感度成比例，重点查异常上传、后门、病毒下载、挖矿——但运行时 .so 是最高敏感档，清单+ELF+外连三查不可省。
4. **解压防护**：防 zip-slip 路径穿越、限制解压总大小与文件数、拒绝符号链接指向包外、拒绝设备文件/权限位异常条目。
5. **加载前复验**：每次启动语言进程前复核 .so 哈希与只读状态，防落盘后被篡改（同 UID 残余风险的对冲，见 §4.5）。

### 4.5 沙箱目录与权限（如实分档）

- **档 A（默认，自写可信代码）**：独立 `:lang` 进程（同 UID）——防崩溃、防卡死主界面，可一键杀进程、CPU/内存/时长上限。**必须明说**：同 UID 不是隔离，运行时代码技术上能读应用私有目录、能联网（应用有 INTERNET 权限，安卓无 per-process 防火墙）。对冲：令牌与签名档案本就 Keystore 加密落盘（读到是密文）、语言目录与项目目录物理分开且令牌不进其可见路径约定、环境变量不注入密钥、本地服务默认只绑 127.0.0.1、网络开关为「协作式」提示而非强制（UI 文案如实写，不假装强制关网）。
- **档 B（真隔离，纯计算场景）**：`isolatedProcess` 服务——特殊隔离进程、无自身权限、无网络、与主应用仅 Binder 通信。代价：项目文件只能经 fd 传递、Node HTTP 服务/端口预览/npm 安装基本不可用、下载 .so 在隔离进程内加载**未验证**（应用数据目录对其不可见，须 fd/memfd 加载路径）。列为 IDE-3 可选实验，不作默认承诺。
- **第三方不可信代码**（他人仓库脚本、未知 npm/pip 包）：默认不本机运行，走云端或 WebView JS 沙箱（无 Node API）；用户显式确认后才进档 A 并明示风险。
- 权限面不变：语言中心**不新增安卓权限**（不申请存储全盘、不申请 VPN 防火墙）；项目文件走应用专属目录+SAF 导入导出。

### 4.6 用户代码与依赖边界

- 运行的是大王自己的代码，风险自担；语言包本身按 §4.4 审查。
- npm/pip 安装：明示来源与风险；**安装脚本默认不执行**（npm `--ignore-scripts`、pip 只装 wheel 不跑 setup 构建）；原生扩展（需编译的 npm 包、需源码构建的 pip 包）明确标不兼容并给云端替代，不静默失败。
- 子进程：libnode 嵌入形态下 `child_process`/`cluster` 不可用（nodejs-mobile 已知限制，第三方实测一致）、stdin 需桥接实现——模板与文档须明示，不让用户踩坑后才发现。

---

## 五、逐语言运行可行性结论

| 语言 | 结论 | 依据 |
|---|---|---|
| **Python** | ✅ 本机运行（首批） | 官方 aarch64 embeddable 包（libpython.so 形态正是 PEP 738 官方推荐的唯一安卓形态）+ Sigstore/SHA-256 双验 + 21.9MB 体积最优。完全符合硬规格，无裁决冲突。 |
| **Node.js** | ⚠️ 技术可行、来源待裁决 | libnode.so 进程内加载路线成立（社区 nodejs-mobile 停在 Node 18.20.4 系、原维护方 Janea Systems 已停、转社区组织；libnode 约 62MB、每进程只能启动一次不可重启、child_process/cluster 不可用）。但**Node 官方无安卓包**，社区包不满足「只下官方」字面。见 §5.1 三选一。 |
| Java | ☁️ 云端兜底 | 无官方安卓 JDK；Linux 包 glibc+exec 双重不可用。ECJ 纯 jar 本机编译列远期评估（dex 转换未验证，不承诺）。 |
| Kotlin | ☁️ 云端兜底 | 编译器需 JVM 宿主、产物需 dex 转换，本机无合规路线；Actions 云编译回传产物。 |
| Go | ☁️ 云端兜底 | android/arm64 是交叉编译目标非宿主工具链；官方工具链 exec 形态被 W^X 挡。云端编译产物可下载查看/分发。 |
| Rust | ☁️ 云端兜底 | aarch64-linux-android Tier 2 但 host_tools=false，无安卓版 rustc/cargo 官方分发。 |
| PHP | ☁️ 云端兜底（远期可评估自建） | 官方无安卓包、只发源码；embed SAPI 自建 libphp.so 理论可行（第三方已证交叉编译），但自建维护+扩展面大，列远期，不进首批。 |

### 5.1 Node 来源三选一（待大王裁决）

- **A. 自建 libnode（推荐）**：官方 Node 源码（nodejs.org 源码包，哈希钉死）+ 公开补丁集，在自有 GitHub Actions 里交叉编译 libnode.so，发布到自有仓库 Release，应用从 github.com 自有仓下载、哈希预置钉死。来源链可审计（源码官方+构建配方公开），最接近硬规格精神；代价：补丁维护（安卓适配补丁主要来自 nodejs-mobile/Termux 的公开补丁，须逐项审）、构建时长、版本跟进人力。Node 版本可跟 LTS，不被社区 18 系锁死。
- **B. 社区包例外**：直接下 nodejs-mobile 的 libnode.so，哈希钉死+全套审查。最快，但违反「只下官方」字面、版本停 18 系（安全更新与新 API 缺失，如 node:sqlite 无）、16KB 对齐须实测。须大王明示例外。
- **C. Node 只云端**：编辑+Actions 运行，本机不跑 Node。最干净但违背「Node 为主、本机针对性下载」初衷，端口预览/离线运行全无。

### 5.2 体积与安全评估

- **体积**：应用本体不涨（运行时不内置，JNI 小桥可忽略）；按需下载 Python 21.9MB / Node 约 54–62MB（口径见 §4.2），卸载即释放。对比 AIDE+ 本体+工具链百 MB 级常驻，本方案占用可控且可见。
- **安全**：最大风险面是「下载的 .so 以应用身份运行」——对冲靠来源白名单+哈希钉死+入库审查+只读落盘+加载前复验；残余风险是同 UID 隔离上限（§4.5 档 A 明示）与上游供应链（官方包被投毒时哈希钉死只能保证「下到的是钉死的那包」，审查记录是第二道）。更新同校验、禁远程下发哈希，杜绝远程开关。
- **未验证项**（实施期真机实测，不预先承诺）：主力机（安卓约 16）`System.load()` 下载的 libpython/libnode 成功率与 16KB 对齐、独立进程控制台流/端口预览/进程回收、哈希失败与断网续传全链、卸载释放空间、档 B 隔离进程加载 .so 可行性。

---

## 六、分期计划

| 期 | 内容 | 前置 | 风险 |
|---|---|---|---|
| **IDE-2 语言中心** | 设置内语言中心 UI（卡片/标注/占用）；下载-校验-审查记录-安装-卸载-回滚全链；JNI 桥+`:lang` 独立进程；**Python 首批**验证全链；Node 按 §5.1 裁决接入（A 则先建 Actions 自建流水线） | 大王点头+Node 三选一裁决 | 中：.so 加载真机兼容、16KB 对齐 |
| **IDE-3 运行调试** | 进程控制台（stdout/stderr/stdin/退出码/堆栈跳行/日志截断）；端口预览（监听检测+WebView 回环预览）；包管理（npm/pip，安装脚本默认关）；断点调试子集（Node inspector、Python 调试协议，能做多少如实标）；档 B 隔离实验（可选） | IDE-2 | 中高：进程生命周期、调试协议子集边界 |
| **IDE-4 云构建闭环+模板** | Java/Kotlin/Go/Rust/PHP 模板+云运行 workflow（触发/日志回显/产物下载）；安卓工程模板编辑→云构建→签名→下载安装一键链；Node/Python 项目模板与示例；导出 ZIP（排除依赖与密钥） | IDE-2（可与 IDE-3 并行部分） | 低中：云端往返体验、Actions 额度 |

每期独立小版本、完成即报、真机验收后才算交付；不攒大提交。

**明确不做**：引入 AIDE+ 二进制/插件/历史源码、降 targetSdk、linker64/proot 变通 exec、下载可执行文件形态运行时、内置 Linux 环境、本地安卓编译、AI 外连默认开、语言进程接触 GitHub 令牌与签名档案明文。

---

## 七、待大王裁决项

1. **Node 来源三选一**（§5.1）：A 自建 libnode（推荐）/ B 社区包例外 / C 只云端。
2. **IDE-2 是否开工**：先 Python 验证语言中心全链，Node 随裁决 1 接入；还是等 Node 路线定死再一起开。
3. **沙箱档位**：默认档 A（同 UID 独立进程+明示残余风险）是否接受；档 B 真隔离实验是否要做。
4. **WebCat 本体补核**：截图/完整路径补给后修订 §二（不阻塞 IDE-2）。
5. PHP 自建 libphp、Java ECJ 本机编译：远期评估是否立项（默认不立项、云端兜底）。

未核实项汇总：WebCat 本体形态、AIDE+ 当前版附件体积、Python 包解压后占用、Node 自建补丁集清单与构建时长、档 B 加载 .so 可行性、ECJ dex 路线。均已标注，未编造。
