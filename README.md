# SpawnTools —— SlimefunHelper 插件

Fabric 插件，通过 SlimefunHelper 的 `slimefunhelper` 入口点注册运行时配置与模块。

本插件将长期支持 1.21.11、1.21.4

同时也支持 26.3、26.1、1.21.8、1.21.1

26.3、26.1、1.21.8 的 SlimefunHelper 仓库: [SlimefunHelper-Backport](https://github.com/SlimefunHelperDev/SlimefunHelper-Backport)

大部分 `README.md` 由 Deepseek-V4.1-Flash 撰写。

## 结构与行为

- Fabric 通过 `slimefunhelper` 入口点加载 `me.awa091126.spawntools.SpawnToolsPlugin`，插件 ID 为 `spawntoolsplugin`。
- 配置初始化阶段加载 `lavacaster.yml`，标记为自动保存配置并注册到全局配置管理。
- 模块初始化阶段注册名为 `SpawnTools` 的模块组，并用工厂创建 `LavaCaster`，支持模块重载时重新创建实例。

## LavaCaster

### 配置

配置位于 `lavacaster.yml`：

| 配置路径                                    | 默认值                       | 说明                                              |
|-----------------------------------------|---------------------------|-------------------------------------------------|
| `lavacaster.enable`                     | `false`                   | 模块总开关，同时绑定模块启停状态                                |
| `lavacaster.hotkey`                     | 空                         | 开关快捷键                                           |
| `lavacaster.check-interval`             | `60`                      | 两次熔岩扫描之间的间隔（刻），范围 15–12000                      |
| `lavacaster.check-chunk-radius`         | `5`                       | **以区块为单位**的扫描半径（1 区块 = 16 格），范围 1–32；只扫描已加载区块   |
| `lavacaster.check-bottom`               | `50`                      | 扫描的最低 Y 坐标，范围 -64–320；扫描上限是浇筑点的 Y，高于它时按浇筑点 Y 处理 |
| `lavacaster.build-blocks`               | `["dirt", "cobblestone"]` | 垫脚与抬层使用的方块 ID；可省略 `minecraft:` 前缀，为空时无法浇筑       |
| `lavacaster.render.enable`              | `true`                    | 是否在浇筑点绘制方框                                      |
| `lavacaster.render.shape-mode`          | `BOTH`                    | 浇筑点渲染模式：`LINE`（边）、`SIDE`（面）、`BOTH`（两者）          |
| `lavacaster.render.side-color`          | 红色，透明度 10                 | 浇筑点填充色                                          |
| `lavacaster.render.line-color`          | 红色，透明度 200                | 浇筑点描边色                                          |
| `lavacaster.render.new-lava.enable`     | `true`                    | 是否高亮本轮新出现、上一轮没有的熔岩                              |
| `lavacaster.render.new-lava.shape-mode` | `LINE`                    | 新熔岩渲染模式                                         |
| `lavacaster.render.new-lava.side-color` | 黄色，透明度 10                 | 新熔岩填充色                                          |
| `lavacaster.render.new-lava.line-color` | 黄色，透明度 200                | 新熔岩描边色                                          |

### 使用前提

- 开启前把准星指向上表面完整的方块
- 玩家与该方块的高差不能超过 3 格
- 背包中需要有熔岩桶、空桶和水桶，以及 `build-blocks` 里配置的垫脚方块。物品可以放在背包任意位置，模块会自动换到快捷栏使用
- 玩家碰撞箱底部中心需要在支撑方块内，否则抬高时无法放置方块

### 工作流程

| 阶段   | 行为                                                            |
|------|---------------------------------------------------------------|
| 放置熔岩 | 对准浇筑点使用熔岩桶                                                    |
| 等待   | 每隔 `check-interval` 刻扫描一次浇筑点附近的熔岩；连续两次结果完全一致、且浇筑点确实是熔岩时才进入下一步 |
| 冷却   | 收回熔岩 → 在浇筑点放垫脚方块 → 在上一格放水 → 等待约 25 刻后收水                       |
| 抬高   | 两次起跳并在脚下放方块，然后把浇筑点上移 2 格，回到放置熔岩                               |

每完成一层会在聊天栏报告层数和该层耗时(秒)

在关闭时会在聊天栏报告总层数和总耗时(秒)

一般从地表(64 格左右)浇筑到建筑限高需要耗时 14h

3C3U.org 的液体流动半径为 5 区块或 7 区块

### 停止条件

以下情况会先在聊天栏提示原因，然后自动关闭模块：

- 准星没有指向合法的上表面，或与方块的 Y 差超过 3；
- 找不到对应的桶（会提示具体物品名）或垫脚方块；
- 无法放置液体（服务端没有接受这次使用）；
- 无法放置方块（目标位置超出交互距离或被遮挡）。

### 关于扫描

- 扫描以区块为单位，`check-chunk-radius: 5` 会覆盖以浇筑点为中心的 11×11 个区块
- 会排除未加载的区块以及调色板没有熔岩的子区块(Chunk Section)

## 构建

```bash
./gradlew build
```

产物位于 `build/libs/SpawnToolsPlugin-<version>.jar`。

## 鸣谢

* [SlimeExamplePlugin](https://github.com/SlimefunHelperDev/SlimeExamplePlugin)
* [Trouser-Streak](https://github.com/etianl/Trouser-Streak)
