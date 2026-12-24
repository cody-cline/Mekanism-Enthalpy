# 1.21.1 扩容附魔

扩容对应 CoFH 的 Holding。适用装备可在原版附魔台获得，也可用附魔书经铁砧合并。原版获取规则默认有四级，容量按物品上保存的实际等级结算。默认每级增加基础容量的 50%，扩容 IV 为 3 倍，扩容 XII 为 7 倍，扩容 XXXII 为 17 倍。整体组件和增幅先按各自规则结算，再乘扩容倍率，最终容量受各存储接口的数据格式约束。 [CoFH 发行说明](https://github.com/CoFH/Version/blob/main/thermal/changelog.md) · [Holding 注册源码](https://github.com/CoFH/CoFHCore/blob/1.20.x/src/main/java/cofh/core/common/enchantment/HoldingEnchantment.java)

| 适用器具 | 增加的容量 |
| --- | --- |
| 钻头、电锯、磁铁 | 储能 |
| 洒水壶 | 储液 |
| 便携储液罐 | 储液 |
| 焓能学背包 | 实际物品槽。超过 54 格时分页 |
| 经验水晶 | 完整经验点及等量液态经验 |
| MEK、Extras 和 Evolved 各四档有限能量立方、流体罐和化学品罐 | 手持和放置后的储能、储液或化学品容量 |
| 上述三个模组各四档有限箱柜 | 手持和放置后的单品种储量，最高 2,147,483,647 件 |
| MEK 能量板、网络读取器、便携传送器、振动读取器、原子分解机、电动弓、Meka工具、两款自由助跑器及四件 MekaSuit 装甲 | 储能 |
| MEK 两款喷气背包、潜水罐和火焰喷射器 | 化学品 |
| MEK 餐壶和滴管 | 餐壶的营养膏容量，以及滴管所用的流体或化学品容量 |
| 精妙存储的箱子、木桶、四类限量木桶和潜影盒 | 各六档的原生单槽堆叠上限 |
| 精妙存储的六档储罐 | 手持和放置后的储液容量。扩容等级相同的储罐可组成罐塔 |
| 精妙背包的六档背包 | 随身和放置后的原生单槽堆叠上限，可与堆叠升级叠加 |
| AE2 五档普通 ME 物品和流体存储元件 | 存储字节容量。种类上限和每种素材的字节开销由 AE2 计算 |
| AE2 附属的普通大容量盘、DISK、FE 盘、量子盘和 ECO 盘 | 各附属实际使用的存储字节容量 |

容量降低时，已有物品、电量、流体和经验仍可取出，先降到新容量内再补给。附魔倍率、附魔等级及适用装备由 `data/mekenthalpy/enchantment/holding.json` 和 `mekenthalpy:enchantable/holding` 标签指定。

默认扩容 IV 把基础背包从 9 格增加到 27 格。深渊整合组件配合扩容 IV 时，54 格扩大到 162 格。背包的物品组件最多保存 256 格。超出当前容量的库存可以在原分页取回，自动拾取和手动存入按当前容量结算。

使用 Mekanism 原生物品储能、流体或化学品组件容器的装备由 `mekenthalpy:enchantable/native_holding_equipment` 管理。装甲、喷气背包等保留原有介质验证和充放速率。

精妙存储先按原生堆叠升级算出每格上限，再应用扩容倍率。以基础堆叠为 64 的物品为例，扩容 IV 使普通槽达到 192 件，搭配四级堆叠升级时达到 3,072 件。箱子扩容等级相同才能合并为双箱。打包、重放与原地升档沿用精妙存储的库存迁移，附魔随原版附魔组件保存。 [精妙核心的槽位容量接口](https://github.com/P3pp3rF1y/SophisticatedCore/blob/1.21.x/src/main/java/net/p3pp3rf1y/sophisticatedcore/inventory/InventoryHandler.java)

精妙储罐的扩容与原生堆叠升级相乘。给已经有液体的储罐去除附魔后，原有液量可以继续抽出。罐塔拆分时，原生分液规划使用拆后各部分的实际容量，拆下的罐和仍放置的部分分别保留附魔。 [精妙储罐的容量接口](https://github.com/P3pp3rF1y/SophisticatedStorage/blob/1.21.x/src/main/java/net/p3pp3rf1y/sophisticatedstorage/block/TankStorageWrapper.java)

精妙背包沿用原生背包等级与堆叠升级。普通物品单槽默认可放 64 件，扩容 IV 可放 192 件，同时装四级堆叠升级可放 3,072 件。背包升档时附魔随原生配方继承。 [精妙背包的库存包装器](https://github.com/P3pp3rF1y/SophisticatedBackpacks/blob/1.21.x/src/main/java/net/p3pp3rf1y/sophisticatedbackpacks/backpack/wrapper/BackpackWrapper.java)

AE2 普通磁盘可经附魔台或铁砧获得扩容。默认扩容 IV 将 1k 磁盘从 1,024 增至 3,072 字节。只存一种物品时，容量从 8,128 增至 24,512 件。盘的升档沿用 AE2 原生配方，继承附魔和存量。用砂轮去除附魔后，超过新容量的货物仍可通过 ME 网络取出。普通磁盘腾出空间后恢复写入。 [AE2 字节与种类说明](https://guide.appliedenergistics.org/1.21.1/ae2-mechanics/bytes-and-types/)

### AE2 附属磁盘

| 附属 | 已接入的磁盘 |
| --- | --- |
| MEGA Cells | 1M 至 256M 物品盘、流体盘和化学品盘 |
| Applied Mekanistics | 1k 至 256k 化学品盘 |
| Applied Flux | 1k 至 256M 普通 FE 盘，具体档位随已装附属注册 |
| AE2 Things Reforged、AE2 MEGA Things | 普通物品 DISK 和最高至 256M 的物品、流体、化学品 DISK |
| AE Additions | 大容量物品盘、流体盘、化学品盘、Super Cell，以及带相应依赖的 DISK |
| Bigger AE2 | 物品、流体、化学品、FE 量子盘 |
| NeoEcoAE | 普通、量子、MEGA 4G、放射性化学品及三种全能盘，随材料和存储后端启用 |

化学品盘和依赖 AE2 Things 的附属 DISK 随实际依赖启用。ExtendedAE 的无限供给盘、销毁盘以及 Bigger AE2 与 NeoEcoAE 的数字奇点盘使用各自的原生机制。

此前同装配置下通过 121 种附属磁盘的字节容量核对与 19 个代表磁盘的存储、读回和超容量取出。MEGA Cells 的 256M 物品盘只存一种物品时，从 2,130,706,432 件提高到 6,425,673,728 件。Applied Flux FE 盘去除附魔后，原生 ME 写入和物品直接充电都会保留超容量的电量。

### ECO 存储矩阵

用铁砧将单个矩阵放在左边，焓能学的扩容书放在右边。附魔 ID 为 `mekenthalpy:holding`。LE9 是系列等级，普通 256M 与 MEGA 4G 的注册 ID 和基础容量不同。不同模组即便都翻译成「扩容」，也不能据此认定为同一个附魔。

| 产品系列 | 数量 | 需要的存储后端 |
| --- | ---: | --- |
| 物品、流体，各三档 | 6 | NeoEcoAE 与 AE2 |
| FE、化学品，各三档 | 6 | 分别使用 Applied Flux、Applied Mekanistics |
| 物品、流体、FE、化学品量子矩阵 | 4 | Bigger AE2 以及对应介质的后端 |
| MEGA 4G 物品、流体、能量和化学品 | 4 | MEGA Cells 以及对应介质的后端 |
| 放射性化学品，各三档 | 3 | MEGA Cells 与 Applied Mekanistics |
| 全能、复合全能、量子全能，各三档 | 9 | AE2 OmniCells |

0.1.1 正式包在安装对应依赖、未装神化的测试服中，前 16 种能够经铁砧取得成品。新增的 16 种从本轮开发版起接入。大宗、数字奇点和无限供给没有常规的可扩展字节上限，保持原规则。此清单不涵盖未测试的其他专用介质。

测试普通扩容 IV 时先写入 17 单位，实际取走铁砧成品并核对经验和两格输入，再超过原容量写入、保存和全量取出。去除扩容时保留超量数据，在容量恢复前禁止继续写入，最后一个字节未填满也不例外。全能盘另测物品与流体共存。OmniCells 用 UUID 标识存储，复制一个带同一 UUID 的物品不能获得独立的第二份库存。

对照 [NeoEcoAE 21.3.1 的普通盘注册](https://github.com/DancingSnow0517/NeoECOAEExtension/blob/21.3.1/src/main/java/cn/dancingsnow/neoecoae/all/NEItems.java)、[MEGA 物品注册](https://github.com/DancingSnow0517/NeoECOAEExtension/blob/21.3.1/src/main/java/cn/dancingsnow/neoecoae/integration/megacells/NEMegaItems.java)和[全能盘库存](https://github.com/DancingSnow0517/NeoECOAEExtension/blob/21.3.1/src/main/java/cn/dancingsnow/neoecoae/integration/ae2omnicells/ECOUniversalStorageCell.java)。按不同存储后端独立实现，未分发上游代码及材质。

0.1.3-rc.4 起，能量立方放置后与物品形态都计入整体组件、线圈和扩容。容量、电池槽的输入输出速率、手持充放电和方块自动输出同步提高。MEK 安装器可带着附魔和存量逐级升档。工作台合成升档先迁移附魔与部件再转移存量，目标容器装不下所有资源时暂缓合成。见[能量立方倍率](energy-coils.md)。

独立储罐在物品栏内也使用已安装的储罐部件。默认强化整合组件、对应介质的扩容增幅和扩容 IV 合计提供 9 倍原容量。服务端组件倍率设置作用于储罐部件，最终结果由介质的数值类型承载。

## 运行扩容专项

将 AE2 OmniCells 1.1.6 加入下方的 `ae2Addons` 组，可额外覆盖九种全能盘。日志 `MKE_ECO_SURVIVAL_ANVIL_OK count=32` 表示完整组合的铁砧和存储检查都已通过。使用 `-PholdingChecks=apothic` 时，神化按经验点扣费，测试会按铁砧报价准备恰好足够的经验。

测试源码随项目保存在 `src/gameTest/holding`，第三方 JAR 由测试者在本机提供。按下表将每组的 JAR 直接放在 `run/holding-deps/<组名>/` 下。每组使用单独的测试世界 `run/holding-checks/<组名>/`，运行时读取正式数据。依赖仅加入测试类路径。

| 组名 | 本组实测依赖 | 运行范围 |
| --- | --- | --- |
| `backpacks` | Sophisticated Backpacks 3.26.23.2263、Sophisticated Core 1.5.42.2496 | 六档背包的附魔、自动化、堆叠升级、拆放、原生升档与降容 |
| `ae2` | Applied Energistics 2 19.2.20、GuideME 21.1.22 | 基础磁盘、附魔台与铁砧、驱动器、读回和超量取出 |
| `ae2Addons` | MEGA Cells 4.11.0、Applied Flux 2.1.7、NeoEcoAE 21.3.0、Bigger AE2 21.2.3、AE Additions 6.0.2、Applied Mekanistics 1.6.3、AE2 Things 1.4.5、AE2 MEGA Things 2.0.4、ExtendedAE 2.2.43、ExtendedAE Plus 1.6.4.2、Glodium 2.2、Kotlin for Forge 5.13.0、LDLib2 2.2.48 | 自动加载 `ae2` 组，增加附属盘容量、实际读写与排除项 |
| `apothic` | Apothic Enchanting 1.6.4、Apothic Attributes 2.11.0、Placebo 9.9.4 | 自动加载前两组 AE2 依赖，运行附属盘及神化等级用例。使用测试世界默认的扩容 XII 设置 |

本地完整附属盘测试还在 `ae2Addons` 目录放入 Mekanism Generators 10.7.19.85、Advanced AE 1.6.12、GeckoLib 4.9.3、AE2 Wireless Terminals 19.5.1、ProjectE 1.1.0 与 AppliedE 1.0.8-beta。这组依赖提供 MEGA Cells 的反应堆玻璃、ExtendedAE 的 EMC 接口、ExtendedAE Plus 的反应配方及 Advanced AE 的无线终端合成。 [AppliedE 对应构件](https://modrinth.com/mod/appliede/version/R5MXisky)

在项目根目录按需要选择组名。Windows 下可用 `gradlew.bat -PholdingChecks=backpacks runPhase2GameTestServer`。将 `backpacks` 换成相应组名即可运行其他组。Gradle 的测试结果和实际加载版本可在对应测试目录的 `logs/latest.log` 中复查。

## 验收

- 2026-12-12 四个扩容测试组分别通过 5、3、6、4 项。附属盘与神化组共用部分用例。完整组合核对 10 种基础盘及 121 种附属盘的字节容量，19 种代表性附属盘通过写入、保存、降容和全量取出。新目录中仅加入精妙背包与精妙核心，也通过全部 5 项背包测试。日志见 `run/project-audit-1211/clean-backpacks.log`、`holding-ae2.log`、`holding-ae2Addons-final.log` 与 `holding-apothic-final.log`。

- 精妙背包 `3.26.23.2263`、精妙核心 `1.5.42.2496`、精妙存储 `1.6.20.2239` 与 Curios `9.6.1` 同装时，六档背包均通过自动化验证。先向同一格存入 64 件，原物品附上扩容 IV，再经物品接口补入 128 件。共 192 件留在第一格。清除附魔后上限恢复 64，超出部分仍能取出。另验证了铁砧、附魔台、四级堆叠升级、放置与拆回、合成升档和砂轮。记录见 `run/project-audit-1211/backpack-verified.log`。

- 神化附魔 `1.6.4` 联动环境用铁砧将扩容 XII 装入 ECO 物品存储矩阵，实际容量为 1,879,048,192 字节，写入并读回 100 亿件物品。载入扩容 XXXII 的同型号磁盘按 17 倍结算。客户端提示复核显示扩容 XII 和相同的容量。记录见 `run/holding-level-qa/`。

- AE2 `19.2.20` 的 3 项联动 GameTest 通过。覆盖原版十种普通磁盘的四个扩容等级、附魔台与铁砧、进阶配方、ME 驱动器实际读写以及砂轮去附魔后的超容量出料。扩容 IV 的 256k 流体盘存入并读回 6,275,072,000 mB。未安装 AE2 的 22 项生产规则专项同时通过。记录见 `run/ae2-holding-qa/`。

- `0.1.1` 本地验证包通过 424 项基础 GameTest。精妙存储 `1.6.24.2256` 和 `1.6.27.2261` 环境各通过 8 项联动测试，覆盖六档储罐物品和方块的容量、打包读回、去附魔后的液量、罐塔升档及接近满罐时拆分的流体守恒。联合客户端复验了原生堆叠升级与扩容的乘算。记录见 `run/sophisticated-tank-qa/` 和 `run/polish-1211-qa/client-final.log`。

- `alpha.103` 构建和 333 项必需 GameTest 通过。原版附魔台能直接获得扩容，铁砧能合并扩容 IV。液态经验水晶可存 30,000 点。
- 记录见 `run/chemical-capacity-qa/gametest-alpha103-holding.log`、`client-alpha103-holding.log` 和 `server-alpha103-holding.log`。界面截图位于 `holding-client/screenshots/`。
- `alpha.105` 构建和 341 项必需 GameTest 通过。覆盖四档普通能量立方和储液罐的原版附魔台、铁砧、拆装、三级安装器、工作台升档、砂轮和超容量取出。测试读回 30 亿 J 的能量立方，并验证旧版额外电量字段能恢复到原数量。工作台在可用容量内完整转移资源，超容量的能量合成不会生成结果。
- 中文客户端连接隔离独立服时，原生界面显示 9,500,000／12,000,000 J 和 90,000／96,000 mB。用最终构建重启后，两台设备的扩容 IV、电量和岩浆量均从原区块存档读回。独立服正常保存退出。
- 固定储存记录见 `run/chemical-capacity-qa/gametest-alpha105-native-storage-verified.log`、`client-alpha105-native-holding.log` 和 `server-alpha105-native-storage-restart.log`。
