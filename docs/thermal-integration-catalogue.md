# Thermal Integration 发行配方目录

供 1.21.1 联动验收对照。已核对官方 Minecraft 1.20.1 Forge 发行构件 `thermal_integration-1.20.1-11.0.1.27.jar`，并按发布方 SHA-512 验证。下表统计发行构件中 `data/thermal/recipes/compat/` 各目录的 JSON 数量。每项接入时核对 1.21.1 模组实际注册和相同用途的已有加工。 [官方构件](https://modrinth.com/mod/thermal-integration/version/hFWGuy24)

| 对照目录 | 定义数 | 主要方向 |
| --- | ---: | --- |
| Biomes O’ Plenty | 55 | 植生、锯切、树液 |
| Create | 55 | 装填、离心、冷却、压制、粉碎、冶炼 |
| Create 与 Immersive Engineering | 4 | 离心与冶炼 |
| Dyenamics | 9 | 液体装填 |
| Farmer’s Delight | 5 | 植生与装填 |
| Immersive Engineering | 30 | 燃料、植生、压制、粉碎与冶炼 |
| Mekanism | 29 | 萤石结晶、24 条压制、3 条粉碎及 1 条冶炼 |
| Mystical Agriculture | 123 | 植生 |
| Quark | 29 | 植生、压制与锯切 |
| Redstone Arsenal | 9 | 装填、压制、粉碎与冶炼 |
| Refined Storage | 1 | 冶炼 |
| Tinkers’ Construct | 92 | 冷却、压制、冶炼、锯切、植生、装填与燃料 |
| Tinkers’ Construct 与 Immersive Engineering | 4 | 冷却 |
| 合计 | 445 | 目录条数，启用条件与运行结果逐项验收 |

构件另外包含 42 条钢与玫瑰金相关定义，覆盖发电、工业机器、零件、烧炼和储存。MKE 只提供其中的钢加工，七条由原生 Mekanism 钢配方承担。 [钢](steel-rose-gold.md)

Mekanism 的 29 条已验收。24 条压制组成 12 组往返，盐为四合一，其余为九合一。萤石粉碎走原生配方，有副产物的矿石加工和用水结晶使用 MKE 机器。 [Mekanism 联动验收](mekanism-material-integration.md)

Farmer’s Delight 的四条有机灌注及牛奶装瓶已验收。使用农夫乐事 `1.21.1-1.3.4` 的实际作物与奶瓶，并运行原生奶桶经 MEK 管道的输送。 [农夫乐事联动验收](farmers-delight-integration.md)

Dyenamics 的原发行九色已验收，并补齐实际 `1.21.1-3.5.0` 注册的另外九色。每种均在真实 MEK 管道供水的工厂中加工。 [Dyenamics 联动验收](dyenamics-integration.md)

Refined Storage 的石英强化铁冶炼已验收。两种输入形态均已实际加工，并核对成品进入第三方机器外壳。 [Refined Storage 联动验收](refined-storage-integration.md)

Create 独立目录的 55 条已验收，覆盖五组压制往返、离心、助熔、分选、装填、冷却及肥料。 [Create 联动验收](create-integration.md)

沉浸工程的 30 条及 Create 与沉浸工程的四条交叉定义均已验收。工业大麻、铝铀加工、三种液体燃料以及旧钢板独立服存档升级均有运行记录。 [沉浸工程联动验收](immersive-engineering-integration.md)

Biomes O’ Plenty 的 55 条发行对照均已接入，另增加 11 条实际版本的树种路线。已在同一组联动 GameTest 中验证 34 条培育、13 个锯切家族和 19 条采液。 [林业联动验收](biomesoplenty-integration.md)

Quark 的 29 条发行对照及发光浆果包装两条均已验收。已核对工作台与压制机的下界疣计量，并复验旧进度。 [Quark 联动验收](quark-integration.md)

神秘农业核对了 123 条发行定义，接入其中的 111 条并补充两种新作物。实装各材料来源后，113 种作物全部验收。星辉魔法部分使用官方 1.21.1 Alpha。 [神秘农业作物和验收](mystical-agriculture-integration.md)

1.21.1 的匠魂玩法由 Forgebound（铸魂）承接。已接入八组金属块压制、钴和阿迪特矿石回收及工具充能。沉浸工程交叉目录已验证两条金属杆回炉。钢杆由通用固态钢锭压制。两组官方 Tinkers’ Construct 路线继续作为逐项对照。 [Forgebound 联动](forgebound-integration.md)

从 `alpha.154-dev` 起，普通物品熔融可以自动接入熔岩炉，数据包可开关这个来源。已验收铁锭的熔融、存档读回与联机热重载。 [配方规则与验收](adaptive-processing.md#alpha154-dev-熔融浇铸与-jei-验收)

Redstone Arsenal 的九条保留发行对照。复核时在官方构件目录里没有找到 1.21.1 NeoForge 版本。铸魂对照中仍缺拥有实际注册项的史莱姆林业、熔岩木、炽焰血、紫晶青铜、赫珀金和部分金属粒或储存块。 [Redstone Arsenal 发行目录](https://modrinth.com/mod/redstone-arsenal/versions) · [铸魂实测](forgebound-integration.md)

MKE 此前已验收独立的 AE2 与第三方铜装备联动。 [AE2 末影粉](ae2-material-integration.md) · [铜装备](copper-equipment-integration.md)
