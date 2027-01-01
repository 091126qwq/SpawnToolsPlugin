# SpawnTools —— SlimefunHelper 插件

Fabric 插件，通过 SlimefunHelper 的 `slimefunhelper` 入口点注册运行时配置与模块。

本插件将长期支持 1.21.11、1.21.4

同时也支持 1.21.8、1.21.1

26.3、26.1、1.21.8 的 SlimefunHelper 仓库: [SlimefunHelper-Backport](https://github.com/SlimefunHelperDev/SlimefunHelper-Backport)

大部分 `README.md` 由 Deepseek-V4.1-Flash 撰写。

## 结构与行为

- Fabric 通过 `slimefunhelper` 入口点加载 `me.awa091126.spawntools.SpawnToolsPlugin`，插件 ID 为 `spawntoolsplugin`。
- 配置初始化阶段加载 `lavacaster.yml`、`autoportal.yml`、`grimghostblock.yml`，标记为自动保存配置并注册到全局配置管理。
- 模块初始化阶段注册名为 `SpawnTools` 的模块组，并用工厂创建 `LavaCaster`、`AutoPortal`、`GrimGhostBlock`，支持模块重载时重新创建实例。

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

## AutoPortal

在玩家面向的方向前方自动放置下界传送门黑曜石框架，完成后自动用打火石点燃。

### 配置

配置位于 `autoportal.yml`：

| 配置路径                             | 默认值               | 说明                                       |
|----------------------------------|-------------------|------------------------------------------|
| `autoportal.enable`              | `false`           | 模块总开关，同时绑定模块启停状态                         |
| `autoportal.hotkey`              | 空                 | 开关快捷键                                    |
| `autoportal.ghost-hand-mode`     | `MIXED`           | 切换放置/点燃物品时使用的鬼手模式（宿主 `GhostHandMode`）    |
| `autoportal.legal-targeting`     | `DELAY_MOVEMENT`  | 放置与点燃时使用的旋转/交互模式（宿主 `LegalInteractMode`） |
| `autoportal.place-delay`         | `1`               | 放置间隔（刻），范围 1–20                          |
| `autoportal.blocks-per-tick`     | `1`               | 每轮最多放置的黑曜石数量，范围 1–5；多旋转放置保护启用时每刻最多放置 1 个 |
| `autoportal.light`               | `true`            | 框架完成后是否自动使用打火石点燃传送门                      |
| `autoportal.position.left-right` | `-1`              | 相对玩家左右偏移，正数向右、负数向左，范围 -16–16             |
| `autoportal.position.front-back` | `2`               | 相对玩家前后偏移，正数向前、负数向后，范围 -16–16             |
| `autoportal.position.up-down`    | `0`               | 相对玩家上下偏移，正数向上、负数向下，范围 -16–16             |
| `autoportal.size.width`          | `2`               | 传送门内部宽度（框架中间的空格数），范围 2–21                |
| `autoportal.size.height`         | `3`               | 传送门内部高度（框架中间的空格数），范围 3–21                |
| `autoportal.render.enable`       | `true`            | 是否渲染尚未放置的框架                              |
| `autoportal.render.shape-mode`   | `BOTH`            | 渲染模式：`LINE`（边）、`SIDE`（面）、`BOTH`（两者）      |
| `autoportal.render.side-color`   | `#6464FF`，透明度 10  | 框架填充色                                    |
| `autoportal.render.line-color`   | `#6464FF`，透明度 255 | 框架描边色                                    |

### 使用前提

- 背包内至少准备与“缺失的框架方块数量”相等的黑曜石；默认空框架 `2 × 3` 需要 10 个，放在任意栏位即可，模块会自动切换物品
- 传送门默认位于开启时面向方向前方 2 格、左侧 1 格，可再通过 `autoportal.position` 调整偏移
- 偏移后的传送门框架位置可替换、无阻挡
- 启用自动点燃时，背包中需要放有打火石，模块会按鬼手模式切换到主手使用

### 行为说明

- 开启后以玩家当时的位置和朝向为基准，按 `size.width × size.height` 的内部尺寸计算 `2 × (width + height)` 块黑曜石框架的位置，并应用左右、前后、上下偏移
- `size.width` / `size.height` 指框架内部的传送门区域大小；外框比内部宽高各大 2 格，四角不需要黑曜石
- 放置时通过 `InteractionTasks.getPlaceSupportingResult` 选择可用支撑面，并按 `legal-targeting` 模式处理转向与交互
- 当前放置固定启用空气放置（`enableAirPlace=true`）
- 每次放置前会按与玩家的距离排序剩余的框架方块，优先放置较近的方块
- 多旋转放置保护启用时，每 tick 最多放置 1 个方块
- `autoportal.light` 开启时，框架完成后会在框架内所有邻接框架的空气格中选择离玩家最近的点燃位置，并使用背包中的打火石点燃
- 找不到打火石时会在聊天栏提示
- 黑曜石不足、区域被阻挡或已有完整传送门时会在聊天栏提示

## GrimGhostBlock

仅在玩家疾跑时生效：每隔 `delay` 刻检查一次脚下，如果脚下是空气或可替换方块，就从主背包中取出一个完整方块放到脚下，用于疾跑时自动垫脚（建议配合自动疾跑使用）。

### 配置

配置位于 `grimghostblock.yml`：

| 配置路径                    | 默认值     | 说明                       |
|-------------------------|---------|--------------------------|
| `grimGhostBlock.enable` | `false` | 模块总开关，同时绑定模块启停状态         |
| `grimGhostBlock.hotkey` | 空       | 开关快捷键                    |
| `grimGhostBlock.delay`  | `1`     | 两次放置尝试之间的间隔（刻），正整数，最小为 1 |

### 行为说明

- 只在玩家处于疾跑状态时触发，不疾跑时不会放置
- 放置目标是玩家脚下（`playerPos.down()`）的方块，只有该位置为空气或可替换方块时才会放置
- 方块只从主背包（栏位 9–35）中查找，不包含快捷栏和副手；任意“完整方块”（`isFullCube`）类物品都可以使用
- 放置时启用空气放置（`enableAirPlace=true`），使用 `DELAY_MOVEMENT` 合法交互模式
- 通过鬼手（`GhostHandMode.MIXED`）把方块换到主手，放置后恢复原物品并同步背包
- 成功放置后会把间隔计时清零；条件不满足时静默跳过，不会在聊天栏提示
- 关闭模块时会重置间隔计时

## 构建

```bash
./gradlew build
```

产物位于 `build/libs/SpawnToolsPlugin-<version>.jar`。

## 鸣谢

* [SlimefunHelper](https://github.com/SlimefunHelperDev/SlimefunHelper)
* [SlimeExamplePlugin](https://github.com/SlimefunHelperDev/SlimeExamplePlugin)
* [Trouser-Streak](https://github.com/etianl/Trouser-Streak)
* [jeff mod](https://github.com/miles352/meteor-stashhunting-addon)
