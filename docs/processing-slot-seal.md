# 槽位封片

槽位封片用铁板和铁粒合成。手动放入一个空的 MKE 加工输入槽，物品管道便绕过该槽。取回原封片即可恢复进料。兼容离心、粉碎、压制、结晶和酿造的物品输入，以及流体转置、有机灌注、岩石熔融和助熔回收的材料槽。界面沿用现有物品槽。 [Thermal Expansion 发行构件](https://www.curseforge.com/minecraft/mc-mods/thermal-expansion/files/5372749) · [CoFH 版本记录](https://github.com/CoFH/Version/blob/main/thermal/changelog.md)

封片随实际输入库存保存及迁移。封片不会覆盖已放入的原料，不参与配方，也无法通过物品管道安装或拔出。没有专门的配方数据格式。整合包可替换 `mekenthalpy:slot_seal` 的合成配方。

流体转置和有机灌注的自动供液避开被封住的产线，原液保留。整桶酿造可以在该列瓶装输入槽放封片，暂停该列。已经付费的批次仍预留其试剂、流体和出料空间，拔掉封片后按剩余进度结算。

原生 MEK 九类可工厂化单机和对应的四档工厂支持封片。自动平摊只对开放产线分料。组合机的辅助物品输入也支持封片。原有方块库存和安装器处理封片的保存及迁移。 [Mekanism 10.7.19.85](https://github.com/mekanism/Mekanism/releases/tag/v1.21.1-10.7.19.85)

## 验收

- `alpha.85` 构建成功，287 项必需 GameTest 通过。通过真实服务端物品栏点击验证装卸和禁止置换已有原料。封片经过基础、高级、精英和终极安装器并从区块读回，随后两列合计结算 6,000 J 和 250 mB 水。
- 流体转置工厂用未封的一列接收 1,000 mB，两列封闭时原有 333 mB 继续保留。重新开启后补入 667 mB 完成下一批。整桶酿造确认一列暂停时其余两列各结算 1,000 mB，恢复后才结算原来保留的第三批。
- 独立服务端实测 MEK 物流运输机给唯一未封的一列送入压实泥巴，结算 3,000 J。三列都封闭时，后续原料留在上游箱中。重启读回三枚封片和未送出的原料，开放一格后物流自动恢复，最终两批共生成两份泥土、两份小麦和 250 mB 水。
- 本地记录见 `run/chemical-capacity-qa/gametest-alpha85-rerun.log`、`run/chemical-capacity-qa/server-alpha85-slot-seal.log`、`run/chemical-capacity-qa/server-alpha85-slot-seal-reload.log` 和 `run/chemical-capacity-qa/server-alpha85-slot-seal-reopened.log`。

## 原生工厂复验

- `alpha.87` 构建成功，292 项必需 GameTest 通过。逐项核对九类原生单机和 36 种工厂的加工输入。实际容器点击放入两枚不同命名的封片，从单机到终极工厂经过全部安装器。启用原生自动平摊时七个开放输入各收到一份原料，七批用电分别结算。移除一枚后，原产线独自完成第八批。
- 打包独立服用 MEK 物流运输机供料。基础熔炼工厂只在两个开放列各产一枚铁锭，全封后新增的粗铁留在上游箱里。由 `alpha.87` 重启至 `alpha.88` 读回原位封片，开放第一列后补产一枚铁锭并正好用完预存的 10,000 J。记录见 `run/chemical-capacity-qa/gametest-alpha87-native.log`、`server-alpha87-native-seal.log` 和 `server-alpha88-native-and-throttle.log`。
