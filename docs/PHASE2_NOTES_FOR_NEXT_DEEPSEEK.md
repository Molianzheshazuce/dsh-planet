# dsh-planet 第二期更新交接文档（给下期 DeepSeek）

> 生成日期：2026-12-31（Asia/Shanghai）
> 当前版本：**1.47.82**
> 第二期版本范围：**1.11.0 ~ 1.47.82**
> 同期完整版本项见：[PHASE2_MOD_VERSION_CHANGELOG.md](PHASE2_MOD_VERSION_CHANGELOG.md)

---

## 0. 一句话交接

`dsh-planet`（自定义工坊 / Custom Workshop）是在 Mindustry 160.8 中用 Java 实现的**运行时自定义内容编辑与复刻系统**：可编辑自定义建筑、单位、状态、天气、物资、液体、游戏机制与科技树，并支持把原版 / MOD 建筑与单位作为模板复制后修改。

第二期已完成：

- 星球编辑 / 绘制 / 规则 / 导出导入等基础设施；
- 内容工坊（自定义建筑、自定义单位、其他自定义）；
- 炮塔贴图动画、钻机贴图动画、传送带 / 管道 / 发电机 / 通用建筑贴图编辑；
- 建筑功能页（弹药、冷却液、液体、发电、工厂 I/O、兵工厂计划、防御机制、核心 / 超速 / 修复 / 力场等原版能力）；
- 状态关联/互斥、物资/天气图标、其他自定义外观页、天气粒子纹理；
- 一系列反射、模板共享、匿名类、UI 重建导致的兼容性修复。

---

## 1. 环境、路径与用户偏好

### 1.1 路径

- 工作区：`C:\Users\dawei\Documents\deepseek-harness\default-workspace`
- MOD 源码：`dsh-planet\src\dsh\planetforge\`
- 游戏目录：`D:\MindustryDSH`
- 游戏 `desktop.jar`：`D:\MindustryDSH\jre\desktop.jar`
- 构建脚本：`dsh-planet\build.ps1`
- 发布目录：`dsh-planet\release\`
- MOD 数据：`D:\MindustryDSH\saves\mods\dsh-planet\`
  - `workshop.json`：自定义内容定义、覆盖值、图标名、视觉数据等（Arc JSON，不完全等同于标准 JSON 解析格式）
  - `workshop-textures\`：导入 / 导出的贴图 PNG
- 游戏日志：`D:\MindustryDSH\saves\last_log.txt`
- 第一阶段快照：工作区 `phase1-extract\`（版本 1.10.37），不要误当当前源码使用。

### 1.2 用户偏好

- 中文交流，直接改代码、编译、完整构建、安装、重启游戏，不要只给建议。
- 不用 CUA 操作游戏；手动验证由用户完成，或通过游戏日志与代码验证。
- 发布时用 `present` 提供两个 zip：
  - `dsh-planet\release\CustomWorkshop-<ver>.zip`
  - `dsh-planet\release\CustomWorkshop-<ver>-source.zip`
- 临时诊断文件、临时日志要清理。
- 尊重用户游戏内控制权：不要操作「联通大肥鱼」「DS 模型」「DSH 模型」三个按钮；由玩家决定切换。

---

## 2. 构建 / 安装 / 发布流程

### 2.1 完整构建

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\dsh-planet\build.ps1
```

`build.ps1` 会：

1. 编译 `dsh-planet\src` 下所有 Java；
2. 打包带 `mod.hjson` / `icon.png` / `classes` 的发布 zip；
3. 安装到 `D:\MindustryDSH\saves\mods\`；
4. 停止 / 重启 Mindustry。

### 2.2 构建前检查 NewHorizon

若存在：

```text
D:\MindustryDSH\saves\mods\yuria-shikibenewhorizonmod.zip
```

先移动到：

```text
D:\MindustryDSH\saves\mods-disabled\yuria-shikibenewhorizonmod.zip
```

否则会卡加载或在安全模式禁用 mod。移动前确认目标目录存在。

### 2.3 版本号更新清单

每次发布都要同步：

1. `dsh-planet\mod.hjson` 的 `version`；
2. `dsh-planet\build.ps1` 里两个 zip 文件名（普通 + source）；
3. `dsh-planet\README.md` 顶部标题版本号；
4. `README.md` 新增 `## <ver> 更新（...）` 条目；
5. 可选：本目录的 `PHASE2_MOD_VERSION_CHANGELOG.md` 追加版本项。

