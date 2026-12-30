# iconpack-update 模板 APP 实施方案书

| 项目 | 内容 |
| --- | --- |
| 项目名称 | 模板 APP 在线更新能力 |
| 模块名称 | `iconpack-update` |
| 文档版本 | V1.0 |
| 编制日期 | 2026-12-30 |
| 适用项目 | `blank-icon-pack-template` |
| 文档状态 | 待评审 |

## 1. 目标与范围

### 1.1 项目目标

在现有 Android 图标包模板中增加完整的在线更新能力：

1. 在“关于”页面“分享此应用”按钮上方增加“检查更新”按钮。
2. 用户点击按钮时立即向已启用的 GitHub/Gitee 更新源检查新版本。
3. 每次进入应用时自动检查一次更新，不阻塞页面加载。
4. 发现新版本后展示版本号、更新说明和文件大小。
5. 用户确认后下载 APK，展示进度并支持取消。
6. 下载完成后校验大小、SHA-256、包名、版本和签名连续性。
7. 请求安装未知应用授权，通过系统安装器完成覆盖安装。
8. 返回应用后读取真实安装版本，确认更新是否成功。

### 1.2 不在本方案范围内

- 不实现桌面端发行和 Release 上传。
- 不建设更新服务器。
- 不修改图标包制作、图标加载和 Launcher 应用逻辑。
- 不支持静默安装。
- 第一版不实现断点续传。
- 第一版不实现 `update.json.sig` 清单签名验证。
- 不修改 Google Play 或其他应用商店的更新策略。

## 2. 已确定的外部协议

桌面端负责在构建 APK 时注入以下文件：

```text
assets/iconpack-update.json
```

内容：

```json
{
  "schemaVersion": 1,
  "sources": [
    {
      "platform": "github",
      "owner": "owner",
      "repo": "icon-pack-releases"
    },
    {
      "platform": "gitee",
      "owner": "owner",
      "repo": "icon-pack-releases"
    }
  ]
}
```

模板源码固定包含能力标记：

```text
assets/iconpack-update-runtime.json
```

内容：

```json
{
  "schemaVersion": 1
}
```

每个正式 Release 固定包含：

```text
app-release.apk
update.json
```

`update.json`：

```json
{
  "schemaVersion": 1,
  "packageName": "com.example.iconpack",
  "versionCode": 120,
  "versionName": "1.2.0.120",
  "fileName": "app-release.apk",
  "size": 52428800,
  "sha256": "64位小写十六进制SHA256",
  "changelog": "新增图标和修复内容"
}
```

可选兼容字段：

```json
{
  "minSdkVersion": 23,
  "signerSha256": "可选诊断字段，不能作为信任根"
}
```

模板端必须使用 `context.getPackageName()` 获取真实包名。桌面端会改写 APK 的 applicationId，但不会重新编译 Java，因此不能使用编译时固化的 `BuildConfig.APPLICATION_ID`。

## 3. 现有工程评估

### 3.1 可复用的现有能力

| 现有能力 | 位置 | 复用方式 |
| --- | --- | --- |
| 关于页“分享此应用”按钮 | `res/layout/fragment_about.xml` | 在其上方增加“检查更新” |
| 关于页逻辑 | `AboutFragment.java` | 绑定手动检查入口 |
| 应用启动入口 | `MainActivity.java` | 在进入前台时触发自动检查 |
| 已安装版本读取 | `MainActivity.java`、`PackageManager` | 抽取到版本工具，供更新和安装确认复用 |
| 本地设置 | `PreferencesHelper.java` | 参考其模式新增更新状态存储 |
| 网络请求 | `WallpaperImageLoader.java` 使用 `HttpURLConnection` | 继续使用系统网络 API，不增加 OkHttp |
| 应用内 APK 分享 | `AboutFragment.java` 已使用 `FileProvider` | 更新安装复用相同机制 |
| 内部文件授权 | `res/xml/file_paths.xml` 已包含 `files-path` | 下载到 `files/updates` 后直接授权 |
| 网络权限 | `AndroidManifest.xml` 已有 `INTERNET` | 无需新增网络权限 |

### 3.2 需要新增的工程条件

