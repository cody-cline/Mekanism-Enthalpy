# 1.21.1 高阶工厂

从焓能学 0.1.3 起，终极工厂可用附属的安装器继续升级。把对应安装器拿在手里右击工厂即可。也可以把工厂拆下，放到工作台中央，按 JEI 中的升档配方合成。

| 生产线 | Mekanism Extras | Evolved Mekanism |
| ---: | --- | --- |
| 9 | 终极 | 终极 |
| 11 | 绝对 | 超频 |
| 13 | 至尊 | 量子 |
| 15 | 寰宇支配 | 致密 |
| 17 | 悖论无限 | 多元 |
| 19 | — | 创造 |

两条路线从同一个终极工厂出发。两种附属同时安装时，使用绝对安装器进入 Extras 路线，使用超频安装器进入 Evolved 路线。后续在所选路线内逐级升级。Evolved 1.3.0-fix3 默认的最高等级安装器直达多元，创造档另升。焓能学的创造工厂提供 19 条生产线，仍消耗原料和能量。

## 哪些机器可以升级

- 熔岩、感应、磨粉、离心分离、多驱冲压
- 流体灌装、结晶、有机灌注、药水酿造

仅安装 Extras 时新增 52 个型号，仅安装 Evolved 时新增 65 个，同时安装时新增 117 个。未安装这两个附属时，保留原有 13 类、52 个工厂型号。高阶方块依赖对应的附属。已有高阶设备的存档应保留原附属，移除前请备份存档。

## 升级、配置与储能

- 对正在加工的工厂使用安装器，可保留已付进度。拆机走工作台时沿用原机拆装所能携带的数据。若要保留在制批次，建议直接用安装器。
- 机器等级和整体组件等级各自独立。机器里已有的整体组件与增幅继续生效。支持自动均分的工厂可以复制均分设置。跨级复制使用 Mekanism 配置卡。
- 生产线仍整排显示。窗口较窄时，界面会等比缩小，同时调整槽位点击区域和 JEI 留白。
- 有限能量立方的容量和有限输入输出速率一起提高。硬化整体组件与稳态通量线圈合用时两者都是基础值的 9 倍，叠加扩容 IV 为 27 倍。详见[线圈与扩容](energy-coils.md)。

## 整合包调整

升级配方位于 `data/mekenthalpy/recipe/factory/<等级>/<工艺>.json`。例如绝对感应工厂使用 `factory/absolute/metal_reclaiming.json`。每条配方均检查对应附属是否加载。修改材料时保留中央的前一级工厂以及 `mekanism:mek_data`，以便在合成时迁移库存和部件。

扩展方块使用 `mekenthalpy:<等级>_<工艺>_factory`。Extras 等级依次是 `absolute`、`supreme`、`cosmic`、`infinite`。Evolved 等级依次是 `overclocked`、`quantum`、`dense`、`multiversal`、`creative`。点名同类终极工厂的组件规则同时适用于高阶工厂。可以使用 `#mekenthalpy:higher_factories` 选中全部已加载的高阶工厂。

## 0.1.3 验证结果

基于 Minecraft 1.21.1、NeoForge 21.1.267、Mekanism 10.7.19.85，附属分别使用 Extras 1.4.1、Evolved 1.3.0-fix3、Mekanism Card 2.4.2。下表中的三个附属环境均加载了 Mekanism Generators。

| 环境 | 结果 |
| --- | --- |
| 基础环境 | 450 项通过 |
| 仅 Extras 分支 | 42 项通过，检查 52 次逐级安装与 52 次合成 |
| 仅 Evolved 分支 | 42 项通过，检查 65 次逐级安装、65 次合成及 13 次最高等级安装器直升 |
| 双分支和 Mekanism Card | 42 项通过，检查 117 次安装、117 次合成和对应的方块存档读回 |

各环境有重复用例。单独装一个分支时也检查另一分支的方块、物品、方块实体和配方没有注册。双分支测试还执行了 配置卡复制，另对原生工厂、能量立方、焓能学工厂及错误机种组合做了单点或批量粘贴检查。

九档熔岩工厂分别满线加工一批圆石。按原配方运行 80 刻，每条线消耗 40,000 J，产出 125 mB 岩浆。其中 17 线消耗 680,000 J、产出 2,125 mB，19 线消耗 760,000 J、产出 2,375 mB。其余 12 类在九个等级分别检查新增末线的实际产物和扣能，包括感应工厂的三种输入。测试覆盖代表配方，未穷举所有整合包配方。

客户端在双分支环境打开过 13 类工厂，检查了窄屏显示与最右侧物品槽取放。背景遮罩修正后，单独安装 Extras 的小窗口复核了感应、流体精炼、冲压和熔岩四类。Evolved 单独安装的客户端检查中途停止。117 个型号的存档验证使用方块实体序列化和重新载入。另用正式 JAR 在未安装发电模块的独立服中放置绝对药水酿造、悖论无限熔岩和创造感应三种工厂，执行数据重载与保存，停止进程后重新启动，三台工厂均在原坐标读回。未做长期满载压测。

候选版在缺少 Mekanism Generators 时出现过反应堆扫描与资源报错。0.1.3 对 Extras 1.4.1 和 1.4.2 分别在不安装发电模块、同时安装 Evolved 的环境下跑了 5 项无界面测试。两个版本均通过全部 117 个型号的注册、安装、工作台合成和加工检查。检查了 MEK 锅炉、感应矩阵的同步映射以及可选反应堆与配方的启用状态。安装发电模块时，42 项联合测试验证了反应堆同步与原配方正常保留。

### 复验方法

附属包仅用于测试。将 Mekanism Generators 放在 `run/machine-deps/generators`，将 Extras、Evolved 和 iGleeLib 放在 `run/machine-deps/extended`，将 Mekanism Card 及 GuideME 放在 `run/machine-deps/cards`。各目录只放每个依赖的一份对应版本。测试配置按需选择文件。`factoryOnly` 验证不装发电模块的场景，可用 `-PextrasTestJar=路径` 指定另一份 Extras 发行包。

```powershell
.\gradlew.bat -PmachineChecks=extras runPhase2GameTestServer
.\gradlew.bat -PmachineChecks=evolved runPhase2GameTestServer
.\gradlew.bat -PmachineChecks=cards runPhase2GameTestServer
.\gradlew.bat -PmachineChecks=factoryOnly runPhase2GameTestServer
```
