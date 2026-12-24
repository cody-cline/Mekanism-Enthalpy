# 1.21.1 末影粉与 AE2 联动

在 NeoForge `21.1.267`、Mekanism `10.7.19.85` 和 MKE `alpha.63` 的独立本地测试世界中，使用 AE2 `19.2.20` 与其依赖 GuideME `21.1.22` 验证末影珍珠加工切换。两个可选构件均通过发行方 SHA-512 校验。 [AE2 发行构件](https://modrinth.com/mod/ae2/version/7Ac6mXbf) · [GuideME 发行构件](https://modrinth.com/mod/guideme/version/QeYKsstN)

| 环境 | 机器与产物 |
| --- | --- |
| 无 AE2 | MKE 分选粉碎机每 6,400 J 把一颗末影珍珠加工为一份 MKE 末影粉。同世界预装两颗珍珠和 20,000 J 的 MEK 原生粉碎机保留原料与电费 |
| 加入 AE2 | 原生粉碎机使用已有的 `mekanism:compat/ae2/ender_pearl_to_dust`，将两颗在存档中的珍珠加工成两份 AE2 末影粉并用完 20,000 J。新分选粉碎机中的珍珠和 6,400 J 保留 |
| 旧库存与通用标签 | 加入 AE2 后，旧分选粉碎机中的两份 MKE 末影粉照常读回。两种实测产出的末影粉分别经 `c:dusts/ender_pearl` 进入两台助熔回收炉，每炉各用两份粉和 40,000 J，得到两枚末影合金锭 |
| 卸下 AE2 | 同一世界再次启动，分选粉碎机用此前保留的 6,400 J 将待加工珍珠变回一份 MKE 末影粉。两炉合计四枚末影合金锭均读回 |

切换沿用已有的可选条件、Mekanism 配方和通用标签。MKE 的旧物品 ID 继续用于存档与合金配方。卸下 AE2 时，Mekanism 记录一条 `ae2:ender_dust` 注册项缺失。服务端随后成功启动并完成上述 MKE 加工。联动记录位于 `run/ae2-integration-qa/` 下的 `server-without-ae2.log`、`server-with-ae2.log` 和 `server-after-ae2-removal.log`。