- `AndroidManifest.xml` 增加 `REQUEST_INSTALL_PACKAGES`。
- 新增 `com.template.iconpack.update` 包。
- 新增更新提示和下载进度弹窗布局。
- 新增更新状态、缓存和待安装文件管理。
- 新增 API 23-35 的 APK 签名读取兼容处理。
- 新增安装未知应用授权和系统安装器调用。

### 3.3 依赖策略

第一版不增加运行时依赖：

- 网络：`HttpURLConnection`
- JSON：Android 自带 `org.json`
- 后台线程：`ExecutorService`
- 主线程回调：`Handler(Looper.getMainLooper())`
- 弹窗：现有 Material/AppCompat 组件
- 安装：Android `PackageManager`、`Intent`、`FileProvider`

保持 Java 17、`minSdk 23`、`targetSdk 35` 和 `viewBinding false`，避免破坏现有 apktool/AAPT2 重打包流程。

## 4. 总体架构

```mermaid
flowchart TD
    A[MainActivity 每次进入前台] --> M[UpdateManager]
    B[关于页 检查更新按钮] --> M
    M --> C[读取 assets/iconpack-update.json]
    C --> D[GitHubUpdateSource]
    C --> E[GiteeUpdateSource]
    D --> F[Release 列表与 update.json]
    E --> F
    F --> G[筛选最高有效 versionCode]
    G --> H[UpdateDialogCoordinator]
    H --> I[用户确认下载]
    I --> J[UpdateDownloader]
    J --> K[ApkVerifier]
    K --> L[InstallCoordinator]
    L --> N[Android 系统安装器]
    N --> O[返回应用读取真实版本]
```

职责边界：

- `UpdateManager` 是应用级状态机，不持有 Activity，不直接弹窗。
- 平台适配器只查询 Release、解析附件和提供下载地址。
- `UpdateDownloader` 只负责下载文件、进度和取消。
- `ApkVerifier` 只负责文件和 APK 身份校验。
- `InstallCoordinator` 只负责安装授权和调用系统安装器。
- `UpdateDialogCoordinator` 负责把更新状态显示为界面，同一时间只显示一个更新弹窗。

## 5. 模块设计

新增包：

```text
app/src/main/java/com/template/iconpack/update/
```

### 5.1 UpdateConfig

职责：

- 读取 `assets/iconpack-update.json`。
- 解析 `schemaVersion` 和 `sources`。
- 只接受 `github`、`gitee`。
- 校验 owner/repo 不包含空白、路径分隔符和协议头。
- 相同平台和仓库去重。
- 文件不存在、内容无效或版本不支持时返回空配置，不发起网络请求。

公开能力：

```text
UpdateConfig.load(Context)
UpdateConfig.hasSources()
UpdateConfig.getSources()
```

### 5.2 数据模型

新增：

```text
UpdateSourceConfig.java
UpdateManifest.java
ReleaseInfo.java
ReleaseAsset.java
UpdateCandidate.java
UpdateState.java
```

`UpdateCandidate` 至少包含：

```text
platform
owner
repo
releaseId
tagName
manifest
manifestAsset
apkAsset
```

### 5.3 UpdateSource 接口

```java
public interface UpdateSource {
    String platform();

    List<ReleaseInfo> listStableReleases(UpdateSourceConfig config)
            throws UpdateException;

    byte[] downloadSmallAsset(ReleaseAsset asset, int maxBytes)
            throws UpdateException;
}
```

实现：

```text
GitHubUpdateSource.java
GiteeUpdateSource.java
```

平台适配器只返回数据，不选择最终版本，不下载完整 APK，不修改状态。

### 5.4 UpdateManager

应用级单例，使用 `applicationContext` 初始化。

职责：

- 自动检查、手动检查和下载任务的串行调度。
- 读取并缓存更新源配置。
- 并行查询启用的平台。
- 下载并解析候选 `update.json`。
- 选择最高有效版本。
- 处理双源同版本摘要冲突。
- 维护当前检查、下载和待安装状态。
- 在进入前台、返回设置页或安装器后重新读取真实版本。

主要状态：

