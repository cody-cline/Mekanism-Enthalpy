# 1.21.1 Forgebound 联动

在 NeoForge 1.21.1 的同一实例安装 Mekanism、Mekanism: Enthalpy 和 Forgebound 本体。本体和奥术冶炼验收使用 MKE `alpha.106` 与 Forgebound `0.1.0-dev`。沉浸工程交叉工序在 `alpha.107` 验收。两批都使用 Mekanism `10.7.19.85` 和 NeoForge `21.1.267`。

| 加工或用途 | 支持内容 |
| --- | --- |
| 部件回炉 | 岩石熔融炉与四档工厂使用铸魂的固定回炉及带铸造记录的生成路线。返液留在各列液槽，可经 MEK 机械管道输出。 |
| 压制 | 铸魂的锡、青铜、铝、铝黄铜、耐酸铝、阿迪特、钴和玛玉灵可在本组锭与储存块之间按 9∶1 往返。 |
| 助熔回收 | 每块铸魂钴矿石或阿迪特矿石可产两锭，消耗 6,400 J。产量与铸魂的 288 mB 熔化后分两次浇铸一致。 |
| 固体合金 | 一钴锭和一阿迪特锭冶炼成一玛玉灵锭，耗电 6,400 J。一铁锭、一祖母绿和十六份腐肉炼成一生铁锭，耗电 8,000 J。腐肉放入单机次要辅料槽或工厂共用辅料槽。 |
| 工具供电 | 带 Flux 的模块化工具可用 MKE 充能工作台补能。 |

配方位于 `data/mekenthalpy/recipe/integration/forgebound/`、`data/mekenthalpy/recipe/integration/forgebound_arcana/` 和 `data/mekenthalpy/recipe/integration/forgebound_immersiveengineering/`，可由整合包数据包覆盖。本体配方按 Forgebound 的实际注册项启用，交叉回炉配方需要铸魂与沉浸工程。史莱姆林业和液体燃料仍按 Forgebound 实际注册内容核对。 [金属杆](immersive-engineering-integration.md#钢杆)

两种固体合金的物料配比按 Forgebound 冶炼炉换算。玛玉灵以等量熔融钴与阿迪特产出同等份量的熔液，每锭对应 144 mB。生铁的一锭产量对应 144 mB 熔融铁、640 mB 熔融祖母绿和 80 mB 熔融血，每份腐肉对应 5 mB 熔融血。

## 回炉

启动与数据包重载时读取铸魂的固定熔炼配方和材料目录生成的回炉路线。MKE 已有显式配方优先。生成部件回炉按实际铸造记录及铸魂运行时规则判断，记录必须匹配该部件和熔液。有有效记录的部件最多返还记录量，也受配方上限约束。

熔融炉按铸魂原炉支持范围内的熔点换算加工时长，每 10 度对应一刻并向上取整。默认每刻耗电 50 J，整批电量设为下限。每列以实际返液量检查输出空间和已付批次签名，防止换上不同记录的部件时错误结算。手写配方仍可由数据包定义单独的用量和能耗。新增配方 ID 位于 `mekenthalpy:integration/forgebound/rock_melting/generated/`。

## 验收

- `alpha.104` 联动组 3 项必需 GameTest 通过。核对了 8 组压制往返、付费进度读回、两种矿石产量及充能工作台以 1,250 J 为铸魂镐充入 500 FE。
- 未安装 Forgebound 的完整回归通过 337 项必需 GameTest，同时验证联动配方停用。
- 实际客户端连接打包独立服后收到 Forgebound 的 863 项材料目录，进入世界并保持连接 120 个游戏刻。运行验收用的 Forgebound JAR SHA-256 为 `DF9D282F66859DF53BEF33881FE20DBD2DFEA13E3F5C4E4B449CE24030948199`。开发目录后续生成的 JAR 中，31 份关联源配方与验收快照逐字一致。
- 测试记录位于 `run/chemical-capacity-qa/gametest-alpha104-forgebound-verified.log`、`gametest-alpha104-no-forgebound.log`、`client-alpha104-forgebound-frozen.log` 和 `server-alpha104-forgebound.log`。
- 未安装铸魂的 342 项必需 GameTest 通过。打包独立服同时安装本体和奥术附属，成功启动和重载配方，并正常保存退出。记录见 `gametest-alpha106-forgebound-alloys.log`、`gametest-alpha106-no-forgebound.log` 和 `server-alpha106-forgebound-alloys.log`。
- `alpha.115` 的 29 项联动 GameTest 通过。实测单机玛玉灵与基础工厂生铁，辅料不足时不扣费，读回后保留十六份腐肉及已付进度。打包独立服另外加载 Forgebound 工作区的实测构件，SHA-256 为 `09A7A0F89B1F8704CAAFC59551A95B3AF3ECB31419CCBD136555A38D85029584`。生铁在已付 10 刻时停服，重新读到三种完整原料及同一签名，补入 7,200 J 后仅产一锭。玛玉灵与沉浸工程铅板读回同一产物，两次停服均正常退出。记录见 `run/chemical-capacity-qa/gametest-alpha115-industrial-optional.log`、`server-alpha115-industrial-fixture.log` 和 `server-alpha115-industrial-restart.log`。
- `alpha.123` 构建及 385 项必需 GameTest 通过，安装当前 Forgebound 构件的可选环境通过 32 项。登记 336 条回炉配方。测试验证错误记录和缺少记录的生成件被拒收，两列分别支付四刻后读档，只付余下电量便得到 72 mB 和 144 mB。记录见 `run/chemical-capacity-qa/gametest-alpha123-remelting-base.log` 和 `gametest-alpha123-remelting-optional.log`。
- 打包独立服只装 Forgebound 本体、MKE 与 MEK，登记 333 条回炉规则。本体构件 SHA-256 为 `C717A70D93E28DF311A01F5D4F016132A4BB4EA5B91D7E829F5DA269A3CF73DD`。给两列钴镐头付 400 J 后停服，重启读到原始部件与各四刻已付进度。补入 8,600 J 后分别返还 72 和 144 mB 熔融钴，两列、电量与原料均按预期结算。记录见 `server-alpha123-remelting.log` 和 `server-alpha123-remelting-restart.log`。
