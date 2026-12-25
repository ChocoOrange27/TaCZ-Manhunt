# TaCZ Manhunt 0.1.0 · 独立服务端

这是供房主在本机或自有 NAS 部署的私人运行目录。已装好 Minecraft 1.21.1、NeoForge 21.1.268、TaCZ 1.2.0-hotfix2、附属模组及运行库，不含 Java、账号、存档和 EULA 授权。请勿上传整份服务端或把它发给玩家。朋友只需客户端包。

## 开服

1. 将 ZIP 完整解压到**新的空目录**。给服务器准备 64 位 Java 21，推荐 JDK 21，以便使用备份工具。确保 `java -version` 为 21，或将 `JAVA_HOME` 指向 Java 21 根目录。默认堆内存 1–4 GB，机器还需为系统和 Java 堆外内存预留空间。可改 `user_jvm_args.txt`。
2. Windows 双击 `Start.bat`。Linux 或有兼容 Java 的 NAS 在解压目录执行 `sh start.sh`。使用普通用户，确保该目录可写。首次启动会生成 `eula.txt` 并停止。请服主自行阅读 [Minecraft EULA](https://www.minecraft.net/eula)，仅在同意时自行将文件内的 `eula=false` 改成 `eula=true`，保存后再次启动。
3. 等到控制台出现 `Done`。默认开启正版验证和白名单，控制台为每位玩家执行 `whitelist add 玩家名`，也包括房主。建议只给房主执行 `op 房主名`，也可完全由控制台启动和中止对局。控制台命令不加斜杠。
4. 同机用 `localhost`，同一局域网用服务器的内网地址。默认端口为 TCP 25565。远程朋友需能访问该地址和端口，例如通过你们已有的私有组网。包不会自动修改防火墙或路由器。所有人使用同版整合包。
5. 进服按 **B** 加入阵营、选配装，再准备。双方至少各一人。房主点「开始追杀」或输入 `mh start`。战中按 B 买卖物资。中途加入的玩家旁观至下局。
6. `mh status` 查看阶段、时间、队伍及余额。`mh stop` 以平局中止并恢复赛前状态。结果页可直接换队、重新准备。停服请在赛后执行 `stop`，等到保存结束再关闭窗口。不要强制结束进程。

Windows 启动器优先使用 `JAVA_HOME`，其次尝试 Minecraft 的 java-runtime-delta，再找 PATH。Linux 的运行参数与原生网络库来自 NeoForge 安装器。Windows 已验证到 EULA 检查，Linux、ARM NAS、外网连接以及独立服首次进世界仍需实测。排错先看 `logs/latest.log`，核对 Java 版本、白名单、EULA 及客户端的两个模组版本。

## 对局与配置

- 玩家基础生命 100 HP。默认不改 TaCZ 原伤害、爆头或护甲。逃亡者先行 30 秒，再坚持 20 分钟或亲手击杀末影龙即可获胜。猎人淘汰全部逃亡者即胜。每多一名猎人，逃亡者多 5 秒先行和 15 CP，最多按 4 人加成。
- 追逐期间每 20 秒暴露一次 6 秒前的 16 格网格中心，不发高度。猎人看到最近信号的相对方向与粗略距离。逃亡者可在物资页花 45 CP 留下信号诱饵，下次定位报告购买地点，冷却 100 秒。猎人距同维度信号超过 160 格且脱战 10 秒，移动速度加成 18%。此加成不修改枪械。
- 猎人阵亡保留装备，扣当前 CP 的 20%，上限 20。等待 15 秒后重返战斗，保护 4 秒，攻击对手时解除。若逃亡者在主世界远离起点，优先从其周边已加载的安全地表增援，避开附近 64 格内的逃亡者。否则返回起点。请用 `setworldspawn` 在安全的开阔地设置起点。
- B 面板出售未改名的原木、煤炭、铁锭、金锭、钻石、绿宝石。一次卖出当前可结算的数量，超出钱包或本分钟额度的部分留在背包。每局 80 CP，钱包上限 450。打怪 5 CP、敌方玩家 35 CP，同一受害者 120 秒内重复击杀不再给钱。售卖每分钟 120 CP，敌怪每分钟 40 CP，正式追杀每 30 秒发 6 CP。空枪按「应急弹药」获得 15 发，冷却 90 秒。
- `config/taczmanhunt-server.toml` 已附默认值。建议停服改动。时间单位为秒。若世界目录已有 `serverconfig/taczmanhunt-server.toml`，请检查世界级覆盖。设置 `pursuitDistance=0`、`decoyCost=0` 可分别停用提速和诱饵。设 `regenHPPerSecond=0` 关闭额外脱战恢复。物资价格受 `shopPriceScale` 调整，诱饵单独定价。信号周期至少比延迟多 1 秒。
- 游戏内指令包括 `/mh`、`/mh join runner`、`/mh join hunter`、`/mh kit assault`、`/mh kit scout`、`/mh kit support`、`/mh ready`、`/mh leave`、`/mh buy bread`、`/mh sell iron`、`/mh rescue`。管理命令需要 OP 2 级。若开局进度消息影响视野，服主可自行设置 `gamerule announceAdvancements false`。
- 丢失全部枪械后，「应急弹药」可免费补发初始枪一次。每局一次，与补弹共享冷却。若两队所有人都掉线，时间到达且双方仍在宽限期时按平局处理。

## 存档边界、备份与换图

**使用独立的小游戏世界。** 开局前保存背包、末影箱、血量、食物、经验、药效、模式与位置，赛后恢复。掉线宽限 90 秒，回到同局不重新发枪。离线超时视作淘汰，计时结束时需有在线且存活的逃亡者才能靠时间取胜。重启会放弃当前比赛，在下次登录时读取玩家存档中的赛前快照。请先让玩家恢复再卸载模组。

建筑、掉落、箱子、床的重生点、进度和世界时间不会随结算回滚。临时物资可以留在地图里。朋友间可在同一张图接着玩，公平的新局请换图。不要把本包混入常用生存服或从旧包直接覆盖新包。

先 `stop` 停服，打开终端进入解压目录。需要完整 JDK 21。

- `java Arena.java backup` 将当前世界、服务器属性和比赛配置写入 `backups`，逐个复核 ZIP 条目的 CRC。
- `java Arena.java new` 先做同样的备份，再把 `level-name` 改为新的时间戳目录。重启自动生成新地图，旧世界原样保留。回到旧图时停服，将 `level-name` 改回旧目录名即可。备份中含玩家数据，妥善保管。
- 工具仅处理本目录下由字母、数字、下划线和短横线组成的世界名。运行中或检测到异常路径时拒绝换图。不支持 Java 源文件执行的 NAS 可在停服后手动复制完整目录，再调整 `level-name`。

## 来源

[NeoForge 安装指南](https://docs.neoforged.net/user/docs/server/) · [官方 TaCZ 发布包](https://modrinth.com/mod/timeless-and-classics-zero/version/ynVt8gti) · [TaCZ 源码](https://github.com/MCModderAnchor/TACZ/tree/3d994ee93683a0e6f6234bb07b49bd1fb26e26a2)

TaCZ 署名 Serene Wave Studio、Timeless Squad 及 MUKSC 等移植贡献者，原版 JAR 未作修改，上游声明 GPL3 / CC BY-NC-ND 4.0。独立附属模组使用 GPL-3.0-only。Minecraft 及第三方库归各自权利人。