### 2.4 构建日志确认

查看 `D:\MindustryDSH\saves\last_log.txt`：

- 应有 `[I] Loading mod: dsh-planet`；
- 正常会有 `Failed to fetch community servers: java.net.SocketException: Connection reset`（联网失败，和 mod 无关）；
- 不应有 `[dsh-planet] workshop: ...` 的未处理异常或 constructor fallback 日志；
- `[I] Total time to load: ...` 正常出现；
- 已知安全日志 / 历史日志可能因第三方模板出现 NoSuchMethod 回退，但当前原版匿名类（Blocks$NNN）已通过 `instantiateTemplateSuperclass` 处理。

### 2.5 快速编译（仅检查）

```powershell
$root='dsh-planet'
$cls=Join-Path $root 'build\testclasses'
$files=Get-ChildItem (Join-Path $root 'src') -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& javac --release 17 -encoding UTF-8 -cp 'D:\MindustryDSH\jre\desktop.jar' -d $cls $files
```

`ContentWorkshopDialog.java` 的 unchecked note 是正常的；PowerShell 可能仍报 exit code 1，但要看 javac 是否真正报“错误”。

---

## 3. 第二期范围与功能主线

### 3.1 版本阶段

- **1.11.0 ~ 1.18.x**：星球第二阶段（调色盘、地表绘制、云层 / 星环、区块规则、星球导出导入、双模式导出、星球建筑渲染等）。
- **1.19.0 ~ 1.32.x**：内容工坊建立（自定义建筑 / 兵种 / 其他自定义），真实游戏模拟、炮塔贴图基础、贴图关系。
- **1.33.x ~ 1.40.x**：炮塔贴图拆分、逐部件替换、多炮管轮流开火、中英语言、自定义科技树、自定义内容工作流与建造分类、安卓旋转崩溃修复、自定义冷却液。
- **1.41.x ~ 1.45.x**：弹药 / 冷却液 / 电力装填深度编辑、分裂弹药递归编辑、性能与卡死保护、全新炮塔贴图动画编辑器（图层、积木、关键帧、模拟后坐、天谴风格试作）。
- **1.46.x ~ 1.47.x**：建筑分类解锁，钻机 / 传送带 / 管道 / 发电机 / 防御 / 工厂 / 兵工厂功能与贴图编辑，其他自定义（状态 / 天气 / 物资 / 液体）大幅扩展，UI 防重置。

### 3.2 当前内容工坊能力

#### 自定义建筑

- 主标签：`基本属性 | 功能 | 其他属性 | [贴图动画/贴图编辑]`
- 「功能」页统一名称，按类型分发：
  - 钻机：钻探模式 / 强化液体 / 抽水目标等；
  - 发电建筑：启动与效率、太阳能、燃料输入、发电输出、输入输出；
  - 工厂 GenericCrafter：制作时间、物品 / 液体输入输出；
  - 兵工厂 UnitFactory：生产计划、单位切换、游戏内配置菜单；
  - 炮塔 / 发射器：弹药列表、射出子弹、冷却液；
  - 防御项：独立防御 Basic / 功能页（BlockGroup.walls / projectors / 非 Turret 防御炮塔）；
  - 其他建筑：按类型专门参数 + 通用兜底，至少有一个可编辑项。
- 支持导入原版 / MOD 模板、复制内容、复制原版炮塔贴图、原版内容浏览器。
- 建筑支持分类（内置 + 自定义建造分类）、贴图 / 动画 / 小图标、地形放置规则、建造需求等。

#### 自定义单位

- 主菜单名称：**自定义单位**（原「自定义兵种」）。
- **直接进入自定义单位列表**，不再有「单位」子类别页。
- 单位编辑标签：基本属性 / 武器 / 其他属性。
- 兵工厂多计划时自动设置 `configurable=true`，游戏内自动显示单位选择菜单（如空军工厂选择不同单位）。

#### 其他自定义（状态 / 天气 / 物资 / 液体 / 游戏机制 / 科技树）