```text
IDLE
CHECKING
UP_TO_DATE
UPDATE_AVAILABLE
DOWNLOADING
VERIFYING
READY_TO_INSTALL
WAITING_PERMISSION
INSTALLING
INSTALLED
FAILED
```

### 5.5 UpdateStateStore

使用独立 SharedPreferences，例如：

```text
iconpack_update_state
```

保存：

- 最近一次检查时间。
- 最近发现的目标版本。
- 当前下载版本和本地文件路径。
- 预期 SHA-256。
- 安装流程状态。
- 每个平台的 ETag、Last-Modified 或列表缓存版本。

不保存 Token，因为模板端只访问公开资源。

### 5.6 UpdateDownloader

职责：

- 只允许 HTTPS。
- 手动处理最多 5 次重定向，每次重定向后仍必须是 HTTPS。
- 连接超时 15 秒，读取超时 30 秒。
- 下载到应用内部目录：

```text
files/updates/
```

- 先写临时文件：

```text
update-<versionCode>.apk.part
```

- 成功后关闭流并原子重命名为：

```text
update-<versionCode>.apk
```

- 下载过程中按 250ms 或 1% 节流回调进度。
- 支持取消；取消或失败时关闭连接并删除 `.part`。
- 不接受服务器提供的任意本地文件名。
- 流式计算 SHA-256，避免把整个 APK 读入内存。

第一版不支持断点续传。进程重启后删除未完成的 `.part` 文件；已经完整下载并通过校验的 APK 可以复用。

### 5.7 ApkVerifier

校验顺序：

1. 文件存在且大小等于清单 `size`。
2. 文件 SHA-256 等于清单 `sha256`。
3. `PackageManager.getPackageArchiveInfo` 能解析 APK。
4. APK 包名等于当前 `getPackageName()`。
5. APK `versionCode` 等于清单值，并且高于当前已安装版本。
6. APK 签名与当前已安装应用属于同一合法签名谱系。
7. 清单提供 `minSdkVersion` 时，当前系统版本满足要求。

签名兼容：

- API 23-27：使用 `PackageInfo.signatures` 比较证书集合。
- API 28 及以上：使用 `GET_SIGNING_CERTIFICATES` 和 `SigningInfo`。
- 多签名应用比较完整签名集合。
- 支持 Android 签名轮换时，检查下载 APK 的签名历史是否包含当前已安装签名。
- 不自行实现密码学算法，最终仍由 Android 系统安装器验证。

### 5.8 InstallCoordinator

职责：

- API 26 及以上调用 `canRequestPackageInstalls()`。
- 未授权时打开：

```text
Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES
```

并携带当前包名的 `package:` URI。

- 使用现有 `FileProvider` 生成 content URI。
- authority 使用：

```text
context.getPackageName() + ".fileprovider"
```

- 使用 `ACTION_VIEW` 或 `ACTION_INSTALL_PACKAGE` 调用系统安装器。
- 设置：

```text
application/vnd.android.package-archive
FLAG_GRANT_READ_URI_PERMISSION
ClipData
```

- 不尝试卸载当前应用。
- 启动安装器后标记“等待系统安装结果”。
- 返回应用时由 `UpdateManager` 比较真实安装版本。

## 6. 关于页面设计

### 6.1 按钮位置

在 `fragment_about.xml` 的 `btn_about_share` 上方增加：

```text
btn_about_check_update
```

布局要求：

- 与“分享此应用”同宽、同高。
- 高度 48dp。
- 底部间距 12dp。
- 使用 `bg_global_surface_button`，避免与主操作“分享此应用”竞争。
- 文案为“检查更新”。
- 只有 `UpdateConfig.hasSources()` 为真时显示，否则 `GONE`。

### 6.2 手动检查交互

点击后：

1. 禁用按钮。
2. 文案改为“正在检查...”。
3. 调用 `UpdateManager.check(Trigger.MANUAL)`。
4. 检查完成后恢复按钮。

结果：

- 有更新：打开更新可用弹窗。
- 无更新：Toast“当前已是最新版本”。
- 检查失败：弹窗或 Toast 说明网络或发行源异常。
- 下载进行中：直接打开下载进度弹窗。
- 已下载并验证：直接提供“安装更新”。

手动检查不受自动检查会话抑制影响。

