# 轮盘 API 与资源包样式

适用于 Bad Inventory `0.1.2beta`。轮盘 API 位于
`dev.raincatcoco.badinventory.api.radial`，只用于客户端。资源包样式位于
`assets/badinventory/gui/radial.json`。

## 注册轮盘组与轮盘

**先注册轮盘组，再在组里注册轮盘。** 组决定上下翻页的顺序，组内轮盘决定左右翻页的顺序；
两者都保持注册先后。一个组可以注册多个轮盘，一个轮盘可以混用不同操作类型的选项。

```java
import dev.raincatcoco.badinventory.api.radial.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

ResourceLocation groupId = ResourceLocation.fromNamespaceAndPath("mymod", "tools");
RadialGroup group = RadialApi.registerGroup(groupId, Component.literal("工具轮盘"));

// 每个轮盘都必须关联一个已注册的绑定界面类型。功能类界面由模组自己实现。
ResourceLocation bindingId = ResourceLocation.fromNamespaceAndPath("mymod", "function_binding");
RadialBindingType functionBinding = RadialApi.registerBindingType(new RadialBindingType() {
    @Override public ResourceLocation id() { return bindingId; }
    @Override public RadialBindingKind kind() { return RadialBindingKind.FUNCTION; }
    @Override public void open(RadialBindingContext context) {
        context.minecraft().setScreen(new MyFunctionBindingScreen(context));
    }
});

// 每个轮盘还必须登记选中执行方法；这里由模组自行实现、声明并注册一个外部方法。
ResourceLocation selectionId = ResourceLocation.fromNamespaceAndPath("mymod", "selection");
RadialSelectionType externalSelection = RadialApi.registerSelectionType(new RadialSelectionType() {
    @Override public ResourceLocation id() { return selectionId; }
    @Override public RadialSelectionKind kind() { return RadialSelectionKind.EXTERNAL; }
    @Override public void execute(RadialSelectionContext context) {
        /* 使用 context.radial()/optionIndex()/option()/owner()/minecraft() 执行本模组逻辑 */
    }
});

Radial radial = group.registerRadial(
        ResourceLocation.fromNamespaceAndPath("mymod", "primary_tools"),
        Component.literal("常用工具"),
        List.of(
                RadialOption.itemSlot(
                        () -> new ItemStack(Items.DIAMOND_PICKAXE),
                        () -> Component.literal("钻石镐"),
                        context -> { /* context.interaction(), optionIndex() ... */ }),
                RadialOption.keyMapping(minecraft.options.keyInventory),
                RadialOption.custom(
                        () -> Component.literal("我自己的一格"),
                        (graphics, slotSize, highlighted, partialTick) -> { /* 画在槽位中心周围 */ },
                        context -> { /* 自定义动作 */ }
                )
        ),
        functionBinding, externalSelection);
```

也可以调用 `RadialApi.registerRadial(groupId, radialId, title, options, bindingType,
selectionType)`，但该组必须已经通过 `RadialApi.registerGroup` 注册。注册轮盘前还要先调用
`RadialApi.registerBindingType(type)` 和 `RadialApi.registerSelectionType(type)`。
`RadialBindingKind` 为 `ITEM`、`KEY_MAPPING` 或 `FUNCTION`；`RadialSelectionKind` 为
`ITEM`、`KEY_MAPPING` 或 `EXTERNAL`。`RadialApi.bindingTypes()` / `bindingType(id)` 和
`RadialApi.selectionTypes()` / `selectionType(id)` 可以查询登记表；同一个类型实例可被多个轮盘
共用。缺少组、绑定类型或选中执行方法未注册/ID 重复、组 ID 重复、同组轮盘 ID 重复、选项数
为 0 或超过 `RadialApi.MAX_OPTIONS`（12）都会抛异常。带呈现模式的重载是
`registerRadial(..., bindingType, selectionType, presentation)`。

注册重载还可带一个 `RadialPresentation`（整体呈现/显示方式）：`SLOT`（默认，原物品槽位样式）、
`SECTOR`（无槽位文本样式）或 `GRAPHIC`（与 `SECTOR` 相同的文本式布局，但用图片显示图形选项）。
三种形式例如
`group.registerRadial(id, title, options, bindingType, selectionType,
RadialPresentation.SECTOR)` 与
`RadialApi.registerRadial(groupId, id, title, options, bindingType, selectionType, presentation)`；
不带 presentation 的重载等价 `SLOT`。`Radial.presentation()` 可取回当前模式。

