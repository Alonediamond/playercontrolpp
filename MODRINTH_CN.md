# PlayerControl++

PlayerControl++ 为生电玩家提供便捷的移动和录制工具。模组基于 Fabric，仅需安装在客户端。各项功能可单独配置开关和热键，自动化功能默认关闭。

默认按 **`P` + `C`** 打开游戏内配置，也可以从 Mod Menu 的模组列表进入。

## 环境要求

| 项目 | 要求 |
| --- | --- |
| Minecraft | `1.21`–`1.21.1`、`1.21.4`、`1.21.6`–`1.21.8`、`1.21.10`、`1.21.11`、`26.1`–`26.1.2`、`26.2`、`26.3` |
| Fabric Loader | 0.19.3 或更高版本 |
| Fabric API | 必需 |
| MaLiLib | 必需 |
| Java | 1.21.x 推荐 Java 25，26.x 需要 Java 25 或更高版本 |

### 可选联动模组

| 模组 | 用途 |
| --- | --- |
| [Litematica（投影）](https://modrinth.com/mod/litematica) | 提供投影、选区和渲染层联动 |
| [Chest Tracker（箱子追踪）](https://modrinth.com/mod/chest-tracker-port) | 记录容器内容 |
| [Mod Menu（模组菜单）](https://modrinth.com/mod/modmenu) | 从模组列表打开配置界面 |

## 功能概览

### 独立功能

| 功能 | 说明 |
| --- | --- |
| **自动前进** | 按一次热键持续前进，效果像一直按住 W |
| **快速转向** | 一键转身，角度可调，默认 180° |
| **路径往返** | 记录起点、途经点和终点，再用热键沿路线行走。支持单程、指定次数往返和无限循环，可开启全程疾跑，卡住时会尝试跳跃脱困 |
| **输入录制与回放** | 按游戏刻录制移动、视角和左右键等输入，可按类别选择要录制和回放的操作 |

### 联动功能

| 功能 | 所需模组 | 说明 |
| --- | --- | --- |
| **自动缓存附近容器** | Chest Tracker | 自动打开交互范围内可缓存的容器，由 Chest Tracker 记录其中的物品 |
| **缓存投影选区容器** | Litematica、Chest Tracker | 用 Litematica 框选区域后，走到容器附近即可自动缓存其内容 |
| **自动填水** | Litematica | 按投影给应含水的方块填水，使用前请在物品栏备好水桶 |
| **投影渲染层联动** | Litematica | 每走完一趟路线，按设定向上或向下切换投影的显示层 |

各项功能的操作说明与完整设置可在游戏内配置界面查看。

## 许可

PlayerControl++ 由 Alonediamond 开发，项目主体采用 MIT 许可证。

## 反馈与支持

可以在 GitHub 反馈问题或提出功能建议，也可以通过 B 站私信联系我。[GitHub](https://github.com/Alonediamond/playercontrolpp) · [B 站](https://space.bilibili.com/478620684)

本模组的大部分功能借助 AI 实现。我会提供技术支持并及时回复反馈。