- 所有子项已开放（`isResearchLocked` 返回 false）。
- 状态标签：`基本属性 | 关联属性 | 外观 | 其他属性`
  - 关联属性：`affinities` 关联、`opposites` 互斥、`transitionDamage`、增删列表、自定义目标跳转编辑。
- 物资标签：`基本属性 | 外观 | 其他属性`
  - 基本属性：物资小图标导入 / 替换 / 移除；
  - 外观：颜色 / 动画帧等。
- 液体标签：`基本属性 | 外观 | 其他属性`（颜色 / 气体色 / 条色 / 光色 / 粒子 / 蒸发等）。
- 天气标签：`基本属性 | 外观 | 其他属性`
  - 基本属性：天气小图标、持续时间（**刻，60 刻 = 1 秒**）、状态、天气属性；
  - 外观：天气纹理（ParticleWeather）、粒子参数、噪声、声音、音量、不透明度；
  - `WorkshopWeather` 修复 `Weather.isHidden()` 永远 true 的问题。

---

## 4. 源码地图（重要类）

| 文件 | 职责 |
|---|---|
| `PlanetForgeMod.java` | Mod 入口；注入主菜单 / 地图编辑器按钮；语言系统；星球配置持久化等。主菜单入口里 `自定义单位` 对应 `MODE_UNIT`。 |
| `ContentWorkshopDialog.java` | 内容工坊主对话框：页面导航、分类选择、列表、编辑标签、字段组件、内容选择器、贴图 / 图标导入、各种编辑器调用。**大部分 UI 修改都在这里。** |
| `WorkshopContent.java` | 核心运行时：`Def` 定义、自定义内容创建 / 加载 / 注册 / 刷新、模板复制、属性覆盖与持久化、自定义图标、材质 / 生成器 / 工厂 / 兵工厂 / 状态关系 / 天气纹理等辅助方法。 |
| `WorkshopProps.java` | 反射字段访问、可编辑字段 / 标签、序列化 / 反序列化、`deepCopy`（含 DrawBlock 克隆）、覆盖值处理。 |
| `WorkshopVisual.java` | 贴图导入到 `workshop-textures`、加载自定义贴图、导出原版 region、贴图缩放 / 预览辅助。 |
| `WorkshopWeather.java` | 自定义 `ParticleWeather` 子类，覆盖 `isHidden()` 返回 `hidden`，解决天气不可见。 |
| `WorkshopGenerator.java` | 自定义发电建筑（多燃料 / 太阳能 / 启动时间 / 地形效率 / 自定义 build）。 |
| `WorkshopPowerJoint.java` | 自定义电力节点 / 电池（范围 / 连接 / 储电）。 |
| `WorkshopConveyorBlock.java` / `WorkshopStackConveyorBlock.java` / `WorkshopConveyorRenderer.java` | 自定义传送带 / 堆叠传送带的放置、状态机、连接遮罩与渲染。 |
| `WorkshopBeamDrill.java` / `WorkshopDrillRenderer.java` | 自定义光束钻机 / 钻机渲染与模拟。 |
| `DrillVisualData.java` / `DrillVisualEditor.java` | 钻机贴图动画数据与编辑器。 |
| `GeneratorVisualEditor.java` / `WorkshopGeneratorOverlayDrawer.java` | 发电机贴图动画编辑器与 overlay 绘制。 |
| `TurretVisualData.java` / `TurretVisualEditor.java` | 炮塔贴图动画 / 部件积木编辑。 |
| `ConveyorVisualData.java` / `ConveyorVisualEditor.java` | 传送带连接图 × 帧贴图编辑器。 |
| `ConduitVisualData.java` / `ConduitVisualEditor.java` | 管道顶部 / 底部 / cap 贴图编辑器。 |
| `BlockTextureData.java` / `BlockTextureEditor.java` | 通用建筑 / drawer 贴图槽编辑器。 |
| `FactoryIoData.java` / `FactoryStack.java` | 工厂 / 发电机物品与液体输入输出数据（`Def.factoryIo`）。 |
| `GeneratorFuel.java` / `TerrainRule.java` | 发电燃料定义、地形放置规则。 |
| `WorkshopBlockSim.java` / `WorkshopTurretSim.java` | 建筑 / 炮塔模拟运行（部分入口已按版本调整）。 |
| `CustomTechTreeDialog.java` / `CustomTechTrees.java` | 自定义科技树 UI 与应用。 |
| `PlanetMapDialog.java` / `PlanetForgeMod.java` / `ForgePlanetGenerator.java` / `CopiedPlanetGenerator.java` | 星球编辑、绘制、生成器、导出导入。 |

