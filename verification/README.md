# 单人、独立服和多人联机测试

本目录包含独立的测试模组和脚本，不会打入发行包。所有游戏内操作都由 Java 测试代码触发。使用单独的测试目录，游戏实例只提供资源、依赖库和启动参数。

## 0.6.0 床重生与全配件商店

Windows、Java 21、Minecraft 1.21.1、NeoForge 21.1.268、官方 TaCZ 1.2.0-hotfix2。以下客户端均使用发行版附属 JAR。独立服与联机客户端从两个发行包解压运行。

| 场景 | 核验结果 |
| --- | --- |
| [简体中文商店](results/market-0.6.0.txt) 488 步、[英文商店](results/market-en-0.6.0.txt) 488 步 | 分别用 960×720 界面缩放 3 和 1280×720 缩放 2，三局覆盖 190 项商品。45 把枪在禁售期全部拒绝。核对价格、交付 ID、实际装填与口径、CP 余额、非法订单、满包拒绝、控场冷却、重狙补弹上限与结算。 |
| [十组配件](../docs/screens/75-attachments.png)、[仅看适配](../docs/screens/76-fit.png)、[重狙价格](../docs/screens/79-marksman.png) | 验证分页无遗漏或重复，AK 主手筛至 3 款弹匣并购买，握把空态、换枪与空手状态切换。对照实际枪包的 128 项索引，排除隐藏和内置部件后，108 件全部在售。逐一检查 70 × 108 个组合，通过 TaCZ API 对允许的组合安装并回读配件 ID，成功 2758 组，其中店内 1816 组。所有配件都有在售枪可装。 |
| [逃亡者](results/runner-0.6.0.txt) 231 步和[猎人](results/hunter-0.6.0.txt) 192 步 | 两个独立客户端进入本机回环服。验证双方交战、购物、重连、反猎杀、100 米预警边界。在另开的 4 命局中，逃亡者实际在夜间睡床并起床，离开后被击倒，15 秒倒计时内断线重连。第一次在 Y=304 的床旁满血返回，再等 45 个客户端 tick 确认没有被传走。第二次封死床上方，第三次拆床，都回到开局点。第四次淘汰、猎人胜并恢复角色和规则。 |
| 正版模式与开服 | 使用独立目录检查首次启动、控制台、正常停服、存盘和重启，预置配置未被改写。联机时仅在回环地址使用本地测试身份，测试后恢复正版模式重启并核验大厅与房主设置持久化。 |
| 规则、客户端方案和发行包 | MatchTest 25 组、2374 项断言。LocalPlansTest 7 组、198 项断言。校验两包中的模组一致，检查 66 项服务器参数与 453 个双语键。 |

**范围**　未逐件手动操作 Z 键改装界面，未测其他枪包、PCL 界面拖放、异地正版账号、Linux 和 NAS。伤害和价格分档依据默认枪包数据，尚无长期多人平衡统计。测试日志中部分 TaCZ 音效资源缺失，测试平台的远距离传送偶有原版移动过快警告。位置与结算断言通过。首次生成的世界停服写盘可能持续数分钟，请等进程结束。

### 复现 0.6.0

