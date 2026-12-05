# SpawnTools —— SlimefunHelper 插件

面向 Minecraft 1.21.11 的 Fabric 插件，通过 SlimefunHelper 的 `slimefunhelper` 入口点注册运行时配置与模块。

`LavaCaster` 模块由 Deepseek 从 Meteor 插件中移植。

## 结构与行为

- Fabric 通过 `slimefunhelper` 入口点加载 `me.awa091126.spawntools.SpawnToolsPlugin`，插件 ID 为 `spawntoolsplugin`。
- 配置初始化阶段加载 `lavacaster.yml`，标记为自动保存配置并注册到全局配置管理。
- 模块初始化阶段注册名为 `SpawnTools` 的模块组，并用工厂创建 `LavaCaster`，支持模块重载时重新创建实例。

## LavaCaster

玩家碰撞箱东南两面需要与方块东南两面对齐，岩浆源会放置在 `playerPos.add(2, -1, 2)`

站到固定浇筑点后开启：循环执行“放置岩浆 → 等待岩浆稳定 → 收回岩浆并放水 → 抬高一层”。玩家 X/Z 坐标变化时会重置层数与计时，所以先站好位置再开启模块。

配置位于 `lavacaster.yml`：

| 配置路径                                                   | 默认值                       | 说明                                               |
|--------------------------------------------------------|---------------------------|--------------------------------------------------|
| `lavacaster.enable`                                    | `false`                   | 模块总开关，同时绑定模块启停状态。                                |
| `lavacaster.hotkey`                                    | 空                         | 开关快捷键。                                           |
| `lavacaster.check-interval`                            | `60`                      | 每隔多少刻检查一次岩浆是否稳定，范围 15–12000。                     |
| `lavacaster.check-radius`                              | `72`                      | 岩浆检查的水平半径，建议与服务器模拟距离（强加载范围）一致，范围 16–1024。        |
| `lavacaster.check-bottom`                              | `50`                      | 检查岩浆的最低 Y 坐标，范围 -64–320；高于玩家 Y 时按玩家 Y 扫描。        |
| `lavacaster.build-blocks`                              | `["dirt", "cobblestone"]` | 垫脚与抬层使用的方块 ID 列表，支持省略 `minecraft:` 命名空间；为空时无法浇筑。 |
| `lavacaster.render.enable`                             | `true`                    | 是否在目标浇筑位置绘制方框。                                   |
| `lavacaster.render.shape-mode`                         | `BOTH`                    | 浇筑点渲染模式：`LINES`、`SIDES` 或 `BOTH`。                |
| `lavacaster.render.side-color` / `line-color`          | 红色                        | 浇筑点填充色与描边色（含透明度）。                                |
| `lavacaster.render.new-lava.enable`                    | `true`                    | 是否高亮本轮新出现的岩浆。                                    |
| `lavacaster.render.new-lava.shape-mode`                | `LINES`                   | 新岩浆渲染模式。                                         |
| `lavacaster.render.new-lava.side-color` / `line-color` | 黄色                        | 新岩浆填充色与描边色（含透明度）。                                |

枚举与颜色项由代码给出默认值，首次运行后写回配置文件。

## 构建

```bash
./gradlew build
```

产物位于 `build/libs/SpawnToolsPlugin-<version>.jar`。

## 插件开发要求

当前插件入口声明的最低运行版本为 SlimefunHelper `1.2.1.1`。开发或扩展插件时，应优先使用 SlimefunHelper `v1.2.2.1` 及以后版本提供的 API，并根据目标宿主版本核对实际 API 行为。

## 鸣谢
* [SlimeExamplePlugin](https://github.com/SlimefunHelperDev/SlimeExamplePlugin)
* [Trouser-Streak](https://github.com/etianl/Trouser-Streak)