**玩家可编辑开关。** 每个注册重载都有带末尾 `boolean editable` 的版本（先 `RadialPresentation`，
再 `boolean editable`；也可省略 presentation 直接传 `boolean editable`，此时用 `SLOT`）。
不传时默认 `true`，即沿用原来的行为：玩家可以左键打开该轮盘的绑定界面并修改槽位。传
`false` 时玩家不能编辑该轮盘：左键槽位不会调用绑定界面类型，也不会改动选项；滚轮选栏/松开
快捷键应用等非编辑操作保持。`Radial.editable()` 可取回当前值。

**不可编辑的轮盘必须在注册时自行定义全部 12 个槽位。** `editable == false` 且选项数不为
`RadialApi.MAX_OPTIONS`（12）时 `registerRadial` 抛 `IllegalArgumentException`。每个槽位的
显示方式由 `RadialOption` 工厂决定（`itemSlot`/`keyMapping`/`text`/`textLines`/`graphic`/
`custom`，可混合），选中执行方式由轮盘注册的 `RadialSelectionType` 决定——同一个执行器可以
按 `RadialSelectionContext.optionIndex()`、`option().keyMapping()`、`option().itemStack()` 等单独分发，模组也可以自行实现并注册
新的 `EXTERNAL` 选中执行方式。例如：

```java
List<RadialOption> fixed = new ArrayList<>();
for (int i = 0; i < 12; i++) {
    int slot = i;
    fixed.add(RadialOption.graphic(myTexture, () -> Component.literal("技能 " + (slot + 1))));
}
Radial fixedGraphic = group.registerRadial(
        ResourceLocation.fromNamespaceAndPath("mymod", "fixed_skills"),
        Component.literal("固定技能轮盘"), fixed,
        myFunctionBinding, myExternalSelection,
        RadialPresentation.GRAPHIC, false); // 玩家不可编辑
```

`RadialApi.groups()` 返回注册顺序的不可变快照；`RadialApi.group(id)` 可查已注册组。
`RadialApi.unregisterGroup(id)` 可移除一个组。普通模组应在客户端初始化阶段完成注册；已经打开
的轮盘屏幕保留它打开时的组快照，新打开的屏幕才采用之后的注册变化。

## 选中执行方法：调取物品、映射按键、外部方法

轮盘选中并应用（松开轮盘快捷键）时调用该轮盘注册的 `selectionType()`，不调用
`RadialOption` 的普通 action。契约：

- `RadialSelectionType`：`id()`（登记表内唯一）、`kind()`、`execute(RadialSelectionContext)`。
- `RadialSelectionContext`：`minecraft()`、`owner()`（`RadialScreen`）、`radial()`、
  `optionIndex()` 和 `option()`（空扇区/越界为 null）。
- `RadialApi.registerSelectionType(type)` 登记；`selectionTypes()`/`selectionType(id)` 查询；
  重复 ID 抛异常，未登记实例不能传给 `registerRadial`。每个 `Radial` 的 `selectionType()`
  非空。`RadialScreen.executeSelection(index)` 是对应入口；`finishRelease` 用选中槽位调用它。

三种 `RadialSelectionKind`：

1. **`ITEM` —— 调取物品**：内置 `client.radial.selection.ItemSelectionType`（ID
   `badinventory:item`，`BuiltInRadials.itemSelectionType()`）。`execute` 调用
   `RadialScreen.selectItemSlot(optionIndex)`：发送既有 `SelectSlotPayload` 并做已有乐观选中，
   即原物品轮盘的“选这个侧边栏槽位/调取其中物品”的同一逻辑。
2. **`KEY_MAPPING` —— 映射按键**：内置
   `client.radial.selection.KeyMappingSelectionType`（ID `badinventory:key_mapping`，
   `BuiltInRadials.keyMappingSelectionType()`）。`execute` 读取
   `context.option().keyMapping()` 后调用 `RadialKeyMappings.activate`，直接激活该 mapping
   的 `clickCount` 与单 tick `isDown`，不按物理键、不影响同键 peer。
   选项由 `RadialOption.keyMapping(...)` 工厂创建时，`RadialOption.keyMapping()` getter 返回
   当前映射（未绑定或非 mapping 选项为 null）。
3. **`EXTERNAL` —— 外部方法**：由模组自行实现并声明、注册。实现 `RadialSelectionType`，给出
   唯一 `id`、`kind() = EXTERNAL`、`execute(context)` 的任意逻辑，先
   `RadialApi.registerSelectionType` 再传给轮盘的 `registerRadial`。上面的 Java 例子就是这种
   外部方法；也可以按 `context.optionIndex()`、`context.option().keyMapping()`、`context.option().itemStack()` 等做自己的分发。内置不提供替代
   外部逻辑的默认实现。