---

## 5. 数据模型与持久化

### 5.1 `WorkshopContent.Def`

`Def` 是 `workshop.json` 的持久化核心，重要字段（会随版本扩展）：

- 基础：`kind`、`id`、`template`、`displayName`、`blank`、`blankCategory`、`customCategory`、`nativeCategory`、`modifiedAt`
- 图标 / 视觉：
  - `icon`：自定义小图标文件名（`workshop-textures` 中）
  - `turretVisual`、`drillVisual`、`conveyorVisual`、`conduitVisual`、`blockTextures`、`generatorVisual`
  - `weatherTexture`：导入的粒子天气贴图文件名
- 发电 / 工厂 / 其他：
  - `generatorFuels`：`Seq<GeneratorFuel>`
  - `factoryIo`：`FactoryIoData`
  - `terrainRules`：`Seq<TerrainRule>`
  - `drillMode`、`drillLiquids`、`pumpResult`、`pumpLiquids` 等钻机 / 泵配置
  - `stackConveyor`、`preStackItemCapacity`
  - `statusAffinities` / `statusOpposites`：`Seq<String>` 内容名（null = 模板默认）
- `customCategory` / `nativeCategory` 等分类由 `BuildCategories` 与分类映射管理。

> 读取 `workshop.json` 时注意：Arc JSON 可能用非标准对象格式；用 Python 直接 `json.load` 前先确认格式，或使用文本正则 / 字符串查找。不要未经备份重置用户存档。

### 5.2 覆盖项 Overrides

- 普通属性通过 `WorkshopContent.setProperty(target, path, value)` 应用并记录覆盖；
- `WorkshopProps` 支持点号路径、枚举 / 颜色 / 特效 / 音效 / MappableContent / 数值 / 布尔 / 文本；
- 列表 / 特殊结构通过独立 Def 字段保存（燃料、工厂 IO、关联状态、地形规则、视觉数据等），不要只依赖通用 overrides；
- `applyOverridesFor` 在创建 / 动态注册时恢复覆盖；`applyPostInitOverrides` 在初始化 / 加载后再次应用；
- 自定义内容需在 `refreshAllCustom()` / `registerRuntime()` 的对应分支应用特殊逻辑。

### 5.3 创建 / 加载生命周期（简化）

1. `newBlankContent(Def)`：创建空白类型（如空天气现在是 `WorkshopWeather`，空白建筑按分类分支）；
2. `newContent(kind, id, template)`：
   - 特判 `BeamDrill` / `Conveyor` / `StackConveyor` / `ParticleWeather`；
   - 否则反射 `template.getClass().getDeclaredConstructor(String.class)`；
   - 匿名子类反射失败时调用 `instantiateTemplateSuperclass(template, id)`（如 `Blocks$174 extends Door` → `new Door(id)`）；
   - 最后才按 kind 回退。
3. `initCustom(c, template, def)`：
   - `WorkshopProps.copyFields(template, c)`（DrawBlock 深拷贝）；
   - `copyTemplateConsumers`（Block 消费者克隆 / 修正）；
   - 设置解锁 / 显示 / 图标等；
4. 运行时 `registerRuntime`：`init/loadIcon/load` → `refreshTemplateRegions` → 自定义图标 / 特殊配置 / 天气纹理 / 工厂 IO / 兵工厂重绑定；
5. 启动时 `refreshAllCustom()` 对全部自定义内容再次应用覆盖与特殊逻辑。

---

## 6. 关键实现约定与踩坑记录（下一期必读）

### 6.1 模板复制与反射

