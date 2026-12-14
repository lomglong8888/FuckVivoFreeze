# FuckVivoFreeze

一个运行在 **system_server** 的 LSPosed（modern / libxposed API）模块，用来阻止 vivo/OriginOS 的 `fast_freezer` 冻结你勾选的应用，让应用切到后台后仍能继续联网、生成内容，而不是被"假杀后台"。

- 包名：`com.trae.fuckvivofreeze`
- 显示名称：`FuckVivoFreeze`
- 版本：2.0（versionCode 2）
- minSdk 29 / targetSdk 37
- 作用域：`system`（system_server）

> 旧版本（1.x）包名为 `com.trae.kelivofreeze`，与当前版本不兼容：升级前请先在 LSPosed 中停用旧模块并卸载旧 APK。

## 测试环境

- 目标设备：vivo V2419A（Android 17 / OriginOS 7，已 root）
- 运行环境：KernelSU + Zygisk Next + LSPosed 2.2.1

## 功能

- **应用勾选界面**（Material 风格，自带启动图标，纯平台控件、无 AndroidX）
  - 列表按「已勾选优先 + 名称排序」，勾选/取消后立即重排
  - 搜索应用名称或包名
  - 「全选当前 / 清空当前」只作用于当前过滤结果
  - 可切换是否显示系统应用
  - 深色模式自动跟随系统
  - 沉浸式适配：标题栏避开状态栏，列表底部避开导航栏，列表与固定区之间为圆角交界
- **多应用保护**：勾选任意应用即可，不再硬编码某个包名
- **只影响勾选的应用**：未勾选的应用依旧会被 vivo 正常冻结
- **默认不保护任何应用**：首次安装列表为空，所有保护对象都由你自行勾选
- 勾选/取消应用**立即生效，无需重启**；只有模块 APK 本身更新后才需要重启（system_server 只在开机时注入模块）

## 实现方法

### 1. 冻结链路

vivo 的 fast_freezer 实现在 `vivo-services.jar` 中，关键调用链：

```
FrozenAppRecord$H.handleMessage
  -> FreezerHandle.freezeProcess(ProcessInfo)
  -> FreezerManager.freezeProcess(ProcessInfo)
  -> android.os.Process.setProcessFrozen(pid, uid, true)   // native
```

另外还有一条 Owner 请求路径 `FreezeRecord.doFreeze(FreezeRequest, boolean)`。
被冻结的进程表现为 `cgroup.freeze=1`、`/proc/<pid>/status` 的 `State: D`，而进程本身并没有被杀。

### 2. 三层 hook（modern API）

入口类 `ModernEntry extends io.github.libxposed.api.XposedModule`，在 `onSystemServerStarting(...)`
回调里拿到 system_server 的 `ClassLoader` 后安装三处 hook：

| 层 | 目标方法 | 命中处理 |
| --- | --- | --- |
| 主 | `com.vivo.services.freezer.FreezerManager#freezeProcess(ProcessInfo)` | 直接返回 `null`（void），跳过冻结 |
| 兜底 | `com.vivo.services.freezer.FreezeRecord#doFreeze(FreezeRequest, boolean)` | 返回 `Boolean.FALSE` |
| 最底层 | `android.os.Process#setProcessFrozen(...)` 的所有重载 | 若 `frozen=true` 且命中，按返回类型返回 `Boolean.TRUE` / `null` |

命中判断 `protectedPkgOfInfo()`：依次取 `ProcessInfo.mPkgName`、`mProcName`，再退化为由 `mPid` 读
`/proc/<pid>/cmdline`；用 `basePkg()` 截断 `:` 之后的子进程后缀，与受保护集合比对。

> 注意：JingMatrix 版 LSPosed（Vector 新架构）的 legacy 分发在部分进程（如 SystemUI）不可靠。
> modern 模块的 `onSystemServerStarting` 走 `LoadedApkCreateAppFactoryHooker`，不受该限制，
> 因此本模块必须使用 modern API。

### 3. 配置跨进程通道

system_server 无法读取普通应用的私有目录（root 域也会被 SELinux 拦截），因此采用
**exported ContentProvider + 后台缓存**：