## 7. 自动检查设计

### 7.1 触发时机

在 `MainActivity` 生命周期中接入：

- `onStart` 表示应用进入前台。
- 每个前台会话最多自动检查一次。
- `onStop` 结束当前前台会话标记。
- 检查在后台线程执行，不等待结果再显示界面。

### 7.2 防重复和防弹窗循环

以下情况不发起新的自动检查：

- 当前正在检查。
- 当前正在下载或校验。
- 已有待安装版本。
- 已显示更新可用弹窗。
- 刚启动系统安装器或安装授权设置页。
- 应用正在从安装器返回并确认安装结果。

`InstallCoordinator` 在启动系统页面前调用：

```text
UpdateManager.suppressNextForegroundAutoCheck()
```

返回应用后先确认已安装版本，再清除抑制标记。

### 7.3 与更新日志弹窗协调

`MainActivity` 现有 `maybeShowChangelogDialog()` 可能在新版本首次启动时显示。

规则：

- 更新检查可以同时后台进行。
- 同一时间只显示一个弹窗。
- 更新日志弹窗未关闭时，更新可用提示进入等待状态。
- 更新日志关闭后再显示更新可用弹窗。
- 如果用户选择“稍后”，本次前台会话不再重复弹出同一版本。

### 7.4 自动检查反馈

- 自动检查发现更新：展示更新可用弹窗。
- 自动检查无更新：静默，不 Toast。
- 自动检查失败：静默记录状态，不影响应用使用。
- 手动检查无更新或失败：必须给出明确反馈。

### 7.5 缓存和频率

虽然每次进入前台都会发起检查，但使用条件请求减少流量和限流风险：

- 保存 GitHub ETag/Last-Modified。
- 保存 Gitee 列表响应缓存。
- 列表未变化时复用已解析的候选清单。
- `update.json` 按平台、Release ID 和附件更新时间缓存。
- 手动检查可以跳过普通 TTL，但仍可使用条件请求。
- 网络失败时保留最近一次有效检查结果，但不能把旧结果当作“当前无更新”。

## 8. 多平台选择

### 8.1 查询

启用的平台并行查询，单个平台失败不影响其他平台。

排除：

- GitHub draft。
- prerelease。
- 缺少 `update.json` 或 APK 附件的 Release。
- 清单解析失败、包名不符或版本无效的候选。

### 8.2 选择最高版本

不能只依赖 `/releases/latest`。平台列表需要分页扫描，直到：

- 所有页扫描完成；或
- 达到安全页数上限；或
- 平台返回空页。

在有效候选中选择最高 `versionCode`。

### 8.3 双源冲突

- 两个平台版本不同：选择最高有效版本。
- 两个平台版本相同且 SHA-256 相同：视为同一产物，可互为下载镜像。
- 两个平台版本相同但 SHA-256 不同：拒绝自动下载和安装该版本，报告发行异常。
- 首选平台下载失败时，可以切换同版本、同摘要备用源。
- 不自动切换到较低版本而不告知用户。

## 9. 下载和安装交互

### 9.1 更新可用弹窗

新增布局：

```text
res/layout/dialog_update_available.xml
```

显示：

- 新版本 `versionName` 和 `versionCode`。
- 更新说明。
- APK 大小。
- 当前版本。
- “稍后”与“下载更新”按钮。

如果 APK 已下载并验证，按钮改为“安装更新”。

### 9.2 下载进度弹窗

新增布局：

```text
res/layout/dialog_update_download.xml
```

显示：

- 进度条。
- 已下载大小 / 总大小。
- 当前状态：下载中、校验中、准备安装。
- “取消”按钮。

弹窗关闭不自动取消下载；下载状态由 `UpdateManager` 持有。用户再次进入更新入口时恢复进度显示。

### 9.3 安装授权

未授权时：

1. 显示说明弹窗。
2. 打开当前应用的“安装未知应用”设置页。
3. 返回后重新检查授权。
4. 已授权则继续调用系统安装器。
5. 拒绝授权则保留已下载 APK，允许以后重试。

### 9.4 安装结果