- **不要共享模板的 `DrawBlock`**：自定义副本 `Block.load()` 会按自定义名称加载贴图，若共用 drawer 会把原版模板贴图改写成 error。当前 `WorkshopProps.deepCopy` 会克隆 `DrawBlock`（含 `DrawMulti.drawers[]`），之后再 `copyDrawerRegions` 恢复模板 region。
- **匿名模板类**：原版大量内容是 `Blocks$NNN` 匿名子类，反射 `(String)` 构造器失败时不能直接回退成 `ItemTurret`。`WorkshopContent.instantiateTemplateSuperclass()` 会沿父类寻找具体 Content 类。`ws-block-37` / `ws-block-38` 的防御编辑器问题就是此原因导致。
- `copyRegions` / `copyDrawerRegions` 递归支持 `TextureRegion` 与数组（如 `DrawPlasma.regions[]`、`DrawMulti.drawers[]`）。

### 6.2 模板 lambda / consumer 仍绑定模板

- 导入 `UnitFactory` 后，仅复制 `plans` 不够：
  - Config 回调与 `ConsumeItemDynamic` 闭包仍引用模板原 `plans`；
  - 必须调用 `WorkshopContent.rebindUnitFactory(factory)`：重绑 `Integer / UnitType / UnitCommand` config、`configClear`，移除旧 `ConsumeItemDynamic` 并新增读取自定义 plans 的 consumer，`reinitializeConsumers`、`initCapacities`。
  - 多计划时 `configurable=true`，单计划关闭自动选择菜单。
- `GenericCrafter` / 导入发电机的物品液体输入输出通过 `FactoryIoData`：
  - `applyFactoryIo` 移除简单 `ConsumeItems` / `ConsumeLiquid` / `ConsumeLiquids` 后重建；
  - 保留 `ConsumePower`、模板的 `ConsumeItemFilter` / `ConsumeLiquidFilter` / 冷却液等能力；
  - 输出通过反射写回 `outputItems` / `outputItem` / `outputLiquids` / `outputLiquid`，同步 `outputsLiquid` / `hasItems` / `hasLiquids` / `liquidOutputDirections`；
  - `WorkshopGenerator` 不使用 `FactoryIoData`，使用自己的 `Def.generatorFuels`。
- 发电机自定义 `generatorVisual` overlay 仅在 `Def.generatorVisual` 有自定义贴图时追加；原版 drawer 动画仍由克隆后的 drawer 提供。
- `copyTemplateConsumers` 会克隆 Block consumers；注意某些模板 consumer 的 lambda 绑定模板，必要时重建。

### 6.3 天气

- 原版 `Weather.isHidden()` 永远返回 `true`，因此：
  - 原版天气浏览器 `otherList(KIND_WEATHER)` 不能按 `isHidden()` 过滤，否则列表为空；
  - 自定义粒子天气使用 `WorkshopWeather extends ParticleWeather`，`isHidden()` 返回自身 `hidden`。
- 空白天气现在是 `WorkshopWeather`（`ParticleWeather`），默认 `particleRegion="particle"`、`duration=600`（刻）。
- 天气纹理导入：
  - UI 在天气「外观」页；只对 `ParticleWeather` 显示纹理导入；
  - `Def.weatherTexture` 保存文件名；`applyWeatherTexture` 写入 `ParticleWeather.region`；
  - 原版 `fog` 默认 `drawParticles=false`；应用自定义天气纹理时会自动 `drawParticles=true`；
  - `Weather.duration` 单位是 tick，60 = 1 秒；`WeatherState.fadeTime = 240` tick（4 秒），duration 过短会因淡入截断而几乎不可见；
  - `RainWeather` 是 `drawRain` 画线 + `splashes[]` 水花，不是单张粒子纹理；当前纹理导入不覆盖 RainWeather。
- 原版粒子算法在 `ParticleWeather.drawOver()` / `Weather.drawParticles()`：
  - `rand.setSeed(0)`；相机矩形扩大 `sizeMax * 1.5`；
  - `total = area / density * intensity`；
  - 每粒子随机尺寸 / alpha / 坐标，按 `windx/windy * Time.time` 平移 + sin 摆动 + 取模回绕；
  - `Draw.rect(region, x, y, size, size, rotation)`。
  不要重写这个算法，设置 `region` 即可保持原版行为。

### 6.4 状态关联

