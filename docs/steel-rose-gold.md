# 1.21.1 钢加工

对照 Thermal Integration `11.0.1.27` 的钢定义。MKE 提供加工与合成定义，钢的原生磨粉、两种烧炼和四条储存往返由现有 Mekanism 配方提供。钢锭、钢粉、钢粒和钢块均由 Mekanism 注册。MKE 提供钢板。 [Integration 发行构件](https://modrinth.com/mod/thermal-integration/version/hFWGuy24)

| 加工 | 输入与结算 |
| --- | --- |
| 钢的焦炭路线 | 一份铁与一份其他模组的焦炭（`c:coal_coke`）。耗 4,800 J，产一枚 MEK 钢锭 |
| 粉末往返 | 原生粉碎机一锭磨为一粉。熔炉、高炉及助熔回收炉均可一比一还原 |
| 储存与模具 | 九粒和一锭、九锭和一块等量往返。每个机器方向 400 J |
| 板与齿轮 | 成型模具用一锭压一板，齿轮模具用四锭玫瑰金压一齿轮。工作台也可用四锭玫瑰金与一粒铁合成齿轮 |
| 装备回收 | 每件工具回收一锭及 0.40 点基础经验，每件护甲回收三锭及 1.20 点基础经验。耗电 4,800 J，附魔经验按现有规则计算 |

配方均可从 `data/mekenthalpy/recipe/integration/alloys/` 逐项覆盖。装备通过通用钢工具和护甲标签启用。已核对 Mekanism Tools `10.7.19.85` 的钢装备注册项，包含钢盾与钢镐斧。 [Mekanism Tools 发行构件](https://modrinth.com/mod/mekanism-tools/version/v5zlSE9s)

## 验收

`0.1.0-alpha.67` 构建成功。默认环境和装有 Mekanism Tools 的环境分别通过 242 项 GameTest。逐项实测压制路线和模具保留、原生粉碎和助熔炉回用、工作台储存和齿轮，加工和电量均对账。带附属的用例逐件加工 11 种实际钢装备，复验磨损、附魔经验和诅咒排除。日志在 `run/steel-rose-gold-qa/gametest.log` 和 `gametest-with-tools.log`。

独立服在仅装 MEK 与 MKE 时，用一金锭、一铜锭和 3,200 J 得到两枚玫瑰金锭。另保存一炉已付十刻焦炭钢。安装 Mekanism Tools 后重启同一世界，已付签名和进度完全一致，补 4,200 J 后得到一枚 MEK 钢锭，余电为零。同一独立服用一件有耐久损耗、保护 II 和绑定诅咒的钢头盔得到三枚钢锭及 13.20 点经验，花费 4,800 J。日志为 `run/steel-rose-gold-qa/server.log` 与 `server-with-tools.log`。
