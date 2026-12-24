# 1.21.1 资源菌菇与营养土

农业范围按 Thermal Cultivation 的 1.20.1 发行包 `11.0.1.24` 核对。MKE 通过原生种植和 Mekanism 工业设施提供四种资源菌菇。 [发行包](https://modrinth.com/mod/thermal-cultivation/version/A2jLUXFB) · [对应作物和方块登记](https://github.com/CoFH/ThermalCultivation/blob/e24f3d5454c7258b2ec9cddbe1e8f3658d34b913/src/main/java/cofh/thermal/cultivation/init/registries/TCulBlocks.java)

| 内容 | 1.21.1 玩法 |
| --- | --- |
| 四种资源菌菇 | 荧石、火药、红石和黏液菌。蘑菇、对应原料、骨粉和经验瓶可合成首批孢子。栽培使用菌丝、未锄营养土等基底，成熟孢子可熔炼或离心出对应原料 |
| 营养土 | 营养土可锄成耕地，用骨粉补充活性，每次实际推进生长消耗一级活性 |

## 生存流程

资源菌菇的基底由 `mekenthalpy:resource_mushroom_substrates` 方块标签控制。

普通作物的默认灌注配方消耗原料种子、骨粉、250 mB 水和 2,400 J。保种增幅可作用于这些种子配方。资源菌菇的繁殖每批消耗一粒孢子、骨粉、250 mB 水和 9,600 J，得到两粒孢子，专用配方关闭保种。离心提取一粒孢子消耗 4,000 J 并产出一份原料。

营养土剩余活性随掉落继承。

## 验收

`build runPhase2GameTestServer` 共通过 91 项必需测试。

- 四种菌菇分别完成栽培、繁殖、熔炼配方读取及离心产出。
- 营养土核对锄地、补充肥力、搬运和单次生长扣费。

本地证据位于 `run/cultivation-qa/gametest-fourth.log`。完整背景见[农业扩展清单](thermal-style-expansion.md)。