- `MainActivity` 勾选后写入 device-protected 的 `SharedPreferences("fuckvivofreeze")`（`Config`），并 `notifyChange`
- `ConfigProvider`（authority `com.trae.fuckvivofreeze.config`，`directBootAware=true`）以 `MatrixCursor` 暴露 `pkg` 列
- system_server 侧后台线程：注册 `ContentObserver` 即时刷新，同时轮询兜底（开机后 2 分钟内每 5 秒，之后每 60 秒）
- **绝不在冻结调用链上做 Binder 调用**，避免 AMS 持锁时死锁；hook 回调只读取内存中的 `volatile Set<String>`

`systemContext()` 优先用 `AppGlobals.getInitialApplication()`，失败再退到
`ActivityThread.currentActivityThread().getSystemContext()`。

## 项目结构

```
FuckVivoFreeze/
  AndroidManifest.xml                 # Activity + Provider + xposed meta-data
  src/com/trae/fuckvivofreeze/
    ModernEntry.java                  # modern 模块入口，三层 hook + 配置同步
    MainActivity.java                 # 勾选界面（纯平台控件，无 AndroidX）
    Config.java                       # device-protected 存储
    ConfigProvider.java               # 只读配置 Provider
  res/values/colors.xml               # 浅色配色
  res/values/styles.xml               # 浅色主题
  res/values-night/colors.xml         # 深色配色
  res/values-night/styles.xml         # 深色主题
  res/mipmap-anydpi-v26/ic_launcher.xml        # 自适应图标
  res/drawable/ic_launcher_foreground.xml      # 图标前景（盾牌）
  meta/META-INF/xposed/module.prop    # 模块元数据（name/version/minApi/targetApi）
  meta/META-INF/xposed/java_init.list # 入口类全名
  meta/META-INF/xposed/scope.list     # system
  libs/libxposed-api-102.jar          # libxposed API 102 编译桩
  build.sh                            # 一键构建脚本（Linux / macOS）
  build.ps1                           # 一键构建脚本（Windows）
  .gitignore
```

> 签名材料一律不入库：`debug.keystore` 由构建脚本首次运行时自动生成；发布用 keystore 与
> `keystore.properties` 只保存在本地，通过环境变量 `RELEASE_KEYSTORE` / `RELEASE_PROPS` 传给 `build.sh`。

## 构建

### 依赖

- JDK 11+（`javac --source 11`；脚本读取 `JAVA_HOME`，Windows 脚本还会尝试 Android Studio 自带 JBR 的默认路径）
- Android SDK（`ANDROID_HOME` 或 `ANDROID_SDK_ROOT`）
  - `build-tools`：提供 `aapt2` / `d8` / `zipalign` / `apksigner`，脚本自动取已安装的最高版本
  - `platforms`：需包含 `android.jar`，脚本自动取已安装的最高 API
- libxposed API 102：已随仓库提供 `libs/libxposed-api-102.jar`

### 一条命令

