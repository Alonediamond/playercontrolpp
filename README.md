# PlayerControl++

[![Modrinth Downloads](https://img.shields.io/modrinth/dt/playercontrol-plus-plus?logo=modrinth&label=downloads)]([Modrinth](https://modrinth.com/mod/playercontrol-plus-plus))
[![Modrinth Version](https://img.shields.io/modrinth/v/playercontrol-plus-plus?label=version)](https://modrinth.com/mod/playercontrol-plus-plus)

> 纯客户端 Fabric 模组：便捷功能、自动备货、投影建造......当然代价是你需要安装其他可选模组，
> 为**懒人生电玩家**提供大量"**轮椅**"功能。

所有功能默认关闭，每个工具都有自己的入口、开关和热键，统一在游戏内配置界面里管理
（默认 `P` + `C` 打开，也可以从 Mod Menu 进入）。客户端模组，服务端不需要安装任何东西。

## 环境要求

| 运行时        | 参考           |
| ------------- | -------------- |
| Minecraft     | 1.21+          |
| Fabric Loader | 0.19.3+        |
| Fabric API    | 必需（没测过） |
| Malilib       | 必需           |
| Java          | 推荐使用Java25 |
| 环境          | 仅客户端       |

**可选联动**：

- **[Litematica(投影)](https://modrinth.com/mod/litematica)** —— 为投影提供**自动材料备货**功能，融合选区功能增强其他可选联动模组
- **[Mod Menu(模组菜单)](https://modrinth.com/mod/modmenu)** —— 配置界面入口
- **[Chest Tracker(箱子追踪)](https://modrinth.com/mod/chest-tracker-port)** —— **自动材料备货** **必要**前置，借用其容器缓存功能实现自动备货，并增强缓存容器功能
- **[Baritone](https://github.com/cabaletta/baritone)** —— **自动材料备货** **必要**前置，借用其自动寻路、自动挖掘、自动搭建原理图等功能
- **[QuickShulker(快捷潜影盒)](https://github.com/MoRanpcy/quickshulker/)** —— 联动其快捷打开潜影盒的功能，增强自动备货功能使用体验
- **[LitematList](https://modrinth.com/mod/litematlist)** —— 自动备货**追溯原材料并合成**功能**必要**前置

## 功能概览

**独立功能**（每个都可独立开关、配热键）：

| 功能               | 说明                                                         |
| ------------------ | ------------------------------------------------------------ |
| **自动前进**       | 一键持续前进，等于一键帮你按住键盘上的 W                     |
| **快速转向**       | 一键转身，角度可调（默认 180°）                              |
| **路径往返**       | 记录起点、途经点、终点，之后一键自动走完。支持往返 N 次 / 无限循环、可选全程疾跑、卡住会尝试跳跃脱困 |
| **输入录制与回放** | tick 级录制你的移动、视角与左右键操作，随时回放。各个操作均可选是否加入录制 |

**联动功能**：

| 功能                   | 说明                                                         |
| ---------------------- | ------------------------------------------------------------ |
| **自动缓存附近容器**   | 自动打开你伸手可及的所有容器，让ChestTracker模组把内容记下来，无需自己逐个点开 |
| **缓存投影选区容器**   | 联动投影模组框选一个区域，走过去就会自动缓存范围内的容器     |
| **自动填水**           | 自动给投影里"应该有水但还没水"的方块填水，需要确保物品栏有足量水桶 |
| **投影渲染层联动**     | 路径往返一趟自动翻到上/下一层，用于搭配投影使用              |
| **自动材料备货**       | 按投影清单或者自选清单寻找缓存容器、寻路取料；若安装了LitematList后可配置工作方块的位置以便自动合成材料 |
| **手工材料队列**       | 按顺序安排多批新增数量；可直接备成品、先备原料后合成或仅备原料，前批目标累计保留 |
| **建造续料与逐层建造** | 建造暂停缺料时补充散装材料；可选择关闭、逐层向上或逐层向下   |

完整的逐项说明与全部可配置项见游戏内模组配置项详细信息

## 许可

项目主体使用 **MIT license** 。

## 小tips

- 若使用本模组时出现bug或功能建议，请前往GitHub或着本人的B站私信进行反馈`https://space.bilibili.com/478620684`
- 模组功能多数由人工智能实现，但保证提供技术支持与及时反馈



<div>作者 Alonediamond</div>
