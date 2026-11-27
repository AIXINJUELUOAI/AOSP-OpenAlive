# Android 17 接入

共用 AOSP 接入，不新增 ROM 产品分支。历史来源为 NativeComplements `163e5c9`，包含 LineageOS 适配 `a2e9d739`、私有 doze 模糊处理 `74359a75`、壁纸选择回退 `d1b9956d` 和 PixelUI QPR2 适配 `9cadafa6`。

| 接入差异 | 独立项目路径 |
| --- | --- |
| LineageOS 的 ConfigurationInteractor / WallpaperRepository 接口类型；PixelOS 实现类型 | AospSystemUi.Access / repositoryField |
| 三种 getIntForUser 参数顺序，包含 LineageOS 名称优先和 QPR2 顺序 | AospSystemUi.Access.setting |
| QPR2 无持久 lockscreenWallpaperInfo 字段；wallpaperChanged 触发后重读系统壁纸 | AospSystemUi.Access.project |
| R8 保留 FlowKt 门面或只保留 ZipKt / ContextKt 文件类 | AospSystemUi.Access |
| shade 根视图、scrim Consumer 类型与实际捕获的 depth 实例 | AospSleepHandoff.Host |
| KeyguardService 匿名类编号变化 | 按已知 sleep / wake 方法发现目标 |
| QPR2 可选 bouncer 与窗口 Lazy | 保留窗口状态和 reveal 根视图校验 |
| doze 实例方法与静态桥；无模糊 setter 时的私有 getter | AospVisualContent / AospDozeBlur |
| 系统壁纸选择器未导出指定组件入口 | AospWallpaperApplyActivity / AospWallpaperAccess |

同一用户、真实调用 UID、已选组件、壁纸 ID、主显示、锁屏和系统 AOD 状态继续约束接入。未知接口保持原生，不通过猜测字段或放宽权限接管。沿用系统时钟，不移植调试追踪器，也不将 trace 的 byte classId 读取误当成功能依赖。

`tools/check_aosp_repository.py` 编译实际 AospSystemUi，在三个独立 JVM 中验证上述仓库构造器、字段类型、Flow 操作符与设置顺序，并检查壁纸切换、关闭 AOD、用户切换中和失效选择的回退。`tools/check_aosp_platform.py` 覆盖实际绑定、模糊、时钟、取色及配置存储代码；构建还执行渲染生命周期与交接检查。

本次兼容核对中，原保存的 PixelUI QPR2 系统档案通过历史固定 ABI 清单 132 项和调用路径 23 项检查，外部 LineageOS 源码快照缺失，该快照检查跳过。宿主夹具及档案检查不等于 Hook 在 ART 安装成功，也不等于各 ROM 实机验收。设备日志与 ROM 档案仅本地保留，不随源码发布。
