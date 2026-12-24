# 1.21.1 工业流体

本组核对了 Thermal Foundation `11.0.6.70` 内嵌 Thermal Core `11.0.6.24` 的流体及放置行为，并查看 Thermal Expansion `11.0.1.29` 的加工用途。 [热力基础](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi) · [热力膨胀](https://modrinth.com/mod/thermal-expansion/version/Ux2Z0ow1)

| 流体 | 取得和用途 |
| --- | --- |
| 不稳定红石 | 一颗红石粉熔出 100 mB，一个红石块熔出 900 mB。放置后提供 15 级弱红石信号 |
| 充能荧石 | 一颗荧石粉熔出 250 mB，一个荧石块熔出 1,000 mB。放置后发出 15 级光照 |
| 谐振末影 | 一颗末影珍珠熔出 250 mB。接触流体的生物会尝试传送到附近安全位置 |
| 液态经验 | 一瓶附魔之瓶离心得到空瓶和 250 mB 液体。可经 MEK 机械管道运送，并用转置机重新装瓶 |

前三种流体可用桶带走，也可在世界中放置。液态经验使用 `c:experience` 标签，在设备、管道和储液接口中传输。附魔之瓶的装填下限为 250 mB，已有的定量灌注增幅也会遵守这个下限。配方位于 `data/mekenthalpy/recipe/portable_fluids/`，可由数据包覆盖。

使用锯末、炉渣以及黏液球制作。空的流体球可以从源方块或 MEK 储液罐取一桶，已装填的流体球也可以把液体还给储液罐。可放置的流体一次装卸 1,000 mB。与设备交换时，液体的物品数据组件一起保存。
## 验收

`0.1.0-alpha.41` Gradle 构建成功，143 项 GameTest 全部通过。本组用例覆盖红石熔融扣费、液体供电和光照、末影液接触传送、以及液态经验经 MEK 管道离心与装瓶。

独立服只加载 Mekanism 和 MKE。停服后重新启动，重连客户端读到糖浆颜色和液态经验纹理。记录位于 `run/portables-qa/gametest-flight.log`、`server-restarted.log` 和 `client-restarted.log`。
