# AOSP OpenAlive

基于 [Maga-King/OpenAlive](https://github.com/Maga-King/OpenAlive) 的独立适配项目，将 Alive 壁纸接入 Android 17 类原生系统。当前发布版本为 **0.4.43-preview**（与参考项目 versionName 一致，独立 versionCode 为 **74**），应用 ID 为 `org.aliveclean`。

保留魅族照片／留光、动态壁纸（含“白”）、Vivo Alive 和六款小米超级壁纸。AOSP 接入沿用系统息屏与锁屏时钟，不额外绘制时钟。CleanWallpaper 共用亮灭屏交接、竖屏渲染输出和横竖屏切换恢复；息屏主体保留各场景默认水平位置，只跟随系统时钟的垂直位移，中心限制在屏高 35%–65%，不新增移动定时器。

系统壁纸预览读取已应用配置，应用内编辑保留独立草稿。各类场景共用真实桌面帧取色；照片按可见裁切范围解码。已应用的 CleanWallpaper 配置与私有素材支持 Direct Boot，重启后首次解锁前可读取。

## 安装与使用

需要 Root 和 LSPosed。启用模块，勾选“系统框架”（`android`）和“系统界面”（`com.android.systemui`），重启后在应用中选择并应用壁纸。ColorOS 额外勾选“壁纸与个性化”（`com.oplus.wallpapers`）。使用系统设置开启 AOD。

Android 17 接入包含 PixelOS、LineageOS 24.0 与 PixelUI QPR2 的历史接口兼容，详见[兼容边界](docs/aosp-compatibility.md)。选择、用户、显示和认证状态均由系统决定，接入失败恢复原生。小米独立引擎不使用 CleanWallpaper 的 AOSP 亮灭屏交接；ColorOS 锁屏编辑器扩展字体不属于 AOSP 接入。

## 编译与来源

[编译说明](BUILD.md) · [版本说明](docs/release-notes.md) · [项目仓库](https://github.com/AIXINJUELUOAI/AOSP-OpenAlive-)

构建与主机检查不代替各 ROM 的视觉、功耗和恢复验收。本分支保留原项目 ColorOS 路径，新增 AOSP 代码来自 NativeComplements 的历史实现；具体来源见 `app/assets/licenses/nativecomplements/NOTICE`。

自实现代码沿用 [MIT](LICENSE)；移植代码保留 Apache-2.0 声明。官方 UI、字体、壁纸、模型及效果素材适用各自声明，不属于项目 MIT 授权，详见[第三方资源说明](THIRD_PARTY.md)。
