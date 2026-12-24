# 热力基础工业材料

信素块发出 15 级弱红石信号。流明块发出 15 级光照并对接触的亡灵短暂点火。末影合金块发出 3 级光照，接触时沿用硬化玻璃的相位锚定。硫块顶面支持持续的火焰。压缩甘蔗块可减轻摔落伤害。已有材料块沿用存档 ID。

## 燃料

硫块可提供 12,000 刻熔炉燃烧。木炭块沿用 `mekanism:block_charcoal`。

## 验收

- `alpha.91` 构建成功，303 项必需 GameTest 全部通过。新增用例核对转置机硬化混凝土、功能块接触行为，以及压缩燃料的计量和实际装料。
- 独立服用 `alpha.90` 写入原有合金块和压缩燃料。换到 `alpha.91` 后读回原方块，信素块点亮邻接灯，硫块顶面的火焰继续保留。
- 日志位于 `run/chemical-capacity-qa/gametest-alpha91-foundation-industry-rerun.log`、`server-alpha90-foundation-fixture.log` 和 `server-alpha91-foundation-industry.log`。