- 启动安装器不代表成功。
- 用户取消或系统拒绝时保留当前应用。
- 返回应用后读取真实 `versionCode`。
- 实际版本等于目标版本时，清理下载文件和待安装状态。
- 未安装时保留文件并允许再次安装。
- 不主动卸载旧应用，不主动清除用户数据。

## 10. 安全要求

- 更新源配置只来自已签名 APK 内的 assets，不接受运行时任意 URL。
- 更新模块只访问 GitHub/Gitee 官方 API 和平台返回的 HTTPS 附件地址。
- 虽然模板当前允许明文流量，更新模块必须显式拒绝 HTTP。
- `update.json` 限制最大读取大小，例如 512KB。
- `fileName` 只允许安全 basename；桌面协议固定为 `app-release.apk`。
- 下载大小不得超过清单声明大小。
- 任何摘要、包名、版本或签名校验失败都删除不可信 APK。
- 不使用 `file://` URI 调用安装器。
- 不把下载文件放到外部公共存储。
- 不记录 Token；模板端也不需要 Token。
- 不信任清单中的签名声明，始终读取 APK 的真实签名并与已安装应用比较。

## 11. 需要新增和修改的文件

### 11.1 新增源码

```text
app/src/main/java/com/template/iconpack/update/UpdateConfig.java
app/src/main/java/com/template/iconpack/update/UpdateSourceConfig.java
app/src/main/java/com/template/iconpack/update/UpdateManifest.java
app/src/main/java/com/template/iconpack/update/ReleaseInfo.java
app/src/main/java/com/template/iconpack/update/ReleaseAsset.java
app/src/main/java/com/template/iconpack/update/UpdateCandidate.java
app/src/main/java/com/template/iconpack/update/UpdateState.java
app/src/main/java/com/template/iconpack/update/UpdateSource.java
app/src/main/java/com/template/iconpack/update/GitHubUpdateSource.java
app/src/main/java/com/template/iconpack/update/GiteeUpdateSource.java
app/src/main/java/com/template/iconpack/update/UpdateManager.java
app/src/main/java/com/template/iconpack/update/UpdateDownloader.java
app/src/main/java/com/template/iconpack/update/ApkVerifier.java
app/src/main/java/com/template/iconpack/update/InstallCoordinator.java
app/src/main/java/com/template/iconpack/update/UpdateStateStore.java
app/src/main/java/com/template/iconpack/update/UpdateException.java
app/src/main/java/com/template/iconpack/ui/update/UpdateDialogCoordinator.java
```

### 11.2 新增资源

```text
app/src/main/assets/iconpack-update-runtime.json
app/src/main/res/layout/dialog_update_available.xml
app/src/main/res/layout/dialog_update_download.xml
```

`assets/iconpack-update.json` 由桌面端构建时注入，不提交到模板源码。

### 11.3 修改现有文件

```text
app/src/main/java/com/template/iconpack/MainActivity.java
app/src/main/java/com/template/iconpack/ui/fragments/AboutFragment.java
app/src/main/res/layout/fragment_about.xml
app/src/main/res/values/strings.xml
app/src/main/AndroidManifest.xml
```

`file_paths.xml` 已包含 `files-path`，第一版不需要修改。

### 11.4 文档

更新 `README.md`，说明：

- 更新源由桌面端注入。
- 更新运行时能力标记。
- 安装未知应用权限。
- 本地调试时如何临时放置测试更新源。
- 不提交真实 `assets/iconpack-update.json`。

## 12. 实施步骤

### 阶段一：协议模型和纯数据逻辑

1. 增加运行时能力标记。
2. 实现 `UpdateConfig`、`UpdateManifest` 和模型校验。
3. 实现版本比较、双源选择和摘要冲突逻辑。
4. 为 JSON 校验、版本选择和双源规则增加单元测试。

### 阶段二：平台查询和手动检查

1. 实现 `GitHubUpdateSource`。
2. 实现 `GiteeUpdateSource`。
3. 实现 `UpdateManager` 检查状态。
4. 在关于页增加“检查更新”按钮。
5. 实现更新可用、无更新和失败反馈。

### 阶段三：自动检查

