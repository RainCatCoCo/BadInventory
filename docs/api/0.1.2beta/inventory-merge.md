# 库存合并 API 使用说明

适用于 Bad Inventory `0.1.2beta`。

公共 API 包：`dev.raincatcoco.badinventory.api`（common 模块）。注册表是进程内静态的；模组加载时注册，卸载/重载时关闭返回的 `Registration`。

## 两种模式

| 模式 | 接口 | 适用对象 | 需要实现 |
|---|---|---|---|
| 本地 LOCAL | `LocalInventorySource` | 物品仍存在于某个真实容器/背包中（精妙背包模型） | 基础契约 + `borrowable` / `flush` / `swapBorrowed`（后三者有默认实现，按需覆盖） |
| 远程 REMOTE | `RemoteInventorySource` | 只有库存视图，真正取用要另外结算/扣费（ME 网络模型） | 基础契约 + `remoteHand` / `settleHand`（均有默认空实现，按需覆盖） |

基础契约 `InventoryMergeSource`：

```java
default String id() { return getClass().getName(); } // 稳定 id，配置键；同类型内唯一
InventoryMergeMode mode();                   // LocalInventorySource=LOCAL / RemoteInventorySource=REMOTE
boolean applies(Inventory inventory);        // 当前是否适用，需便宜、可缓存
List<ItemStack> stacks(Inventory inventory); // 计入合并数量的库存视图，只读
default void forgetPlayer(Player player) {}  // 登出清理
default boolean applies(Inventory inventory, InventoryMergeTarget target) { return false; }
default List<ItemStack> stacks(Inventory inventory, InventoryMergeTarget target) { return List.of(); }
```

带 `InventoryMergeTarget` 的两个重载是**指定来源目标**的扩展点；默认不支持目标，不会回退到
无目标的整源结果。写法见下文“来源目标与定向操作”。

本地源额外方法：

```java
default List<ItemStack> borrowable(Inventory inventory) { return stacks(inventory); }
default List<ItemStack> borrowable(Inventory inventory, InventoryMergeTarget target) { return stacks(inventory, target); }
default void flush(Inventory inventory) {} // 把活栈的原位消耗/耐久写回存储
default void flush(Inventory inventory, InventoryMergeTarget target) {}
default boolean swapBorrowed(Inventory inventory, ItemStack borrowed, ItemStack replacement) { return false; }
default boolean swapBorrowed(Inventory inventory, InventoryMergeTarget target, ItemStack borrowed, ItemStack replacement) { return false; }
```

远程源额外方法：

```java
default ItemStack remoteHand(Player player, ItemStack reference) { return ItemStack.EMPTY; }
default ItemStack remoteHand(Player player, ItemStack reference, InventoryMergeTarget target) { return ItemStack.EMPTY; }
default void settleHand(Player player, ItemStack reference) {}
default void settleHand(Player player, ItemStack reference, InventoryMergeTarget target) {}
```

`remoteHand` 返回的令牌必须是存储自己持有、可原位消耗的对象；`settleHand` 每 server tick 调用，负责确认消耗、抽取/扣费并补发。只选不用不扣费（具体规则由实现负责，可参考 `MeStorage`/`RemoteHand`）。

## 注册与注销

```java
public final class MyAddon {
    private static InventoryMergeApi.Registration handle;

    static void init() {
        // 非内置来源只能使用 priority >= 1；默认不传就是 1。
        handle = InventoryMergeApi.registerLocal(new MyLocalBackpackSource(), 1);
        // 或 InventoryMergeApi.registerRemote(new MyRemoteTerminalSource(), 2);
        // 或 InventoryMergeApi.register(source, priority) 由 source.mode() 决定
    }

    static void shutdown() {
        if (handle != null) {
            handle.close(); // 幂等；isActive() 可查询是否仍生效
            handle = null;
        }
    }
}
```

