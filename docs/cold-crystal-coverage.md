# 1.21.1 水结晶

本轮对照 Thermal Expansion `11.0.1.29` 的 9 条结晶发行配方。已有盐水结晶路线沿用原 ID 与存档编码。 [发行构件](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/5372749)

水结晶涵盖紫水晶簇、钻石、绿宝石、青金石和下界石英，每份对应晶种或粉末消耗 2,000 mB 水和 20,000 J。磷灰石、朱砂及硫晶体各消耗 500 mB 水与 5,000 J。原生 MEK 粉碎机可将每份硫晶体磨回一份硫粉。盐水结晶配方继续保留，每批消耗 2,000 mB 盐水。

配方可在 `recipe/crystallizing/catalog/` 由数据包覆盖。工厂共用液槽。原生 MEK 安装器继承已付进度和储液。

## 验收

`0.1.0-alpha.58` 的 Gradle 构建及 216 项 GameTest 通过。9 条结晶分别核对实际耗电、进料与出料，并用原生粉碎机确认硫晶体等量还原。记录位于 `run/cold-coverage-qa/gametest.log`。