内置物品轮盘注册了 `ItemSelectionType`，内置映射轮盘注册了 `KeyMappingSelectionType`。
`RadialOption` 的 action 处理右键/中键等（左键由绑定界面类型处理），屏幕不把
`RadialOptionInteraction.SELECT` 传给 action；这个枚举值只保留为程序化兼容。默认
`RadialOption.keyMapping(...)` 的 action 为空，不自行执行或关闭轮盘。仅把
`RadialOption.keyMapping` 放进使用自定义 `EXTERNAL` 选择的轮盘不会自动调用
`RadialKeyMappings.activate`，需要在执行器里调用它，或把轮盘的 `selectionType` 设为
`KeyMappingSelectionType`。

内置轮盘也走同一个 API：组 `badinventory:side_hotbar` 有两个轮盘：
`badinventory:item_slots`（十二个由 `RadialOption.itemSlot` 产生的 `GRAPHIC` 物品图标选项，绑定类型 `ITEM`，选中执行 `ItemSelectionType`，保持 `SLOT` 呈现）与
`badinventory:key_mappings`（十二个由 `RadialOption.keyMapping` 产生的 `TEXT` 显示映射选项，
绑定类型 `KEY_MAPPING`，呈现 `SECTOR`，选中执行 `KeyMappingSelectionType`）。两个内置轮盘都保持
`editable() == true`，玩家仍可编辑各自的绑定。
`BuiltInRadials.register()` 是幂等的，加载器在客户端初始化时调用它，打开轮盘前也会兜底注册。

## 选项：显示方式与语义

`RadialOption.type()` 返回当前选项的**显示方式**（`RadialOptionType`）。按键映射显示与物品显示
分别由文字显示与图形显示实现：`RadialOption.keyMapping`
工厂产生 `TEXT` 选项，`RadialOption.itemSlot` 工厂产生 `GRAPHIC` 选项。枚举里的旧值
`KEY_MAPPING`、`ITEM_SLOT` 只为源码兼容保留（标记 `@Deprecated`），当前工厂不再产生它们；
需要判断语义请用 `keyMapping() != null` / `itemStack() != null` 或 `optionIndex()`，不要用
`type()` 判断“这是不是物品/映射”。

