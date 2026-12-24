# 沉浸工程工业联动

Minecraft 1.21.1 NeoForge 的可选联动。验收使用沉浸工程 `12.4.2-194`、沉浸石油 `4.5.0-39`、Create `6.0.10` 和 Mekanism `10.7.19.85`。配方用途对照 Thermal Integration `11.0.1.27`。 [沉浸工程](https://modrinth.com/mod/immersiveengineering/version/uNRARSH2) · [沉浸石油](https://www.curseforge.com/minecraft/mc-mods/immersive-petroleum/files/8420142) · [Create](https://modrinth.com/mod/create/version/UjX6dr61) · [Thermal Integration](https://modrinth.com/mod/thermal-integration/version/hFWGuy24)

| 工序 | 定义数 | 加工方式 |
| --- | ---: | --- |
| 压制 | 16 | 铝和铀的粒锭、锭块、粗矿块共六组九合一往返。可复用模具把铝、钢、铀锭加工成沉浸工程压板。无模具压榨工业大麻种子每次得到 120 mB 原生植物油。 |
| 植生 | 1 | 有机灌注器使用沉浸工程的工业大麻种子，结算原生纤维与回种。骨粉批次消耗 250 mB 水和 1,920 J。 |
| 粉碎 | 4 | 铝、铀锭磨回原生粉末。矿石路线同时接受普通及深层矿，每块保证两份同材质粉末，副产品依批次抽样。 |
| 助熔 | 6 | 铝和铀各有粉末、粗矿和矿石三种路线，结算沉浸工程原生锭。付费后锁定粗矿加成或矿石副产品。 |
| 液体发电 | 3 | 每桶消耗 1,000 mB，以 100 J/t 发电。沉浸工程生物柴油为 68,000 J，沉浸石油柴油为 43,500 J，汽油为 13,500 J。 |
| Create 交叉加工 | 4 | Create 粉碎粗铝和粗铀可各离心成九粒或助熔成一锭，两种产物均采用沉浸工程的 ID。 |

液体能量按项目 Thermal 燃料计量约定换算。沉浸石油燃料需要沉浸工程和沉浸石油；粉碎粗矿需要沉浸工程和 Create。数据包可覆盖 `mekenthalpy:integration/immersiveengineering/` 下的各条目。

沉浸工程钢锭压制新批次走原生钢板。其余 `c:ingots/steel` 继续走 MKE 钢板配方。旧通用配方保留原 ID 和编码签名，仅匹配已付批次。沉浸工程矿石使用明确标注的原料组，避免与 Mekanism 的同名工业路线重叠。

沉浸工程铀矿及其深层变种的分选铅粉和助熔铅锭副产物优先取 `immersiveengineering:dust_lead`、`immersiveengineering:ingot_lead`。铝矿的锡副产物沿用 Mekanism。Create 粉碎粗矿中涉及银和镍的联动也可直接产出沉浸工程的锭和粒。旧机器按已保存的配方和抽样完成当前批次。

`alpha.115` 补充了铅板的通用压制路径。安装沉浸工程时，流入压制机的 MEK 铅锭或沉浸工程铅锭共用一条路线，产出沉浸工程铅板。旧 MKE 铅板规则保留供已付任务续跑。

## 验收

- 默认构建和 261 项必需 GameTest 通过。安装沉浸工程、沉浸石油和 Create 后，独立运行的 13 项联动 GameTest 全部通过。
- 六组压制往返对照真实工作台数量并验证存档进度。矿石和大麻测试读回已付样本，按样本结算。压榨所得植物油经 MEK 机械管道进入储液罐。
- 三种发行包真实燃料桶经 MEK 机械管道供液。满仓时每台均保留 1,000 mB 未点火。接通 MEK 通用线缆后，三个储能方块分别收到 68,000 J、43,500 J 和 13,500 J 的净发电量，储能缓冲、线缆、燃料罐、管道和已付燃烧刻数均归零。
- 独立服务端以 `alpha.72` 保存含沉浸工程钢的 10 刻已付基础压制工厂和待加工的 Create 粉碎粗铝，随后换成打包的 `alpha.73` 启动同一测试世界。旧钢任务签名和进度逐字一致，继续加工得到 MKE 钢板。新增的钢任务得到一块沉浸工程钢板，积压的 Create 粗铝得到九粒沉浸工程铝粒。服务端正常保存退出。

### 大型同装环境复验

旧 GameTest 将发电台和其他加工台吸附到区块网格，部分测试位置让通用线缆贴到另一用例的感应炉。读取失败次的区块存档，生物柴油回路的储能立方留下 52,000 J，线缆正上方的感应炉收到 48,000 J，合计 100,000 J。柴油回路的储能立方和相邻感应炉各有 37,750 J，合计 75,500 J。两组总量均包含发电机预存的 32,000 J。

燃料测试改用独立结构，三组设备各自保留供液罐、机械管道、能源炉、通用线缆和储能立方。`alpha.138` 的 41 项同装 GameTest 全部通过。满仓暂停后放行，三种燃料各用 1,000 mB，分别净发电 68,000 J、43,500 J、13,500 J。旧存档提取结果和复测日志位于 `run/immersive-fuel-audit/`。

## 钢杆

| 成品 | 加工方式 |
| --- | --- |
| 沉浸工程钢杆 | MKE 机械压制机使用同款金属杆模具，每块 `c:ingots/steel` 产两根，消耗 1,600 J。 |

回炉在同时安装两款模组时启用。钢杆采用固态钢锭压制，金属杆数量按沉浸工程每锭两根折算。 [沉浸工程 12.4.2-194](https://modrinth.com/mod/immersiveengineering/version/12.4.2-194)

`alpha.107` 的扩展回归 27 项、无可选依赖回归 344 项均通过。金属杆实际回炉，每两根得到 144 mB。本体 Mekanism、沉浸工程和铸魂高炉钢锭分别压成两根钢杆，模具保留。打包独立服加载整组可选依赖并成功重载配方和保存退出。记录位于 `run/chemical-capacity-qa/gametest-alpha107-forgebound-immersive.log`、`gametest-alpha107-no-optional-mods.log`、`server-alpha107-forgebound-immersive.log`。
