# 神秘农业资源作物联动

验收使用 Minecraft 1.21.1、NeoForge `21.1.267`、Mekanism `10.7.19.85`、神秘农业 `8.0.29` 和 Cucumber `8.0.16`。配方保留神秘农业已有的种子和精华注册项。 [神秘农业](https://modrinth.com/mod/mystical-agriculture/version/4Wc9oVPI) · [Cucumber](https://modrinth.com/mod/cucumber/version/8421rqFF) · [Thermal Integration](https://modrinth.com/mod/thermal-integration/version/hFWGuy24)

123 条发行对照中接入 111 条，并加入 1.21.1 新增的犰狳和旋风人种子，共 113 条数据配方。旧目录的 `chrome`、`mithril`、`tinkers_bronze`、`titanium`、`tungsten` 在实际构件找不到完整种子和精华资源。七种对应匠魂材料的作物随匠魂联动暂缓。

每批基础培育使用 1,000 mB 水和 100,000 J，默认分 200 刻产出一份精华。肥料槽可以留空，骨粉等催化剂可提高产量。每粒种子始终留在输入槽。数据包可覆盖耗水、加工时间、能耗与肥料规则。

每条定义先核对种子与精华是否注册，再使用神秘农业原生的 `crop_enabled`、`crop_has_material` 判定作物状态；发行目录指定的通用标签也保留为启用条件。核心条件包装器仅在附属已安装时解码其原生条件。

## 验收

- 默认环境通过 268 项必需 GameTest。装入神秘农业、Cucumber 和前几批可选联动模组，合并构建通过 20 项联动 GameTest。
- 实装环境启用 91 种作物，全部通过四段扣费和中途读回，每批结算一份精华并保留原来的一粒种子。
- `alpha.84` 用一轮实装环境验收全部 113 种作物，同时通过 20 项联动 GameTest。AE2、Refined Storage、Powah、暮色森林和 Integrated Dynamics 补齐了第一批的 13 种，All The Ores、Extreme Reactors 与社区移植 Botania Revived 再补六种，星辉魔法官方 1.21.1 Alpha 补齐海蓝宝石、天然水晶和星金。每一批仍按 100,000 J、原有种子与精华逐项对账。 [Powah](https://modrinth.com/mod/powah/version/1prWLuga) · [暮色森林](https://www.curseforge.com/minecraft/mc-mods/the-twilight-forest/files/7797302) · [Integrated Dynamics](https://modrinth.com/mod/integrated-dynamics/version/qimtbFIe) · [All The Ores](https://www.curseforge.com/minecraft/mc-mods/ato/files/7825464) · [Extreme Reactors](https://modrinth.com/mod/extreme-reactors/version/GddTrpmh) · [Botania Revived](https://www.curseforge.com/minecraft/mc-mods/botania-revived/files/9695004) · [星辉魔法](https://www.curseforge.com/minecraft/mc-mods/astral-sorcery/files/9281073)
- 多个模组共用同类材料标签时，工作台可有多个合法结果。合并回归找到匹配实际来源及物料数的原生工作台配方，MKE 压制仍逐条验证输入及模具只有一条启用路径。
- 旧版打包独立服将铁作物批次保存于已支付 25,000 J 的第 50 刻。重启后的配方签名与进度相同，补足剩余 75,000 J 后读到一粒铁种子和一份铁精华。该版本的水、骨粉和能源依照保存的旧批次结清。