`id()` 默认是实现的类名，建议覆盖为稳定的带命名空间字符串（例如 `mymod:backpack`）。同一个源实例不能重复注册，同一模式内相同 id 也不能重复。`InventoryMergeApi.unregister(source)` 可按对象身份移除。`Registration` 提供 `mode()`、`source()`、`id()`、`priority()`（玩家覆盖后当前生效的优先级）、`defaultPriority()`（注册时传入的 API 默认优先级，玩家覆盖永远不会修改它）、`isActive()` 与 `close()`。

## 层级与优先级（0.1.2beta 变更）

0.1.2beta 起有三个可配置的**层级**（tier）：`vanilla`（原版 36 格物品栏）、`local`（本地来源）、`remote`（远程来源）。默认优先级 `vanilla=0`、`local=1`、`remote=2`，数值越小越先；同值时按固定原顺序 `vanilla > local > remote`。玩家可以把远程层级排到物品栏之前，也可以把本地层级排在物品栏之前。

- 借用解析（`BorrowService`）按**当前玩家层级顺序**进行：层级内先比较来源的生效优先级，再按注册顺序；原版物品栏作为 `vanilla` 层级的候选（同一层级里仍取匹配的最少堆叠）。远程源通过 `remoteHand` 发令牌，`settleHand` 在服务端结算；本地源使用 `borrowable` 活栈。
- `InventoryMergeApi.sources()`、`stacks(Inventory)` 与 `queryItem(ItemStack)` 按**层级优先顺序**返回；`localSources()/localStacks()` 和 `remoteSources()/remoteStacks()` 只包含各自模式的来源，仍按该模式内的生效优先级排列。`borrowable(inventory)` 只返回本地来源（物品栏由借用解析单独处理）。
- 同一模式内，来源的 `priority` 越小越高，同值按注册顺序。`InventoryMergeApi.sourcePriorities()` 返回 `SourcePriorityInfo` 列表（`mode()`、`id()`、`defaultPriority()`、`priority()`、`source()`；先是全部本地来源，再是全部远程来源，各自按生效优先级/注册顺序排列），用于设置界面与诊断。
- **API 默认优先级**是注册时传入的值，之后不变：注册 `registerLocal/registerRemote/register` 不传 `priority` 时，内置保留 id 用 0，其他来源用 1；非内置来源显式传 ≤0 会抛 `IllegalArgumentException`，给两个保留 id 传非 0 默认优先级同样会被拒绝。**玩家覆盖**（`badinventory-merge.json`）优先于 API 默认，但不能修改 `Registration.defaultPriority()`；`Registration.priority()` 返回覆盖后的生效值。
- **玩家覆盖**可改任意已注册来源（包括内置）的优先级；要恢复 API 默认，清除对应覆盖即可（`InventoryMergeConfig.clearSourcePriority` 或整个 `resetPlayerPriorities`）。`InventoryMergeApi.reloadConfig()` 重读配置并立即重新排序/生效。
- **精妙背包**：保留 id `sophisticatedbackpacks`（常量 `InventoryMergeApi.BUILTIN_SOPHISTICATED_BACKPACKS_ID`），API 默认优先级 **0**。
- **ME 网络**：保留 id `me`（常量 `InventoryMergeApi.BUILTIN_ME_ID`），API 默认优先级 **0**。
- **其他来源**：API 默认优先级只能使用 **1、2、3…**。`Registration.priority()` 与 `InventoryMergeApi.sourcePriorities()` 反映玩家当前覆盖后的值。

公开的 **`InventoryMergeConfig`**（`dev.raincatcoco.badinventory.api`）管理玩家覆盖与层级：常量 `FILE_NAME`、`TIER_VANILLA/TIER_LOCAL/TIER_REMOTE`、`TIERS`、`DEFAULT_VANILLA_TIER/DEFAULT_LOCAL_TIER/DEFAULT_REMOTE_TIER`；方法 `path()`、`load()`、`save()`、`configured(mode,id)`、`sourceOverrides()`、`overridesJson()`、`applyOverridesJson(json)`、`tierPriority(tier)`、`tierBefore(first,second)`、`tierPriorities()`、`setTierPriority(tier,priority)`、`setSourcePriority(mode,id,priority)`、`clearSourcePriority(mode,id)`、`resetPlayerPriorities()`、`configuredCount(mode)`。`tierPriority` 对未知 tier 返回 `Integer.MAX_VALUE`，`setTierPriority` 只接受三个已知层级。