| 显示类型 | 工厂 | 显示效果 | 语义与操作 |
|---|---|---|---|
| `TEXT` | `RadialOption.text(Supplier<Component>)` / `text(text, action)`；多行 `textLines(Supplier<List<Component>>)` / `textLines(lines, action)` | `SLOT`：单行文字缩到格内；`SECTOR`/`GRAPHIC`：按 `labelLines()` 折行、末行省略、居中、选中 110% 缩放；中心（死区）使用按轮盘类型取的 `label()`（0.1.2beta 起，见下），不再显示 `labelLines()` 文本块或图形预览。文字完全由调用方提供 | 选中执行由轮盘的 `RadialSelectionType` 决定，默认 action 为空；右键/中键交给可选 action |
| `TEXT`（按键映射） | `RadialOption.keyMapping(KeyMapping)`；动态槽位用 `keyMapping(Supplier<KeyMapping>, Supplier<Component>)` 或带自定义动作的重载 | 与 `RadialOption.text` 使用同一条文字显示路径：`label()` 为功能名称，`labelLines()` 为按键组与功能两行（未绑定为空行+`unboundLabel`）；`SLOT` 把功能名称缩到格内，`SECTOR`/`GRAPHIC` 扇区折行/省略；中心始终显示映射功能名 `label()`（与呈现方式/选项显示类型无关） | `keyMapping()` 返回当前映射（未绑定或非映射选项为 null）；选中执行由轮盘的 `RadialSelectionType` 决定（内置 `KeyMappingSelectionType` 激活 `option.keyMapping()`）；其它输入交给可选 action。`LEFT_CLICK` 由框架用于打开绑定界面（不可编辑轮盘忽略左键） |
| `GRAPHIC`（PNG 图片） | `RadialOption.graphic(texture, label)` / `graphic(texture, label, action)`；`texture` 可为 `ResourceLocation` 或 `Supplier<ResourceLocation>`，另有无 action 的 2 参重载 | 图片代替文字：`SECTOR`/`GRAPHIC` 扇区与 `TEXT` 共用同一信息块位置、尺寸限制、选中 110% 缩放；`SLOT` 中居中缩放到格子内。纹理为完整 PNG 位置（含 `textures/...`）；`texture()` 返回当前纹理；`中心不再显示图片预览，改为按轮盘类型显示 `label()` 文本（图片缺失时扇区/槽位仍按既有回退规则） | 选中执行由轮盘的 `RadialSelectionType` 决定，默认 action 为空 |
| `GRAPHIC`（物品图标） | `RadialOption.itemSlot(icon, label, action)` | `type()` 为 `GRAPHIC`：每帧调用 `icon` 取 `ItemStack`；`SLOT` 中按原版 16×16 图标画在槽位中心，`SECTOR`/`GRAPHIC` 中把同一物品图标画在上面的图形信息块（同尺寸限制、110% 缩放）；中心只显示 `label()` 文本而不是图标预览。`itemStack()` 返回当前图标栈，`texture()` 为 null | 调用 `action`，由调用方决定如何操作物品/槽位；物品数量与锁定侧栏计数可经 `itemStack()` 取图标 |
| `OTHER` | `RadialOption.custom(label, renderer, action)` | 调用自定义 `RadialOptionRenderer`，以格子中心为坐标原点，已应用当前选中缩放 | 调用自定义 `action` |

**文字显示**（`TEXT`）同时承担原先按键映射的显示：`RadialOption.keyMapping(...)` 的选项在
`type()` 上是 `TEXT`，走与 `RadialOption.text(...)` 完全相同的折行/省略/居中（扇区）路径，
只是文字来自实时 `KeyMapping`（`labelLines()` 仍为 `[按键组, 功能]`，`keyMapping()` 仍返回
当前映射）。`RadialOption.text(...)` 的单个 `Component` 也使用同样的文字显示；
`textLines(...)` 直接提供多行语义行（`labelLines()` 返回这些行；`label()` 以 `" / "` 连接它们
供 `SLOT` 单行使用）。`RadialOption.texture()` 对这些选项返回 null。

**图形显示**（`GRAPHIC`）同时承担原先物品图标的显示，布局与文字显示一致：在 `SECTOR` 或
`GRAPHIC` 呈现下，扇区内图片/物品图标占一块与文本块同宽（并受同样最大行数高度限制）的正方形，
画在该槽的动画 pose 里，因此随选中一起 110% 缩放；中心死区不再绘制图片/物品图标预览，改为按轮盘绑定类型显示 `label()` 文本（见下）。`RadialOption.graphic(...)` 用 PNG 纹理：
`texture()` 返回当前纹理位置，`renderTexture(...)` 可把它完整映射到指定矩形；图片纹理需在
资源包/模组资源中真实存在，缺失时沿用原版缺失纹理生成，不会崩溃。`RadialOption.itemSlot(...)`
用物品栈图标：`itemStack()` 返回当前图标栈，`texture()` 为 null，物品图标同样按图形显示规则
绘制。`SLOT` 呈现下两者都居中绘制在槽位格内（物品用原版 16×16 图标）。

`RadialOption.itemStack()` 返回物品槽位（`GRAPHIC`）工厂当前提供的图标 `ItemStack`（其它类型为
null），供锁定侧栏等需要按图标计算数量的代码使用。`RadialOption.renderTexture(...)`、`texture()`
对非 `GRAPHIC` 或物品图标型 `GRAPHIC` 返回 false/null。

**按键映射（`TEXT` 显示）的直接激活语义**：映射轮盘的 `KeyMappingSelectionType` 激活选中选项的
`RadialOption.keyMapping()`，不调用 `KeyMapping.click(物理键)`。公开工具
`RadialKeyMappings.activate(KeyMapping)` 只修改这一个 mapping 对象：

- 把该 mapping 自己的 `clickCount` 加一，下一次原版 `handleKeybinds()` 中的
  `consumeClick()` 会消费它；
- 如果它当时没有被按住，还会把它短暂设为按住一个客户端 tick，让读取 `isDown()` 的映射也
  执行一次，并在该 tick 结束时恢复。玩家仍物理按着这个键时不强行清除；
- 不修改同键的其他 mapping，也不会用物理键盘注入或伪造一次全局按键。

绑定界面里选择哪个 mapping 就调用这个工具，因此它既能触发 `consumeClick()` 型模组功能，
也能触发只轮询 `isDown()` 的原版移动/使用等功能。需要持续按住的行为不在一次 `SELECT` 的契约内。
`RadialKeyMappings.endClientTick()` 在每个客户端 tick 结束时释放本 tick 的合成按住；
`RadialKeyMappings.releaseSyntheticHolds()` 可立即释放（客户端退出时使用）。一般接入只需调用
`activate`，这两个生命周期方法由内置客户端循环调用。

`label` 是 `Supplier<Component>`，是轮盘中心（死区）高亮选项的描述，会随状态变化（例如物品数量）实时刷新；`KEY_MAPPING` 轮盘的 `label()` 是映射功能名。
`RadialOption.labelLines()` 返回更完整的语义行：`keyMapping` 依次给
`getCategory()`（按键组）与 `getName()`（功能）两个可翻译组件，未绑定时是一个空行加
`[未绑定]`；`text`/`graphic` 给它们的文字（`textLines` 给传入的多行）；其它选项默认只有
`label()` 一行。`SECTOR`/`GRAPHIC` 的扇区格子显示由它实时生成；中心（死区）不再用它，而是按轮盘绑定类型取 `label()`（见下）。
`RadialOptionRenderer.render(GuiGraphics graphics, int slotSize, boolean highlighted, float partialTick)`
的 Pose 原点已经是格子中心，`highlighted` 表示它当前是否被选中。

激活时 `RadialOption` 收到 `RadialActionContext`：

- `minecraft()`、`screen()`、`radial()`、`optionIndex()`（从 0 开始，按顺时针排列，0 是 1 点钟方向）；
- `interaction()` 在轮盘屏幕运行时为 `RIGHT_CLICK`、`MIDDLE_CLICK`，或直接调用
  `RadialOption.activate` 时传入的 `LEFT_CLICK`。宿主屏幕不把 `SELECT` 或 `LEFT_CLICK`
  传给普通动作：松开快捷键执行 `RadialSelectionType.execute(RadialSelectionContext)`；
  `SELECT` 只保留为程序化兼容的枚举值。轮盘屏幕上鼠标左键命中选项时，
  可编辑轮盘会交给该轮盘注册的 `RadialBindingType.open(RadialBindingContext)`；不可编辑轮盘
  则直接忽略这次左键，两者都不把 `LEFT_CLICK` 传给选项的普通动作；
- `close()` 关闭当前轮盘屏幕。默认 `RadialOption.keyMapping` 动作为空；选中执行由轮盘
  注册的 `KeyMappingSelectionType`/外部执行器负责，`finishRelease` 在调用后关闭轮盘。

选项索引 0..11 固定对应 12 个扇区。注册少于 12 个选项时，其余扇区仍保留空槽位底图，但
不可命中、没有图标、编号或高亮选中框（`SECTOR` 没有槽位底图，因此空扇区只留轮盘环带）。
内置物品槽位选项的操作仍保留原语义：左键打开物品
绑定界面、右键清除该侧栏槽位、中键绑定主手物品、松开快捷键时选中该槽位。

## `SECTOR` 映射轮盘呈现

`badinventory:key_mappings`（以及任何显式选择 `RadialPresentation.SECTOR` 的轮盘）不使用物品
槽位贴图、槽位选中框或 `SLOT` 的单行缩字绘制；它的呈现是：

`RadialPresentation.GRAPHIC` 使用完全相同的文本式扇区布局（选中描边、编号、`labelLines()` 文本块、
死区、110% 选中缩放、翻页/层级），区别只在于 `GRAPHIC` 选项把扇区信息块的内容换成图片。
下面的 `SECTOR` 规则同样适用于
`GRAPHIC`；`TEXT` 选项在两者中都按文字块处理，`GRAPHIC` 选项在 `SECTOR` 中也按图片块处理。
中心死区在 `SECTOR` 与 `GRAPHIC` 中都显示同一套按轮盘类型决定的 `label()` 文本，不再绘制图片预览。

- **选中描边**：有 highlight 且 41° 选中环未显示（`ringAlphaNow <= 0.002`）时，在当前
  选项的 30° 扇形范围（`360°/12`，当前槽/环中心角度 ±15°）的内外圆弧及两条径向边上画
  1px 不透明白色 `#FFFFFFFF` 轮廓。该轮廓可标记记住的选中、滚轮选中或绑定目标。鼠标打开
  原选中环（`ringAlphaNow > 0.002`）时**不画**该轮廓，只保留原选中环及其资源包样式；环关闭
  后轮廓恢复。41° 选中环的扩展、动画与资源包样式保持这里描述的行为。
