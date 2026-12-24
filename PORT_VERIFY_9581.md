# 9.5.81 hook 点逐条核验结果

APK: 网易云音乐 9.5.81 (9005081)，MT 工作区 `qfj9xfug`
核验方式：`mt_apk_dex_read_class_outline` 读取真实方法表，逐个对照

## 判定说明

- ✅ **可直接用**：方法存在，签名与代码一致
- ⚠️ **需改实现**：方法存在但签名/思路不同
- ❌ **不存在**：类里没有这个方法，hook 永远挂不上
- 🚫 **不可行**：宿主没有对应能力，应移除该功能

---

## AD 广告净化

### AD-01 开屏

| 挂载点 | 结果 | 实证 |
|---|---|---|
| `LoadingAdManager.E(AdInfo)Z` | ✅ | 存在，public |
| `LoadingAdManager.G(Activity)V` | ✅ | 存在，public |
| `LoadingAdManager.o(Z)ArrayList` | ✅ | 存在，public |
| 循环拦所有 `(AdInfo)Z` | ❌ | 类里**没有**别的 `(AdInfo)Z`。`B`/`C` 是 `(b1,I,Z,Z)`，`z` 是 `(AdInfo,I,Z,J)` → 循环空转，应删 |
| `LoadingAdActivity.onCreate(Bundle)` | ✅ | 存在 |
| `LoadingAdFragment.onViewCreated` | ✅ | 存在（继承自 Fragment） |
| `LoadingAdShakeHelper.onSensorChanged(SensorEvent)` | ✅ | 存在，public，124 条指令 |
| `o60.w0.g()Z` | ✅ | 存在，字节码确认极性 |

**AD-01 结论：可用，删掉那段空转循环即可。**

### AD-02 运营弹窗

`LaunchDialog` 全部方法是 **static**：
- `showDialog(Activity, Data)` public static
- `showCompactDialog(Activity, Data)` public static
- `showPictureDialog(Activity, Data, OnDismissListener)` public static
- `showSinglePicDialog(Activity, Data)` public static
- `showMultiModulePopUpDialog(Activity, Data)` private static
- `showOnePassLoginDialog(Activity, Data)` private static
- `checkIsLoginDialog(Data)Z` private static

当前 `AdMiscHooks.installLaunchDialog()` 分别跳过 `showCompactDialog` / `showPictureDialog(3)` / `showSinglePicDialog` / `showMultiModulePopUpDialog`，保留一键登录与 `showDialog` 的分发逻辑。

### AD-03 上报与外跳

| 挂载点 | 结果 |
|---|---|
| `AdCloudReportTask.execute()Z` | ✅ 存在（314 条指令） |
| `StartAppHelper$b.startApp(Activity,Intent,Listener,Z)Z` | ✅ 存在，4 参 |
| `AdExposureDeeplinkPreRequestTask.init()` | ✅ 存在 |
| `AdExposureDeeplinkTask.init()` | ✅ 存在 |

**AD-03 结论：可用。**

### AD-04 搜索广告

`RNSearchAdViewManger` 里**没有任何返回 View 的无参方法**。真实入口：
- `showAdLargeView(RNSearchAdView, Ad, I, String)` private
- `showAdMediumView(...)` private
- `hideAllViews()` private
- `createViewInstance(ThemedReactContext)` protected → 返回 RNSearchAdView

已实装：hook `showAdLargeView` / `showAdMediumView`（均返回 void，直接跳过），保留 RN 侧正常的
`createViewInstance`。**不要**用 `new View(context)` 顶替 `createViewInstance` 的返回值：它声明返回
`RNSearchAdView`（另有同名的 PUBLIC BRIDGE SYNTHETIC 重载返回擦除后的 View），调用方会按声明类型
checkcast；而且原方法还负责设置 `mEmitter`、订阅 ViewModel 的 LiveData、写入 `mViewRef`，跳过它会让
后续 `setExtraParams` / `hideAllViews` 拿到空字段。

另外 DEX 里确认有三种独立搜索广告卡片，不经过 Manager 上述两个展示方法：

| 卡片 | 实际绑定入口 | 处理 |
|---|---|---|
| `SearchAdItemClickStayView` | `a(Ad, int, boolean, Function1, Function1)V` | 跳过绑定 |
| `SearchAdItemClickStayMediumView` | 同上 | 跳过绑定 |
| `SearchAdItemLpRtViewV1` | `g(Ad, int, Function1)V` | 跳过绑定 |

这三个方法都会将广告卡片设为可见并写入广告素材/点击行为；搜索广告开关现已一并拦截，仍保留 RN 容器初始化。

### AD-05 预加载