### 配置文件

路径：`<config dir>/badinventory-merge.json`（通常为 `.minecraft/config/badinventory-merge.json` 或开发运行目录下的 `config/badinventory-merge.json`）。

```json
{
  "local": {
    "mymod:backpack": 2
  },
  "remote": {
    "me": 0
  },
  "tiers": {
    "vanilla": 1,
    "local": 2,
    "remote": 0
  }
}
```

- `local`/`remote` 保存**玩家覆盖**：键是 `InventoryMergeSource.id()`，值是该模式内玩家指定的优先级；缺省使用 API 默认值。文件只保存覆盖，不会改写注册 API 传入的默认值。
- `tiers` 保存 `vanilla`/`local`/`remote` 三个玩家层级优先级（默认 0/1/2）。例如上面把 `remote` 设为 0、`vanilla` 设为 1，会让远程令牌先于物品栏被选中；客户端解析使用同一层级顺序，并在隐藏的高优先级源可能供物时返回绑定身份副本，避免服务端扣远程源而客户端仍读物品栏堆叠。
- 启动时自动加载。手工编辑后可在下一次启动生效，或调用 `InventoryMergeApi.reloadConfig()` 热应用（不改变已注册来源集合，只重读配置并重新排序）。旧版只有 `local`/`remote` 的配置仍可读：缺失的 `tiers` 使用 0/1/2 默认值；旧配置中的内置项 0 等不再被强制改写为固定值，而是按玩家覆盖生效。
- 设置界面通过客户端→服务端载荷同步玩家覆盖与层级（服务端校验后保存并重载）；未注册来源的旧条目仍保留在文件中。

## 查询与借用

`InventoryMergeApi` 上的静态方法：

- 视图：`applies(inv)`、`sources()`、`localSources()`、`remoteSources()`、`stacks(inv)`、`localStacks(inv)`、`remoteStacks(inv)`、`borrowable(inv)`。
- 本地维护：`flushLocal(inv)`、`swapBorrowed(inv, borrowed, replacement)`。
- 远程手牌：`remoteHand(player, reference)`（第一个非空令牌）、`settleHand(player, reference)`（发给所有远程源）、`forgetPlayer(player)`（发给所有源）。
- 物品数据查询：`queryItem(ItemStack)` 按合并顺序返回所有把该栈识别为本来源媒介的
  `InventoryMergeItemData` 列表；`isQualifyingItem(ItemStack)` 是“任一结果已满足全部物品侧
  条件”的便捷判断。`InventoryMergeItemData` 含 `sourceId()`、`mode()`、`qualified()` 与不可变
  `requirements()` 映射（可用 `requirement(name)` 读取单项）。内置键：
  `InventoryMergeItemData.RESTOCK_UPGRADE`、`DEPOSIT_UPGRADE`（精妙背包取货/卸货）、
  `IMPORT_CARD`、`EXPORT_CARD`（ME 终端进口/出口卡）。该查询只读物品栈，不需要玩家或世界，
  不判断当前是否能作为来源参与合并（那仍由 `applies` 负责）。自定义来源可实现
  `InventoryMergeSource.inspectItem(ItemStack)` 加入自己的媒介物品数据；默认返回 empty。
- 指定目标：`applies(inv, target)`、`localStacks(inv, target)`、`remoteStacks(inv, target)`、
  `stacks(inv, target)`、`borrowable(inv, target)`、`flushLocal(inv, target)`、
  `swapBorrowed(inv, target, borrowed, replacement)`、`remoteHand(player, reference, target)`、
  `settleHand(player, reference, target)`。不传目标的重载仍是全部适用来源/全部目标的合并。

