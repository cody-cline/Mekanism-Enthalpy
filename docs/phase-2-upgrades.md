# Phase 2 整体组件与增幅

本页记录第一档及基础校验。当前 1.21.1 的五档默认参数、工厂验证和数据包继承见 [整体组件等级](integral-component-tiers.md)。

当前规则还支持四种作用域、前置增幅和双向互斥。 [增幅作用域](augment-scopes.md)

| 物品 | 注册 ID | 默认规则 |
| --- | --- | --- |
| 硬化整体组件 | `mekenthalpy:hardened_integral_component` | 提供 1 个增幅槽。能源容量上限按原生值乘 1.5 |

这组倍率用于首轮验证。默认适用类型是电力熔炼炉的方块实体 ID `mekanism:energized_smelter`。Phase 2 通过 `MachineUpgrades` 的服务端接口操作。物品模型现阶段引用 Minecraft 自带贴图。电力熔炼炉、合成配方和界面已在下一阶段接入。 [Phase 3 电力熔炼炉](phase-3-smelter.md)

## 数据包

在现有数据包里使用以下相对路径覆盖同名的默认 JSON，再在服务端执行 `/reload`。

| 相对路径 | 字段与范围 |
| --- | --- |
| `data/mekenthalpy/mekenthalpy/integral_components/hardened_integral_component.json` | `machine_types` 为非空方块实体类型 ID 列表，`augment_slots` 为 0–8 的整数，`energy_capacity_multiplier` 为 1–16 |
| `data/mekenthalpy/mekenthalpy/augments/<增幅>.json` | `machine_types` 为非空方块实体类型 ID 列表，`required_component` 为前置物品 ID，`max_per_machine` 为 1–8 的整数，`energy_usage_multiplier` 为 0.01–1 |

规则文件映射至同命名空间和相对文件名的已注册物品。资源层按正常数据包优先级覆盖。同一个物品拥有两类规则，或有任一规则解析错误时，整次重载失败并保留先前有效的规则。

## 装卸与存档

- 安装成功从提交的物品栈扣除 1 件，校验失败不扣除。槽位使用 0 起始索引。方块实体附件保存原有物品及其数据组件，读出和卸载会返回独立的物品栈。
- 槽位减少、移除规则或卸下整体组件时，受影响的增幅停用并留在原位置，仍可卸下。减槽后如果存在超出范围的增幅，先取出这些增幅才能继续安装。
- 规则重载后，下次获取属性时按当前机器与安装状态重算。能耗向上取整，正能耗至少为 1。容量向下取整并限制在 `long` 上限。

## 验收

使用 NeoForge 21.1.267、Mekanism 10.7.19，在不带 Thermal 的隔离 GameTest 服务端运行。测试通过覆盖包临时将规则指向木桶，独立验证 Phase 2 核心接口。

| 验证项 | 实际检查 |
| --- | --- |
| 安装和卸载 | 错误机型、缺前置、槽位越界、占用和副本上限，成功安装扣 1 件，卸载和重复卸载的归还次数 |
| 区块存档读回 | 调用服务端区块保存并刷新存储，读回区域中的区块 NBT，创建新的方块实体并核对组件、增幅原槽位、自定义名称和计算属性 |
| 合法重载 | 修改数据包的槽位与两种倍率。检查被停用的增幅仍可取出，移动到有效槽后能耗按新规则计算 |
| 非法重载及移除规则 | 非法倍率使重载失败，上一份规则继续生效。随后过滤默认增幅规则，检查已安装物品仍可回收 |
| 数值边界 | 正能耗最小为 1，零能耗保持为零，扩大容量时不会溢出 |

运行命令为 `gradlew.bat runPhase2GameTestServer`。IDEA 导入 Gradle 项目后可以使用 `Phase 2 Game Tests` 运行配置。本地日志在 `run/phase2-tests/logs/latest.log`。本轮验证覆盖服务端核心与区块读回，整服重启、玩家交互以及原生机器实际加工将在后续阶段验收。