| 类 | 结果 |
|---|---|
| `AdColdBootEntranceTask.init()` | ✅ 存在（41 条指令） |
| `PodcastRewardAdTask.init()` | ✅ 存在（15 条指令） |
| `APreloadRecommendViewTask.init()` | ✅ 存在（6 条指令） |

**AD-05 结论：可用。**

### AD-06/07 信息流与评论

`Banner.isAdBanner()Z` ✅ 存在；当前由 `AdMiscHooks.hookBanner()` 安装一次，供信息流和评论广告共用。

---

## UI 精简

### UI-01 更新弹窗

`CMUpdateConfig` 只有 8 个方法，**全部是查询或跳转**：
- `hasNewVersion()Z` public static
- `getLatestVersionName()String` public static
- `getDefaultDownloadUrl()String` public static
- `cmUpdateConfig(v)d` public static
- `updateConfig(v)d` public **实例**
- `checkNewVersion(Context, w, d)` public **实例**
- `getPreferences(Context)` private

当前 `UiHooks.installUpdate()` 已 hook `CMUpdateConfig.hasNewVersion()` → false，并以 `appupdate.d.D()` / `I()` / `C()` 兜底阻止强更与弹窗；这些挂点均为本 APK 中的真实方法。

### UI-02 启动延迟

`StartTimeHandler` 暴露 `isNeedDelayStart()` 和多个延迟 getter；当前实现使用已在 9.5.81 DEX 中确认的 `MainActivity.isNeedDelay()Z` 实例门控，方法体转调混淆方法 `Hf()`。`UiHooks.installStartupDelay()` 将其置为 false，避免依赖同包调用链中的内部 getter。

### UI-03 首页模块

| 挂载点 | 结果 |
|---|---|
| `MixContainerData.getBlockCodeOrderList()String` | ✅ 存在 |
| `MixContainerData.getResources()List` | ✅ 存在 |
| `DiscoveryBlockData.getBlockList()List` | ✅ 存在 |

**UI-03 结论：坐标和设置链路均已接通。美化页提供 blockCode 输入项，安装时通过 `getHomeBlocksFilter()` 生成 hideSet。**

### UI-04 顶部频道

| 挂载点 | 结果 |
|---|---|
| `dr.h.T0(List)V` | ✅ 存在，字节码确认 |
| `HomeTopTabInfo.getCanDelete()Boolean` | ✅ 存在 |
| `HomeTopTabInfo.getCanDrag()Boolean` | ✅ 存在 |

**UI-04 结论：坐标正确。当前 `UiHooks.install()` 从 `getTopChannelsKeep()` 读取 keepSet，美化页提供对应输入项。**

### UI-07 引导

`PushGuideHintView.maybeDisplayHint(AbsHintContainer, a, r)` ✅ 存在，public。

**UI-07 结论：可用。**

---

## 隐私保护

### PV-01 OAID

| 挂载点 | 结果 |
|---|---|
| `MusicOaidUploadManager.u()V` | ✅ public static final |
| `MusicOaidUploadManager.p(String)V` | ✅ private |
| `MusicOaidUploadManager.r(String)V` | ✅ private |
| `MusicOaidUploadManager.v(String)V` | ✅ private |
| `MusicOaidUploadManager.o(String)V` | ✅ public static final ← **真正的入口** |
| `AdOaidUploadTask.init()V` | ✅ 存在（8 条指令） |

**当前状态：已实现。** `PrivacyHooks.installOaid()` 优先跳过 `o(String)`，并保留 `v/p/r(String)` 与 `u()` 作为兜底。

### PV-02 日志写盘

`NeedLogToFileTask.init()V` ✅ 存在。

### PV-04 APM / PV-05 统计

`StatisticImpl` 方法全部存在：
- `logApm(fastjson.JSONObject)` ✅ public
- `forceApmUpload()V` ✅ public
- `forceUpload()V` ✅ public
- `logMonitor(...)` / `logRealTimeMonitor(...)` ✅ public

**当前状态：已处理。** `logApm` 用参数类型名匹配 `com.alibaba.fastjson.JSONObject`，不依赖 `org.json.JSONObject`。

### PV-05 监控开关

`LogMonitorConfigManager.b()Z` ✅ public static final。

---

## 当前实现状态（2026-12-24）

- AD-02：四种运营广告弹窗入口已分别 hook，登录弹窗保留。
- AD-04：Manager 大/中卡片与三种独立搜索广告卡片均按各自绑定入口跳过；RN 容器照常初始化。
- AD-09：音频贴片使用启动入口与播放状态方法处理，不替换不存在的 View getter。
- UI-01 / UI-02：更新弹窗和启动延迟分别落在已验证的真实方法上。
- UI-03 / UI-04：首页模块、顶部频道和底栏保留清单均有设置输入项并读取对应 key。
- PV-01：OAID 上传入口 `o(String)` 已拦截，并保留底层兜底。