在项目根目录使用 PowerShell 7 和 JDK 21，按 [构建说明](../README.md#开发与构建) 准备发行包与本地游戏实例。客户端脚本默认识别标准 NeoForge 目录和 PCL 的 TaCZ Manhunt 目录。只有已经阅读并接受 [Minecraft EULA](https://www.minecraft.net/eula) 才可运行带 `-AcceptEula` 的命令。

```powershell
$instance = 'D:\Minecraft\TestInstance'
$mods = @('libs/official/tacz-neoforge-1.21.1-1.2.0-hotfix2.jar','build/libs/taczmanhunt-0.6.0.jar')
./tools/Verify-Release.ps1
./verification/Run-Client.ps1 -Instance $instance -Mode Market -Mods $mods -Width 960 -Height 720 -Scale 3 -TimeoutSeconds 600
./verification/Run-Client.ps1 -Instance $instance -Mode Market -Mods $mods -Language en_us -Width 1280 -Height 720 -Scale 2 -TimeoutSeconds 600
./verification/Run-Dedicated.ps1 -AcceptEula -ServerOnly
./verification/Run-Dedicated.ps1 -AcceptEula -Instance $instance -ClientsOnly -LobbyCheck
$s = 'src/main/java/dev/manhunt'
javac --release 21 -encoding UTF-8 -Xlint:all -Werror -d build/logic $s/Setting.java $s/Match.java $s/View.java $s/ArmsMarket.java $s/AttachmentIndex.java $s/Catalog.java $s/MobRewards.java verification/logic/dev/manhunt/MatchTest.java
java -cp build/logic dev.manhunt.MatchTest
$gson = (Get-ChildItem "$instance/libraries/com/google/code/gson/gson" -Recurse -Filter 'gson-*.jar' -File | Select-Object -Last 1).FullName
$cp = "build/libs/taczmanhunt-0.6.0.jar;$gson"
javac --release 21 -proc:none -encoding UTF-8 -cp "$cp" -d build/plans-test verification/logic/dev/manhunt/client/LocalPlansTest.java
java -cp "build/plans-test;$cp" dev.manhunt.client.LocalPlansTest
```

## 0.5.1 逃亡者 100 米提醒

使用 Windows、Java 21、Minecraft 1.21.1、NeoForge 21.1.268、TaCZ 1.2.0-hotfix2。四个游戏进程中的附属 JAR 均与发布版 SHA-256 `2bfd0858ef38700b9742663047014c15a31f480872c1d4d832beda43ded31196` 一致。游戏进程由 Java 测试模组控制。独立服只绑定本机回环地址。

| 场景 | 验证结果 |
| --- | --- |
| [本地房主](results/tactics-0.5.1.txt) 89 步 | 先填旧半径 48，再按[100 米提醒](../docs/screens/71-alert-setting.png)，确认分级提醒和半径 100。再按关闭、重新开启，最后手动改回 48 米与方位模式，保存到本机并重新加载，验证旧方案不会被强制改成 100。 |
| [独立服机器人](results/bots-0.5.1.txt) 83 步 | 普通局关闭逃亡者定位、开启分级提醒，猎人绕过石墙后[逃亡者左上角](../docs/screens/72-alert-runner.png)显示「100 米内有猎人 · 近」。客户端没有收到猎人方位和反向定位坐标。 |
| [逃亡者](results/runner-0.5.1.txt) 168 步与[猎人](results/hunter-0.5.1.txt) 166 步 | 两个客户端进入同一独立服。反猎杀开启方位与距离段，半径设为 100。测试平台固定同一高度，服主用传送命令让猎人从东侧 101 米移至 100 米再回到 101 米。两端在每次移动后等待新的服务端快照。逃亡者收到的预警等级为 0 → 1 → 0，猎人三次均为 0。 |
| 纯 Java | 对局规则 25 组 1102 项检查，本地方案 7 组 198 项检查。覆盖高度差、恰好 100 米、范围外、关闭以及自定义 48 米。 |

| [100 米时有预警](../docs/screens/73-alert-in.png) | [101 米时预警消失](../docs/screens/74-alert-out.png) |
| --- | --- |
| 猎人 · 远，东侧 66–100 格 | 无接近提示 |

截图顶部金色信号卡仍显示更早的网格位置，这是另一条独立的延迟情报。聊天栏为测试服主执行的定位命令，普通玩家无需输入。未测试真人异地网络、PCL 实际拖放、Linux/NAS 或提示声音的主观听感。

**复现方式** 使用下方 0.5.0 的 PowerShell 命令，将路径和文件名内的版本号替换为 `0.5.1`，使用本版本源码及正式包。针对这次改动，内置服选择 `SoloTactics`，独立服分别执行 `-ClientsOnly -BotCheck` 和 `-ClientsOnly -LobbyCheck`，再运行两组纯 Java 测试。使用独立服前请确认已阅读并同意 [Minecraft EULA](https://www.minecraft.net/eula)。

## 0.5.0 追踪、战术机器人和本地方案

Windows x64，Java 21，Minecraft 1.21.1，NeoForge 21.1.268，官方 TaCZ 1.2.0-hotfix2。下列实机记录中的附属 JAR 均已和发行版核对，SHA-256 为 `db10510e1375a6c14eea2559bad7baad709ec79ebc8169c3d0333d316063077b`。

| 场景 | 实测内容 |
| --- | --- |
| [独立服冷启动和重启](results/server-0.5.0.txt) | 从服务端 ZIP 全新解压，使用正式默认设置与正版验证，生成世界，两次读取大厅状态、正常保存停服。确认 66 项规则模板和注释没有被 NeoForge 改写。 |
| [逃亡者](results/runner-0.5.0.txt)和[猎人](results/hunter-0.5.0.txt)各 142 步 | 两个独立客户端连接同一台专用服务器。普通局核对权限、首个信号、逃亡者向东移动 48 格后更新到正确网格、转向、买面包、断线重连、实射、复活、清理。第二局双方各加一个机器人。第三局切到反猎杀，先行时双方不收坐标，放行后仅逃亡者收到反向坐标、指南针与东方接近警报。猎人淘汰后恢复规则。 |
| [内置服战术局](results/tactics-0.5.0.txt) 80 步 | 操作 B 面板保存、预览、载入、应用与删除客户端方案。保存方案不改房间规则。反猎杀先行、延迟定位、指南针、预警、手枪锁、购买枪械、装配、投药、胜负和赛后恢复。 |
| [地形与交火](results/terrain-0.5.0.txt) 5 局 65 步 | 禁用 `mobGriefing` 后保护石墙，开启后挖掉两块石头穿墙，铺两块圆石过沟。检查真实 NeoForge 破坏与放置事件。轻伤后侧移，胸部和头部连续 5 tick 位于掩体后。平地重伤后主动拉开超过 4.5 格并落地。 |
| [独立服补位](results/bots-0.5.0.txt) 83 步 | 同一玩家先后与不同阵营机器人对战。分级预警不含方位或坐标。石墙遮弹、绕墙、双方实射、猎人复活、换弹、击杀、采矿开关、煤矿收入、追踪和结算。 |
| [单人世界](results/solo-0.5.0.txt) | 未开作弊的本地房主，在 B 面板开补位并与三个机器人进入比赛。指南针切换目标，停局后检查 HP、库存、游戏模式、实体与指南针清理。 |
| [纯规则](logic/dev/manhunt/MatchTest.java)与[方案文件](logic/dev/manhunt/client/LocalPlansTest.java) | 25 组 1096 项规则检查 + 7 组 198 项文件检查。覆盖计时、复活、胜负、方位、隐私、重新打开方案、满槽覆盖、损坏与容量边界。 |

### 如何读这些结果

- 独立服联机使用仅绑定 127.0.0.1 的临时白名单和本地身份。测试客户端取用 MRPACK 里的两个模组。双客户端场景用 5 秒先行、5 秒定位间隔和 2 秒延迟，将两人移到临时玻璃平台，便于验证各方收到的位置。默认设置是 30、20、6 秒。查看[转向前](../docs/screens/66-signal-side.png)和[转向后](../docs/screens/67-signal-ahead.png)。射击时距离固定 3 格，弹量 30 → 29，另一端生命 100 → 93。淘汰、复活与结算另用带玩家归属的伤害命令触发。联机测试运行时配置模板的一处中文说明仍用旧文案，最终 ZIP 已同步文案并重跑默认启动与重启，JAR 和设置值相同。
- [反向定位实测](../docs/screens/70-reverse.png)先观察猎人自主移动，再用临时玻璃围栏将目标先后固定在两个网格。延迟信号应保留旧位置，指南针和近距提醒反映较新的信息。模拟 350 CP 开局，12 秒手枪锁解除后购买 MP5、扩容弹匣和急救瓶。余额 350 → 255 → 225 → 207，检查到真实投掷物和 65 → 72 HP。地形场景的轻伤与重伤由服务端注入原版玩家归属伤害。
- 独立服机器人交火用超平坦、困难 AI、30% 枪伤，关闭自然刷怪、自然回血与自主升级以控制变量。玩家射击环节短暂限制机器人的移动，另有不限制移动的绕墙追击、躲避和后撤场景。测试后恢复在线验证、移除临时 OP 和白名单。以上测试不能代替真人手感评估。
- 首轮发现机器人临近墙角但身体仍暴露时提前放弃寻路，已修正并复测。另一次测试连续提交两次设置触发服务器 10 tick 保存限流，脚本现等待 24 tick 再提交。未降低服务器限制。
- 未覆盖 PCL 实际拖放、两名真人正版账号、跨机器网络状况、Linux/NAS、全部地形与长时间多人平衡。独立服补位测试客户端有一次 Yggdrasil 公钥请求失败，本地临时身份仍可进服，外网认证链路未验证。另有 TaCZ 个别音效缺失警告，未听测音效。关服写盘可能持续几分钟，请等待正常保存。

### 复现 0.5.0

按照仓库根目录的开发说明准备安装实例、官方依赖和本地构建，使用 PowerShell 7，JDK 21 加入 PATH。仅在已阅读并接受 [Minecraft EULA](https://www.minecraft.net/eula) 后运行带 `-AcceptEula` 的命令。脚本在 `.work` 生成独立测试目录。使用 GitHub 附件复测时，将客户端和服务端文件名前缀 `TaCZ-Manhunt` 改回 `TaCZ Manhunt`，与 JAR 一起放入 `dist/0.5.0`。

```powershell
$instance = 'D:\Minecraft\MyInstance'
$env:JAVA_HOME = 'C:\Java\jdk-21'
$mods = @('libs/official/tacz-neoforge-1.21.1-1.2.0-hotfix2.jar','dist/0.5.0/taczmanhunt-0.5.0.jar')
./tools/Verify-Release.ps1
foreach ($mode in 'SoloBots','SoloTactics','Terrain') {
    ./verification/Run-Client.ps1 -Instance $instance -Mode $mode -Mods $mods -Width 960 -Height 720 -TimeoutSeconds 600
}
./verification/Run-Dedicated.ps1 -AcceptEula -ServerOnly
./verification/Run-Dedicated.ps1 -Instance $instance -AcceptEula -ClientsOnly -LobbyCheck
./verification/Run-Dedicated.ps1 -Instance $instance -AcceptEula -ClientsOnly -BotCheck
$s = 'src/main/java/dev/manhunt'
javac --release 21 -encoding UTF-8 -Xlint:all -Werror -d build/logic $s/Setting.java $s/Match.java $s/View.java $s/ArmsMarket.java $s/Catalog.java $s/MobRewards.java verification/logic/dev/manhunt/MatchTest.java
java -cp build/logic dev.manhunt.MatchTest
$gson = (Get-ChildItem "$instance/libraries/com/google/code/gson/gson" -Recurse -Filter 'gson-*.jar' -File | Select-Object -Last 1).FullName
$cp = "dist/0.5.0/taczmanhunt-0.5.0.jar;$gson"
javac --release 21 -proc:none -encoding UTF-8 -cp "$cp" -d build/plans-test verification/logic/dev/manhunt/client/LocalPlansTest.java
java -cp "build/plans-test;$cp" dev.manhunt.client.LocalPlansTest
```

## 0.4.0 机器人

Windows x64，Java 21.0.7，Minecraft 1.21.1，NeoForge 21.1.268，官方 TaCZ 1.2.0-hotfix2。独立服从 ZIP 解压，客户端从 MRPACK 的 `overrides/mods` 中取模组。实测附属 JAR 的 SHA-256 为 `fa4ecb58b4577e30404a069511db9860a065a3d38fa5a9a3327b7962df2f4330`。

| 环境 | 已验证 |
| --- | --- |
| [单人存档](results/solo-0.4.0.txt) | 39 步。未开作弊、未对局域网开放，仅 1 个玩家连接。B 键设置 1 名猎人机器人和 2 名逃亡者机器人，四人 100 HP、Glock 17。关信号只开指南针，确认服务端采样位置和客户端指向均从 R1 切换到 R2。房主从面板停局，背包、生命值及生存模式恢复。 |
| [独立服与单个客户端](results/bots-0.4.0.txt) | 同一服务器先后测试猎人、逃亡者补位。玩家与猎人各用 M4A1 实射，机器人复活后打空弹匣，换弹并自行射杀玩家。第二局双方用 Glock 17，机器人采矿后作为信号目标被追踪。 |
| 独立服与[逃亡者](results/runner-0.4.0.txt)、[猎人](results/hunter-0.4.0.txt)两个独立客户端 | 分别 102 和 109 步。先回归权限、商店、断线重连、实射与结算。再开启双方各一名机器人。两个客户端分别验证 4 个席位、先行期只出现逃亡者机器人、猎人放行后两名机器人都在场。停局后恢复背包并清理实体，关闭补位后只保留两名真人。 |
| [纯 Java 规则](logic/dev/manhunt/MatchTest.java) | 21 组 996 项断言，含人数越界、纯机器人禁开、限时及屠龙胜负、掉线宽限、重复击杀限制和连续重开。 |

**测试条件**　单客户端独立服测试使用一次性超平坦世界，禁止自然刷怪与自然回血，困难 AI、枪伤倍率 30%，便于观察双方开火。先用 5 格宽 3 格高的石墙挡住视线，确认没有隔墙开枪，等猎人绕过墙才拆墙。再让其暂时缓速并将双方距离固定为 3 格，玩家实射一发。用带玩家归属的伤害指令触发猎人首次倒地，复活后等待其自行换弹和击杀。次局用临时玻璃围栏固定采矿区域，先关闭 `mobGriefing` 保持矿石 100 tick，开启后观察石镐、矿石消失和结算时的 83 CP。最后用玩家归属的伤害指令淘汰逃亡者。两局原始生命值、库存标记和机器人移除均由脚本检查。独立服多人局的两名玩家由两个游戏进程操作，测试身份不代表真人账号。

[设置界面](../docs/screens/61-bot-settings.png) · [交火](../docs/screens/62-bot-impact.png) · [采矿测试场](../docs/screens/63-bot-mining.png) · [双端队伍列表](../docs/screens/64-bot-team.png) · [单人指南针](../docs/screens/65-bot-compass.png)

**复现**　准备下文所述的已安装实例和 JDK 21，用 PowerShell 7 在仓库根目录运行。使用本地打包结果 `dist/0.4.0`，若使用 GitHub 附件，请先将两个包文件名中的 `TaCZ-Manhunt` 改为 `TaCZ Manhunt`。仅在本人已阅读并同意 [Minecraft EULA](https://www.minecraft.net/eula) 后使用 `-AcceptEula`，它仅为新建的本机测试服写入授权。

```powershell
$instance = 'D:\Minecraft\MyInstance'
$env:JAVA_HOME = 'C:\Java\jdk-21'
$mods = @('libs/official/tacz-neoforge-1.21.1-1.2.0-hotfix2.jar','dist/0.4.0/taczmanhunt-0.4.0.jar')
./tools/Verify-Release.ps1
./verification/Run-Client.ps1 -Instance $instance -Mode SoloBots -Mods $mods -Width 960 -Height 720 -TimeoutSeconds 600
./verification/Run-Dedicated.ps1 -Instance $instance -AcceptEula -ClientsOnly -BotCheck
./verification/Run-Dedicated.ps1 -Instance $instance -AcceptEula -ClientsOnly -LobbyCheck
```

**范围和限制**　客户端通过本机回环地址连接独立服，使用临时白名单和本地身份。赛后清空测试权限，恢复正版验证，重启同一世界。一次请求 Mojang 公钥超时，服务端仍完成启动。客户端日志有 TaCZ 部分音效资源警告，听感未测。日志中计时单位为 tick，控制台可能将准备标记显示为问号。关服写盘可能耗时数分钟，应等待正常保存结束。未验证跨机器延迟、实际正版登录、Linux/NAS、PCL 拖放、连续长局、远距离增援和全部地形。机器人不会跨维度，复杂洞穴或水域仍可能卡路。

## 旧版测试方法

这个目录只用于开发机测试，不会进发布 JAR。测试在 Windows x64 上启动一个真实的游戏客户端，使用全新的超平坦单人世界。在它的内置服务器里，`CheckRunner` 是本地客户端，`CheckHunter` 是通过 NeoForge 的模拟连接注册的 `ServerPlayer`。后者拥有正常的背包、属性和伤害判定，模拟确认传送、保活及区块批次，没有第二个画面。

测试不读取启动器账号，不需要登录信息，不开放局域网，不变更独立服 EULA。单人内置服务器覆盖不了独立服的类加载、跨机器握手、正版认证、实际网络时延和两名真人的操作感。

## 0.3.1 本地独立服联机

Windows x64，Java 21.0.7，Minecraft 1.21.1，NeoForge 21.1.268，官方 TaCZ 1.2.0-hotfix2。测试 JAR 的 SHA-256 为 `45803B99D39C68FAA93616922D2E7734858ECBA77BF2CBB2E09BA46590A2D1D7`。服务端从 ZIP 解压，客户端从 .mrpack 提取模组，两个游戏进程分别加载[仅用于测试的客户端模组](remote/RemoteCheck.java)，服务端仅装两个发行模组。客户端操作由游戏内测试代码触发，两个角色都有各自的渲染、背包、连接与网络消息。

| 实测范围 | 结果 |
| --- | --- |
| [独立服启动和管理](results/server-0.3.1.txt) | 开启正版验证与白名单，生成新世界，执行 `mh status`、`list`，保存并重启。默认 54 项配置及中文注释未被改写。 |
| [逃亡者 77 步](results/runner-0.3.1.txt) | OP 加入、等待猎人在大厅断线、确认名单即时更新、修改 600 秒为 660 秒、开局、商店购买、观察对方重连及实际命中，参与结算。 |
| [猎人 88 步](results/hunter-0.3.1.txt) | 普通玩家修改规则与越权开局均被拒绝。实测先行、100 HP 与满弹枪、延迟信号、购买面包、断线重连保留背包及 72 CP、复活保护、胜利和背包恢复。 |
| 首枪与结算 | 测试在出生点上空临时放置玻璃平台，3 格处用 TaCZ 的 `IClientPlayerGunOperator.shoot()` 只射一发，M4A1 弹量 30 → 29，对方 100 → 93 HP。随后另用两条带玩家归属的原版 `damage` 指令触发淘汰和胜负。两名角色赛前各有 3 个黏土球标记，比赛中为 0，结算后都恢复到 3，再清除标记和平台。 |
| 停服恢复 | 通过 `stop` 正常保存，撤销离线测试身份和临时 OP，恢复正版验证，同一世界重启后检查大厅、白名单和磁盘中的 660 秒规则。 |
| 纯 Java 测试 | 18 组 942 项断言，脚本见下文。 |

[猎人实射截图](../docs/screens/59-dedicated-impact.png) · [结算截图](../docs/screens/60-dedicated-results.png)

**复现**　需要 Windows、PowerShell 7 和 JDK 21，两个客户端同时运行需预留足够内存。准备好下文所述游戏实例和本地打包结果 `dist/0.3.1`，在仓库根目录运行。GitHub Release 文件名中的 `TaCZ-Manhunt` 如用于本地校验脚本，先改为 `TaCZ Manhunt`。执行前请阅读 [Minecraft EULA](https://www.minecraft.net/eula)。仅在同意为本机测试服接受协议时使用 `-AcceptEula`，该参数只写入新建的测试目录。脚本不修改日常开服目录和客户端实例。

```powershell
$test = @{
    Instance = 'D:\Minecraft\MyInstance'
    JavaHome = 'C:\Java\jdk-21'
    Dist = 'dist/0.3.1'
    Version = '0.3.1'
    AcceptEula = $true
}
./verification/Run-Dedicated.ps1 @test -ServerOnly
./verification/Run-Dedicated.ps1 @test -ClientsOnly -LobbyCheck
```

[脚本](Run-Dedicated.ps1)为每次运行新建 `.work/dedicated-<随机值>`，全程只绑定 `127.0.0.1` 和临时端口。`-ServerOnly` 采用发行包的验证与白名单设置。`-ClientsOnly` 为两个无账号脚本角色分别使用独立客户端，在白名单内临时启用离线身份。服务端临时关闭刷怪、日夜变化和被动收入，启用和平难度，先行 5 秒、信号间隔 5 秒、信号延迟 2 秒、猎人复活 4 秒、保护 2 秒。日志和截图在终端打印的独立目录内。等服务器完整停服、脚本通过且退出码为 0 后再检查结果。请勿向其他机器开放这些临时服。

**回归与排错**

- 0.3.0 重连后客户端有开火反馈，服务端枪内弹量与对方 HP 不变。对照实验中第二枪才生效，TaCZ 调试日志显示首枪触发重新校时。修复版在世界就绪后请求一次官方校时，每次登录最多处理一次，服务端已开火则跳过。修复后的两轮实射都只用首枪。
- 首次开服时 NeoForge 曾认为默认配置需要修正，替换中文注释但未改 54 个值。修复后用相同规范生成随包模板，启动、重启后比对完整文本。
- 早期测试在玩家离开后执行 `save-all flush`，两次在区块写入期间触发 60 秒看门狗。线程栈显示主线程等待 `ChunkStorage.flushWorker`，磁盘工作线程正在写入 `RegionFile`。现按日常流程直接 `stop`，由正常停服逻辑等待区块写完。保留看门狗和同步写入。慢盘下在线强制刷盘仍有风险。本机最终双端测试于 10:34:41 开始停服，10:38:11 报告所有维度保存完成，耗时约 210 秒。随后相同存档于 10:38:32 再次启动，控制台显示大厅和空白名单，验证脚本退出码为 0。
- 个别联网启动时请求 Mojang 公钥超时，另有启动完成时未出现该错误。登录测试使用本机测试身份，截图可能出现“无法验证聊天消息”。测试未使用任何正版账号，未覆盖正版登录、跨机器延迟、PCL 实际拖放、Linux/NAS 或长期运行。

## 0.3.0 战术商店与敌怪悬赏

Windows x64，Java 21，Minecraft 1.21.1，NeoForge 21.1.268，官方 TaCZ 1.2.0-hotfix2。发布 JAR 的 SHA-256 为 `8247B563E24F6FD105C9D94798CF70A0F3FB8A9CA7239113F1B575416C3A2CD2`。下方的 0.2.x 记录保留作历史对照。

| 检查 | 结果与范围 |
| --- | --- |
| [规则](logic/dev/manhunt/MatchTest.java) | Java 21，18 组 942 项断言。含价格、口径、配件索引、怪物档位、取整、关闭收入、钱包和分钟上限。 |
| [中文商店](results/market-0.3.0.txt) 与[英文商店](results/market-en-0.3.0.txt) | 从成品 .mrpack 提取两个模组，分别以 1280×720 和 960×720、界面缩放 3 启动。每次两局、156 步。验证手枪阶段拒绝全部 20 种枪、解锁后成交、主手弹药优先、展示数量与扣款、控制瓶冷却及重开。 |
| [常规对局](results/match-0.3.0.txt) | 78 步。背包与经济、射击、应急弹药、复活保护、重复击杀冷却、战报、重开与恢复。 |
| [独立服启动](results/server-0.3.0.txt) | 成品 ZIP 解到空目录，运行 Start.bat。识别 NeoForge、TaCZ、附属模组。到 EULA 提示退出，保留 `eula=false`，没有创建世界。 |
| 安装包 | 83 个服务端文件，54 项设置，中英文各 323 个翻译键。验证 JAR 与两端成品内的副本一致，服务端含 ARSENAL.md。 |

**怎样测交易**　[Market.java](match/Market.java) 通过客户端按键和界面选择 M1911 开局，先买 .45 ACP 再买 AK-47。脚本另外用服务器指令逐项下单并比对 CP、实收物品和枪内装填数。52 个普通订单和 3 个带共享冷却的订单覆盖 55 项商品。配件逐一调用 TaCZ 的 `IGun.allowAttachment`，120 种组合有 60 种能直接安装。测试没有逐个操作 Z 键改装界面。第一轮脚本曾在世界加载时抢先点击，修复后以实际面板出现为准。

**怎样测投掷**　把买到的瓶子交给原版投掷物实体，在受控距离命中模拟玩家或旁边地面。核对闪光、迟缓 II、迅捷、瞬间治疗 II 和滞留失明。直接治疗使血量从 50 变为 58。障眼云延迟 10 tick 生效。测试结束时移除测试药云，正式游戏沿用原版世界的自然消散机制。

**怎样测收益**　按顺序击杀僵尸、骷髅、苦力怕、两只烈焰人和僵尸，入账分别为 5、7、9、12、7、0 CP。另一个玩家击杀最小史莱姆与岩浆怪，均无收入，随后卫道士和唤魔者合计 40 CP。新一局重新计数。监守者、凋灵等未逐一生成实杀，分档另由纯规则测试核对。

**边界**　真人追逃节奏、各枪型网络延迟与交火时间、PCL 实际导入、Linux/NAS、独立服进世界和跨机器握手仍待验证。实测时 TaCZ 部分拔枪或收枪音效资源有警告，未试听。原版配方通知可能短暂遮挡右上角 CP，按 B 或 Esc 仍能关闭商店。

## 0.2.1 无限时屠龙

Windows x64，JDK 21.0.7，Minecraft 1.21.1，NeoForge 21.1.268，官方 TaCZ 1.2.0-hotfix2。附属 JAR 的 SHA-256 为 `C5527715642A2635485A60D91CC801C7428183D573BD3CAC77F44ED542762B23`。

| 检查 | 覆盖范围 |
| --- | --- |
| [规则测试](logic/dev/manhunt/MatchTest.java) | 16 组 571 项断言。按游戏秒推进超过 24 小时，验证追杀不超时、时钟正向、CP 封顶、重开限时局、断线淘汰与命数。该项在 JVM 内模拟时间。 |
| [无限时两局](results/dragon-0.2.1.txt) | 从客户端成品包提取两个模组。56 步验证 B 键切换、输入 0、非法设置拒绝、保存同步、4 秒先行、6 秒主武器解锁、30 秒收入、击杀归属、跨维度结算和重开后的猎人胜利。 |
| [限时五局](results/settings-0.2.1.txt) | 217 步回归设置权限、冲突、商店与计时、HP、独立命数、掉落、指南针、Glock 17 与 M1911 公平开局。 |
| [独立服启动](results/server-0.2.1.txt) | 完整解压 ZIP 后运行 Start.bat，识别 0.2.1、NeoForge 和 TaCZ，停在 EULA 提示，保留 `eula=false`。 |
| 安装包校验 | 82 个服务端条目，54 项规则和中英文各 296 条文案。核对两个成品包和单独 JAR 的 SHA-256，测试模组未随包发布。 |

**屠龙验证方法**　[Dragon.java](match/Dragon.java) 先让模拟猎人在主世界击杀一只临时生成的末影龙，确认对局继续。随后将本地逃亡者传送到末地临时平台，依据原版龙战斗管理器记录的 UUID 找到该世界的龙。脚本向龙头施加归属于逃亡者的致命 `playerAttack` 伤害，观察 NeoForge 的 `LivingDeathEvent`、客户端获胜回执、玩家返回主世界和赛前生命恢复。第二局由猎人击败逃亡者。

**尚未覆盖**　完整跑图、原版传送门进入末地、TaCZ 子弹击龙、床爆炸的归属、两名真人通过独立服跨维度追杀，以及 PCL 拖放和 Linux/NAS 启动。内置服测试的原版进度弹窗可能短时遮挡小屏上的部分战报。

## 0.2.0 交付版本

附属 JAR 的 SHA-256 为 `0A0853E8707CD1353D76966E5283A8794D3DE1B3A029DC5918D535790B8CAC8F`。成品客户端与服务端各解压了一份，两个模组逐个比对，客户端包、服务端包、单独 JAR 一致。测试模组仅由复现脚本临时加入。

| 验证项目 | 结果与边界 |
| --- | --- |
| Java 21 独立规则测试 | 14 组 490 项断言通过，含 54 项设置的边界值、预设、双队命数、保护、掉线、限时胜负、同额 CP、手枪限购和重开归零 |
| [五局设置测试](results/settings.txt) | 217 步覆盖 B 键设置、权限、冲突、存盘、独立掉落与命数、指南针、两款统一手枪开局。最后两局分别核对三人每个背包槽及 CP，均一致。退出码 0，关服后磁盘配置与保存时一致。 |
| [对局记录](results/match-0.2.0.txt) | 77 步完成。真实客户端加一名模拟猎人，服务端触发击杀、交易结算与重开。各维度保存完毕，进程退出码 0 |
| [追踪记录](results/signals-0.2.0.txt) | 从最终 .mrpack 提取模组，追加测试模组后进入真实客户端。39 步完成，含第三名观众、计时胜利与速度回落。各维度保存完毕，进程退出码 0 |
| [独立服启动摘录](results/server-0.2.0.txt) | 最终 ZIP 内 82 个条目和原始输入逐项核验。空目录解压运行 Start.bat，识别 NeoForge、TaCZ 与附属模组，生成 eula=false 后按预期停止。没有接受 EULA 或在专服进入世界 |
| 离线管理 | 在测试服务器目录放入已关闭的临时客户端测试世界，用 JDK 21 运行 Arena.java new。归档成功，CRC 通过，level-name 已切换，原 arena/level.dat 仍在 |
| PCL | 复核 Modrinth 格式 1、根清单、加载器版本、两个 JAR 的 SHA-512 与解压运行。没有在 PCL 窗口里做拖放或完成安装 |

**打包复核**　在 JDK 21.0.7 下从 Git 源码 ZIP 再次运行 `tools/Build.ps1`，结果与发行 JAR 的 SHA-256 一致。`tools/Verify-Release.ps1` 同时检查中英文各 285 条文案、54 项设置和手册条目。测试模组与账号、日志、世界、EULA 文件均未放入客户端或服务端包。

**仍需真人验证**　两台客户端与独立服的握手、延迟和实际战斗节奏，Linux 与 NAS 启动，跨维度和击龙，崩溃恢复与长时间运行。模拟测试世界最后保存可能花数分钟，请勿在写盘时强制退出。

**画面与声音**　以中文 960×720、界面缩放 3 验证设置和统一配装。中文 1280×720 用于常规对局与定位测试。英文对局已在修正零先行出生点之前单独跑过，英文小屏上的长提示可能缩略。自动测试关闭音量，日志中有 TaCZ 拔枪、收枪音效资源警告。未验证听感。

### 无需游戏的规则测试

```sh
javac --release 21 -encoding UTF-8 -Xlint:all -Werror -d build/logic src/main/java/dev/manhunt/Setting.java src/main/java/dev/manhunt/Match.java src/main/java/dev/manhunt/View.java src/main/java/dev/manhunt/ArmsMarket.java src/main/java/dev/manhunt/Catalog.java src/main/java/dev/manhunt/MobRewards.java verification/logic/dev/manhunt/MatchTest.java
java -cp build/logic dev.manhunt.MatchTest
```

## 复现

需要 JDK 21、PowerShell、可运行图形客户端的环境，以及一个已安装完成的 Minecraft 1.21.1 + NeoForge 21.1.268 实例。脚本使用合并后的版本 JSON、原版资源与库，适合 `versions/<版本名>/<版本名>.json` 已含完整 `arguments` 和 `libraries` 的实例。只有 `inheritsFrom` 的 JSON 无法直接使用。

在项目根目录执行。把路径替换为自己安装的位置，如已配置 `JAVA_HOME` 或 `javac.exe` 可省去 `JavaHome`。

```powershell
$run = @{
    Instance = 'D:\Minecraft\MyInstance'
    Version = '1.21.1-NeoForge_21.1.268'
    JavaHome = 'C:\Java\jdk-21'
}
$ta = 'libs/official/tacz-neoforge-1.21.1-1.2.0-hotfix2.jar'
$addon = 'build/libs/taczmanhunt-0.4.0.jar'

# 商店、手枪限购、枪包检查、药瓶投掷与敌怪收益
./verification/Run-Client.ps1 @run -Mode Market -Mods @($ta, $addon) -Width 1280 -Height 720 -Scale 3 -TimeoutSeconds 650
./verification/Run-Client.ps1 @run -Mode Market -Mods @($ta, $addon) -Language en_us -Width 960 -Height 720 -Scale 3 -TimeoutSeconds 650

# 无限时设置、末地击杀归属、结算与猎人胜利
./verification/Run-Client.ps1 @run -Mode Dragon -Mods @($ta, $addon) -Width 960 -Height 720 -Scale 3 -TimeoutSeconds 650

# 仅验证 TaCZ 和模拟玩家能进世界
./verification/Run-Client.ps1 @run -Mode Smoke -Mods @($ta)

# 验证真实附属模组与两人对局
./verification/Run-Client.ps1 @run -Mode Match -Mods @($ta, $addon)

# 独立验证诱饵、远距追击、第三人中途观战及计时胜利
./verification/Run-Client.ps1 @run -Mode Signals -Mods @($ta, $addon) -TimeoutSeconds 650

# 验证 B 面板、战斗规则、指南针、双方复活和统一手枪开局
./verification/Run-Client.ps1 @run -Mode Settings -Mods @($ta, $addon) -Width 960 -Height 720 -Scale 3 -TimeoutSeconds 650

# 英文、320 × 240 的游戏内逻辑分辨率，使用完整默认计时
./verification/Run-Client.ps1 @run -Mode Match -Mods @($ta, $addon) -Language en_us -Width 960 -Height 720 -Scale 3 -DefaultTimers
```

自动测试时请让客户端自行完成，避免切换物品或移动玩家。脚本为每次测试创建 `.work/multi/run-时间戳/`，只复制显式列出的模组和测试辅助 JAR。该目录的 `logs/latest.log`、`steps.txt`、`*.png`、`PASS.txt` 或 `FAIL.txt` 便于定位问题。成功以脚本正常结束和 `PASS.txt` 同时出现为准。首次加载枪包和保存世界可能较慢，可通过 `-TimeoutSeconds 600` 调整超时。没有网络时可能出现 Mojang 公钥请求失败，不能据此推断线上登录可用。

`Match` 默认只在本轮临时实例的配置模板中设置先行 12 秒、复活 4 秒、保护 2 秒、信号间隔 5 秒和延迟 2 秒。加 `-DefaultTimers` 保留发行版计时。断言依据官方默认枪包与默认经济数值。它通过 B 键绑定打开面板，调用游戏按钮选择阵营、配装、准备、开赛和交易。模拟玩家通过 Brigadier 发送命令。

射击测试调用 TaCZ 的 `IGunOperator.shoot` 和 `reload`，记录 3 格外 AK-47 命中躯干和头部的服务端事件、生命变化和弹量。僵尸与猎人的致命伤用服务端 `playerAttack` 触发，以稳定检查奖励和复活分支。测试将最后一名逃亡者调至 4 HP，再让猎人发射 TaCZ 子弹完成最后一击。该流程不能测出实际连续射击的击倒耗时。

`Signals` 单独将追逐时间设为 30 秒，并沿用上面的短计时。逃亡者在原地留下诱饵后移动 192 格，第三名模拟玩家 `CheckVisitor` 在比赛期间进入。脚本核对首个定位仍在诱饵所在的区块，下一次定位切换到真实区块，并检查猎人移动速度、受击取消和靠近后的速度恢复。最后让计时自然结束，核对逃亡者胜利及观众的原游戏模式恢复。

`Settings` 从默认配置开始。第一轮通过 B 键面板选预设、撤销、跨页编辑并保存，检查普通玩家的修改请求、过期版本和不合法的组合都遭拒绝。脚本读取两名玩家收到的快照，核对清除准备状态，重新开赛后验证 140 HP、5 秒先行、90 秒追逐、120 CP、商店倍率、额外备弹、AK-47 爆头以及单命猎人胜负。第二轮由管理员通过同一保存协议切换为仅用指南针追踪，验证猎人保留装备、逃亡者两条命、背包和穿戴物掉落、补发与保护。指南针断言检查猎人副手物品的目标维度与方块坐标，指针动画仍需真人观察。

第三轮由 `CheckPartner` 加入，与本地玩家组成双逃亡者队，取消先行时间。猎人用副手触发服务端右键事件，验证切换目标、连续点击冷却、六秒采样间隔内的旧坐标、被追踪者阵亡后的自动切换，以及猎人掉落物资且关闭补发后只带追踪指南针重生。第二、三轮还通过服务器背包菜单触发真实拾取和丢弃动作，分别检查未开启死亡掉落时光标中的物品归还背包，以及把绑定指南针拖出背包后只返还一把。

第四、五轮改成一名逃亡者对两名猎人，分别保留突击、支援和侦察三种职业偏好。管理员在 B 面板切换统一手枪，脚本检查零先行时间下三人的出生位置不重叠，逐格比对三人背包、弹匣与弹膛、备用弹药及初始 CP。Glock 17 局检查主武器禁购、9 mm 购买、真实开火、丢枪补发和死亡重发。M1911 局关闭限购时间，验证 .45 ACP 购买和耗尽后的应急补弹，再检查是否能立刻购买主武器。

**分侧出生与手枪**　[最终版实机图](../docs/screens/33-glock-hud.png)中能看到对面两名猎人。测试世界为超平坦，两局均从 (0, −12)、(0, 12)、(4, 12) 三个水平坐标开局。不同职业各领同一把满膛手枪、60 发备弹与测试设置的 200 CP。Glock 17 近距离命中 7 HP、耗弹一发。M1911 购入 14 发 .45 ACP 后扣 8 CP，耗尽能领 15 发应急弹。M1911 未做实射测试。原始测试记录保留了预期的越权、跨字段冲突与错误数值拒绝。

**同图重赛会保留地面物品。** 一次联测中，第三轮猎人在中心重生时捡到第二轮逃亡者掉落的 M4A1。猎人原本使用 AK-47，配置也已关闭补发。存档显示其背包只有 M4A1 与指南针。复测时把第二轮的两个死亡地点都移离出生点，仍严格检查猎人重生后只带指南针。测试脚本不清除地面物品。要公平地开始新比赛，建议归档后换图。

每轮独立解析临时实例的 `config/taczmanhunt-server.toml`，与预期设置逐项比对。设置回归测试的前四轮保留 `first-round.toml` 至 `fourth-round.toml`，最后一轮保留 `verified-settings.toml`。客户端正常关闭后脚本再比对最后一轮文件与磁盘配置的 SHA-256。该检查覆盖落盘和关服过程，未模拟断电或再次启动。

需要手动检查按键、鼠标悬停、换弹和显示时，用 `-Mode Interactive` 代替 `-Mode Match`。客户端会停留在临时世界里，模拟玩家仅在线，不自动入队。可以先执行 `/execute as CheckHunter run mh join hunter`，再执行 `/execute as CheckHunter run mh ready`，本地角色按 B 选择逃亡者并准备。完成后从游戏菜单正常退出。

## 0.1.0 开发机记录

2026-12-25，Windows x64，JDK 21.0.7，Minecraft 1.21.1，NeoForge 21.1.268，TaCZ 1.2.0-hotfix2。下表按附属 JAR 的 SHA-256 前缀区分构建。步骤数包含操作、等待和截图。

| 构建 | 场景 | 实测范围 |
| --- | --- | --- |
| `40E30203E2E5` | 英文 960×720，短计时 Match | 58 步。按 B 操作英文面板、交易、命中、重连、复活、猎人获胜与再开。此前测试脚本使用旧的 T1 键，服务器拒绝了这笔订单，测试改用在售 T2 后重跑通过。 |
| `A620A8D92D4C` | 中文 960×720，默认计时 Match | 76 步。三种首发配装、余额与满背包拒付、改名原料、售出限额、怪物与 PvP 收益、重复击杀冷却、真实射击与换弹、猎人胜利及中止后的赛前数据恢复。 |
| `A620A8D92D4C` | 中文 1280×720，Signals | 39 步。一次诱饵、下一次真实定位、18% 移速、受伤立即取消、10 秒恢复、靠近取消、中途观战限制、计时胜利和角色恢复。 |
| `88630A30B434` | 中文 1280×720，短计时 Match | 77 步。再次验证商店与战斗流程，首次击杀通知显示 +35 CP，重复击杀未奖励。最终枪击触发猎人获胜，战报显示逃亡者击杀 2、阵亡 1、击怪 1。再开一局，切换侦察配装后中止，原背包与属性恢复。 |
| `88630A30B434` | 中文 1280×720，成品解包 Signals | 39 步。三人在线，192 格诱饵测试、追击加速、观战限制及计时胜利完成。 |

在 `88630A30B434` 的 `02-hud.png` 中，多行进度消息与生命条之间有空隙。进入对局的过渡帧仍可能短暂显示赛前的 20 HP 和未同步完整的物品栏。服务端与客户端读取的生命上限均为 100，[稳定后的画面](../docs/screens/05b-hud.png)中已显示完整装备、100 HP 和 TaCZ 弹量。最终版本没有重测英文。

AK-47 在 3 格处的躯干命中事件为 9 HP，爆头为 13.5 HP，弹量从 30 降至 28。生命条的取整与命中后自然回血会影响稍后看到的数字。默认计时这一轮，命中头部 5 tick 后的净扣血约为 12.83 HP。日志还出现过 TaCZ 拔枪或收枪音效资源缺失警告。自动化客户端关闭游戏音量，未验证音效听感。

## 真正联机时继续核对

1. 使用全新的专服测试世界。由服主自行阅读并接受 EULA 后开服，保持正版验证。两名玩家使用各自账号及相同版本的模组登录，只给一人管理员权限。
2. 先在 B → 对局设置 → 补给轮换 Glock 17 和 M1911。验证非管理员只能查看、保存时准备状态被重置。再尝试两队不同命数与掉落、跨维度时的指南针，以及按 F 将指南针换到主手后的轮换操作。各自按 B 选择不同阵营。非管理员尝试开局、结束，确认被拒绝。开局前在背包和末影箱各放一个能辨认的物品，记录等级和位置。
3. 确认先行期猎人不能购买或伤害逃亡者，放行后信号按延时与粗略区块位置更新。两方轮换射击、换弹、脱战回血，观察实际网络下的命中反馈和受击后撤退时间。
4. 交易时测试满背包、连点购买、没有库存、改名原料、换容器和欠款。猎人死亡后等待复活，重复击杀同一人，核对首次奖励和重复奖励冷却。
5. 在追逐和复活等待中分别退出重连。让另一名玩家中途加入，确认观战限制。再测击杀最后一名逃亡者、限时存活、末影龙及管理员中止。每次核对原背包、末影箱、位置、经验和生命上限。
6. 在 100 HP 默认规则下实测近处霰弹、林间冲锋枪和远距离栓动步枪。对照 [枪械手册](../docs/ARSENAL.md)，让队友同时站在不同距离，确认投掷物的敌我效果。核对两人同一分钟内各自的打怪额度，切换手中武器并观察对应的弹种排序。
7. 使用测试世界验证正常关服与重启后的恢复。核对地图里放下的物品和改动是否保留。玩家数据恢复不能清理地图或容器，下一局需要干净地形时应按部署说明另开世界。
