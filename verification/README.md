# 客户端与内置服务器联测

这个目录只用于开发机测试，不会进发布 JAR。测试在 Windows x64 上启动一个真实的游戏客户端，使用全新的超平坦单人世界。在它的内置服务器里，`CheckRunner` 是本地客户端，`CheckHunter` 是通过 NeoForge 的模拟连接注册的 `ServerPlayer`。后者拥有正常的背包、属性和伤害判定，模拟确认传送、保活及区块批次，没有第二个画面。

测试不读取启动器账号，不需要登录信息，不开放局域网，不变更独立服 EULA。单人内置服务器覆盖不了独立服的类加载、跨机器握手、正版认证、实际网络时延和两名真人的操作感。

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
$addon = 'build/libs/taczmanhunt-0.1.0.jar'

# 仅验证 TaCZ 和模拟玩家能进世界
./verification/Run-Client.ps1 @run -Mode Smoke -Mods @($ta)

# 验证真实附属模组与两人对局
./verification/Run-Client.ps1 @run -Mode Match -Mods @($ta, $addon)

# 独立验证诱饵、远距追击、第三人中途观战及计时胜利
./verification/Run-Client.ps1 @run -Mode Signals -Mods @($ta, $addon) -TimeoutSeconds 650

# 英文、320 × 240 的游戏内逻辑分辨率，使用完整默认计时
./verification/Run-Client.ps1 @run -Mode Match -Mods @($ta, $addon) -Language en_us -Width 960 -Height 720 -Scale 3 -DefaultTimers
```

自动测试时请让客户端自行完成，避免切换物品或移动玩家。脚本为每次测试创建 `.work/multi/run-时间戳/`，只复制显式列出的模组和测试辅助 JAR。该目录的 `logs/latest.log`、`steps.txt`、`*.png`、`PASS.txt` 或 `FAIL.txt` 便于定位问题。成功以脚本正常结束和 `PASS.txt` 同时出现为准。首次加载枪包和保存世界可能较慢，可通过 `-TimeoutSeconds 600` 调整超时。没有网络时可能出现 Mojang 公钥请求失败，不能据此推断线上登录可用。

`Match` 默认只在本轮临时实例的配置模板中设置先行 12 秒、复活 4 秒、保护 2 秒、信号间隔 5 秒和延迟 2 秒。加 `-DefaultTimers` 保留发行版计时。断言依据官方默认枪包与默认经济数值。它通过 B 键绑定打开面板，调用游戏按钮选择阵营、配装、准备、开赛和交易。模拟玩家通过 Brigadier 发送命令。

射击测试调用 TaCZ 的 `IGunOperator.shoot` 和 `reload`，记录 3 格外 AK-47 命中躯干和头部的服务端事件、生命变化和弹量。僵尸与猎人的致命伤用服务端 `playerAttack` 触发，以稳定检查奖励和复活分支。测试将最后一名逃亡者调至 4 HP，再让猎人发射 TaCZ 子弹完成最后一击。该流程不能测出实际连续射击的击倒耗时。

`Signals` 单独将追逐时间设为 30 秒，并沿用上面的短计时。逃亡者在原地留下诱饵后移动 192 格，第三名模拟玩家 `CheckVisitor` 在比赛期间进入。脚本核对首个定位仍在诱饵所在的区块，下一次定位切换到真实区块，并检查猎人移动速度、受击取消和靠近后的速度恢复。最后让计时自然结束，核对逃亡者胜利及观众的原游戏模式恢复。

需要手动检查按键、鼠标悬停、换弹和显示时，用 `-Mode Interactive` 代替 `-Mode Match`。客户端会停留在临时世界里，模拟玩家仅在线，不自动入队。可以先执行 `/execute as CheckHunter run mh join hunter`，再执行 `/execute as CheckHunter run mh ready`，本地角色按 B 选择逃亡者并准备。完成后从游戏菜单正常退出。

## 真正联机时继续核对

1. 使用全新的专服测试世界。由服主自行阅读并接受 EULA 后开服，保持正版验证。两名玩家使用各自账号及相同版本的模组登录，只给一人管理员权限。
2. 各自按 B 选择不同阵营。非管理员尝试开局、结束，确认被拒绝。开局前在背包和末影箱各放一个能辨认的物品，记录等级和位置。
3. 确认先行期猎人不能购买或伤害逃亡者，放行后信号按延时与粗略区块位置更新。两方轮换射击、换弹、脱战回血，观察实际网络下的命中反馈和受击后撤退时间。
4. 交易时测试满背包、连点购买、没有库存、改名原料、换容器和欠款。猎人死亡后等待复活，重复击杀同一人，核对首次奖励和重复奖励冷却。
5. 在追逐和复活等待中分别退出重连。让另一名玩家中途加入，确认观战限制。再测击杀最后一名逃亡者、限时存活、末影龙及管理员中止。每次核对原背包、末影箱、位置、经验和生命上限。
6. 使用测试世界验证正常关服与重启后的恢复。核对地图里放下的物品和改动是否保留。玩家数据恢复不能清理地图或容器，下一局需要干净地形时应按部署说明另开世界。
