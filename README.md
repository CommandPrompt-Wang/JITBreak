<div align="center">

<h1>JITBreak</h1>
<p></p>
<p>
   简体中文 丨 <b><a href="README_en.md">English</a></b>
</p>

[![Android](https://img.shields.io/badge/Android-10-blue)](https://developer.android.com/about/versions/10) [![Kernel](https://img.shields.io/badge/Kernel-4.14.116-green)](https://kernel.org/) [![CVE-2023-6241](https://img.shields.io/badge/CVE--2023--6241-Mali%20kbase-red)](https://github.com/github/security-lab) [![Version](https://img.shields.io/github/v/release/CommandPrompt-Wang/JITBreak?display_name=tag&label=Version)](https://github.com/CommandPrompt-Wang/JITBreak/releases)

<p>面向华为 nova 5（SEA-AL00）的纯用户态 KernelSU root APK</p>

</div>

---

## 背景

华为 nova 5（SEA-AL00）是麒麟 810 机型。本工具针对的设备运行 HarmonyOS 2.0.291（后续的 HarmonyOS 3 未做适配，也未验证）。bootloader 无法解锁：`oem unlock` 已从固件中移除，eFuse 已熔断，USER Lock 在系统侧固定为锁定，降级通道被 `vrl` 限制，官方没有提供任何获取 root 的路径。如果官方关闭了 2.0.291 的在线获取通道，可从本研究的固件存档重新下载（见主仓 [Huawei-Nova5-Root](https://github.com/CommandPrompt-Wang/Huawei-Nova5-Root) 的降级包存档一节）。

该机的 Mali G52 内核驱动存在 CVE-2023-6241（Arm Mali `kbase_jit_grow` 竞态漏洞）。内核 4.14.116 启用了 `CONFIG_LTO_CLANG`、`CONFIG_CFI_CLANG` 和 HKIP 对内核 `.rodata` 的保护，常规内核提权路径不可行，但 GPU 用户态 JIT 分配器的竞态不受影响。

JITBreak 将利用链完整移植到 app 内：通过 OpenCL 触发 JIT grow race 建立任意物理读写，修改自身 cred、清除自身 seccomp、向 builtin keyring 添加签名证书、以 `finit_module` 加载签名的 `kernelsu.ko`，并将 `ksud` 写入 `/data/adb`。全过程不依赖 PC/adb，不需要解锁 bootloader。

**目前仅针对华为 nova 5（SEA-AL00，Kirin 810，HarmonyOS 2.0.291，内核 4.14.116）完成适配，其他机型暂时无法工作。**

## 功能特性

在 app 内完成 CVE-2023-6241 提权，加载 SukiSU-Nova 内核模块并写入 `ksud`，随后拉起已安装的 KernelSU 管理器；不依赖 PC/adb，不需要解锁 bootloader，也不安装管理器。提权在独立的前台 `:exploit` 进程中执行，失败时自动重试。

app 加载的模块是上游的完整模块 `kernelsu_signed_selinux.ko`（构建时复制为资产 `kernelsu_signed.ko`）。它包含 SELinux COW 策略编辑、`setenforce` 接口控制，以及 Vector 适配所需的 SELinux 规则：`su` 的域为 `u:r:ksu:s0`，`ctl.start`/`ctl.stop` 等模块启用操作可用，Zygisk Next 可以正常注入，`setenforce 0/1` 可以切换整份 SELinux 策略的 permissive 状态。LSPosed 在本机型上因 Maple runtime 兼容性无法激活；Vector 的 app 进程注入可用，system_server 仍不可注入（见主仓 `notes/09-vector-adaptation.md`）。

## 界面

单页卡片布局：

- 顶部标题与设备信息卡（型号、版本、Android、内核、ABI、UID、包名）；
- Profile 卡（原生 Spinner；点击弹出当前支持范围和多设备适配提示）；
- “一键提权”主按钮；
- 日志卡，显示提权输出，可滚动、可选中复制。

<table>
  <tr>
    <td align="center"><a href="docs/screenshot.png"><img src="docs/screenshot.png" height="400" alt="JITBreak"></a><br><sub>主界面</sub></td>
    <td align="center"><a href="docs/profile-dialog.png"><img src="docs/profile-dialog.png" height="400" alt="Profile 弹窗"></a><br><sub>Profile 弹窗</sub></td>
  </tr>
</table>

## 效果截图

root 生效后：`adb shell` 取得 uid 0，SukiSU-Nova 管理器可用，Vector（Xposed 框架）的 app 进程注入正常工作。

<table>
  <tr>
    <td colspan="2" align="center"><a href="docs/screenshot-shell.png"><img src="docs/screenshot-shell.png" width="600" alt="adb shell root"></a><br><sub>adb shell 'su -c id'</sub></td>
  </tr>
  <tr>
    <td align="center" valign="top"><a href="docs/screenshot-sukisu.png"><img src="docs/screenshot-sukisu.png" width="260" alt="SukiSU Nova"></a><br><sub>SukiSU-Nova 管理器</sub></td>
    <td align="center" valign="top"><a href="docs/vector-manager.png"><img src="docs/vector-manager.png" width="260" alt="Vector manager"></a><br><sub>Vector 管理器："异常"指无法注入 system_server，为预期现象</sub></td>
  </tr>
</table>

## 提权流程

1. exploit 在 `:exploit` 前台进程中运行。独立进程避免继承 UI 进程已加载的 OpenCL 运行时，也让 cred/SELinux 修改不落在 UI 进程上。
2. app 域可直接打开 `/dev/mali0`，`libOpenCL.so` 可用；exploit 通过 `dl_iterate_phdr` 找到由 `libOpenCL.so` 加载的 `/vendor/lib64/egl/libGLES_mali.so` 并 patch，不依赖直接 `dlopen`。
3. CVE-2023-6241 JIT grow race 建立任意物理读写；cred 扫描按 `getuid()` 匹配当前 UID，找到自己的 cred 后写入 uid/gid/caps。
4. app 域的 zygote seccomp 拦截 `add_key`/`finit_module`。exploit 定位自己的 `task_struct`（本内核大小 `0x1140`，seccomp 字段在 `+0xaa8`），确认 `seccomp.mode == 2` 后清 `TIF_SECCOMP` 并把 mode 置 0；mode 不符的候选直接跳过，不触碰相邻 task。
5. `add_key` 把签名证书加入 builtin_trusted_keys；`finit_module` 以 `allow_shell=1` 加载完整模块（上游的 `kernelsu_signed_selinux.ko`，在 APK 资产中名为 `kernelsu_signed.ko`）；`ksud` 写入 `/data/adb/ksud`。

单次运行失败（`no PTE page found`、`cred not found`、`done` 或子进程提前退出）时清空日志重新 fork，最多 6 次；每轮开始前检查模块是否已加载。整个流程没有内核 panic。

## 管理器

app 不安装管理器，只按包名扫描并拉起：

`com.sukisu.nova`、`com.sukisu.ultra`、`me.weishu.kernelsu`、`com.rifsxd.ksunext`、`com.mksu`、`com.ksu`、`com.kernelsu`、`com.sukisu`

找到任意一个就启动；找不到则弹出“未找到管理器”的 dialog。`ksud` 由 app 自带并写入 `/data/adb/ksud`。

**必须使用 JITBreak 特供版管理器**，官方版管理器不能用于本内核。官方 SukiSU-Nova 管理器 v3.0.0（35000-6）自带的 `ksud` 是 uapi 6，刷写模块会报 `UAPI version mismatch: kernel=7, ksud=6`，只更新 app 不会修复这个问题。

特供版管理器发布在 fork 仓库 <https://github.com/CommandPrompt-Wang/SukiSU-Nova> 的 `jitbreak` 分支（上游 `main` 加上 Android 10+ 通过 MediaStore 保存日志的修复），构建使用 JITBreak 自己的签名密钥，并内置 uapi 7 的 `ksud`：

- release：<https://github.com/CommandPrompt-Wang/SukiSU-Nova/releases/tag/jitbreak-35199>
- APK：`SukiSU_Nova_v3.0.0_35199-release.apk`（`com.sukisu.nova`，v3.0.0 / 35199）
- 签名证书 SHA-256：`9c537bc759003ca6fdeabcd507caf09ec4bd0c5bdbc9faa36eb747215aa21847`（DER 835 字节）

安装与注册：

1. 运行“一键提权”，app 会把 uapi 7 的 `ksud` 写到 `/data/adb/ksud`；
2. 卸载已安装的 SukiSU-Nova 官方管理器（官方签名与特供版签名不能覆盖安装），安装特供版 APK；
3. 在 adb 中把管理器注册为 dynamic manager：

   ```powershell
   adb shell 'su -c "/data/adb/ksud manager add com.sukisu.nova 835 9c537bc759003ca6fdeabcd507caf09ec4bd0c5bdbc9faa36eb747215aa21847 && /data/adb/ksud manager set-enabled true"'
   ```

4. 打开管理器。

## 构建

环境：JDK 17+、Android SDK（compileSdk 36 / build-tools 36.0.0）、Android NDK、Gradle 9.3.1 + Android Gradle Plugin 9.1.1。

核心通过 `upstream` 子模块挂载 <https://github.com/CommandPrompt-Wang/Huawei-Nova5-Root>：`cl_root.c`、`kernelsu_signed_selinux.ko`、`cert.der`、`ksud-aarch64` 都来自上游；构建时把 `kernelsu_signed_selinux.ko` 复制为资产 `kernelsu_signed.ko`。app 编译 `cl_root.c` 时定义 `-DJITBREAK_APP`（启用 app 的 seccomp/task 分支），adb 侧不定义。

克隆时加 `--recursive`，或对已有仓库执行 `git submodule update --init --recursive`。

```powershell
# native 库（仓库自带预编译产物，改动 cpp 后重新生成）
.\build-native.ps1 -Ndk <path-to-Android-NDK>

# debug APK
gradle assembleDebug

# release APK（需要签名配置，见下节）
gradle assembleRelease

# 安装并启动
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell monkey -p moe.lovefirefly.jitbreak -c android.intent.category.LAUNCHER 1

# 查看日志
adb logcat -s JITBreak:I
```

包名：`moe.lovefirefly.jitbreak`。`local.properties` 不随仓库，需自行指向 Android SDK。

## 签名与 CI

release 使用私有 keystore 签名。本地构建在仓库根目录放一份 `keystore.properties`：

```properties
storeFile=<path to your keystore>
storePassword=<store password>
keyAlias=<your key alias>
keyPassword=<key password>
```

CI 由 `.github/workflows/android.yml` 提供：push 到 `main`、推送 `v*` tag、发布 release 或手动触发时，初始化 `upstream` 子模块，用仓库 secrets 还原签名配置，构建 release APK，经 `apksigner` 校验签名后上传 `jitbreak-release` artifact；release 事件还会把 APK 上传到对应 release。所需 secrets：

- `KEYSTORE_BASE64`：keystore 文件的 Base64
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

## 已知限制

- 仅支持 SEA-AL00（Kirin 810 / 4.14.116）；`task_struct` 布局、`seccomp` 偏移、内核符号和 SELinux/HKIP 处理均为该机型硬编码。
- 模块启用后 `su` 域为 `u:r:ksu:s0`，`ctl.start`/`ctl.stop`、软重启和 Zygisk Next 注入都可用，交互式 `su` 与 `su -c` 均正常；`setenforce 0/1` 可以切换整份策略的 permissive 状态。LSPosed 在本机型上无法激活：HarmonyOS 的 Maple runtime 在 system_server 中加载框架 dex 时得到 `InMemoryDexFile[cookie=null]`，这与 SELinux 和 root 无关，因此依赖系统框架的 Xposed 模块不可用。
- 需要设备上已安装任意受支持的管理器才能使用 `su`；app 只负责拉起，不负责安装。
- 这是临时 root：重启后需要重新运行“一键提权”加载模块。
- 仅支持 sideload，不支持 Play Store 分发。

## 下一步

1. 在 SEA-AL00 profile 稳定后，按设备拆分 GPU 触发、内核偏移、SELinux/HKIP 和 root 后端，实现多设备适配。
2. 验证更多 HarmonyOS 版本和不同补丁状态下的行为。

## 参考

- 漏洞：CVE-2023-6241 / GHSL-2023-224（Arm Mali GPU driver，`kbase_jit_grow`）
- SukiSU-Nova：<https://github.com/SukiSU-Ultra/SukiSU-Nova>
- 本机 exploit 与完整研究记录：<https://github.com/CommandPrompt-Wang/Huawei-Nova5-Root>