- `StatusEffect` 有 `ObjectSet<StatusEffect> affinities, opposites`；`transitionDamage` 是关联转换伤害。
- 持久化在 `Def.statusAffinities` / `Def.statusOpposites`（内容名列表，null 表示继承模板）；
- 关联反应额外持久化在 `Def.statusReactions`（`StatusReaction`：目标、伤害、穿甲、特效、结果状态、时长模式 / 固定值 / 累加上限）；`applyStatusRelations()` 会清空并重建 `StatusEffect.transitions` 的 handler，互斥关系安装原版 opposite 双向抵消逻辑；
- 原版 `burning` ↔ `tarred` 是 affinity：burning→tarred 造成 8 点穿甲伤害 + Fx.burning 并刷新燃烧（上限 300 tick）；tarred→burning 延长燃烧；不要把它设成 opposites；
- `statusRelations` 读取、`setStatusRelations` 保存并重建集合、`applyStatusRelations` 在加载 / 刷新时应用；
- UI `buildStatusRelations` 支持添加 / 移除 / 自定义目标跳转；
- 不要直接共享模板的 ObjectSet（deepCopy 已处理集合复制）。

### 6.5 图标 / 贴图

- `Def.icon` 存文件名；`WorkshopContent.setCustomIcon` → `applyCustomIcon`；
- 非建筑（物资 / 天气 / 状态等）在 `refreshAllCustom` / `registerRuntime` 中也要重新 `applyCustomIcon`（1.47.69 起）；
- `restoreDefaultIcon` 对非建筑模板也恢复 `uiIcon/fullIcon`；
- **不要用 `TextureRegionDrawable` 直接作为 Table.button 的 icon**：会按原图像素大小绘制，覆盖旁边按钮；应使用独立 `Image` + `Image.setScaling(Scaling.fit)` + 固定 30~56px 容器，按钮用文字；
- 贴图文件通过 `WorkshopVisual.importTexture(file, name)` 保存到 `workshop-textures`；`WorkshopVisual.loadTexture(file, frames, columns)` 加载；
- `BlockTextureEditor` 的 slot key 可能包含 `drawer.x.regions[i]` 等，文件名可含 `[]` 时替换为安全字符（见 `importTexture` 实现）。

### 6.6 UI 重建 / 不重置约定

- `ContentWorkshopDialog.rebuild()` 会提交 pending 视觉草稿、`closeSubDialogs()`、重建 UI，并尽量通过 `editorScrollKey` + `keepScroll` 恢复同一标签 / 内容的滚动位置；但 **不要在不需要时调用它**。
- 选择器：
  - `showContentPicker()` / `showSpecialPicker()` 选择顺序必须是 `onPick.get(...)` 先写值，再 `d.hide()`；
  - 关闭时只处理 `pendingRebuild`（例如旋转屏导致 resize），不要无条件 `rebuild()`；
  - 普通字段用 `pick.setText(...)` 局部更新；
  - 枚举按钮已在 `addFieldRow` 局部更新，不重建。
- 视觉编辑器仅切换预览时不要 `rebuildSelf()`：
  - `BlockTextureEditor` 槽位点击只更新 ▶ 标记 / `selectedKey`；预览每帧动态读取；
  - `ConveyorVisualEditor` 行 / 堆叠状态选择只更新按钮 ▶ 和 `previewRow/previewState`；
  - `ConduitVisualEditor` 行 / cap 选择同理；
  - 导入 / 清除贴图 / 增删槽位 / 改变帧数等真正改变结构时才重建子编辑器。
- 增加列表项（燃料 / 工厂 IO / 弹药 / 绑定状态等）通常需要 `rebuild()`，但保持滚动位置；不要在里面无故重复 rebuild。
- `ContentWorkshopDialog` 主标签：
  - `MODE_BLOCK`：`basic | function | props | [visual...]`；
  - `MODE_UNIT`：`basic | ammo`（显示“武器”）`| props`；打开直接 `PAGE_ITEMS`，无类别页；
  - `MODE_OTHER`：`basic | relations? | appearance? | props`；
    - status 有 relations / appearance；item/liquid/weather 有 appearance。
- `MODE_BLOCK` 的 `function` 标签名称统一「功能」；旧专门名称「弹药 / 兵种」「液体编辑」「发电项」已废弃。

### 6.7 防御 / 分类