- **编号**：放在该扇区环带的内缘中点，位置是
  `cancelRadius() + font.lineHeight/2 + 2`，角度跟随该槽当前的动画角度；在该槽 110% 缩放
  pose 内绘制，因此随选中一起放大。
- **栏位信息**：每个槽绘制 `labelLines()` 的按键组行后接功能行。用正常字号（
  `font.lineHeight=9`）与 `Font.getSplitter().splitLines` 按可用宽度折行；扇区文本宽度为
  `max(24, floor(2π*radius/12*0.94))`，最大行数为
  `max(1, round(slotPx*2 / lineHeight))`（20px 槽时 4 行）。超过最大行数只保留先出现的行，
  最后一行再按宽度截断并以 `...` 收尾；没超过时不加省略号。文本块以槽位动画中心居中。
- **110% 字体**：文本在该槽位动画（`currentScale(i)`）pose 中绘制，选中时整体放大到
  110%；不额外缩小字号，只有换行/省略处理。
- **死区/中心信息（0.1.2beta 变更）**：highlight 存在时，中心内容只由轮盘的**绑定类型**（`RadialBindingKind`）决定，统一取 `option.label()`：`ITEM` 物品轮盘为其物品/槽位描述，`KEY_MAPPING` 映射轮盘为**映射功能名**，`FUNCTION` 函数轮盘为其函数标签；与轮盘的显示方式（`SLOT`/`SECTOR`/`GRAPHIC`）或选项显示类型（`TEXT`/`GRAPHIC`）无关。例如用 `GRAPHIC` 呈现的映射轮盘，中心仍显示映射功能名，不会显示 `[按键组, 功能]` 两行，也不会画图片预览。
  - `SECTOR`/`GRAPHIC` 呈现下：仍沿用中心样式，宽度 `max(28, floor(cancelRadius()*2.05))`、最大行数 `max(1, floor(cancelRadius()*1.5/lineHeight))`，按 `label()` 折行/末行省略，并以 `currentScale(highlight)` 居中缩放（选中时 110%）。
  - `SLOT` 呈现下：仍使用单行 `label()` 居中（原行为）。
  - `clearAllArmed` 时仍显示红色“再右键中心清空全部”；未高亮时显示“松开 <键> 应用”。`SECTOR` 的长操作提示在屏幕底部。

