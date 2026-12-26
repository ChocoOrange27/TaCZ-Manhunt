# TaCZ Manhunt · 枪械追杀

**Minecraft Java 1.21.1 · NeoForge 21.1.268 · TaCZ 1.2.0-hotfix2 · TaCZ Manhunt 0.2.1 · Java 21**

TaCZ Manhunt 是面向 2–16 人好友局的独立枪械追杀模组，支持简体中文和英文。**按 B** 即可选队、调整规则或购买物资。

标准局中，逃亡者有 30 秒基础先行时间，随后要活过 20 分钟，或亲手击杀末影龙提前获胜。猎人能反复复活，靠有延迟的信号追踪。双方开局就有满弹枪、备弹和生存工具。默认 **100 HP**，沿用 TaCZ 的枪械伤害、爆头和护甲判定。

**[下载 v0.2.1](https://github.com/ChocoOrange27/TaCZ-Manhunt/releases/tag/v0.2.1)** · [玩家安装](#玩家安装) · [独立服部署](#独立服部署) · [第一局](#第一局) · [无限时屠龙](#无限时屠龙) · [商店价目表](#补给商店) · [54 项设置](#全部设置) · [管理和换图](#管理和换图) · [常见问题](#常见问题)

| 我需要什么 | 下载 | 怎么用 |
| --- | --- | --- |
| 加入朋友的服务器 | [客户端整合包 · 65.5 MiB](https://github.com/ChocoOrange27/TaCZ-Manhunt/releases/download/v0.2.1/TaCZ-Manhunt-0.2.1.mrpack) | 将 `.mrpack` 直接拖入支持整合包安装的 PCL。 |
| 自己开服 | [独立服务端 · 138.9 MiB](https://github.com/ChocoOrange27/TaCZ-Manhunt/releases/download/v0.2.1/TaCZ-Manhunt-Server-0.2.1.zip) | 解压到空目录。Windows 双击 `Start.bat`，Linux 执行 `sh start.sh`。服主本人也玩时还需装客户端。 |
| 已有同版 NeoForge 和 TaCZ | [附属模组 JAR](https://github.com/ChocoOrange27/TaCZ-Manhunt/releases/download/v0.2.1/taczmanhunt-0.2.1.jar) | 放到客户端和服务端各自的 `mods/`，使用上面两个成品包时无需再装。 |
| 核对文件是否完整 | [SHA256SUMS.txt](https://github.com/ChocoOrange27/TaCZ-Manhunt/releases/download/v0.2.1/SHA256SUMS.txt) | 以 Release 上的三个文件名为准。 |

> **下载前**　仓库为私有，下载附件需要登录有仓库访问权限的 GitHub 账号。普通玩家只需客户端包。请将这套服务端用于自己的好友局，勿公开分发完整运行目录。GitHub 自动生成的 `Source code` 压缩包用于开发。0.2.1 使用网络协议 4，客户端和服务端都需升级。已有 0.2.0 的限时配置可以沿用。

![逃亡者手持 Glock 17，两名猎人在起点另一侧同时出发](docs/screens/33-glock-hud.png)

*三人统一手枪开局的实机画面。为验证公平开局，测试局取消先行时间，并将每人的初始 CP 设为 200。标准预设为职业自选、80 CP。*

## 玩家安装

1. 下载 `TaCZ-Manhunt-0.2.1.mrpack`。用普通用户权限启动 PCL，保持文件扩展名不变，将整个文件拖到主窗口。
2. 新建独立实例，选择 64 位 Java 21。包内已含两个模组，启动器可能还需联网下载 Minecraft、NeoForge 和运行库。
3. 启动后在模组列表核对 **TaCZ 1.2.0-hotfix2** 和 **TaCZ Manhunt 0.2.1**。请先使用 TaCZ 自带的默认枪包。
4. 将自己的 Minecraft Java 版游戏名发给服主加白名单。进入「多人游戏 → 添加服务器」，填写服主提供的地址。进服后按 **B**，或输入 `/mh`。

<details>
<summary>PCL 无法导入，或已有同版 NeoForge 实例</summary>

准备单独的 Minecraft 1.21.1 + NeoForge 21.1.268 实例，先启动至主菜单后退出。用压缩工具打开客户端包，把 `overrides/mods/` 中的两个 JAR 放进该实例的 `mods/`。系统无法识别扩展名时，可以先把文件的副本改名为 `.zip`。

```text
mods/
├── tacz-neoforge-1.21.1-1.2.0-hotfix2.jar
└── taczmanhunt-0.2.1.jar
```

移走同模组的旧版本，别把 `.mrpack`、源码 ZIP 或整个 `overrides/` 放进 `mods/`。更多细节见[客户端手册](docs/CLIENT.md)。

</details>

## 独立服部署

**请使用单独的小游戏目录和世界。** 服主解压 `TaCZ-Manhunt-Server-0.2.1.zip` 后，目录内应直接看到 `Start.bat`、`start.sh`、`libraries/`、`mods/`、`config/`、`server.properties`、`user_jvm_args.txt` 和 `Arena.java`。包内已准备好 NeoForge、运行库、两个模组与默认规则。Java、账号、世界及 EULA 授权由服主自行准备。

### Windows

安装 64 位 **JDK 21**，在解压目录双击 `Start.bat`。也可以在该目录打开 PowerShell，检查 Java 后启动。

```powershell
java -version
.\Start.bat
```

脚本优先用 `JAVA_HOME`，其次尝试本机 Minecraft 的 `java-runtime-delta`，最后使用 PATH 中的 Java。若系统有多个 Java，可在本次 PowerShell 会话中先设置 `$env:JAVA_HOME = 'C:\Java\jdk-21'`，路径换成实际 JDK 根目录。以启动脚本打印的版本为准。

### Linux 与 NAS

使用能运行对应架构 Java 21 的环境。将完整运行目录放在**持久、可写**的卷上，保留文件名大小写。以普通用户身份进入解压目录启动。

```sh
java -version
sh start.sh
```

脚本优先使用 `$JAVA_HOME/bin/java`，否则使用 PATH 中的 Java。若用 NAS 上的进程管理器，工作目录选解压目录，命令填 `sh start.sh`，保留控制台输入以便正常停服。首次启动先关闭自动重启，以免在 EULA 提示处反复启动。Linux 与 ARM NAS 尚未实机验证。

### 首次启动和邀请朋友

1. 第一次启动会创建 `eula.txt` 并停止。服主自行阅读 [Minecraft EULA](https://www.minecraft.net/eula)，仅在同意后把文件内的 `eula=false` 改为 `eula=true`，保存并再次启动。
2. 等控制台出现 `Done`。默认启用正版验证和强制白名单。在控制台逐行输入以下示例，把 `HostName` 和 `FriendName` 换成实际游戏名。每位玩家都需要一行白名单命令，管理员权限只给可信服主。

```text
whitelist add HostName
whitelist add FriendName
op HostName
whitelist list
mh status
```

3. 服主同机连接用 `localhost`。同一局域网的朋友填写服务器内网地址，例如 `192.168.1.20:25565`。异地朋友使用双方可达的私有组网地址或服务器地址。默认使用 TCP 25565，脚本不会修改路由器、防火墙或 NAS 端口映射。
4. 进服按 B 看是否出现大厅，确认服主能编辑设置、其他玩家只读。至少一名逃亡者和一名猎人都点准备后，服主即可开局。

### 服务端常用参数

停服后编辑。**机器和世界参数**在下表，**比赛参数**在 [B 键设置](#全部设置) 中。默认堆上限为 4 GB，宿主机还要为操作系统和 Java 堆外内存预留空间。

| 文件 | 随包值 | 说明 |
| --- | --- | --- |
| `user_jvm_args.txt` | `-Xms1G`、`-Xmx4G` | 初始堆和最大堆，按机器可用内存调整。 |
| `server.properties` | `level-name=arena` | 世界目录名，切换地图前先备份。 |
| 同上 | `server-port=25565`、`server-ip=` | 默认地址留空。改端口后玩家需要在地址末尾加上新端口。 |
| 同上 | `online-mode=true`、`white-list=true`、`enforce-whitelist=true` | 每人使用自己的游戏账号，只有获准的玩家能加入。 |
| 同上 | `max-players=16`、`pvp=true` | 模组最多允许 16 人报名，服务器人数上限不改变比赛名额。保持 PvP 开启。 |
| 同上 | `view-distance=8`、`simulation-distance=6` | 小型服务器可根据实际负载调整。 |
| 同上 | `difficulty=normal`、`hardcore=false` | 硬核玩法请用 B 键预设，保留世界的正常重生机制。 |
| `config/taczmanhunt-server.toml` | [标准预设](server/config/taczmanhunt-server.toml) | 54 个比赛选项。界面保存后写入服务端实际加载的配置。 |

## 第一局

1. **服主先定规则。** 进服按 **B → 对局设置 → 玩法预设**。第一次可以选「标准」，再到「补给」最后一页点击「开局配装」，切换为 Glock 17，点「保存设置」。
2. **每个人选阵营。** 至少一名逃亡者、一名猎人。保留职业自选时再挑配装。所有报名者都在线并点「准备」后，管理员点「开始追杀」。
3. **逃亡者先走。** 先行期猎人等待放行，猎人出发才开始计算追杀时长。中途加入的玩家旁观到下一局。默认掉线宽限 90 秒，期间可以重连，比赛时间照常流逝。
4. **战中按 B 补给。** 从[商店价目表](#补给商店)查枪械对应的口径。买完弹药，关闭面板后按 R 换弹。打开面板不会暂停对局。
5. **结算后可换队再来。** 要更换地图，先正常停服，按[换图步骤](#管理和换图)操作。

![大厅中的选队、职业和准备按钮](docs/screens/01-lobby.png)

### 无限时屠龙

想玩经典追杀，房主在大厅按 **B → 对局设置 → 对局 → 追杀时长 → 无限**，或把秒数填成 **0**。点「保存设置」，等双方重新准备后开局。想切回来，点「限时」或输入 30–14400 秒。默认仍为 20 分钟。

| 选择无限后 | 开局前确认目标 |
| --- | --- |
| ![追杀时长为 0，屠龙获胜锁定开启](docs/screens/39-dragon-settings.png) | ![大厅显示无限时、屠龙目标和双方配装](docs/screens/40-dragon-lobby.png) |

- **逃亡者**需要拿到末影龙的击杀归属。无限局始终开启屠龙胜利，不会因为存活时间够长而获胜。先行阶段照常倒计时，猎人出发后，[末地 HUD](docs/screens/43-dragon-hud.png) 上的 `+00:43` 表示已经追杀了 43 秒。
- **猎人**仍然通过淘汰全部逃亡者获胜。建议逃亡者 1 命、猎人无限复活，按喜好开启[传统指南针](#追踪与反追踪)。掉线淘汰、全队出局和管理员中止照常生效。
- **地图**建议使用末影龙存活的新世界。猎人击杀末影龙或致命伤没有归属到逃亡者时，不会触发屠龙胜利。模组不会自动刷新末影龙，可在游戏内复活龙或由房主中止后[换图](#备份和换图)。
- **手枪局**的等待时间独立计算。截图中的测试局设置了 4 秒先行和 6 秒手枪阶段，放行后从[倒计时](docs/screens/41-dragon-lock.png)到[主武器上架](docs/screens/42-dragon-unlock.png)都按设定执行。

手动配置时，在现有 TOML 中设置 `durationSeconds = 0` 和 `dragonVictory = true`。如果旧配置中屠龙选项为关闭，服务器在无限局仍按开启处理。界面和网络提交均拒绝 1–29 秒，手工配置中的这段数值按 30 秒处理。

### 胜负和复活

- 全队淘汰会立即结束对局。逃亡者全部淘汰则猎人赢，设置有限命数后猎人全部淘汰则逃亡者赢。打开「屠龙提前获胜」时，逃亡者击杀末影龙可直接获胜。
- 限时局中，双方仍有资格时，追杀倒计时归零需要至少一名逃亡者**在线且存活**才能获胜。在复活队列和掉线宽限中的逃亡者不计入存活。此时若无逃亡者存活且仍有猎人在线，猎人获胜，否则平局。
- 命数按个人计算，含开局这条命。**1 是单命，2 可复活一次，0 是无限。** 等待复活期间不能交易。逃亡者从起点复活，猎人默认优先在主世界远方目标外围的安全位置增援。
- 双方默认死亡保留装备。开启某队死亡掉落后，该队阵亡时掉落对局背包、护甲与副手物品，遵守消失诅咒，专用追踪指南针除外。模组不会修改世界的 `keepInventory`，也不会掉落经验球。

[复活规则](docs/screens/24-respawn.png) · [分队掉落](docs/screens/24b-drops.png) · [复活倒计时](docs/screens/26-down.png) · [猎人胜利](docs/screens/06-results.png) · [逃亡者胜利](docs/screens/10-runner-win.png)

### 按键与配装

| 默认按键 | 作用 |
| --- | --- |
| B 或 `/mh` | 大厅、规则、弹药、枪械、物资、出售、队员和战报 |
| 鼠标左键 / 右键 | 射击 / 瞄准 |
| R / G / Z | 换弹 / 切换枪械支持的射击模式 / 打开改装界面 |
| F，然后对空右键 | 把副手指南针换到主手并切换目标。再按 F 换回枪。 |
| Esc | 关闭当前界面 |

职业自选时，所有人默认获得一把满弹枪、60 发备弹、石镐、石斧、8 份牛排、24 块圆石、12 支火把和工作台。下表中的职业赠品可以关闭。

| 配装 | 枪械 | 枪内总弹量 | 备用弹药 | 额外物品 |
| --- | --- | ---: | --- | --- |
| 突击 | M4A1 | 30 | 5.56×45 | 水桶 |
| 侦察 | MP5A5 | 30 | 9 mm | 末影珍珠 |
| 支援 | AK-47 | 30 | 7.62×39 | 金苹果 |
| 统一手枪 | Glock 17 | 17 | 9 mm | 无 |
| 统一手枪 | M1911 | 7 | .45 ACP | 无 |

**公平开局**　在「补给 → 开局配装」选择 Glock 17、M1911、M4A1、MP5A5 或 AK-47，所有人获得相同枪型、备弹、通用物资和初始 CP。职业赠品与额外 CP 取消，复活补发和丢枪补领也沿用统一枪型。手枪局默认在猎人出发 60 秒后才开放商店主武器。设为 0 可立即购买，仅在限时局中，设为不低于追杀时长即可整局停售。这个限制只管商店，无法阻止拾取世界里已有的枪。

**人数补偿**　按「猎人数 − 逃亡者数」计算，多出的猎人最多计 4 人。标准预设下 1 人逃、2 人追，逃亡者先行 35 秒并得 95 CP，猎人各得 80 CP。统一枪型后双方各得 80 CP，先行仍有 35 秒。想完全同时出发，把「先行时间」和「人数补偿时间」都设为 0。平地上两队默认相隔约 24 格。需要连副手都相同时，关闭猎人专属指南针。

[手枪设置](docs/screens/31-glock-settings.png) · [统一配装大厅](docs/screens/32-glock-lobby.png) · [主武器解锁倒计时](docs/screens/34-glock-lock.png) · [M1911 补弹](docs/screens/38-m1911-ammo.png) · [枪械平衡与伤害测试](docs/BALANCE.md)

### 追踪与反追踪

| 延迟信号 | 指南针 | 猎人得到的信息 |
| --- | --- | --- |
| 开 | 关 | 标准玩法。默认每 20 秒更新 6 秒前的 16 格网格位置，显示相对方向和粗略距离，不提供高度。 |
| 关 | 开 | 传统玩法。指向同维度逃亡者最近一次采样的水平位置，默认每秒刷新。 |
| 开 | 开 | 两套信息同时可用。信号诱饵只影响延迟信号，指南针仍指向真实采样位置。 |
| 关 | 关 | 不发追踪信息。可同时关闭「就近增援」，约定较小的活动范围。 |

**用指南针**　默认优先放在猎人副手。放行后先锁定最近的同维度目标。换到主手对空右键可以轮换目标，连续切换不会提前更新采样。无目标时指针旋转，跨维度不显示传送门位置。请保留这件实物，不要用来合成或放在箱子里。

**用诱饵**　逃亡者到岔路口时，可以在 B → 物资花 45 CP 留下假信号，再转入另一条路。下一次信号会报告购买地点。默认猎人脱战 10 秒且距离最近同维度信号超过 160 格时获得 18% 移速加成。关闭延迟信号后，诱饵与追击加速也会停用。

## 补给商店

[弹药](#弹药) · [枪械](#枪械) · [物资与配件](#物资与配件) · [出售资源](#出售资源) · [应急弹药与补枪](#应急弹药与补枪) · [CP 收入和补给](#cp-收入和补给)

**比赛中按 B 或输入 `/mh`。** 右上角是你的 CP 余额。点击商品买一份，点击「出售」中的资源会批量卖出。左下角箭头可以翻页。先行阶段只有逃亡者能交易，猎人放行后也能使用。等待复活、观战或打开箱子等容器时无法交易。

| [弹药页 · 点击放大](docs/screens/03-ammo.png) | [物资页 · 点击放大](docs/screens/08-live-gear.png) |
| --- | --- |
| ![弹药页显示每份价格、口径、适配枪型和发数](docs/screens/03-ammo.png) | ![逃亡者的物资页显示信号诱饵、配件和食物](docs/screens/08-live-gear.png) |

下表按 **v0.2.1 标准价格**列出所有商品。实物直接进背包，放不下整份时交易取消，不扣 CP。表中指令与点击对应商品效果相同。

### 弹药

| 口径 | 适用枪械 | 每份 | 价格 | 购买指令 |
| --- | --- | ---: | ---: | --- |
| 5.56×45 | M4A1 | 30 发 | 15 CP | `/mh buy 556x45` |
| 9 mm | MP5A5、Glock 17 | 30 发 | 12 CP | `/mh buy 9mm` |
| 7.62×39 | AK-47 | 30 发 | 15 CP | `/mh buy 762x39` |
| .308 | Mk 14 | 20 发 | 20 CP | `/mh buy 308` |
| 12 GA | M870 | 12 发 | 14 CP | `/mh buy 12g` |
| .45 ACP | M1911 | 14 发 | 8 CP | `/mh buy 45acp` |

**.45 ACP 仅在 M1911 开局时供应。** 统一配装时，开局枪对应的弹药会排在最前面。用 Glock 17 开局，之后换成 MP5A5，可以继续用背包里的 9 mm 弹。买到的备弹需要按 **R** 装填。

### 枪械

每次购买获得一把满弹枪。枪内发数包含膛内子弹，按随包 TaCZ 默认枪包计算。**购买枪械不另送备弹。**

| 枪械 | 价格 | 枪内发数 | 适用场景 | 购买指令 |
| --- | ---: | ---: | --- | --- |
| M4A1 | 115 CP | 30 | 中近距离交火，适合新手 | `/mh buy m4a1` |
| MP5A5 | 95 CP | 30 | 近距离绕侧、追击 | `/mh buy hk_mp5a5` |
| AK-47 | 115 CP | 30 | 利用掩体短点射 | `/mh buy ak47` |
| Mk 14 | 155 CP | 10 | 守山脊、封渡口，默认半自动 | `/mh buy mk14` |
| M870 | 90 CP | 5 | 洞口、屋内近距离伏击 | `/mh buy m870` |

Glock 17 和 M1911 只能通过[统一配装](#按键与配装)选为初始枪，商店不单卖手枪。手枪局默认从**猎人出发**起再等 60 秒开放主武器。等待期间仍可买弹药、物资和出售资源。服主可调整「[主武器解锁等待](#补给)」。

### 物资与配件

| 商品 | 每份 | 价格 | 用途或限制 | 购买指令 |
| --- | ---: | ---: | --- | --- |
| 信号诱饵 | 1 次 | 45 CP | 逃亡者专用，购买时立即部署 | `/mh buy decoy` |
| T2 红点 | 1 个 | 32 CP | M4A1、MP5A5、AK-47、Mk 14 | `/mh buy sight_t2` |
| 垂直握把 | 1 个 | 28 CP | M4A1、MP5A5、Mk 14 | `/mh buy grip_vertical_military` |
| 金苹果 | 1 个 | 36 CP | 提供生命恢复和伤害吸收 | `/mh buy medical` |
| 面包 | 4 个 | 8 CP | 低价补充饥饿值 | `/mh buy bread` |
| 牛排 | 4 块 | 13 CP | 长途奔跑前补充食物 | `/mh buy steak` |
| 水桶 | 1 个 | 24 CP | 灭火、下落缓冲 | `/mh buy water` |
| 末影珍珠 | 1 颗 | 45 CP | 越过峡谷或快速转移 | `/mh buy pearl` |
| 圆石 | 32 块 | 10 CP | 搭桥、封路、建掩体 | `/mh buy blocks` |
| 火把 | 16 支 | 6 CP | 照明、标记路线 | `/mh buy torches` |
| 盾牌 | 1 面 | 30 CP | 防御原版近战和箭矢 | `/mh buy shield` |

**安装配件**　买好后手持对应枪械，按 **Z** 打开 TaCZ 改装界面。两款手枪和 M870 均不支持表中两种配件。AK-47 只支持其中的红点。购买前请先核对枪型。

**使用诱饵**　开启延迟信号且诱饵价格大于 0 时，逃亡者才能看到它。点击后在当前位置留下假信号，立即转移即可。诱饵影响下一次延迟定位，对传统指南针无效。默认冷却 100 秒，上一枚生效前无法重复部署。

### 出售资源

按 **B → 出售**，悬停看单价。每行显示本次可售数量和总收益。**点击一次就会卖出该类当前可售的全部资源。** 想保留一部分用于合成，先把要留的存进箱子，再关箱交易。

| 资源 | 每件收入 | 出售指令 |
| --- | ---: | --- |
| 原木（`minecraft:logs` 标签） | 2 CP | `/mh sell logs` |
| 煤炭 | 3 CP | `/mh sell coal` |
| 铁锭 | 10 CP | `/mh sell iron` |
| 金锭 | 15 CP | `/mh sell gold` |
| 钻石 | 48 CP | `/mh sell diamond` |
| 绿宝石 | 16 CP | `/mh sell emerald` |

只收购主背包和快捷栏中的普通资源。副手、改名物品、带自定义数据的物品不计入。木炭不能代替煤炭，粗铁和粗金要先烧成锭。

默认每人每分钟最多卖出 **120 CP**，钱包最多存 **450 CP**。出售和打怪额度从对局开始算起，包含先行时间，每满 60 秒重置。系统只收走能按单价全额付款的整件物品。例如，余额 425 CP、身上有 6 个铁锭且本分钟没卖过资源时，点击一次会卖出 2 个，余额变为 445 CP，剩下 4 个保留在背包。

### 应急弹药与补枪

**即使余额为 0 也能用。** 按 B 点右下角「应急弹药」，或输入 `/mh rescue`。以下两项共用 90 秒冷却，领取前请留出背包空间。

- **子弹打光**　把空枪拿在主手。只有身上所有同口径的散装子弹、弹药箱存弹和枪内子弹都用尽，才能免费补弹，默认每次 15 发。系统依次查找主手、副手和背包中的第一把枪，仅支持本局初始枪和商店枪。领完按 R 装填。
- **枪丢了**　失去所有枪械后，每局可免费补领一次满弹的初始枪。服主可在「[补给](#补给)」关闭丢枪补发，或调整应急弹量与冷却。

### CP 收入和补给

CP（Combat Points）是个人对局货币，每局重新发放。标准预设起始 **80 CP**，职业自选时逃亡者可能获得[人数补偿](#按键与配装)。

| 来源 | 默认变化 | 结算规则 |
| --- | ---: | --- |
| 击杀敌怪 | +5 CP | 每人每分钟最多 40 CP，与出售额度分开计算 |
| 击杀敌方玩家 | +35 CP | 同一人 120 秒内再次击杀同一目标不重复发钱 |
| 持续参赛 | +6 CP | 猎人出发后每 30 秒发给在线且可行动的参赛者 |
| 猎人阵亡 | −20% | 按现有余额向下取整，单次最多扣 20 CP。逃亡者阵亡不扣款 |

**80 CP 怎么花？** 拿 M4A1 时，T2 红点、垂直握把和 30 发 5.56×45 合计 75 CP。逃亡者想先拉开距离，可以先花 34 CP 买水桶和 32 块圆石，到岔路口再花 45 CP 留下假信号，合计 79 CP。

**服主调价**　在 B → 对局设置 → [补给](#补给) 调「商店价格」。默认 100%，可设 10%–1000%。枪械、弹药和常规物资按倍率计算，四舍五入到整数，最低 1 CP。例如 150% 时，一份原价 15 CP 的弹药售 23 CP。诱饵在[追踪](#追踪)中单独定价，资源收购单价固定。余额、击杀奖励和出售限额见[经济](#经济)。

[商品与交易源码](src/main/java/dev/manhunt/Shop.java) · [收入与限额源码](src/main/java/dev/manhunt/Match.java) · [枪械和配件数据](docs/BALANCE.md)

## 全部设置

按 **B → 对局设置**。单人世界房主或独立服权限等级至少为 2 的管理员可以在大厅和结算页编辑。普通玩家可以查看，比赛中所有人只读，本局使用开局时的规则。

![对局设置面板，包含六个分类、数字输入、恢复默认和保存设置](docs/screens/12-rules.png)

1. 先选「玩法预设」再微调。载入预设会替换整份草稿，选「标准」可还原全部默认值。
2. 选择分类，滚轮或左右箭头翻页。点击数值直接输入，或用加减按钮调整。开关和开局枪型点击切换，鼠标悬停可看说明。点某行「默认」可单独恢复。
3. 黄色标记表示草稿已修改，红色提示数值或组合无效。**初始 CP 不能超过钱包上限，定位延迟必须小于定位间隔。**
4. 点「保存设置」并等服务端确认。规则发生变化后全员需要重新准备。若另一位管理员先保存了修改，点「重新载入」读取最新规则后再编辑。

[预设界面](docs/screens/13-presets.png) · [无效输入](docs/screens/16-invalid.png) · [战中只读](docs/screens/22-locked.png) · [多人编辑冲突](docs/screens/23b-conflict.png) · [独立设置手册](docs/SETTINGS.md)

### 玩法预设

| 预设 | 追杀 | 先行 | 特点 |
| --- | --- | --- | --- |
| 标准 | 20 分钟 | 30 秒 | 80 CP，60 发备弹，逃亡者单命，猎人无限复活 |
| 快攻 | 8 分钟 | 15 秒 | 120 CP，120 发备弹，猎人 8 秒复活，12 秒一次定位 |
| 长局 | 45 分钟 | 60 秒 | 32 格网格，30 秒一次定位，更高的出售上限 |
| 硬核 | 15 分钟 | 30 秒 | 猎人 3 命，友伤开启，无额外回血、被动收入或丢枪补发 |

四个预设均为 100 HP，保留原版 TaCZ 伤害和爆头倍率。想开一场朋友间的反击局，可从「标准」开始，把逃亡者生命次数设成 2、猎人生命次数设成 3，双方都关闭死亡掉落，再统一 Glock 17。

### 手工改配置

优先在游戏中保存。手工编辑时请先停服备份，查看 [默认配置文件](server/config/taczmanhunt-server.toml)。随包路径为 `config/taczmanhunt-server.toml`，若世界已有 `serverconfig/taczmanhunt-server.toml`，请核对 NeoForge 实际加载的文件。

下表是 **54 项界面选项**，时间按游戏秒计算。开关在 TOML 里写 `true` 或 `false`。**只有** `gunDamageScale` 和 `shopPriceScale` 写成小数倍率，例如界面 125% 对应 `1.25`。其余百分比为整数，如 20% 阵亡扣款写成 `deathLossPercent = 20`。

<details>
<summary>示例配置 · 20 分钟、100 HP、统一手枪、逃亡者两条命、传统指南针</summary>

在现有文件中替换下面同名键的值，保留其他项。不要把这些键重复追加到文件末尾。

```toml
durationSeconds = 1200
maxHP = 100
headStartSeconds = 30
extraHeadStart = 0
startingLoadout = 1
pistolOnlySeconds = 60
runnerLives = 2
hunterLives = 0
runnerDrops = false
hunterDrops = false
delayedTracking = false
trackerCompass = true
compassIntervalSeconds = 3
gunDamageScale = 1.0
shopPriceScale = 1.0
```

</details>

[对局 7 项](#对局) · [复活 10 项](#复活) · [战斗 6 项](#战斗) · [追踪 11 项](#追踪) · [经济 10 项](#经济) · [补给 10 项](#补给)

### 对局

| 游戏内选项 | 默认 | 可设范围 | 配置键 | 作用 |
| --- | --- | --- | --- | --- |
| 追杀时长 | 1200 秒 | 0 或 30–14400 | `durationSeconds` | 0 为无限时屠龙，正数为限时生存。猎人出发后开始计时。 |
| 基础生命值 | 100 HP | 20–500 | `maxHP` | 双方开局与复活时的生命上限，赛后恢复。 |
| 先行时间 | 30 秒 | 0–600 | `headStartSeconds` | 逃亡者先走的时间。同时出发需要此项和人数补偿时间都为 0。 |
| 屠龙提前获胜 | 开 | 开关 | `dragonVictory` | 开启后，逃亡者击杀末影龙可提前获胜。无限局锁定开启。 |
| 掉线宽限 | 90 秒 | 5–600 | `disconnectSeconds` | 掉线超过此时间视为淘汰。比赛计时不会暂停。 |
| 人数补偿时间 | 5 秒 | 0–60 | `extraHeadStart` | 每多一名猎人增加的先行时间，最多按 4 人计算。 |
| 人数补偿点数 | 15 CP | 0–500 | `extraRunnerCP` | 每多一名猎人，每位逃亡者多领的 CP，最多计 4 人且受钱包限制。统一配装时停用。 |

### 复活

| 游戏内选项 | 默认 | 可设范围 | 配置键 | 作用 |
| --- | --- | --- | --- | --- |
| 逃亡者生命次数 | 1 | 0–50 | `runnerLives` | 含开局。1 为单命，2 可重生一次，0 为无限。 |
| 猎人生命次数 | 0 | 0–50 | `hunterLives` | 每名猎人的总命数，含开局。0 表示无限，1 表示阵亡即淘汰。 |
| 逃亡者复活等待 | 20 秒 | 1–300 | `runnerRespawnSeconds` | 有剩余命数的逃亡者等待后从起点复活。 |
| 猎人复活等待 | 15 秒 | 1–300 | `respawnSeconds` | 猎人阵亡后，需等待多久才能重新出发。 |
| 猎人复活保护 | 4 秒 | 0–30 | `protectionSeconds` | 复活后的无敌时间。命中对手将提前解除，0 关闭。 |
| 就近增援 | 开 | 开关 | `nearbyRespawn` | 主世界目标远离起点时优先在外围安全处复活。关闭后从起点出发。 |
| 逃亡者复活保护 | 6 秒 | 0–30 | `runnerProtectionSeconds` | 逃亡者复活后的无敌时间，命中对手将提前解除。0 关闭。 |
| 逃亡者死亡掉落 | 关 | 开关 | `runnerDrops` | 逃亡者阵亡时掉落对局背包、护甲和副手。关闭则保留。 |
| 猎人死亡掉落 | 关 | 开关 | `hunterDrops` | 猎人阵亡时掉落对局背包、护甲和副手。专用指南针不会掉落。 |
| 掉落后补发装备 | 开 | 开关 | `respawnKit` | 仅在掉落后重生时补发初始枪、最多 30 发备弹和 2 份牛排，数量不超过开局值。 |

### 战斗

| 游戏内选项 | 默认 | 可设范围 | 配置键 | 作用 |
| --- | --- | --- | --- | --- |
| 枪械伤害 | 100% | 10–500 | `gunDamageScale` | 仅调整参赛者受到的枪弹伤害。100% 沿用 TaCZ。 |
| 爆头额外伤害 | 100% | 0–300 | `headshotBonusPercent` | 只缩放爆头增量。原本 1.5 倍时，50% 变为 1.25 倍，0 取消增量。 |
| 友军伤害 | 关 | 开关 | `friendlyFire` | 允许队友之间互相造成伤害。击倒队友没有奖励。 |
| 脱战恢复延迟 | 10 秒 | 1–180 | `regenDelaySeconds` | 受伤或命中对手后，重新开始额外回血所需时间。 |
| 每秒额外回血 | 2 HP | 0–20 | `regenHPPerSecond` | 满足饥饿值条件后每秒回复的 HP。0 仅保留原版回血。 |
| 回血饥饿门槛 | 6 | 0–20 | `regenMinFood` | 触发额外回血所需的最低饥饿值。满格 20，0 不限制。 |

### 追踪

| 游戏内选项 | 默认 | 可设范围 | 配置键 | 作用 |
| --- | --- | --- | --- | --- |
| 延迟定位信号 | 开 | 开关 | `delayedTracking` | 周期性发送模糊坐标。关闭后同时停用诱饵和远距离追击加速。 |
| 传统追踪指南针 | 关 | 开关 | `trackerCompass` | 猎人获得指向同维度逃亡者的指南针，右键切换目标，不受诱饵影响。 |
| 指南针刷新间隔 | 1 秒 | 1–60 | `compassIntervalSeconds` | 每隔多少秒更新目标实际位置。与延迟定位信号独立。 |
| 定位间隔 | 20 秒 | 5–180 | `signalIntervalSeconds` | 两次信号之间的时间。必须大于定位延迟。 |
| 定位延迟 | 6 秒 | 1–60 | `signalDelaySeconds` | 猎人看到的是多少秒前的位置。必须小于定位间隔。 |
| 定位网格边长 | 16 格 | 4–128 | `signalGridBlocks` | 公开网格中心而非精确位置。越大越模糊，不传高度。 |
| 诱饵价格 | 45 CP | 0–1000 | `decoyCost` | 把逃亡者购买时的位置作为下一次假信号。0 关闭诱饵。 |
| 诱饵冷却 | 100 秒 | 0–600 | `decoyCooldownSeconds` | 使用后等待多久可再次部署。每次定位只允许一个诱饵。 |
| 提速触发距离 | 160 格 | 0–5000 | `pursuitDistance` | 猎人与同维度最近信号的距离超过此值才会加速。0 关闭。 |
| 追击移速加成 | 18% | 0–100 | `pursuitSpeedPercent` | 增加的基础移动速度。受击或命中对手后立即取消。 |
| 提速脱战时间 | 10 秒 | 0–120 | `pursuitRestSeconds` | 猎人脱战多少秒后可以恢复远距离加速。 |

### 经济

| 游戏内选项 | 默认 | 可设范围 | 配置键 | 作用 |
| --- | --- | --- | --- | --- |
| 初始点数 | 80 CP | 0–10000 | `startingCP` | 开局给每位玩家的 CP，不含人数补偿。不能高于钱包上限。 |
| 钱包上限 | 450 CP | 50–10000 | `walletCap` | 单人最多持有的 CP。卖出时超出部分会留在背包。 |
| 击杀玩家奖励 | 35 CP | 0–500 | `playerReward` | 击倒敌方玩家获得的 CP。0 关闭。 |
| 重复击杀冷却 | 120 秒 | 0–1800 | `sameVictimCooldownSeconds` | 对同一对手重复击杀的奖励间隔。0 不限制。 |
| 击杀怪物奖励 | 5 CP | 0–100 | `monsterReward` | 击杀敌对生物的基础收益，受每分钟上限约束。 |
| 每分钟打怪上限 | 40 CP | 0–500 | `mobCapPerMinute` | 每名玩家每个比赛分钟最多获得的打怪 CP。0 关闭打怪收益。 |
| 每分钟出售上限 | 120 CP | 0–2000 | `saleCapPerMinute` | 每名玩家每个比赛分钟的出售收入上限。0 禁止出售。 |
| 每半分钟收入 | 6 CP | 0–100 | `incomePer30Seconds` | 猎人出发后，每 30 秒为在场玩家发放的 CP。 |
| 猎人阵亡扣款 | 20% | 0–100 | `deathLossPercent` | 猎人阵亡时按余额扣除的比例，向下取整。 |
| 单次扣款上限 | 20 CP | 0–10000 | `deathLossCap` | 阵亡一次最多扣多少 CP。0 不扣款。 |

### 补给

| 游戏内选项 | 默认 | 可设范围 | 配置键 | 作用 |
| --- | --- | --- | --- | --- |
| 开局备弹 | 60 | 0–180 | `startingAmmo` | 发给每人的备用弹药总数，不包含枪内已装填弹药。 |
| 开局牛排 | 8 | 0–64 | `startingFood` | 每人开局牛排数。0 不发。 |
| 开局圆石 | 24 | 0–64 | `startingBlocks` | 用于搭桥和掩体的圆石数量。0 不发。 |
| 配装赠品 | 开 | 开关 | `kitBonusItem` | 突击水桶、侦察末影珍珠、支援金苹果。统一配装时自动停用。 |
| 商店价格 | 100% | 10–1000 | `shopPriceScale` | 武器、弹药和物资价格倍率。诱饵与收购价独立。 |
| 应急补给冷却 | 90 秒 | 10–600 | `rescueCooldownSeconds` | 免费补弹与丢枪补发共享这段冷却。 |
| 应急补弹量 | 15 | 1–36 | `rescueRounds` | 弹尽时可免费获得的子弹数，依手持枪械决定口径。 |
| 丢枪补发 | 开 | 开关 | `allowReplacement` | 丢失所有枪械后每局可免费补领一次初始枪。 |
| 开局配装 | 职业自选 | 0–5 | `startingLoadout` | 0 职业自选，1 Glock 17，2 M1911，3 M4A1，4 MP5A5，5 AK-47。 |
| 主武器解锁等待 | 60 秒 | 0–14400 | `pistolOnlySeconds` | 手枪开局从猎人出发起计时。0 可立即买。仅限时局可设为不短于追杀时长，整局停售。 |

## 管理和换图

### 指令速查

下表写的是游戏内命令。服务端控制台使用 `mh status`、`mh start`、`mh stop`，省略最前面的斜杠。涉及阵营和背包的指令由玩家本人执行。

| 操作 | 指令 | 使用条件 |
| --- | --- | --- |
| 打开 B 面板、查看状态 | `/mh`、`/mh status` | 普通玩家可用 |
| 选阵营 | `/mh join runner`、`/mh join hunter` | 大厅或结算页 |
| 选职业 | `/mh kit assault`、`/mh kit scout`、`/mh kit support` | 需先入队，统一配装时实际发枪以房主设置为准 |
| 切换准备、退出队伍 | `/mh ready`、`/mh leave` | 开局前 |
| 购买一份面包、卖铁锭 | `/mh buy bread`、`/mh sell iron` | 参赛且能行动时，关闭其他容器后使用。全部交易指令见[补给商店](#补给商店) |
| 应急补给、放诱饵 | `/mh rescue`、`/mh buy decoy` | 受物资、冷却和余额限制，诱饵仅逃亡者可用 |
| 开局 | `/mh start` | 2 级及以上 OP 或控制台，双方有人且全员准备 |
| 中止对局 | `/mh stop` | 2 级及以上 OP 或控制台，本局以平局结算并恢复角色 |

### 备份和换图

**结算会恢复角色，地图会保留改动。** 背包、末影箱、生命、食物、经验、药效、模式与位置按赛前快照恢复。建筑、箱子、掉落物、床的重生点、进度和世界时间会留下。实测同图续局时，猎人在起点复活后捡到了上局逃亡者掉落的 M4A1。需要严格公平的比赛请换图。

1. 有比赛在进行时先在控制台输入 `mh stop`，让参赛者恢复赛前状态。然后输入 **`stop`** 关闭服务器，等待所有维度保存完毕。直接重启会放弃当前对局，离线玩家下次登录时尝试恢复赛前快照。
2. 在服务端解压目录打开终端。确认安装完整的 JDK 21、已经生成过世界且服务器已关闭。根据需要执行下表中的**一条**命令。
3. 切换后重新启动。要回到旧世界，停服后把 `server.properties` 里的 `level-name` 改回原目录名，再启动即可。

| 目的 | 命令 | 结果 |
| --- | --- | --- |
| 保留当前地图继续玩 | `java Arena.java backup` | 在 `backups/` 生成 ZIP，回读校验 CRC，当前世界不变。 |
| 准备全新地图 | `java Arena.java new` | 先备份并校验，再把 `level-name` 切到带时间戳的新目录，旧世界仍在。下次启动生成新图。 |

工具备份当前世界、`server.properties` 和 `config/taczmanhunt-server.toml`。白名单、管理员名单、启动参数和模组需另行保留。工具只处理服务端目录下名称由英文字母、数字、下划线和短横线组成的世界。NAS 仅有 Java 运行环境时，可停服后手动复制完整目录，再改 `level-name`。备份含玩家数据，请妥善保管。

### 从旧版更新

先用旧版完成对局、让玩家恢复角色，再停服备份。将服务端新包解压到**另一个空目录**，保留旧目录用于回退。若需要保留名单，停服后复制 `whitelist.json` 和 `ops.json`，逐项迁移原有参数。使用新客户端实例连接测试。避免把旧版 `mods/` 和 `libraries/` 叠加到新目录。

## 常见问题

| 现象 | 优先检查 |
| --- | --- |
| GitHub 下载返回 404 | 确认已登录且账号有该私有仓库读取权限，再从 [v0.2.1 附件](https://github.com/ChocoOrange27/TaCZ-Manhunt/releases/tag/v0.2.1) 下载。 |
| PCL 拖入没有安装 | 确认选中的是 `.mrpack`。若启动器构建不支持导入或禁用了下载功能，展开[玩家安装](#玩家安装)里的手动步骤。 |
| 服务器启动后立即关闭 | 先看启动窗口的 Java 版本、`eula.txt` 和 `logs/latest.log`。第一次停在 EULA 属正常行为。确认完整解压了 `libraries/`。 |
| 朋友无法连接 | 确认已出现 `Done`、白名单包含对方、地址和端口正确。先测本机 `localhost`，再测局域网或私有组网。 |
| 提示网络通道或模组不匹配 | 逐一比对两端 Minecraft、NeoForge、TaCZ 和本模组版本，移走旧 JAR，先用自带枪包测试。 |
| 按 B 无反应，或设置只读 | 尝试 `/mh`，在控制设置里排查 B 键冲突。检查 OP 权限和比赛阶段，正在进行的比赛不能改规则。 |
| 无法开始或保存设置 | 确认两边都有人且所有报名者已准备。检查红色设置项，若另一名管理员先保存了更改，先重新载入。 |
| 提示找不到安全起点 | 到主世界开阔、干燥的平地执行 `/setworldspawn`。同时出发还需要足够的分侧出生空间。 |
| 复活后没有主武器或指南针打转 | 检查本队掉落与「掉落后补发装备」。指南针需等猎人放行，并有同维度的存活目标和有效采样。 |
| 点了出售或应急没有到账 | 关闭其他容器，检查背包空间、原料是否被改名、钱包和本分钟额度、存弹及冷却。 |

<details>
<summary>手动校验下载文件的 SHA-256</summary>

把要验证的附件和 `SHA256SUMS.txt` 放在同一目录，比较完整的 64 位十六进制校验值。下例核对服务端，校验客户端时将文件名替换为 `TaCZ-Manhunt-0.2.1.mrpack`。

```powershell
Get-FileHash .\TaCZ-Manhunt-Server-0.2.1.zip -Algorithm SHA256 | Format-List
Get-Content .\SHA256SUMS.txt
```

```sh
sha256sum TaCZ-Manhunt-Server-0.2.1.zip
cat SHA256SUMS.txt
```

</details>

## 测试和已知限制

| 已验证 | 结果 |
| --- | --- |
| [规则测试](verification/logic/dev/manhunt/MatchTest.java) | 16 组 571 项断言，涵盖无限局模拟推进超过 24 小时、击龙归属、限时重开、命数、补偿、经济和手枪限购。 |
| [无限时屠龙](verification/results/dragon-0.2.1.txt) | 2 局 56 步。猎人击杀测试龙后比赛继续，逃亡者击杀末地原版生成的龙后获胜并返回主世界。第二局猎人淘汰逃亡者获胜。 |
| [设置与手枪](verification/results/settings-0.2.1.txt) | 5 局 217 步。三名不同职业角色的统一配装逐槽比对一致，已验证 Glock 17 实射、M1911 补弹、指南针切换、掉落和配置持久化。 |
| 0.2.0 的[常规对局](verification/results/match-0.2.0.txt) 与[追踪](verification/results/signals-0.2.0.txt) | 上一版本的 77 + 39 步，覆盖 TaCZ 射击与换弹、交易、复活、奖励冷却、诱饵、观战及胜负。 |
| [独立服启动](verification/results/server-0.2.1.txt) | Windows 解包启动到 EULA 提示，保持 `eula=false`。已另用关闭的测试世界验证备份、换图和旧图保留。 |

0.2.1 的 273 个游戏内步骤使用一个真实客户端、内置服务器和最多两名模拟玩家。屠龙测试用脚本传送到末地，向龙头施加归属到玩家的致命攻击。完整速通、枪弹击龙、PCL 实际拖放安装、独立服生成世界、真人跨机器追杀和 Linux/NAS 启动仍待实测。旁观模式未做竞技级信息隔离，建议好友局事先约定旁观者不报点。

[复现测试与手动检查清单](verification/README.md) · [客户端手册](docs/CLIENT.md) · [服务端手册](docs/SERVER.md)

## 开发与构建

[下载 v0.2.1 源码 ZIP](https://github.com/ChocoOrange27/TaCZ-Manhunt/archive/refs/tags/v0.2.1.zip)。仓库不跟踪 `dist/`、游戏运行库和第三方 JAR，本地构建产生的文件名可含空格，Release 的下载文件名统一使用连字符。

- 发行 JAR 来自 [Build.ps1](tools/Build.ps1)。准备 JDK 21 和仅装有上述版本的完整 NeoForge 客户端游戏根目录，其中应包含 `libraries/`。从客户端包的 `overrides/mods/` 提取官方 TaCZ JAR 放到 `libs/official/`。脚本直接使用指定实例中的 NeoForge 和 Minecraft 映射库，不会向实例写文件。构建输出为 `build/libs/taczmanhunt-0.2.1.jar`。
- 另附 [1.21.1 ModDevGradle MDK](https://github.com/NeoForgeMDKs/MDK-1.21.1-ModDevGradle) 的 Wrapper 和开发配置。可在 JDK 21 下尝试 `./gradlew build`，Windows 使用 `gradlew.bat build`。优先使用本地 TaCZ，否则从 Modrinth Maven 解析。开发机访问 Gradle 分发站点超时，尚未验证这条构建路径。不要将两种方式产出的 JAR 同时安装。
- `tools/Pack-Server.ps1` 的 Runtime 参数指向由 [NeoForge 安装器](https://neoforged.net/) 的 `--installServer` 生成的根目录。可直接使用本地服务端包解压后的目录。仅打包 Win/Linux 参数中需要的库、服务端补丁、配置、脚本、说明及两个指定模组，不收集任何存档或账号文件。

```powershell
# 在项目根目录用 PowerShell 7 执行，按实际安装位置修改路径。
$env:JAVA_HOME = 'C:\Java\jdk-21'
./tools/Build.ps1 -Instance 'D:\Minecraft\Manhunt'
New-Item -ItemType Directory -Force dist/0.2.1 | Out-Null
Copy-Item build/libs/taczmanhunt-0.2.1.jar dist/0.2.1/
./tools/Pack-Client.ps1
./tools/Pack-Client.ps1 -VerifyOnly
./tools/Pack-Server.ps1 -Runtime 'D:\Minecraft\Server'
./tools/Verify-Release.ps1
```

### 源码索引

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
