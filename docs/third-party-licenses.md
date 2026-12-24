# 许可证与第三方来源

## 1.21.1 设备材质

当前加工机、辅助设备和四档工厂使用本项目绘制的 16 像素工作面、线圈和对应模型。分馏窗、压头、离心转子和熔岩炉窗使用本项目的逐帧动画。贴图在 `assets/mekenthalpy/textures/block/machine/`，模型从原有方块和物品资源 ID 载入。

四档工厂直接引用 Mekanism 的 `block/factory/front_led/` 模型和对应的 `active/` 变体。正面上沿沿用原灯的位置、尺寸和颜色，设备堆叠时仍能从正面辨认等级。运行态沿用原灯的发光设置。

设备工作口和发电线圈的外形参考 Thermal Expansion 1.20.1。模型通过 `mekanism:block/…` 资源 ID 从必需依赖 Mekanism 10.7.19.85 加载机壳、顶板和插口等贴图。下文涉及原版方块贴图的设备记录保留各开发阶段的来源。 [Mekanism 对应版本](https://github.com/mekanism/Mekanism/tree/a00109e) · [Thermal Expansion 参考版本](https://modrinth.com/mod/thermal-expansion/version/Ux2Z0ow1)

四种硬化玻璃的包角、边框和透明玻璃面由本项目绘制，位于 `assets/mekenthalpy/textures/block/glass/`。客户端根据相邻玻璃选取边和角，按同种玻璃的实际外轮廓绘制。

## 1.21.1 加工物品材质

七种模具、槽位封片，以及十四种金属的齿轮和板使用本项目绘制的 16×16 物品贴图，位于 `assets/mekenthalpy/textures/item/`。铁、金、铜和下界合金零件参照 Minecraft 对应锭的颜色，钢件参照 Mekanism 钢锭，其余金属参照 Thermal Series 或采用项目自配色。 [Thermal Foundation 参考版本](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi) · [Mekanism 对应版本](https://github.com/mekanism/Mekanism/tree/a00109e)

九种自有金属锭和五档整体组件也使用本项目绘制的 16×16 贴图。金属锭的斜面与厚侧壁参考热力合金锭的外形。整体组件参考热力组件的夹壳和绕组，高阶核心按配方中的原子合金、钋与反物质设计。

信素、流明和末影合金的粒、粉和储存块使用本项目绘制的 16×16 贴图，各自从对应的金属锭取色。

其余十一种金属也按各自的锭取色，覆盖焓能学注册的八种粒、六种粉和六种储存块。原版与 Mekanism 的金属形态继续使用其各自提供的资源。

银、镍的粗矿、团块、碎片与晶体由本项目重新绘制。四种轮廓参照 Mekanism 10.7.19 的锇加工物品，每种材料都从本项目对应的锭取色。

23 种增幅使用本项目绘制的 16×16 插卡图标。深灰外壳与铜触点共用同一像素布局，中央的元件图案按增幅功能分别绘制。

燃气增压增幅沿用本项目的插卡外壳和铜触点，中央绘制紫色涡轮。独立贴图为 `assets/mekenthalpy/textures/item/gas_burn_rate_augment.png`。隔离客户端从本地验证包加载对应物品模型并绘制该贴图。

风光发电增幅和月光发电增幅使用同一组项目自绘的 16×16 插卡外壳与铜触点，分别绘制日光与风线、浅紫月牙与亮点。两张独立 PNG 位于 `assets/mekenthalpy/textures/item/`。生物能发电机沿用多环泵注器的物品与图标。

发电效率增幅复用项目插卡的深灰外壳和铜触点，中央绘制橙色热纹与浅金闪电，材质位于 `assets/mekenthalpy/textures/item/generator_efficiency_augment.png`。热力与乙烯两种用途共用这一物品和图标。

便携经验水晶使用本项目绘制的斜切单晶柱图标。三个储量状态的贴图均位于 `assets/mekenthalpy/textures/item/experience_crystal*.png`。

流体桶的物品模型引用 `minecraft:item/bucket`，在桶身上叠加本项目绘制的液面。液面图存放在 `assets/mekenthalpy/textures/item/bucket_fill/`，按各流体的注册色绘制。充能荧石、不稳定红石和谐振末影保留发光液面的显示效果。

本轮九组 276 件物品的确认稿包含 331 张贴图及 58 份模型，均位于 `assets/mekenthalpy/`。原版及其他模组的物品通过所属注册 ID 加载各自的模型、贴图和资源包覆盖。联动铜、银和镍的产物归属见 [Create 工业联动](create-integration.md)。

`alpha.133` 补齐了齿轮与板材，以及机械钻头、机械锯片、催化回收增幅和辅助反应室增幅。金属零件按对应锭取色，宝石齿轮按原版材料取色。以上贴图和模型均位于 `assets/mekenthalpy/`。

## 历次来源记录

MKE 自有代码和文档暂按仓库根目录的 [MIT 许可](../LICENSE) 提供。Phase 1 产物包含 MKE 的启动代码、模组元数据及本项目许可。仓库另含构建用 Gradle Wrapper。

| 来源 | 查阅到的许可证 | 本项目使用记录 |
| --- | --- | --- |
| Mekanism 及官方附属 | 源码标签的 `LICENSE` 是 MIT，Maven POM 同样声明 MIT。 | 1.21.1 以主模组为编译和运行依赖，通过公开 API 和固定版本的内部入口适配。[1.21.1 许可证](https://github.com/mekanism/Mekanism/blob/a00109e/LICENSE) |
| Mekanism 10.7.20.86 sprites | MIT, Copyright (c) 2017-2025 Aidan C. Brady. Text in `LICENSE-MEKANISM.txt`, also in the jar. | The blank upgrade card, the ore shapes and the raw, clump, shard, crystal and dirty dust shapes of nickel and silver. `tools/mekanism_icons.py` recolours them and adds our own symbols. |
| Mekanism 1.20.1 配方 | `v1.20.1-10.4.16.80` 的 MIT 许可，版权归 Aidan C. Brady。 | Forge `dev.6` 在 `data/mekanism/recipes/` 修改复用 30 条原版烹饪或拆分配方，保留原效果并更新匹配原料。Forge 仓库与发行包包含 `LICENSE-MEKANISM.txt`。[1.20.1 许可证](https://github.com/mekanism/Mekanism/blob/v1.20.1-10.4.16.80/LICENSE) |
| Thermal Expansion、Foundation、Dynamics、Core 和 CoFH Core | 各上游 README 声明默认保留所有权利并给出 CoFH “Don't Be a Jerk” v2 的有限许可，涉及复制、再分发、可见源码与 GUI 美术授权。 | Phase 0 查阅设计和发行版源码。后续联动通过依赖调用，按实际集成方式复核上游条款。源码、配方 JSON、纹理和 UI 资源复制记录均为空。[Expansion](https://github.com/CoFH/ThermalExpansion/blob/9dc6061173c6732fd3bcdbf4d3c2baf3dc82f089/README.md) · [Foundation](https://github.com/CoFH/ThermalFoundation/blob/e47c258167b121adb80b9bde57cd8587879f333b/README.md) · [Dynamics](https://github.com/CoFH/ThermalDynamics/blob/bd8781723843ba5b6d7b39b574ff1a409fc3378c/README.md) · [Thermal Core](https://github.com/CoFH/ThermalCore/blob/5892f3303cbedb19064b364e383531d1351d73f2/README.md) · [CoFH Core](https://github.com/CoFH/CoFHCore/blob/3e68b8e813270d9ffa779a180af531ef64ac46c7/README.md) |
| Mekanism: Custom Machines | 查阅提交的 `gradle.properties` 为 All Rights Reserved，仓库根目录无单独授权文件。 | 玩家单独安装原模组。焓能学接入自定义机器，并在显示自动生成的说明时读取整合包翻译。 [元数据](https://github.com/TGMM/mekanism-custom-machines/blob/3646c7d08cf7c7852dc87403428f493c8a7ef9fb/gradle.properties) |
| Mekanism Extras | `1.4.1` 和 `1.4.2` 构件元数据标记 MIT，作者为 Lost Myself。 | 可选运行时适配，使用能量立方、储罐、工厂、安装器和硅岩反应堆的原生入口。本工程实现容量倍率、部件迁移、升档属性补全及多方块共享部件。 [1.4.2 发行文件](https://www.curseforge.com/minecraft/mc-mods/mekanism-extras/files/9476799) · [1.4.1 发行版本](https://github.com/lostmyself8/Mekanism-Extras/releases/tag/v1.4.1-1.21.1) · [许可证](https://raw.githubusercontent.com/lostmyself8/Mekanism-Extras/v1.4.1-1.21.1/LICENSE) |
| Evolved Mekanism | `1.3.0-fix3` 构件元数据标记 MIT，作者为 iglee42。 | 可选运行时适配，原附属提供方块、安装器、界面和美术。焓能学提供自己的部件逻辑与数据包标签。 [发行版本](https://modrinth.com/mod/evolved-mekanism/version/1.21.1-1.3.0-fix3) |
| Mekanism: MoreMachine | `1.21.1-1.4.2` 构件元数据标记 MIT。 | 可选运行时适配大型发电机的原生结算、供电口和液罐，由原附属提供资源。 [发行版本](https://modrinth.com/mod/mekanismmoremachine/version/l1cANyIJ) |
| Mekanism Advanced Generators | `2.3.2` 构件元数据标记 MIT，作者为 Pocky。 | 可选运行时适配有限产能的普通及大型太阳能板，沿用原附属的界面、贴图和配方。 [发行版本](https://modrinth.com/mod/mekanism-moresolarpanels/version/qGP6cB1Z) |
| Mekanism Generators | `10.7.19.85` 构件元数据标记 MIT。 | 发电机使用上游能源容器、送电面与界面。工业涡轮机、裂变及聚变机组另外使用上游多方块存档与冷却剂接口。 [对应源码](https://github.com/mekanism/Mekanism/tree/a00109e4856fd38b9c5b3dd7f22ce4a59cd65a80/src/generators) |
| Better Fusion Reactor | `1.5.9rc1` 的 Modrinth 发行页标记 MIT。 | 可选运行时适配聚变结构的缓存、容量和外壳散热转电。补齐相关界面的中文与缺失的英文词条。 [发行版本](https://modrinth.com/mod/better-fusion-reactor-for-mekanism/version/C7Xjk3uY) |
| Mekanism Lasers | `1.1.10.3-c` 的发行构件元数据标记 All Rights Reserved。 | 查阅多方块储能与矿石复制矩阵引用的语言键。焓能学资源中提供相应的说明文字和中文名称。 [发行版本](https://www.curseforge.com/minecraft/mc-mods/mekanism-lasers/files/8383748) |
| Mekanism Gizmo | `0.3.1` 的发行构件标记 MIT。 | 使用原机能源和配方接口，提供机器界面、物品说明及 JEI 分类的中文词条。 [发行版本](https://www.curseforge.com/minecraft/mc-mods/mekanism-gizmo/files/9848229) |
| Mekanism Tweaks | `1.2` 的发行构件标记 Unlicense。 | 玩家单独安装原模组。客户端将上游的能量升级提示接入语言文件。 |
| Compact Mekanism Machines、Plus、Compact Fusion Hephaestus Edition | CurseForge 上 `0.2.0`、`0.4.0`、`1.4.8` 的项目标记 MIT。 | 可选运行时适配紧凑机组，使用上游界面、储罐和发电计算。焓能学发行包只包含自身的适配代码、资源和部件规则。 [Compact](https://www.curseforge.com/minecraft/mc-mods/compact-mekanism-machines-unofficial-edition/files/7017871) · [Plus](https://www.curseforge.com/minecraft/mc-mods/compact-mekanism-machines-plus/files/7005423) · [Hephaestus](https://www.curseforge.com/minecraft/mc-mods/compact-fusion-hephaestus-edition/files/9738581) |
| NeoForge 1.21.1 MDK | 模板的 `TEMPLATE_LICENSE.txt` 为 MIT，权利人记录为 NeoForged project。 | 参考版本与启动配置，Wrapper 配置以模板为起点。保留 [MDK 原许可](../gradle/wrapper/NEOFORGE-MDK-LICENSE.txt)。[上游模板许可](https://github.com/NeoForgeMDKs/MDK-1.21.1-ModDevGradle/blob/d69737d705926b200c23769f0a674ff6379badb4/TEMPLATE_LICENSE.txt) |
| Gradle Wrapper | Gradle 9.2.1，Apache-2.0。 | 仓库的 `gradlew`、`gradlew.bat`、`gradle/wrapper/gradle-wrapper.jar` 为 Gradle 生成文件，保留脚本声明及 [Gradle 许可文本](../gradle/wrapper/GRADLE-LICENSE.txt)。[Gradle 校验值](https://gradle.org/release-checksums/) |
| ModDevGradle、NeoForge、Minecraft | ModDevGradle 和 NeoForge 仓库声明 LGPL-2.1。Minecraft 游戏与映射受其上游条款约束。 | 由开发工具与运行环境解析，项目分发文件中仅包含 MKE 产物。 [ModDevGradle](https://github.com/NeoForged/ModDevGradle) · [NeoForge](https://github.com/NeoForged/NeoForge) · [Mojang 映射说明](https://github.com/NeoForged/NeoForm/blob/main/Mojang.md) |
| Minecraft 模型和声画资源 | Minecraft 游戏资源。 | 组件物品引用原版物品贴图。有机灌注器、流体转置机和助熔回收炉自建几何引用原版贴图，岩石熔融炉复用 MKE 几何并引用原版高炉及黑石贴图。Mekanism 转换机、营养液化器和电力熔炼炉音效通过上游注册项引用。发行包中保存模型和引用。 |

锯末回收增幅引用 Minecraft 的刷子贴图。精密锯木机和锯切工厂通过 MEK 的缓存、输入与产物处理接口接入，使用原生界面。

成型模具引用原版下界合金碎片贴图。

离心分离机复用 MKE 自有机架几何，引用原版磨制石材、铜、海晶灯、岩浆块、高炉正面与陶瓦贴图。

压制机、盐水结晶机和自动酿造机使用同一 MKE 机架及原版活塞、方解石、紫水晶块、下界砖和玻璃等贴图。铁板、铁齿轮和齿轮模具引用原版铁块、铁粒和燧石贴图。自动合成调用 MEK 原生机器，药水配方通过 NeoForge 的物品组件条件匹配。

分区储柜使用 MKE 机架及原版木桶、原木、铁块、玻璃和铜纹理。两种发电增幅的物品模型引用原版火焰弹与红石比较器。侧面配置、红石控制及容量组件使用 Mekanism 运行依赖。

农业扩展按 Thermal Cultivation `11.0.1.24` 的发行内容和公开登记确定条目。MKE 的 Java 实现、配方参数、双语本地化及植物、食品、块体和工具纹理均独立编写。交互使用 Minecraft、NeoForge 和现有 MKE 机器接口。 [发行包](https://modrinth.com/mod/thermal-cultivation/version/A2jLUXFB) · [上游许可说明](https://github.com/CoFH/ThermalCultivation/blob/e24f3d5454c7258b2ec9cddbe1e8f3658d34b913/README.md)

热力创新器具依据 `thermal_innovation-1.20.1-11.0.1.23.jar` 的注册表核对。该构件的许可证由其 `META-INF/mods.toml` 标为 CoFH 的专用许可证。MKE 的器具行为、图标、配方和本地化独立制作。 [发行包及其元数据](https://modrinth.com/mod/thermal-innovation/version/pzbezfsE)

热力基础矿物按 `thermal_foundation-1.20.1-11.0.6.70.jar` 核对。该构件的模组元数据标明 CoFH 专用许可。MKE 的矿物配方、生成分布和图标独立编写，原生矿物加工使用 Mekanism 的公开配方类型。 [发行包](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi)

工业流体与流体球参考热力基础内嵌 Thermal Core 的登记和热力膨胀的加工用途。MKE 独立制作行为、配方定义、物品纹理与本地化。液体引用 Minecraft 原生水纹理，桶使用 NeoForge 流体容器模型，流体球弹体使用 Minecraft 投掷物渲染器。 [热力基础](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi) · [热力膨胀](https://modrinth.com/mod/thermal-expansion/version/Ux2Z0ow1)

便携储物袋、信素安全锁及 16 色岩棉依据同一 Thermal Core 发行构件核对。MKE 独立编写过滤、物品结算和配方功能，绘制物品及岩棉纹理。储物菜单引用 Minecraft 原生库存底图，物品权限由 Mekanism 运行依赖提供。 [热力基础](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi)

水源蓄水器和火成挤出机按热力基础发行构件内的手册及配方核对玩法。MKE 的方块检测、配方类型和产出结算独立编写。方块模型使用本项目机架并引用原版海晶石、铜、活塞和高炉贴图。侧面配置和容器沿用 Mekanism。 [热力基础](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi)

蜂巢提取器、水生诱捕器和鱼饵参考热力基础发行构件的手册及配方目标。MKE 独立制作加工逻辑、深水战利品表、鱼饵纹理和设备模型。普通鱼与杂物通过 Minecraft 原生战利品表引用，蜂巢状态与侧面输出分别使用 Minecraft 和 Mekanism 运行接口。 [热力基础](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi)

范围增强参考热力基础发行构件内的设备说明。MKE 独立编写范围和配方。增幅图标引用原版末影之眼。 [热力基础](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi)

掉落物拾取器、销毁器和知识集中增幅参考热力基础发行构件的设备行为。MKE 独立编写过滤、暂存、销毁和经验单位计量。模型引用本项目机架及原版漏斗、铜、红石灯和高炉纹理。经验球合并计数通过 Minecraft 1.21.1 的窄范围 Mixin 访问器读写。 [热力基础](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi)

液态药水、药水扩散器、经验冷凝器及炼金增幅参考热力基础发行构件内的设备和试剂说明。MKE 独立编写交易与产出逻辑、药水转换、持久化及增幅数据。模型引用本项目机架和 Minecraft 原版纹理，药水使用原生组件与效果接口。 [热力基础](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi)

充能工作台和改装工作台参考热力基础发行构件内的两种工作台和模式说明。MKE 独立编写充电预扣、补给、装卸、物品状态转换和界面。模型引用本项目机架及 Minecraft 的铜、侦测器和工作台贴图。能量兼容层、库存、侧面配置和菜单接入由 Mekanism 运行依赖提供。 [热力基础](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi)

感应合金配方对照 Thermal Expansion `11.0.1.29` 发行构件的原料和产物。MKE 独立编写配方格式、第三原料结算、工厂迁移和界面，使用项目原有的机器和材料资源。侧面配置和容器由 Mekanism 运行依赖提供，青铜使用 Mekanism 的注册项。 [热力膨胀发行构件](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/5372749)

硬化玻璃对照 Thermal Foundation 内嵌的 Thermal Core `11.0.6.24`、Thermal Expansion `11.0.1.29` 和 CoFH Core `11.0.2.56` 的发行行为。MKE 独立编写方块、配方、回收和接触效果。新模型引用原版染色玻璃和 MKE 已有金属纹理，状态图标复用 MKE 自制末影扰动图标。Mekanism 扳手和 NeoForge 传送事件来自运行依赖。 [热力基础](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi) · [热力膨胀](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/5372749)

矿物与催化剂对照 Thermal Expansion `11.0.1.29` 发行包中的感应炉配方。MKE 独立编写整数概率结算、工厂迁移、配方格式与富矿渣、朱砂粉、铜粒图标。运行层使用 Mekanism 现有能源、库存和侧面配置。 [热力膨胀发行包](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/5372749)

感应后处理参考 Thermal Expansion `11.0.1.29` 的粉末、压板与装备配方，以及 Thermal Core `11.0.6.24` 的装备回收经验用途。MKE 独立编写配方、定点经验结算、权限检查和三种压板图标。领取经验按钮使用 Minecraft 原版经验瓶物品模型。 [热力膨胀发行包](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/5372749) · [热力基础](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi)

腐肉制皮、十种木材和西瓜锯切参考 Thermal Expansion `11.0.1.29` 的发行行为。MKE 独立编写适配、配方和经验组件。锯切木屑、原生机器及其配方缓存由 Mekanism 运行依赖提供，领取按钮引用 Minecraft 经验瓶。 [热力膨胀发行包](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/5372749)

分选粉碎和两种催化剂参考 Thermal Expansion `11.0.1.29` 的发行行为。MKE 独立编写配方、分选设备、机器模型和三种矿物粉末图标。模型引用 Minecraft 原版金属、石材和漏斗贴图。固定输入处理和工业接口由 Mekanism 运行依赖提供。 [热力膨胀发行包](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/5372749)

压制目录依据 Thermal Expansion `11.0.1.29` 的 155 条配方及 Thermal Core `11.0.6.24` 的钱币燃料和包装用途。MKE 独立编写加工定义、流体提交、包装块模型及模具、钱币和齿轮图标。木屑和木炭块复用 Mekanism 已有注册项，乳胶沿用 MKE 流体。 [热力膨胀发行包](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/5372749) · [热力基础](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi)

流体装填对照 Thermal Expansion `11.0.1.29` 发行包的装填定义。MKE 独立编写加工数据、经验结算和汇总液槽界面。水瓶、混凝土和苔石使用 Minecraft 物品及组件；流体管道和机器界面通过 Mekanism 运行依赖实现。 [热力膨胀发行包](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/5372749)

冷却和结晶比对 Thermal Expansion `11.0.1.29` 的发行配方及 Thermal Core `11.0.6.24` 的默认结晶费用。MKE 独立编写可选模具和加工数据，原创绘制球形成型模具与硫晶体。使用 Minecraft 和 Mekanism 已有流体、矿物粉、工厂安装器与管网。 [热力膨胀发行包](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/5372749)

离心核对 Thermal Expansion `11.0.1.29` 的发行数据和 Thermal Core `11.0.6.24` 的默认费用。MKE 独立编写加工数据、整数抽样、共用余料槽及存档兼容。沿用 MKE 岩棉和流体，并引用 Minecraft 与 Mekanism 已有材料。 [热力膨胀发行包](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/5372749)

岩石熔融补充目录核对 Thermal Expansion `11.0.1.29` 的 14 条发行配方。MKE 独立编写配方与余热下限，使用 Minecraft 和 MKE 已有的方块、物品与流体，以及 Mekanism 管网。 [热力膨胀发行包](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/5372749)

固定产量植生参考 Thermal Expansion `11.0.1.29` 的发行定义中的培育对象和批量。MKE 独立编写生长和水耗数据，沿用自己的有机灌注器和种源回收机制。输入与产物由 Minecraft 已有注册项提供。 [热力膨胀发行包](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/5372749)

植生抽样与催化参考 Thermal Expansion `11.0.1.29` 的作物产物及催化倍率。MKE 独立编写概率抽样、工厂存档、公共余料槽、配方格式和经验结算。材料沿用 Minecraft 原有物品与 MKE 植生肥。 [热力膨胀发行包](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/5372749)

批量药液参考 Thermal Core `11.0.6.24` 手册记载的整桶酿造与四瓶分装。MKE 独立编写两罐结算、数据包定义、工厂布局与物流链，使用 Minecraft 和 NeoForge 的世界酿造注册与 Mekanism 的能源、液罐和机械管道。 [热力手册所在构件](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi)

铜装备回收通过数据包可选引用 Copper Equipment `1.3.5` 与 Copper Tools & Armor `1.0.0` 的物品注册 ID。发行构件供独立服和 GameTest 验收。MKE 使用自身的标签与配方，铜锭由 Minecraft 注册提供。 [Copper Equipment](https://modrinth.com/mod/copper-equipment/version/9p4nSJEO) · [Copper Tools & Armor](https://modrinth.com/mod/copper-tools-and-armour/version/y8cySGC0)

Mekanism 材料压制、萤石结晶与矿石副产品对照 Thermal Integration `11.0.1.27` 的发行定义。MKE 使用项目自己的配方格式和原有模具，使用 Mekanism 注册项及其原生萤石粉碎。 [Integration 发行构件](https://modrinth.com/mod/thermal-integration/version/hFWGuy24)

钢参考 Thermal Integration `11.0.1.27` 的材料和工业配方。MKE 沿用自身的零件纹理形状并新编配色，通过可选标签引用经核查的 Mekanism Tools 钢装备注册 ID。原生钢的储存、粉碎与烧炼由 Mekanism 运行依赖提供。 [Integration 发行构件](https://modrinth.com/mod/thermal-integration/version/hFWGuy24) · [Mekanism Tools](https://modrinth.com/mod/mekanism-tools/version/v5zlSE9s)

农夫乐事配方使用 Farmer’s Delight `1.21.1-1.3.4` 的作物及奶瓶注册 ID，根据 Thermal Integration 的配方作用独立编写。机器、催化、存档与抽样沿用 MKE 实现，牛奶流体使用 NeoForge 注册。 [农夫乐事](https://modrinth.com/mod/farmers-delight/version/XTVZDOol) · [Thermal Integration](https://modrinth.com/mod/thermal-integration/version/hFWGuy24)

Dyenamics 装填的数据包引用 `1.21.1-3.5.0` 发行构件的物品注册 ID。MKE 独立编写十八色配方和条件，设备与界面使用已有实现。Dyenamics 构件仅用于可选联动及本地验证。 [Dyenamics 发行构件](https://www.curseforge.com/minecraft/mc-mods/dyenamics/files/9011797)

石英强化铁加工使用 Refined Storage `2.0.9` 的真实成品注册项，并参考 Thermal Integration `11.0.1.27` 的冶炼作用。MKE 独立编写条件、标签及机器配方。 [Refined Storage 发行构件](https://modrinth.com/mod/refined-storage/version/lHHiI26k) · [Thermal Integration](https://modrinth.com/mod/thermal-integration/version/hFWGuy24)

Create 工业配方以 Thermal Integration 的配比和产物为参考，使用 Create `6.0.10+mc1.21.1` 的注册 ID、石材标签和原生库存；配方、概率结算、兼容检查与设备布局由 MKE 独立编写。Create 发行构件仅用于本地验收。 [Create](https://modrinth.com/mod/create/version/UjX6dr61) · [Thermal Integration](https://modrinth.com/mod/thermal-integration/version/hFWGuy24)

沉浸工程联动参考 Thermal Integration `11.0.1.27` 中的加工用途和燃料定义。MKE 独立编写配方、标签、启用条件及验收用例，引用沉浸工程 `12.4.2-194`、沉浸石油 `4.5.0-39` 与 Create `6.0.10` 的注册 ID。发行构件用于本地验收。 [沉浸工程](https://modrinth.com/mod/immersiveengineering/version/uNRARSH2) · [沉浸石油](https://www.curseforge.com/minecraft/mc-mods/immersive-petroleum/files/8420142) · [Thermal Integration](https://modrinth.com/mod/thermal-integration/version/hFWGuy24)

Biomes O’ Plenty `21.1.0.14` 发行构件声明 All Rights Reserved。MKE 独立编写联动数据、标签、树冠及土壤规则和测试，引用该模组实际物品、方块和配置特征的注册 ID。依赖构件用于本地测试，项目构件仅打包 MKE 的实现和数据。 [Biomes O’ Plenty](https://modrinth.com/mod/biomes-o-plenty/version/BtZKRp69) · [Thermal Integration](https://modrinth.com/mod/thermal-integration/version/hFWGuy24)

Quark `4.1-489` 的发行元数据指向项目许可证。MKE 通过可选注册 ID 接入木材和包装物，配方、耗能、存档续做和材料守恒测试由 MKE 独立编写。Quark 和 Zeta 构件用于本地验收。 [Quark](https://modrinth.com/mod/quark/version/PVhkl2hW) · [Quark 许可证](https://github.com/VazkiiMods/Quark/blob/master/LICENSE.md) · [Zeta](https://modrinth.com/mod/zeta/version/K1ud4eOu)

神秘农业 `8.0.29` 和 Cucumber `8.0.16` 的发行元数据声明 MIT。MKE 仅引用注册 ID、调用原生配方条件。种源保留、配方计量、条件兼容和测试由 MKE 独立编写，发行构件用于本地验证。 [神秘农业](https://modrinth.com/mod/mystical-agriculture/version/4Wc9oVPI) · [Cucumber](https://modrinth.com/mod/cucumber/version/8421rqFF)

电能限流与流体过滤核对 Thermal Dynamics `11.0.1.23` 的发行构件及对应源码。MKE 独立编写装置、计量、过滤规则和分页界面。工业模型沿用仓库已有外壳，纹理引用 Minecraft 资源。运行时通过 Mekanism 的能源、流体、配置、容器和管网接口工作。 [Thermal Dynamics 发行构件](https://www.curseforge.com/minecraft/mc-mods/thermal-dynamics/files/5372747)

整体组件等级对照 Thermal Foundation 所含 Thermal Core `11.0.6.24` 的用途。MKE 独立编写继承关系、合成布局、平衡数值和四款像素图标，使用项目既有合金与 Mekanism 的控制电路、原子合金、钋和反物质。 [Thermal Foundation 发行构件](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi)

循环加工、溢出和富集增幅参考 Thermal Core `11.0.6.24` 的增幅用途。MKE 独立编写库存预检、逐列提交、概率调整、配方和三款像素图标，复用项目的原生机器与 Mekanism 库存。 [Thermal Foundation 发行构件](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi)

加工液罐扩容参考 Thermal Core 的储液增幅用途。MKE 独立编写倍率、超容量处理、配方、同步和测试，沿用 Mekanism 液罐能力。开发物品模型暂用 Minecraft 空桶贴图。

原生化学品扩容核对 Mekanism `10.7.19.85` 的化学品能力、单机与工厂构造点。MKE 独立编写限定 Mixin、组件和增幅规则、配方及验收。开发物品模型暂用 Minecraft 玻璃瓶贴图。

包装火药块对照 CoFH Core `11.0.2.56` 的发行行为。MKE 独立编写消耗顺序与连锁调度，使用自己的既有包装块模型及 Minecraft 实体。

槽位封片对照 Thermal Expansion `11.0.1.29` 的物品发行注册及 Thermal Core `11.0.6.24` 的物品行为。MKE 独立编写槽位约束、配方、酿造预留和测试，复用 Mekanism 现有槽位接口及 Minecraft 铁活板门贴图。 [Thermal Expansion](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/5372749)

便携经验水晶对照 Thermal Core `11.0.6.24` 与 CoFH Core `11.0.2.56` 的存取、自动拾取及流体用途。MKE 独立编写等级结算、物品组件、NeoForge 流体能力、原生修补后的接入点和合成配方。开发模型引用 Minecraft 紫水晶碎片贴图。 [Thermal Foundation](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi)

原生封片适配核对 Mekanism `10.7.19.85` 的库存、排序和物品配方输入。MKE 独立编写限定接入和测试。 [Mekanism](https://github.com/mekanism/Mekanism/releases/tag/v1.21.1-10.7.19.85)

发电节流对照 Thermal Core `11.0.6.24` 发行源码的节流增幅与缓冲负载。MKE 独立编写产能计量、续烧、数据包字段与合成配方，开发模型引用 Minecraft 比较器贴图。 [Thermal Foundation](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi)

工程视野参考 CoFH 发行记录中查看邻近设备作业范围的用法。共用边界、服务端授权和客户端线框由 MKE 独立实现，使用 Mekanism 配置器、NeoForge 网络接口和 Minecraft 渲染接口。 [CoFH 版本记录](https://github.com/CoFH/Version/blob/main/thermal/changelog.md) · [NeoForge 网络接口](https://docs.neoforged.net/docs/1.21.1/networking/payload/)

通用线圈对照 Thermal Core `11.0.6.24` 的三种非创造线圈及互斥规则。配方、设备适用、便携装配和原生立方桥接由 MKE 独立编写。开发模型引用 Minecraft 金锭、青金石和红石贴图。立方使用 Mekanism `10.7.19.85` 的原生容器、界面和安装器。 [Thermal Foundation](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi) · [Mekanism](https://github.com/mekanism/Mekanism/releases/tag/v1.21.1-10.7.19.85)

工业材料对照 Thermal Core `11.0.6.24` 的炉渣加工、材料块交互与基础燃料用途。MKE 独立编写方块、配方和验收。新炉渣建材的开发模型引用 Minecraft 方块纹理，木炭块直接复用运行依赖 Mekanism `10.7.19.85` 的注册项。 [Thermal Foundation](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi) · [Mekanism](https://github.com/mekanism/Mekanism/releases/tag/v1.21.1-10.7.19.85)

便携储液、范围和炼金增幅对照 Thermal Innovation `11.0.1.23` 发布构件中的适用器具。MKE 独立编写装备判定、储量、药效和范围结算，使用项目既有物品资产、Mekanism 容器以及 Minecraft 和 NeoForge 的原生接口。 [Thermal Innovation 发行包](https://modrinth.com/mod/thermal-innovation/version/pzbezfsE)

野外工具和防护装备对照 Thermal Core `11.0.6.24` 及 CoFH Core `11.0.2.56` 的发行注册、手册及公开源码。MKE 独立编写防护、配方和属性，使用 Minecraft 临时模型、NeoForge 伤害与效果接口以及 Mekanism 的原生充放电槽。 [Thermal Foundation 发行包](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi) · [NeoForge 能力](https://docs.neoforged.net/docs/1.21.1/inventories/capabilities/)

JEI 查询接入依赖 MIT 许可的 `19.20.0.239` 公共 API。分类绘制、机器配方适配及联调由 MKE 独立编写。JEI 仅作为可选客户端依赖，未打包其代码或资产。 [JEI 源码与许可](https://github.com/mezz/JustEnoughItems) · [JEI 插件文档](https://github.com/mezz/JustEnoughItems/wiki/Creating-Plugins)

EMI 查询接入使用 Emi 的 EMI `1.1.24+1.21.1` 公共 API，其模组元数据声明 MIT。`libs/emi-api-1.1.24+1.21.1.jar` 只含该发行包的 `dev/emi/emi/api/` 类和许可文本，仅供编译，不打入成品。发行包内没有许可文件，附带的 MIT 文本取自上游仓库，版权行为 `Copyright (c) 2022 Emi`。 [EMI 源码](https://github.com/emilyploszaj/emi)

基础设备及催化剂的查询对照 Thermal Core `11.0.6.24` 的发行分类。MKE 独立编写环境条件、试剂倍率和余料展示，调用 Minecraft 配方接口及 JEI 公共 API。原生锯切分类的衔接依据 Mekanism `10.7.19.85` 的真实配方 ID。 [CoFH 版本记录](https://github.com/CoFH/Version/blob/main/thermal/changelog.md) · [Mekanism 版本](https://github.com/mekanism/Mekanism/releases/tag/v1.21.1-10.7.19.85)

物品和流体过滤增幅对照 Thermal Core `11.0.6.24` 的发行注册与手册。MKE 独立编写样品数据组件、菜单和能力接入，引用 Minecraft 临时物品图标，以及 Mekanism `10.7.19.85` 的输入能力代理。 [Thermal Foundation 发行构件](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi) · [Mekanism 版本](https://github.com/mekanism/Mekanism/releases/tag/v1.21.1-10.7.19.85)

便携和车载过滤独立编写，沿用 MKE 改装结构与 NeoForge 的物品、实体流体能力。临时物品模型使用既有过滤增幅资源。 [NeoForge 1.21.1 能力文档](https://docs.neoforged.net/docs/1.21.1/inventories/capabilities/)

红石筛选旁通对照 Thermal Dynamics `11.0.1.23` 的发行源码，由 MKE 独立编写。 [Thermal Dynamics 发行包](https://www.curseforge.com/minecraft/mc-mods/thermal-dynamics/files/5372747)

扩容附魔对照 CoFH Core `11.0.2.56` 的公开注册、Thermal Core `11.0.6.24` 发行手册及 Thermal Locomotion `11.0.1.19` 的运输矿车。MKE 独立编写附魔规则、容量适配及验收，使用 Minecraft 与 NeoForge 的动态附魔组件和原版菜单。 [Holding 源码](https://github.com/CoFH/CoFHCore/blob/1.20.x/src/main/java/cofh/core/common/enchantment/HoldingEnchantment.java) · [Thermal Locomotion 发行包](https://modrinth.com/mod/thermal-locomotion/version/nkfnQtdO)

Forgebound `0.1.0-dev` 的仓库根许可为 MIT，版权署名 Forgebound Contributors。MKE 联动采用其注册 ID、八组压制数量、铸造流体量和公开能力，配方使用 MKE 自己的设备格式。联动产物中的铸魂物品及美术由玩家另外安装的 Forgebound 提供。

固定储存扩容针对 Mekanism `10.7.19.85` 的物品容器、方块容器、拆装、安装器、带数据合成与菜单同步接入，扩容与溢出处理由 MKE 编写。物品、模型及原生界面由 Mekanism 依赖提供，附魔组件由 Minecraft 提供。 [Mekanism 版本](https://github.com/mekanism/Mekanism/releases/tag/v1.21.1-10.7.19.85) · [NeoForge 数据组件](https://docs.neoforged.net/docs/1.21.1/items/datacomponents/)

Forgebound 合金输送验收调用铸魂本体和奥术附属 `0.1.0-dev` 本地构建暴露的标准流体能力。黑曜石与星辉金联动使用现有的物品和流体 ID、计量及冷却时间，MKE 配方和联动测试使用各自项目格式独立编写。铸魂的设备和素材由其运行依赖提供。 [NeoForge 流体能力](https://docs.neoforged.net/docs/1.21.1/inventories/capabilities/)

沉浸工程的金属杆模具和成品使用 `12.4.2-194` 发行构件注册的物品，材料按 Forgebound `0.1.0-dev` 的金属熔化量与沉浸工程每锭出杆数量换算。配方与验收自行编写，铸魂和沉浸工程的物品与美术均由运行依赖提供。 [沉浸工程发行构件](https://modrinth.com/mod/immersiveengineering/version/12.4.2-194)

催化回收的默认消耗和能耗倍率参考 Thermal Core `11.0.6.24` 发行手册的催化回收室条目。兼容范围、规则读取、批次落盘和验收由 MKE 独立实现。临时物品模型引用项目已有的康铜齿轮纹理。 [Thermal Foundation 发行构件](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi)

储物袋整体组件根据 Thermal Core `11.0.6.24` 的 `SatchelItem`、`InventoryContainerItemAugmentable` 和发行手册核对扩展方式。五档部件交换、物品数据与改装台接入由 MKE 独立实现。存取界面使用 Minecraft 的通用容器纹理，权限继续使用 Mekanism 公开安全接口。 [Thermal Foundation 发行构件](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi) · [Mekanism 版本](https://github.com/mekanism/Mekanism/releases/tag/v1.21.1-10.7.19.85)

器具的多档倍率以 Thermal Innovation `11.0.1.23` 与 Thermal Core `11.0.6.24` 发行手册中的整体组件说明为参考。数据定义、装卸逻辑及边界验收由 MKE 独立编写，充放电使用 NeoForge 能源能力与 Mekanism 现有充电槽。 [Thermal Innovation 发行构件](https://modrinth.com/mod/thermal-innovation/version/pzbezfsE)

基础燃料与铸币依据 Thermal Core `11.0.6.24`、Thermal Foundation `11.0.6.70` 的发行数据核对。钱币模型引用 MKE 已有币形和 MKE、Mekanism、Minecraft 的运行纹理。通用燃料通过 NeoForge 的物品属性查询与 MKE 原有发电结算独立实现。熔融钢联动验证 Productive Metalworks `1.21.1-1.15.1` 的注册流体和每锭液量，沉浸工程提供实际模具和产物。 [Thermal Foundation](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi) · [Productive Metalworks](https://github.com/JDKDigital/productivemetalworks/tree/dev-1.21.1)

辅助反应室的默认功率和效率依据 Thermal Core `11.0.6.24` 的发行手册和注册值核对。MKE 独立实现规则、准确的燃烧末刻、原有档案兼容及验收用例。临时物品模型引用 MKE 的既有发电增幅纹理。 [Thermal Foundation](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi)

桶、流体球的自动灌装与 Thermal Core `11.0.6.24` 的 `BottlerRecipeManager` 和发行手册对照。MKE 独立实现配方生成、覆盖与验收，运行时调用 NeoForge 物品流体能力，沿用 MKE 的流体球和各依赖自身注册的容器。 [Thermal Foundation](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi) · [NeoForge 流体能力](https://docs.neoforged.net/docs/1.21.1/inventories/capabilities/)

锡、铅、青铜压制及钻头、锯片的用途对照 Thermal Foundation `11.0.6.70` 与 Thermal Innovation `11.0.1.23` 发行配方。MKE 编写配方、注册和测试，临时图标引用 MKE 已有零件纹理。两条铸魂合金参照本地 Forgebound `0.1.0-dev` 的实际熔炼、合金及成型计量，成品由 Forgebound 注册。 [Thermal Foundation](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi) · [Thermal Innovation](https://modrinth.com/mod/thermal-innovation/version/pzbezfsE)

原版宝石齿轮与充能弹加工行为对照 Thermal Core `11.0.6.24` 的宝石组注册、发行配方及 Thermal Expansion `11.0.1.29` 的齿轮模具配方。MKE 配方与验收独立编写，齿轮开发图标引用 MKE 自有纹理。粉末由 Mekanism、MKE 或 AE2 的现有注册项提供。 [Thermal Foundation](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi) · [Thermal Expansion](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/5372749)

通量钻锯的范围选择、矿用附魔和电锯右键功能对照 Thermal Innovation `11.0.1.23` 发行构件。范围存档、扣费、标签和验收由 MKE 独立编写，右键转换调用 Minecraft 原生斧类交互。 [Thermal Innovation](https://modrinth.com/mod/thermal-innovation/version/pzbezfsE)

Forgebound 部件成型在运行时读取本地 `0.1.0-dev` 依赖的原生配方和材料目录，并调用其公开的成型结果和回炉计量方法。MKE 独立编写适配、逐线预算、保存与验收。部件定义、源配方和模型仍由 Forgebound 依赖提供。

部件回炉读取同一 Forgebound 依赖的熔炼目录，调用其公开的铸造记录及生成件回炉查询。MKE 独立实现优先级、耗电换算、返液上限、产线读回与 MEK 管道验收。

通用金属浇铸依据 Thermal Integration `11.0.1.27` 的加工目录，以及 Productive Metalworks `1.21.1-1.15.1` 的真实流体、模具注册和原生熔炼、浇铸计量。Productive Metalworks 的发行元数据声明 All Rights Reserved。九条 MKE 数据配方独立编写，依赖方在运行时提供流体和模具。 [Thermal Integration](https://modrinth.com/mod/thermal-integration/version/hFWGuy24) · [Productive Metalworks 许可](https://github.com/JDKDigital/productivemetalworks/blob/dev-1.21.1/LICENSE.txt)

基础炉炼、手工齿轮及火焰弹合金根据 Thermal Core `11.0.6.24` 与 Thermal Foundation `11.0.6.70` 的工艺目录核对。MKE 用自己的配方、进度键、现有材料标签和 Mekanism 物料编写数据。对应设备的简体中文名称依据 Thermal Core 中同用途机器的简短名称登记在 MKE 语言键下。 [原版简体中文](https://github.com/CoFH/ThermalCore/blob/1.20.x/src/main/resources/assets/thermal/lang/zh_cn.json) · [Thermal Foundation](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi)

轨道扳手交互与交叉轨地形边界对照 Thermal Locomotion `11.0.1.19` 及 CoFH Core `11.0.2.56`。MKE 独立接入 Mekanism 工具能力和 Minecraft 破坏流程。工厂标签直接使用运行时 Mekanism 控件与该依赖提供的图标。 [Thermal Locomotion](https://modrinth.com/mod/thermal-locomotion/version/nkfnQtdO) · [Mekanism 源码](https://github.com/mekanism/Mekanism/tree/1.21.x)

经验图标使用 Minecraft 的经验瓶，领取使用项目现有经验账本。能量显示调用运行时 Mekanism 的单位设置和格式化接口。 [Thermal Core 模块](https://github.com/CoFH/ThermalCore/tree/1.20.x) · [Mekanism](https://github.com/mekanism/Mekanism/tree/1.21.x)

副产物增幅延用 MKE 已有的配方、样本保存和机床增幅能力。富集与溢出的玩法参考 Thermal Core 的机器增幅目录，MKE 的适用范围独立实现。 [Thermal Core 增幅规则](https://github.com/CoFH/ThermalCore/blob/1.20.x/src/main/java/cofh/thermal/lib/util/ThermalAugmentRules.java)

锡、铅、镍、银的矿物副产配比及八种基础金属的粉板回收对照 Thermal Foundation `11.0.6.70` 发行目录。MKE 配方使用现有类型和原生通用标签。青铜工具与护甲来自运行时可选的 Mekanism Tools `10.7.19.85`。 [Thermal Foundation](https://modrinth.com/mod/thermal-foundation/version/44ilyZbi) · [Mekanism Tools](https://www.curseforge.com/minecraft/mc-mods/mekanism-tools/files/all)

菌菇基底对照 Thermal Cultivation `11.0.1.24`。 [Thermal Cultivation](https://modrinth.com/mod/thermal-cultivation/version/A2jLUXFB)

便携器具的佩戴槽、供电范围及磁铁主动吸取参考 Thermal Innovation `11.0.1.23`。MKE 独立编写槽位标签、暂停状态、过滤与结算。饰品槽访问使用 Curios 发行包的公开 NeoForge 能力，兼容性测试使用 `9.6.1+1.21.1`，其发行元数据标记 `LGPL-3.0-or-later`。测试仅在本地额外加载该构件。 [Thermal Innovation](https://github.com/CoFH/ThermalInnovation/tree/1.20.x) · [Curios API](https://docs.illusivesoulworks.com/curios/inventory/basic-inventory) · [Curios 发行包](https://modrinth.com/mod/curios/version/8lywiRts)


以后有复用时，在此按文件记录路径、作者、上游 URL、固定版本、许可和修改情况。MKE 模型、图标和 GUI 以原创资源立项，使用现有素材前按其文件级来源确认授权。

1.21.1 材料统一插件调用 Almost Reliable 的 Almost Unified `1.21.1-1.4.2` 公开插件与配方接口。发行元数据标注 `All Rights Reserved`。Gradle 仅编译时引用 Maven 的 `api` 构件，玩家按需单独安装 Almost Unified。AllTheOres 只按化学品与物品注册 ID 检查。ATM10 8.6 的配置用于本地对照。磨粉、感应和制板转换由焓能学按官方发行版的加工行为独立实现。 [Almost Unified 官方 API](https://docs.almostreliable.com/almostunified/api/) · [Almost Unified 源项目](https://github.com/AlmostReliable/almostunified) · [CoFH 对应发行版源码](https://nexus.covers1624.net/repository/cofh-releases/com/teamcofh/thermal_core/1.20.1-11.0.6.24/thermal_core-1.20.1-11.0.6.24-sources.jar)

1.21.1 的自动熔融和浇铸读取运行环境中 Productive Metalworks `1.21.1-1.15.1` 已加载的配方字段，复用 NeoForge 原料和流体表示。转换、优先级、电费和存档由焓能学实现。依赖继续由玩家按需安装。 [Productive Metalworks 源项目](https://github.com/JDKDigital/productivemetalworks/tree/dev-1.21.1)

精妙存储扩容兼容编译时使用 Sophisticated Storage `1.21.1-1.6.24.2256` 和 Sophisticated Core `1.21.1-1.5.44.2506` 的公开发行构件，两者均标注 `All Rights Reserved`。焓能学自有的 Mixin 将扩容加入原生单槽上限计算，通过 Minecraft 的附魔组件传递等级，并为储液罐和产物筛选提示提供中文。玩家按需单独安装两个依赖。 [Sophisticated Storage 发行构件](https://modrinth.com/mod/sophisticated-storage/version/Nvhhh8x5) · [Sophisticated Core 发行构件](https://modrinth.com/mod/sophisticated-core/version/rgBL8ySN)

精妙背包兼容按 P3pp3rF1y 与 Ridanisaurus 的 Sophisticated Backpacks `1.21.1-3.26.23.2263` 核对。联合测试使用 Sophisticated Core `1.21.1-1.5.42.2496` 和 Sophisticated Storage `1.21.1-1.6.20.2239`，三份构件的 `META-INF/neoforge.mods.toml` 均标注 `All Rights Reserved`。MKE 独立实现物品标签与可选 Mixin，运行时读取已安装背包的物品组件并调用精妙核心的单槽上限接口。依赖由玩家另行安装。 [Sophisticated Backpacks 发行页](https://www.curseforge.com/minecraft/mc-mods/sophisticated-backpacks)

## 0.1.3-rc.2 本地开发记录

`multi_source_augment.png` 与 `bulk_ejection_augment.png` 为本项目独立绘制的 16×16 像素图案，沿用自有组件外框与配色。未提取 Thermal 或其他模组的美术素材。离心两步路线和额外源方块加速由焓能学实现。设备形态和适用能力参考 Thermal Foundation 11.0.6.70 内嵌的 Thermal Core 11.0.6.24。

紧凑型工业涡轮机按 Compact Mekanism Machines 0.2.0 发行构件的原生能量接口适配。Evolved Mekanism 1.3.0-fix3 的可选发电注册通过版本和资源来源核对。附属文件均只作独立运行依赖，焓能学未内置其二进制或修改其发行包。

矿脉验证在单独测试服加载 [暮色森林 4.8.3281](https://www.curseforge.com/minecraft/mc-mods/the-twilight-forest/files/7382493)、[天境 1.5.10](https://modrinth.com/mod/aether/version/K5X5qMwG)、Allthemodium 3.1.1、Deeper and Darker 1.4.1、Stellaris 1.4.25 和 AllTheOres 3.2.0 等模组。内置规则仅引用相关注册 ID。独立替换包只含焓能学的区域配置。

## 0.1.3-rc.3 矿源轮盘

手持模式直接接入 Mekanism 10.7.19.85 的 `IGenericRadialModeItem`、`RadialData` 与模式切换消息。焓能学图标使用自身的谐振器贴图，沉浸选项在运行时引用已安装模组提供的 `immersiveengineering:textures/item/drillhead_steel.png`。按 [Immersive Engineering 12.4.2-194](https://modrinth.com/mod/immersiveengineering/version/uNRARSH2) 的 `ExcavatorHandler`、`MineralWorldInfo`、`MineralVein`、`MineralMix` 和 `ExcavatorLogic` 核对功能。第三方类、源文件、图标和测试包均未复制进焓能学 JAR。

## 0.1.3-rc.4 高阶工厂与配置卡

核对本地 NeoForge 1.21.1 的 Mekanism 10.7.19.85、Mekanism Extras 1.4.1 和 Evolved Mekanism 1.3.0-fix3 的分级、安装器与熔炼工厂用料。使用焓能学自己的方块、菜单与模型模板，运行时引用对应附属的 `block/factory/front_led` 模型。未分发这些附属的模型和材质。Mekanism Card 2.4.2 的检查范围为内存卡的配置复制和单点、批量粘贴。GuideME 21.1.17 为测试依赖。上述附属的实现、资源和 JAR 均未打入本模组。

## 0.1.3 无发电模块兼容

核对 Mekanism Extras 1.4.1、1.4.2 的可选机组类和数据包声明，以及 Mekanism 10.7.19.85 的同步扫描行为。仅在对应机组不可用时对原包资源和扫描入口做条件处理，见 ADR-200。未复制原附属的实现或美术。

## 0.1.4-rc.1 本地自动种植试验

参考工业先锋 1.21 分支的播种与收割判定，使用 Mystical Agriculture 8.0.29 的公开作物访问方法。Cucumber、神秘农业、农夫乐事与潘马斯农场由独立测试环境提供。实现与规则文件独立编写，未引入第三方源文件、纹理或二进制构件。[参考与验证记录](automatic-crops.md#实现参考)

## 0.1.4-rc.2 作物识别与 JEI

在本地读取第三方模组注册表、作物类签名和成熟掉落数据，使用运行时物品 ID 做配方适配。为测试中缺失中文的神秘农业、Herbs & Harvest 和两个潘马斯模组独立编写简体中文条目。使用 JEI 19.32.0.359 检查配方布局与查询。第三方测试包、图标、原版语言文件和测试客户端探针未打入成品。各模组版本见[自动种植说明](automatic-crops.md)。

## 0.1.4-rc.3 植物与收获规则

读取本地测试环境中第三方作物的方块状态、掉落表、标签和世界生成配置，按 NeoForge 注册表查询结果独立编写通用规则。针对种植页涉及的少量缺失译名补充简体中文。未分发第三方模组、第三方美术或第三方脚本。覆盖边界详见[自动种植说明](automatic-crops.md)。

## 0.1.4-rc.5 ME 工厂与样板转移

在本地检查 [Mek Energistics](https://www.curseforge.com/minecraft/mc-mods/mek-energistics) 3.0.7 的方块类型、菜单、侧栏公开边界和安装器调用顺序，独立编写可选适配。该版本模组元数据标注 MIT。按本地包元数据，Mekanism Extras 1.4.1 标注 MIT，AdvancedAE 1.6.12 和 ExtendedAE 2.2.43 标注 LGPL-3.0，AE2LT 2.1.2-beta4 与封包扩展 1.2.2-beta3 标注 GNU LGPL 3.0。AE2 19.2.20、Applied Mekanistics 1.6.3 的元数据指向各自仓库，本次仅调用本地安装的运行时接口并验证机器行为。JEI 19.32.0.359 用于检查处理样板转移。上述包、源码、美术和测试截图均未嵌入焓能学 JAR。

## 0.1.4-rc.6 ME 单机兼容

通过本地 Mekanism 10.7.19.85 源码及 Mek Energistics 3.0.7、More Machines 1.4.2、Evolved Mekanism 1.3.0-fix3 的类签名与运行行为核对容器创建、配方缓存和消耗接口。新增代码为本项目的运行时适配与自动化测试。未复制或分发第三方源码、美术或模组包。

## 0.1.4-rc.7 ME 样板存档与固化仓输入

依照本地 Mek Energistics 3.0.7 的运行时接口和实际读档结果，独立编写两处可选 Mixin。通过已有的输入布局和端口进行模拟及投料，未复制输入路由实现。实测用的第三方模组、存档、样板数据和独立服夹具均未打入焓能学 JAR。

## 0.1.4-rc.8 矿脉探测仪与工匠工作台

功能调查参考 GTCEu Modern 的 1.21 分支，包括[手持探矿仪](https://github.com/GregTechCEu/GregTech-Modern/blob/1.21/src/main/java/com/gregtechceu/gtceu/common/item/behavior/ProspectorScannerBehavior.java)、[地图和列表](https://github.com/GregTechCEu/GregTech-Modern/blob/1.21/src/main/java/com/gregtechceu/gtceu/common/mui/widgets/prospector/ProspectorMapHandler.java)与[路标管理](https://github.com/GregTechCEu/GregTech-Modern/blob/1.21/src/main/java/com/gregtechceu/gtceu/integration/map/WaypointManager.java)。按本项目已有的服务端矿区数据和绑定权限独立实现，无 GT 前置、源码或资源。探测仪物品图标为本项目新绘的 16×16 像素图。

通过本地 Mekanism 10.7.19.85 的改造台界面、槽位和按钮接口核对布局与交互。面板运行时使用已安装的 MEK 原生控件及背景。可选路标接口通过本地 Xaero Minimap 26.4.2、JourneyMap 6.0.1、FTB Chunks 2101.1.24 的实际方法和本地保存结果验证，不嵌入它们的 JAR、地图数据、贴图或第三方实现。

## 0.1.4-rc.9 探测仪界面

参考 GTCEu Modern 1.21 分支中[探测仪面板](https://github.com/GregTechCEu/GregTech-Modern/blob/1.21/src/main/java/com/gregtechceu/gtceu/common/item/behavior/ProspectorScannerBehavior.java)、[矿物筛选列表](https://github.com/GregTechCEu/GregTech-Modern/blob/1.21/src/main/java/com/gregtechceu/gtceu/common/mui/widgets/prospector/ProspectorMapHandler.java)及[地图显示](https://github.com/GregTechCEu/GregTech-Modern/blob/1.21/src/main/java/com/gregtechceu/gtceu/common/mui/widgets/prospector/ProspectorMapTexture.java)的交互设计。以项目自身的矿区数据独立编写色点绘制和控件，在运行时读取游戏中的物品图标和色彩。没有引入 GT 的代码、纹理或运行依赖。

## 0.1.4-rc.10 探测仪与沉浸工程投影

- 运行时调用 Mekanism 10.7.19.85 提供的 GuiMekanism、GuiInnerScreen、GuiElement 和 GuiUtils，使用已安装模组的面板、内屏、按钮、侧栏与文本配色。焓能学的 JAR 未打包这些材质。
- 通过本地 Immersive Engineering 1.21.1-12.4.2-194 和上游 1.21.1 的 [ExcavatorHandler](https://github.com/BluSunrize/ImmersiveEngineering/blob/1.21.1/src/api/java/blusunrize/immersiveengineering/api/excavator/ExcavatorHandler.java)、[MineralVein](https://github.com/BluSunrize/ImmersiveEngineering/blob/1.21.1/src/api/java/blusunrize/immersiveengineering/api/excavator/MineralVein.java) 及 [MineralWorldInfo](https://github.com/BluSunrize/ImmersiveEngineering/blob/1.21.1/src/api/java/blusunrize/immersiveengineering/api/excavator/MineralWorldInfo.java) 核对圆形边界、整数权重和余量。继续通过可选接口读取，投影、渲染和测试独立实现，未引入上游的源码或图像。

## 0.1.4-rc.11 封包供应器

本次检查 [AE2](https://modrinth.com/mod/ae2/version/7Ac6mXbf) 19.2.20、[AE2 Lightning Tech](https://modrinth.com/mod/ae2-lightning-tech/version/KYzEhdFY) 2.1.2-beta4 和 [AE2LT Packaged Pattern Provider](https://github.com/AE2-Lightning-Tech-Reborn/AE2LT-Packaged-Pattern-Provider-Reborn) 1.2.2-beta3 的实际构件。Gradle 按 Modrinth 文件版本锁定，仅作编译依赖。使用公开的实体加工、适配器注册、核心物品、原料投递及回库过滤接口。适配代码与配方由本项目编写，物品模型叠用本项目现有末影合金齿轮和原子整合组件图层，未复制上游源码、模型或纹理，也未把这些依赖打入 JAR。

| 编译依赖 | 构件元数据中的协议声明 | SHA-1 |
| --- | --- | --- |
| AE2 19.2.20 | See GitHub repository for details | `6ea9ea3e1c036a1f036173f3f38d4f7badaf1d28` |
| AE2 Lightning Tech 2.1.2-beta4 | GNU LGPL 3.0 | `f930e7c29a0527679e6ff86bd269ba7dcdef1318` |
| AE2LT Packaged Pattern Provider 1.2.2-beta3 | GNU LGPL 3.0 | `d6c77907103303f6f2121bcfef39e6482fa6cc09` |

## 0.2.0 元素循环

- 设计调查参考 Team CoFH 的 [1.12.2 反应发电](https://teamcofh.com/docs/1.12/thermal/reactant-dynamo/)、[冷却调节](https://teamcofh.com/docs/1.12/thermal/thermal-mediator/)和[加工专精目录](https://teamcofh.com/docs/1.12/thermal-expansion/)。仅作玩法对照，未复制或打包其代码、美术、模型或说明文字。上游条款见 [Thermal Expansion Legacy](https://github.com/CoFH/ThermalExpansion-1.12-Legacy)。
- Mekanism 团队，Mekanism 1.21.1-10.7.19.85。使用已安装依赖公示的 BasicHeatCapacitor、HeatCapacitorHelper、ITileHeatHandler、GuiHeatTab、配置和能量接口。本地 10.7.19.85 JAR 的模组元数据标注 MIT，见[上游仓库](https://github.com/mekanism/Mekanism)。机器底座沿用焓能学已有模型及其运行时资源引用。无新增上游贴图或类文件副本。
- 新增反应炉和调节器面板、四种粉末、桶内液面及六个专精图标按焓能学原创像素图形制作。液体渲染沿用已有流体框架，引用运行时 Minecraft 1.21.1 的水流动画与桶底图，无外部美术文件导入。[Just Enough Items](https://github.com/mezz/JustEnoughItems)（mezz）通过编译接口 19.20.0.239 提供配方展示。实测运行版 19.51.0.417，模组元数据标注 MIT，均为外部依赖。

## 0.2.0 管道及材质统一

本项目独立实现管道路由、端口预算及五个组件。玩法对照 Thermal Dynamics 11.0.1.23，来源同[管线调节与流体过滤](thermal-dynamics.md)。使用 Mekanism 10.7.19.85 的严格能源接口与转换适配，以及 NeoForge 21.1.267 的物品、流体和能量能力。未复制上游管道实现。能量换算随运行时 MEK 设置。管道模型由焓能学独立编写，使用自绘的管芯和 Minecraft 1.21.1 的运行时材质 ID（深板岩瓦、混凝土、铜块和铁块）。物品显示采用已安装 MEK 的同类视角参数。工具 tools/IndustrialSprites.java 延续项目原有过滤规制的金属框与触点、殷钢粉轮廓和既有能源炉外壳，独立绘制内部图案。未嵌入第三方贴图、模型或类。

## 0.2.0 信素复合管与管道分流

玩法调查参考 Team CoFH 1.12 公开说明中的[复合物品管](https://teamcofh.com/docs/1.12/thermal/signalum-plated-itemduct/)、[复合流体管](https://teamcofh.com/docs/1.12/thermal/signalum-plated-fluiduct/)与[取回器](https://teamcofh.com/docs/1.12/thermal/retrievers/)。代码、分档和配方由焓能学独立实现。注册、资源模型与能力复用本项目既有管道实现，图标生成源见 tools/IndustrialSprites.java。沿用上节的运行时依赖，无新增第三方文件。

## 0.2.0 自动化设备与生物处理

Team CoFH 的[自动执行器](https://oldcofh.github.io/docs/thermal-expansion/devices/autonomous-activator/)、[方块破坏机](https://oldcofh.github.io/docs/thermal-expansion/devices/terrain-smasher/)及 1.12 的[捕捉球](https://teamcofh.com/docs/1.12/thermal/morb/)、[捕捉器](https://teamcofh.com/docs/1.12/thermal/creature-encaptulator/)、[离心专精](https://teamcofh.com/docs/1.12/thermal/augment-enstabulation-apparatus/)、[奥术附魔](https://teamcofh.com/docs/1.12/thermal/arcane-ensorcellator/)和[储罐供液合成](https://teamcofh.com/docs/1.12/thermal/augment-fluidic-fabrication/)只用于玩法调查。实现、配方、说明和新面板图形均由项目独立制作，没有导入第三方热力代码或素材。

本批依赖 Mekanism 团队的 Mekanism 10.7.19.85（MIT）的 RecipeFormula、FormulaAttachment、配置与升级接口，NeoForge 团队的 NeoForge 21.1.267 的模拟玩家、事件与流体接口，以及已有的 JEI 外部接口。机壳、菜单、基础面板与图标沿用项目现有框架，工具源见 tools/IndustrialSprites.java。早期候选版通过资源 ID 给捕捉球叠加 Minecraft 物品图。自 rc.12 起，十种生物标记采用焓能学自绘的玻璃内嵌图案。

## 0.2.0 维修、无线充电与人员运输

玩法调研参考 Team CoFH 1.12 [耐久重构](https://teamcofh.com/docs/1.12/thermal/augment-flux-reconstruction/)、[无线充能](https://teamcofh.com/docs/1.12/thermal/augment-parabolic-flux-coupling/)、[人员管道](https://teamcofh.com/docs/1.12/thermal-dynamics/viaduct/)以及 1.7.10 [充能板](https://oldcofh.github.io/docs/thermal-expansion/plates/charge-plate/)、[弹射板](https://oldcofh.github.io/docs/thermal-expansion/plates/impulse-plate/)、[牵引板](https://oldcofh.github.io/docs/thermal-expansion/plates/excursion-plate/)和[传送板](https://oldcofh.github.io/docs/thermal-expansion/plates/teleport-plate/)。只对照玩法，代码、数值、说明、配方和新增图标由焓能学独立实现。

使用 Mekanism 10.7.19.85（Mekanism 团队，MIT）已安装的能源、安全接口和液槽控件，NeoForge 21.1.267 的可修复属性与能力接口，以及 Minecraft 1.21.1 原生服务端传送与方块连接机制。新物品和板面使用项目的 tools/IndustrialSprites.java，板侧通过资源编号引用运行时 Minecraft 磨制深板岩。未导入第三方贴图、类或模型文件。

## 0.2.0 蒸汽与便携工业设备

对照 Team CoFH 1.12 [锅炉改造](https://teamcofh.com/docs/1.12/thermal/augment-boiler-conversion/)、[汽轮改造](https://teamcofh.com/docs/1.12/thermal/augment-turbine-conversion/)、[树脂漏斗](https://teamcofh.com/docs/1.12/thermal/augment-resin-funnel/)、[精炼回流](https://teamcofh.com/docs/1.12/thermal/augment-reflux-column/)、[材料词典](https://teamcofh.com/docs/1.12/thermal/forge-lexicon/)及[自动材料转换](https://teamcofh.com/docs/1.12/thermal/lexical-transmuter/)，以及 1.7.10 [便携设备目录](https://oldcofh.github.io/docs/thermal-expansion/)。上述资料用于玩法调查。未复制上游实现、素材或说明。

运行时调用 Mekanism 团队的 Mekanism 10.7.19.85（MIT）化学品、矿辞过滤器、机器配置与锯切配方缓存接口。锯木机仍使用项目已有的 Mixin 扩展点。使用 NeoForge 21.1.267 的事件、能量和流体接口，沿用原 JEI 外部依赖。两个机壳引用本项目已有模型及运行时资源，新部件图标源为 tools/IndustrialSprites.java。无新增内嵌第三方资源。

## 0.2.0 后续核查

玩法来源沿用旧版清单中的 [低温能量管](https://teamcofh.com/docs/1.12/thermal/cryo-stabilized-fluxduct/)、[红石继电器](https://teamcofh.com/docs/1.12/thermal/redstone-relay/)、[荧石照明器](https://oldcofh.github.io/docs/thermal-expansion/lighting/glowstone-illuminator/)与[流明灯](https://oldcofh.github.io/docs/thermal-expansion/lighting/lumium-lamp/)公开说明。仅参考玩法。本项目新增管道和继电器模型引用既有项目模型，照明和矿物临时模型引用 Minecraft 1.21.1 运行时原生资源 ID。照明使用 Mekanism 10.7.19.85（MIT）配置卡能力，代码、配方及数值独立实现。没有导入热力源码或美术。


## 0.2.0-rc.9 附属兼容和吞吐

本轮使用本地发行构件检查 Mekanism 10.7.19.85、Extras 1.4.1、Evolved 1.3.0-fix3、MEK Energistics 3.0.7 的公开运行时能力与实际锯切缓存入口。新增适配沿用焓能学已有 Mixin 与数据包规则，未引入第三方源码或资源。隔离封包测试依赖使用发布版本 AE2 19.2.20、AE2 Lightning Tech 2.1.2-beta4、AE2LT Packaged Pattern Provider 1.2.2-beta3、Thunderbolt Core 2.0.3-beta3、LDLib2 2.2.48；其中前述三种缺失构件通过发布平台下载并核对散列值。来源：[封包供应器](https://www.curseforge.com/minecraft/mc-mods/ae2lt-packaged-pattern-provider/files/9272376) · [Lightning Tech](https://www.curseforge.com/minecraft/mc-mods/ae2-lightning-tech/files/9270385) · [Thunderbolt Core](https://modrinth.com/project/M5jhzZXH/version/QIXXn4rt)。所有可选发行构件仅置于本地测试依赖目录。

## 0.2.0-rc.10 外观与中文名称

新管道、管道覆盖板几何、机壳、站点、照明与矿石模型和材质由本项目独立实现，生成源见 tools/visual_revision_models.py 和 tools/VisualRevisionSprites.java。覆盖板只在运行时读取已安装方块模型的材质，不分发原方块材质。新增界面调用 Mekanism 10.7.19.85（MIT）的 GuiMekanism、GuiInnerScreen、MekanismButton 等组件。

对应常用中文名称以发行构件中的中英文语言文件核对：Team CoFH [Thermal Expansion 5.5.7.1](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/2926431)、[Thermal Dynamics 2.5.6.1](https://www.curseforge.com/minecraft/mc-mods/thermal-dynamics/files/2920505)、[Thermal Foundation 2.6.7.1](https://www.curseforge.com/minecraft/mc-mods/thermal-foundation/files/2926428)、[Thermal Expansion 4.1.5-248](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/2388758)。只采用对应的常用简短名称，未打包上游语言文件、代码、材质或模型。无对应功能的原创内容保留自身名称。


## 0.2.0-rc.11 既有工业美术与机器清理

新设备正面使用焓能学原有磨粉机、斯特林能源炉材质的边缘与金属配色，内部工艺图案由 tools/VisualRevisionSprites.java 独立绘制。模型继承现有焓能学机壳并通过项目原有的资源引用使用已安装 Mekanism 的机壳材质。未新增打包外部图片。矿辞转换器及词典已经移除，材料统一使用 Mekanism 自带标签转换器和整合包规则。


## 0.2.0-rc.12 工业资源适配

定稿机壳、机器正面、三触点增幅卡托，以及信素、流明和殷钢色板取自本项目已有资源。新增工具、管件、矿物、生物球内嵌标记、灯具和液面使用项目自己的像素画与几何。生成源为 tools/IndustrialSprites.java、tools/VisualRevisionSprites.java 和 tools/visual_revision_models.py。覆盖板预览在运行时读取指定方块的材质。

Team CoFH 的 Thermal Expansion 1.12.2 5.5.7.1 仅作设备工作面和用途的对照。MEK 10.7.19.85 的原生端口与机壳按资源 ID 引用，桶身引用 Minecraft 1.21.1 的原生铁桶。两种能源炉沿用项目已有的线圈和充电口。JEI 面板调用 JEI 和 Mekanism 的界面范围接口。


## 0.2.0-rc.13 覆盖板合成

参考 Applied Energistics 2 团队的 1.21 玩家指南及 19.2.20 发布标签中 FacadeRecipe 的摆法、产量和按方块决定结果的行为。该 Java 文件头注明 LGPL-3.0-or-later。本项目通过 Minecraft/NeoForge 合成接口、方块标签、烘焙模型和 JEI 工作台扩展独立实现，继续使用焓能学原有样板图。AE2 与 GuideME 发行 JAR 仅用于本地同装验证。[AE2 玩家指南](https://guide.appliedenergistics.org/1.21/items-blocks-machines/facades) · [AE2 19.2.20 对应源码](https://github.com/AppliedEnergistics/Applied-Energistics-2/blob/neoforge/v19.2.20/src/main/java/appeng/recipes/game/FacadeRecipe.java)

## 0.2.0-rc.14 Mekanism 运行版本

Mekanism 团队的 10.7.19.85 与 10.7.20.86 核心模组按独立依赖加载。新版 Maven POM 标注 MIT。本项目调用原生传输类型过滤和锯切输出处理器，旧版的逐刀兼容逻辑由焓能学实现。同版 Mekanism Generators 作为外部模组参与验证。[10.7.20.86 Maven 元数据](https://modmaven.dev/mekanism/Mekanism/1.21.1-10.7.20.86/Mekanism-1.21.1-10.7.20.86.pom) · [接口与适配理由](architecture-decisions.md#adr-228同一发行包支持-mek-10719-和-10720)
