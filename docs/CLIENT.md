# TaCZ Manhunt 客户端

**首次加入**　用 Java 21 启动整合包，进入好友的独立服，按 **B** 选阵营和配装。两队各至少一人，所有参赛者点击「准备就绪」后，由管理员点「开始追杀」。新手推荐突击，M4A1 已装填，背包另有 60 发 5.56 弹。

## 用 PCL 导入

1. 用普通用户权限打开 PCL，将完整的 **`.mrpack`** 文件拖到主窗口。保留文件扩展名，无需解压。给新实例取一个没有用过的名字并确认。
2. 等待安装完成，选择新实例，确认使用 64 位 Java 21。包内已带两份模组，启动器还可能需要联网获取 Minecraft、NeoForge 及运行库。
3. 启动后在模组列表核对下表。进入「多人游戏」，填入房主提供的地址。各玩家使用独立的游戏账户，若开启白名单，请房主提前添加你的游戏名。

| 组件 | 匹配版本 | 获取方式 |
| --- | --- | --- |
| Minecraft Java 版 | 1.21.1 | 自备游戏与账户 |
| NeoForge | 21.1.268 | 由启动器安装 |
| [官方 TaCZ](https://modrinth.com/mod/timeless-and-classics-zero/version/ynVt8gti) | 1.2.0-hotfix2，NeoForge 1.21.1 | 包内原版 JAR |
| TaCZ Manhunt | 0.1.0 | 包内独立附属 JAR |

PCL 拖入方式见[官方安装帮助](https://github.com/Meloong-Git/PCLHelp/blob/master/Minecraft/%E6%95%B4%E5%90%88%E5%8C%85%E5%AE%89%E8%A3%85.xaml)。部分构建会在安装前提示「PCL 不再提供 MC 下载功能」，这是 [PCL 导入代码](https://github.com/Meloong-Git/PCL/blob/main/Plain%20Craft%20Launcher%202/Modules/Minecraft/ModModpack.vb) 中的功能开关。若遇到这个提示，使用下方手动方式。

### 已有实例或导入功能不可用

1. 准备一个单独的 Minecraft 1.21.1、NeoForge 21.1.268 客户端实例并选用独立游戏目录。也可以用[官方 NeoForge 安装器](https://neoforged.net/)配合原版启动器，按[客户端安装说明](https://docs.neoforged.net/user/docs/client/)选择 `Install client`。先启动到主菜单，再关闭游戏。
2. 用压缩软件打开本项目的 `.mrpack`，将 `overrides/mods/` 下的两个 JAR 复制到刚才实例的 `mods/`。Windows 自带工具若无法识别，可先将整合包的**副本**改名为 `.zip`。不要把整个 `overrides` 目录或 `.mrpack` 本身放进 `mods`。
3. 确认只有一个版本的 TaCZ 和一个版本的附属模组。保留内置默认枪包即可。不要同时装旧版移植包、源码包或 Forge 1.20.1 版。

## 第一局

| 默认按键 | 操作 |
| --- | --- |
| B | 大厅、补给、战报。也可输入 `/mh`。 |
| 鼠标左键 / 右键 | 射击 / 瞄准 |
| R / G | 换弹 / 切换射击模式 |
| Z | 手持枪械打开 TaCZ 改装界面 |
| Esc | 关闭当前界面 |

**逃亡者**先走，至少一人活到追杀计时结束，或由逃亡者击杀末影龙即可获胜。**猎人**要淘汰所有逃亡者，阵亡后默认等待 15 秒复活。默认先行 30 秒，追杀 20 分钟。猎人人数占优时逃亡者有额外的先行时间和 CP。定位指向先前所在区块的中心，看到「附近」就该留意地形、脚步和枪声。

**缺弹时先找掩体。** 按 B 在弹药页购买对应口径，按 R 装填。可出售原木、煤炭、金属锭、钻石等资源，也能通过打怪和击杀敌人获得 CP。点击出售会按钱包容量和本分钟额度批量出售该类资源。手持打空的枪，且没有同口径存弹时，使用「应急弹药」可免费领 15 发，默认冷却 90 秒。交易时对局继续计时。

如果身上已没有任何枪，点同一个按钮可补领一次本局初始枪。每局只补枪一次，和免费弹药共享冷却。

**用好定位间隔。** 逃亡者可在 B → 物资买一次信号诱饵。比如在河边留下信号，再乘船顺流离开。下一次扫描会把猎人引向上船的地点。等下一轮定位恢复正常，你还有机会在新位置设伏。诱饵默认花 45 CP，冷却 100 秒。猎人距同维度的最近信号超过 160 格并脱战 10 秒后有 18% 移速加成。受击或命中对手后加速结束。

**配件适配**　T2 红点可装在 M4A1、MP5A5、AK-47、MK14 上，垂直握把适用于 M4A1、MP5A5、MK14。M870 不支持这两款配件。详见[枪械数据和对照测试](BALANCE.md)。

## 遇到问题

- 按 B 无反应时先关闭其他界面，检查「选项 → 控制 → 按键绑定 → TaCZ 追杀」中的「大厅与战场补给」。冲突时可以重绑。若 `/mh` 也无法使用，请房主确认服务端装了相同版本。
- 进服时提示模组版本或网络通道不匹配，先比较上表四项。反复失败时使用只含这两个 JAR 的独立实例，排除第三方模组或自定义枪包影响。
- 等待猎人放行、复活或观战期间无法交易。出售自定义过的物品、背包没有空间、余额不足或达到额度时也可能无法完成交易。
- 不要用珍贵的生存地图试开服。对局会实际改变地形和箱子内容。赛后恢复角色数据不等于回滚整个世界。

## 维护者打包与复核

从项目根目录使用 PowerShell，按实际输出目录调整路径。普通玩家无需运行脚本。

```powershell
$pack = @{
    Mod = 'build/libs/taczmanhunt-0.1.0.jar'
    Tacz = 'libs/official/tacz-neoforge-1.21.1-1.2.0-hotfix2.jar'
    Output = 'dist/TaCZ Manhunt-0.1.0.mrpack'
}
./tools/Pack-Client.ps1 @pack
./tools/Pack-Client.ps1 @pack -VerifyOnly
```

脚本按 [Modrinth 格式 1](https://support.modrinth.com/en/articles/8802351-modrinth-modpack-format-mrpack) 创建 ZIP，根目录放 UTF-8 的 `modrinth.index.json`。清单固定 Minecraft 和 NeoForge 版本，`files` 为空，因为两份 JAR 都随包提供。脚本重读压缩包，核对四个条目、依赖版本、说明和两份 JAR 的 SHA-512，并输出整包 SHA-256。用 `-VerifyOnly` 可单独对照原始输入复检。脚本不会收集个人实例、账户、服务器列表、设置或存档。结构校验不覆盖 PCL 的实际下载、账户登录与图形客户端联机。

包内 `overrides/TaCZ-Manhunt-NOTICE.txt` 记录来源和校验值。TaCZ 来自 Serene Wave Studio 与 Timeless Squad，NeoForge 移植贡献来自 MUKSC/TACZ-1.21.1。随包保留[官方发布版](https://www.curseforge.com/minecraft/mc-mods/timeless-and-classics-zero/files/10115790)完整文件，上游声明为 GPL3 / CC BY-NC-ND 4.0，详见[官方源码](https://github.com/MCModderAnchor/TACZ/tree/3d994ee93683a0e6f6234bb07b49bd1fb26e26a2)。该包供私人对局使用，外部分发前请核对各组件许可与平台规则。
