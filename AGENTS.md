# SlimefunHelper 插件开发约定

本仓库是 SlimefunHelper 的 Fabric 插件示例。新增或修改功能时，优先沿用本目录现有实现、父目录插件示例及当前依赖版本的宿主 API。改动应集中在插件自身的 Java 源码和资源中，避免无关重构、跨模块修改或引入平行机制。以下 API 写法为当前版本参考；实现行为以实际源码为准。

## 1. 语言文件与配置路径

- 语言资源位于 `src/main/resources/assets/slimefunhelper/lang/<locale>.json`，如 `en_us.json`。遵循宿主约定：`en_us.json` 的翻译值使用中文，不按文件名推断翻译语言。
- `widget.click-gui.module-name.*` 模块标题和 `module-toggle.*` 模块列表名称使用英文；其他面向用户的文本（含 `.tooltips`、设置说明、分组标题及提示）使用中文。
- 语言文件必须为无注释的合法 JSON。所有实际展示给用户的模块、设置和分组均应有翻译，不显示原始键名；不要求为未展示的内部配置添加无意义翻译。
- 普通配置项的翻译键采用 YAML 中从根到该项的点分路径。例如 YAML 中 `example-module.enable` 对应语言键 `example-module.enable`；配置分组标题使用 `config.index.<路径前缀>`。
- Click GUI 模块标题使用 `widget.click-gui.module-name.<ModuleGroup 名>.<BaseModule 名>`，名称大小写 和 `BaseModule.super("...")` 完全一致；提示使用相同键加 `.tooltips`。

## 2. 插件入口、配置与模块注册

- 插件入口实现 `SlimefunHelperPlugin`，在 `fabric.mod.json` 的 `entrypoints.slimefunhelper` 中登记。`fabric.mod.json` 的 `id`、`MOD_ID` 与 `getPluginId()` 一致；`getContainer()` 使用该 ID 从 Fabric Loader 获取容器。
- 插件主类显式重写 `getMinimumVersion()`，使用 `me.matl114.versioned.ModVersion`（如 `ModVersion.parse("1.2.1.1")`）声明宿主 Mod 的最低版本，而非 Minecraft 版本。保持与实际使用的宿主 API 相符，不因无关修改随意提高版本要求。
- 按生命周期组织入口回调：`onConfigBootstrap()` 加载插件运行时 YAML；`onListenerBootstrap()` 仅初始化必须先于模块注册运行的插件级监听或者自定义的事件管线；`onModuleBootstrap()` 注册模块组与模块工厂；`postInitialize()` 处理需要在常规 bootstrap 后运行的初始化。
- 配置模板放在 `src/main/resources`，通过 `ConfigLoader.loadRuntimeConfig("文件名.yml", "配置显示名")` 加载, 调用`.markForSave()`以注册自动保存服务。调用 `registerConfig(config)`以将config添加至全局注册表。
- 模块继承 `BaseModule` 并在构造器调用 `super("模块名")`。在 `onModuleBootstrap()` 中创建 `ModuleGroup`，通过 `group.registerFactories(manager -> new SomeModule().register(manager))` 注册模块，最后调用 `registerModuleGroup(group)`。**保留工厂式注册，以便模块重载时创建新实例；不要改成注册预先创建的单例。**
- 允许向本体或者其他依赖中的ModuleGroup通过registerFactories注册模块工厂, 以向其添加模块。

## 3. BaseModule 生命周期与监听器

- `BaseModule` 的 `onCreate()` 调用 `registerAll()`；模块注册相关的监听器、命令和回调优先在 `registerAll()` 中建立，重写时先调用 `super.registerAll()`。
- 模块事件通过 `registerListener(ListenerPoint<W>, Consumer<W>)` 或适用的 `Runnable` 重载注册；可按需指定优先级，`Runnable` 重载还支持 `ignoreCancelled`。处理器类型应与事件通道匹配。
- 使用 `registerListener(...)` 而非直接向全局事件通道注册模块监听器。
- `onEnableModule()` / `onDisableModule()` 用于启停状态相关行为，可能在未进入世界时调用；访问 `mc.player`、`mc.world` 前检查状态（可参考 `checkNull()`）。不要将一次性监听器注册放在启用回调中。
- 重写 `onCreate()`、`onRemove()` 等具有基类生命周期职责的方法时，调用对应的 `super` 方法；不要绕过基类的注册、解绑和清理逻辑。`register(ModuleManager)` / `unregister(ModuleManager)` 已由基类提供，优先通过注册工厂及管理器管理模块。
- 配置值变更监听、验证器、快捷键和命令可通过基类 Builder、`registerCommand(...)`、`registerAsSubCommand(...)`、`registerCommandBootstrap(...)` 等接口管理，遵循模块销毁时统一清理的机制；不要额外维护无必要的静态回调引用。

## 4. 设置与快捷键 API

- 使用 `makePath(config, "功能路径")` 构建 `ModulePath`，通过 `path.add(...)` / `path.addEnable()` 衍生配置项；配置引用路径、YAML 键及对应翻译键保持一致，代码默认值与 YAML 默认值一致。
- 使用 `flagBuilder(...)`、`intBuilder(...)`、`doubleBuilder(...)`、`builder(path, Type.class)` 等 typed Builder 创建配置引用，最终调用 `build()`。设置引用通常声明为模块字段，如 `FlagRef`、`IntRef`、`DoubleRef`、`KeyBindRef`。
- 使用 `bindFlag(FlagRef)` 将模块启停状态绑定到开关；如需快捷键，`toggleHotkey(...)`，或在需要模块列表入口时使用 `moduleEntry(hotkeyPath, defaultValue, togglePath)`。
- 使用 `hotkey(...).registerHotkey(...)` 将一个快捷键绑定到指定方法的执行上
- Builder 支持按需使用 `defaultValue(...)`、`validator(...)`、`updateListener(...)`、`listValidator(...)`，以及 GUI 相关的 `show(...)`、`showConfig()`、`hideConfig()`、`experimental()`；这些设置和回调由模块管理，不需重复实现生命周期清理。
- 日志与提示可复用 `log(...)`、`logSub(...)`、`logI18N(...)`、`logI18NSub(...)`；面向用户的可翻译文本优先使用语言键。

## 5. GUI、资源与兼容性

- GUI 优先复用宿主的 GenericScreen、DrawableWidget、ElementHandler、`ElementFactory` 等组件和生命周期；模块自定义设置界面可使用 `addCustomWidgets(...)`，通用配置编辑器可参考 `createRefEditor(...)`。不要为普通界面另建不兼容的输入或绘制入口。
- 标准 HUD/2D 渲染优先使用宿主统一模块接口及渲染上下文（适用时参考 `IRender2DModule`、`IRender2DColoredModule`）；天空、着色器、后处理等特殊效果可按需求独立实现。

## 6. 实现与调查原则

- 新增模块时遵循完整的配置、翻译、注册和生命周期约定；修改已有模块时只更新受影响的实现及资源。
- 已知路径或符号时直接阅读相关源码；未知时再做有针对性的搜索。优先调查当前实现、调用关系和实际依赖，不进行无关仓库扫描。