映射轮盘松开快捷键时经 `KeyMappingSelectionType.execute` 调用
`RadialKeyMappings.activate`：只加目标 mapping 的 `clickCount` 并对其短促
`isDown` 一个 tick，同键其它 mapping 不受影响。

## 锁定侧栏轮盘与直接执行

**整体呈现为 `SLOT`（物品）或 `GRAPHIC`（图形）的轮盘可以被锁定到侧边快捷栏。**
轮盘显示时把鼠标放在中心死区（距离 `< cancelRadius()`，不悬停任何槽位）按**鼠标中键**：
`RadialLock.toggle(radial)` 把该轮盘记为当前锁定的轮盘；退出轮盘后侧边快捷栏继续显示这个
轮盘的内容，而不是默认的 12 个物品绑定槽位。对已经锁定的轮盘再次在中心按中键会解除锁定；
锁定另一个可锁定轮盘会替换原来的锁定。`SECTOR`（纯文字/按键映射）轮盘忽略中心中键，不能锁定。
锁定状态是客户端本次连接的运行期状态：`ClientState.lockedRadial()` 可读，`setLockedRadial` /
`RadialLock.unlock()` 可改，加入/断开服务器时清零。锁定后重新打开轮盘会直接从该轮盘所在页开始。

锁定后侧栏的绘制规则（`RadialLock`，`SideBarHud` 每帧按 `ClientState.lockedRadial()` 选择）：

- 侧栏每个位置调用该锁定轮盘对应选项的 `RadialOption.render(...)` 绘制它自己的显示（物品图标、
  文字或图片），槽位号/启用时的 `F` 前缀照常显示；
- **只有整体呈现为 `SLOT` 且选中执行方式的 `kind()` 为 `ITEM`（调取物品）的锁定轮盘显示数量。**
  其它锁定轮盘——`GRAPHIC` 呈现的轮盘，以及 `SLOT` 但执行方式不是调取物品的轮盘——只显示图标，
  不画数量（`RadialLock.showsCounts` 为 false）。`SLOT+ITEM` 的数量用 `RadialOption.itemStack()`
  的当前图标栈在主背包/合并库存里计数（`BorrowService.count`）；内置物品轮盘的锁定仍走原有的
  绑定/同步数量路径；
- **直接执行侧栏。** 以上“不显示数量”的两类锁定侧栏同时是直接执行侧栏（`RadialLock.isDirectExecute`）：
  启用态（armed）且无界面时按 `F1`–`F12`，不再发送 `SelectSlotPayload` 去选中侧栏槽位，而是用该槽位
  索引直接调用锁定轮盘注册的选中执行方法：`selectionType().execute(new RadialSelectionContext(
  minecraft, minecraft.screen /* 普通游戏内为 null */, radial, slotIndex))`。执行上下文与轮盘内松开快捷键
  相同（`owner()` 是当时的 `Screen`，通常为 null；执行器应允许 owner 为 null）。内置
  `KeyMappingSelectionType` 会直接激活该槽 `option.keyMapping()`；内置 `ItemSelectionType` 在 owner
  不是 `RadialScreen` 时也回退到同一个 `SelectSlotPayload` 路径。空槽位的 F 键被吞掉、不执行。
  普通的 `SLOT+ITEM`（包括默认物品轮盘）锁定后仍是原来的“按 F 选中侧栏槽位”语义；
- **直接执行侧栏不保留选中。** 锁定直接执行侧栏时若侧栏已有选中槽位，立即发送
  `ClearSelectionPayload` 并做本地乐观取消（`ClientState.selectOptimistically(-1)`）；轮盘屏幕里的
  kept/wheel 选择也被清空，因此松开快捷键不会把之前的选中槽应用到新锁定轮盘。退出轮盘时
  `RadialScreen.onClose` 再次检查并取消仍存在的选中（`RadialLock.clearSideSelection`）。所以直接执行
  侧栏退出轮盘后 `ClientState.selected()` 为 -1，侧栏不画选中框。