解析库存的顺序由玩家当前**层级**决定（默认 `vanilla → local → remote`，可在配置中重排）：在每个层级内按生效 `priority` 升序、同值按注册顺序，本地源第一个能借出的匹配活栈或远程源第一个非空令牌胜出。原版物品栏是 `vanilla` 层级的候选。`stacks` 仅用于数量与显示；`borrowable` 永远只来自本地源。`sources()/stacks()/queryItem()` 按层级顺序快照；`localSources()/remoteSources()/localStacks()/remoteStacks()/borrowable()` 按模式内优先级顺序快照。设定为隐藏高层的本地/远程源先于可见物品栏时，客户端只拿绑定身份副本（`reference.copyWithCount(1)`）供显示/使用预测，实际扣除仍由服务端按同一层级规则结算。

例如物品数据查询：

```java
List<InventoryMergeItemData> data = InventoryMergeApi.queryItem(stack);
for (InventoryMergeItemData item : data) {
    // item.sourceId() = "sophisticatedbackpacks" 或 "me" 或第三方 id
    // item.mode() = LOCAL / REMOTE
    if (item.requirement(InventoryMergeItemData.RESTOCK_UPGRADE)) { ... }
}
boolean itemSideReady = InventoryMergeApi.isQualifyingItem(stack);
```

`queryItem` 对精妙背包返回 `restock_upgrade`、`deposit_upgrade` 两项（拾取 Pickup 不算取货），
对无线终端返回 `import_card`、`export_card` 两项；`qualified` 为所有物品侧需求均满足。
终端没连线、没电或超出无线范围时物品仍可 `qualified=true`，`applies` 才会检查这些运行期
条件；背包的穿戴/背包源可用性也仍由 `applies` 决定。

## 来源目标与定向操作

`InventoryMergeItemData.target()` 是该媒介物品携带的**来源目标**（`Optional<InventoryMergeTarget>`）。
`InventoryMergeTarget` 由某个来源实例签发，公开：

- `sourceId()`、`mode()`：签发来源的稳定 id 和模式；
- `source()`：签发它的确切来源实例；
- `parameter()`：不透明的源内参数，只有签发来源解释它；
- `equals/hashCode`：同一来源实例且参数相等才是同一目标；换一个相同来源类的实例不算。

目标只在物品能读出一个地址时存在。内置参数：

- **精妙背包**：`parameter()` 是背包内容 UUID（`BackpackWrapper#getContentsUuid`）。它标识那一个
  背包实例的存储内容；目标视图包含该根部背包的格子以及它下面递归展开的嵌套背包内容，不包含
  其它携带/穿戴背包。只有这个 UUID 是当前携带或穿戴的合格（取货+卸货）根部来源时才
  `applies=true`。同一个背包被当成嵌套项并入另一个根部目标时，内容归那个根目标；要单独选中它，
  需要它能作为根部来源出现。
- **ME 无线终端**有两种目标参数。普通无线终端的 `parameter()` 是终端保存的链接位置
  `GlobalPos`（AE2 `WirelessTerminalItem#getLinkedPosition`，AE2WTLib 同样按方法形状读取）；
  它不是 AE2 的实时 `IGrid`/网络 UUID：查询只读物品栈，执行时才由这个位置的链接解析活网格。
  同一链接位置的终端选择同一个目标；**连向不同接入点、但实际属于同一个 ME 网络的两个终端会
  有不同目标**，分别都能指向那个网络。终端的链接位置被改掉后，旧目标不再匹配它。没有保存链接
  位置（从未连线）的终端没有目标；已保存链接位置、即使当前无网格/没电/超范围，也可有 target
  但 `applies` 不通过。若终端同时装有 AE2WTLib `quantum_bridge_card` 和有效的
  `ae2wtlib:singularity` 奇点组件，则改用另一个不透明的量子频率目标（奇点的
  `AEComponents.ENTANGLED_SINGULARITY_ID`）：此时**不需要无线链接位置**，见下节。

目标不是永久身份：它只属于签发时的来源实例，不序列化、不跨重连，也不自动随媒介物品同步。
来源注销或卸载重注册后，旧目标在 API 上返回 `false`/空列表/不执行；重连或替换媒介后应重新
`queryItem`。目标存在也不代表现在可用；每次定向调用仍检查卡片/升级、终端在物品栏/背包/Curios
中的存在、联网/电量/范围、背包是否实际成为合格来源等运行期条件。选中 ME 目标只限制候选终端
的链接参数或量子频率，不能绕过 AE2 的网格、电量、权限检查；同一目标有多个合格终端时仍按原扫描顺序选
第一个。

