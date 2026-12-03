# Stash for Android

**[English](README.md)** | 简体中文

![Platform](https://img.shields.io/badge/Android-14%2B%20(API%2034)-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white)
![UI](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![API](https://img.shields.io/badge/Stash-GraphQL%20%2B%20WS-202B33)

面向自托管媒体库 [Stash](https://github.com/stashapp/stash) 的原生 Android 客户端，基于 Kotlin 与 Jetpack Compose 构建。

*99.99% vibe coded by Gemini 4 Carbon.*

---

Stash 自带的 Web 界面在桌面端足够顺手，但在手机浏览器里翻长图集、刷瀑布流、单手打分或在多个实例之间来回切换时体验并不理想：缩放手势容易与浏览器手势冲突，高分辨率原图缺少针对移动端的预取与解码优先级调度，会话过期重定向在媒体流上也经常出状况。

本项目是一个纯粹的原生客户端：不套壳 WebView，不依赖任何额外服务端插件或中转层，所有查询、筛选、元数据写回与任务订阅均直接对接 Stash 原生接口。

## 界面预览

| 场景列表 | 视频播放与时间标记 | 瀑布流图片 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/zh_01_scenes.jpg" width="260" alt="场景列表" /> | <img src="docs/screenshots/zh_02_player.jpg" width="260" alt="视频播放与时间标记" /> | <img src="docs/screenshots/zh_03_images.jpg" width="260" alt="瀑布流图片" /> |
| **看图器与底部胶片条** | **演员详情联动** | **筛选与预设方案** |
| <img src="docs/screenshots/zh_04_viewer.jpg" width="260" alt="看图器与底部胶片条" /> | <img src="docs/screenshots/zh_05_performer.jpg" width="260" alt="演员详情联动" /> | <img src="docs/screenshots/zh_06_filter.jpg" width="260" alt="筛选与预设方案" /> |

## 功能特性

### 多实例与鉴权
- **多后端管理与热切换**：支持配置任意数量的 Stash 实例（局域网 IP、Tailscale、公网反代域名均可），顶栏胶囊一键切换，各实例连接配置与会话状态相互独立。
- **灵活鉴权方式**：支持 **账号密码**（自动提取并续期 `session` Cookie，针对 `401` 与无后缀媒体路径 `302 -> /login` 自动加锁重登）、**API 密钥**（`ApiKey` 请求头及外部播放器签名参数），同时兼容局域网免密实例。
- **反代与自签名友好**：默认信任系统与用户级根证书，每个实例还可独立配置自定义 HTTP 请求头（如 Cloudflare Access / Basic Auth）以及局域网自签名 TLS 证书信任开关。

### 浏览、检索与同步
- **自定义主导航**：涵盖 **场景**（含片段标记）、**图片**、**图集**、**演员**、**分类**（标签、厂牌、作品集）五大板块，可在设置中自由隐藏不需要的分类或调整底栏顺序。
- **对齐 Web 端的筛选与预设方案**：支持多字段排序、随机种子洗牌（`random_<seed>`）、手气不错随机直达、多维条件组合（整理状态、星级、分辨率、时长、画幅方向、演员/厂牌/标签包含或排除、缺失元数据排查），并直接读写服务端预设筛选方案。
- **详情页联动**：演员、厂牌、标签详情页均支持向上滚动折叠头部信息区、左右滑动切换 `场景 / 图集 / 图片` 子列表，且子列表同样具备独立搜索、筛选与随机能力。
- **静默差量同步**：实时订阅服务端任务与扫描完成事件；当你在看图页或详情页修改整理状态、评分，或后端插件触发联动更新后，返回列表时会静默完成差量刷新，不弹出打断视线的顶部刷新转圈。

### 看图与图集阅读
- **插队优先解码调度**：硬件解码池为当前可见页预留直通槽位，正在进行的原生解码任务不会被强行打断，但当前页始终优先插队获取带宽与解码器；待当前图上屏后，后台才按阅读顺序依次预取后续 `1~5` 张原图（支持仅 Wi-Fi 预加载策略），滑向半途下载中的预载图时直接复用同一条连接。
- **手势与阅读模式**：支持从左到右、从右到左（日漫）、垂直连续条漫三种模式；内置内容边界感知的双指缩放与双击焦点放大、放大状态边缘无缝交接翻页、左右边缘单手点按翻页、实体音量键翻页及下拉关闭。
- **底部无限胶片条与快捷操作**：底部缩略图胶片条支持随滚动自动跨页加载；顶栏外置一键整理开关，底栏提供三态半星快捷打分（满星 -> 半星 -> 清除）、长按防误触确认的计数器、图集章节跳转、Ultra HDR 广色域显示（Android 14+）及原图一键保存相册。

### 视频播放
- **原生 Media3 播放器**：基于 ExoPlayer 支持原画直连与自适应流无缝切换；封面与画幅比例严格以实际解码帧为准，竖屏或特殊比例视频自动居中并辅以高斯模糊背景，同时提供铺满裁切切换与按视频横竖比例自动定向的全屏模式。
- **播放交互与记录回传**：支持左右双击快进退、长按 `2.0x` 临时倍速、倍速菜单、场景时间轴标记点按跳转、断点续播、播放时长与次数自动同步回服务端，以及一键移交外部播放器（MPV、VLC 等）。

### 隐私与维护
- **本地隐私保护**：支持系统生物识别或锁屏凭据应用锁、最近任务缩略图遮蔽与防截屏（`FLAG_SECURE`）、列表一键全局模糊（隐私防窥模式），以及本地配置导入导出。
- **服务端控制台**：查看媒体库统计、系统版本与日志，远程触发扫描、生成、自动标签、数据库清理优化，并实时监控或中止后台任务队列。
- **原生双语界面**：采用标准 Android `strings.xml` 资源与原生应用级语言配置（`LocaleManager` / `locales_config`），支持简体中文与英文切换或跟随系统。

## 架构与设计取舍

- **为什么最低版本定在 Android 14 (`minSdk 34`)**：直接依赖系统现代图形栈，包括原生 `ImageDecoder`（在解码头回调阶段直接拿到自动应用 EXIF 旋转后的精确尺寸与 `ALLOCATOR_HARDWARE` 硬件位图，规避传统 `BitmapFactory` 的旋转错位与 Java 堆内存抖动）、Ultra HDR 广色域渲染，以及无需旧版兼容层的原生高斯模糊。
- **稀疏字段元数据更新**：Stash 后端 `changeset_translator.go` 对更新入参区分“字段未传（保留原值）”与“显式传 `null`（清空字段）”，客户端所有修改接口均按需构造最小 JSON 变更集，避免意外覆盖服务端已有元数据。
- **代码目录结构**：

```text
app/src/main/
├── res/
│   ├── drawable/       # 本地提取的矢量图标资源与 Stash 官方自适应启动图标
│   ├── values/         # 默认英文字符串与主题资源
│   ├── values-zh/      # 简体中文字符串资源
│   └── xml/            # 网络安全、备份规则与原生多语言配置 (locales_config)
└── java/wtf/x/android/stash/
    ├── core/
    │   ├── media/      # 插队优先解码器、单飞下载复用、看图预加载器、系统相册导出
    │   └── util/       # 应用语言管理、协程取消安全封装、时长/体积/分辨率格式化工具
    ├── data/
    │   ├── local/      # DataStore 多实例档案与偏好持久化、配置备份导入导出
    │   ├── model/      # 领域模型、筛选条件模型、服务端配置 DTO
    │   ├── network/    # 动态鉴权客户端、GraphQL 客户端、Filter 转换器、WebSocket 订阅
    │   ├── paging/     # 通用分页数据源
    │   └── repository/ # 仓库层、看图会话状态、变更版本号广播
    ├── di/             # Hilt 依赖注入模块
    └── ui/
        ├── components/ # 顶栏、媒体卡片、底部抽屉、筛选面板、可折叠详情页容器、三栏子列表
        ├── navigation/ # Type-Safe Navigation Compose 路由与自适应底栏骨架
        ├── screens/    # 场景/播放器、图片/看图器、图集、演员、分类、首次引导、设置与控制台
        └── theme/      # Material 3 动态取色与纯黑深色主题
```

## 安装与从源码构建

预编译安装包可直接前往 [GitHub Releases](https://github.com/xWTF/stash-android/releases) 下载。所有由 GitHub Actions 构建的 APK 均附带 SLSA 构建溯源签名（Artifact Attestation），可通过 GitHub CLI 校验产物来源：

```bash
gh attestation verify stash-android-<tag>.apk --repo xWTF/stash-android
# 或使用随附的 .sigstore.json 证书包离线校验：
gh attestation verify stash-android-<tag>.apk --repo xWTF/stash-android --bundle stash-android-<tag>.apk.sigstore.json
```

### 环境要求
- **JDK**: 21
- **Android SDK**: `compileSdk = 37`（最低支持 Android 14 / `minSdk = 34`）
- 仓库自带 Gradle Wrapper（`9.7.1`），无需手动安装 Gradle。

### 编译命令

```bash
# 构建日常开发 Debug 安装包
./gradlew assembleDebug

# 构建开启 R8 优化与资源裁剪的 Release 安装包（CI 发布同款）
./gradlew assembleRelease
```

Windows PowerShell 下将 `./gradlew` 替换为 `.\gradlew.bat` 即可。生成的 APK 位于 `app/build/outputs/apk/`。

> 注：仓库内置了公开的 AOSP 通用签名密钥（`app/signing/aosp-testkey.p12`），本地编译与 GitHub Actions 构建产物签名一致，支持跨版本直接覆盖安装；如需使用私有证书分发，可在本地替换签名配置（私有 `*.jks` / `*.keystore` / `*.p12` 已加入 `.gitignore`）。

## 隐私与免责声明

- 本应用不包含任何统计埋点、崩溃上报或第三方云服务，所有网络请求仅发生在你的设备与你自行配置的 Stash 服务器之间。
- 本项目为独立的第三方开源客户端，与 [stashapp/stash](https://github.com/stashapp/stash) 官方团队无隶属关系。