`RadialPresentation.GRAPHIC` 同时是“整体显示方式为图形”的注册值：它沿用 `SECTOR` 的扇区布局与
编号/描边规则，`GRAPHIC` 选项的图片画在与文字相同的信息块中（见上），并且该轮盘可锁定到侧栏、
只显示图标、`F` 键直接执行。

## 内置映射轮盘与映射绑定界面

`badinventory:side_hotbar` 的第二个轮盘是 `badinventory:key_mappings`，有 12 个
`TEXT` 显示、带 `keyMapping()` 的映射槽位（呈现模式 `SECTOR`）；槽位不画物品图标或槽位外框，按上面的两行语义信息
显示按键组与功能（功能名称来自当前环境已注册的 `KeyMapping` 的实时翻译），空槽为
`[未绑定]`。选中该轮盘并松开快捷键时，经注册的 `KeyMappingSelectionType` 直接激活对应映射；
右键悬停的槽位清空这个
映射槽位（不改变游戏按键设置）；左键打开映射绑定界面；中键同物品轮盘一样没有映射专属动作；
鼠标滚轮在中心或绑定界面中循环切换绑定槽位；右键轮盘外再右键中心的清空全部也适用于
映射槽位，只清空本模组的映射绑定。

映射绑定保存在客户端配置 `config/badinventory-key-bindings.json` 的 12 个字符串里，存的是
mapping 的稳定 `getName()` 而不是物理键值；玩家以后在 Controls 改键仍然有效。同一 mapping
被绑定到另一个槽位时交换/移动旧绑定，解析不到已卸载 mapping 的槽位按未绑定显示。

左键轮盘槽位后，屏幕左侧的轮盘缩小并移到屏幕左边缘，右侧显示当前 `options.keyMappings`
中的**全部**映射功能，按 `KeyMapping.getCategory()` 分组。一屏同时放最多三页（逻辑页列），
每两页之间画 1px 白色竖线；每个页列是两列卡片，横向约为整屏单页卡片的三分之一：

- 名称来自 `Component.translatable(mapping.getName())`；每个功能是一张等高长方形卡片，四边
  恰好 1 个 GUI 像素灰描边；鼠标悬停整张卡片时叠半透明白底，同时作为当前“选中按键”；
- 常规窗口里页宽 =（右侧区域宽度−两处 6px 页间空隙）/3；每页最多两列、列间距 2px，整屏单页
  卡片宽约 139.5px 时新卡宽 44px（约 31.6%≈1/3）。窗口太窄（算出的页宽 <64px）时每屏会
自动降为 2 或 1 页，永不超过 3。每张卡片高 10px、行距 0，保持紧凑纵向密度；
- 每个分类标题使用正常字号、**白色加粗带下划线**；每个组标题上方留 2 行空白、下方留 1 行
  空白（标题按页宽可折行，跨页在新页重复并留相同空白）；折叠后的每行仍有粗体和下划线；
- 逻辑页按分类与 mapping 顺序连续流式填充，自测环境 113 个映射/19 组共 **8 页，一屏最多
  3 页 -> 3 屏**（前两屏各 3 页、末屏 2 页）。`1` / `3`、左/右方向键或 `<` / `>` 每次翻
  **一整个屏幕（最多 3 页列）**，在屏数两端夹紧，不逐页滚动；底部标注
  `屏 x/y · 页 a-b/total`；
- 卡片放不下的名称平时末尾显示 `...`；鼠标悬停在该卡片上时去掉省略号，文本在卡片内横向
  滚动：左边缘停 0.6 秒，按每秒 24 GUI 像素移到最右（完整名称可见），再停 0.6 秒后反向；
- `2` / `4` 在这里不交换卡片；
- 左键卡片绑定并关闭绑定界面（再松开快捷键会激活它）；中键绑定并顺时针切换到下一个空槽位，
  保持界面打开；右键或 `Escape` 只取消本次绑定，不改已提交绑定；滚轮切换被绑定槽位。

映射槽位绑定打开映射绑定界面时默认回到第 1 屏，如果该槽已有可解析映射，会跳到它所在的
屏幕。物品轮盘绑定界面同样使用 `1`/`3` 翻 JEI 页、`2`/`4` 切换布局。

## 翻页与层级

轮盘显示且不在物品绑定界面时：

- `1` / `3`（或左/右方向键）：在当前组的轮盘中切换到上一个 / 下一个；到两端循环。
- `2` / `4`（或上/下方向键）：切换到上一个 / 下一个轮盘组；到两端循环。空的组会被跳过，
  切回某组时恢复本次打开期间在该组最后看过的轮盘页。
