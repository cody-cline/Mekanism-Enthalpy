# 发电增幅

## 发电专用增幅

以下增幅用于 MEK 发电机，需要硬化整体组件。

| 增幅 | 默认效果 | 适用机组 |
| --- | --- | --- |
| 燃料回收增幅 | 单位燃料产电 ×1.25 | 生物能发电机 |
| 输出线圈增幅 | 自动送电速率 ×2 | `#mekenthalpy:mekanism_generators` |
| 发电节流增幅 | 按缓冲空余比例降低产生的功率 | `#mekenthalpy:mekanism_renewable_generators` |

数据包位于 `data/mekenthalpy/mekenthalpy/augments/`。燃料回收使用 `fuel_duration_multiplier`，范围 1 至 1.5。输出线圈使用 `energy_export_multiplier`，范围 1 至 4。节流使用 `throttle_minimum_rate`，范围 0 至 1，设定额定生成速率的下限占比，默认值为 0。倍率均向下取整，服务器的专精增幅开关适用于这些部件。

## MEK 原版燃气与液体发电机

燃气发电机安装硬化整合组件后，可通过机内「组件与增幅」窗口安装一枚燃气增压增幅。默认燃烧速率上限乘 2，MEK 继续按罐内燃料和储能空位限制当刻用量。每毫桶燃料的能量产出沿用对应的 MEK 燃料数据。整合包可覆盖 `gas_burn_rate_augment.json` 中的 `gas_burn_rate_multiplier`，范围为 1 至 4。工作台配方和配方解锁随 Mekanism: Generators 加载。 [MEK 10.7.19.85 燃气发电循环](https://github.com/mekanism/Mekanism/blob/v1.21.1-10.7.19.85/src/generators/java/mekanism/generators/common/tile/TileEntityGasGenerator.java)

热力发电机和生物能发电机可装已有的流体扩容增幅，默认把各自燃料罐乘 1.5。原生进液面和燃料类型照旧。取下增幅后，超容量的燃料随方块和拆装物品保存，机器继续按原来的每刻用量消耗，待存量低于新上限后恢复进液。 [热力发电机](https://github.com/mekanism/Mekanism/blob/v1.21.1-10.7.19.85/src/generators/java/mekanism/generators/common/tile/TileEntityHeatGenerator.java) · [生物能发电机](https://github.com/mekanism/Mekanism/blob/v1.21.1-10.7.19.85/src/generators/java/mekanism/generators/common/tile/TileEntityBioGenerator.java)

本地 1.21.1 验证包按同样的半罐氢气和空储能条件实测。燃气发电机从每刻消耗 128 mB 产出 25,600 FE，提高至 256 mB 和 51,200 FE。只剩三个单位燃料的储能空位时，恰好消耗 3 mB 并在满仓后停止。存档读回保留燃料、储能和部件，卸下后恢复原生速率。热力与生物能机组均从 24,000 mB 扩到 36,000 mB，超量燃料通过拆装保留并按原速消耗。专项记录见 `run/generator-augments-qa/production.log`。

## 风光、月光与生物能发电

风光发电增幅适用于 MEK 的风力发电机、太阳能发电机和高级太阳能发电机。装入硬化整合组件或更高等级后，每台可装一枚。先按原版的光照或风力求出发电量，再应用增幅。默认倍率为 1.25，按 FE 向下取整。已有的激发场限制器和储能空位继续限制当刻实际入账。 [太阳能](https://github.com/mekanism/Mekanism/blob/v1.21.1-10.7.19.85/src/generators/java/mekanism/generators/common/tile/TileEntitySolarGenerator.java) · [风力](https://github.com/mekanism/Mekanism/blob/v1.21.1-10.7.19.85/src/generators/java/mekanism/generators/common/tile/TileEntityWindGenerator.java)

月光发电增幅可装在两种原版太阳能发电机上。默认在 13,000 至 23,000 游戏时刻的夜间窗口发电，上限为机组额定产电的 25%。普通太阳能需要上方无遮挡。高级太阳能的九格采光区至少五格接通天空，出力再乘露天比例。会降水的生物群系遇降水时保留晴夜产电的 20%。月光出力可吃到风光发电增幅，继续受原机红石与储能约束，热力蒸发塔读取的真实日照判定照旧。 [高级太阳能的九格采光](https://github.com/mekanism/Mekanism/blob/v1.21.1-10.7.19.85/src/generators/java/mekanism/generators/common/tile/TileEntityAdvancedSolarGenerator.java)

现有多环泵注器可装在生物能发电机。每份生物燃料仍转成 200 mB 生物乙醇，每个成功产电刻消耗 1 mB。单位产电应用原配方的 `fuel_duration_multiplier`，取整后作为该刻的完整发电量。预检与结算共用这一数值，储能放不下时等待。MEK 的能源页同步该刻实际入账的 FE。 [生物能发电机](https://github.com/mekanism/Mekanism/blob/v1.21.1-10.7.19.85/src/generators/java/mekanism/generators/common/tile/TileEntityBioGenerator.java)

1.21.1 默认测试数据下，生物能从 350 提升到 437 FE/mB。风光增幅分别将三台测试机组从 44、264、60 提升到 55、330、75 FE/t。晴夜普通和高级太阳能实测 12、75 FE/t，两枚增幅合用为 15、93 FE/t。测试覆盖原生进料、满仓暂停、红石停机、顶盖遮挡、装卸、存档读回以及采光信号。记录见 `run/wind-solar-bio-qa/power-final.log`。

## 热转电与乙烯增效

发电效率增幅可装入热力发电机和燃气发电机。硬化整合组件即可安装，每台限一枚。可与燃气增压或输出线圈配合，所需槽位由整合组件开放。数据包的 `generator_efficiency_multiplier` 默认 1.25，接受 1 至 1.5。

热力发电机按当前温差进行热转电，增幅提高原生发电量并以内建模拟实际释放的热量为上限。罐内岩浆、邻接岩浆和外接热源使用同一转换规则。机器仍由原生热账本扣热、维护液位和处理热交换。 [MEK 热力发电机](https://github.com/mekanism/Mekanism/blob/v1.21.1-10.7.19.85/src/generators/java/mekanism/generators/common/tile/TileEntityHeatGenerator.java)

燃气机组只对 `mekanism:ethene` 应用该倍率，按内部燃烧刻向下取整。机组用同一份 FE 值预检储能空位、限制本刻燃烧、扣除原生燃料并结算发电。氢气按原生燃料数据结算。实际产电量同步到机组能源页。 [MEK 燃气发电机](https://github.com/mekanism/Mekanism/blob/v1.21.1-10.7.19.85/src/generators/java/mekanism/generators/common/tile/TileEntityGasGenerator.java)

默认测试数据下，热力发电机在相同温度下消耗 10 mB 岩浆的当刻实测从 112 FE 提高到 140 FE。被动岩浆和电阻加热工况也逐项核对了热量与发电。在外接热源的连续测试中，电阻加热器支出 100,000 FE，发电机回收 52,683 FE。乙烯从 28,200 提高到 35,240 FE/mB。保持燃气增压组件装在同一台机上，氢气在发电增效装卸前后均为 200 FE/mB。记录见 `run/generator-efficiency-qa/power-verified.log`。

## 附属发电机

| 附属版本 | 本轮接入 |
| --- | --- |
| Evolved Mekanism 1.3.0-fix3 | 23 种有限产能的风力、太阳能和月能机组支持风光发电增幅。七档太阳能另支持月光发电增幅。月能机组仍按自身的夜间采光结算。普通太阳能板与九格大板各用自己的采光范围。 |
| Mekanism: MoreMachine 1.4.2 | 大型风力机支持风光发电增幅。大型热力机支持发电效率增幅和扩容储罐构造。大型燃气机支持燃气增压和仅作用于乙烯的发电效率增幅。太阳能热力发电机支持发电效率增幅和工作液罐扩容。 |
| Mekanism Advanced Generators 2.3.2 | 八档普通板和八档大型板支持整合组件、风光、月光、节流和输出增幅。合成升阶及合并沿用机器部件继承。大板拆成四块普通板之前需先取出部件并放出扩容保留的储能。 |
| Mekanism Gizmo 0.3.1 | 风力合并机支持整合组件、输出线圈、风光和节流。热力合并机支持整合组件、输出线圈、发电效率和岩浆罐扩容。 [发行版](https://www.curseforge.com/minecraft/mc-mods/mekanism-gizmo/files/9848229) |
| Compact Mekanism Machines 0.2.0 | x2 至 x532480 的十档压缩风机支持整合组件、输出线圈、风光和节流。紧凑型工业涡轮机支持整合组件和发电效率增幅。紧凑裂变反应堆支持整合组件与冷却侧扩容。两台机组的水罐需低于流体容量上限才能安装流体扩容。 [发行版](https://www.curseforge.com/minecraft/mc-mods/compact-mekanism-machines-unofficial-edition/files/7017871) |
| Compact Mekanism Machines Plus 0.4.0 | 紧凑聚变反应堆支持整合组件、工作水和蒸汽罐扩容以及外壳热转电增效。 [发行版](https://www.curseforge.com/minecraft/mc-mods/compact-mekanism-machines-plus/files/7005423) |
| Compact Fusion Hephaestus Edition 1.4.8 | 紧凑硅岩反应堆支持整合组件、工作水和含钋蒸汽罐扩容。扩容以其服务器配置中的基础容量为准。 [发行版](https://www.curseforge.com/minecraft/mc-mods/compact-fusion-hephaestus-edition/files/9738581) |

大型燃气机先根据自己的燃烧倍率提出扣料量，再以实际燃料余量和储能空位结算增幅生效时的每个内部燃烧刻。氢气对照保持原有 FE 和用量。大型热力机在自身的热转电计算完成后应用增益，回收量仍受本次实际释放的热量限制。 [MoreMachine 发行版](https://modrinth.com/mod/mekanismmoremachine/version/l1cANyIJ)

太阳能热力发电机沿用原机的发电计划，把增幅后的效率同时用于储能预检和产电结算。增益适用于每单位热量产电低于 1 FE 的工况，增益后的转换率以 1 FE 为限。在相同初始温度下，一次消耗 100 mB 水并把 20 mB 钠转成过热钠，产电由 41 提升到 51 FE。储能放不下本次发电量时，工作水与冷却剂保留在原罐。 [MoreMachine 原生发电计划](https://github.com/lostmyself8/Mekanism-MoreMachine/blob/v1.4.2-1.21.1/src/main/java/com/jerry/meklg/common/tile/generator/TileEntitySolarHeatGenerator.java)

MoreMachine 在安装 Mekanism: Generators 时注册这台机组，发电效率增幅的合成与解锁采用同一个加载条件。 [MoreMachine 注册入口](https://github.com/lostmyself8/Mekanism-MoreMachine/blob/v1.4.2-1.21.1/src/main/java/com/jerry/mekmm/Mekmm.java)

普通太阳能按照单块采光面检查遮挡，九格板按原来的面板位置采样。月光只接入本机的电力结算，蒸发塔继续读取真实日照。适用增幅页按照实际方块和服务端规则展示条目，创造级机组默认排除。 [Evolved Mekanism 发行版](https://modrinth.com/mod/evolved-mekanism/version/i5vqaE5K) · [Advanced Generators 发行版](https://modrinth.com/mod/mekanism-moresolarpanels/version/qGP6cB1Z)

### 压缩、合并与紧凑机组

压缩风机沿用原生压缩倍率，Gizmo 合并机按内置风机的实际数量计算基准。风光与节流增幅在这一步之后结算，原能源页显示实际入账。带组件的风机可通过原配方压缩，合并已存 FE、兼容部件和一件充电物品。槽位冲突时配方阻止合并，原料可取回。

0.1.3-rc.2 在紧凑型工业涡轮机计算可用储能空间前调整每单位蒸汽的产电量。硬化整合组件可安装一枚发电效率增幅。默认参数下，在初始蒸汽量 16,000 mB 的测试中，一刻消耗 8 mB 蒸汽并回收 8 mB 水，产电由 204,800,000 J 提升至 256,000,000 J。MEK 选择 FE 显示时对应 81.92 与 102.4 MFE。储能已满或不足以接收一个蒸汽单位时，消耗与新增发电量均为零。面板及能源页签显示同一份实际入账量。MEK 原版多方块工业涡轮机的规则保持原样。

紧凑型工业涡轮机、聚变机和硅岩反应堆的原生出料每刻可处理整个储能缓冲。组件页展示有效的扩容项。发电、燃料、蒸汽与冷凝水仍由各机组原生流程计算。MoreMachine 太阳能热力发电机另可使用化学品扩容，冷钠入口和过热钠出口的默认容量各由 24,000,000 mB 增至 36,000,000 mB。

合并运行实测 Gizmo 风力机用两台原版风机和一台 x8 压缩风机，产电从 600 提升至 750 FE/t。热力合并机用 20 mB 岩浆的当刻产电从 164 提升至 205 FE。压缩配方合并两台风机的 12,345 和 6,789 FE，并读回了增幅和电池。三台紧凑机组都实测了原生加工、扩容、卸件与超容量存档读回。完整附属组合与原生发电模块的回归各通过 32 项，记录见 `run/extended-generator-qa/extended-verified.log` 和 `run/extended-generator-qa/base.log`。

紧凑裂变默认水罐已经达到 `2,147,483,647 mB`，可直接扩充钠和加热后的冷却剂罐。将附属配置中的基础水罐调到上限以下时，组件页会提供流体扩容。紧凑硅岩机组直接根据燃料量和附属配置计算 FE，并用同一额定值预检储能，继续用原生燃料结算。 [紧凑裂变](https://www.curseforge.com/minecraft/mc-mods/compact-mekanism-machines-unofficial-edition/files/7017871) · [紧凑硅岩](https://www.curseforge.com/minecraft/mc-mods/compact-fusion-hephaestus-edition/files/9738581)

本轮紧凑裂变分别核对了 20,000 mB 水变成蒸汽、200,000 mB 钠变成过热钠，燃料和废料照常结算。紧凑聚变在同样的耗料、耗水和蒸汽产量下，外壳转电从 498 提高到 622 FE。紧凑硅岩在同样的燃料结算下，从 2,000,000 mB 水产生 200,000,000 mB 含钋蒸汽。两个蒸汽罐都通过扩容、卸件和超容量读回验证。

### 大型多方块机组

机组成型后，从原有主面板或端口打开「组件与增幅」。同一机组的所有面板共用一套部件。整合组件、增幅、可用能源和介质跟随 MEK 的原生多方块缓存，拆下一块外壳再成型也能读回。若卸件会让现有存量超出新容量，先从原生端口导出超量部分。缩小结构或降低数据包的容量倍率时，MEK 会在成型时按新容量截断存量。 [MEK 多方块缓存](https://github.com/mekanism/Mekanism/blob/v1.21.1-10.7.19.85/src/main/java/mekanism/common/lib/multiblock/MultiblockCache.java) · [成型检查](https://github.com/mekanism/Mekanism/blob/v1.21.1-10.7.19.85/src/main/java/mekanism/common/lib/multiblock/MultiblockData.java)

| 机组 | 可用效果 |
| --- | --- |
| MEK 工业涡轮机 | 整合组件扩大储能，流体扩容增幅扩大冷凝水仓。蒸汽仓容量和压力继续按转子及原生结构计算。 |
| MEK 裂变反应堆 | 整合组件与流体、化学品扩容作用于冷却水、冷钠、蒸汽和过热钠。裂变燃料和核废料保留原生容量。 |
| MEK 聚变、Extras 硅岩、Better Fusion 聚变 | 整合组件扩大储能，流体与化学品扩容扩大冷却水和原生蒸汽仓，发电效率增幅只提高外壳散热转电量。增益仍以原生热账本已释放的热量为限。 |

涡轮机与聚变机组的原生出电已经允许每刻送出整个储能缓冲。Evolved Mekanism 的 APT 用电处理化学品。Mekanism Lasers 的储能结构和矿石加工机分别处理能源转储与矿石生产。Mekanism Magic 的灵气、源质和光能发生器使用各自的魔法资源体系。 [MEK 发电机组](https://github.com/mekanism/Mekanism/tree/v1.21.1-10.7.19.85/src/generators/java/mekanism/generators/common/content) · [Mekanism Extras 1.4.1](https://github.com/lostmyself8/Mekanism-Extras/releases/tag/v1.4.1-1.21.1) · [Better Fusion 1.5.9rc1](https://modrinth.com/mod/better-fusion-reactor-for-mekanism/version/C7Xjk3uY) · [Mekanism Lasers](https://github.com/Ominox0/mekanism_lasers)

原生发电模块与附属同装两组各通过 33 项，MEK 本体基础回归通过 424 项。专项使用五种原生结构构建器，核对端口共用、扩容、卸件、共享缓存序列化、物理拆壳重组以及外壳无部件副本。原版聚变和 Better Fusion 的同温测试从 58 提升到 72 FE，硅岩反应堆从 116 提升到 145 FE。涡轮机保持实际蒸汽消耗与冷凝水产量一致，满储能时暂停耗汽。记录见 `run/multiblock-generator-qa/base-complete.log`、`run/multiblock-generator-qa/extended-accepted.log` 和 `run/multiblock-generator-qa/regression.log`。

原生聚变、硅岩及 Better Fusion 的流体和化学品端口可用空手操作打开它们所属结构的原生控制器。控制器的热量页读取同一套冷却剂与蒸汽数据。Better Fusion 的缓存保存在独立的 `mekanism_mekenthalpy_bfr_fusionreactor.dat` 中，首次加载时可从旧共用文件导入带反应性字段的 Better Fusion 记录。 [端口与存档决策](architecture-decisions.md#adr-159聚变端口打开原生控制器better-fusion-使用独立存档键)

打包客户端与独立服共同验证了六台机组，其中裂变使用水冷与钠冷两台。重启前后共打开 24 次主面板和端口。已装部件、兼容清单、组件窗口内的像素以及储能和冷却剂读数逐项相同。Better Fusion 测试样本保存了 3,000,000,000 FE、4,000,076 mB 水和 400,000,048 mB 蒸汽。用混合旧档模拟原生存档键冲突时，两种聚变机组也都按原值读回。验收记录见 `run/multiblock-live-qa/attempt-05.log` 和 `run/multiblock-live-qa/legacy-03.log`。

简体中文沿用 MEK 的「聚变反应堆」命名。Better Fusion 的热量、燃料和统计页共用这个标题。效率、逻辑适配器及端口提示使用对应中文。Mekanism Lasers `1.1.10.3-c` 的多方块储能说明、能量转换器和矿石复制矩阵通过 `description.mekanism.*` 读取说明。焓能学在相应的语言键提供补译。 [Better Fusion 发行版](https://modrinth.com/mod/better-fusion-reactor-for-mekanism/version/C7Xjk3uY) · [Mekanism Lasers 发行版](https://www.curseforge.com/minecraft/mc-mods/mekanism-lasers/files/8383748)

打包后的简体中文客户端逐项核对这 238 个词条，复开六台测试机组的主面板和端口。Better Fusion 从主面板和端口分别打开了热量、燃料、统计和反应效率页，标题和效率栏文字正常显示。完整记录见 `run/multiblock-live-qa/attempt-locale-02/client-restart.log`。

## 验收

`0.1.0-alpha.29` 构建成功，74 项 GameTest 通过。发电测试覆盖原生增幅页、适用机型校验、满仓、实际区块文件读回和卸下组件后的超容量续烧。先后燃烧两份煤，已点火一批仍兑现 10,000 J，新批次恢复 8,000 J。发电机拆装后恢复两种已装部件及完整的 47,000 J 储能。

客户端实际点击安装两个发电专精。燃料回收机满仓时保留 249 tick，线缆送出的 57,960 J 中有 10,000 J 由该份煤产生。输出线圈通过 MEK 通用线缆在 10 tick 内送出 2,560 J。截图位于 `run/buffer-generator-qa/client/screenshots/`。

`alpha.88` 构建成功，294 项必需 GameTest 通过。固体燃料实测最后 7 J 补满储能、满仓暂停、区块读回和卸下增幅后准确结算。岩浆机在半空时按 40 J/t 生成，近满时按实际空位继续缓发，单次只取一份 125 mB 燃料。

独立服从 `alpha.87` 读回还剩 199 个额定刻的煤批次，节流先产出 7 J。再次重启并拆下增幅后，通过 MEK 通用线缆收到 55,953 J，其中 48,000 J 是原缓冲，7,953 J 是剩余燃料。另一台发电机在燃烧过程中热重载 `throttle_minimum_rate` 为 0.25，每刻生成从 1 J 变为 10 J，按实际输出继续记账。记录见 `run/chemical-capacity-qa/gametest-alpha88-rerun.log`、`server-alpha88-native-and-throttle.log` 和 `server-alpha88-throttle-reload.log`。

`alpha.113` 构建与 362 项必需 GameTest 通过。七类发电机均可安装辅助反应室。两份煤先后向实际 MEK 线缆提供 7,200 J 和 8,000 J。岩浆在 9,000 J 组合批次的最后 40 J 经部分节流、区块读回和拆卸后精确结清。打包独立服热重载功率 3 倍和效率 0.75 后，已点火的煤继续按 80 J/t 和原 90 刻预算续烧，新煤按 120 J/t 和 50 刻预算点火。独立服正常保存退出。记录见 `run/chemical-capacity-qa/gametest-alpha113-reaction-chamber.log` 和 `server-alpha113-reaction-chamber.log`。
