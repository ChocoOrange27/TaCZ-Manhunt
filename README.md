# TaCZ Manhunt 0.2.0

Minecraft Java 1.21.1 · NeoForge 21.1.268 · TaCZ 1.2.0-hotfix2 · Java 21

**按 B，选阵营和配装，准备。** 管理员点「开始追杀」。默认开局已有满弹主武器、60 发备用弹、食物、工具和方块。逃亡者先走，猎人追踪延迟信号。把时间撑完或者亲手击杀末影龙，逃亡者获胜。最后一名逃亡者被淘汰，猎人获胜。

## B → 对局设置

大厅和结算页中，房主或 OP 可以在 **对局、复活、战斗、追踪、经济、补给** 六组中修改 54 项规则。保存到服务端后全员重新准备。战中锁定，普通玩家随时可读。0.2.0 使用新网络协议，请两端一起升级。

![对局设置界面](docs/screens/12-rules.png)

- **公平开局**　在补给页切换为 Glock 17、M1911 或统一长枪。两队枪型、物资和起始 CP 相同。选用传统追踪时猎人另有专属指南针。手枪局默认追杀开始 60 秒后才能从商店购买主武器。[设置截图](docs/screens/31-glock-settings.png) · [统一配装大厅](docs/screens/32-glock-lobby.png) · [手枪实机](docs/screens/33-glock-hud.png)
- **经典追杀**　在追踪页开启「传统追踪指南针」，关闭「延迟定位信号」。按 F 换到主手，对空右键切换同维度目标。可设 1–60 秒刷新。
- **给逃亡者一次反击机会**　在复活页把逃亡者生命次数从 1 改为 2。0 表示不限复活次数。两队掉落、等待、保护可分别设置。
- **更改节奏**　选标准、快攻、长局或硬核预设，或者直接输入 HP 和追杀秒数。默认仍为 100 HP 和 TaCZ 原伤害。

[54 项设置和玩法组合](docs/SETTINGS.md) · [玩法预设](docs/screens/13-presets.png) · [复活规则](docs/screens/24-respawn.png) · [死亡掉落](docs/screens/24b-drops.png) · [追踪方式](docs/screens/25-tracking.png) · [复活倒计时](docs/screens/26-down.png)

## 先把游戏跑起来

- **玩家**　把 `dist/0.2.0/TaCZ Manhunt-0.2.0.mrpack` 拖入支持整合包安装的 PCL 主窗口。选择新实例，使用 Java 21。整合包已带官方 TaCZ 和附属模组。详见[客户端安装与按键](docs/CLIENT.md)。
- **房主**　将 `dist/0.2.0/TaCZ Manhunt-Server-0.2.0.zip` 解压到空目录，Windows 使用 `Start.bat`，Linux 使用 `sh start.sh`。首次启动生成 EULA 文件后停止。房主自行阅读并决定是否接受。默认启用正版验证和白名单，控制台逐个执行 `whitelist add 游戏名`，再执行 `op 房主名`。详见[服务端、备份与换图](docs/SERVER.md)。
- **已有匹配环境**　客户端与服务端各自的 `mods/` 放入 `taczmanhunt-0.2.0.jar` 和相同的官方 TaCZ。使用整合包时无需重复放置。
- **存档**　请使用专用小游戏世界。结算恢复玩家赛前物品和状态，世界里的箱子、掉落物与地形会保留。同图续局时复活点附近的旧物品可能被自动拾取。想要全新的对局，在停服后用 `java Arena.java new` 先备份再切换到新世界。保留旧图。

客户端与服务端包由本地构建生成，未纳入 Git。源码归档内的说明指向同一批次交付的 `dist` 文件。

## 第一局建议

![统一 Glock 17 开局的游戏实机画面](docs/screens/33-glock-hud.png)

用 1 名逃亡者对 1–2 名猎人。默认先行 30 秒，再追杀 20 分钟。每多一名猎人，逃亡者增加 5 秒和 15 CP，最多补偿 4 人。开局无需挖矿。突击手的水桶适合下山，侦察兵的末影珍珠方便越过河谷，支援手的金苹果可在交火间隙吃掉。

猎人看到的是每 20 秒更新的旧信号，落后 6 秒，只精确到区块中心。长距离追赶时，脱战猎人获得 18% 加速。逃亡者可在路口花 45 CP 投放一次诱饵，下次信号会指向这个路口。想反打，可以绕到路口侧面的高地。猎人阵亡后等待 15 秒复活，掉少量 CP，保留身上的枪。

参赛者默认 100 HP，沿用 TaCZ 原有伤害、爆头和护甲判定。B 面板可以买枪、配件、弹药、食物和其他物资。卖原木和矿物、打怪、击杀对手都有 CP，另有低额定时收入。弹药耗尽可申请救济。详细数值见[平衡依据](docs/BALANCE.md)与[默认配置](server/config/taczmanhunt-server.toml)。

[大厅截图](docs/screens/01-lobby.png) · [100 HP 战斗界面](docs/screens/05b-hud.png) · [弹药页](docs/screens/03-ammo.png) · [物资页](docs/screens/08-live-gear.png) · [猎人胜利](docs/screens/06-results.png) · [逃亡者胜利](docs/screens/10-runner-win.png)