1. 在 `MainActivity.onStart` 接入自动检查。
2. 实现每次前台会话只触发一次。
3. 处理从安装器和授权设置页返回的抑制标记。
4. 与现有更新日志弹窗协调。
5. 增加条件请求和缓存。

### 阶段四：下载和校验

1. 实现内部目录下载、进度和取消。
2. 实现 SHA-256、大小、包名和版本校验。
3. 实现 API 23-35 签名读取和连续性校验。
4. 实现下载状态持久化和进程重启恢复。

### 阶段五：系统安装

1. 增加 `REQUEST_INSTALL_PACKAGES`。
2. 实现安装未知应用授权引导。
3. 使用现有 `FileProvider` 调用系统安装器。
4. 返回应用后确认真实安装版本。
5. 清理或保留待安装文件。

### 阶段六：联调

1. GitHub 单源完整更新。
2. Gitee 单源真实匿名下载验证。
3. GitHub/Gitee 双源、版本不一致和摘要冲突。
4. 与桌面端构建注入和发行流程联调。

## 13. 验收标准

- [ ] 未配置更新源时关于页不显示检查按钮，启动时不发起网络请求。
- [ ] 配置单源时关于页按钮显示并可手动检查。
- [ ] 每次应用进入前台自动检查一次，不阻塞启动。
- [ ] 从安装授权页或系统安装器返回后不会立即重复自动检查。
- [ ] 更新日志弹窗和更新提示不会同时出现。
- [ ] 发现更新时显示版本、说明和大小。
- [ ] 用户确认后才下载，不自动安装。
- [ ] 下载显示进度，可以取消，失败后可重试。
- [ ] 下载只写入应用内部目录，使用 `.part` 临时文件。
- [ ] 损坏文件、错误大小、错误 SHA-256、错误包名和错误版本均不能进入安装。
- [ ] 签名与当前安装不一致的 APK 不能进入安装。
- [ ] 未授予安装未知应用权限时正确引导，返回后重新检查。
- [ ] 调用系统安装器后不会误报安装成功。
- [ ] 安装成功后重新读取的版本等于目标版本。
- [ ] 用户取消安装时当前应用和数据不受影响。
- [ ] GitHub 和 Gitee 双源选择符合最高版本和摘要一致规则。
- [ ] 单个源网络失败不会阻止其他源检查。
- [ ] GitHub 限流、超时和列表分页不会阻塞应用使用。
- [ ] `update.json` 缺失或无效的 Release 不会被选中。
- [ ] 模板保持 Java 17、`viewBinding false`，通过现有 apktool/AAPT2 重打包验证。
- [ ] `./gradlew :app:assembleDebug` 构建通过。

## 14. 主要风险与处理

| 风险 | 影响 | 处理 |
| --- | --- | --- |
| 每次进入都检查导致 API 限流 | 自动检查失败 | 条件请求、缓存、单前台会话一次、失败静默 |
| 从安装器返回触发重复弹窗 | 用户体验差 | 设置返回抑制标记，先确认版本 |
| Android 版本签名 API 不同 | 校验实现复杂 | API 23-27/28+ 分支，系统安装器最终确认 |
| 安装授权返回后状态丢失 | 无法继续安装 | 持久化待安装版本和文件路径 |
| Gitee 匿名下载不稳定 | 更新失败 | 真实环境验证，失败时使用 GitHub 或提示 |
| 模板被 apktool 重打包 | 资源或类引用异常 | 不使用 viewBinding，继续用 AAPT2，完成重打包回归 |
| 应用进程被系统杀死 | 下载中断 | `.part` 不恢复；完整文件可复用，重新下载未完成项 |
| Launcher 缓存旧图标 | 更新后图标未刷新 | 更新成功后提示重新应用图标包或重启 Launcher |

## 15. 结论

该方案完全落在现有模板 APP 架构内。更新能力作为一个独立 `update` 包接入，不侵入图标包业务；关于页只增加手动入口，`MainActivity` 只负责前台触发，下载、校验、签名和安装分别由独立组件负责。

实现后，模板 APK 可以直接消费桌面端注入的 `assets/iconpack-update.json` 和公开 Release 协议，完成“进入应用自动检查、手动检查、用户确认下载、完整性校验、系统覆盖安装、返回确认版本”的完整闭环。