- `WorkshopContent.isDefenseMechanism`：
  - `BlockGroup.walls` / `BlockGroup.projectors`；
  - `BlockGroup.turrets` 中非 `Turret` 子类（RepairTurret / BuildTurret）；
  - 排除 `CoreBlock` 与真正的 `Turret`；
- 防御项在 `buildBlockBasic()` / `buildBlockFunctionTab()` 都进入专用防御界面，不显示弹药 / 冷却液；
- `Door extends Wall`，`BaseShield` / `ForceProjector` / `MendProjector` / `OverdriveProjector` / `ShieldWall` / `RepairTurret` / `RepairTower` / `BuildTurret` / `Radar` 等有对应能力字段 / 编辑器；
- `CoreBlock` 虽 group.walls 但被排除，走核心能力而不是防御。

### 6.8 其他分类 / 单位

- 第二期第一版 `phase1-extract` 为 1.10.37；第二期从 1.11.0 开始。
- `MODE_OTHER` 的所有子项已开放；`isResearchLocked()` 目前直接返回 false；研究锁定 UI 代码仍在，但不会触发。
- 自定义单位已重命名并删除「单位」子类别页；`goBack` 从单位列表直接 `hide()`。
- 自定义建筑分类由 `BuildCategories` 管理；`setBlockCategory`、`applyStoredCategory` 与原生分类映射见 `WorkshopContent.blockCategory()` / `nativeBlockCategory()`。

---

## 7. 最近版本（1.47.57 ~ 1.47.73）不可回退的修复摘要

- 1.47.57：建筑「弹药/兵种」标签统一改「功能」，重构 `buildBlockFunctionTab` 分发。
- 1.47.58：所有建筑功能页均可编辑；`buildGenericBlockFunction` + 类型专用参数 + 通用兜底。
- 1.47.59：`FactoryIoData` 工厂物品/液体输入输出；兵工厂多计划自动 `configurable` + `initCapacities`。
- 1.47.60：`rebindUnitFactory` 修复导入兵工厂仍用模板 plans / 原版资源。
- 1.47.61：发电机启动 / 效率 / 输出移入功能页；核心 / 超速 / 修复 / 力场 / 护盾 / 修复炮塔 / 建造 / 雷达 / 逻辑 / 储存等能力编辑。
- 1.47.62：导入的原版 `PowerGenerator` 也支持 `FactoryIoData` 输入输出。
- 1.47.63：贴图缩略图遮挡替换按钮修复（独立 Image + Scaling.fit；纯文字按钮）。
- 1.47.64 / 1.47.65：防御项按 `BlockGroup` 独立编辑器，Basic + 功能页都重做。
- 1.47.66：修复匿名类模板被反射回退成 `ItemTurret`；`instantiateTemplateSuperclass`。
- 1.47.67：自定义兵种改名自定义单位，去掉子项，直达列表。
- 1.47.68：开放其他自定义全部子项。
- 1.47.69：状态关联/互斥（Def.statusAffinities/statusOpposites）；物资图标；其他自定义外观页。
- 1.47.70：天气小图标、天气纹理导入（ParticleWeather）；原版粒子参数 / 算法说明。
- 1.47.71：选择器 `onPick` 先于 hide；天气原版列表不再被 `isHidden()` 清空。
- 1.47.72：`WorkshopWeather` 解决天气隐藏；fog 导入纹理自动 `drawParticles=true`；duration tick 提示。
- 1.47.73：选择器 / 枚举 / 预览切换不再导致整个编辑界面 rebuild 重置。
- 1.47.74：涡轮冷凝器中心贴图回退 / base-only overlay 保护；ThermalGenerator 地形属性要求 UI；状态关联反应 `StatusReaction`（每条 affinity 可编辑伤害 / 穿甲 / 特效 / 结果状态 / 时长），关联 transition 真正安装、互斥使用 opposite 逻辑。
- 1.47.75：修复匿名 `DrawBlurSpin` 子类（Blocks$265$1）无无参构造导致 DrawBlock 克隆失败共享模板、模板 region/blurRegion 被改 error，涡轮冷凝器中心贴图恢复。
- 1.47.76：DrawBlurSpin 自动导入改为 idle=region / run=blurRegion；旧 run+blur 层存档迁移并暂时跳过 overlay，修复导入电力建筑发白 / 中心模糊遮挡。
- 1.47.77：Generator overlay 层支持 color + warmup alpha；DrawWarmupRegion/Glow 自动导入保留模板颜色，修复蒸汽发电机暖机光圈发白。
- 1.47.78：DrawLiquidRegion 导入改为液体层（按当前液体颜色 + 占比动态绘制 / 无液体透明）；暖机层顺序移到旋涡之前。
- 1.47.79：发电机 overlay 由追加改为替换原 drawer，暖机 alpha 恢复原版 sin 公式；炮塔新增液体显示层节点（自动导入 DrawTurret.liquid、动态液体着色与占比、按钮/复选框）。
- 1.47.80：旋转/帧改用 build.totalProgress()，待机冻结；旋转 DrawRegion 自动补 idle，待机显示两对扇叶；Warmup 改回 normal blending 修复运行过亮。
- 1.47.81：发电机图层支持 baseTop、alpha/pulse/warmupAlpha；ImpactReactor 恢复 bottom→plasma→base 顺序、plasma 渐变颜色与 warmup alpha/旋转。
- 1.47.82：GeneratorVisualEditor 预览器同步 layer color/alpha/pulse/warmup/baseTop/液体示意，冲击反应堆预览不再发白。