定向操作只作用于那一个目标，不会回退到无目标的整源钩子；ME 还按“玩家 + 目标”分开保存视图缓存
和 `RemoteHand` 令牌状态。ME 的 `remoteHand(player, reference, target)` 只从目标网络发令牌，
`settleHand(player, reference, target)` 只结算该目标；`settleHand(player, reference)` 仍会结算
该玩家所有自动与定向令牌欠账。第三方带目标的远程来源也应让无目标 `settleHand` 结清自己的全部
目标令牌（或要求调用方逐个定向结算）。

两个内置来源自身也由目标模型实现，不额外维护一套平行的聚合逻辑：

- **精妙背包**只有一个有序目标列表；无目标 `applies/stacks/flush/swapBorrowed` 是这个列表的
  `any`、顺序拼接或逐目标执行。目标资格复用 `inspectItem` 的同一判定，目标视图包含该根部及
  嵌套内容；`localStacks` 因此正好等于所有目标视图按序拼接的同一批活栈对象。
- **ME** 的自动路径选“扫描到的第一个可达终端”，但会先把它解析成具体链接目标，再和显式
  目标走同一套 `view(player,target)` / `remoteHandFor(...,target)` 缓存和令牌实现；没有
  `target == null` 的独立视图/令牌状态。因此自动发出的令牌也钉在发令牌时的目标上：若该目标
  之后不可达，已消费的欠账保留到它恢复，**不会改从另一个终端/网络扣电**。要使用另一目标需
  显式传 target，或在旧令牌不再欠账后重新调用无目标 `remoteHand`。无目标 `settleHand` 会
  结清该玩家的全部自动/定向目标欠账。
- 合格但无法成为目标的媒介（读不出 contents UUID 的异常背包、既无保存链接位置也无有效量子
  奇点的异常终端）不进入内置来源；正常已初始化/已链接或量子绑定的媒介均不受影响。

### ME 无线范围与写回

ME 的无线范围检查以**终端绑定的那个访问点方块**为准，不会从整张网络找任意近的启用访问点：

- 在该 `GlobalPos` 的已加载方块实体上取 `IWirelessAccessPoint`，要求启用，并读取它当前的
  `getRange()`（不是固定 16）。有限正数只允许同维度，按玩家实际坐标到方块整数坐标的三轴平方
  距离做严格 `< range²` 判断。
- `getRange()` 为正无穷时视为无限范围：距离不再限制，**也允许跨维度**。零、NaN、负无穷不
  生效。连接仍在双卡、权限、电量等原检查之下；量子桥卡仍可独立跨维度接入。
- 范围每次扫描读取；视图/自动目标最多有 250 ms 缓存。主物品栏/Curios 中的终端在副本上扣电，
  再经原槽 writer 写回（主物品栏 `setItem`、Curios `setStackInSlot`），不原地修改容器持有的
  活栈。背包内容走 live stack + `flushLocal` 的原位回写路径。

### AEInfinityBooster 与 AE2WTLib 适配

- **AEInfinityBooster 通过增幅卡扩展范围，不修改 `getRange()`。** 绑定访问点（仍须启用）增幅槽 0 里是
  `aeinfinitybooster:infinity_card`（无限范围增幅器）时，同维度内无视距离；是
  `aeinfinitybooster:dimension_card`（维度卡）时，同维度与跨维度都无视距离。没有这两种卡才
  继续用 `getRange()` 的有限/正无穷规则；同网其它访问点的卡不替绑定方块放行。卡按注册物品 id
  识别，AEInfinityBooster 是可选运行时依赖。直接 `getRange()` 返回正无穷（例如大量无线增幅器
  溢出）时同样按无限范围/跨维度规则处理。