- 轮盘组/轮盘超过一个时，轮盘上方会显示当前组、轮盘页与可用的翻页提示。
- 只有一个轮盘或一个组时，对应方向的按键不会被翻页逻辑消费；打开物品选择界面后
  `1`/`3`、`2`/`4` 仍归该界面的 JEI 页/布局按键使用。

轮盘页的注册顺序就是循环顺序。一个组中注册多个轮盘后，该组的页数会出现在上方标题中；
上下切换组时不会丢组内页的记忆。没有锁定的轮盘时，每次重新打开轮盘从内置组
`badinventory:side_hotbar` 的第一页开始；有锁定轮盘时从该锁定轮盘所在的组/页开始（它是当前
的侧栏内容，见“锁定侧栏轮盘与直接执行”）。

## 资源包轮盘样式

在资源包中提供 `assets/badinventory/gui/radial.json`（同时兼容
`assets/badinventory/textures/gui/radial.json`）。模组**不打包**这个文件，因此文件不存在时
直接采用以下默认值，而不是让内置示例覆盖资源包。完整示例：

```json
{
  "wheel": {
    "background": "#102030",
    "opacity": 0.5,
    "outline": true,
    "outlineWidth": 2.5,
    "outlineColor": "#80AABBCC"
  },
  "selection": {
    "background": "#FFD040",
    "opacity": 0.65,
    "outline": true,
    "outlineWidth": 3.0,
    "outlineColor": "#FF3366"
  },
  "pattern": {
    "enabled": true,
    "texture": "radial_pattern.png",
    "opacity": 0.8
  }
}
```

### 字段

| 字段 | 默认值 | 含义 |
|---|---|---|
| `wheel.background` | `#000000` | 轮盘环带的基础底色（RGB；`baseColor`、`color` 可作别名） |
| `wheel.opacity` | `0.4` | 底色不透明度，0..1 |
| `wheel.outline` | `false` | 是否给轮盘环带的内外边界描边 |
| `wheel.outlineWidth` | `1.0` | 描边厚度（GUI 像素），会夹在 0..16 |
| `wheel.outlineColor` | `#FFFFFFFF` | 描边颜色，支持 RGB 或带 alpha 的 ARGB |
| `selection.background` | `#FFFFFF` | 选中环的基础底色 |
| `selection.opacity` | `85/255`（约 `0.3333`） | 选中环底色不透明度，0..1 |
| `selection.outline` | `false` | 是否给当前选中扇形的圆弧与两条径向边描边 |
| `selection.outlineWidth` | `1.0` | 选中框厚度（GUI 像素） |
| `selection.outlineColor` | `#FFFFFFFF` | 选中框颜色（RGB/ARGB） |
| `pattern.enabled` | `false` | 是否在轮盘环带上叠装饰纹样；也可用顶层 `usePattern` |
| `pattern.texture` | `radial_pattern.png` | 纹样 PNG；无命名空间的裸名可在 `assets/badinventory/gui/`（`radial.json` 同目录）或 `assets/badinventory/textures/gui/`，也可写带命名空间的完整 PNG 路径 |
| `pattern.opacity` | `1.0` | 纹样不透明度，0..1 |

颜色接受 `#RRGGBB` 和标准 ARGB 写法 `#AARRGGBB`（`#` 可省）。
`background` 的 alpha 位不参与不透明度，透明度由独立的 `opacity` 控制；`outlineColor` 的
alpha 会保留。也支持嵌套写法 `"outline": {"enabled": true, "width": 2, "color": "#..."}`。
JSON 损坏、字段类型错误或缺少字段时使用默认值，不会让游戏崩溃。

### 纹样材质

`pattern.enabled` 为真时必须在资源包里提供所指向的纹样，例如
`assets/badinventory/gui/radial_pattern.png`（与 `radial.json` 同目录；
`assets/badinventory/textures/gui/radial_pattern.png` 也兼容）；文件缺失（或读取失败）时纹样自动禁用，
其他样式仍生效。纹样按整张图 0..1 映射到轮盘外接正方形，只在实际绘制的轮盘环带范围显示
（不会画到死区或轮盘外）。建议使用透明背景 PNG，以让底色与透明度仍然生效。

样式在每帧重新读取快照（最多 250ms 缓存），切换资源包并完成资源重载后会自动采用新样式。
默认值是原版的 `0x66` 黑底、`0x55` 白色选中环且没有描边/纹样；JSON 只影响轮盘装饰，
不影响槽位贴图选择（另见 `side_hotbar_x1.png` / `side_hotbar_x12.png` /
`side_hotbar_selection.png`）。
