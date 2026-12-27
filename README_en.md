<div align="center">

<h1>JITBreak</h1>
<p></p>
<p>
   <b><a href="README.md">简体中文</a></b> 丨 English
</p>

[![Android](https://img.shields.io/badge/Android-10-blue)](https://developer.android.com/about/versions/10) [![Kernel](https://img.shields.io/badge/Kernel-4.14.116-green)](https://kernel.org/) [![CVE-2023-6241](https://img.shields.io/badge/CVE--2023--6241-Mali%20kbase-red)](https://github.com/github/security-lab) [![Version](https://img.shields.io/github/v/release/CommandPrompt-Wang/JITBreak?display_name=tag&label=Version)](https://github.com/CommandPrompt-Wang/JITBreak/releases)

<p>A pure user-space KernelSU root APK for Huawei nova 5 (SEA-AL00)</p>

</div>

---

## Background

The Huawei nova 5 (SEA-AL00) is a Kirin 810 device. This tool targets devices running HarmonyOS 2.0.291 (the later HarmonyOS 3 is neither adapted nor verified). The bootloader cannot be unlocked: `oem unlock` has been removed from the firmware, the eFuse is blown, USER Lock is fixed on the system side, downgrade paths are restricted by `vrl`, and there is no official way to obtain root. If Huawei closes the online channel for 2.0.291, the firmware archive from this research can be re-downloaded (see the firmware archive section of the main [Huawei-Nova5-Root](https://github.com/CommandPrompt-Wang/Huawei-Nova5-Root) repository).

The device's Mali G52 kernel driver is affected by CVE-2023-6241 (an Arm Mali `kbase_jit_grow` race condition). The 4.14.116 kernel ships with `CONFIG_LTO_CLANG`, `CONFIG_CFI_CLANG`, and HKIP protection of kernel `.rodata`, which rules out conventional kernel privilege escalation — but the GPU's user-space JIT allocator race remains exploitable.

JITBreak ports the full exploit chain into an app: trigger the JIT grow race via OpenCL to gain arbitrary physical read/write, patch its own cred, clear its own seccomp, add a signing certificate to the builtin keyring, load a signed `kernelsu.ko` via `finit_module`, and write `ksud` to `/data/adb`. The whole process runs without a PC or adb and does not require an unlocked bootloader.

**Currently adapted only for the Huawei nova 5 (SEA-AL00, Kirin 810, HarmonyOS 2.0.291, kernel 4.14.116); it will not work on other devices now.**

## Features

Runs CVE-2023-6241 in-app to gain root, loads the SukiSU-Nova kernel module, writes `ksud`, and launches an installed KernelSU manager — no PC, adb, or bootloader unlock required, and no manager is bundled. The exploit runs in a dedicated foreground `:exploit` process and retries automatically on failure.

The module loaded by the app is the complete upstream module `kernelsu_signed_selinux.ko` (copied to the asset `kernelsu_signed.ko` at build time). It contains the SELinux COW policy editing, the `setenforce` interface control, and the SELinux rules needed by the Vector adaptation: the `su` domain is `u:r:ksu:s0`, `ctl.start`/`ctl.stop` and other module activation operations work, Zygisk Next injects normally, and `setenforce 0/1` switches the whole SELinux policy between permissive and the previous state. LSPosed cannot be activated on this device because of the Maple runtime; Vector can inject app processes, while system_server still cannot be injected (see `notes/09-vector-adaptation.md` in the main repository).

## UI

Single-page card layout:

- Title and device info card at the top (model, version, Android, kernel, ABI, UID, package name);
- Profile card (native Spinner; tapping opens the current support scope and multi-device porting note);
- The main "One-tap root" button;
- A log card showing exploit output, scrollable and copy-selectable.

<table>
  <tr>
    <td align="center"><a href="docs/screenshot.png"><img src="docs/screenshot.png" height="400" alt="JITBreak"></a><br><sub>Main screen</sub></td>
    <td align="center"><a href="docs/profile-dialog.png"><img src="docs/profile-dialog.png" height="400" alt="Profile dialog"></a><br><sub>Profile dialog</sub></td>
  </tr>
</table>

## Effect screenshots

Once rooted: `adb shell` gets uid 0, the SukiSU-Nova manager works, and Vector (an Xposed framework) injects into app processes normally.

<table>
  <tr>
    <td colspan="2" align="center"><a href="docs/screenshot-shell.png"><img src="docs/screenshot-shell.png" width="600" alt="adb shell root"></a><br><sub>adb shell 'su -c id'</sub></td>
  </tr>
  <tr>
    <td align="center" valign="top"><a href="docs/screenshot-sukisu.png"><img src="docs/screenshot-sukisu.png" width="260" alt="SukiSU Nova"></a><br><sub>SukiSU-Nova manager</sub></td>
    <td align="center" valign="top"><a href="docs/vector-manager.png"><img src="docs/vector-manager.png" width="260" alt="Vector manager"></a><br><sub>Vector manager: "异常" (abnormal) means system_server cannot be injected, which is expected</sub></td>
  </tr>
</table>

## Exploit chain

1. The exploit runs in the foreground `:exploit` process. The dedicated process avoids inheriting the UI process's loaded OpenCL runtime and keeps cred/SELinux modifications off the UI process.
2. The app domain can open `/dev/mali0` directly and `libOpenCL.so` is available; the exploit finds `/vendor/lib64/egl/libGLES_mali.so` (loaded by `libOpenCL.so`) via `dl_iterate_phdr` and patches it — no direct `dlopen` needed.
3. The CVE-2023-6241 JIT grow race establishes arbitrary physical read/write; the cred scan matches the current UID via `getuid()`, then writes uid/gid/caps into the process's own cred.
4. The app domain's zygote seccomp policy blocks `add_key`/`finit_module`. The exploit locates its own `task_struct` (size `0x1140` on this kernel, seccomp field at `+0xaa8`), confirms `seccomp.mode == 2`, clears `TIF_SECCOMP`, and zeroes the mode; candidates with a mismatched mode are skipped, and adjacent tasks are never touched.
5. `add_key` adds the signing certificate to builtin_trusted_keys; `finit_module` loads the complete module (the upstream `kernelsu_signed_selinux.ko`, stored as the asset `kernelsu_signed.ko`) with `allow_shell=1`; `ksud` is written to `/data/adb/ksud`.
6. The exploit child then calls `ksud manager add` as root, registering the installed manager as a dynamic manager with the app's own signing certificate, and runs `ksud manager set-enabled true`. The registration lives only in kernel memory and disappears with the module on reboot, so every fresh exploit run redoes it; if the manager is installed after the exploit, the next exploit run catches up.

If a single run fails (`no PTE page found`, `cred not found`, `done`, or early child exit), the log is cleared and the exploit re-forked, up to 6 times; each round checks whether the module is already loaded. The whole flow produces no kernel panic.

## Manager

The app never installs a manager; it only scans by package name and launches:

`com.sukisu.nova`, `com.sukisu.ultra`, `me.weishu.kernelsu`, `com.rifsxd.ksunext`, `com.mksu`, `com.ksu`, `com.kernelsu`, `com.sukisu`

The first one found is started; if none exists, a "manager not found" dialog appears. `ksud` ships with the app and is written to `/data/adb/ksud`.

**You must use the JITBreak-specific manager build**; the official manager cannot be used with this kernel. The official SukiSU-Nova v3.0.0 (35000-6) manager bundles a uapi 6 `ksud`, so flashing modules through it reports `UAPI version mismatch: kernel=7, ksud=6`; updating the app alone does not fix that.

The JITBreak-specific manager is published in the fork <https://github.com/CommandPrompt-Wang/SukiSU-Nova>, branch `jitbreak` (upstream `main` plus a MediaStore fix for saving logs on Android 10+), built with the JITBreak signing key and bundling the uapi 7 `ksud`:

- Release: <https://github.com/CommandPrompt-Wang/SukiSU-Nova/releases/tag/jitbreak-35199>
- APK: `SukiSU_Nova_v3.0.0_35199-release.apk` (`com.sukisu.nova`, v3.0.0 / 35199)
- Signing certificate SHA-256: `9c537bc759003ca6fdeabcd507caf09ec4bd0c5bdbc9faa36eb747215aa21847` (DER size 835 bytes)

Install and register:

1. Run "One-tap root"; the app writes the uapi 7 `ksud` to `/data/adb/ksud`.
2. Uninstall the installed official SukiSU-Nova manager (the official signature and the JITBreak signature cannot be installed over each other) and install the JITBreak-specific APK.
3. (the manual pre-0.1.4 way) Register the manager as a dynamic manager over adb:

   ```powershell
   adb shell 'su -c "/data/adb/ksud manager add com.sukisu.nova 835 9c537bc759003ca6fdeabcd507caf09ec4bd0c5bdbc9faa36eb747215aa21847 && /data/adb/ksud manager set-enabled true"'
   ```

4. Open the manager.

## Building

Requirements: JDK 17+, Android SDK (compileSdk 36 / build-tools 36.0.0), Android NDK, Gradle 9.3.1 + Android Gradle Plugin 9.1.1.

The core is mounted via the `upstream` submodule at <https://github.com/CommandPrompt-Wang/Huawei-Nova5-Root>: `cl_root.c`, `kernelsu_signed_selinux.ko`, `cert.der`, and `ksud-aarch64` all come from upstream; the build copies `kernelsu_signed_selinux.ko` to the asset `kernelsu_signed.ko`. The app compiles `cl_root.c` with `-DJITBREAK_APP` (enabling the app-only seccomp/task branches); the adb side does not define it.

Clone with `--recursive`, or run `git submodule update --init --recursive` in an existing checkout.

```powershell
# Native library (the repo ships a prebuilt artifact; rebuild after changing cpp)
.\build-native.ps1 -Ndk <path-to-Android-NDK>

# Debug APK
gradle assembleDebug

# Release APK (requires signing config, see below)
gradle assembleRelease

# Install and launch
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell monkey -p moe.lovefirefly.jitbreak -c android.intent.category.LAUNCHER 1

# View logs
adb logcat -s JITBreak:I
```

Package name: `moe.lovefirefly.jitbreak`. `local.properties` is not committed; point it at your Android SDK.

## Signing & CI

Release builds are signed with a private keystore. For local builds, place a `keystore.properties` in the repository root:

```properties
storeFile=<path to your keystore>
storePassword=<store password>
keyAlias=<your key alias>
keyPassword=<key password>
```

CI is provided by `.github/workflows/android.yml`: on pushes to `main`, `v*` tags, published releases, or manual dispatch, it initializes the `upstream` submodule, restores the signing config from repository secrets, builds the release APK, verifies the signature with `apksigner`, and uploads the `jitbreak-release` artifact; release events also upload the APK to the corresponding release. Required secrets:

- `KEYSTORE_BASE64`: Base64 of the keystore file
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

## Known limitations

- SEA-AL00 only (Kirin 810 / 4.14.116); the `task_struct` layout, seccomp offsets, kernel symbols, and SELinux/HKIP handling are all hardcoded for this device.
- After the module is loaded, `su` runs in the `u:r:ksu:s0` domain; `ctl.start`/`ctl.stop`, soft reboot, and Zygisk Next injection all work, and both interactive `su` and `su -c` work. `setenforce 0/1` switches the whole policy between permissive and the previous state. LSPosed cannot be activated on this device: HarmonyOS's Maple runtime returns `InMemoryDexFile[cookie=null]` when the framework dex is loaded in system_server, which is unrelated to SELinux or root, so Xposed modules that depend on the system framework are unavailable.
- A supported manager must already be installed for `su` to work; the app only launches it, never installs one.
- This is temporary root: the module must be reloaded via "One-tap root" after every reboot.
- Sideload only; Play Store distribution is not supported.

## Roadmap

1. Once the SEA-AL00 profile is stable, split the GPU trigger, kernel offsets, SELinux/HKIP, and root backend per device for multi-device support.
2. Verify behavior on more HarmonyOS versions and patch levels.

## References

- Vulnerability: CVE-2023-6241 / GHSL-2023-224 (Arm Mali GPU driver, `kbase_jit_grow`)
- SukiSU-Nova: <https://github.com/SukiSU-Ultra/SukiSU-Nova>
- Native exploit and full research notes: <https://github.com/CommandPrompt-Wang/Huawei-Nova5-Root>
