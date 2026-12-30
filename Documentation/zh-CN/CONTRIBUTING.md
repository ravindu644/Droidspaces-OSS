[English](../../CONTRIBUTING.md) | 简体中文

# 参与 Droidspaces 贡献

## 理念

> 一个不存在的功能，好过一个有 Bug 的实现。

Droidspaces 运行在两种截然不同的平台上：Android（硬件范围从古老的厂商冻结 3.10 内核到
现代 GKI 设备，涵盖数十种 SoC 和 OEM）以及 Linux 桌面环境。一个在你的环境上能正常工作、
却在别人的环境上会出问题的补丁，不是贡献，而是倒退。每一个被合入核心的改动，都必须毫无
例外地遵守这份契约。

这份理念的另一半，是关于代码库本身的。十行能完成工作的代码，胜过一百行做同样事情的代码。
复用胜过重写。本项目经历过的最大一次清理，正是因为总在既有代码旁边另写新代码、而不是扩展
它，代价是删掉 1,550 行代码，以及修复一整类主机 root 命令注入漏洞。下面的
[复用清单](#复用清单)存在的意义，就是让你永远不必猜测某个东西是否已经存在。

## 非目标

**让 Droidspaces 躲过 root 检测或完整性检测，不在本项目范围内。** 这包括 Momo、Native Test、
Duck Detector 和 Play Integrity 等，以及它们查找的每一种痕迹：`mountinfo` 中的挂载、抽象
套接字、`/dev/pts` 节点、网络接口、进程名。Droidspaces 是容器运行时，LXC 和 Docker 同样不会
隐藏自己。提出这类要求的 issue 和 pull request 会被直接关闭，不作讨论。如果你需要它，请放在
你自己的 fork 里维护。

## 平台范围

Droidspaces 核心必须同时在 Android 和 Linux 上正确工作。这两个环境不可互换，必须作为独立
的目标平台对待。

### 平台检测

代码库提供 `is_android()` 用于运行时平台检测：

```c
int is_android(void) {
  static int cached_result = -1;
  if (cached_result != -1)
    return cached_result;

  /* 优先级 1：检查是否处于 Recovery（如 TWRP） */
  if (access("/system/bin/recovery", F_OK) == 0) {
    cached_result = 0;
  }
  /* 优先级 2：检查核心 Android 系统标记 */
  else if (access("/system/build.prop", F_OK) == 0 ||
           access("/system/bin/app_process", F_OK) == 0) {
    cached_result = 1;
  }
  /* 回退：非标准 Android 环境 */
  else {
    cached_result = 0;
  }

  return cached_result;
}
```

**任何 Android 独有的功能或行为必须用 `is_android()` 进行防护。**
**任何 Linux 桌面独有的功能或行为同样必须进行防护。**

不要假设运行时环境。不要让 Android 专用代码在 Linux 上执行，反之亦然。未做平台守卫的假设
将导致 PR 被拒绝。

## 内核兼容性

**最低支持内核：3.10**

这是一个硬性底线，不是建议。如果你的实现依赖某个不存在于 3.10 内核的 syscall、`/proc`
接口、namespace 特性或内核配置，它将不会被合入核心。

- 不要使用 `openat2(2)`，5.6 之前不可用。
- 不要只依赖 cgroup v2，cgroup v1 必须保持可用。一个控制器同一时间只挂在一个层级上，而
  Android 把 memory 和 cpu 留在 v1，所以任何访问控制器文件的代码都要用
  `ds_cgroup_ctrl_dir()` 来定位它。
- 不要假设 `clone3(2)`、`pidfd_*` 或任何 5.x 之后才有的 API。
- 如果存在回退路径，就实现它。如果没有，那这个功能不属于核心。

这同时适用于 Android 和 Linux 目标平台。现代桌面内核并不能豁免你的补丁。

请在运行旧内核的真实硬件上测试你的改动。模拟器和现代原生内核不算充分验证。

## SoC 与 OEM 覆盖（Android）

Droidspaces 运行在高通、Exynos、联发科和紫光展锐的芯片上，运行在与主线差异极大的 OEM
内核之下。你的补丁在提交前必须在具有代表性的一批环境上测试过。

请在 PR 中明确写出你在哪些设备和内核版本上测试过。未经测试的兼容性声明一律视为未测试。

针对某一个 SoC 系列或 OEM 内核特有行为的补丁，**只有在 Droidspaces 能够在运行时适配该
行为的前提下**才可接受，也就是通过检测、条件代码路径或优雅回退来处理，并且不能让未受影响
的硬件出现回归。如果修复无法这样泛化，它属于下游分支，不属于核心。

## Android App 改动

App 的最低要求是 **Android 8（API 26）**。对 Android App 的改动不得引入任何在 Android 8
上会出问题的依赖、API 调用或行为。

在发起 PR 之前，请在 Android 8 上测试。仅在较新的 Android 版本上测试是不够的。

## 构建

### C 后端

```
make native            # 为当前主机架构构建
make aarch64           # 交叉构建：aarch64、x86_64、armhf、x86、riscv64
make debug-hardened    # 带 ASan、UBSan、LSan 的构建，用于排查内存问题
make all-build         # 构建全部架构
make all-tarball       # all-build 再加上发布用 tarball
make bump NEW=x.y.z    # 设置 droidspaces.h 中的 DS_VERSION
make format            # 用仓库的 .clang-format 对 src/ 执行 clang-format
make clean
```

不带目标的 `make` 只会打印帮助，不会构建任何东西。所有构建都在 amd64 的 Debian 13 上运行，
实体机或容器都可以：`sudo scripts/debian-musl-cross.sh` 会用 Debian 自己的软件包为每个架构装好
musl 交叉编译器，CI 和 F-Droid 也是这样获取的。其他发行版没有为手机架构打包 musl，所以在那些
系统上，请在 Debian 13 容器里构建。
[`debian-container`](https://github.com/ravindu644/Droidspaces-OSS/releases?q=debian-container)
这个 release 就是一个这样的容器，每周根据 `container/Debian-13-build.Dockerfile` 重新构建：它是一个
Droidspaces rootfs，带有工具链、JDK、Android SDK 和预热好的 gradle 缓存，用其中的 `debian`
用户就能构建后端和 App。`container/build.sh` 可以在本地生成同样的 tarball。

构建是增量的：改一个头文件只会重新编译包含它的目标文件，未改动的架构则什么都不做，所以
`make native` 之后再 `make aarch64` 只会完整构建一次，之后不再重复。目标文件放在
`output/.obj/<arch>` 下。编译器或 `CFLAGS` 的变化不会被跟踪，改了这些请先 `make clean`。

常用选项：`V=1` 显示完整编译命令行，`NO_STRIP=1` 保留符号。

构建启用了 `-Wall -Wextra -Wpedantic -Werror`，以及格式化、变量遮蔽和截断相关的警告。一个
警告就是一次构建失败，而不是一条评审意见。

新增 `.c` 文件时必须把它加进 Makefile 的 `SRCS`。这里没有通配符。

版本号从 `src/include/droidspaces.h` 中的 `DS_VERSION` 提取。`make bump NEW=x.y.z` 会改写它；
其他地方都不带版本号。

### Android App

在 `Android/` 目录下：

```
./build.sh             # debug APK
./build.sh release     # 签名的 release APK
```

请使用脚本，而不要直接调用 gradle。APK 构建会为四个手机架构运行 `make`，并把
`output/droidspaces-<arch>` 和 `output/busybox-<arch>` 作为生成的资源打包，所以它和后端构建
一样在 Debian 13 上运行，也永远不会读取你手动复制的二进制。它还需要 JDK 和 Android SDK：CI 用的是
Debian 的 `openjdk-21-jdk-headless` 和 `sdkmanager`。BusyBox 通过 `make busybox-<arch>` 从
`external/busybox` 子模块构建，所以克隆之后请运行一次 `git submodule update --init`。

### CI

`.github/workflows/ci.yml` 会在每次 push 和 pull request 时执行 `make all-tarball`、
`scripts/mkdeb.sh` 以及 gradle release 构建，然后针对 x86_64 构建运行 `make test`。构建在
Debian 13 容器中进行，使用 `scripts/debian-musl-cross.sh`、Debian 的 JDK 21 和 `sdkmanager`，
这正是 F-Droid 重新构建发布版本时所用的环境，所以请保持不变：换成其他来源的工具链，F-Droid 的
APK 就会和我们的不一致。它**不会**检查代码格式，所以运行 `make format` 是你的责任。

发布就是打一个标签：`make bump NEW=x.y.z`，提交，然后推送标签 `vx.y.z`。CI 会拒绝与
`DS_VERSION` 不一致的标签，并发布 APK、tarball、Debian 包和 `SHA256SUMS` 文件，附带自上一个
标签以来每个提交的更新日志。

发布公告用的 Telegram 海报由
`python3 scripts/release-post/release_post.py --theme <palette> --style <style>` 渲染到
`output/release-post/`，可选用 App 的任意一个 `ThemePalette`，以及三种样式（`cookies`、`rack`、
`shapes`），两个参数都可以传 `all`。它从代码树中读取版本号、标志、字体和调色板，所以两次发布
之间无需修改。海报里的手机是 `screen.html`，也就是用 HTML 重画的 **主页** 标签页：App 里的这个
标签页改了，那里也要跟着改。

`python3 scripts/readme-hero/readme_hero.py` 会重新绘制 README 的中英文头图，以及网站的链接预览图
（`output/readme-hero/og-image.png`，在网站上的位置是 `assets/images/og-image.png`）。它从
`README.md` 读取二进制大小，所以这个数字变了就要重新运行；图中的终端截图过时了，则带上 `--shot`
运行。

## 代码风格

### 不要使用长破折号

代码里不要，注释里不要，提交信息里不要，文档里也不要。用逗号、句号，或者把句子重写一遍。

### 不要使用 ASCII 分隔线注释

不要一整行的 `-----`，不要 `=====`，不要方框式的段落标题。每个文件顶部的 SPDX 许可证声明
保留。`src/` 中已有的分隔线早于这条规则，正在单独清理中。不要再新增。

### 注释要像人话

说明代码为什么这么做，或者不这么做会出什么问题。只是把下一行代码重复一遍的注释是噪音。

```c
/* 差 */
/* 计数加一 */
count++;

/* 好 */
/* netd 每次重启都会清掉我们的规则，所以每个周期都要重新写入 */
install_policy_rules(cfg);
```

后端有些地方已经做得很好了。`src/include/security/security.h` 记录了调用顺序约束（
`ds_ksu_neutralize_root_escape` 必须在 `ds_seccomp_apply_minimal` 之前运行，并写明了
原因），`ds_bind_mount_socket` 用它所堵住的竞态来解释为什么要用 `O_NOFOLLOW`。这就是标准。

### 十行胜过一百行

先想能不能删，再想要不要加。目标是在正确的位置做最小的改动。在错误位置的最小改动，只是
第二个 Bug。

### C 语言约定

- 使用 C89 块注释（`/* ... */`）。`src/` 中没有 `//` 注释。
- 默认 `static`。只有当函数的原型被加进头文件时，才去掉 `static`：该目录的公开头文件
  `src/include/<folder>/<folder>.h`，放在定义它的那个文件的 `/* file.c */` 标签下；
  如果只有同一目录的文件调用，就放进与源文件同目录的 `internal.h`（`src/<folder>/internal.h`）。
- 新的常量或类型放进拥有它的那个目录的头文件（`net/net.h`；`struct ds_config` 及其内嵌的
  类型放在 `config/config.h`），即使其他目录也会用到。
  `src/include/droidspaces.h` 只放全项目通用的内容。
- 新的跨模块函数使用 `ds_` 前缀。遗留的无前缀名称（`read_file`、`mkdir_p`、`run_command_quiet`、
  `domount`）保持原样，不要重命名，也不要在新代码中模仿它们。
- `is_*` 用于判定函数，`check_*` 用于可能打印输出的探测函数，`setup_*` 与 `cleanup_*`
  成对表示生命周期，`print_*` 用于纯输出，`free_*` 用于释放。
- 常量用 `DS_` 加全大写下划线。结构体用 `struct ds_*`。`_t` 后缀只用于 typedef。
- 头文件保护宏形如 `#ifndef DROIDSPACES_H`，并以带名字的 `#endif /* DROIDSPACES_H */` 结束。
  不使用 `#pragma once`。
- 没有 `xmalloc` 之类的封装。使用普通的 `malloc` 并显式检查 NULL；只要大小有上界，就优先
  使用定长缓冲区。`struct ds_config` 几乎全是定长字段，原因正在于此。
- 每个持有堆内存的 API 都记录了它的释放函数。请沿用这个做法。

### Kotlin 约定

- 状态放在 ViewModel 里，不要放在有状态的 Composable 里，也不要放在 `util` 单例里。
- 列表使用带稳定 key 的 `LazyColumn` 渲染。
- 颜色取自 `MaterialTheme.colorScheme`，字体取自 `MaterialTheme.typography`，动画时长取自
  `MaterialTheme.motionScheme`。不要写死这些值。圆角、间距以及其他所有视觉数值取自
  [DESIGN.md](../../DESIGN.md)。
- 任何进入 root shell 的值都必须经过 `ContainerCommandBuilder.quote()` 或白名单校验。
  没有例外。

## 提交规范

- 改动任何 `.c` 或 `.h` 文件后，提交前先运行 `make format`。
- 每个提交都要签名：`git commit -s`。
- 不要为 AI Agent 添加 `Co-Authored-By:` 尾注。人类共同作者是可以的。
- 标题用祈使语气；当改动不是一目了然时，在正文里说明为什么。

| 前缀 | 用于 |
| --- | --- |
| `app:` | Android App 改动，具体场景用 `app: fix:` 和 `app: refactor:` |
| `fix:` | 后端 Bug 修复 |
| `refactor:` | 不改变行为的后端重构 |
| `feat:` | 新的后端功能 |
| `docs:` | 文档 |
| `net:` `mount:` `seccomp:` `daemon:` | 限定子系统的后端改动 |
| `fix(security):` | 任何安全相关改动，两端都适用 |

## 复用清单

在写任何新东西之前先查这份清单。如果已经有相近的东西，就扩展它，而不是另加一个同类。
Android 路径相对于 `Android/app/src/main/java/com/droidspaces/app/`，C 路径相对于仓库根目录。

这份清单回答"该用什么"；[DESIGN.md](../../DESIGN.md) 回答"它该长什么样"，用于这里没有东西适用、你必须新建组件的场景。

### Android：表单与可复用界面

| 符号 | 路径 | 何时使用 |
| --- | --- | --- |
| `ContainerConfigHost(title, onBack, bottomBar, state, onStateChange, ...)` | `ui/component/ContainerConfigHost.kt` | 任何编辑容器设置的界面。它在同一个导航目的地里承载根表单及其各个子页面 |
| `ContainerConfigForm(state, onStateChange, onOpenPage, ...)` | `ui/component/ContainerConfigForm.kt` | 配置界面的根表单。新选项加进这个文件或它的某个子页面，绝不要另写一个表单 |
| `DraftPageScaffold(title, dirty, canSave, onSave, onClose, confirmLabel) { }` | `ui/component/ContainerConfigHost.kt` | 配置子页面：只要页面规则通过，返回时保留草稿；规则不通过时提示是否放弃。`confirmLabel` 会改为显示一个明确的确认按钮。基于 `ConfigPageScaffold` 构建 |
| `ContainerConfigState` | `util/ContainerConfigState.kt` | 可编辑配置的唯一真相来源。新字段加在这里，不要另建平行的状态类 |
| `ContainerInfo.toConfigState()` / `.withConfig(state)` | `util/ContainerConfigState.kt` | 用容器数据预填表单，或把编辑结果写回去 |
| `InitServiceScreen(containerName, titleRes, isAvailable, fetchRows, filters, ...)` | `ui/screen/InitServiceScreen.kt` | 支持一个新的 init 系统。提供这几个 lambda 即可，不要另写界面。`unitPages` 用于 systemd 针对单个单元的页面 |
| `InitServiceRow`、`ServiceAction`、`InitServiceFilterChip`、`StateWord`、`UnitPages` | `ui/screen/InitServiceScreen.kt` | 把某个 manager 的服务列表映射进共享界面。每个动作自带文案，筛选计数与筛选用的是同一个判断函数，因此不会出现偏差 |
| `NetworkModePage(...)` | `ui/component/NetworkModePage.kt` | 网络模式列表以及每种模式的设置（NAT、网关、macvlan）。某个模式的设置加在这里。同一文件中的 `netModeLabel(mode)` 给出模式的名称 |
| `UpstreamPickerSheet`、`HostInterfaceSheet`、`GatewayLanSheet`、`AddPortForwardSheet` | `ui/component/NetworkSheets.kt` | 向网络页面的各个列表中添加条目，以及设置网关的 LAN |
| `EnvironmentVariablesPage`、`PrivilegedModePage`、`BindMountsPage`、`CorePinPage` | `ui/component/` | 持有草稿的配置子页面 |
| `ConfigPageScaffold(title, onBack, bottomBar, scrollable, ...) { }` | `ui/component/ContainerConfigHost.kt` | 向导的一步，或没有草稿的配置子页面：顶栏、内容与底栏 |
| `SwitchBlock(open, switch) { }` | `ui/component/ContainerConfigForm.kt` | 开关打开后，在它下方展开自己的设置 |
| `DsDropdown(label, selected, options, displayName, onSelect, ...)` | `ui/component/DsDropdown.kt` | 任何下拉选择框。不要自己手写 `ExposedDropdownMenuBox` |
| `MonoField(value, onValueChange, label, ...)` | `ui/component/MonoField.kt` | 每一个承载后端原样读取的值的单行输入框：路径、网卡名、flag、DNS。数字输入框和环境变量编辑器另有各自的实现。同一文件中的 `errorIcon(isError)` 是每个可能出错的输入框的尾部图标 |
| `FocusUtils`、`rememberClearFocus()` | `ui/util/FocusUtils.kt` | 输入法动作，以及收起键盘。`MainActivity` 已经会在每个界面上未被消费的点击时清除焦点 |

### Android：对话框

| 符号 | 路径 | 何时使用 |
| --- | --- | --- |
| `DsDialog(onDismiss, modifier, scrollableContent, footer) { }` | `ui/component/DsDialog.kt` | 每个对话框。操作按钮放进 `footer`，绝不要放进内容区，否则在较矮的屏幕上会被挤掉。绝不要设置宽度、内边距或滚动 |
| `DialogDismissButton(label, onDismiss)` | `ui/component/DialogFooterRow.kt` | 只有"关闭"一个操作的对话框的 `footer` |
| `DialogCloseButton(onClick, enabled)` | `ui/component/DialogCloseButton.kt` | 从顶部关闭的内容标题旁的叉号：日志弹窗、关于页 |
| `DialogFooterRow(dismissLabel, confirmLabel, onDismiss, onConfirm, confirmEnabled, destructive)` | `ui/component/DialogFooterRow.kt` | 每个对话框和底部弹窗的两个操作按钮。删除或清空类操作请传 `destructive = true`，绝不要只改颜色 |
| `FilePickerDialog(onDismiss, onConfirm, title, showFiles, allowRoot)` | `ui/component/FilePickerDialog.kt` | 选择主机路径或文件 |
| `HardwareAccessDialog(onConfirm, onDismiss)` | `ui/component/HardwareAccessDialog.kt` | 需要手动输入确认短语的开启流程 |
| `DsBottomSheet(onDismiss, title, footer, subtitle, titleAction, locked, ...) { }` | `ui/component/DsBottomSheet.kt` | 覆盖在目标页面上方的简短"添加"表单。`footer` 规则与 `DsDialog` 相同。其中的按钮通过 `close { }` 离开，弹窗会先滑出 |
| `DiscardEditsDialog(explicit, onDiscard, onKeepEditing)` | `ui/component/ContainerConfigHost.kt` | 带着未应用的编辑离开页面时。`rememberDraftBack` 会替你弹出它 |
| `ConfirmPhraseField(value, onValueChange, instruction, phrase, ...)` | `ui/component/DangerousActionConfirm.kt` | 需要手动输入才能通过的确认。与 `WarningBlock` 和 `DialogFooterRow` 组合使用 |
| `LogSheet(title, logs, onDismiss, subtitle, onClear, locked)` | `ui/component/LogSheet.kt` | 无需用户守着的操作的日志。操作进行时 `locked` 让它无法关闭。不允许离开的操作请用 `OperationPage` |
| `ProgressDialog(message, detail)` / `ErrorLogsDialog(logs, onDismiss, onViewLogs)` | `ui/util/DialogUtils.kt` | 不能离开的短时操作，或失败命令的日志 |
| `RootfsRepoSheet(onDismiss, onInstall)` | `ui/component/RootfsRepoSheet.kt` | rootfs 仓库浏览器，含搜索与仓库管理 |
| `BugReportDialog(onDismiss)` | `ui/component/BugReportDialog.kt` | 收集问题报告 |
| `NoLeavingLine(containerName, isRunning)` | `ui/component/ExportContainerDialog.kt` | 启动长时操作的对话框里的那行提示：操作开始后不能离开，并且会先停止容器 |

有些对话框是某个界面私有的（`ui/screen/ContainersScreen.kt` 中的
`UninstallConfirmationDialog` 与 `ImageSizeDialog`，`ui/screen/ContainerTerminalScreen.kt`
中的 `UserPickerDialog`，`ui/screen/SettingsScreen.kt` 中的语言和关于对话框）。不要导入，
也不要复制它们。

### Android：栏、按钮、菜单与反馈

| 符号 | 路径 | 何时使用 |
| --- | --- | --- |
| `DsTopBar(title, onBack, close, subtitle, low, actions, ...)` | `ui/component/DsTopBar.kt` | 每个页面的顶栏。`close` 会把返回箭头换成叉号 |
| `PrimaryActionBottomBar(label, icon, onClick, ...)` | `ui/component/PrimaryActionBottomBar.kt` | 任何向导或全屏页的"下一步""安装""继续"底栏。接受 `content` 插槽的重载用于需要切换按钮内容的场景 |
| `SaveActionBottomBar(isSaved, isSaving, canSave, onSave, ...)` | `ui/component/SaveActionBottomBar.kt` | 带"保存 / 保存中 / 已保存 / 保存失败"状态的保存底栏 |
| `DsTonalButton(label, onClick, modifier, icon, enabled, neutral)` | `ui/component/DsButton.kt` | 页面上任何次要按钮：添加、重试。`neutral` 用于可用但不推荐的操作，例如取消。`ButtonLabel(label, icon)` 是所有按钮的内部布局 |
| `ConnectedButtons(options, selected, label, onSelect)` | `ui/component/ConnectedButtons.kt` | 从几个短词中选一个 |
| `DsRefreshButton(contentDescription, onRefresh, ...)` | `ui/component/DsRefreshButton.kt` | 任何刷新图标按钮。`onRefresh` 运行期间，加载指示器会占据它的位置 |
| `DsMenu(expanded, onDismiss, items, destructive, more, ...)` + `DsMenuItem` | `ui/component/DsMenu.kt` | 任何菜单，包括三点菜单和用来选值的菜单。空间放得下的操作它会全部显示；选值的菜单最多显示六个半条目，其余靠滚动。绝不要直接用 `DropdownMenu` |
| `PullToRefreshWrapper(onRefresh) { ... }` | `ui/component/PullToRefreshWrapper.kt` | 任何下拉刷新的列表或标签页内容 |
| `showSuccess/showError(snackbarHostState, message)` | `ui/util/SnackbarUtils.kt` | 所有 Snackbar，显示在 `DsSnackbarHost(hostState)` 里。不要直接调用 `showSnackbar` |
| `Context.openUrl(url)`、`Context.copyText(label, text)`、`Context.copyLog(label, lines)` | `util/ContextUtils.kt` | 打开链接（没有浏览器时不会崩溃），以及把文字或整份日志放进剪贴板 |
| `rememberPermissionRequest(permission, title, rationale, settingsIntent)` | `ui/component/PermissionRequest.kt` | 申请 Android 权限，被拒绝后说明理由。终端或控制台会话之前用 `rememberSessionNotificationRequest()`，没有这项权限就不会打开。长时操作之前用 `rememberOperationNotificationGate()`，放在流程的第一步，没有这项权限就不会继续 |
| `FloatingActionButtonMenu` + `ToggleFloatingActionButton` | `ui/screen/ContainersScreen.kt` | 有不止一个悬浮操作的界面。照搬那段代码，绝不要堆叠多个 FAB。见 DESIGN.md "Add button" |
| `SetupPage`、`SetupFrame`、`SetupHero`、`SetupBody`、`SetupActionBar` | `ui/component/SetupHero.kt` | 首次设置流程的页面，或外观与之相同的页面 |

### Android：卡片与列表项

| 符号 | 路径 | 何时使用 |
| --- | --- | --- |
| `SettingsGroup { }` + `GroupHeader(text)`、`GroupIntro(text)` | `ui/component/SettingsGroup.kt` | 页面上任何一组行，以及它的标题和两者之间的说明文字 |
| `RowGroup { }` / `CappedRowGroup { }` | `ui/component/SettingsGroup.kt` | 对话框或底部弹窗里的分组。带上限的那个在 `ui/component/ListEntryCards.kt` 中，用于会变长、且下方还有输入框的列表 |
| `Modifier.groupRow()` / `Modifier.groupRow(index, count)`、`GroupGap` | `ui/component/SettingsGroup.kt` | 自己构建的行的底面，以及两行之间的间隙。第二种形式用于 `LazyColumn` 中的分组 |
| `GroupRow(title, modifier, leading, supporting, error, trailing, ...)` | `ui/component/SettingsGroup.kt` | 所有行内部的布局。只有下面的行都不适用时才直接调用。`RowIcon(icon)` 是它的前置图标 |
| `NavRow(title, onClick, icon, value, summary, error, external, ...)` | `ui/component/SettingsGroup.kt` | 分组中打开某个页面、并显示当前值的行。`external` 用于会离开应用的行 |
| `RadioRow(title, description, selected, onClick, fontFamily, delete, ...)` | `ui/component/SettingsGroup.kt` | 单选列表的一个选项，页面和对话框中都用它 |
| `ContainerTypeChoice(unprivileged, onPick, blocker, only)`、`ContainerTypeFacts(unprivileged, converting, current)` | `ui/component/ContainerTypeFacts.kt` | 容器类型单选组，以及每种类型的利弊说明。安装向导和转换页面都由它们组成 |
| `LiveText(value, live, style, ...)` | `ui/component/SettingsGroup.kt` | 需要先读取才能显示的值：读到之前它的位置留空，或放加载指示器，读到后淡入。`old` 会把上次打开时留下的值调暗，直到重新读取。`GroupRow`、`NavRow`、`FactLine` 和 `UsageMeter` 也接受这两个参数，`FactRow` 接受 `live`，所以请优先用它们 |
| `FactRow(icon, title, summary, mono)` | `ui/component/SettingsGroup.kt` | 分组中只陈述信息的行 |
| `GroupBlock { }` + `FactLine(label, value, mono)` | `ui/component/SettingsGroup.kt` | 同一事物的多条信息，放在一个没有间隙的块里 |
| `IconFact(icon, value, label)` | `ui/component/SettingsGroup.kt` | 图标旁边只放数值，多个一起放在 `FlowRow` 里，用于放不下标签的地方。`label` 给 TalkBack 用 |
| `DsSearchBar(query, onQueryChange, placeholder, ...)` | `ui/component/DsSearchBar.kt` | 可筛选列表上方的搜索框 |
| `EntryRow(text, onDelete, ...)` / `AddEntryButton(label, onClick)` | `ui/component/ListEntryCards.kt` | 可编辑列表：分组里的条目，以及分组下方的添加按钮 |
| `EntryGroup(visible) { }`、`GroupAddButton(label, count, onClick)` | `ui/component/NetworkModePage.kt` | 配置子页面上的同类列表：分组随条目出现和消失，每个条目放在 `AnimatedRemoval` 里 |
| `GroupField { }` | `ui/component/SettingsGroup.kt` | 分组内的输入框，内边距与行一致 |
| `WarningBlock(meaning, text, title, ...)` + `BlockMeaning` | `ui/component/WarningBlock.kt` | 所有带颜色的提示框：信息、成功、注意、危险。值填错时应在输入框上报错，而不是用它 |
| `screenGutter()`、`rowInset()`、`iconButtonInset()`、`isCompactWidth()`、`isShortHeight()` | `ui/component/SettingsGroup.kt` | 窄窗口和矮窗口下的边距与布局切换。见 DESIGN.md "Small screens" |
| `Modifier.scrollbar(state, beside)` + `DialogListHeight` | `ui/component/Scrollbar.kt` | 在对话框、底部弹窗或菜单内滚动的列表 |
| `rememberCodeScrollState()` | `ui/component/Scrollbar.kt` | 横向滚动的代码。打开时停在行首，在阿拉伯语和波斯语下也是如此 |
| `rememberAnimatedEntries(items, loading, key)` + `AnimatedListEntry(entry) { }` | `ui/util/AnimatedListItems.kt` | 卡片会增减的 `LazyColumn`，或只在某些时候才出现在分组里的行 |
| `DsSlider(value, onValueChange, valueRange, ...)` | `ui/component/DsSlider.kt` | 任何滑块。绝不要在调用处给裸的 `Slider` 重新定样式 |
| `SwitchItem(icon, title, summary, checked, onCheckedChange, ...)` | `ui/component/SwitchItem.kt` | 只有开和关的设置 |
| `ContainerCard(container, checking, last, actions, icons)` + `ContainerCardActions` | `ui/component/ContainerCard.kt` | **容器** 标签页上的一个容器。新增操作加进 `ContainerCardActions`，不要新增参数。`icons` 由 `rememberContainerFactIcons()` 创建，整个列表只创建一次 |
| `RunningContainerCard(name, live, waiting, onOpen, onTerminal, onAnland)` | `ui/component/RunningContainerCard.kt` | **面板** 上的一个运行中容器 |
| `DroidspacesStatusCard(status, refreshTrigger, onClick)` + `DroidspacesStatus`、`AppUpdateCard(update, onClick)` | `ui/component/DroidspacesStatusCard.kt` | **主页** 上的后端状态，以及它下方的应用更新 |
| `SystemInfoCard(refreshTrigger)`、`LoginUserRow(containerName, users, onOpen, onCopied)` | `ui/component/` | **主页** 上的设备信息，以及容器页面上的登录命令行 |
| `EmptyState(icon, title, description, onRetry)`、`ErrorState`、`RootUnavailableState`、`KernelUnsupportedState` | `ui/component/EmptyState.kt` | 任何空列表、后端不可用、无 root，或后端无法运行的内核 |

### Android：状态与指示器

| 符号 | 路径 | 何时使用 |
| --- | --- | --- |
| `DistroIcon(icon, state, ring)` + `DistroIconState` | `ui/component/DistroIcon.kt` | 容器的图标，同时也是它的状态。绝不要用状态圆点或胶囊标签，旁边始终写出状态文字 |
| `UsageMeter(label, value, fraction, stacked, live)` | `ui/component/UsageMeter.kt` | 某样东西用了多少：CPU、内存、磁盘 |
| `LoadingIndicator(size, modifier, color)` + `LoadingSize` | `ui/util/LoadingIndicator.kt` | 行内加载圈。选一个 `LoadingSize`，不要写裸的 `.size(n.dp)` |
| `LoadingContent(loading, message) { }` | `ui/util/LoadingIndicator.kt` | 等待首次结果的页面。加载指示器会淡出并过渡到内容。`FullScreenLoading` 只有指示器本身 |
| `LoadingIndicator`、`MaterialShapes` | `androidx.compose.material3` | Expressive 指示器和形状来自库本身；`ui/util/LoadingIndicator.kt` 只封装了尺寸，`ui/component/` 中的 `MorphShape` 是介于两个形状之间的形状 |
| `TerminalConsole(logs, modifier)` | `ui/component/TerminalConsole.kt` | 页面或底部弹窗里的日志。它自己滚动，因此 `modifier` 必须限定高度 |

### Android：主题

| 符号 | 路径 | 何时使用 |
| --- | --- | --- |
| `DroidspacesTheme(darkTheme, dynamicColor, amoledMode, themePalette, systemFont)` | `ui/theme/Theme.kt` | 主题，在 `MainActivity` 中应用，系统栏也只由它设置。深色页面会在里面再嵌套一层主题，`TerminalTheme` 就是这样做的，系统栏的图标会随之变化 |
| `rememberThemeState()` + `ThemeState` | `ui/theme/ThemeStateHolder.kt` | 读取实时主题偏好 |
| `ThemePalette` | `ui/theme/Color.kt` | 新增强调色方案。只在这里加 |
| `MaterialTheme.colorScheme.*` | | 所有颜色。`ui/theme/Color.kt` 保存 `AMOLED_BLACK`、各调色板、警告色对以及 `ColorScheme.isDark` |
| `ColorScheme.isDark`、`warningContainer`、`onWarningContainer`、`warning` | `ui/theme/Color.kt` | 深色模式分支和琥珀色警告色。绝不要用 `luminance()` 重新推导 |
| `MaterialTheme.typography.*`、`MonoMedium`、`MonoSmall`、`JetBrainsMono` | `ui/theme/Type.kt` | 所有文字样式、两种用于机器输出内容的等宽样式，以及它们的字体 |
| `DsIcons.Logo` | `ui/theme/DsIcons.kt` | 可着色的应用标志图标，用在界面上任何表示容器或其存储的地方。绝不要用 `Icons.Default.Storage`。旁边还有 `MemoryAlt` 和 `Zygone` |
| 圆角、间距、字体样式 | [DESIGN.md](../../DESIGN.md) | 所有视觉数值。圆角来自 `MaterialTheme.shapes`，用哪一个见 DESIGN.md |
| `AnimationUtils.blinkSpec()` | `util/AnimationUtils.kt` | 容器启动或停止时日志按钮的明暗变化。其他所有动画时长都来自 `MaterialTheme.motionScheme` |
| `AccentColorPicker`、`ColorPaletteSwatch` | `ui/component/` | 设置里的配色选择器 |

目前没有间距常量对象。内边距直接写 dp 字面量，取自 DESIGN.md "Spacing" 中的刻度。

### Android：导航

| 符号 | 路径 | 何时使用 |
| --- | --- | --- |
| `Screen` 密封类 | `ui/navigation/DroidspacesNavigation.kt` | 新增目的地。绝不要写裸的路由字符串 |
| `Screen.X.createRoute(...)` | 同上 | 构造路由。参数会自动做 URI 编码 |
| `DroidspacesNavigation(navController, ...)` | 同上 | 唯一的 `NavHost`，新界面在这里注册 |

### Android：Shell 与 root 执行

| 符号 | 路径 | 何时使用 |
| --- | --- | --- |
| `ContainerCommandBuilder.quote(value)` | `util/ContainerCommandBuilder.kt` | **每一个**进入 root 命令的动态值。POSIX 单引号包裹并转义内部引号 |
| `ContainerCommandBuilder.buildStart/Stop/Restart/Show/CheckCommand(...)` | 同上 | 调用后端二进制。不要手工拼这些命令 |
| `ContainerCommandBuilder.getConfigPath(container)` | 同上 | 容器配置文件的规范路径 |
| `Root.read(cmd, timeoutMs)` | `util/RootExec.kt` | 不改变任何东西、但可能要等待的 root 命令：进入容器、询问守护进程，或触碰用户选择的路径。使用独立的 `su` 进程，超时即被终止，从不排队 |
| `Root.change(cmd, timeoutMs, container, onLine)` | 同上 | 会改变东西的 root 命令。使用独立的 `su` 进程，超时即被终止。对同一个 `container` 的改动按顺序一次执行一个，对主机的改动不指定容器，同样按顺序逐个执行。带名字的超时值在该文件顶部 |
| `ContainerOperationExecutor.executeCommand(command, operation, logger, ...)` | `util/ContainerOperationExecutor.kt` | 输出需要逐行流入界面日志的后端命令 |
| `ContainerScripts.run(context, container, script, args, output, log)` + `ScriptOutput` | `util/ContainerScripts.kt` | 对容器做的一整件工作。它在一个 shell 脚本里完成，失败时以一句明白的原因结束；`assets/operation.sh` 写明了这类脚本的承诺，并存放它们共用的部分：停止、写配置、稀疏镜像、清理 |
| `ViewModelLogger(onLog)` | `util/ContainerLogger.kt` | `ContainerOperationExecutor` 接受的日志接收端 |
| `ContainerViewModel.scan(showIndicator)` | `ui/viewmodel/ContainerViewModel.kt` | 与磁盘上的容器对账，然后重新读取列表 |
| `Constants.getDroidspacesCommand()` | `util/Constants.kt` | 解析 PATH 中的二进制还是完整路径 |

libsu 的全局配置在 `DroidspacesApplication.kt` 中，那是唯一应该设置它的地方。它的共享 shell
一次只执行一条命令，而且没有超时，所以一条永不返回的命令会卡住它后面的所有 root 调用（#359）。因此
`Shell.cmd` 只用于不等待其他进程的主机状态快速读取：一次 `test -f`、对我们工作目录下、`/proc` 或
`/sys` 中文件的一次 `cat`。其他一切都走 `Root`，调用方要处理 `timedOut` 为真的结果。

### Android：校验与安全

| 符号 | 路径 | 何时使用 |
| --- | --- | --- |
| `ContainerInitManager.isSafeServiceName(name)` | `util/ContainerInitManager.kt` | 任何来自容器内部的服务名或单元名，在进入 shell 之前。失败即拒绝 |
| `ContainerUsersManager.SAFE_USER` | `util/ContainerUsersManager.kt` | 任何来自容器内部的用户名，在进入 shell 之前。该对象给出的列表已经用它过滤过 |
| `ValidationUtils.validateContainerName` / `isSafeContainerName` / `normalizeContainerName` | `util/ValidationUtils.kt` | 容器名。先归一化再校验。两个校验函数都是失败即拒绝 |
| `ValidationUtils.validateHostname` / `sanitizeHostname` | 同上 | 主机名 |
| `ValidationUtils.validateConfigValues(config)` | 同上 | 写配置之前。拒绝单行值中的控制字符 |
| `ValidationUtils.validateConfig(selfName, state, installed, context)` + `ConfigErrors` | 同上 | 配置表单能否保存，不能的话原因是什么。每个"下一步"和"保存"都会询问它，所以新规则加在这里 |
| `ValidationUtils.validateGatewayConfig(...)` + `GatewayErrors` | 同上 | 跨容器的网关冲突规则 |
| `ValidationUtils.effGatewayNet/Iface/Bridge` | 同上 | 推导网关默认值。它们与 C 运行时保持一致，不要自己重新推导 |
| `ValidationUtils.ifaceNameInput(input, wildcards)` | 同上 | 在用户输入时过滤网卡名。与 `ds_parse_iface_csv()` 和 IFNAMSIZ 保持一致 |
| `ValidationResult` | 同上 | 共享的成功与错误结果类型 |
| `ContainerManager.sanitizeContainerName(name)` | `util/ContainerManager.kt` | 仅用于构造路径。它**不是**安全校验函数，必须搭配 `isSafeContainerName` |

`install_container.sh` 在 `validate_rootfs.sh` 缺失或读不了归档时失败即拒绝。
`FilePickerUtils.isValidTarball` 只检查文件扩展名，不是安全边界。

### Android：数据、仓库与偏好设置

| 符号 | 路径 | 何时使用 |
| --- | --- | --- |
| `ContainerManager` | `util/ContainerManager.kt` | 容器发现、配置解析、状态、更新与卸载 |
| `ContainerInfo`、`BindMount`、`PortForward`、`ContainerStatus` | 同上 | 容器数据模型。`ContainerInfo.toConfigContent()` 是唯一的配置序列化入口，绝不要手写配置行 |
| `RootfsConfig.read(context, uri)` | `util/RootfsConfig.kt` | 在安装之前，从归档开头 64 KiB 的前缀中读取可选的根目录 `container.config` 推荐配置，以及需主动选择的 `container.env`。使用共享的配置解析器，且不会加载主机的环境变量文件 |
| `RootfsRepository.fetchAllAssets(context)` + `RootfsAsset` | `util/RootfsRepository.kt` | 拉取官方与自定义 rootfs 仓库 |
| `PreferencesManager.getInstance(context)` | `util/PreferencesManager.kt` | 所有设置持久化，包括守护进程模式的标志文件（`setDaemonModeEnabled`）。请收集 `daemonModeFlow` 和 `symlinkEnabledFlow`，不要自己注册偏好监听器 |
| `Constants` | `util/Constants.kt` | 所有路径、偏好键和默认值。绝不要重复声明字面量 |
| `ContributorManager`、`Contributor`、`Language` | `util/` | 贡献者列表与语言模型 |

### Android：设备与平台

| 符号 | 路径 | 何时使用 |
| --- | --- | --- |
| `DeviceArch.suffix(context)` / `.displayName(context)` | `util/DeviceArch.kt` | 任何 ABI 映射。它同时对应二进制后缀和 rootfs 仓库的架构字段 |
| `SystemInfoManager` | `util/SystemInfoManager.kt` | 内核版本、架构、Android 版本、SELinux 状态、后端版本与模式。需要 shell 的几项带缓存 |
| `HostCapabilities` | `util/HostCapabilities.kt` | 当前内核能做什么，来自一次 `droidspaces check`：该提供哪些选项，以及用 `coerce(config)` 修正要求过高的配置 |
| `RootChecker` / `RootStatus` | `util/RootChecker.kt` | root 可用性 |
| `StorageChecker.probe(context, path, unprivileged)` | `util/StorageChecker.kt` | 一个文件夹能存放什么（目录，还是只能放镜像），以及它的剩余空间。规则及其文案在 `assets/operation.sh` 的 `check_storage` 里，安装脚本也询问它 |
| `ResourceLimits` | `util/ResourceLimits.kt` | 设备内存和核心总数，以及内存、核心和 PID 的显示字符串。格式化限制值请通过它，绝不要手写 |
| `DroidspacesChecker` / `DroidspacesBackendStatus` | `util/DroidspacesChecker.kt` | 后端安装状态与更新可用性 |
| `AnlandUtils.launchWindow(context, containerName, socketPath)` | `util/AnlandUtils.kt` | 打开容器的 Anland 桌面。Anland 应用未安装或拒绝打开时返回 false，这时要告诉用户 |
| `LocaleHelper` | `util/LocaleHelper.kt` | 语言列表与切换 |
| `SELinuxChecker` | `util/SELinuxChecker.kt` | `SystemInfoManager.refreshSELinuxStatus()` 背后的原始读取。请调用后者，它会保留结果 |

### Android：init 系统管理器与容器信息

四个 init 管理器结构相同。容器名始终经过 `ContainerCommandBuilder` 加引号，服务名始终经过
`ContainerInitManager.isSafeServiceName` 白名单校验。

| 符号 | 路径 | 何时使用 |
| --- | --- | --- |
| `ContainerSystemdManager` | `util/ContainerSystemdManager.kt` | systemd 单元。同时负责单元详情与 drop-in override 的读写删。`setOverrideConf` 中的 base64 流式写入是传递任意文本的范例 |
| `ContainerOpenRCManager` | `util/ContainerOpenRCManager.kt` | OpenRC 服务 |
| `ContainerProcdManager` | `util/ContainerProcdManager.kt` | procd 服务。唯一一个连动作也做白名单校验的管理器 |
| `ContainerRunitManager` | `util/ContainerRunitManager.kt` | runit 服务 |
| `ContainerUsersManager` | `util/ContainerUsersManager.kt` | 容器的登录用户与 init 系统，由一次 `probe()` 得到。上一次的结果会保存下来 |
| `ContainerOSInfoManager` | `util/ContainerOSInfoManager.kt` | 发行版名称、版本、图标，以及由一次 `fetchAll()` 得到的所有运行中容器的 CPU、内存、运行时长和 IP。`OSInfo.ramLabel(context)` 是内存文本唯一的格式化函数，会考虑限制值 |
| `ContainerDiskUsageManager` | `util/ContainerDiskUsageManager.kt` | 稀疏镜像磁盘占用 |

原始透传入口（`ContainerInitManager.run`、`executeSystemctlCommand`）不做名称校验，请优先使用
封装方法。

### Android：ViewModel

| 符号 | 路径 | 负责 |
| --- | --- | --- |
| `AppStateViewModel` | `ui/viewmodel/AppStateViewModel.kt` | 后端状态、root 状态、后端与模块安装 |
| `ContainerViewModel` | `ui/viewmodel/ContainerViewModel.kt` | 容器列表、计数、刷新与扫描 |
| `ContainerOperationsViewModel` | `ui/viewmodel/ContainerOperationsViewModel.kt` | 启动、停止、重启与卸载，每个容器同时只执行一个，以及每个容器上一次操作的日志。长时操作归 `LongOperationService` |
| `ContainerInstallationViewModel` | `ui/viewmodel/ContainerInstallationViewModel.kt` | 安装向导状态，在返回栈条目间共享 |
| `SystemStatsViewModel` | `ui/viewmodel/SystemStatsViewModel.kt` | 运行中容器的实时资源占用，仅在 **面板** 显示时轮询 |
| `RootfsRepoViewModel` | `ui/viewmodel/RootfsRepoViewModel.kt` | 仓库列表与每个资源的下载状态 |
| `InitServiceViewModel` | `ui/viewmodel/InitServiceViewModel.kt` | init 系统服务列表、筛选与搜索，systemd、OpenRC、procd 与 runit 共用 |
| `JournaldViewModel` | `ui/viewmodel/JournaldViewModel.kt` | 单个 systemd 单元的日志 |

### Android：终端

| 符号 | 路径 | 何时使用 |
| --- | --- | --- |
| `TerminalSessionService` + `SessionBinder` | `service/TerminalSessionService.kt` | 创建、获取和终止终端会话。`TerminalPane` 离开界面时会释放自己的会话，避免持有 Activity |
| `TerminalSessionService.globalSessionList` | 同上 | 进程级、可被 Compose 观察的会话注册表 |
| `DroidspacesTerminalSession.create(client, containerName, containerUser)` / `.createConsole(client, containerName)` | `ui/terminal/DroidspacesTerminalSession.kt` | 唯一会拉起容器 shell 或连接其控制台的地方，它会重新校验容器名和用户名 |
| `TerminalPane(session, fontSizePx, onFontSizeChanged, onClosed, ...)` + `TerminalTheme { }` | `ui/terminal/TerminalPane.kt` | 一个会话及其扩展按键。终端的标签页和控制台页面都由它组成 |
| `TerminalBackEnd`、`TerminalScreenState`、`NoOpTerminalSessionClient` | `ui/terminal/` | 终端视图相关的胶水代码 |
| `AnsiColorParser.parseAnsi/stripAnsi` | `util/AnsiColorParser.kt` | 渲染或清理 ANSI 输出 |
| `FontInfo` | `util/FontInfo.kt` | 用户导入的终端字体：存放它们的文件夹、安全的文件名、字体自身的名称及其 `FontFamily` |

### Android：rootfs 下载与安装

| 符号 | 路径 | 何时使用 |
| --- | --- | --- |
| `RootfsDownloadService.start/cancel(...)` + `states` | `service/RootfsDownloadService.kt` | 下载 rootfs，应用在后台时也会继续。界面通过 `RootfsRepoViewModel` 调用它 |
| `LongOperationService.start(context, LongOperation)` | `service/LongOperationService.kt` | 安装、转换、导出、迁移与调整容量。一次只运行一个，显示在无法离开的页面（`OperationPage`）上，应用被 Android 终止后也能重新接上。新的长时工作就是一个新的 `LongOperation` 加一个脚本 |
| `ContainerManager.uninstall(context, container)` | `util/ContainerManager.kt` | 删除容器以及应用为它保存的一切 |
| `BinaryInstaller` | `util/BinaryInstaller.kt` | 安装后端二进制并通知守护进程 |
| `ModuleInstaller` | `util/ModuleInstaller.kt` | 安装 Magisk 模块 |
| `SymlinkInstaller` | `util/SymlinkInstaller.kt` | 启用与关闭二进制软链接 |
| `FilePickerUtils`、`IconUtils` | `util/` | 文件名解析、发行版图标查找。`FilePickerUtils.openInPlace(context, uri, mode)` 打开选中的文档并返回一个 `OpenDocument`，在你调用 `close()` 之前，root 可以原地读写它的 `path`。提供方基于管道，或 root 在该路径看到的是另一个文件时，返回 null |

### C 后端：日志

| 符号 | 头文件 | 何时使用 |
| --- | --- | --- |
| `ds_log(fmt, ...)` | `core/core.h` | 正常进度输出 |
| `ds_warn(fmt, ...)` | | 可恢复的问题。输出到 stderr，永不被静音 |
| `ds_error(fmt, ...)` | | 由调用方处理的失败 |
| `ds_die(fmt, ...)` | | 致命错误。记录后退出。绝不要手写 `fprintf` 加 `exit` |
| `ds_log_silent` | | 在噪音大的调用前后临时静音非错误输出。记得保存并恢复 |
| `C_RED`、`C_GREEN`、`C_YELLOW`、`C_RESET` 等 | | 颜色。绝不要写死转义序列 |
| `rotate_log(path, max_size)` | | 按大小轮转日志 |
| `write_monitor_debug_log(name, fmt, ...)` | | 从分离的 monitor 进程记录日志，只写文件 |
| `ds_open_container_log` / `ds_close_container_log` | | 把 `ds_log` 输出同时写进容器日志 |

调试通道是方括号前缀，不是命令行开关。以 `[DEBUG]`、`[NET]`、`[CGROUP]`、`[SEC]`、`[IPT]`、
`[VIRT]`、`[GPU]`、`[FW]`、`[DHCP]` 或 `[Anland]` 开头的
消息会写进日志文件但不打印到终端。请用它，不要新增 verbose 开关。

### C 后端：字符串

| 符号 | 何时使用 |
| --- | --- |
| `safe_strncpy(dst, src, size)` | `strcpy` 和 `strncpy` 的替代。NULL 安全，总是补终止符，截断时告警 |
| 带返回值检查的 `snprintf` | `sprintf` 和 `strcat` 的替代。没有封装，而 `-Wformat-truncation=2 -Werror` 意味着你必须处理截断 |
| `ds_parse_iface_csv` | 解析逗号分隔的网卡名列表 |
| `ds_format_uptime`、`ds_parse_size`、`ds_format_size` | 运行时长字符串，以及 `1G`、`512M` 这类字节数 |
| `sanitize_container_name`、`validate_container_name`、`reject_container_name`、`parse_and_validate_names` | 处理用户输入的容器名。`reject_container_name` 是参数解析时的一步到位版本 |
| `validate_bind_destination` | 拒绝会覆盖容器内部结构的挂载目标 |

### C 后端：文件与路径

| 符号 | 何时使用 |
| --- | --- |
| `write_file_atomic(path, content)` | 任何需要持久化的写入。`mkstemp` 加 `fsync` 加 `rename`，这样预先埋在可预测临时名上的软链接无法得逞 |
| `write_file`、`read_file`、`write_all` | 一次性写入、读入缓冲区、EINTR 安全的完整写入。绝不要自己循环调 `write()` |
| `grep_file(path, pattern)` | 文件内子串查找 |
| `mkdir_p`、`remove_recursive` | 等价于 `mkdir -p` 和 `rm -rf` |
| `is_subpath(parent, child)` | 路径逃逸校验。基于 realpath，用它而不是 `strncmp` |
| `is_ramfs`、`is_mountpoint` | 文件系统类型与挂载点判断 |
| `build_proc_root_path(pid, suffix, buf, size)` | 构造 `/proc/<pid>/root/...` 并检查截断 |
| `ds_open_in_root(pid, path, flags)` | 在容器根目录内逐级打开路径，任何一级是软链接或 `..` 都拒绝。凡是经由 `/proc/<pid>/root` 的主机写入都走它：单靠 `O_NOFOLLOW` 只能保护最后一级 |
| `proc_ppid(pid)`、`proc_uid(pid)` | 从 `/proc/<pid>` 读取父进程 pid 与真实 uid。请用 `proc_uid`，不要用 `/proc/<pid>` 的 `st_uid`，任何不可 dump 的进程在那里都显示为 0 |
| `ds_resolve_path_arg`、`ds_resolve_argv_paths` | 在守护进程化改变工作目录之前，把用户传入的相对路径转成绝对路径 |
| `access(path, F_OK)` | 存在性检查。没有封装，也不需要 |

新代码中每个 `open()` 都应带 `O_CLOEXEC`。当路径可能被攻击者影响时，照搬
`ds_bind_mount_socket` 的做法：用 `O_NOFOLLOW|O_CLOEXEC` 打开，然后对已打开的 inode 执行
`fchown` 和 `fchmod`，这样就没有第二次路径解析可供竞争。

### C 后端：进程与守护进程

| 符号 | 何时使用 |
| --- | --- |
| `run_command_quiet`、`run_command_log`、`run_command_output` | 执行外部程序。这是唯一被认可的方式。本仓库没有 `system()` |
| `ds_spawn_daemon(child_fn, user_data, log_file, tag, label)` | fork 一个长期存活的辅助进程。等待 ready 管道确认其已启动，并挂上日志中继 |
| `ds_daemon_child_preamble()` | 在这类子进程里第一个调用，此时还是 root |
| `ds_oom_protect()` | 尽力而为的 OOM 分数保护 |
| `ds_thread_create(tid, fn, arg)` | 在通过 signalfd 等待信号的进程中启动辅助线程。线程启动时屏蔽所有信号，因此不会抢走发给主线程的信号。不要在监视器中直接调用 `pthread_create` |
| `ds_daemon_read_pid` / `write_pid` / `remove_pid` | pid 文件生命周期。读取时会检查进程是否存活 |
| `ds_daemon_stop(...)` | 统一的 SIGTERM、轮询、SIGKILL、回收、删除文件流程 |
| `ds_send_fd` / `ds_recv_fd` | SCM_RIGHTS 文件描述符传递 |
| `collect_pids`、`read_and_validate_pid` | 快照 `/proc`，以及读取 pid 文件并检查存活 |
| `ds_container_lock(name, wait)` / `ds_container_unlock(fd)` | 每个容器的生命周期锁，基于 `flock`。**任何**修改容器磁盘状态（pidfile、挂载、cgroup）的操作都必须持有它，监视器也不例外。命令传入 `wait=0` 并在忙时报错；监视器传入 `wait=1`。持锁后根据实际状态决定要做什么 |
| `ds_container_lock_orphan(name)` | 同一把锁，但仅在该名称没有存活的监视器时才会获得。用于清理残留。返回 -1 时不要动这个容器 |
| `ds_host_lock(what)` / `ds_host_unlock(fd)` | 主机上只有一份、由各容器共用的东西：NAT 地址和规则、loop 设备、固件路径列表、SELinux 的模式。多个容器会同时启动和停止，所以从读取这些状态到改完为止都要持有它。绝不要嵌套两把，也绝不要持有它时等待某个容器。等待者十秒后放弃，不持锁继续执行，因此一个卡住的容器不会拖住其他容器 |
| `ds_container_claim_supervision(name)` | 由监视器调用一次。`ds_container_lock_orphan` 检查的正是它 |
| `DS_SIG_STOP`、`ds_init_type_t`、`detect_container_init()` | 优雅停止。每种 init 都有自己的停止和重启信号，在 procd 下 `SIGTERM` 表示重启 |

### C 后端：平台判定

| 符号 | 何时使用 |
| --- | --- |
| `is_android()` | 每个 Android 专用或 Linux 专用路径的强制守卫，两个方向都要 |
| `get_kernel_version`、`check_kernel_recommendation` | 基于 `DS_MIN_KERNEL_MAJOR` 与 `DS_MIN_KERNEL_MINOR` 的版本判定 |
| `check_ns(flag, name)` | 探测某个 `CLONE_NEW*` 命名空间是否可用。网络命名空间只看 `/proc/self/ns/net` 是否存在：为了探测而创建一个，会让随后真正的 `unshare` 在 4.17 之前的内核上等它拆完 |
| `ds_cgroup_host_is_v2` | cgroup 版本判定 |
| `ds_nl_probe_nat_capability(reason, size)` | 内核网桥、veth 与 NAT 能力探测，不 fork。任何 NAT 配置前先跑它。完整通过的结果按 boot_id 记在 `Net/nat_caps` 里，本次开机内不再重探；任何不完整的结果都会重探 |
| `ds_get_selinux_status()`、`is_systemd_rootfs(path)` | SELinux 模式，以及 rootfs 类型 |

### C 后端：配置

`struct ds_config` 是运行时状态的唯一持有者，以指针形式贯穿整棵调用树。它几乎全是定长字段，
另有三个堆分配的列表。

| 符号 | 何时使用 |
| --- | --- |
| `ds_config_load` / `ds_config_load_by_name` | 加载配置。优先用按名字的版本，不要自己拼路径 |
| `ds_config_save` / `ds_config_save_by_name` | 保存 |
| `ds_config_add_bind(cfg, src, dest, ro, map_owner, owner_uid)` | 添加挂载点的唯一方式。会自动扩容、去重和校验 |
| `ds_config_free` | 释放。它会调用三个按列表的释放函数 |
| `sort_bind_mounts(cfg)` | 应用挂载前调用，保证父目录先于子目录挂载 |
| `parse_privileged(value, cfg)` | 把 `--privileged` 解析成 `DS_PRIV_*` 位掩码 |
| `ds_config_auto_path`、`apply_reset_config` | 推导默认配置路径，以及重置 |
| `load_etc_environment`、`ds_env_boot_setup`、`ds_env_save`、`parse_env_file_to_config` | 环境变量文件处理 |

新增配置键必须**同时**加进 `src/config/load.c` 的 `ds_config_load()` 和
`src/config/save.c` 的 `ds_config_serialize_known()`。漏掉后者，下次保存时这个键的值会丢失。

### C 后端：挂载、cgroup、工作目录与 seccomp

| 符号 | 何时使用 |
| --- | --- |
| `domount`、`bind_mount` | 挂载。用它们代替裸的 `mount(2)` |
| `ds_apply_jail_mask(hw_access, privileged_mask, sandboxing)` | 遮蔽 `/proc` 和 `/sys` 条目 |
| `setup_dev`、`create_devices`、`setup_devpts` | 设备节点配置 |
| `setup_custom_binds(cfg, rootfs)` | 应用 `cfg->binds` |
| `setup_volatile_overlay`、`cleanup_volatile_overlay`、`check_volatile_mode` | 易失模式 |
| `mount_rootfs_img`、`unmount_rootfs_img` | 稀疏镜像的 loop 设备生命周期 |
| `setup_cgroups`、`ds_cgroup_host_bootstrap` | cgroup 初始化 |
| `ds_cgroup_attach`、`ds_cgroup_cleanup_container` | 把进程移入，以及清理。两者都覆盖 cgroup v2 目录以及容器在其中拥有 cgroup 的每一个 v1 层级 |
| `ds_cgroup_ctrl_dir(ctrl, name, dir, size)` | 找到容器某个控制器的文件所在位置：它的 cgroup v2 目录，或拥有该控制器的 v1 层级，无论挂载在哪里。返回版本号。绝不要为控制器文件写死 `/sys/fs/cgroup/...` 或 `/dev/memcg` |
| `ds_cgroup_apply_limits`、`ds_cgroup_get_limits`、`ds_cgroup_get_usage`、`print_cgroup_status` | 设置限制、读回当前生效的限制，以及用量。报告限制时以 `ds_cgroup_get_limits` 为准，而不是配置，配置只说明请求了什么 |
| `ds_cgroup_setup(cfg)`、`ds_cgroup_join(name, pid)` | 从零建立本次启动的 cgroup（cgroup v2 以及需要的每个 v1 层级），并把 init 移入其中。监视器留在外面 |
| `get_workspace_dir`、`get_pids_dir`、`get_net_dir`、`get_logs_dir` | 构造工作目录路径的唯一认可方式。它们会在 Android 与 Linux 根目录之间切换 |
| `ensure_workspace` | 创建目录树 |
| `is_container_running`、`is_container_init`、`ds_cmd_get_pid` | 容器查找。丢失的 pidfile 依据 monitor 的回答修复，绝不依据客体内部的内容 |
| `ds_feature_needs(offsetof(struct ds_config, field))` | 通用的特性扫描。新增全局守护进程时在这里加一个两行的封装，而不是另写扫描器 |
| `ds_seccomp_apply_minimal`、`ds_seccomp_keyring_shim` | seccomp 过滤器 |
| `ds_ksu_neutralize_root_escape` | KernelSU 加固。必须在 `ds_seccomp_apply_minimal` **之前**运行，否则后者的 magic reboot 拦截会挡掉它需要的那次 reboot 调用 |
| `ds_seccomp_harden(cfg)` | 为进入容器的进程做加固。先执行 `ds_ksu_neutralize_root_escape`，再执行那两个过滤器；之后再丢弃 capability |
| `ds_apply_capability_hardening` | capability 丢弃 |

### C 后端：网络

`src/net/` 中的一切都直接与内核通信。主路径上没有 `ip` 或 `iptables` 命令调用。netfilter 辅助函数接受地址族（`AF_INET` 或 `AF_INET6`），优先使用原始 `ip_tables` / `ip6_tables` 套接字，仅在内核拒绝时回退到 `iptables` / `ip6tables` 二进制。

| 符号 | 何时使用 |
| --- | --- |
| `ds_nl_open` / `ds_nl_close` | 打开所有链路、地址、路由和规则调用都需要的 netlink 上下文 |
| `ds_nl_create_bridge`、`ds_nl_create_veth`、`ds_nl_set_master`、`ds_nl_link_up/down`、`ds_nl_del_link`、`ds_nl_rename`、`ds_nl_set_mac` | 链路操作 |
| `ds_nl_add_addr4`、`ds_nl_add_route4`、`ds_nl_add_addr6`、`ds_nl_add_route6` | 地址与路由。IPv6 路由仅支持链路范围 |
| `ds_nl_create_veth_in(ctx, host, peer, netns_fd, mac)` | 创建 veth 对，对端直接以最终名字诞生在目标命名空间里。网卡进入容器只有这一种方式：先移入再改名，会和容器里的 netifd 赛跑并输掉 |
| `ds_nl_add_rule4`、`ds_nl_del_rule4`、`ds_nl_rule6` | FIB 策略路由规则。优先级取自 `DS_RULE_PRIO_TO_SUBNET`、`DS_RULE_PRIO_TETHER`、`DS_RULE_PRIO_FROM_SUBNET`，必须高于 OEM 保留区间、低于 Android 的 VPN 区间 |
| `ds_nl_get_iface_table`、`ds_nl_get_table_default_oif`、`ds_nl_get_android_default` | 路由表信息读取。三者都需要传入地址族 |
| `ds_nl_list_ifaces`、`ds_nl_count_ifaces_with_prefix` | 枚举 |
| `ds_ipt_ensure_masquerade`、`ds_ipt_ensure_forward_accept`、`ds_ipt_ensure_input_accept`、`ds_ipt_ensure_mss_clamp` | 写入 netfilter 规则 |
| `ds_ipt_host_rules_present(family, iface, src_cidr, expect_dnat)` | 对某一地址族整套主机规则的不 fork 探测。路由监视器据此决定是否重新写入 |
| `ds_ipt_remove_iface_rules`、`ds_ipt_remove_ds_rules` | 清理 |
| `ds_ipt6_available` | 内核是否支持 NAT66：ip6 nat 表和 MASQUERADE 目标。运行时和 `droidspaces check` 共用 |
| `ds_ipt_add_portforwards`、`ds_ipt_remove_portforwards` | 端口转发 |
| `parse_cidr(cidr, ip_out, mask_out)` | 共享的 CIDR 拆分函数 |
| `fix_networking_host`、`fix_networking_rootfs`、`setup_veth_host_side`、`setup_veth_child_side_named`、`setup_gateway_veth_side` | 网络建立 |
| `ds_net_start_route_monitor`、`ds_net_mark_local_forward_active` | 在 netd 清掉规则后重新写回的对账器 |
| `ds_net_cleanup`、`ds_net_gateway_teardown`、`ds_net_rewire_gateway_clients` | 拆除与网关客户端重连 |
| `ds_net_validate_static_ip`、`ds_net_check_ip_collision`、`ds_net_resolve_static_ip` | 静态 NAT IP 处理。调用 `resolve` 之后必须保存配置才能持久化结果 |
| `ds_dhcp_server_start`、`ds_dhcp_server_stop` | 单租约 DHCP 服务。拆除 veth 之前先停它，否则接收会阻塞。传入 IPv6 前缀时还会发送路由通告 |
| `ds_ra_build`、`ds_ra_is_solicit` | DHCP 线程使用的路由通告帧及路由请求判断。有意不携带链路层地址选项 |
| `ds_get_dns_servers`、`ds_net_prepare_host_veth` | DNS，以及准备新建的宿主机侧 veth（关闭 TX 校验和卸载，设置 RPS） |

### C 后端：安全守卫

| 符号 | 契约 |
| --- | --- |
| `ds_peer_authorized(fd, group_name)` | 全仓库唯一的授权入口。允许 root 或指定组的成员，但前提是对端与我们处于同一 PID 命名空间。每一条失败路径都拒绝。调用方是 `src/daemon/server.c` 和 `src/container/command.c`，后者检查 monitor 命令套接字的客户端（客户端则在那里用 `server_is_monitor` 验证服务端） |
| `ds_cmd_get_config(name, cfg, pid)`、`ds_cmd_get_pid(name)`、`ds_cmd_for_each(visit, arg)` | 运行中容器启动时使用的配置及其 init pid，取自它的 monitor 命令套接字 `@droidspaces/<name>/command`。这是两者唯一的来源：主机从不读取客体自己的那份副本 |
| `ds_cmd_console(name)` + `console_monitor_loop(sock, cfg, attached)` | 连接到运行中容器控制台的终端。monitor 读取控制台，写入日志，并复制给每个客户端（`src/monitor/console.c`）；除此之外没有任何东西读取 master 端 |
| `ds_peer_in_pidns(peer_pid)` | 必须失败即拒绝。pid 为 0 表示对端无法映射进我们的命名空间，readlink 失败表示我们无法证明其归属，两种情况都拒绝。这里一旦失败即放行，调用方就能复用已死的 pid 逃逸到主机 root |
| `ds_bind_mount_socket(src, dst, uid, label)` | 向容器可控目录写入时防软链接竞态的标准做法 |
| `set_selinux_context`、`ds_selinux_enter_domain` | SELinux 处理 |

任何安全检查上写着"无法确定，那就放行"的注释都是 Bug。在信任边界上无法证明，就意味着拒绝。

主机从不依据客体能写的东西行事。容器内的 root 就是真正的 root，所以通过 `/proc/<pid>/root`
读到的它根目录下的任何内容，都是它给出的输入。请改为询问该容器的 monitor（`ds_cmd_*`）、读取主机
上的配置，或查看主机自己的进程树（`is_valid_container_pid`）。仅用于显示的读取（`os-release`），
或只影响该容器自身的选择，是仅有的例外。写入容器可控的目录时，必须通过 `ds_open_in_root`。

## 已知重复：不要再加第三份

以下问题目前确实存在，已列入清理计划。请扩展共享版本，不要再加一份。

- 若干安装器和检查器仍然用字面引号甚至不加引号把路径拼进 shell 字符串（`BinaryInstaller`、
  `ModuleInstaller`、`SymlinkInstaller`）。
  它们已在清理列表上。不要复制这种写法，请用 `ContainerCommandBuilder.quote()`。
- `AppStateViewModel`、`ContainerViewModel`、`CorePinPage` 和 `FilePickerDialog` 直接执行 root
  命令，这是错误的层次。新的 root 调用应经由仓库层或 `ContainerOperationExecutor`。
- 若干 `util` 单例持有可变缓存和 Compose 状态，这些本应属于 ViewModel
  （`ContainerOSInfoManager`、`ContainerDiskUsageManager`、`SystemInfoManager`、
  `TerminalScreenState`）。

## 新增东西之前

1. 先查上面的清单，再 grep 一遍代码。通常已经有相近的东西。
2. 扩展共享组件。给一个组件加一个参数，好过再加一个同类组件。
3. 如果你准备复制一段代码只改两个字段，那就把它参数化。
4. 在所有调用方汇聚的那个点修 Bug，而不是在问题报告恰好提到的那一处。
5. 绝不要再造第二种拼 shell 命令的方式。
6. 新状态放进 ViewModel，不要放进 Composable，也不要放进 `util` 对象。

## PR 要求

每个功能 PR 必须包含：

1. **对所解决真实问题的清晰描述：** "我就想要这个"不是有效的问题陈述。请说明在真实硬件上
   对真实用户来说，什么会出问题、什么会失败或缺少什么。

2. **截图或终端输出**，展示功能按预期运行。

3. **明确的已测试环境列表：** 对于 Android：设备名称、SoC、内核版本以及 OEM 或 Android
   版本。对于 Linux：发行版、内核版本以及架构。

4. **没有回归：** 用你的改动跑一遍现有行为。如果之前能用的功能现在不行了，先修好再发 PR。

5. **对于 UI 改动，说明你遵循了哪些 DESIGN.md 里的规则：** 如果你偏离了某条规则，说明是哪条以及原因。没有理由说明却与 [DESIGN.md](../../DESIGN.md) 不一致的圆角或颜色会被打回。

## 代码所有权

如果你的功能被合入，你从此就要对它负责。

当新的内核版本、新的 SoC 特有行为或平台行为变更导致你的贡献出问题时，你应当负责解决。如果
你提交的功能开始引发问题，而你无法联系到或不愿维护它，该功能将被移除。

用户不知道是谁写的某个功能。当事情出问题时，他们只会责怪项目。在提交代码之前，请确保你理解
你的代码在做什么。如果你无法解释为什么要做某个特定的实现选择，那么这个选择就不应该进入
生产环境。

## 哪些会被合入

- 解决真实问题、能在内核 3.10+ 上工作、正确做了平台守卫、并在多种环境下得到验证的功能。
- 有清晰复现用例和已验证解决方案的 Bug 修复。
- 安全改进。这类改动永远欢迎。
- 有可衡量且不引入回归的性能改进。
- 删除。移除重复代码或无用的灵活性同样是贡献。
- 文档修正。

## 哪些会被拒绝

- 仅能在内核 5.x+ 上工作且无回退方案的补丁。
- 解决的问题没有真实用户报告过，或无法在狭隘的硬件或平台配置之外复现。
- 未用 `is_android()` 守卫的 Android 专用或 Linux 专用代码。
- 作者在评审中无法解释或辩护的代码。
- 破坏 Android 8 兼容性的 App 改动。
- 与上面清单中已有条目重复的新组件或新辅助函数。
- 任何未加引号、也未过白名单就进入 root shell 的动态值。
- 任何引入回归的改动，无论新行为多么有用。

## 重复被拒

如果一位贡献者提交的多个 PR 因为同样的原因被拒绝，比如功能解决不了真实问题、不满足通用性
要求、或者给代码库增加不必要的复杂度，他将被禁止继续贡献。

没有固定的次数上限。判断标准是模式识别：如果明显能看出贡献者没有阅读反馈、没有认真测试，
或者在故意堆砌代码，是否封禁由维护者裁量，且为最终决定。

## 安全漏洞

安全修复和加固补丁永远欢迎，并会被优先评审。

如果你发现了漏洞，尤其是**在非硬件访问模式下、不带特权标志即可复现的容器逃逸**，请不要
公开提 issue。

请私下报告：

- **邮箱：** droidcasts@protonmail.com
- **Telegram：** [t.me/ravindu](https://t.me/ravindu)

请附上复现用例、受影响的配置，以及相关的内核或 SoC 细节。公开披露应等到修复发布之后。

## 流程

1. Fork 仓库，并在专门的分支上工作。
2. 带着上述信息向 `main` 发起 PR。
3. 评审期间请保持响应。长期无响应的 PR 会被关闭。
4. 直接在原 PR 上处理评审意见，不要为同一个改动另开新 PR。

本项目没有正式的 CLA。提交 PR 即表示你同意你的贡献可以按项目现有许可证分发。

在本仓库工作的 AI Agent 请阅读 [AGENTS.md](../../AGENTS.md)，那是上述规则的精简版。