- **量子桥卡从奇点绑定查找网络。** 查询看到量子桥卡 + 终端 `ae2wtlib:singularity` 组件中的
  量子缠绕态奇点频率时，item-side `target()` 是这个频率的不透明内部目标。执行时在
  `Locatables.quantumNetworkBridges()` 以该频率的正负两支找配对量子桥：取其可操作 `IGridNode`
  的 `IGrid`，要求网络供电；终端仍有直接无线链接时，量子桥网格必须与该链接网格相同，否则不走
  量子路径。成功即直接使用量子桥网格库存，不要求无线访问点，也不受其距离/维度限制；失败时可
  回退可用的普通无线。更换奇点频率后旧目标不匹配。无线-only 终端的 `parameter` 仍是
  `GlobalPos`；调用方只需把 `target()` 原样传回 API，不依赖内部类型。

例如，先用物品数据查出终端/背包的 target，再指定它取用：

```java
InventoryMergeTarget target = InventoryMergeApi.queryItem(stack).stream()
        .filter(InventoryMergeItemData::qualified)
        .flatMap(data -> data.target().stream())
        .findFirst()
        .orElseThrow();

List<ItemStack> stock = InventoryMergeApi.stacks(inventory, target); // 只这个目标
ItemStack token = InventoryMergeApi.remoteHand(player, reference, target); // ME：只这个网络
InventoryMergeApi.settleHand(player, reference, target);                 // 结算该目标令牌
// 本地背包目标可用 InventoryMergeApi.borrowable(inventory, target)、
// flushLocal(inventory, target) 与 swapBorrowed(inventory, target, borrowed, replacement)。
```

自定义来源要支持目标：让 `inspectItem` 返回
`new InventoryMergeItemData(id(), mode(), qualified, requirements, Optional.of(new InventoryMergeTarget(this, parameter)))`，
并在自己的来源类中覆盖对应的带 target 重载（基础 `applies/stacks`、本地 `borrowable/flush/swapBorrowed`、
远程 `remoteHand/settleHand`）。只提供 target 不覆盖这些方法时，定向操作按默认实现视为不支持
（不是退回整源）。现有不带 target 的第三方实现完全兼容。

## 内置实现

- `integration.backpack.BackpackStorage`：`LocalInventorySource`，id 为 `sophisticatedbackpacks`、API 默认优先级 0，`BackpackIntegration` 在 NeoForge 初始化时注册。`inspectItem` 用 Sophisticated 的 `BackpackWrapper`/`UpgradeHandler.getWrappersThatImplement` 返回取货/卸货升级需求，并返回以内容 UUID 为目标；缓存就是有序 `TargetView` 列表，无目标视图由这些目标视图按序拼接，资格/刷新也复用同一 `inspectItem` 判定，不保留另一份聚合缓存。
- `integration.me.MeStorage`：`RemoteInventorySource`，id 为 `me`、API 默认优先级 0，`MeIntegration` 在检测到 AE2 + 输入/输出卡附属后注册。它在扫描背包里的终端时使用 `InventoryMergeApi.localStacks`，在扣电后使用 `flushLocal`。`inspectItem` 用 `MeTerminals.looksLikeTerminal`/`hasCard` 返回终端的两张卡需求，并返回以 `getLinkedPosition` 的 `GlobalPos` 为目标。按目标扫描用 `MeTerminals.scan(..., target)` 先按保存的链接位置过滤候选，再走同一套双卡与联网/电量/范围/量子桥检查；无目标路径先把第一个可达终端解析成具体目标，再复用同一目标视图/令牌实现（缓存和 `RemoteHand` 都以“玩家 + 非空目标”为键，没有空目标状态）。若运行环境装有 Curios（可选依赖），`MeIntegration` 还会用 `CuriosSlotQuery` 读取已装备饰品栏里的非空栈并交给同一 `MeTerminals` 终端扫描；位置诊断格式为 `curios[<slotType>/<index>]`。这只用于寻找无线终端，不把饰品物品并入 `stacks`/`borrowable` 或增加可借物品。
- Fabric 端不加载第三方集成，API 注册表为空；第三方模组可自行实现并注册。