截图来自自动化场景，部分轮次使用缩短的计时，手枪局测试曾把起始点数设为 200 CP。发行版以随包配置为准。

## 验证状态

本地已运行 490 项纯 Java 规则断言、真实 Minecraft 客户端与模拟玩家的集成测试、两个分发包的解压及哈希复核、Windows 独立服到 EULA 的启动检查和离线换图测试。独立服进入世界、真人跨机器对战、PCL 窗口拖入、Linux/NAS 实际启动、跨维度追击与击杀末影龙尚待验证。详见[测试场景与复现步骤](verification/README.md)。

## 源码与构建

- 发行 JAR 来自 [Build.ps1](tools/Build.ps1)。准备 JDK 21 和仅装有上述版本的完整 NeoForge 客户端游戏根目录，其中应包含 `libraries/`。从客户端包的 `overrides/mods/` 提取官方 TaCZ JAR 放到 `libs/official/`。脚本直接使用指定实例中的 NeoForge 和 Minecraft 映射库，不会向实例写文件。构建输出为 `build/libs/taczmanhunt-0.2.0.jar`。
- 另附 [1.21.1 ModDevGradle MDK](https://github.com/NeoForgeMDKs/MDK-1.21.1-ModDevGradle) 的 Wrapper 和开发配置。可在 JDK 21 下尝试 `./gradlew build`，Windows 使用 `gradlew.bat build`。优先使用本地 TaCZ，否则从 Modrinth Maven 解析。当前环境两次访问 Gradle 分发站点均超时，未验证该入口。不要将两种方式产出的 JAR 同时安装。
- `tools/Pack-Server.ps1` 的 Runtime 参数指向由 [NeoForge 安装器](https://neoforged.net/) 的 `--installServer` 生成的根目录。可直接使用本地服务端包解压后的目录。仅打包 Win/Linux 参数中需要的库、服务端补丁、配置、脚本、说明及两个指定模组，不收集任何存档或账号文件。

```powershell
# 在项目根目录用 PowerShell 7 执行，按实际安装位置修改路径。
$env:JAVA_HOME = 'C:\Java\jdk-21'
./tools/Build.ps1 -Instance 'D:\Minecraft\Manhunt'
./tools/Pack-Client.ps1 -Mod build/libs/taczmanhunt-0.2.0.jar -Tacz libs/official/tacz-neoforge-1.21.1-1.2.0-hotfix2.jar -Output 'dist/0.2.0/TaCZ Manhunt-0.2.0.mrpack'
./tools/Pack-Server.ps1 -Runtime 'D:\Minecraft\Server'
```

## 维护索引

| 位置 | 职责 |
| --- | --- |
| [Setting](src/main/java/dev/manhunt/Setting.java) 与 [RulesConfig](src/main/java/dev/manhunt/RulesConfig.java) | 界面、网络与 TOML 共享参数定义，开局固定本局规则 |
| [Tracker](src/main/java/dev/manhunt/Tracker.java) | 给普通指南针添加持有者标记与水平目标 |
| [Match](src/main/java/dev/manhunt/Match.java) | 单局状态、时间、阵营、击杀结算与经济上限，独立于游戏运行库 |
| [HuntServer](src/main/java/dev/manhunt/HuntServer.java) | 服务器线程上的权限、动作校验、追踪、重连、复活和结算 |
| [PlayerState](src/main/java/dev/manhunt/PlayerState.java) | 玩家赛前快照、配装、位置与属性恢复 |
| [Arsenal](src/main/java/dev/manhunt/Arsenal.java) 与 [Shop](src/main/java/dev/manhunt/Shop.java) | TaCZ API、按枪包构建物品、库存预检、价格和交易 |
| [Manhunt](src/main/java/dev/manhunt/Manhunt.java) 与 [Wire](src/main/java/dev/manhunt/Wire.java) | NeoForge 事件、指令及有长度上限的网络消息。商店只接收交易意图，规则提交按权限、版本和取值范围校验 |
| [client](src/main/java/dev/manhunt/client) | 只在物理客户端加载的 B 键界面与 HUD。默认简体中文和英文按游戏语言切换 |
| [verification](verification/) | 纯逻辑回归、临时客户端与模拟玩家、截图及原始步骤记录。测试模组不进入发行包 |

上游依据包括 [TaCZ 源码快照](https://github.com/MCModderAnchor/TACZ/tree/3d994ee93683a0e6f6234bb07b49bd1fb26e26a2)、[官方发行文件](https://modrinth.com/mod/timeless-and-classics-zero/version/ynVt8gti)、[NeoForge 1.21.1 网络协议](https://docs.neoforged.net/docs/1.21.1/networking/payload/)及[配置注册](https://docs.neoforged.net/docs/1.21.1/misc/config/)。本附属模组采用 [GPL-3.0-only](LICENSE)，没有修改 TaCZ 本体。Gradle Wrapper 按其自身许可使用。第三方模组、游戏及运行库保留各自许可。
