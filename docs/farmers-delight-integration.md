# 1.21.1 农夫乐事联动

对照 Thermal Integration `11.0.1.27` 的五条目录定义，使用实际 Farmer’s Delight `1.21.1-1.3.4` 注册项。配方由 NeoForge 模组条件启用。MKE 自有作物继续使用原有种源、产物与费用。 [Thermal Integration 发行构件](https://modrinth.com/mod/thermal-integration/version/hFWGuy24) · [农夫乐事发行构件](https://modrinth.com/mod/farmers-delight/version/XTVZDOol)

| 输入 | 基础收获及附产物 |
| --- | --- |
| 卷心菜种子 | 两份卷心菜，回种权重 1.10 |
| 洋葱 | 洋葱权重 2.50 |
| 稻米 | 两份稻穗，回种权重 1.10 |
| 番茄种子 | 两份番茄，回种权重 1.10，另有 5% 的腐烂番茄概率 |
| 玻璃瓶与 250 mB 牛奶 | 一瓶农夫乐事牛奶，耗 2,000 J |

作物每批用 250 mB 水及一种已有有机养分。表中作物权重是催化前的数值。每个完整单位保证一件，余量为再多一件的概率。骨粉批次耗 1,920 J，采收给予 0.15 点经验。种源回收增幅及催化剂扣量使用现有机制，抽样按生产线保存。

奶瓶路线使用 Mekanism 启用的 NeoForge 原生牛奶流体及 `c:milk` 标签。可从奶桶装入储液设备并经机械管道送给流体转置机。配方可以在 `data/mekenthalpy/recipe/integration/farmersdelight/` 逐项覆盖。

## 验收

`0.1.0-alpha.68` 的默认环境和安装农夫乐事的环境均通过 244 项 GameTest。用例运行真实的四种作物，验证骨粉倍率、种源回收、读回原抽样、精确扣费和原有 MKE 番茄。真实奶桶经储液罐和 MEK 机械管道进入高级转置工厂，四线各消耗 250 mB，一桶产四瓶，总耗电 8,000 J。空桶正常返回，管道与机器均无余液。日志为 `run/farmers-delight-qa/gametest.log` 和 `gametest-present.log`。

独立服用 `alpha.67` 保存已付十刻的 MKE 番茄批次和预存的农夫乐事番茄种子。升级后旧批次原签名准确读回，补 2,100 J 得到原 MKE 番茄。农夫乐事番茄在新版付完十刻后停服，重启读回相同的抽样，补 1,680 J 后得到三份番茄和两份种子。四瓶经实际 MEK 管道分装的农夫乐事牛奶亦在重启后读回。日志为 `run/farmers-delight-qa/server-alpha67.log`、`server-alpha68.log` 和 `server-restarted.log`。