Windows（PowerShell）：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1
```

Linux / macOS：

```bash
ANDROID_HOME=/path/to/android-sdk JAVA_HOME=/path/to/jdk bash build.sh
```

产物：`FuckVivoFreeze.apk`（由本地自动生成的 `debug.keystore` 签名，仅供本地安装测试）。

### 发布签名

发布版使用你自己的 keystore。**keystore 与密码文件都不入库**，只放在本地：

```bash
RELEASE_KEYSTORE=/path/to/release.jks \
RELEASE_PROPS=/path/to/keystore.properties \
bash build.sh release
```

`keystore.properties` 格式（与 `storeFile` 路径无关，脚本只用下面三项）：

```properties
storePassword=******
keyAlias=your-key-alias
keyPassword=******
```

脚本从 properties 读取密码，并通过 stdin 传给 `apksigner`
（`--ks-pass stdin --key-pass stdin`），因此密码不会出现在命令行参数或脚本源码里。

产物：`FuckVivoFreeze-release.apk`。

### 构建流程（`build.sh` / `build.ps1`）

1. `aapt2 compile` 编译 `res/` → `res.zip`
2. `aapt2 link --java gen` 链接出 `base.apk`，同时**生成 `R.java`**
3. `javac -encoding UTF-8` 编译 `src/` + `gen/R.java`
4. `jar` 打包 → `d8 --release --min-api 29` 生成 `classes.dex`（release 模式，剥离调试信息）
5. 把 `classes.dex` 与 `meta/META-INF/xposed/*` 注入 `base.apk`
6. `zipalign -f 4` → `apksigner sign` → `apksigner verify`

### 两个容易踩的坑

- `R` 类必须先由 `aapt2 link --java` 生成，再编译 Java；顺序反了会报"找不到 R"。
- `build.ps1` 内不要写中文注释：Windows PowerShell 5 会按 ANSI 读取 UTF-8 脚本，中文字节可能吞掉换行导致解析错乱。Java 源码里的中文没问题，但编译时要带 `-encoding UTF-8`。

## 安装与启用

```powershell
# 1) 安装（--no-incremental 让 apk 路径稳定，避免 LSPosed 记录的路径失效）
adb install -r --no-incremental .\FuckVivoFreeze.apk

# 2) 在 LSPosed 中启用模块，作用域勾选「系统」(system)
#    也可以用 lspctl：
adb shell su -c "sh /data/local/tmp/lspctl.sh module enable --user=0 com.trae.fuckvivofreeze"
adb shell su -c "sh /data/local/tmp/lspctl.sh scope add --user=0 com.trae.fuckvivofreeze system"

# 3) 模块 APK 有更新时重启一次，让新代码注入 system_server
adb reboot
```

`lspctl` 需要 `BOOTCLASSPATH` 环境变量，直接跑会报错，可放一个包装脚本
`/data/local/tmp/lspctl.sh`：

```sh
#!/system/bin/sh
if [ -z "$BOOTCLASSPATH" ]; then
  BOOTCLASSPATH=$(tr '\0' '\n' < /proc/1/environ | grep -m1 '^BOOTCLASSPATH=' | cut -d= -f2-)
  export BOOTCLASSPATH
fi
exec /data/adb/modules/zygisk_lsposed/lspctl "$@"
```

## 调试方法

### 1. 确认模块已加载

```powershell
adb shell su -c "sh /data/local/tmp/lspctl.sh status"
# 期望：LSPosed 2.2.1 (7912) / API: 102 / System server: connected

adb shell su -c "sh /data/local/tmp/lspctl.sh module show com.trae.fuckvivofreeze"
# 期望：Type: modern / User 0: enabled

adb shell su -c "sh /data/local/tmp/lspctl.sh scope list com.trae.fuckvivofreeze"
# 期望：0  system
```

### 2. 确认 hook 真的装进了 system_server

```powershell
adb shell su -c "sh /data/local/tmp/lspctl.sh hook-debug dump" > hookdump.txt 2>&1
Select-String -Path hookdump.txt -Pattern "FreezerManager|FreezeRecord|setProcessFrozen"
```

在 `uid=1000`（system_server）那一段里应能看到这三处 hook 以及 `hooked=` / `backup=` 地址。

> `modules_*.log` 只有几十字节或为空，**不代表模块没加载**，不要据此判断。以 `hook-debug dump` 为准。

### 3. 确认冻结被阻止

```sh
pid=$(pidof com.example.app)         # 换成你勾选的应用
cat /proc/$pid/cgroup                # 关注 cgroup.freeze 应为 0
grep State /proc/$pid/status         # 应为 S/R，而不是 D
```

或：

```powershell
adb shell dumpsys activity processes | Select-String -Pattern "com.example.app" -Context 0,3
# 期望：isFrozen=false
```

操作步骤：界面勾选应用 → 打开该应用 → 按 Home 切后台 → 等待 30~60 秒 → 检查上面几项。
同时建议做对照：**未勾选的应用仍会被冻结**，以确认没有全局关闭冻结。

### 4. 看模块日志

```powershell
adb logcat -d | Select-String -Pattern "FuckVivoFreeze"
```

命中时会打印类似 `skip FreezerManager.freezeProcess for <pkg>`、
`skip Process.setProcessFrozen, pid=... pkg=...`。

### 5. 常见问题

- **勾选后没反应**：确认应用已在前台出现过一次。已经被冻结的进程不会自动解冻，需要先切回前台；之后的冻结尝试才会被跳过。
- **勾选/取消要重启吗**：不用。配置改动通过 `ContentObserver` 立即刷新，最慢 60 秒轮询兜底。
- **重启后失效**：检查 `module show` 是否仍为 enabled、`scope list` 是否有 `system`，以及 `pm path com.trae.fuckvivofreeze` 是否与 `module show` 里的 APK 路径一致。
- **只保护了一部分进程**：多进程应用按 `basePkg()`（冒号前）匹配，通常会一并放行。