---

## 8. 下一期改动前 checklist

1. 先备份 `D:\MindustryDSH\saves\mods\dsh-planet\workshop.json` 与 `workshop-textures`（或至少确认 user data 变更风险）。
2. 重新查看当前 `mod.hjson` / `build.ps1` / README 顶部版本（当前 1.47.73；下一版通常 1.47.74）。
3. 改 `WorkshopContent.Def` 时：
   - 字段必须能被 Arc JSON 序列化；
   - 加载时在 `refreshAllCustom()` / `registerRuntime()` 应用；
   - 处理 null（旧存档没有新字段）。
4. 新内容类型 / 模板导入：
   - 优先加特判 newContent 或安全父类 fallback；
   - 不要直接共享模板对象（DrawBlock / lambda / ObjectSet / consumer）。
5. UI 编辑：
   - 不要在不改变结构的参数选择 / 文本输入 / 预览切换中调用整页 `rebuild()`；
   - 列表 / 结构变化才重建；保持 `editorScrollKey` / `keepScroll`；
   - 大贴图不要塞进 Button icon，用缩放 Image。
6. 修改后必须完整构建、安装、重启并看 `last_log.txt`；发布两个 zip 并 `present`。
7. README 追加新版本条目；本 docs 可同步追加。

---

## 9. 可能的下一期方向（建议，不是承诺）

- 防御项「新建」子类型：当前 `createBlankForCategory` 防御分支仍默认 `Wall`；可仿照电力 / 传送带 picker 增加盾墙 / 力场 / 修复场 / 超速 / 修复炮塔 / 建造炮塔 / 雷达等空白类型。
- 雨天天气纹理：`RainWeather` 目前程序化画线 + splashes 数组，若需要统一天气纹理导入，可为 `RainWeather` 增加纹理 / splash 编辑或自定义子类。
- 更多工厂 / 原版功能模板：
  - 更多 `ConsumeItemFilter` 类过滤型燃料输入（当前 `FactoryIoData` 只提取简单 `ConsumeItems`/`ConsumeLiquid`，不会替换模糊过滤型输入）；
  - 炮塔冷却液 / 发电燃料列表等已有较完整编辑，可继续补齐.
- 安卓端验证：README 中安卓测试清单已较旧；需真机 / 模拟器测试（当前环境无 adb / Android SDK）。
- 用户数据迁移 / 兼容：旧版本自定义内容（如早期 `ws-block-37` 被错误创建成 ItemTurret）已用 superclass 修复，未来新增类型也应有旧存档迁移说明。

---

## 10. 配套文档

- 第二期完整版本项：[PHASE2_MOD_VERSION_CHANGELOG.md](PHASE2_MOD_VERSION_CHANGELOG.md)
- 文档索引：[README.md](README.md)
- 原始总 README（最新到最早全部版本）：[../README.md](../README.md)
- 第一阶段快照（只供对照）：[../../phase1-extract/README.md](../../phase1-extract/README.md)
