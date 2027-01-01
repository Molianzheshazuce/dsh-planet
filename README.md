# 自定义工坊（Custom Workshop / dsh-planet）1.47.82

> 第二期更新文档：[下期 DeepSeek 注意事项](docs/PHASE2_NOTES_FOR_NEXT_DEEPSEEK.md) · [MOD 版本项文档](docs/PHASE2_MOD_VERSION_CHANGELOG.md) · [文档索引](docs/README.md)

> 作者：DeepSeek  
> 调试员：陌璃荌

ZIP 模式模组：在赛普罗与埃里克尔的原始星系中加入可自由编辑的星球。

## 1.47.82 更新（贴图动画预览器同步冲击反应堆颜色 / alpha / 图层顺序）

- 1.47.81 修复了游戏内 overlay，但「贴图动画」预览器还是旧逻辑：
  - 预览始终先用白色 additive 画 plasma 层，忽略 layer.color / alpha / pulse / warmupAlpha；
  - 预览始终底座最先绘制，不遵循 baseTop；
  - 所以冲击反应堆预览仍发白、底座和等离子顺序不对。
- 预览器现在与游戏内 overlay 使用同一套规则：
  - 底座按 `data.baseTop` 最后 / 最先绘制；
  - Warmup 层先于 phase 绘制，使用原版 sin 呼吸 alpha；
  - phase / layer 使用 layer.color（Impact Reactor 的 plasma1→plasma2 渐变）；
  - alpha 支持 base alpha + absin pulse + warmup 倍率；
  - DrawPlasma 层在预览中为 additive + 渐变颜色 + (0.3+absin)*warmup；
  - 液体层在预览中以水色 / 75% opacity 示意；
  - 待机时运行态贴图静止显示（与 totalProgress 冻结一致）。
- DrawPlasma 自动导入现在直接保存 plasma1/plasma2 渐变颜色、
  0.3 基础 alpha、pulseMag/pulseScl 与 warmupAlpha，
  不再只保存白色贴图。

## 1.47.81 更新（冲击反应堆等发电机图层顺序 / 等离子颜色 / alpha 状态修复）

- 通用发电机 overlay 图层模型扩展：
  - `DrillVisualData.Layer` 新增 `alpha`、`pulseMag`、`pulseScl`、`warmupAlpha`；
  - `DrillVisualData` 新增 `baseTop`，支持某些模板（冲击反应堆）把 DrawDefault 底座画在等离子之后；
  - 帧 / 旋转统一按 `build.totalProgress()`（待机冻结、运行时按原版累积）。
- 冲击反应堆（ImpactReactor）修复：
  - 原版顺序：`DrawRegion("-bottom") → DrawPlasma → DrawDefault（底座）`；
  - 旧 overlay 顺序是 `底座 → bottom → plasma`，底座位置错误、等离子被盖住；
  - 现在 `applyGeneratorTemplateHints()` 检测模板 drawer 顺序并设置 `baseTop`，
    按 bottom → plasma → 底座 绘制；
  - DrawPlasma 各层现在从模板读取 plasma1 / plasma2 渐变颜色，
    并恢复原版 alpha：`(0.3 + absin(...)) * warmup()`；
  - 等离子多帧按 `totalProgress() * (12 + i*6°)` 旋转（与模板一致），待机冻结；
  - 旧 ws-block-31 / ws-block-43 数据在加载时自动补齐这些颜色 / alpha / baseTop。
- 其他发电机兼容：
  - 旧存档待机 idle 为空时，自动用 run 贴图静止显示（两对涡轮待机也能显示）；
  - 已修正 Warmup normal blending、DrawLiquidRegion 动态液体层、DrawBlurSpin idle/run；
  - 通用自动导入继续按模板 layer 顺序绘制。

## 1.47.80 更新（修复导入发电机待机仍旋转 / 少一对扇叶 + 运行暖机过亮）

- 发电机旋转改为跟随 `build.totalProgress()`：
  - 原版 ConsumeGenerator / ThermalGenerator 的 `totalProgress()` 只在运行时累积，
    待机时停止（`totalTime` 不再增长）；
  - 旧 overlay 用 `Time.time` 计算角度，导致导入的涡轮待机仍持续旋转；
  - 现在让 phase / layer 的帧与旋转都按 `build.totalProgress()`（与模板原版一致），
    待机时旋转停止并保持当前角度。
- 修复待机只有一对扇叶：
  - 原版有两个 DrawRegion("-turbine") 旋转贴图，旧自动导入第一个放 run（待机不画），
    第二个放常驻 layer，导致待机只显示一对；
  - 自动导入现在给旋转 DrawRegion 的 run 同步补 idle 贴图（静止时仍显示第一对）；
  - 旧存档若有 run + 第二对 turbine layer 但 idle 为空，打开编辑器自动补 idle。
- 修复运行暖机过亮：
  - 原版 `DrawWarmupRegion` 是普通 alpha 混合，不是 additive；
  - 自动导入不再将 Warmup 标记 additive，overlay 对 Warmup 层强制 normal blending；
  - 保留原版 sin 呼吸 alpha 公式与 ff9b59 颜色。
- 炮塔液体显示层（1.47.79 补充）：
  - `TurretVisualData.Node` 的 `liquid/liquidName/liquidAlpha`；
  - 导入原版液体炮时自动加入 `DrawTurret.liquid` 为「液体显示贴图」节点；
  - 现有自定义炮塔视觉数据自动补液体节点；
  - 编辑器新增「液体显示层」按钮与节点勾选；
  - `WorkshopTurretRenderer` 对该节点按当前液体颜色 / 液量比例动态绘制（无液体透明）；
  - 预览以水色示意液体层。

## 1.47.79 更新（发电机 overlay 改为替换绘制 / 暖机 sin 呼吸 + 炮塔液体显示层）

- 修复暖机颜色 / 亮度与原版仍有出入：
  - 之前 `applyGeneratorVisual()` 把 overlay 追加在原版 drawer 后面，
    原版暖机 / 涡轮 / 液体会绘制一次，overlay 又绘制一次（additive 叠加后颜色偏亮发白）；
  - 现在当 generatorVisual 有贴图时，直接用 `WorkshopGeneratorOverlayDrawer` 替换原 drawer，
    不再叠加两份；
  - DrawWarmupRegion 的 alpha 恢复原版公式：
    `warmup * (1 - sinMag) + absin(Time.time, sinScl, sinMag) * warmup`；
  - `DrillVisualData.Layer` 保存 `warmupSinMag` / `warmupSinScl` 并自动从模板导入；
  - overlay 顺序保持暖机 → 第一涡轮 → 第二涡轮 → cap → 液体，与蒸汽发电机原版一致。
- 贴图模块增加液体显示支持（液体炮 / 液体建筑）：
  - `TurretVisualData.Node` 新增 `liquid` / `liquidName` / `liquidAlpha`；
  - 炮塔「贴图动画」自动导入原版 `DrawTurret.liquid` 为「液体显示贴图」节点，
    节点详情可勾选「液体显示层」；
  - 新增「液体显示层」按钮可为空白 / 自定义炮塔添加液体显示贴图；
  - `WorkshopTurretRenderer` 对该节点按当前液体颜色与 `liquid / liquidCapacity` 比例动态绘制，
    无液体时透明（液体炮 / 海啸等不再缺液体显示）；
  - 预览也以水色示意液体层；
  - 其他建筑 / 发电机的 `DrawLiquidRegion` 液体层按 1.47.78 动态绘制；
    `BlockTextureEditor`、`GeneratorVisualEditor` 中的液体贴图槽仍可替换 PNG。

## 1.47.78 更新（修复导入发电机液体层白斑 / 边缘颜色：液体动态绘制与暖机顺序）

- 根因：
  - `DrawLiquidRegion` 原版按 `build.liquids.get(liquid) / liquidCapacity * alpha`
    和当前液体颜色用 `Drawf.liquid` 动态绘制；
  - 通用 drawer 自动导入把 `DrawLiquidRegion.liquid` 当普通白色 layer，
    始终全透明 / 白色满屏绘制，导致涡轮发电机中间的「白斑」（实际是水 / 燃料显示）；
  - 原版没有液体时该层完全透明，而旧 overlay 一直画白色，所以不像原版。
- 修复：
  - `DrillVisualData.Layer` 新增 `liquid` / `liquidName` / `liquidAlpha`；
  - `GeneratorVisualEditor` 对 `DrawLiquidRegion` 专用导入，记录液体层并保留 alpha；
  - `WorkshopGeneratorOverlayDrawer` 对液体层按当前液体颜色 + 液体占比动态绘制：
    - 无液体 / 空容量 → 不绘制（透明）；
    - 有水 / 燃料 → 按液体颜色与填充比例显示；
    - 支持固定 `drawLiquid` 或当前液体；
    - 旧存档 layer.name 以 `DrawLiquidRegion.` 开头也会自动按液体层处理；
  - 修正暖机层绘制顺序：`DrawWarmupRegion` 在旋涡 / cap 前后按原版顺序先绘制，
    避免 additive 橙色只染到一侧造成边缘颜色不对称；
  - 暖机层颜色 / alpha 继续使用 1.47.77 的修复。

## 1.47.77 更新（修复导入发电机暖机 / 辉光层发白：保留模板颜色与暖机透明度）

- 根因：
  - `DrawWarmupRegion`（蒸汽发电机等）原版用 `color = ff9b59` 的橙色暖机辉光
    并乘以 `build.warmup()` + sin 透明度动画；
  - 发电机通用 drawer 自动导入只导出了 region 贴图、`additive=true`，但没有保存
    drawer 的 Color；
  - `WorkshopGeneratorOverlayDrawer.drawLayer()` 每次 `Draw.color()` 重置为白色，
    且始终 alpha=1 → 橙色的暖机光圈变成白色不透明光斑。
- 修复：
  - `DrillVisualData.Phase` / `Layer` 新增 `color`（ARGB hex），`copy()` 保留；
  - 自动导入通用 drawer fallback 扫描第一个 Color 字段（`color` / `flameColor`）
    写入 layer.color；
  - DrawRegion 的 `color` 也带入 run / layer；
  - `GeneratorVisualEditor.autoImportTemplate()` 迁移旧数据：
    按 `DrawerClassName.fieldName` 对应模板 drawer 的 Color 回填 layer.color；
  - `WorkshopGeneratorOverlayDrawer` 按 layer.color 设置 Draw.color；
    Warmup 层额外按 `build.warmup()` 作为 alpha，并内置 ff9b59 回退；
  - 已有 ws-block-41 等旧数据无需重开编辑器，游戏内暖机层立即按橙色 + warmup
    透明度绘制；打开「贴图动画」后颜色会写回 Def。

## 1.47.76 更新（修复导入电力建筑贴图发白 / 不全：DrawBlurSpin overlay 双重绘制）

- 根因：
  - `DrawBlurSpin`（涡轮冷凝器 / 其他带旋转模糊的电力建筑）是双状态贴图：
    `warmup <= blurThresh` 画清晰 `region`，否则画 `blurRegion`；
  - 旧版自动导入把 `region` 放进 `run`，同时把 `blurRegion` 放进一个始终叠加的
    `blur` 层；
  - 发电机 overlay 又追加在原版 drawer 后面，造成：
    - 原版中心贴图正常绘制的同时，overlay 始终叠加 blur；
    - 导入建筑看起来整体发白、中心贴图被模糊层遮挡、部分贴图缺失；
    - 未运行时也一直显示模糊层，与右侧原版不一致。
- 修复：
  - `GeneratorVisualEditor` 的 DrawBlurSpin 自动导入改为：
    - `region` → `idle`（清晰）
    - `blurRegion` → `run`（运行 / 模糊）
    - 不再生成常驻 `blur` 层；
  - 旧存档 `ws-block-40` 等 run + blur 层数据在打开「贴图动画」时自动迁移到
    idle=region / run=blurRegion；
  - `WorkshopContent.applyGeneratorVisual()` 检测到旧版 run + blur 层且模板是
    DrawBlurSpin 时先跳过多余 overlay，避免旧数据在迁移前继续发白；
  - 保留 1.47.75 的匿名 DrawBlock 克隆修复，原版模板 region/blurRegion 保持有效。

## 1.47.75 更新（修复涡轮冷凝器匿名 DrawBlurSpin 共享导致原版中心贴图被改 error）

- 根因（通过临时日志确认）：
  - `turbine-condenser` 的 drawer 使用匿名子类 `Blocks$265$1 extends DrawBlurSpin`；
  - `WorkshopProps.deepCopy()` 之前只尝试 `v.getClass().getDeclaredConstructor()` 克隆 DrawBlock；
  - 匿名子类没有无参构造器，克隆失败后回退为**共享模板 DrawBlurSpin**；
  - 自定义副本 `Block.load()` 把它按自定义名称 `ws-block-33-rotator` 查找，得到 error，并污染了原版模板 drawer 的 `region` / `blurRegion`；
  - 所以涡轮冷凝器只有底座、没有中心旋转贴图。
- 修复：
  - `WorkshopProps.deepCopy()` 的 DrawBlock 分支沿父类链寻找第一个可用的无参构造器
    （`Blocks$265$1` → `DrawBlurSpin`），实例化后 `copyInto()` 复制匿名子类字段；
  - 每个自定义副本拥有独立 drawer，原版模板 drawer 的 `region` / `blurRegion` 不再被改写；
  - `refreshTemplateRegions()` 随后可正常复制模板旋涡 / blur 贴图；
  - 旧的 ws-block-33 在下次启动后会重新复制模板 region，中心贴图恢复；
    打开发电机「贴图动画」页还会自动补全 run / blur 层。

## 1.47.74 更新（涡轮冷凝器中心贴图 / 地形属性要求 + 状态关联反应编辑）

- 修复导入 `turbine-condenser`（涡轮冷凝器）没有中心贴图：
  - 原版使用 `DrawBlurSpin("-rotator", ...)` 绘制中心旋转贴图；
  - `GeneratorVisualEditor.autoImportTemplate()` 增加模板缺失时的
    `findContent(kind, def.template)` 回退与自定义副本 drawer 回退，正确导入
    `region` / `blurRegion` 为运行 / 附加层；
  - 旧存档仅有 `baseTexture` 的发电机视觉数据，在游戏里不再让 overlay 用纯底座
    覆盖原版动画（模板 drawer 含 DrawBlurSpin / 旋转 DrawRegion / DrawPlasma 等动画时跳过）；
  - 打开发电机「贴图动画」页时会自动补全 run / blur 层。
- 修复导入涡轮冷凝器基本属性没有地形要求：
  - `ThermalGenerator` 在基本属性显示原版地形要求：
    - `attribute`（涡轮冷凝器为 `steam`）
    - `minEfficiency` 最低地形属性总和
    - `floating` 可悬浮
  - 提示原版放置规则：`sum(floor.attributes.get(attribute)) > minEfficiency`；
  - 导入的 `PowerGenerator` 不再显示对其无效的「地形放置…」按钮。
- 状态「关联属性」扩容：
  - 原版 `burning` 与 `tarred`（焦油 / 石油）属于 `affinities` 关联而不是 `opposites` 互斥：
    - burning → tarred：`transitionDamage = 8`，穿甲伤害 + `Fx.burning` + 刷新燃烧（上限 300 刻）；
    - tarred → burning：延长燃烧时间；
  - 每条关联状态现在独立保存为 `StatusReaction`（`Def.statusReactions`）：
    - 伤害 `damage` 与是否穿甲 `pierce`；
    - 反应特效 `effect`；
    - 结果状态 `resultStatus`（可设为不改变）；
    - 时长处理 `timing`：不改变 / 累加 / 固定；
    - 固定时长 `duration` 与累加时间上限 `cap`；
  - 「关联属性」页每条关联显示伤害 / 特效 / 结果 / 时长摘要，可点「编辑效果…」打开详情；
  - `applyStatusRelations()` 会重建 `StatusEffect.transitions` 的 affinity handler，
    不再是只改 `affinities` 集合而没有实际反应；
  - 互斥关系使用原版 opposite 反应逻辑（双方互相抵消），不再与关联混淆；
  - 旧版只有关联名称的存档会自动生成默认 `StatusReaction`（默认伤害取
    `transitionDamage`、结果状态为当前状态、时长累加）。

## 1.47.73 更新（编辑界面防重置：选择器 / 预览按钮不再整页 rebuild）

- 修复内容 / 特效 / 音效选择器关闭后无条件 `rebuild()`：
  - 现在 `showContentPicker()` / `showSpecialPicker()` 关闭时只处理待处理的屏幕尺寸重建；
  - 未选中内容或取消选择不再重建整个编辑器；
  - 选择字段本身通过 `setText` 局部更新（枚举 / 特效 / 音效 / MappableContent 等）；
  - 需要增删列表 / 更新分支布局的回调仍会自行调用 `rebuild()`，但选择普通参数不再重置滚动位置、焦点和其他控件。
- 修复枚举选择器（`addFieldRow`）每次选择后调用 `rebuild()` 导致整页重置；
  - 改为只更新当前选择按钮文字。
- 修复视觉编辑器中仅切换预览项却重建整个子编辑器：
  - `BlockTextureEditor` 点击贴图槽位仅更新 ▶ 标记，不再 `rebuildSelf()`；
    预览本来每帧从 `selectedKey` 动态读取；
  - `ConveyorVisualEditor` 点击连接行 / 堆叠状态按钮仅更新按钮 ▶ 标记和预览；
  - `ConduitVisualEditor` 点击连接行 / 端盖按钮仅更新按钮 ▶ 标记和预览；
  - 保留 `rebuildSelf()` 仅用于导入 / 清除贴图 / 增删帧等确实改变列表结构的情况。
- 保持 `ContentWorkshopDialog.rebuild()` 原有 `editorScrollKey` + `keepScroll`
  机制：确实需要整页重建时仍恢复同一标签 / 内容的滚动位置。

## 1.47.72 更新（修复自定义天气加入游戏后不显示）

- 新增 `WorkshopWeather extends ParticleWeather`：
  - 原版 `Weather.isHidden()` 永远返回 `true`（所有原版天气都硬编码隐藏，
    仅作为天气事件使用），自定义副本也会被天气列表 / 规则 / 数据库过滤；
  - `WorkshopWeather.isHidden()` 返回自身的 `hidden` 字段，空白天气和所有
    `ParticleWeather` 模板导入的自定义天气都改用该类；
  - `initCustom()` 仍会把自定义天气的 `hidden` 设为 false。
- 修复导入雾 (`fog`) 等 `drawParticles=false` 的粒子天气导入纹理后不显示：
  - 原版 `fog` 只绘制噪声层，不绘制粒子；
  - `applyWeatherTexture()` 在成功应用 `Def.weatherTexture` 时会设置
    `ParticleWeather.drawParticles = true`，
    确保导入的粒子纹理实际出现在游戏里；
  - 天气外观中新增 `drawNoise`（绘制噪声层）与 `noiseColor`（噪声颜色）开关/颜色，
    可自行决定显示粒子、噪声或两者叠加。
- 已有 ws-weather-1（空白天气）和 ws-weather-2（fog 模板 + 天气纹理）
  在重新加载后都会使用 `WorkshopWeather`，重新获得可见天气 / 粒子渲染。
- 注意：`Weather.duration` 的单位是 **刻**（60 刻 = 1 秒）。ws-weather-2 存档里的
  `duration:60` 只有 1 秒，且 `WeatherState.fadeTime=240`，会被淡入截断到约 25% 透明度，
  看起来几乎不显示；基本属性标签已改为「持续时间（刻，60 刻 = 1 秒）」，
  若想持续 1 分钟请设为 3600。

## 1.47.71 更新（修复选择后显示「无」和原版天气列表为空）

- 修复所有 MappableContent / 特效 / 音效选择器选择后界面不更新的问题：
  - 原 `showContentPicker()` / `showSpecialPicker()` 先 `d.hide()`，隐藏回调里
    立刻 `rebuild()`，之后才执行 `onPick` 写入新值；
  - 结果 UI 按旧值重建，天气「状态效果」等选择框仍显示「（无）」；
  - 现在先执行 `onPick` 写值，再 `d.hide()`，随后 rebuild 显示新值；
  - 影响天气状态、物品/液体选择、燃料、生产单位、特效、音效等所有使用这两个选择器的字段。
- 修复原版天气无法导入：
  - 原版 `Weather.isHidden()` 永远返回 `true`；
  - `otherList(KIND_WEATHER)` 使用 `if(w.isHidden() && !isCustom(w)) continue;`，
    把所有原版天气都过滤掉了，原版天气浏览器为空；
  - 现在 `KIND_WEATHER` 不再按 `isHidden()` 过滤，只跳过 `null` / `removed`；
  - 原版雨、雪、沙尘暴、孢子风暴、雾、磁暴、太阳耀斑等天气重新出现在
    「原版内容」列表中，可直接导入模板并保留其原版天气效果。

## 1.47.70 更新（天气小图标 + 天气纹理导入 / 原版粒子算法说明）

- 天气「基本属性」新增天气小图标导入：
  - 复用 `Def.icon` / `setCustomIcon` / `applyCustomIcon`；
  - 支持导入 PNG、替换、移除；
  - 非建筑（天气）在加载时也会重新应用自定义图标；
  - 标签与提示按「天气小图标」显示。
- 天气「外观」新增天气纹理导入（仅 `ParticleWeather` 粒子型天气）：
  - 显示当前 `ParticleWeather.region` 预览；
  - 导入 / 替换天气 PNG，保存到 `Def.weatherTexture`；
  - 清除后回退模板 `ParticleWeather.region` 或 `particleRegion` 默认纹理；
  - 新建空白天气现在直接使用 `ParticleWeather`（默认 `particleRegion = "particle"`），
    不再是无渲染的普通 `Weather`；
  - 新增 `WorkshopContent.weatherTexture()` / `setWeatherTexture()` / `applyWeatherTexture()`；
  - 自定义天气注册 / 刷新时重新应用导入纹理。
- 天气「外观」同时显示粒子天气参数：
  - `color` / `sizeMin` / `sizeMax` / `density` / `yspeed` / `xspeed` /
    `minAlpha` / `maxAlpha` / `baseSpeed` / `useWindVector` /
    `randomParticleRotation` / `drawParticles`；
  - 这些参数直接驱动原版 `ParticleWeather.drawOver()` / `Weather.drawParticles()`。
- 原版粒子天气算法（保持原实现，不重写）：
  - `Weather.drawParticles(region, color, ...)` 先用 `rand.setSeed(0)` 确定随机序列；
  - 取相机视野矩形并扩大 `sizeMax * 1.5`，总粒子数 `total = 视野面积 / density × intensity`；
  - 每个粒子随机取缩放、尺寸、位置、alpha（以及可选随机旋转）；
  - 位置按 `windx/windy * Time.time` 平移、x 方向加 sin 摆动，
    再对相机矩形取模回绕，只绘制与相机重叠的粒子；
  - 最终 `Draw.rect(region, x, y, size, size, rotation)` 绘制方形纹理；
  - `RainWeather` 不同：雨线用 `Weather.drawRain` 画线（不是单张纹理），
    水花用 `splashes[]` 数组；因此本版天气纹理导入针对 `ParticleWeather`（雪 / 沙尘 / 孢子 / 雾等）。

## 1.47.69 更新（状态关联属性 / 物资图标 / 其他自定义外观页）

- 状态编辑新增「关联属性」标签页（位于基本属性旁）：
  - `affinities` 关联状态列表：图标、名称、移除、添加关联状态；
  - `opposites` 互斥状态列表：图标、名称、移除、添加互斥状态；
    - 例如燃烧与石油可以设为互斥；
  - 关联 / 互斥列表可添加、删除；列表中的自定义状态可直接点「编辑」跳转；
  - `transitionDamage` 关联转化伤害可直接编辑；
  - 新增 `Def.statusAffinities` / `Def.statusOpposites` 持久化（内容名称列表）；
  - 新增 `WorkshopContent.statusRelations()` / `setStatusRelations()` /
    `applyStatusRelations()`；加载自定义状态时恢复这些关联 / 互斥关系。
- 物资编辑「基本属性」新增物资小图标 / 贴图导入：
  - 复用自定义图标系统（`Def.icon` + `WorkshopContent.setCustomIcon`）；
  - 支持导入 PNG、替换、移除，显示在物品列表、库存、需求等位置；
  - 非建筑自定义内容的图标会在加载时重新应用（之前只对建筑应用）；
  - `restoreDefaultIcon()` 支持回退原版物资 / 非建筑模板图标。
- 其他自定义（状态 / 物资 / 液体 / 天气）新增独立「外观」标签页（与基本属性同级）：
  - 状态：`color` / `effect` / `applyEffect` / `applyColor` / `effectChance` /
    `parentizeEffect` / `parentizeApplyEffect` / `applyExtend` / `outline`；
  - 物资：`color` / `frames` / `transitionFrames` / `frameTime`；
    - 小图标导入保留在基本属性（按要求），外观页显示颜色与动画外观；
  - 液体：`color` / `gasColor` / `barColor` / `lightColor` / `particleEffect` /
    `particleSpacing` / `vaporEffect` / `effect`；
  - 天气：`sound` / `soundVol` / `soundVolMin` / `soundVolOscMag` /
    `soundVolOscScl` / `opacityMultiplier`；
  - 基本属性中已移除这些外观字段（保留伤害 / 倍率 / 状态 / 玩法数值）。

## 1.47.68 更新（开放「其他自定义」内的全部子项）

- 取消 `isResearchLocked()` 对 `MODE_OTHER` 的限制：
  - 原逻辑：`MODE_OTHER` 中只有「自定义科技树」可点击，其余子项显示黄黑条纹和「研究中，未完成」；
  - 现在所有子项都直接开放：
    - 状态（StatusEffect）
    - 天气（Weather）
    - 物资（Item）
    - 液体（Liquid）
    - 游戏机制（Mechanics）
    - 自定义科技树（Tech Tree）
- 类别选择页不再显示研究锁定条纹 / 锁定标签，子项可以直接单击选中并进入自定义列表；
- `showResearchLocked()` 保留作为兼容空操作，实际不会再触发。
- 自定义单位的直通列表（1.47.67）保持不变。

## 1.47.67 更新（自定义单位导航重做：删除「兵种」子项、重命名并直达单位列表）

- 所有用户可见的「自定义兵种」统一改名为 **「自定义单位」**：
  - 主菜单入口：自定义兵种 → 自定义单位；
  - 对话框标题、副标题、单位列表标题、新建按钮、提示文案；
  - 兵工厂生产计划 / 模板浏览器等相关「兵种」文案同步改为「单位」；
  - 模组内与单位有关的 `兵种` 字样在 `ContentWorkshopDialog` / `PlanetForgeMod` 中统一替换。
- 删除自定义单位的类别选择层级：
  - 原来 `MODE_UNIT` 先进入「自定义单位类别选择」页，再显示唯一的子项 **「单位」** 才能进入列表；
  - 现在 `selectableCategoryKeys()` / `selectableCategoryNames()` 对 `MODE_UNIT` 返回空数组，
    不再生成「单位」子项；
  - `ContentWorkshopDialog` 构造时 `MODE_UNIT` 直接 `page = PAGE_ITEMS`；
  - `rebuild()` 若 `MODE_UNIT` 意外处于 `PAGE_CATEGORY` 会自动重定向到 `PAGE_ITEMS`；
  - 在单位列表中返回（Back）时，因为已无上层类别页，直接隐藏对话框返回主菜单；
  - 编辑单位后返回仍回到单位列表。
- 结果：点击主菜单 **「自定义单位」** 直接进入自定义单位列表，不再看到「单位」子项类别页。

## 1.47.66 更新（修复导入门/墙等被错误创建成 ItemTurret，导致仍显示炮塔编辑器）

- 根因：原版许多防御建筑是匿名子类（例如 `Blocks$NNN` 继承 Door / Wall）；
  `WorkshopContent.newContent()` 直接反射 `template.getClass().getDeclaredConstructor(String.class)`
  失败后回退成 `new ItemTurret(id)`。
  - 于是 ws-block-37（door-large）、ws-block-38（reinforced-surge-wall-large）虽然字段从墙/门复制，
    但实际运行时类是 `ItemTurret`；
  - `isDefenseMechanism()` 明确排除 `Turret`，因此 1.47.64/1.47.65 的防御编辑分支从未进入；
  - 界面仍然显示「弹药列表 / 冷却液」和炮塔贴图动画编辑器。
- 新增 `instantiateTemplateSuperclass()`：
  - 匿名子类构造失败时，沿父类链寻找第一个带 `(String name)` 构造器的具体 Content 类；
    - `Blocks$NNN extends Door` → `new Door(id)`；
    - `Blocks$NNN extends Wall` → `new Wall(id)`；
    - 力场 / 修复 / 超速 / 雷达 / 护盾墙等匿名子类同理；
  - 找不到父类构造器才继续使用原来的按 kind 回退。
- 修复后已有的 ws-block-37 / ws-block-38 会在下一次加载时重建为真正的 Door / Wall，
  进入 1.47.64/1.47.65 新增的防御专用基本属性与功能编辑器（不再显示弹药 / 冷却液）。

## 1.47.65 更新（防御项「基本属性」同步重制为简单防御界面）

- 上一版只重制了防御项的「功能」页；本版同时重制「基本属性」页：
  - `buildBlockBasic()` 检测到 `WorkshopContent.isDefenseMechanism(selected)` 后直接调用
    `buildDefenseBasic()`，不再进入通用炮塔/物品式 Basic；
  - 只保留名称 / 图标 / 描述 / 自定义分类以及防御基础：
    - 生命值 / 护甲 / 尺寸 / 建造时间 / 建造需求 / 分类 / 可见性；
    - 实体阻挡 / 可摧毁 / 需要更新；
  - Wall / Door（Door 继承 Wall）显示墙体防御：
    - 闪电概率 / 闪电伤害 / 闪电长度 / 弹开概率 / 受击闪光 / 自动贴图拼接；
  - 力场 / 修复 / 超速 / 护盾墙 / 修复炮塔 / 建造炮塔等能力
    通过 `buildBlockCapabilitySections()` 直接显示在 Basic 中；
  - 隐藏了墙 / 门不适用的物品容量、液体容量、可旋转、可配置等通用炮塔式开关。
- 之前的「功能」页防御编辑仍保留：
  - 简化防御基础参数；
  - BlockGroup.walls / projectors / 非 Turret 防御炮塔检查；
  - 原版能力参数。

## 1.47.64 更新（自定义防御项独立编辑界面：按游戏内 BlockGroup 检查）

- 新增 `WorkshopContent.isDefenseMechanism()`：
  - 按游戏内 `BlockGroup.walls` / `BlockGroup.projectors` 识别防御机制；
  - 额外识别 `BlockGroup.turrets` 中不是 `Turret` 的特殊防御建筑
    （`RepairTurret` / `BuildTurret` 等）；
  - 排除 `CoreBlock` 和真正的炮塔 `Turret`（炮塔仍使用原有炮塔弹药编辑）。
- 新增 `buildDefenseMechanismEditor()`：
  - 防御基础：生命值 / 护甲 / 建造时间 / 可摧毁 / 实体阻挡；
  - `Wall` 墙体专属：
    - 闪电概率 `lightningChance` / 闪电伤害 `lightningDamage` / 闪电长度；
    - 子弹弹开概率 `chanceDeflect`；
    - 受击闪光 `flashHit`；
    - 自动贴图拼接 `autotile`；
  - 之后自动接入原版能力编辑：
    - `ForceProjector` 力场；
    - `MendProjector` 修复场；
    - `OverdriveProjector` 超速；
    - `ShieldWall` 护盾墙；
    - `RepairTurret` / `RepairTower` 修复；
    - `BuildTurret` 建造；
    - `Radar` / `BaseShield` 等防御能力。
- 防御项的「功能」页不再进入通用炮塔式字段，也不再掉落成只有 `update` 的空白页；
  界面会直接围绕防御 / 护盾 / 修复 / 超速等简单防御机制展示。

## 1.47.63 更新（贴图编辑页缩略图/按钮布局修复）

- 修复 `BlockTextureEditor` 截图中按钮被大缩略图挡住的问题：
  - 不再用 `TextureRegionDrawable` 作为按钮的 icon（会按原贴图尺寸绘制，覆盖「替换」按钮）；
  - 改为独立的 32×32 缩略图单元格，`Image.setScaling(Scaling.fit)` 自动等比缩放；
  - 「导入 / 替换」按钮改为纯文本按钮，固定宽度 80，不再被贴图遮挡；
  - 预览仍然保留大图。
- 同样修复 `ConveyorVisualEditor` 帧按钮 / 堆叠贴图按钮，
  `ConduitVisualEditor` 顶部 / 底部 / cap 贴图按钮的大贴图 icon 挡住按钮问题；
  这些按钮改为纯文本按钮，不再按贴图原始像素大小绘制 icon。

## 1.47.62 更新（原版发电机也可编辑输入输出）

- 将 `FactoryIoData` 输入输出编辑从 `GenericCrafter` 扩展到非 `WorkshopGenerator` 的
  `PowerGenerator` 模板（导入的涡轮发电机、冲击反应堆、热能发电机等）：
  - 读取 `consumeBuilder` 中的 `ConsumeItems` / `ConsumeLiquid` / `ConsumeLiquids`；
  - 读取 `outputItems` / `outputItem` / `outputLiquids` / `outputLiquid`（反射兼容）；
  - 「功能」页先显示现有基础发电参数，再显示：
    - 物品输入列表与数量；
    - 液体输入列表与每帧消耗；
    - 物品 / 液体输出列表与产量；
  - `applyFactoryIo()` 会重建简单输入 consumer、写回输出字段与 `outputsLiquid` /
    `hasItems` / `hasLiquids`，保留 `ConsumePower`、`ConsumeItemFilter` 等模板能力；
  - 自定义 `WorkshopGenerator` 继续使用自己的多燃料 / 发电输出系统，不被通用 IO 覆盖。
- 发电系统相关设置：
  - `WorkshopGenerator` 的 `itemFullEfficiency` / `multiFuelTogether` / `itemFullPower` /
    `startTime` / `startPower` 已从基本属性移入「功能」页；
  - 功能页末尾新增「发电输出」`powerProduction` 编辑。

## 1.47.61 更新（发电系统移入功能页 + 原版功能建筑能力编辑）

- 发电机系统从基本属性移到「功能」页：
  - 原基本属性中的「发电机启动与效率」整体移入 `buildGeneratorFuel()`；
  - `itemFullEfficiency` / `multiFuelTogether` / `itemFullPower` / `startTime` / `startPower` 现在位于功能页；
  - 保留功能页中的太阳能、多燃料、燃料消耗等编辑；
  - 新增「发电输出」栏，可直接编辑 `powerProduction`。
- 新增 `buildBlockCapabilitySections()`：根据建筑类型显示原版功能能力参数：
  - **核心功能** `CoreBlock`：
    - `isFirstTier` / `allowSpawn` / `requiresCoreZone` / `incinerateNonBuildable`；
    - `itemCapacity` / `unitCap` / `thrusterLength` / `thrusterOffset` /
      `landDuration` / `landZoomFrom` / `landZoomTo` / `captureInvicibility`；
    - `unitType` 核心单位类型选择。
  - **超速功能** `OverdriveProjector`：
    - `reload` / `range` / `speedBoost` / `speedBoostPhase` / `useTime` /
      `phaseRangeBoost` / `hasBoost`。
  - **修复 / 修复场功能** `MendProjector`：
    - `reload` / `range` / `healPercent` / `phaseBoost` / `phaseRangeBoost` / `useTime`。
  - **力场功能** `ForceProjector`：
    - `radius` / `sides` / `shieldHealth` / `shieldRotation` /
      `cooldownNormal` / `cooldownLiquid` / `cooldownBrokenBase` /
      `phaseUseTime` / `phaseRadiusBoost` / `phaseShieldBoost` /
      `coolantConsumption` / `consumeCoolant`。
  - **护盾 / 护盾墙功能** `BaseShield`、`ShieldWall`：
    - `radius` / `sides`；`shieldHealth` / `breakCooldown` / `regenSpeed`。
  - **修复炮塔 / 修复塔功能** `RepairTurret`、`RepairTower`：
    - `repairRadius` / `repairSpeed` / `length` / `beamWidth` / `acceptCoolant` / `coolantUse`；
    - `range` / `healAmount` / `circleSpeed`。
  - **建造功能** `BuildTurret`：
    - `buildSpeed` / `range` / `rotateSpeed` / `targetInterval`。
  - **雷达功能** `Radar`：
    - `discoveryTime` / `rotateSpeed`。
  - **逻辑功能** `LogicBlock`：
    - `instructionsPerTick` / `maxInstructionsPerTick` / `maxInstructionScale` / `range`。
  - 其他储存功能 `StorageBlock`：`itemCapacity`。
- 能力编辑只在对应原版 / 导入模板建筑上出现，避免把无关参数混进普通建筑；
  通用建筑仍保留上一版的通用功能字段和“至少有一个可编辑项”的兜底。

## 1.47.60 更新（修复导入兵工厂仍使用原版计划 / 原版单位资源）

- 根因：导入兵工厂（`UnitFactory`）的自定义副本虽然修改了自身的 `plans`，
  但构造函数 / 模板复制得到的 **Config 回调和 `ConsumeItemDynamic` 消费者**
  仍然闭包引用了**原版模板的 `plans`**：
  - 游戏内切换兵种时，整数 Config 回调会用原版模板的 `plans.size` 校验自定义计划索引，
    超出后把 `currentPlan` 设为 `-1`；
  - 生产资源校验 `ConsumeItemDynamic` 也一直在读取原版模板的 `plans.requirements`。
- 新增 `WorkshopContent.rebindUnitFactory(Content)`：
  - 重新绑定 `config(Integer.class)`、`config(UnitType.class)`、`config(UnitCommand.class)`、`configClear()`；
    所有回调和容器都引用自定义 `factory.plans` / `factory.configurable`；
  - 移除旧的 `ConsumeItemDynamic`，新增引用自定义 `factory.plans` 的新消费者；
  - 调用 `reinitializeConsumers()` 和 `initCapacities()`；
  - 多个计划时 `configurable=true`，单个计划关闭自动选择。
- 调用点：
  - `applyPlans()` 保存 / 应用计划覆盖后立即 `rebindUnitFactory()`；
  - `refreshAllCustom()` / `registerRuntime()` 对每个自定义 UnitFactory 重新绑定；
  - 编辑计划后 `recordFactoryPlans()` 也重新绑定并保存。
- 修复后：
  - 游戏内切换自定义兵种计划会实际生效；
  - 兵工厂会按自定义计划的 `requirements` 接收并消耗自定义兵种资源；
  - 不再继续使用原版模板兵工厂的资源和计划。

## 1.47.59 更新（工厂物品/液体输入输出编辑 + 多计划兵工厂自动开启游戏内选择）

- 新增 `FactoryIoData` / `FactoryStack`：
  - 保存 `inputItems` / `inputLiquids` / `outputItems` / `outputLiquids`；
  - 存入 `Def.factoryIo`。
- GenericCrafter（含各工厂 / 分离器 / 混合器类子类）的「功能」页新增：
  - 制作效率：`craftTime`（制作时间越小效率越高）；
  - 物品输入列表：物品图标、每批消耗量、移除、添加物品输入；
  - 液体输入列表：液体图标、每帧消耗量、移除、添加液体输入；
  - 物品输出列表：每次制作产量、移除、添加物品输出；
  - 液体输出列表：每帧产量、移除、添加液体输出。
- `applyFactoryIo()`：
  - 清理旧的 `ConsumeItems` / `ConsumeLiquid` / `ConsumeLiquids`；
  - 按新列表重建 `consumeItems` / `consumeLiquids` 并 `reinitializeConsumers()`；
  - 写回 `GenericCrafter.outputItems` / `outputItem` / `outputLiquids` / `outputLiquid`；
  - 同步 `outputsLiquid` / `hasItems` / `hasLiquids` / `liquidOutputDirections`；
  - 游戏载入时 `ensureFactoryIoDefaults()` 会从模板现有 consumer/output 提取可编辑列表并应用。
- 兵工厂（UnitFactory）：
  - 多个生产计划时自动设置 `configurable = true`，游戏内自动开放单位选择菜单（如空军工厂选星辉 / 独影）；
  - 单个计划时关闭该自动选择；
  - `recordFactoryPlans()` 与 `applyPlans()` 都会调用 `initCapacities()` 同步新计划所需物品容量；
  - 「功能」页新增提示显示当前是否已开启游戏内单位选择菜单。

## 1.47.58 更新（所有建筑的「功能」页均可编辑）

- 审计 `buildBlockFunctionTab()` 的所有分支，补齐没有弹药 / 子弹 / 冷却液分支的建筑：
  - 新增通用功能编辑 `buildGenericBlockFunction()`；
  - 不再仅显示「该建筑没有功能项」，保证任何自定义建筑的「功能」页至少有一个可编辑控件。
- 按类型提供专门功能参数：
  - Conveyor：`speed` / `displayedSpeed` / `pushUnits` / `itemCapacity`；
  - StackConveyor：`speed` / `itemCapacity` / `recharge` / `baseEfficiency` / `outputRouter`；
  - ItemBridge / BufferedItemBridge / LiquidBridge：`range` / `transportTime` / `speed` / `itemCapacity` / `bufferCapacity` / `linkSameType` / `noAcceptDisabled`；
  - Junction：`speed` / `capacity` / `displayedSpeed`；
  - OverflowGate：`speed` / `invert`；
  - Conduit：`leaks` / `padCorners` / `liquidCapacity`；
  - LiquidRouter：`liquidCapacity` / `liquidPadding`；
  - LiquidJunction：`liquidCapacity`；
  - Battery：`consPower.capacity` 储能容量；
  - BeamNode：`range` / `laserWidth` / `pulseScl`；
  - PowerNode：`laserRange` / `maxNodes` / `autolink` / `drawRange` / `sameBlockConnection`。
- 其他建筑使用通用参数回退：
  - `craftTime` / `itemCapacity` / `liquidCapacity` / `speed` / `range` / `reload` / `updateEffectChance`（只显示存在的字段）；
  - 如果一个字段都不存在，则提供 `update`（需要更新逻辑）开关，仍保证可编辑。
- 保留原有专门功能页：
  - 钻机 → 强化液体；
  - 发电建筑 → 燃料 / 太阳能 / 启动 / 基础发电参数；
  - 单位工厂 → 生产计划；
  - 炮塔 / 发射器 → 弹药列表 / 射出子弹 / 冷却液。

## 1.47.57 更新（自定义建筑「弹药 / 兵种」标签统一改为「功能」并重构）

- 自定义建筑编辑器第二个标签页统一改名为 **「功能」**（字面名称），不再按建筑类型显示
  「弹药 / 兵种」「液体编辑」「发电项」等不同名称；
  - 单位编辑器的「武器」标签保持不变。
- 重写 `buildBlockAmmo()` 为清晰的 `buildBlockFunctionTab()` 分发器：
  - 钻机 → `buildDrillInputs()`
  - `WorkshopGenerator` → `buildGeneratorFuel()`
  - 其他 `PowerGenerator` → `buildGenericGeneratorInfo()`
  - `UnitFactory` → `buildFactoryPlans()` 后直接返回（不再重复显示弹药说明）
  - 炮塔 / 发射器 → 弹药列表、射出子弹、冷却液；
  - 其他建筑 → 明确提示「没有弹药、子弹或冷却液等功能项」。
- 拆分旧的大方法：
  - `buildBlockAmmoList()`：弹药条目列表 + 电力装填 + 添加弹药；
  - `buildBlockShootTypeSection()`：射出子弹编辑；
  - `buildTurretCoolantSection()` 保留；
  - 只有确实存在弹药 / 射出子弹时才显示底部编辑说明。
- 标签页 key 由 `ammo` 改为 `function`（单位仍用 `ammo` / 武器）；
  所有硬编码的「弹药 / 兵种」「液体编辑」提示文案同步改为「功能」。

## 1.47.56 更新（涡轮冷凝器 DrawBlurSpin 动画自动导入、旧数据补全与预览放大）

- 新增 `DrawBlurSpin` 专用导入：
  - `region` → 运行贴图，旋转速度 `rotateSpeed * 60`；
  - `blurRegion` → 附加层（同样带旋转速度）；
  - 修复 `turbine-condenser`（涡轮冷凝器 / 原版涡轮发电机系列）只导入底座、
    没有叶片动画的问题。
- 修复旧版 1.47.54/1.47.55 已保存的「只有底座」视觉数据：
  - `autoImportTemplate()` 不再只要 `hasAnyTexture()` 就跳过；
  - 如果只有底座、没有 idle/run 且没有附加层，就继续从模板补全 drawer 动画；
  - 已有完整 phase 或 layers 的用户数据不会被重新覆盖。
- 修复「展示面有点小」：
  - 发电机动画预览的适配比例不再强制上限 1；
  - 现在允许放大底图 / phase 到预览区约 70%×75%；
  - 计算 maxDim 时也把底座贴图尺寸算入，保证不同尺寸模板都能较大显示。
- 通用 drawer 回退仍保留：DrawWarmupRegion / DrawGlowRegion / DrawFlame / DrawFade /
  DrawSoftParticles / DrawFrames 等都会导出为附加层。

## 1.47.55 更新（发电机模板动画导入兼容更多 DrawBlock）

- `GeneratorVisualEditor.autoImportTemplate()` 扩展兼容：
  - `DrawRegion`：旋转的导入为 run；其余导入为附加层；
  - `DrawPlasma`：regions[] 与 `top` 导入为 additive 附加层；
  - 新增通用 fallback：递归 `DrawMulti.drawers[]` 后，对其余任意 `DrawBlock`
    （`DrawWarmupRegion`、`DrawGlowRegion`、`DrawFlame`、`DrawFade`、
    `DrawSoftParticles`、`DrawFrames` 等）扫描 `TextureRegion` 与
    `TextureRegion[]` 字段并导出为附加层；
  - 类名包含 Glow / Flame / Warmup 的通用层自动标记 `additive`；
    层名使用 `SimpleDrawerName.fieldName` 便于识别。
  - `DrawFrames.regions[]` 的每一帧也都会被导出（避免某个模板贴图缺失）。
- 原版发电机 / 涡轮发电机 / 冲击反应堆导入后，如果视觉数据为空，
  会自动按上述规则填充底板、运行和附加层，不再出现空白或只导入一部分贴图。

## 1.47.54 更新（发电机贴图动画自动导入原版 drawer 动画）

- `GeneratorVisualEditor` 新增 `autoImportTemplate()`：
  - 打开发电机「贴图动画」时，如果 `Def.generatorVisual` 还没有贴图，
    从导入模板的 `Block.region` / `drawer` 自动导出原版动画到 `workshop-textures`；
  - 底座：模板 `region`；
  - 旋转动画：`DrawRegion`（例如 steamGenerator 的 turbine）导入为 run 贴图，
    并换算 `spinSpeed = rotateSpeed * 60`，保留偏移；
  - 其他 `DrawRegion` 导入为附加层；
  - `DrawPlasma.regions[]` 导入为 additive 附加层；
  - 使用与钻机编辑器相同的自动填充行为，不再是空白页面。
- 原版模板贴图自动填充后，页面中的底座 / 待机 / 运行 / 附加层会显示缩略图与实时预览；
  切换标签时通过 draft 自动保存并安装 overlay。

## 1.47.53 更新（修复导入原版发电机动画丢失：独立克隆 drawer）

- 根因：
  - `WorkshopProps.copyFields()` 之前把 `DrawBlock` 当作共享对象直接赋给自定义副本；
  - 导入原版发电机时，自定义副本与原版模板共用同一个 `drawer`；
  - `registerRuntime()` 对自定义副本执行 `Block.load()` 时，会再次调用
    `PowerGenerator.drawer.load(this)`，用自定义名称 `ws-block-XX-turbine`
    去 `Core.atlas.find(...)`；
  - 查找失败会把**共享的模板 drawer** 区域改写成 error，
    导致涡轮发电机、冲击反应堆等原版动画消失，并且原版模板抽屉也被污染。
- 修复：
  - `copyFields()` 不再共享 `DrawBlock`，而是通过无参构造器实例化同类型 drawer 并递归 `copyInto()`；
  - `deepCopy()` 支持克隆 `DrawBlock` 及其嵌套的 `DrawMulti.drawers[]`；
  - 克隆失败时才回退共享（例如没有无参构造器的第三方 drawer）。
- 之后加载流程：
  - 自定义副本的 drawer 独立，`Block.load()` 只会改自己的 region；
  - `refreshTemplateRegions()` 再通过 `copyDrawerRegions()` 把原版模板
    drawer 的 direct / array `TextureRegion` 复制回来；
  - 涡轮发电机、冲击反应堆的原版 `DrawRegion` / `DrawPlasma` 动画恢复运行；
  - 同时 `WorkshopContent.textureSlots()` 也能看到完整的 drawer 贴图。
- 生成的发电机贴图动画 overlay 仍只在 `Def.generatorVisual` 有自定义贴图时追加，
  不干扰原版模板动画。

## 1.47.52 更新（发电机贴图动画改为钻机风格的 底座 / 待机 / 运行 / 附加层）

- 发电建筑（所有自定义 `PowerGenerator`）新增钻机风格「贴图动画」页，替换通用贴图槽列表：
  - 静态底座（可选）；
  - 待机阶段（idle）：帧数 / 列数 / 帧率 / 偏移 / 缩放；
  - 运行阶段（run）：帧数 / 列数 / 帧率 / 偏移 / 缩放 / 旋转速度；
  - 可添加多个「附加贴图」层（帧数 / 列数 / 帧率 / 偏移 / 缩放 / 旋转速度 / 叠加发光 / 移除）；
  - 顶部实时预览，可切换「待机 / 运行」；
  - 大贴图预览自动缩放以适配窗口。
- 新增 `WorkshopGeneratorOverlayDrawer`：
  - 作为 `DrawBlock` 追加到原发电机 `drawer` 之后（`DrawMulti(原drawer, overlay)`）；
  - `build.warmup() > 0.05` 时播放运行贴图，否则播放待机贴图；
  - 绘制底座、阶段帧（含帧率 / 旋转）和始终叠加层（支持 additive）；
  - 保留原版发电机原有 drawer 动画（涡轮 / 等离子等），自定义层叠加在上方。
- 数据保存：
  - 新增 `Def.generatorVisual`（复用 `DrillVisualData` 结构）；
  - `saveGeneratorVisualData()` 自动保存并在加载时 `applyGeneratorVisual()` 安装 overlay；
  - 切换标签 / 返回时自动提交草稿。
- 导入 / 原版发电机仍可用「发电项」编辑基础参数，同时通过新的「贴图动画」页编辑自定义动画层。
- 通用「贴图编辑」页继续服务于物品块 / 桥 / 电池节点等其它自定义建筑。

## 1.47.51 更新（非消耗发电建筑的基础编辑、贴图项去重与过滤）

- 扩展原版 / 模板发电建筑「发电项」的可编辑基础参数：
  - `powerProduction`（已有）；
  - `itemDuration`（ConsumeGenerator / ImpactReactor）；
  - `warmupSpeed`（反应堆 / 发电机）；
  - `minEfficiency`（ThermalGenerator 系列）；
  - `displayEfficiencyScale`（ThermalGenerator 系列）；
  - SolarGenerator 额外显示昼夜光照提示。
- 修复贴图项重复堆叠 / 超出 UI：
  - 不再把由 `ContentLoader` 生成的巨型数组
    `teamRegions[...]`、`variantRegions[...]`、`variantShadowRegions[...]`
    与 `teamRegion` / `customShadowRegion` 自动列为可编辑贴图；
  - 这些字段既不是动画贴图，也会产生几十个重复项把列表撑长；
  - `textureSlots()` 增加按 key 去重，重复 key 只保留一个；
  - 过滤后 turbine / impact reactor 的 drawer 贴图项会紧接在 region 后显示，
    不再被 `teamRegions[67]...` 长列表淹没。
- 大贴图缩略图仍使用 24×24 的最小尺寸限制，避免撑破 UI。

## 1.47.50 更新（导入发电机可编辑发电项、贴图 UI 修复、drawer 数组贴图）

- 修复导入的冲击反应堆 / 原版发电机「发电项」无法编辑：
  - `buildGenericGeneratorInfo()` 现在提供可编辑控件：
    - `powerProduction` 发电量（每帧）；
    - `itemDuration` 每份燃料持续时间（帧）；
    - `warmupSpeed` 启动暖机速度；
  - 不再只显示只读文本。
- 修复发电机 drawer 的数组贴图未显示 / 未编辑：
  - `DrawPlasma.regions` 这类 `TextureRegion[]` 现在会：
    - 在 `refreshTemplateRegions()` 中从模板 drawer 递归复制；
    - 被 `WorkshopContent.textureSlots()` 收集为可编辑槽位；
    - key 形如 `drawer.1.regions[0]`；
    - 自动导出到 `workshop-textures`；
    - 在 `applyBlockTextures()` 写回数组元素。
  - `TextureSlot` 增加数组索引支持，并支持读取/写入数组元素。
- 修复贴图编辑页排版问题：
  - 标题、提示、空槽位提示改为 `growX()`，避免被挤成窄列竖向换行；
  - 预览区域继续使用 `min(width,height)` 适配，防止大贴图溢出。
- 修复大贴图缩略图撑破 UI：
  - `BlockTextureEditor`、`ConveyorVisualEditor`、`ConduitVisualEditor` 的缩略图 `TextureRegionDrawable` 统一设置 `minWidth=24 / minHeight=24`；
  - 大尺寸 PNG 只缩放显示，不再把按钮 / 行撑到超出界面。

## 1.47.49 更新（地形放置弹窗、发电机 drawer 贴图动画、发电项标签修复）

- 基本属性新增「地形放置…」按钮（弹出编辑器）：
  - 可逐条添加地形规则：选择地形（Floor）、效率倍率、是否「必须在此地形上」；
  - 规则保存到 `Def.terrainRules`，通过 `WorkshopContent.terrainRules()` / `setTerrainRules()` 管理；
  - `WorkshopGenerator`：
    - `canPlaceOn()`：存在必须规则时只有建筑覆盖范围内包含匹配地形才允许放置；
    - 发电 / 太阳能输出乘以匹配地形的效率倍率（多规则取最大值）；
    - 与地热发电机类似的地形效率编辑。

- 修复导入的原版发电机（涡轮发电机 / 冲击反应堆等）贴图动画缺失：
  - `refreshTemplateRegions()` 现在除复制 Block 直接字段之外，还递归复制
    `drawer`（`PowerGenerator.drawer` / `Battery.drawer` 等）中的 `TextureRegion` 字段；
  - 支持 `DrawMulti.drawers[]` 的递归复制；
  - 导入的 `steam-generator` / `impact-reactor` 模板副本的
    `DrawRegion`、`DrawPlasma`、`DrawWarmupRegion` 等内部贴图会使用原版模板贴图；
  - 旋转动画（如 steamGenerator `-turbine` 的 `rotateSpeed`）由原 drawer 保留并运行。

- 通用「贴图编辑」页现在也列出并编辑 generator drawer 内的贴图：
  - 新增 `WorkshopContent.TextureSlot` 与 `textureSlots(Block)`；
  - 直接字段 key 如 `region`；drawer 内字段 key 如 `drawer.2.region`；
  - `BlockTextureEditor` 显示所有直接字段 + drawer 递归贴图（如 turbine / cap / plasma / bottom）；
  - `ensureBlockTextureDefaults()` 会把 drawer 贴图也自动导出到 `workshop-textures`；
  - `applyBlockTextures()` 按同一 key 写回 Block 与 drawer 的 `TextureRegion`；
  - 可用于涡轮发电机、冲击反应堆等带 `DrawMulti` 动画的建筑。

- 修复「发电项」标签名：
  - 所有 `PowerGenerator` 类型（包括原版模板副本和新创建发电建筑）的「弹药 / 兵种」标签统一显示为「发电项」；
  - 原版模板发电建筑会显示发电项基础信息（powerProduction / itemDuration），
    并提示完整多燃料编辑在「新建 → 发电建筑」的 WorkshopGenerator 中。

## 1.47.48 更新（发电机「发电项」、新建多燃料、多燃料同时发电、物品全发电）

- 发电建筑编辑页的「弹药 / 兵种」标签改名为「发电项」。
- 发电项内的燃料 UI 改为多燃料列表：
  - 顶部提供「新建燃料」按钮；
  - 每条燃料可选「物品…」或「液体…」；
  - 每条燃料独立设置：
    - 每次消耗（物品） / 每帧消耗（液体）`amount`；
    - 持续时间（帧）`duration`；
    - 该燃料发电量（每帧）`power`；
  - 可单独移除燃料；
  - 列表保存于 `Def.generatorFuels`，通过 `WorkshopContent.generatorFuels()` / `setGeneratorFuels()` 管理。
- 新增 `WorkshopGenerator` 自定义燃料状态机：
  - 普通模式：从可用燃料中随机选择一个类型持续燃烧；输出该类型 `power`；
  - 开启「容器内物品不同种类一起发电」：
    - 所有当前可用的物品 / 液体燃料同时燃烧；
    - 输出为各活跃燃料 `power` 之和；
    - 例如钍 200 + 煤 50 → 同时输出 250。
  - 开启「物品全发电」：
    - 容器内每个物品独立计时并行燃烧；
    - 输出 = `该燃料 power × 当前物品数量`；
    - 消耗按 `count × delta / duration` 累积，20 个物品 / 20 秒会表现为 20 秒消耗 20 个；
    - 例：硫化物 power=1000、容量 20、duration=20 秒、满仓时输出 20000。
  - 物品 / 液体输入只接受燃料列表中列出的类型（`itemFilter` / `liquidFilter` 按燃料列表填充）。
  - 保留原有：
    - 太阳能模式（最小 / 最大发电）；
    - 启动时间；
    - 启动电力需求（ConsumePower）；
    - 物品是否单算（物品填充比例影响效率）。
- 基本属性发电建筑部分新增两个开关：
  - `容器内物品不同种类一起发电` → `multiFuelTogether`；
  - `物品全发电` → `itemFullPower`。
- 旧版单燃料字段 `fuelItem` / `fuelLiquid` 仍保留并会在首次应用时迁移为一条 `GeneratorFuel` 记录。

## 1.47.47 更新（电力分类「新建」加入发电建筑 / 电池与连接）

- 电力分类「新建」新增类型选择框：
  - `发电建筑` → `WorkshopGenerator extends ConsumeGenerator`：
    - 默认 2x2、生命 160、建造时间 80、需求 30 材料；
    - 默认 `powerProduction=60`、`itemDuration=120`、`itemCapacity=10`、`fuelItem="coal"`；
    - 模板使用 `Blocks.combustionGenerator`。
  - `电池与连接` → `WorkshopPowerJoint extends PowerNode`：
    - 默认 1x1、生命 50、建造时间 30、需求 3 材料；
    - `laserRange=6`、`maxNodes=3`、`autolink=true`、`storePower=false`、`storageCapacity=4000`；
    - 模板使用 `Blocks.powerNode`。

- 发电建筑「弹药 / 兵种」页改为 `buildGeneratorFuel()`：
  - 可切换 `太阳能模式`：
    - 开启后无物品 / 液体燃料；
    - 可编辑 `solarMinPower`（夜晚最小发电）与 `powerProduction`（白天最大发电）；
    - 输出跟随原版昼夜光照系数在最小值 / 最大值之间插值。
  - 非太阳能模式：
    - 选择消耗物品 `fuelItem`、每次消耗数量 `fuelItemAmount`、每份持续时间 `itemDuration`；
    - 选择消耗液体 `fuelLiquid` 与每帧消耗量 `fuelLiquidAmount`；
    - 可编辑 `powerProduction` 发电量；
    - `applyGeneratorConfig()` 会清理旧燃料 consumer 并添加新的 `ConsumeItems` / `ConsumeLiquid`，然后 `reinitializeConsumers()`。
  - 基本属性新增「发电机启动与效率」：
    - `物品是否单算` → `itemFullEfficiency`：开启后发电效率乘以物品栏填充比例（`items.total()/itemCapacity`）；
    - `启动时间（秒）` → `startTime`：输出从 0 按设定秒数上升到满；
    - `启动电力需求` → `startPower`：作为 `ConsumePower` 加入，需要电网供电启动。

- 电池与连接基本属性新增「电力连接与储存」：
  - `范围自动连接` → `autolink`：开 = 范围自动连接；关 = 手动直线连接；
  - `连接范围` → `laserRange`；
  - `最大连接数` → `maxNodes`；
  - `储存电力（电池）` → `storePower`；
  - `储存电量` → `storageCapacity`；
  - `applyPowerJointConfig()`：
    - 关闭储存时 `consumesPower=false / outputsPower=false / consPower=null`（纯节点）；
    - 开启储存且容量 > 0 时 `consumesPower=outputsPower=true` 并使用
      `ConsumePower(0, storageCapacity, true)`，使 PowerGraph 把它当电池；
    - `drawRange = autolink`。
- 新类型使用通用「贴图编辑」页，可替换其 `region` / `laser` / `laserEnd` 等直接贴图字段。

## 1.47.46 更新（物流传送带「新建」加入交叉器）

- 「物品传送带」分类的「新建」类型选择框新增：
  - `交叉器` → 空白 `Junction`，物流交叉 / 穿越节点；
  - 模板贴图使用 `Blocks.junction`；
  - 默认 health=45、buildTime=20、requirements 3 基础材料；
  - `speed=26`、`capacity=6`、`displayedSpeed=13`、`rotate=false`；
  - 使用原版 Junction 的 `DirectionalItemBuffer` 与 updateTile 逻辑；
  - 可作为传送带的 `junctionReplacement`（交叉段）选择。
- `newBlankContent()` 新增 `itemjunction` 分支；
- `blankVisualTemplate()` 新增 `itemjunction → Blocks.junction`；
- 液体分类已有 `液体交叉器`（`LiquidJunction`），现在物品 / 液体两边都有交叉器新建类型。

## 1.47.45 更新（液体分类「新建」加入液体块 / 液体交叉器 / 液体桥）

- 「物品传送带」分类的「新建」类型选择之外，「液体管道」分类的「新建」现在也会弹出类型选择框：
  - `液体管道` → 空白 `Conduit`（默认）；
  - `液体块` → 空白 `LiquidRouter`：liquidCapacity=120，可储存并分配液体，作为液体路由器类建筑；
  - `液体交叉器` → 空白 `LiquidJunction`：液体交叉节点；
  - `液体桥` → 空白 `LiquidBridge`：range=4、liquidCapacity=100、hasPower=false、noAcceptDisabled=true，
    默认模板 `Blocks.bridgeConduit`。
- `newBlankContent()` 新增 `liquidblock` / `liquidjunction` / `liquidbridge` 构造分支：
  - 液体块：health=80、buildTime=30、液体容量 120、solid=false、underBullets=true、rotate=false；
  - 液体交叉器：health=45、buildTime=20、rotate=false；
  - 液体桥：health=45、buildTime=30、range=4、液体容量 100、hasPower=false、arrowSpacing=6、
    fadeIn=false、moveArrows=false、noAcceptDisabled=true、rotate=true。
- `blankVisualTemplate()` 为三种新类型分别返回 `Blocks.liquidRouter` / `Blocks.liquidJunction` /
  `Blocks.bridgeConduit`，创建后即拥有原版模板贴图和图标。
- 液体块 / 液体交叉器 / 液体桥使用通用「贴图编辑」页（如需要可继续替换其 region / bottomRegion /
  endRegion / bridgeRegion / arrowRegion），液体管道本身使用专用 5 连接图案贴图页。

## 1.47.44 更新（流体管道加入类传送带的贴图编辑与交叉段选择）

- 新增 `ConduitVisualData`：
  - `topTextures[5]` / `bottomTextures[5]`，按管道连接图案 0..4 存储上壳 / 下壳贴图；
  - `capTexture`：封口 / 连接端盖贴图；
  - 保存到 `Def.conduitVisual`。
- 新增自定义流体的「贴图编辑」标签页（`ConduitVisualEditor`）：
  - 5 行连接图案（直行 / 弯道 / 直行·下 / 全连接 / 直行·上）；
  - 每行可分别替换上壳 / 下壳 PNG，并可清空整行；
  - 封口端盖单独一行可导入 / 替换 / 清除；
  - 点击连接图案行或封口行切换预览；
  - 顶部预览同时绘制下壳、上壳与端盖；
  - 新增 `ContentWorkshopDialog` 对 `conduitVisualDraft` 的自动提交，沿用编辑即保存。
- 自动导入原版贴图：
  - 首次打开 / 首次载入自定义 Conduit 时 `ensureConduitVisualDefaults()`
    通过 `WorkshopVisual.importAtlasRegion()` 导出原版 `topRegions[5]` / `botRegions[5]` / `capRegion`
    到 `workshop-textures`；
  - 只填充空字段，不覆盖玩家自行编辑的贴图。
- 贴图应用：
  - `applyConduitTextures()` 把自定义贴图写入 Conduit 的
    `topRegions` / `botRegions` / `capRegion`；
  - 未设置字段回退模板 `Conduit` 对应贴图；
  - 游戏重载与保存后自动重新应用；
  - 液体流动动画仍由原版 Conduit 的 `rotateRegions` / `renderer.fluidFrames` 绘制。
- 自定义 Conduit 基本属性新增「流体管道」栏：
  - `交叉段（Junction 替换）` → `junctionReplacement`；
  - `桥接段（Bridge 替换）` → `bridgeReplacement`；
  - `旋转桥接段（Rot Bridge）` → `rotBridgeReplacement`；
  - 与传送带一样可从全部建筑（含自定义建筑）中选择。
- 通用 `hasEditableBlockTextures()` 排除 `Conduit`，避免它落入只有 `capRegion` 可用的一般建筑贴图编辑页。

## 1.47.43 更新（移除物品块 / 物品桥的滚轮方向切换）

- 对以下自定义建筑固定 `rotate = false`：
  - 单物品块：`OverflowGate`；
  - 物品桥：`ItemBridge` / `BufferedItemBridge`。
- 空白「单物品块」「物品桥」创建时直接 `rotate = false`。
- 导入原版 / MOD 的物品块或物品桥自定义副本在加载和运行时也会强制 `rotate = false`，
  避免覆盖项或模板字段把旋转重新打开。
- 基本属性中的「可旋转」复选框对这两类建筑隐藏，改为显示固定方向提示。
- `setProperty("rotate")` 对这两类建筑直接拒绝，防止通过其他编辑路径重新启用。
- 效果：放置时滚轮不再切换它们的朝向；物品桥仍可通过桥接配置连接目标。

## 1.47.42 更新（单物品块 / 物品桥等自定义建筑添加「贴图编辑」页）

- 新增 `BlockTextureData`：
  - `ObjectMap<String, String> textures` 按建筑 `TextureRegion` 字段名保存贴图文件；
  - 保存到 `Def.blockTextures`，支持复制。
- 新增通用 `BlockTextureEditor`（贴图编辑页）：
  - 自动列出建筑类上的直接 `TextureRegion` 字段（跳过 `fullIcon` / `uiIcon`）；
  - 单物品块（`OverflowGate`）可编辑 `region`；
  - 物品桥（`ItemBridge` / `BufferedItemBridge`）可编辑 `region`、`endRegion`、`bridgeRegion`、`arrowRegion`；
  - 每行显示缩略图、导入/替换按钮、清除按钮；点击行首切换预览；
  - 顶部预览窗口显示当前贴图；
  - 修改后通过 `ContentWorkshopDialog.commitPendingVisualDrafts()` 自动保存，切换标签 / 返回时生效。
- 自动导入原版模板贴图：
  - 首次打开「贴图编辑」时，`ensureBlockTextureDefaults()` 会把当前模板贴图通过
    `WorkshopVisual.importAtlasRegion()` 导出到 `workshop-textures`；
  - 生成的文件名形如 `<id>-tex-<field>.png`；
  - 只填充尚未设置的字段，不覆盖玩家编辑。
- 贴图应用：
  - `BlockTextureData` 保存后 `applyBlockTextures()` 会按字段写入对应的 `TextureRegion`；
  - 游戏重载时 `refreshAllCustom()` / `registerRuntime()` 对非炮塔自定义建筑重新应用；
  - 无自定义贴图时继续使用模板复制过来的贴图。
- 标签页仅对带有可编辑直接 `TextureRegion` 字段的自定义非炮塔 / 非钻机 / 非传送带建筑显示，
  这样单物品块和物品桥都会出现「贴图编辑」，普通工厂等建筑也可使用同一编辑器。

## 1.47.41 更新（修复炮塔弹药修改贴图后仍显示 hono / error 缺图）

- 根因：`BulletType.sprite` / `backSprite` 等字段只是字符串，真正用于绘制的是
  `BasicBulletType.load()` 生成的 `frontRegion` / `backRegion`。
- 通过 `WorkshopContent.applyBulletPath()` 修改弹药属性时，之前只更新了字段值：
  - 初次编辑时弹药编辑器会额外调用一次 `current.load()` 暂时正常；
  - 但存档重载 / 覆盖项重新应用 / 从其他路径更新 bullet 时不会再调用 `load()`，
    于是 `frontRegion` 仍是旧值或 `error`，画面显示 `hono` 缺图占位。
- 现在所有 bullet 属性修改统一走 `applyBulletPath()` 包装器：
  - 修改成功后调用 `reloadBulletTree(root)`；
  - `reloadBulletTree()` 会对当前 bullet、`fragBullet`、`spawnBullets` 递归调用
    `load()`，最多 8 层避免循环；
  - 炮塔 ammo / powerAmmo / shootType / 单位武器 bullet 的修改与存档重载都会重新
    加载 `sprite` 对应的 `frontRegion` / `backRegion`。
- 额外处理：
  - `ammoTypes.<item>.@type` 替换为新 laser bullet 后调用 reload；
  - `shootType.@type` 替换后调用 reload。
- 子弹贴图选择器以下拉列表选出的 atlas 名称现在会在每次应用后正确生效，不再
  停留在上次的缺图贴图。

## 1.47.40 更新（修复起始端后方垂直传送带导致 LOAD 变 MOVE 的贴图问题）

- 根因：1.47.39 的状态机仍用「后方是否是任意 `StackConveyorBuild`」判断 back，
  没有像原版那样检查**几何上是否真的连接**：
  - 起始端后方若是垂直方向的堆叠传送带，`backStack` 为 true，
    自定义逻辑错误把 `state` 设为 `STATE_MOVE`；
  - 原版 `StackConveyor.buildBlending()` 中，后方垂直传送带不构成连接，
    因此该起始端保持 `STATE_LOAD`，贴图显示六边形起始纹理。
- `WorkshopStackConveyorBuild.onProximityUpdate()` 现在完整复刻原版状态判断：
  - `state = STATE_MOVE`；
  - `frontBlends = stackBlendsDirection(0)`；
  - `backBlends = stackBlendsDirection(2)`；
  - `straight = !stackBlendsDirection(1) && !stackBlendsDirection(3)`；
  - `straight && frontBlends && (!backBlends || back.state == STATE_UNLOAD)` → `STATE_LOAD`；
  - `outputRouter && straight && !frontBlends && backBlends` → `STATE_UNLOAD`；
  - `!outputRouter && !(front() instanceof StackConveyorBuild)` → `STATE_UNLOAD`；
  - `STATE_LOAD` 时若相邻堆叠传送带正面向自己（`near.front() == this`）则回退 `STATE_MOVE`。
- `WorkshopConveyorBlock.rotatedOutput()` 在堆叠模式下模拟
  `StackConveyor.rotatedOutput()`：邻居是正在 UNLOAD 的 `StackConveyorBuild` 时返回 false，
  让几何混合判断与原版一致。
- 这样起始端后方有垂直方向的堆叠传送带时，不再错误地从起始贴图变成连接贴图。

## 1.47.39 更新（堆叠传送带连接遮罩与绘制流程对齐原版 StackConveyor）

- 修正 1.47.38 的连接遮罩计算：
  - 原版 `StackConveyorBuild.onProximityUpdate()` 的 `blendprox` 并不是来自
    `buildBlending()[4]`，而是逐个方向调用 `blends(tile, rotation, i)`；
  - 1.47.38 用 `squareSprite` 条件过滤，且额外堆叠了错误方向，导致自定义
    堆叠传送带仍然在每格四边都画 edge，形成图中左侧的网格外观。
- 新的 `WorkshopStackConveyorBuild`：
  - 按原版状态机每个方向调用 `stackBlendsDirection(i)`；
  - 自定义 `Conveyor` 邻居只要实际 build 是 `StackConveyorBuild`，就按
    `StackConveyor` 处理；
  - 完整复用原版 `blendsArmored` / `lookingAtEither` / `notLookingAt` / `facing`
    几何判断；
  - 支持 `outputRouter=false` 的 router 模式分支；
  - `blendprox` 只在方向实际可混合时置位，连接处 edge 才会消失。
- 自定义堆叠贴图绘制对齐原版 `StackConveyorBuild.drawCached()`：
  - 绘制主状态贴图（LOAD / UNLOAD / MOVE）；
  - 按 `blendprox` 绘制四向 edge；
  - `STATE_LOAD` 时使用 move 贴图的 `SliceMode.bottom` 在侧面连接处补片；
  - `STATE_UNLOAD` 时使用 move 贴图的 `SliceMode.top` 在前方连接处补片；
  - 使用原版 `StackConveyor.sliced()` 与 `Geometry.d4x/d4y`；
  - 这样在贴图编辑器里只保留同样的 4 项（起始 LOAD / 连接 MOVE / 末尾 UNLOAD /
    edge）时，自定义堆叠传送带的连接表现与导入原版模板一致。

## 1.47.38 更新（堆叠传送带连接遮罩修复 + 预放置图标与修复模式一致）

- 修复自定义堆叠传送带连接边缘错误：
  - `StackConveyor.blends()` 依赖邻居方块类是否为 `StackConveyor`；
  - 自定义 `Conveyor` 启用堆叠模式后，方块类仍是 `Conveyor`，导致
    `super.onProximityUpdate()` 计算出的 `blendprox` 丢失相邻堆叠传送带的连接位；
  - 在 `WorkshopStackConveyorBuild.onProximityUpdate()` 中补充：
    - 遍历 4 个方向；
    - 邻居团队相同且为任意 `StackConveyorBuild`（包含自定义堆叠 build）时，
      设置对应 `blendprox` 位；
    - 保留原版对非方形贴图的判断。
  - 修复后，堆叠传送带之间连接处的边缘贴图不再重复显示。
- 修复小图标（`uiIcon`）与预放置 / 修复显示不一致：
  - 新增 `WorkshopConveyorBlock extends Conveyor`；
  - 新增 `WorkshopStackConveyorBlock extends StackConveyor`；
  - 当自定义建筑导入了小图标（`Def.icon`）时：
    - `drawPlanRegion()` 直接使用缩放后的 `fullIcon` 绘制预放置幽灵；
    - 绘制旋转与修复模式一致：`rotate ? plan.rotation*90 + visualRotationOffset : 0`；
    - 与 `BlockRenderer.drawDestroyed()` 修复模式使用的 `fullIcon` 完全对应；
    - 小图标、预放置、修复模式使用同一张缩放贴图，方向/尺寸一致。
  - 没有自定义图标时仍回退原版 `Conveyor` / `StackConveyor` 的连接贴图绘制。
  - `newContent()` 与空白传送带创建现在直接实例化上述两个自定义 Block 子类，
    原模板字段复制、贴图拷贝、堆叠渲染安装逻辑不变。

## 1.47.37 更新（导入的自定义 StackConveyor 也有堆叠贴图编辑界面）

- 贴图动画标签页现在支持：
  - `Conveyor`（含启用 `stackConveyor` 开关的自定义传送带）；
  - 从原版 `plastanium-conveyor` / `StackConveyor` 模板导入的自定义建筑。
- `ConveyorVisualEditor` 的 `stacked` 判定改为：
  - `WorkshopContent.stackConveyor(owner)` 或 `owner instanceof StackConveyor`。
- 对自定义 `StackConveyor` 模板建筑：
  - 编辑页显示「起始点 LOAD / 连接段 MOVE / 末尾输出点 UNLOAD / 边缘遮罩」四行贴图槽；
  - 打开时调用 `ensureStackVisualDefaults`，自动导入原版堆叠贴图；
  - `WorkshopConveyorRenderer.install()` 会为自定义 `StackConveyor` 安装
    `WorkshopStackConveyorBuild`；
  - 自定义贴图通过非缓存 `draw()` 即时生效，未设置时回退复制过来的模板 `regions`。
- 存档兼容：
  - 自定义 `Conveyor` 的堆叠模式旧存档 revision 1 仍按旧 `ConveyorBuild` 格式解析；
  - 从原版 `StackConveyor` 模板导入的自定义块旧存档 revision 0 按原版
    `StackConveyorBuild` 格式解析（link / cooldown）；
  - 新存档统一使用 revision 2 的堆叠格式。

## 1.47.36 更新（所有建筑编辑页添加「建筑小图标」，兼容预放置与修复模式）

- 将炮塔专属 `addTurretIconRow` 泛化为 `addBlockIconRow`：
  - 炮塔基本属性页继续显示；
  - 所有其他自定义建筑基本属性页（传送带、钻机、流体、电力、防御、工厂等）
    在「显示名称」下方同样显示小图标预览与导入按钮。
- `setTurretIcon` 保留为兼容别名，新增通用 `setCustomIcon`：
  - 设置 `Def.icon` 并立即应用；
  - 移除时先恢复模板 / 原始图标（`restoreDefaultIcon`），非炮塔不再卡在旧图标。
- 图标显示兼容路径：
  - `applyCustomIcon` 对任意 `Block`/`UnlockableContent` 设置 `uiIcon` 与 `fullIcon`；
  - `fullIcon` 通过 `scaledFullIcon` 自动缩放到 `block.size * 32` 像素：
    - 建筑列表 / 详情标题使用 `uiIcon`；
    - 预放置（`Block.getPlanRegion` 返回 `fullIcon`）使用缩放后的 `fullIcon`；
    - 修复模式 / 摧毁显示（`BlockRenderer` 使用 `fullIcon`）同样使用缩放后的 `fullIcon`。
  - 修改建筑 `size` 后会重新应用自定义图标，保持 `fullIcon` 尺寸同步。
- 游戏重载时：
  - `refreshAllCustom()` / `registerRuntime()` 会为非炮塔自定义建筑重新调用
    `applyCustomIcon`，避免重启后小图标丢失；
  - 炮塔仍走原有 `WorkshopVisual.installCustomTurret` 流程。
- 文案更新为「导入建筑小图标」，提示说明其用于列表、详情标题、预放置和修复模式。

## 1.47.35 更新（修复导入原版堆叠传送带时出现 error/“hono”缺图问题）

- 根因：`WorkshopContent.copyRegions()` 只复制 `TextureRegion` 直接字段，
  不复制 `TextureRegion[]` / `TextureRegion[][]` 数组。
- 导入原版 `plastanium-conveyor`（`StackConveyor`）模板时：
  - `edgeRegion`、`stackRegion` 等直接字段被复制；
  - `regions` 数组未复制，`Block.load()` 又按自定义名尝试加载失败；
  - 结果底座区域变成 `error`（画面中的 “hono” 缺图占位），只剩边缘贴图。
- `copyRegions()` 现在支持：
  - 一维 `TextureRegion[]` 深拷贝；
  - 多维 `TextureRegion[][]` 递归深拷贝；
  - 使用 `Array.newInstance` 按字段实际数组类型复制，保持原数组元素引用不变。
- 同时修复了原版传送带模板的自定义副本以及普通 `Conveyor.regions[7][4]` 的数组复制。
- 自定义堆叠传送带（`stackConveyor` 开关）原有的自制贴图绘制逻辑不受影响。

## 1.47.34 更新（堆叠传送带贴图改为非缓存实时绘制）

- 堆叠模式不再启用 `drawCached=true` 缓存，改为在每个 `draw()` 中：
  - 先调用 `drawCached()` 绘制底座与边缘（优先用自定义 start/move/unload/edge PNG，缺失时使用原版）；
  - 再调用 `StackConveyorBuild.draw()` 绘制堆叠物品层；
  - 在贴图编辑器修改并自动保存后，无需重新进入世界或重启即可反映到堆叠传送带显示。
- 这同时避免缓存导致「自动导入原版贴图后仍然看起来是旧贴图」的问题。

## 1.47.33 更新（交叉段选择 + 自定义传送带三类新建 + 堆叠传送带贴图编辑）

- 自定义 `Conveyor` 基本属性「传送带」栏新增：
  - `交叉段（Junction 替换）` → `junctionReplacement`，可从全部建筑（含自定义建筑）中选择；
  - `桥接段（Bridge 替换）` → `bridgeReplacement`，可从全部建筑（含自定义建筑）中选择。
- 在建筑分类「物品传送带」点击「新建」时弹出传送带类型选择框：
  - `物品带` → 空白 `Conveyor`；
  - `单物品块` → 空白 `OverflowGate`（类似溢流门 / 装卸器的逐件处理块），默认模板 `Blocks.overflowGate`；
  - `物品桥` → 空白 `BufferedItemBridge`，range=4、speed=74、bufferCapacity=14，默认模板 `Blocks.itemBridge`；
  - 自定义建筑分类的「新建」行为保持不变（still generic blank block）。
- 堆叠传送带贴图编辑：
  - `ConveyorVisualData` 新增 `stackMoveTexture / stackLoadTexture / stackUnloadTexture / stackEdgeTexture`；
  - 打开堆叠传送带的「贴图动画」页时显示四个贴图槽：
    - 起始点（LOAD）
    - 连接段（MOVE）
    - 末尾输出点（UNLOAD）
    - 边缘 / 连接遮罩（edgeRegion）
  - 可逐项导入/替换/清除 PNG，并点击行选择预览状态；
  - `WorkshopStackConveyorBuild.drawCached()` 使用这些自定义贴图绘制，未设置时回退原版 `plastaniumConveyor` 绘制。
- 创建/启用堆叠传送带时自动调用 `ensureStackVisualDefaults()`：
  - 从原版 `Blocks.plastaniumConveyor` 的 `regions[0..2]` 和 `edgeRegion` 自动导入 PNG；
  - 写入 `workshop-textures` 并保存到 `Def.conveyorVisual`；
  - 只填补空字段，不覆盖玩家已经修改的贴图；
  - 原版贴图通过 `WorkshopVisual.importAtlasRegion` 离屏帧缓冲导出，避免直接读取 atlas pixmap 失败。
- 已有 `复制原版堆叠贴图到贴图目录` 按钮保留，可一次性导出全部堆叠贴图区域用于检查。

## 1.47.32 更新（堆叠传送带恢复原版「至少两个相连才运输」状态机 + 复制原版堆叠贴图）

- 1.47.31 的 `acceptItem()` 无条件允许输入、`updateTile()` 无条件向非堆叠前方 dump，
  导致单个自定义堆叠传送带也能独立运输，并在相邻堆叠传送带间来回搬运时出现物品消失。
- 现在在 `WorkshopStackConveyorBuild` 中恢复类似原版的状态机：
  - `onProximityUpdate()` 根据相邻 `StackConveyorBuild` 计算：
    - `STATE_LOAD`：前方是堆叠传送带，且后方没有堆叠传送带（或后方处于 unloading）；
    - `STATE_UNLOAD`：后方是堆叠传送带但前方不是；
    - `STATE_MOVE`：中间段 / 单独一个；
  - `acceptItem()` 恢复 `state == STATE_LOAD` 条件（并保留容量 / 物品类型 / 冷却 / 前方检查）；
  - `updateTile()`：
    - `STATE_UNLOAD`：向非堆叠前方逐件 `dump()`；
    - `STATE_LOAD` 且已满：整叠传给前方空闲的 `StackConveyorBuild`；
    - `STATE_MOVE` 且前方是堆叠传送带且空闲：整叠传递；
    - 单个 `STATE_MOVE` 且前方不是堆叠传送带：不输入、不输出，保持原版「单个不能独自运输」。
- 新增 `WorkshopContent.copyVanillaStackTextures()` 和基本属性「复制原版堆叠贴图到贴图目录」按钮：
  - 把原版 `plastaniumConveyor` 的 regions / edge / stack / glow 等区域导出到 `workshop-textures`；
  - 使用 `WorkshopVisual.importAtlasRegion()`，方便在贴图动画编辑器里检查或进一步编辑。
- 自定义堆叠传送带仍借用原版 `plastaniumConveyor` 的堆叠贴图绘制（外框 / 连接 / 堆叠物品）。

## 1.47.31 更新（自定义堆叠传送带不连接 / 不能输入修复）

- 根因：`WorkshopStackConveyorBuild` 使用 `StackConveyorBuild` 的逻辑，
  但自定义方块类实际仍是 `Conveyor`；`StackConveyor.blends()` 判断邻居是否为
  `instanceof StackConveyor` 时失败，导致状态不会进入 `stateLoad`，
  `acceptItem()` 因 `state != stateLoad` 拒绝输入。
- 在 `WorkshopStackConveyorBuild` 中覆盖：
  - `acceptItem()`：不依赖 `state == stateLoad`，仍检查物品类型、
    容量、是否从前方输入以及冷却；
  - `updateTile()`：
    - 前方是任意 `StackConveyorBuild` 时：当对方空闲（`link == -1`）整叠转移；
    - 前方不是堆叠传送带时：逐件 `dump()`，可输入到普通传送带、核心或其他接收建筑；
    - 冷却、`link`、`lastItem`、`poofIn/poofOut` 与原版堆叠传送带一致。
- 解决图中自定义堆叠传送带与普通传送带相邻时无法连接 / 无法输入的问题，
  同时可正常向下游普通传送带或核心输出。
- 保留 1.47.30 的存档 revision 1/2 兼容读取逻辑。

## 1.47.30 更新（删除自定义建筑里的模拟入口）

- 删除自定义建筑编辑页标题栏上的「模拟」按钮（原 `enterSimulation` 入口）。
- 删除所有自定义建筑子项中的「运行模拟」标签页：
  - 传送带不再生成 `simulate` 标签；
  - 其他非炮塔 / 非钻机建筑不再生成 `simulate` 标签；
  - `editorCard` 的 `case "simulate"` 分支一并移除。
- 炮塔 / 钻机的贴图动画、传送带的贴图动画等编辑标签保留不变。

## 1.47.29 更新（传送带连接情况 × 帧数可视化编辑器）

- 重做 `ConveyorVisualData`：
  - 新增 `tiles[7][16]`：7 种连接情况 × 最多 16 帧；
  - `frames` 可编辑，默认 4；
  - `fps`、`tileOffsetX/Y`、`tileScale` 可编辑。
- 重做 `ConveyorVisualEditor`：
  - 上方固定预览窗口；
  - 帧数输入栏 +「应用帧数」按钮，修改后行内格子数跟随帧数；
  - 帧率、缩放、偏移输入栏；
  - 连接情况列表（7 行）：
    1. 直行 / 右输出
    2. 弯道
    3. 直行·下
    4. 全连接
    5. 直行·上
    6-7. 备用
  - 每行显示 `frames` 个可导入格子，点击格子导入 PNG；
  - 格子显示缩略图；
  - 每行提供「清空本行」；
  - 行首「▶」标记当前预览行，点击行切换预览。
  - 旧版「基础/移动贴图」保留在数据里作为空帧回退；主界面改为连接-帧网格，避免旧按钮行导致 UI 变形。
- `WorkshopConveyorRenderer`：
  - 读取 `ConveyorBuild.blendbits` 选择连接行；
  - 按 `Time.time/60 * fps % frames` 逐帧播放对应行的贴图；
  - 若当前行/帧为空，依次回退到当前行首帧、第 1 行当前帧、第 1 行首帧、旧版基础/移动贴图；
  - 全部为空时回退原版 `super.draw()`；
  - 自定义帧绘制后继续 `drawItems()` 保留物品显示。
- 编辑器不再有宽按钮行；网格放在横向 `ScrollPane` 中，避免导入贴图后界面被撑变形。

## 1.47.28 更新（传送带贴图动画 + 基本属性「堆叠传送带」）

- 自定义 `Conveyor` 新增「贴图动画」页：
  - 基础贴图 `baseTexture`：静态底图，可独立调整偏移 X/Y、缩放；
  - 移动贴图 `moveTexture`：帧动画贴图，可设置帧数、列数、FPS、偏移 X/Y、缩放；
  - 预览 Element 实时播放移动帧；
  - 支持导入 PNG / 清除贴图，修改后自动保存（沿用 1.47.25 的无保存按钮编辑即保存流程）。
- 新增 `ConveyorVisualData` 数据类，保存到 `Def.conveyorVisual`。
- 新增 `WorkshopConveyorRenderer`：
  - 普通传送带用 `WorkshopConveyorBuild extends ConveyorBuild`；
  - 有贴图动画时按帧绘制自定义贴图，并保留传送带上物品的绘制；
  - 没有自定义贴图时直接调用原版 `super.draw()`。
- 基本属性新增「传送带」栏：
  - `堆叠传送带` 复选框 → `Def.stackConveyor`；
  - 开启后 `buildType` 使用 `WorkshopStackConveyorBuild extends StackConveyorBuild`，
    底层借用原版 `plastaniumConveyor` 的堆叠运输逻辑与贴图；
  - 自动把物品容量提到至少 10，并设置 `drawCached`；
  - 开启/关闭对新放置和重新进入世界后的传送带生效（已放置的建筑保留当前类型，直到重新进入世界）。
- 存档兼容：
  - 堆叠模式的 build 保存 revision 2（写入 `link/cooldown`）；
  - 普通模式读到 revision 2 会跳过这两个字段；
  - 堆叠模式读到旧 `ConveyorBuild` 的 revision 1 会把旧物品位置转换为堆叠物品；
  - 避免切换堆叠模式后旧存档读取错位。

## 1.47.27 更新（炮塔修改大小后，修复模式 B 的损坏贴图又显示回原大小）

- 根因：Mindustry `BlockRenderer.drawDestroyed()`（按 B 的修复模式下显示损坏建筑）直接绘制
  `Block.fullIcon`，使用它的**原纹理像素尺寸**，不会参考 `Block.size`。
  - 自定义炮塔把用户上传的 2×2 图标设为了 `fullIcon`，随后把炮塔 `size` 改成 1×1；
  - 放置预览已经按 `block.size` 缩放，但修复模式仍画 2×2 原图。
- 修复 `WorkshopContent.applyCustomIcon`：
  - `uiIcon` 保持原始小图标；
  - 新增 `scaledFullIcon()`：
    - 目标像素 = `block.size * 32`（Mindustry 世界 4px/单位、tile=8 → 每格 32px）；
    - 通过 `WorkshopVisual.exportScaledTexture()` 渲染并导出一个目标尺寸的 PNG；
    - 将缩放后的 region 写到 `fullIcon`；
    - 结果按 `size` 变化重新生成；
  - `setProperty(..., "size", ...)` 成功后立即重新应用 icon，保证修改 size 后 fullIcon 同步；
  - 没有自定义图标的 custom turret 也会对当前 fullIcon 做同样的尺寸归一化。
- 现在修复模式 / 损坏建筑预览的贴图尺寸与当前 `block.size` 一致。

## 1.47.26 更新（子弹编辑器「贴图 / 后部贴图」改为游戏贴图弹窗选择）

- 之前 `编辑子弹 → 其他属性` 中的 `贴图` / `后部贴图` 是 BulletType 的
  `sprite` / `backSprite` **字符串输入栏**（默认值会显示成错误占位 `ohno`）。
- 现在这些字段改为弹窗选择：
  - `ContentWorkshopDialog.addFieldRow` 识别 `BulletType` 的 `sprite` / `*Sprite` 字段；
  - 点击后打开「选择弹药贴图」弹窗，顶部有搜索栏；
  - 列表顺序：
    1. 游戏内所有炮塔弹药（`ItemTurret.ammoTypes`）用到的子弹贴图；
    2. 其他游戏 Atlas 贴图；
  - 每项显示缩略图 + 贴图名；选择后写回字符串字段，调用 `WorkshopContent.setProperty()`，
    并重新 `BulletType.load()` 更新 `backRegion/frontRegion` 等运行时区域。
- 新增 `WorkshopTextureCatalog`：
  - 扫描 `BulletType` 的 TextureRegion 字段以及 `sprite` / `*Sprite` 字符串字段；
  - `ammoRegions()` 返回弹药贴图；
  - `otherRegions()` 返回其他游戏贴图；
  - 同步供炮塔贴图动画编辑器的弹窗使用。
- 炮塔贴图编辑器也同步使用该目录，因此它列出的「弹药贴图」同样包含子弹的 String `sprite` 字段。

## 1.47.25 更新（移除多余的保存按钮，改为编辑即保存）

- 删除外层自定义内容编辑器右上角的「保存」按钮（只保留「返回」）。
- 删除子编辑器的保存/确认按钮：
  - `TurretVisualEditor` 左侧「取消」「确定」按钮；
  - `DrillVisualEditor` 顶部「取消」「确定」按钮；
  - 钻机液体列表中的「保存」按钮；
  - 抽水液体目标的「保存」按钮。
- 编辑即保存：
  - `ContentWorkshopDialog.rebuild()` 开头调用 `commitPendingVisualDrafts()`：
    切换标签页、返回列表、切换内容前都会提交炮塔/钻机贴图动画草稿；
  - `hide()` 关闭对话框时继续提交草稿并保存；
  - 钻机强化液体 / 抽水液体输入栏改为 `TextField.changed` 实时解析并调用
    `setDrillLiquidRates()` / `setPumpLiquidRates()`，不再需要单独的保存按钮；
  - 建筑列表页每个建筑的「编辑」按钮保持不变，其他基础/弹药等字段继续即时保存。

## 1.47.24 更新（炮塔贴图大小等视觉编辑在退出/保存后丢失修复）

- 根因：炮塔贴图动画编辑器里的修改先进入 `turretVisualDraft`；
  - 只有点击编辑器的「确定」才会 `saveTurretVisualData()`；
  - 外层自定义编辑器右上角的「保存」只调用 `WorkshopContent.save()`，
    没有提交 `turretVisualDraft`；退出自定义编辑页后 draft 被丢弃，
    所以 `texScale` / `bodyScale` 等修改回到未编辑状态。
- 修复 `ContentWorkshopDialog`：
  - 新增 `commitPendingVisualDrafts()`；
  - 外层「保存」先提交草稿再保存；
  - `hide()` 关闭对话框时也提交草稿（避免直接退出丢失修改）；
  - 同时处理 `drillVisualDraft`；
  - 炮塔草稿提交后调用 `WorkshopContent.saveTurretVisualData()` 并
    `WorkshopVisual.installCustomTurret()` 立即重新安装渲染器。
- 这样修改 `贴图大小` / `主体大小` 等可视化参数后，无论点编辑器的「确定」还是
  外层「保存」，退出再进入编辑页都会保留。

## 1.47.23 更新（炮塔贴图改为游戏贴图弹窗选择 + 搜索）

- `TurretVisualEditor` 的贴图节点：
  - 树节点上的「导入贴图」按钮改为「贴图」弹窗选择器；
  - 详情页新增「贴图」选择栏，显示当前文件名，点击打开同一个弹窗；
  - 保留下方「导入本地 PNG…」按钮用于导入自定义 PNG。
- 弹窗 `选择游戏贴图`：
  - 顶部有 `TextField` 搜索栏，可按贴图名称过滤；
  - 列表每项显示缩略图 + 贴图名；
  - **排序：前置为所有炮塔弹药 `ItemTurret.ammoTypes` 中 BulletType 的 TextureRegion**
    （`backRegion/frontRegion` 等公共字段经 `WorkshopProps.allPublicFields` 递归扫描），
    按名称排序；
  - 其他所有 `Core.atlas.getRegions()` 贴图排在其后，按名称排序；
  - 过滤掉 `error` / `white` / `black` / `pixel` 等工具贴图；
  - 点击条目后通过 `WorkshopVisual.importAtlasRegion` 导出为本地 PNG 并写入 `node.texture`。
- 解决不知道该输入哪个游戏贴图名、以及默认贴图显示成错误占位图的问题：
  直接从弹窗里选择游戏内弹药 / 其他贴图即可。

## 1.47.22 更新（自定义炮塔预放置尺寸跟随 resize 后的炮塔大小）

- 1.47.21 预放置已改用 `fullIcon`，但直接按贴图原始尺寸绘制，不会随 `Block.size` 改变。
- 现在 `WorkshopTurretRenderer.drawPlan()` 绘制 `fullIcon` 时：
  - 以炮塔占地大小 `block.size * tilesize` 作为目标尺寸；
  - 保持图标宽高比，将图标按最大边适配进占地范围；
  - 因此调整炮塔 `size`（例如从 3 改为 4/5）后，预放置贴图也会相应放大/缩小；
  - 旋转仍保持 `plan.rotation * 90 - 90`。
- 只影响有 `newVisual` 或 custom icon 的自定义炮塔，其他模板炮塔仍走原版 drawer。

## 1.47.21 更新（自定义炮塔预放置贴图跟随小图标）

- 根因：`WorkshopTurretRenderer.drawPlan()` 之前的走法：
  ```java
  if(useTemplateDrawer && templateDrawer != null){
      templateDrawer.drawPlan(block, plan, list);
      return;
  }
  ```
  导入的原版炮塔 `templateDrawer` 始终存在，所以预放置使用原版 base/barrel/top 贴图，
  即使已导入新炮塔贴图/小图标/修改 size，预放置也不会变。
- 修复：
  - 新增 `WorkshopContent.hasCustomIcon(Content)`；
  - 对带 `newVisual` 或 custom icon 的自定义炮塔，`drawPlan()` 优先使用 `block.fullIcon`
    （与建造菜单小图标同一张纹理，`applyCustomIcon` 会把 custom icon 写入 `fullIcon`）；
  - 按原版 `Block.getPlanRegion()` 思路，用该纹理在 `plan.drawx()/drawy()` 处绘制；
  - 旋转按炮塔规则 `plan.rotation*90 - 90`；
  - 没有 custom icon / newVisual 的炮塔仍回退模板 drawer，不影响其他原版行为。
- 现在修改小图标（以及由导入贴图生成的 fullIcon）后，预放置贴图会跟着小图标同步。

## 1.47.20 更新（删除区块规则里的「无限资源」按钮）

- 从 `PlanetMapDialog.buildSectorRules()` 删除「无限资源」切换按钮及对应提示；
- 保存规则时不再写入旧无限资源勾选框状态；
- `applySectorRule` 中无限资源只由沙盒模式提供：
  ```java
  r.infiniteResources = sandbox;
  ```
- `Trigger.afterGameUpdate` 的无限资源保护改为仅在 `rule.mode == 1`（沙盒）时生效；
  生存模式旧存档里遗留的 `rule.infiniteResources = true` 不再成为隐藏开关。
- 队伍设置页提示文字同步移除「无限资源」。
- `SectorRule.infiniteResources` 字段保留用于旧存档兼容读取，但不再有 UI 入口、也不再影响规则。

## 1.47.19 更新（区块规则：沙盒 / 无限资源 / 填满敌方核心不生效修复）

- 根因一：Mindustry `Logic` 的 `WorldLoadEvent` 处理器在战役世界加载时无条件执行
  `state.rules.infiniteResources = false`，把 `applySectorRule` 设置的无限资源清掉了；
  - 结果沙盒模式只是 `waves/waveTimer` 改变，`infiniteResources` 实际为 false；
  - 生存模式的「无限资源」复选框也同样被清掉。
- 根因二：读取已有区块存档时，`SaveIO` 会直接用存档中的 `rules` 覆盖当前规则；
  - 修改 `无限资源` / `填满核心` 后不会清存档（只有模式变化时清），所以旧存档继续用旧规则；
  - `fillItems` 也来自存档中的旧 TeamRule。
- 修复：
  - 新增 `applyCurrentSectorRuleToState()`，在 `WorldLoadEvent` / `SaveLoadEvent` 后重新调用
    `applySectorRule()`，把模式、`infiniteResources`、`waveTimer`、`waveSending`、
    `winWave`、`fillItems` 等重新应用到当前 `state.rules`；
  - `Trigger.afterGameUpdate` 中继续保证：
    - `rule.mode == 1 || rule.infiniteResources` 时 `state.rules.infiniteResources = true`；
    - `state.rules.waveTeam.rules().fillItems = rule.fillEnemyCore`；
  - 沙盒 / 无限资源 / 填满敌方核心现在对**新进入的区块**和**已有存档再次进入**都会生效。

## 1.47.18 更新（自定义星球科技树无反应 / 建筑栏为空修复）

- 根因：自定义星球 `astra` 没有自己的 `CustomTechTrees` 覆写数据（`techtrees.json` 里只有
  `serpulo` 和 `erekir` 的自定义树），但 `applyPlanetExclusivity()` 仍用这两个星球的树建立
  `managed` 集合并把所有它们管理的建筑从 `astra` 隐藏：
  - `allowed` 对 `astra` 为空；
  - 于是所有原版/跨星球建筑被 `shownPlanets` 指向 `serpulo/erekir`；
  - 星图科技树本身是 `PlanetTechTreeBuilder` 根据 `TechConfig` 建的，仍然存在，
    但建筑栏空了。
- 修复：`applyPlanetExclusivity()` 在没有当前星球自己的 customized 树时直接返回：
  - 走普通的 `TechConfig / PlanetTechTreeBuilder / applyTechFilter` 路径；
  - 不再因为其他星球（小行星自定义树）而把当前星球所有建筑隐藏；
  - 有自己 customized 树的星球仍按原逻辑做互斥显示；
  - 修改科技树后 `applyTechFilter` 继续按 `all/selected` 更新建筑栏与科技树。

## 1.47.17 更新（改队伍时把已有存档中的旧玩家队伍整体转换为新队伍）

- 1.47.16 保留了已有存档的旧队伍，但玩家改队伍后进入已有区块，会因
  `defaultTeam` 与新队伍不匹配而提示没有队伍核心。现在补充真正把旧存档队伍迁到新队伍：
  - 监听 `SaveLoadEvent`（仅非地图加载、自定义行星已经有核心的存档）；
  - 比较存档的 `defaultTeam` 与星球当前配置的玩家队伍；
  - 若不同，把旧玩家队伍转换为新玩家队伍：
    - 所有旧玩家队伍的 `Building` 调用 `changeTeam(newPlayer)`（保留建筑、物品、配置、生命等）；
    - 所有旧玩家队伍的 `Unit` / `Player` 切换队伍；
    - 旧玩家队伍的 `TeamData.plans` 迁移到新队伍；
  - 敌方队伍配置变化时，同步把旧敌方队伍建筑/单位/计划转换到新敌方队伍（避免队伍交换时二次转换，先快照）。
  - 最后把 `state.rules.defaultTeam` / `waveTeam` 改成新配置值，让
    `Control.playSector()` 能看到新队伍核心，不再触发满地图重建。
- 之前的防护仍保留：
  - `replaceLandingCore` 只在 `sector.info.hasCore == false` 时执行；
  - `TeamFileMapGenerator` 只在区块没有核心时迁移地图核心队伍；
  - 新进入 / 无核心区块按当前星球队伍创建降落核心；已有核心区块保留原核心并通过转换变成新玩家队伍。

## 1.47.16 更新（改队伍不再删/重建已有区块的玩家核心）

- 根因：修改星球队伍后，保存中的 `state.rules` 在读取时经 `planet.ruleSetter` 被改成新的
  `defaultTeam`；原存档里的核心仍属于旧队伍，于是 `state.rules.defaultTeam.cores()` 为空，
  `Control.playSector()` 触发 `playNewSector()` 重新生成地图，旧核心随之丢失。
- 修复 `applyPlanetTeamRules` 的 `planet.ruleSetter`：
  - 读取已有存档（`r.sector.save != null && r.sector.info.hasCore`）时保留存档中保存的
    `defaultTeam` / `waveTeam`，不改写核心队伍；
  - 只有新区块 / 没有核心的区块才应用星球当前的玩家/敌方队伍规则。
- 地图降落核心（`replaceLandingCore` 调用处）增加 `sector.info.hasCore` 保护：
  - 区块已有核心时直接跳过，不再替换/重建已有核心；
  - 只有没有核心的区块才执行 landing core 替换。
- `TeamFileMapGenerator`：
  - 只有 `!sector.info.hasCore` 时，才把地图原始队伍的核心迁移到星球当前玩家队伍；
  - 已有核心的区块不执行这把核心队伍改写。
- 改队伍现在只影响区块规则与之后新进入的区块，不会修改已有区块存档里的核心。

## 1.47.15 更新（胜利波次默认跟随绑定地图规则）

- 新增 `SectorRule.winWave`（0 = 跟随绑定地图）：
  - 绑定地图时读取 `map.rules().winWave`；
  - 地图设置的有效 winWave（>0）直接用于 `preset.captureWave`、`r.winWave`、`sector.info.winWave`；
  - 地图没有设置 winWave 时，才回退到默认 30 波（原版无设置时的默认值）。
- 之前硬编码的 30 波现在只是地图未指定 winWave 时的回退值，不再覆盖地图自己的规则。
- 沙盒 `Trigger.afterGameUpdate` 保护也读取 `rule.winWave`（无设置时回退 30），不再固定写 30。
- 地图导入默认模式保持：
  - 有敌方核心 → 生存 / 基地；
  - 无敌方核心 → 沙盒。
- 沙盒仍然：无限资源、`waves=true`、`waveTimer=false`、`waveSending=true`（可手动跳波），`winWave` 跟随绑定地图 / 默认 30。

## 1.47.14 更新（地图导入默认模式 + 沙盒保留手动跳波防御）

- 地图导入时（`bindCurrentMap` / `bindExistingMap` 最终都走 `applyBinding`）默认模式：
  - 地图中存在敌方队伍核心 → **生存 / 基地**（mode 0）；
  - 地图中没有敌方核心 → **沙盒**（mode 1），避免无核心地图被立即判成已占领。
- 沙盒模式行为按反馈调整：
  - `Vars.state.rules.infiniteResources = true`；
  - `waves = true`，但 `waveTimer = false`（无自动波次计时器）；
  - `waveSending = true`，因此 HUD 的「跳过波次」按钮可用，可以在未占领区块手动跳波、防守并推进到 30 波；
  - `winWave = 30`，到 30 波并清完敌人后正常占领；
  - 不再把 `winWave` / `waveSending` 设为 0 / false；
  - `Trigger.afterGameUpdate` 保护仅在该沙盒区块尚未占领时生效（`!wasCaptured`），避免占领后又被拉回未占领。
- 生存模式与 1.47.13 一致：`captureWave=30`、正常波次计时器、30 波后占领。
- 进攻模式：`captureWave=0`、`attackMode=true`、`winWave=0`，仍以摧毁敌方核心判胜。

## 1.47.13 更新（自定义星球绑定地图进图立刻完成占领修复）

- 根因：`bind()` 把所有非进攻区块的 `preset.captureWave` 设成了 `1`；
  `SectorPreset.rules` 默认把 `rules.winWave = captureWave`，而 `Logic` 的胜利条件为
  `waves && enemies == 0 && winWave > 0 && state.wave >= winWave`；
  进图时 `state.wave` 默认就是 `1`，因此第一帧就触发 `Call.sectorCapture()`。
- 修复：
  - 生存模式 `captureWave` 改为 `DEFAULT_SURVIVAL_WIN_WAVE = 30`；
  - `applySectorRule` 明确写入 `r.winWave`：
    - 生存：30；
    - 沙盒 / 进攻：0；
  - 进攻模式仍由消灭敌方核心判胜。
- 沙盒模式不再被 `Sector.isCaptured()` 立刻判为已占领：
  - `r.waves` 在沙盒下保持 `true`，但 `waveTimer=false`、`waveSending=false`、`winWave=0`；
  - 监听 `Trigger.afterGameUpdate`：如果 Logic 因地图没有敌方生成点而关闭 `waves`，
    在帧末重新保持 `waves=true`，同时冷却计时/发送关闭、winWave=0；
  - 这样沙盒无限资源、无波次，但不会被标记完成。
- 增加 `resetSectorCaptureState`：
  - 修改区块模式（生存/沙盒/进攻）时重置 `info.waves / attack / winWave / wave / wasCaptured` 并清理旧占领导致的存档；
  - 重新绑定地图（`applyBinding`）时也重置该区块占领状态，便于直接重测；
  - 加载旧数据时若生存区块的 `info.winWave == 1`（旧 captureWave bug），也会重置。

## 1.47.12 更新（修复模板构造函数失败后留下幽灵内容导致「ID 冲突」创建失败）

- 观察到上一次「创建失败：内容 ID 冲突」实际根因不是 `uniqueId` 本身，而是：
  - 模板匿名类构造函数（例如 `Blocks$319`）在 `super(name)` 中先把内容注册进 `ContentLoader`，
    随后在字段初始化阶段抛异常；
  - `newContent` 捕获后尝试用同一个 id 回退到 `new ItemTurret(id)`，
    但幽灵内容已占用 id，于是回退再次抛 `Two content objects defined with the same name`；
  - 外层 catch 把它显示成「ID 冲突」。
- `newContent` 现在：
  - 在实例化模板前记录 id 是否空闲；
  - 若模板构造函数失败且 id 原本空闲，则从 `ContentLoader` 移除这个半成品幽灵内容；
  - 再正常回退到通用 `ItemTurret` / 对应类型，并照常 `copyFields` 复制模板字段；
  - 日志会打印真实异常类与消息，便于定位模板本身的问题。
- `createNew` 的失败提示改为真实错误信息，不再统一显示「ID 冲突」。

## 1.47.11 更新（修复新建内容 ws-block-16 重名导致游戏崩溃）

- 修复 `uniqueId()` 只查 `content.block(name)` 的漏洞：
  - 某些内容（已被隐藏 / 刚在本会话删除 / 注册但未保存）仍在 `ContentLoader.byName` 的运行时 nameMap 中，
    但 `content.block(name)` 可能返回 null，导致新建内容重复使用同一个 ID；
  - 再次创建时 `new ItemTurret("ws-block-16")` 触发
    `IllegalArgumentException: Two content objects defined with the same name: 'ws-block-16'`。
- `uniqueId()` 现在同时检查：
  - `defByKey`；
  - `findContent(kind, 带前缀名 / 无前缀名)`；
  - `content.byName(带前缀名 / 无前缀名)`（包含隐藏/运行时内容）。
- `createNew()` 对 `newContent()` 增加 try/catch：即使仍遇到极端 ID 冲突，只提示创建失败而不会再让游戏崩溃。
- `createNewBlank()` 共用同一 `uniqueId()`，同步受益。

## 1.47.10 更新（移除对地等离子钻机放置时的小黄圈）

- 按反馈移除 `WorkshopBeamDrill.drawPlace` 对地模式中自己绘制的黄色/红色占地圆圈。
- 保留：
  - 地面矿的放置合法性判断（`canPlaceOn`）；
  - 「挖掘速度：X/秒」文字；
  - 矿物图标；
  - 硬度过高时的钻探等级提示；
  - 对墙模式的激光放置预览。
- 不再额外绘制任何光圈；画面与普通气动钻头的地面放置提示保持一致。

## 1.47.9 更新（等离子钻机对地模式：放置校验 + 挖掘速度预览）

- 修复 1.47.8 引入的无法放置问题：`BeamDrill.canPlaceOn()` 原版只接受对墙激光目标，
  对地模式下草地/地面矿没有墙体，导致红色非法放置。
- `WorkshopBeamDrill` 对地模式重写：
  - `canPlaceOn`：扫描钻机占地下方及周围的地面矿，存在可挖矿物时返回 true；
  - `drawPlace`：按原版 `Drill` 逻辑统计地面矿、选主导矿物、绘制：
    - 「挖掘速度：X/秒」；
    - 矿物图标；
    - 合法/非法占地圆圈；
    - 硬度过高时「需要更高钻探等级」提示；
  - 对墙模式仍使用原版 BeamDrill 的 `canPlaceOn` / `drawPlace` 激光规则。
- 对地模式下放置后仍由 `WorkshopBeamDrillBuild` 进行地面矿石采集与产出。

## 1.47.8 更新（等离子钻机对地模式不再保留激光放置预览）

- 新增 `WorkshopBeamDrill extends BeamDrill`，自定义 `BeamDrill` 模板统一使用这个专用方块类创建：
  - 对地模式下覆盖 `drawPlace`，不再调用原版 BeamDrill 的激光/对墙放置预览；
  - 改为绘制一个中性的占地范围圆圈（合法为蓝、非法为红）；
  - 对墙模式下仍调用原版 `super.drawPlace()`，保持激光放置预览。
- 对地生产与渲染仍由 `WorkshopBeamDrillBuild` 负责：
  - `groundMode()` 时扫描地面矿物、按 `tier/blockedItems` 过滤、按 `getDrillTime` 产出；
  - 不再调用 `BeamDrillBuild.draw/updateTile` 的激光逻辑；
  - 无自定义贴图时地面绘制 base + top，有自定义贴图时走 `drawVisual`。
- 修复 `WorkshopContent.newContent`：BeamDrill 模板不再直接反射实例化原版匿名子类（无法按模式改写 `drawPlace`），改用 `WorkshopBeamDrill` 并照常 `copyFields` 复制模板属性与贴图区域。

## 1.47.7 更新（冲击钻预览箭头「距离间隔」按原版世界单位换算）

- 上一版误把「间隔」理解成时间周期；实际反馈指的是箭头的**空间间隔**。
- 根因：`BurstDrill.arrowSpacing / arrowOffset` 是**世界单位**，原版预览贴图缩放为 `region.width * Draw.scl`；
  - 预览里按 `arrowSpacing * fit` 绘制，相当于把世界单位当成贴图像素，箭头离中心过近；
  - 修复为 `worldToUi = fit / Draw.scl`，箭头位置使用 `cx + Tmp.v1.x * worldToUi`；
  - `arrowRegion` / `arrowBlurRegion` 的尺寸仍按 `region.width * fit` 保持不变，因此箭头相对尺寸与原版一致，只是中心距离恢复原版。
- 游戏内渲染器 `WorkshopBurstDrillBuild.drawBurstOverlay` 原本就使用世界单位，不受影响。
- 预览仍不模拟特效/音效，并保留 1.47.6 的有效钻探周期。

## 1.47.6 更新（冲击钻预览周期按实际钻机矿石倍率/效率计算）

- 之前预览固定使用模板 `drillTime`（impact-drill = 720 tick = 12s），但原版实际周期是：
  - `burst.getDrillTime(dominantItem)`（受 `drillMultipliers` 影响，例如 beryllium 为 2 倍速度）；
  - 再除以实际 `efficiency * lerp(1, liquidBoostIntensity, optionalEfficiency)`。
- `DrillPreview` 现在扫描 `Groups.build`，如果当前世界中存在正在运行的同款自定义冲击钻：
  - 读取它的 `dominantItem`；
  - 用模板 `BurstDrill.getDrillTime(item)` 与实际 `efficiency` / 液体强化计算真实周期；
  - 预览箭头、平滑进度、自动循环时长都使用这个有效周期。
- 找不到已放置的同款钻机时回退到模板 `drillTime`（1 倍速）。
- 预览中不再模拟特效/音效（沿用 1.47.5 的撤销）。

## 1.47.5 更新（贴图动画预览不再模拟特效/音效）

- 根据反馈，贴图动画预览里的特效渲染会导致界面内容短暂显示后消失，因此撤下 1.47.1 引入的预览特效/音效模拟：
  - `DrillVisualEditor.DrillPreview` 不再调用 `updateEffects`，不再在 Element 内调用 `Effect.render`，也不再播放 `ambientSound`/`drillSound`；
  - `TurretVisualEditor.Preview` 不再生成/绘制 `shootEffect`，不再播放 `shootSound`。
- 保留贴图、帧动画、钻机待机/运行/释放状态、冲击钻 `burstSmooth` 箭头/发光时序和摇杆模拟本身。
- 特效与音效字段仍可在基本属性页编辑，只是不在贴图动画预览中播放。

## 1.47.4 更新（按原版 BurstDrill 节奏重做冲击钻箭头时序）

- 贴图动画预览不再用固定 2.2 秒循环模拟冲击钻箭头，而是复刻原版 BurstDrill 状态：
  - 新增 `burstProgress` / `burstSmooth` / `burstInvert`；
  - 运行阶段按 `delta * 60` 累积进度，`drillTime` 使用模板值（impact-drill 为 720 tick / 12 秒）；
  - 到达 `drillTime` 时进度回卷并令 `invertTime=1`，箭头完全点亮后再按 `invertedTime` 淡出；
  - `burstSmooth = Mathf.lerpDelta(..., 0.1f)` 与原版相同的平滑追踪；
  - 自动预览「运行」阶段时长改为 `max(2.2s, drillTime/60)`，不再 2.2 秒就切走。
- 游戏内 `WorkshopBurstDrillBuild.drawBurstOverlay` 移除了会导致快速闪一下的 2 秒时间回退，严格使用原版 `smoothProgress`。
- 预览的箭头 / 模糊层 / 发光层均随 `burstSmooth` 变化，与 12 秒产出节奏一致。

## 1.47.3 更新（冲击钻「运行」状态预览也播放箭头动画）

- 之前贴图动画预览里手动点击「运行」时 `phaseTime` 被冻结，导致 BurstDrill 箭头 `fract` 始终为 0，只看到中间噪点/特效，看不到箭头与发光。
- `DrillPreview.drawBurstOverlay` 改为使用真实动画时间 `Time.time` 计算 `fract`，手动「运行」状态也能持续看到：
  - 4 方向箭头逐级点亮
  - 箭头模糊 additive 层
  - 发光层（若模板存在）
- 运行时 `WorkshopBurstDrillBuild.drawBurstOverlay` 也加入 `smoothProgress≈0 && warmup>0` 时的时间回退，避免个别更新时序下箭头不显示。
- 诊断日志已移除。

## 1.47.2 更新（冲击钻运行时补回 BurstDrill 原版箭头发光动画）

- 新增 `WorkshopDrillRenderer.WorkshopBurstDrillBuild extends BurstDrill.BurstDrillBuild`：
  - 修正安装顺序：`BurstDrill` 必须在通用 `Drill` 之前匹配，否则冲击钻会错误使用普通 `WorkshopDrillBuild`，丢失 BurstDrill 的 `smoothProgress`、`invertTime` 和产出动画状态；
  - `updateTile` 调用真正的 `BurstDrillBuild.updateTile`（恢复原版进度、产出与 `lastDrillSpeed`）；
  - 自定义贴图数据存在时先绘制自定义底座/待机/运行/释放贴图，再叠加原版冲击钻动画；
  - 原版冲击钻动态效果：
    1. 顶部反转层 `topInvertRegion`（`invertTime` 使用 `Interp.pow3Out` 淡出）；
    2. 4 方向 × `arrows` 个箭头 `arrowRegion`（按 `smoothProgress` 逐步点亮）；
    3. 箭头模糊层 `arrowBlurRegion`（additive）；
    4. `glowRegion`（additive，强度 `pow(smoothProgress, 3)`）；
  - 没有自定义贴图时直接 `super.draw()`，与模板原版完全一致。
- 自动导入的 `冲击顶部反转 / 冲击箭头 / 冲击箭头模糊 / 冲击发光` 附加层仍保存在编辑数据中用于查看，
  但 BurstDrill 渲染时跳过这些「冲击」自动层，改由原版动态逻辑绘制，避免静态重复叠加；
  `DrillVisualEditor` 预览也同步跳过自动冲击层并显示动态箭头/发光。

## 1.47.1 更新（贴图动画编辑器内模拟特效与音效）

- `DrillVisualEditor.DrillPreview`：
  - 运行时（运行阶段）按 `updateEffectChance` 概率在预览窗口内绘制 `updateEffect`；
  - 进入释放 / 产出阶段时按 `drillEffectRnd` 范围在预览窗口内绘制 `drillEffect`（用 `Pal.accent` 着色）；
  - 运行阶段周期性通过 UI bus 播放 `ambientSound`；释放阶段播放 `drillSound`（支持 `drillSoundPitchRand`）；
  - 所有特效在预览 Element 内用 `Effect.render(...)` 渲染，不污染游戏世界；离开预览后随编辑器重建自然停止。
- `TurretVisualEditor.Preview`：
  - 开火时（摇杆按住、达到 minWarmup 后）在枪口方向渲染炮塔的 `shootEffect`；
  - 同时通过 UI bus 播放 `shootSound`（读取 `shootSoundVolume` / `shootSoundPitch`）；
  - 子弹伤害 / 命中类特效仍需在 `其他属性` 或贴图动画之外观察；预览只模拟炮塔自身 `shootEffect`。
- 特效字段读取使用 `WorkshopProps.findField` 反射，兼容带/不带这些字段的模板。

## 1.47.0 更新（基本属性新增特效栏 + 自制特效）

- 自定义建筑基本属性页新增「特效」栏（有相关字段的方块显示，钻机优先）：
  - 运行特效 `updateEffect`
  - 运行特效概率 `updateEffectChance`
  - 产出特效 `drillEffect`
  - 产出特效概率 `drillEffectChance`
  - 产出特效随机范围 `drillEffectRnd`
  - 字段使用现有特效选择弹窗（含搜索、图标和 ▶ 预览）。
- 新增自制特效 `WorkshopEffects`：
  - `dshMiningSpark`（星尘钻探）：8 向青蓝火花 + 白色扩散环，36 帧；
  - `dshMiningRing`（矿脉脉冲）：琥珀色扩张环 + 轨道小点，48 帧；
  - 两者已加入 `WorkshopProps` 的特效名称表，可在所有特效选择器中选取。
- 新增「套用「星尘钻探」特效预设」按钮：一键把运行特效设为 `dshMiningSpark`（概率 0.18），产出特效设为 `dshMiningRing`（概率 0.25）。
- 仅对拥有上述字段的方块显示对应项；没有字段的其他建筑自动隐藏该栏。

## 1.46.9 更新（冲击钻贴图自动导入补全）

- `BurstDrill` 自动导入从「底座 + top」补全为模板的全部相关区域：
  - `region` → 底座；
  - `topRegion` → 静态待机 / 运行头部；
  - `topInvertRegion` → 「冲击顶部反转」附加层；
  - `arrowRegion` → 「冲击箭头」附加层；
  - `arrowBlurRegion` → 「冲击箭头模糊」附加层（additive）；
  - `glowRegion` → 「冲击发光」附加层（additive）。
- 新增 `DrillVisualData.Layer.additive`：
  - 附加贴图可在编辑页勾选「叠加发光」；
  - 渲染器与编辑预览对 additive 层使用 `Blending.additive`，其余保持 normal。
- 旧数据（已有底座/头部但没有冲击附加层）打开编辑器时也会补导入缺失的冲击覆盖层；
  名字以「冲击」开头的已有附加层不会重复导入。
- 缺失的 Atlas 区域仍通过 `importAtlasRegion` 的 `isFound` 检查跳过，不再生成「OH NO」错误贴图。

## 1.46.8 更新（冲击钻头自动贴图与不旋转修复）

- 修复冲击钻（`BurstDrill`，`impact-drill` 模板）自动导入贴图时显示「OH NO」错误占位图：
  - `BurstDrill` 没有 `-rotator` 贴图；旧代码走通用 `Drill` 分支把缺失的 `rotatorRegion` 当作待机/运行贴图，导出了游戏错误占位图；
  - 现在 `BurstDrill` 单独处理：底座使用 `region`，头部使用 `topRegion` 作为静态待机/运行贴图，释放贴图留空；
  - `importAtlasRegion` 增加 `Core.atlas.isFound` / 错误区域检查，缺失贴图不再导出。
- 修复冲击钻头旋转：
  - `BurstDrill` 自动导入时 `idle/run.spinSpeed` 固定为 0（原版冲击钻头不旋转）；
  - 旧数据若待机/运行贴图文件名含 `rotator`，会重新按 `topRegion` 修正，并把旋转速度归零。
- 修复手机端导入 PNG 失效（SAF content URI）：
  - `WorkshopVisual.importTexture` 不再要求 `source.exists()`；
  - `copyTo` 失败时改用 `readBytes()/writeBytes()` 读取并写入贴图目录。

## 1.46.7 更新（钻机贴图界面：添加贴图按钮 / 附加贴图 / 不旋转型兼容）

- `DrillVisualEditor`：
  - 删除「清除全部自定义贴图（使用默认渲染）」按钮；
  - 顶部按钮栏新增「添加贴图」：选择 PNG 后追加一层附加贴图；
  - 附加贴图使用新的 `DrillVisualData.Layer`（继承 Phase，包含名称、纹理、帧数、列数、帧率、偏移、缩放、旋转速度）；
  - 每层可单独更换/清除贴图、编辑参数或「删除此贴图」；
  - 附加贴图始终叠加在底座与当前待机/运行/释放贴图之上，并在编辑预览中显示。
- 不旋转型钻机兼容：
  - `WorkshopDrillRenderer.facingRotation` 检查 `block.rotate`；非旋转钻机固定旋转为 0，不套用对墙模式的朝向旋转；
  - 附加贴图的旋转只来自自身的 `spinSpeed`，不跟随建筑旋转；
  - 原底座与待机/运行/释放贴图逻辑保持不变。
- `DrillVisualData.copy/hasAnyTexture` 支持附加贴图；没有原贴图但存在附加贴图时也会进入自定义渲染。

## 1.46.6 更新（钻机液体弹窗选择 / 对地模式修复与墙面字段隐藏）

- 钻机「强化液体类型」和「抽水液体目标」的添加液体操作改为弹出选择窗口：
  - `showLiquidPicker` 使用 `content.liquids()` 收集游戏内当前已识别的全部液体（原版、MOD、自定义工坊液体）；
  - 弹窗显示液体图标、本地化名称、搜索框和列表；点击一项即添加并刷新列表；
  - 不再要求玩家记住 `water, slag, oil` 内部名。
- 修复 BeamDrill 类钻机在「对地」模式下仍执行对墙激光逻辑：
  - `WorkshopBeamDrillBuild` 新增地面开采分支：`updateGroundOre` 扫描建筑覆盖的地面矿物（`Tile.drop()`，按 `tier`/`blockedItems` 过滤并优先选择数量最多的矿物）；
  - `updateGroundTile` 使用该钻机的 `drillTime`、`optionalBoostIntensity`、`efficiency` 和液体强化进行地面生产；不再调用 BeamDrill 的墙面激光更新；
  - `shouldConsume`、`drawSelect`、无自定义贴图时的 `draw` 都区分对地/对墙；
  - 切换模式后 `lastMode` 检测会自动刷新地面矿物或墙面朝向；
  - `WorkshopDrillBuild` 也加入模式切换检测，切换对地/对墙后立即重算 dominantItem。
- 对地模式隐藏对墙专用字段：
  - BeamDrill 基础页仅在「对墙」时显示「钻探范围（格）」和「激光宽度」；
  - 对地时显示说明提示，并且「其他属性」页也不再列出这两个字段；
  - 对墙/钻头通用字段（钻探时间、挖掘等级、液体加速强度）保留。

## 1.46.5 更新（液体编辑改版：抽水液体目标 / 强化液体类型 + 逐液体速率）

- **「液体编辑」页分成两大部分**，两部分都有「添加液体」按键和逐液体编辑：
  - **强化液体类型**：钻机的输入 / 强化液体（加速、冷却或必须消耗的输入液体）；每条液体可编辑：
    - **消耗速率**（液体/秒）：写入该液体的实际消耗量，替换原全局 amount；
    - **强化挖掘速率 ×**：该液体生效时的挖掘速度倍率（例如 1.6 表示 1.6 倍速）；
  - **抽水液体目标**（仅 Pump / SolidPump / Fracker 类模板显示）：每条液体可编辑**抽水速率 ×**（模板 pumpAmount 的倍率）；
  - 每条液体都有独立「保存」和「移除」；重复 / 未知内部名不会破坏已有列表；
  - 模板 / 原版导入的液体（例如原钻机的强化液体、SolidPump/Fracker 的 result）会自动列入对应列表并可直接编辑、修改速率或移除，不需要重新导入。
- **数据模型升级**：
  - `Def` 新增 `Seq<DrillLiquidRate> drillLiquids`（liquid / consume / boost）和 `Seq<PumpLiquidRate> pumpLiquids`（liquid / rate），随 `workshop.json` 持久化；
  - `WorkshopCoolant` 新增 `consumeAmounts`（逐液体消耗）、`drillBoostRates`（逐液体强化倍率）；重写 `update(Building)` 与 `efficiency(Building)` 按当前液体取对应消耗量和强化倍率；
  - 强化倍率通过把钻机 `liquidBoostIntensity` / 光束钻机 `optionalBoostIntensity` 对齐为列表中的最大目标值，并用逐液体比例映射到精确倍率；没有液体时仍按原生逻辑运行；
  - 旧版 `drillBoost.include` / `pumpResult` 数据兼容：旧值会自动作为默认条目显示（rate 默认 1）；新界面保存后以 `Def.drillLiquids` / `Def.pumpLiquids` 为准。
- **抽水速率实现**：
  - 普通 `Pump`：自定义 `WorkshopPumpBuild` 会优先匹配地形原生液体到目标列表，未匹配时使用列表第一个目标；`amount` 取该目标的 `rate`，抽水速度按模板 `pumpAmount` 成比例缩放；
  - `SolidPump` / `Fracker`：使用列表第一个目标的液体，并把 `validTiles` 设为该目标的速率倍率，从而修改实际输出量；同时同步 `result` 供原生 UI / 状态显示；
  - 多个抽水目标：普通泵可根据地形液体匹配不同目标；SolidPump/Fracker 只有单输出口，实际使用列表第一个目标（其余保留以便切换 / 后续扩展）。
- 回归测试 **5219 项**通过。

## 1.46.4 更新（钻探模式：对地 / 对墙 / 抽水 + 液体编辑 + 激光钻机动画修正）

- **基本属性新增「钻探模式」三选一：对地 / 对墙 / 抽水模式**：
  - 自动默认：`Drill` / `BurstDrill` → 对地；`BeamDrill` / `WallCrafter` → 对墙；`Pump` / `SolidPump` / `Fracker` → 抽水模式；
  - 选择会保存到 `Def.drillMode`，重新打开或重启后保留；
  - **对墙**：贴图动画默认“发射激光/钻头的一侧朝右”，世界渲染时动画贴图层跟随建筑旋转（rotation 0 = 朝右）；预览右上角显示「对墙 · 默认朝右 →」；
  - **对地**：使用地面矿物检测（如气动 / 冲击 / 爆破钻头）；贴图动画可按需要给钻头设置旋转速度；
  - **抽水**：使用抽水逻辑；预览显示「抽水模式」；抽取液体在液体编辑页设置；
  - 新增 `DrillVisualEditor` 预览与 `WorkshopDrillRenderer` 行为判断；实际生产逻辑仍由模板类型决定（Drill / BeamDrill / WallCrafter / Pump），切换模式不会重写模板类本身的原生算法；`Drill` 类模板切到对墙时由自定义 `WorkshopDrillBuild` 扫描旋转方向前方墙体的 `itemDrop` 进行开采（放置检查仍沿用 Drill 类规则）。
- **修正激光 / 等离子钻机的假旋转动画**：
  - 之前 BeamDrill 自动导入 `topRegion` 后默认以 45°/秒 自转，看起来像钻头在转；实际激光钻机是激光对墙挖掘，本体并不旋转；
  - 现在 BeamDrill 的待机 / 运行 top 覆盖层旋转速度改为 **0**，不再假自转；释放阶段同样保持静态（除非用户自己填入旋转速度）；
  - 预览和实机对墙模式默认朝右，建筑旋转后激光面跟随旋转；`Drill` 类的地面钻头自动导入仍保留运行 180°/秒 的旋转。
- **抽水机纳入钻机统一编辑，液体页改名「液体编辑」**：
  - `WorkshopContent.isDrillBlock()` 现在也识别 `Pump` / `SolidPump` / `Fracker` / `WallCrafter`，这些自定义建筑同样拥有「液体编辑」和「贴图动画」页；
  - 液体编辑页现在分为两部分：
    - **输入液体（加速 / 消耗）**：原钻机液体输入列表，同样支持抽取机所需的输入液体（例如某些泵消耗的液体），保留必选/可选属性；
    - **抽取液体（抽水输出）**：仅抽水机显示，可输入液体内部名（原版 / MOD / 工坊自定义），支持一键恢复原生抽取；
  - 普通 `Pump`：自定义 `WorkshopPumpBuild` 强制 `liquidDrop` 为你设置的抽取液体（不依赖下方地形液体），仍可正常输出 / 消耗电力；
  - `SolidPump` / `Fracker`：同步修改 `result` 字段并强制有效地块，使其输出所选液体；普通抽水机可继续使用模板/地形原生抽取；
  - 所有抽取液体配置保存到 `Def.pumpResult`，重启后保留；抽水模式仍有 idle → run → release 贴图动画（`WorkshopPumpBuild` / `WorkshopSolidPumpBuild` / `WorkshopFrackerBuild`）。
  - `WorkshopDrillRenderer` 同时支持 `WallCrafter` 自定义贴图渲染与释放状态。
- 回归测试 **5219 项**通过。

## 1.46.3 更新（兼容 BeamDrill 类钻机 + 运行模拟尺寸修正）

- **修复从 `plasma-bore`（等离子钻机）等 BeamDrill 导入的自定义钻机仍显示旧界面**：
  - 之前只判断 `instanceof Drill`，而 `plasmaBore` / `BeamDrill`（光束钻机、激光类钻机）继承的是 `Block`，所以“新钻机 14 / ws-block-11”没有进入新的「钻机输入液体」「贴图动画」页，仍显示旧的「弹药 / 兵种」「运行模拟」；
  - 现在 `WorkshopContent.isDrillBlock()` 同时识别 `Drill`（气动钻头、冲击钻头、激光钻头等）和 `BeamDrill`（等离子钻机 / 光束钻机等），所有相关 UI 与液体输入逻辑统一使用该判断；
  - 新增 `WorkshopDrillRenderer.WorkshopBeamDrillBuild`（继承 `BeamDrill.BeamDrillBuild`），与 Drill 共用同一套 idle → run → release 状态机和绘图层；
  - BeamDrill 的「弹药 / 兵种」页也改为「钻机输入液体」，使用同一可输入液体列表；「模拟」/「运行模拟」改为「贴图动画」；
  - BeamDrill 基本属性新增「光束钻机属性」：钻探时间、挖掘等级、钻探范围、激光宽度、液体加速强度；
  - BeamDrill 自动模板导入会导出 `region` 作为底座；若存在 `topRegion` 则作为待机/运行覆盖层（运行 45°/秒 缓慢旋转），释放阶段回退运行贴图减速。真正的光束效果仍需在「其他属性」或后续扩展中配置；可先导入自绘帧序列检验待机/运行/释放状态。
- **修复非钻机建筑的「运行模拟」页面过大、控制栏被挤出屏幕**：
  - 截图中的“显示尺寸 1500×1000”来自 `WorkshopBlockSim` 根据全屏宽度计算出的巨大模拟窗口；现在嵌入编辑器的模拟窗口可用宽度上限收紧到 640 UI，让画布与右侧/下方控制栏同时可见、可用；
  - 钻机不再使用该模拟页（改为贴图动画页），其他建筑（传送带、工厂、电力等）继续使用并已修正尺寸。
- 回归测试 **5219 项**通过。

## 1.46.2 更新（钻机输入液体可输入化 + 钻机贴图动画：待机→运行→释放）

- **钻机的「弹药」页改为可输入的液体输入列表**：
  - 钻机不再显示“该建筑没有弹药或子弹属性”；「弹药 / 兵种」页对钻机改名为「钻机输入液体」；
  - 可逐条查看当前输入液体（图标 + 中文名 + 内部名）并「移除」；
  - 新增文本输入框，可直接填写**液体内部名**（英文逗号 / 空格 / 中文逗号分隔），点击「应用输入液体」生效；
  - 支持原版液体（water、slag、oil、cryofluid…）、MOD 新增液体，以及本工坊自定义液体；输入名称必须是游戏内 `Liquid.name` 内部名；
  - 输入任意未知名称会提示未知液体，不会破坏原来的输入列表；
  - 「清空全部输入液体」后不消耗任何液体，钻机仍可正常运行（只是没有 `liquidBoostIntensity` 液体加速）；
  - 持久化：液体列表记录为 `drillBoost.include` override，同时更新原版/模板钻机的原液体加速消费者为可编辑的 `WorkshopCoolant`（保留原消耗速率与 `booster` 行为，设为 optional，不要求必须有液体）。
- **钻机的「运行模拟」改为「贴图动画」页（与炮塔页同级）**：
  - 新增 `DrillVisualData`：静态底座贴图 + 待机（idle）/ 运行（run）/ 释放（release）三个阶段；
  - 每个阶段可导入 PNG 或横向帧序列精灵表，并设置帧数、列数、帧率、偏移 X/Y、缩放；运行/释放阶段额外可设旋转速度（°/秒）；
  - 预览支持手动切换「待机 / 运行 / 释放」或一键循环演示：待机（循环）→ 运行（循环）→ 释放（播放一次）→ 待机；实机中运行取 `warmup > 0 && lastDrillSpeed > 0`，停止钻探（无矿/满载/断电等）后立即进入释放；
  - 打开钻机贴图动画页时会从模板（冲击钻头 / 气动钻头 / 激光钻头等原版或 MOD 钻机）自动导出底座 `region` 与旋转头 `rotatorRegion` 作为初始草稿：待机使用旋转头静态贴图，运行使用旋转头 + 180°/秒 旋转，释放阶段回退到运行贴图并在 0.45 秒内减速至停止，便于直接用这三种钻机检验；
  - 新增 `WorkshopDrillRenderer`：重写自定义钻机的 `DrillBuild` 工厂，按实际游戏 `DrillBuild.warmup` 与 `lastDrillSpeed` 状态切换 idle / run / release；没有自定义贴图时自动回退原版 `DrillBuild.draw()`（保留模板克隆贴图与旋转）；
  - 所有贴图坐标按贴图像素（32 px = 1 格，游戏内乘 Draw.scl）绘制；在标题栏点「模拟」也会打开钻机的「贴图动画」页。
- 保留其他非炮塔建筑的「运行模拟」页（钻机专属改为贴图动画）。
- 回归测试 **5219 项**通过。

## 1.46.1 更新（解除自定义建筑分类锁定 + 其他建筑功能完善）

- **解除自定义建筑全部类别的「研究中」锁定**：
  - 之前的 `isResearchLocked` 只允许「炮塔」，导致钻机、物品传送带、液体管道、电力、防御、工厂、兵种建筑、功能全部显示黄黑斜纹且点击提示“研究中，未完成”；
  - 现在自定义建筑的所有类别均可正常选中、进入「自定义列表」、导入原版建筑、新建空白建筑、编辑、删除；对应编辑器的数值、需求、建造成本、分类、公共字段都可用；
  - 仍然保留原版/ MOD 自带类别不可删除、仅自定义类别可删除的规则。
- **「添加建造分类」恢复可点击**：
  - 去掉了黄黑斜纹和“研究中”提示，改为正常按钮；
  - 点击后打开已有的“添加建造分类”对话框：可输入类别名称、从 12 个图标中选择建造栏图标；
  - 新类别会保存、立即刷新游戏建造栏 UI，并出现在自定义建筑的类别列表中；也支持在类别设置中重命名/换图标、删除自定义类别。
- **非炮塔建筑新增「运行模拟」入口**：
  - 编辑器标题栏的「模拟」按钮以前只对炮塔开放，现在所有自定义建筑都有；
  - 炮塔仍进入新的「贴图动画」页（内嵌开火/预热模拟）；
  - 非炮塔建筑（钻机、传送带、液体管道、电力、防御、工厂、兵种建筑、功能等）新增「运行模拟」页，内嵌 `WorkshopBlockSim` 真实运行该建筑（原版/模组的真实 updateTile 逻辑、贴图动画、产物等），方便在保存前查看运行效果；
  - 兵种生产计划仍在「弹药 / 兵种」页编辑。
- 已有的 `自定义兵种` / `其他自定义` 的锁定策略不在本次改动范围内。

## 1.46.0 更新（炮塔小图标导入 + 新建炮塔默认沿用双管属性 + 小屏适配）

- **炮塔基本属性 → 名称下方新增「导入炮塔小图标」**：
  - 在名称输入行下方显示当前炮塔图标预览、「导入炮塔小图标」按钮；已有自定义图标时出现「移除」按钮；
  - 导入的 PNG 保存到 `workshop-textures/<炮塔名>-icon.png`，并在 `Def.icon` 中持久化文件名；
  - `WorkshopContent.setTurretIcon` 保存后立即更新 `uiIcon` 与 `fullIcon`，炮塔列表、编辑器标题、数据库等位置同步显示；
  - `WorkshopVisual.installCustomTurret` 每次重装渲染器时都会重新应用自定义图标，启动后不会丢失；新炮塔没有图标时继续使用通用占位图标；
  - 支持移除自定义图标并恢复模板/占位图标；建议使用透明背景的方形 PNG（如 64×64）。
- **每次新建炮塔默认按「双管 / Duo」初始化**：
  - `blankTurret` 现在先用 `WorkshopProps.copyFields(Blocks.duo, ...)` 复制双管的完整配置：生命、护甲、尺寸、建造时间、需求、射速、射程、目标、射击模式等属性全部按双管来；
  - 随后强制清空三类内容：
    - 贴图与动画：不使用双管的 region/drawer，改为空贴图 + 默认 `DrawTurret`，没有贴图层/动画数据；
    - 弹药：清空 `ammoTypes`，不继承双管的铜弹；
    - 冷却：移除全部消费项（含冷却液消费者）并把 `coolant` 置空，不继承双管的冷却液。
  - 新建炮塔的分类保持炮塔、可见性为 shown；之后可在基本属性 / 弹药页 / 贴图动画页自行配置。
  - 旧炮塔数据不受影响，只有之后新建的炮塔采用新默认值。
- **小屏 / 窄屏兼容性优化（贴图动画编辑器）**：
  - 贴图编辑区的四个按钮由单行改为两行紧凑布局，避免竖屏/窄屏按钮挤出屏幕；
  - 矮屏（高度 < 600）时预览窗口高度从 246 降到 188，摇杆缩为 102，减少纵向占用；
  - 右侧详情栏宽度动态计算：窄屏堆叠时占满可用宽度，宽屏最小 240、最大 400；
  - 运动模式曲线编辑器宽度跟随右栏（`rightColumnWidth - 24`，范围 170～280），不再固定 280 被裁切；
  - 炮塔基本属性的图标行可自动换行，适配手机宽度。

## 1.45.9 更新（修复“天谴风格试作”及贴图层级在游戏中偏移 / 散开）

- **根因：预览与游戏世界使用了不同坐标单位**：
  - 编辑器里所有主体 X/Y、关键帧 X/Y、贴图 X/Y 都是**贴图像素单位**；预览按缩放比例 `s` 把像素位置画到窗口里；
  - 但实际游戏渲染直接把同一批像素数值当成 Mindustry **世界单位**使用（世界中 `Draw.scl = 0.25`，1 世界单位 = 4 贴图像素）；
  - 结果：“天谴风格试作”里用像素值写的 `bodyX = 23` 在预览里偏移 23 预览单位，进游戏却偏移 23 世界单位（相当于 92 像素），左右后翼、主刃、炮管条、脊刺全部被放大 4 倍甩到炮塔外面，形成你截图里的“零件围成一圈”；
  - 同时原版部件导入的 `RegionPart.x/moveX` 本身是 **世界单位**，之前直接塞进像素关键帧，导致预览里的运动幅度只有实际游戏的 1/4。
- **统一单位规则：所有层级坐标都按贴图像素存储**：
  - `WorkshopTurretRenderer.drawNewVisualNode` 不再把世界坐标直接传入 `subjectOf`；改为在原点 `(0,0)` 求层级局部像素偏移，再乘 `Draw.scl` 换到世界坐标；
  - 贴图位置、主体位置、关键帧位置、子项嵌套缩放全部使用同一套像素坐标，预览与实机比例一致；
  - 旋转角度（度）、缩放倍率保持无量纲，不受换算影响；
  - 原版 `RegionPart` / `PartMove` 的位移导入时统一乘 `PART_WORLD_TO_PIXEL = 4` 换算成像素（旋转保持原角度）。
- **现有草稿**：
  - 你保存的“天谴风格试作”本身就是按像素坐标生成的，更新后游戏里会和预览完全对齐，不需要重新生成；
  - 如果是早期直接导入的原版部件（旧数据里的后坐/预热位移以世界单位保存，幅度偏小），重新点一次「导入原版炮塔贴图」即可得到换算后的正确幅度。
- 回归测试 **5219 项**通过；预览与实机的缩放变换逻辑现已一致。

## 1.45.8 更新（修复长按拖动丢失触摸焦点、滚轮失效与积木位置跳走）

- **真正根因：拖动过程中重建层级把正在按住的积木行删掉了**：
  - 之前拖动到任何目标槽都会调用 `refreshHierarchy()` 插入占位行，而 `refreshHierarchy()` 会 `clearChildren()` 重建整个层级；
  - Arc Scene2D 在移除演员时会执行 `Scene.unfocus → cancelTouchFocus`，导致正在拖动的 `NodeRow` 从这一刻起再也收不到 `touchDragged / touchUp`；
  - 结果：浮动卡片不再跟随、松手不触发落点、`dragHint` 卡在“拖动中…”、外层 `ScrollPane` 的滚动锁定也不会被释放 → 页面滚轮彻底失效；
  - 如果此前触摸坐标刚好落到空白位置，松手还可能被当成树外空白，出现“积木消失/跑到最下面”的现象。
- **修复：拖动期间不再重建层级，也不移除正在按住的积木行**：
  - 删除拖动时插入真实占位行的逻辑；`computeDropTarget()` 只更新目标 `dropParent / dropBefore`，不再调用 `refreshHierarchy()`；
  - 插入位置改为**独立浮层指示条**（`DropIndicator`，加在 Scene 顶层）：目标行上方/子树下方会显示一条橙色横线，不改变表格布局与页面高度；
  - 浮动卡片副标题实时显示“松手：与下方积木同层 / 作为此积木的子项 / 放到根图层末尾”；
  - 由于原 `NodeRow` 始终留在场景中，它的 `touchDragged / touchUp` 正常到达，松手必然触发 `finishDrop → resetDragState → endHierarchyPress`，滚动锁定和 clamp 也一定会恢复；
  - 保留 `dragGeneration` 和指针释放兜底；指针丢失时拖动卡片会在约 0.2 秒后按最后位置提交落点并清理全部状态。
- **滚轮恢复**：拖动/长按结束后 `ScrollPane` 的 `setScrollingDisabled` 与 `setClamp` 恢复原值并把页面滚回拖动前的视觉位置，积木界面滚轮可继续使用。
- **拖动体验变化**：不再是下方积木实际下移一格，而是用橙色插入线 + 卡片副标题精确指示落点；这样布局稳定、不再因占位行改变页面高度或打断触摸，拖动更可靠。

## 1.45.7 更新（长按积木时锁定页面不偏移 + 放大展开按钮）

- **修复长按积木时整页/积木位置偏移，松手后误落到最下面根层**：
  - 根因不是上一版的“自槽位移动”本身，而是长按选中不同积木时，右侧详情/动画区高度会变化；当页面滚动在底部附近，`ScrollPane.clamp()` 会因内容总高度缩小而自动上拉滚动位置；
  - 页面被上拉后，积木行从指针下方移走，松手时按旧指针坐标计算出来的目标就变成树外空白 → 根图层末尾；
  - 修复：在积木 `touchDown` 时就找到外层 `ScrollPane` 并记录当前 `scrollY`，临时 `setScrollingDisabled(true,true)` + `setClamp(false)`；
  - 长按/拖动期间每帧 `keepHierarchyPin()` 保持滚动位置不变，所以选中变化、占位行插入、右侧面板高度变化都不会让积木行在脚下移动；
  - 松手 / 取消 / 指针丢失释放时恢复 `clamp` 和原滚动开关，并在布局稳定后把页面恢复到拖动前的滚动位置；
  - 仍保留 1.45.6 的“自槽位放下无操作”和“顶部占位槽插入第一个根之前”修复，两层兜底。
- **放大展开/收起按键**：
  - 之前只是 24px 宽的小号 `▾/▸` 文字，几乎点不到、也看不清；
  - 现在改为 28×28 的按钮式方块，带淡橙色背景，使用更大更醒目的 `▼ / ▶`（1.45 倍字号，高对比淡黄色）；
  - 点击判定区从 30px 扩展到 38px，长按该区域仍然进入积木拖动；
  - 无子项的积木保留同宽空位，缩略图与名称仍然对齐；子积木的前端缩进保持不变。
- 现在长按积木只是“抬起拖动卡片”，不会在按住的一瞬间把行偏移或让页面跳动。

## 1.45.6 更新（修复拖动积木误跳到最下面根图层）

- **根因：拖回自身位置时 `move(id, parent, id)` 被当成“追加到末尾”**：
  - 长按积木后如果松手时仍在它自己的行上（常见于只是长按/微移后取消），目标槽是“同父级、排在自己前面”，即 `insertBeforeId == 自己 id`；
  - `TurretVisualData.move` 遍历节点数组时会先跳过正在移动的节点，之后永远找不到 `insertBeforeId`，于是走 `if(!inserted) next[末尾] = moving`，把积木追加到数组末尾；
  - 对根层积木来说，这就表现为“拖了一下/松手后莫名其妙跑到最下面根图层”；对子积木则会变成父级里的最后一个子项。
  - 修复：`move(id, parent, id)` 现在直接作为无操作返回，保留原来的槽位；不会重新排序或追加到末尾。
- **修复顶部占位槽被当成树外空白**：
  - 拖到第一个根积木上方时，占位行会出现在列表最顶端；之前释放在这个顶部占位区会被判定为“不在任何行/行间空隙内”，从而回退到“根图层末尾”；
  - 现在会检查整个图层树（含占位行）的纵向范围：在最顶行之上释放 = 插到第一个根积木之前；在最底行之下释放才 = 根图层末尾；
  - 这样顶部占位槽不会再反复跳动或松手后跑到最下面。
- **子项插入时排除正在移动的积木自己**：
  - `firstChildId(target, excludeMoving)` 会跳过被拖动的节点，拖到原父级下半区时仍会把它放到其他子项之前，而不是因为找到自己而错误追加到末尾。
- 回归测试新增“自身槽位放下不跳到根层末尾/不改变其他节点顺序”的检查。

## 1.45.5 更新（锁定摇杆/曲线拖动时的页面滚动 + 天谴脊刺旋转动画）

- **修复拖动摇杆或运动曲线时整个界面跟着滚动、导致操作被打断**：
  - 根因：编辑器位于页面 `ScrollPane` 中，`Joystick` 和 `CurveEditor` 的触摸事件返回了 true 但没有 `event.stop()`，事件继续冒泡到 `ScrollPane` 的手势监听器；
  - 于是同一根手指/鼠标同时拖动摇杆（或曲线）和滚动整个页面，页面滚动还会抢走触摸焦点，让摇杆/曲线编辑被取消；
  - 修复一：`Joystick` 和 `CurveEditor` 在 `touchDown / touchDragged / touchUp` 都调用 `event.stop()`，不再把拖动传给页面滚动；
  - 修复二：按下时临时调用最近 `ScrollPane.setScrollingDisabled(true, true)` 锁住页面，松手或丢失释放事件时按原滚动开关恢复；
  - 修复三：曲线手柄和摇杆都增加指针释放兜底，避免在窗口外松手后一直保持滚动锁定/激活状态。
- **关键帧新增角度驱动，天谴脊刺恢复旋转展开与后坐**：
  - `Keyframe` 新增 `angle`（主体角度偏移），`angleAt()` 与位置共用同一缓动；
  - `subjectOf` 现在把 `Node.bodyAngle + 关键帧角度` 累加到主体朝向，子项、贴图、辅助圆环同步旋转；
  - 自动导入会把 `RegionPart.moveRot` 和 `PartMove.rot` 导入为关键帧角度（镜像侧乘符号），不再只导入 X/Y 位移；
  - 天谴脊刺 `spine` 现在会生成“·伸缩”父积木（预热：位移 + 旋转 -fi×30°）与“·后坐”贴图子积木（开火：旋转回弹 +35°），预热时向外扇开、开火时弹回；
  - 右侧动画区新增「关键帧角度」输入框，可手动编辑每个关键帧的角度；
  - “天谴风格试作”草稿的脊刺也同步改为带角度旋转的预热/后坐关键帧。
- 已实测导入 `ws-block-9` 后，预热 100% 时预览中的脊刺明显向外扇形展开；选中 `spine` 子项可看到后坐驱动与角度关键帧。
- 回归测试扩展到 **5217 项**，增加角度插值、主体角度累加、关键帧角度深拷贝检查。

## 1.45.4 更新（修复天谴等镜像原版部件的导入错位、叠层与颜色）

- **镜像部件没有翻转，左右全部堆到同一边**：
  - 原版 `RegionPart` 的左右镜像通过 `Draw.xscl *= -1` 在绘制时翻转；`-l` 原始贴图本身画在右侧位置；
  - 之前导入只把左部件的坐标/角度取反，没有设置 `flipX`，导致天谴的 blade / front / back / spine / blade-bar 左侧贴图与右侧重叠，预览成为一团乱片；
  - 现在镜像区域索引 1 的贴图积木会自动设置 `flipX = true`，左右部件正确对称分开。
- **under 部件绘制顺序错误**：
  - 天谴的 front、back、blade-bar、spine 都是 `under = true`，应画在 mid / blade 之下；
  - 自动导入现在先导入 under 部件、再导入普通部件，层级列表与渲染叠放顺序和原版一致；
  - 原先 mid、blade 先被 under 部件覆盖，导致预览中心异常。
- **材质颜色丢失导致白色块**：
  - 天谴的 `blade-bar` 原图是白色、`spine` 原图是灰色，原版通过 `RegionPart.color = Pal.accent` 在绘制时着色；
  - 之前直接导入原图，所以预览里出现白色/灰色条块；
  - 现在导入时会把 `RegionPart.color` 等常量着色烘焙进**导出副本 PNG**（不会修改原版图集），天谴的金橙色炮管条与脊刺恢复正常。
- **延迟进度部件缺失运动**：
  - 天谴脊刺使用 `warmup.delay(fi/5)`、`recoil.delay(fi/5)`，它们与静态 `PartProgress.warmup/recoil` 不是同一实例；
  - 导入逻辑增加回退识别：非后坐的位移字段按预热处理，非预热的 `PartMove` 按后坐处理，因此带延迟的脊刺也会生成“伸缩组 + 后坐贴图”的关键帧。
- **缺失的程序光环/形状部件会明确提示**：
  - 原版天谴还有 ShapePart / HaloPart 等 6 个程序特效部件，它们不包含 PNG，无法写入当前贴图层；
  - 导入时会统计 `omittedEffectParts`，在贴图编辑区顶部显示橙色提示，不再静默丢失。
- 已实测导入 `ws-block-9`（新炮塔 12，模板天谴）后预览恢复对称的天谴主体：蓝灰装甲 + 橙色/金色能量条，左右翼片正确分开，白色错块消失。
- 已知边界：`RegionPart.moveRot` / `PartMove.rot` 这类**旋转动画**尚不能写成关键帧（当前关键帧只驱动主体 X/Y）；光环/形状程序部件仍需后续专门的特效层支持。

## 1.45.3 更新（让多炮管轮流后坐在模拟窗里真正看得见）

- **问题定位**：
  - 多管轮流后坐的数值逻辑本身已跑通（诊断日志确认 `barrelCounter 0→1→2` 对应槽位 `0→1→2` 循环，三根 `原版部件 barrel-1/2/3` 分别带 `recoilIndex = 0/1/2`、驱动为「后坐」且关键帧为 `0s (0,-2) → 1s (0,0)`）；
  - 但自动导入后「原版炮管」默认处于折叠状态，3 个炮管子积木被藏在下面，看起来像没有多管层；
  - 每根炮管 2 像素的后缩在预览里非常小，且被整座炮塔每次开火的后坐晃动掩盖，肉眼几乎分不出来。
- **可见性增强**：
  - 自动导入带子部件的原版炮塔后，自动展开「原版炮管」，三根炮管与各自「后坐槽位 0 / 1 / 2」立刻可见；
  - 模拟预览对带槽位的炮管增加额外的 **2.6 倍预览后坐位移**（仅预览，游戏内保持准确位移）；
  - 模拟窗右上角新增「多管槽位 0 1 2」指示灯：每次开火对应槽位的方块会亮起并放大，能直接看到 0→1→2→0 的交替节奏；
  - 每根炮管的独立后坐和整塔统一后坐会同时存在：整塔每发后退，炮管按各自槽位轮流后缩。
- 验证截图中 `原版部件 炮管-1/2/3` 已自动展开显示，选中 `炮管-1` 时右侧显示「后坐槽位 0」、驱动高亮「后坐」、关键帧 `0s (0,-2)` 与 `1s (0,0)`。
- 若之前保存过 1.45.1 的静态旧部件草稿，重新点一次「导入原版炮塔贴图」或删除旧部件层后可得到带槽位和后坐关键帧的新部件。

## 1.45.2 更新（多炮管轮流后坐 + 后坐槽位设置）

- **多管炮塔按槽位轮流后坐，不再所有炮管一起动**：
  - `TurretVisualData.Node` 新增 `recoilIndex`：`-1` 使用整座炮塔的统一后坐；`0、1、2…` 使用对应炮管的独立后坐槽；
  - 自动导入 `RegionPart` 时会保留原版的 `recoilIndex`，例如旋风的 `炮管-1 / 炮管-2 / 炮管-3` 分别进入槽位 `0 / 1 / 2`；
  - 模拟窗口按 `barrelCounter % recoils` 推进每次发射：第 1 发只弹槽 0 的炮管，第 2 发只弹槽 1，第 3 发只弹槽 2，然后循环；
  - 整体后坐与每根炮管的后坐在 `recoilTime` 内线性回落，和原版炮塔一致；
  - 实战渲染把 `TurretBuild.curRecoils` 数组传给层级，多管轮流后坐在游戏里同样生效；
  - 未分配槽位的部件（Salvo 等 `recoilIndex = -1` 的部件）继续共用整座炮塔的统一后坐。
- **右侧详情可直接编辑「后坐槽位」**：
  - `-1` = 整塔共用；`0、1、2…` = 单个炮管槽位；
  - 自建多管炮塔时，先在「基本属性」把「后坐力槽数 / recoils」设为炮管数量，再给对应图层填槽位即可；
  - 槽位超出炮塔槽数时会安全回退到整塔后坐。
- **模拟开火节奏修正**：预热达到 `minWarmup` 的第一时间立刻发射第一发，之后按 `reload` 周期连发，不再额外空等一个装填周期。
- 回归测试扩展到 **5210 项**，新增单槽独立后坐、槽位隔离、越界回退和槽位字段深拷贝检查。

## 1.45.1 更新（炮塔模拟出现真实可见的炮管后坐）

- **修复自动导入的原版部件没有后坐运动**：
  - 之前导入 `RegionPart` 只复制了静态贴图和待机位置，把部件的 `progress / moveX / moveY / moves` 全部丢掉了；
  - 典型例子是旋风（Cyclone）的三根炮管：原版是 `progress = recoil, moveY = -2`，但导入后只是三张静止贴图，模拟开火时自然看不到炮管后缩；
  - 现在自动导入会读取 `RegionPart.progress` 与 `moves`，把预热位移和后坐位移转换成可编辑关键帧和对应驱动：
    - 只有一种运动 → 贴图积木直接设为「预热」或「后坐」关键帧；
    - 同时有预热和后坐 → 自动拆成“·伸缩”父积木（预热）+ 贴图子积木（后坐），与“天谴风格试作”相同的两级结构；
    - 旋风的三根炮管现在自动得到 `后坐` 驱动与关键帧：`#1 0s (0,-2)` → `#2 1s (0,0)`，即开火瞬间后缩 2 像素再回到待机位置；
  - 同样的转换对 Salvo（齐射）等带 `warmup + recoil` 位移的原版部件生效。
- **模拟中的后坐反馈更明显**：
  - 模拟预览对整座炮塔的后坐位移增加 **2.6 倍预览放大**（仅影响草图预览，游戏内仍按炮塔真实数值）；
  - 预览适配比例从 `1/1.35` 放大到 `1/1.2`，炮塔显示更大，后坐更容易看清；
  - 每次开火瞬间在炮口位置绘制短暂的橙白色脉冲，与整体后坐、部件后坐同时出现；
  - 实际游戏渲染同样读取 `tb.curRecoil`，导入的后坐关键帧会在炮塔真正开火时生效。
- **驱动按钮缩为「循环 / 预热 / 后坐」**，右侧面板更紧凑清晰；选中积木的动画区会高亮当前驱动。
- 已实测重新打开 `ws-block-8` 自动导入后，`原版部件 炮管-1/2/3` 均带“后坐”驱动和 `0s (0,-2) → 1s (0,0)` 关键帧。

## 1.45.0 更新（关键帧三态驱动 + “天谴风格”原创分层试作）

- **关键帧新增三种运行驱动（每个积木单独选择）**：
  - `关键帧循环`：保留原有行为，按记录的秒数独立循环，适合待机呼吸/光环；
  - `预热展开`：把预热进度 0→1 映射到该积木关键帧总时长，适合刀片、前翼、后翼、脊刺伸出；
  - `开火后坐`：开火瞬间后坐=1 对应第一个关键帧，回弹到 0 时走到最后一个关键帧，适合炮管/叶片后坐回收；
  - 由于父节点和子节点可以选不同驱动，推荐用“伸缩组（父，预热展开）+ 后坐贴图（子，开火后坐）”组合，复现原版部件同时受 warmup 与 recoil 驱动的效果。
- **模拟窗口新增预热状态机**：
  - 按住摇杆时按炮塔的 `shootWarmupSpeed` 从 0 预热到 1，并按 `minWarmup` 判定能否开火；
  - 松开摇杆后：停止开火/后坐，但按 `warmupMaintainTime` 保持预热，之后按预热速度回落；
  - 仍由摇杆控制朝向；不碰摇杆不自动旋转；状态栏显示当前预热百分比、装填与后坐值。
- **实际游戏渲染接入真实状态**：`WorkshopTurretRenderer` 把炮塔运行时的 `warmup()` 和 `curRecoil` 传给层级；层级的预热/后坐关键帧会随炮塔真实预热、开火后坐变化，而不是只会在预览里播放。
- **新增「天谴风格试作」按钮（不复制原版天谴）**：
  - 在贴图编辑区按钮行，点击并确认后，会用**程序即时绘制的原创几何贴图**（蓝灰装甲 + 青色能量 + 琥珀光条，不读取、不复制原版天谴或任何原版贴图）生成一套 40 余个积木的草稿；
  - 结构：固定底座 → 主体（跟炮塔朝向）→ 中段装甲 → 5 个发射点；左右各一组后翼/主刃/前翼，3 条炮管条，4 根脊刺；
  - 每侧的伸缩组使用「预热展开」（外移/前伸），贴图子项使用「开火后坐」（开火瞬间后缩再恢复），脊刺按序号设置静态倾角，左侧贴图使用 X 轴翻转；
  - 生成的 PNG 保存在 `workshop-textures/<炮塔名>-smite-style-*.png`，只作用于当前编辑草稿，点「取消」可全部放弃，不会自动改写你的存档或原版内容。
- **要在自建炮塔上接近天谴的运行节奏**：在「基本属性」中手动参考设置 `reload=100`、`recoil=2`、`rotateSpeed=1.5`、`shootWarmupSpeed=0.04`、`minWarmup=0.99`、`warmupMaintainTime=120`、`shootY=15`（不复制原版炮塔）；贴图编辑区点「天谴风格试作」后可逐项改关键帧与驱动。
  - 说明：当前层系统只覆盖贴图位移/翻转/预热/后坐与发射点标记；原版天谴的 5 管交替弹道、子弹类型、冷却、光环程序形状不在贴图编辑器的复刻范围内，需要作为后续玩法扩展。
- 回归测试扩展到 **5205 项**，新增循环/预热/后坐三种驱动的时间映射、后坐首帧语义和旧接口兼容检查。

## 1.44.0 更新（修复重复拖动、增加 X/Y 轴翻转、模拟开火改由摇杆控制）

- **修复积木拖出后无法再次拖入其他层级 / 拖动提示残留**：
  - 根本原因在于之前只有名称/空白文字区域接受长按，缩略图和展开箭头会自己吃掉按下事件；积木拖出后再次拖拽时非常容易按到这两块而无反应。现在整张积木卡片（箭头、缩略图、名称、空白处）都是拖动面，只有「导入贴图」按钮保留独立点击；
  - 短按卡片任意非按钮位置选中；短按左侧箭头展开/收起；长按 1 秒后从卡片任意位置都能开始浮动拖动；
  - 增加拖动代次 `dragGeneration`：新的长按会作废上一轮仍排队的回调，避免旧回调在松手后再次写入“拖动中…”提示；
  - 所有结束路径统一走 `resetDragState()`：一次清空浮动卡片、占位行、拖动标记和提示文字；
  - 松开指针时若 Scene2D 收不到 `touchUp`（例如在窗口外松手），浮动卡片会在约 0.2 秒后按最后指针位置**提交落点**，随后清空占位与提示；不再停留在“拖动中”状态；
  - 摇杆和未满 1 秒的长按也加入指针释放检测，松手事件丢失后不会继续开火或迟发拖动。
- **右侧详情新增 X 轴 / Y 轴翻转**：
  - `TurretVisualData.Node` 新增 `flipX`、`flipY`，随层级数据一起深拷贝、保存和读取；
  - 选中贴图积木后，右侧「跟随炮塔朝向」下方显示 **X轴翻转**（左右镜像）和 **Y轴翻转**（上下镜像）两个复选框；
  - 翻转通过复制并翻转贴图 UV 实现，只影响当前贴图，不移动主体、不改变旋转数值，也不影响其他积木；
  - 模拟窗口、实际游戏炮塔渲染、积木缩略图和拖动浮动卡片都会同步显示翻转结果。
- **模拟窗口发射只在操控摇杆时运行**：
  - 不操作摇杆时，炮塔保持上次朝向静止待机，不再自动播放后坐/发射，也不会自动转动；
  - 按住摇杆时炮塔才跟随摇杆转向，并按 `reload` / `recoil` / `recoilTime` 模拟开火后坐；松开摇杆立即停止后坐模拟并复位计时；
  - 摇杆提示与模拟状态文字更新为「按住拖动转向并开火」「摇杆操控时开火」。
- 回归测试扩展到 **5193 项**，增加翻转字段深拷贝、UV 镜像不修改共享贴图、连续把子项拖出到根层再拖回原父级/其他槽位的重复移动检查。

## 1.43.4 更新（修复齐射子部件贴图、拖动提示残留，并增强积木层级显示）

- **修复齐射（Salvo）等炮塔的子部件贴图不显示**：
  - 原因：1.43.1 的自动导入只读取 `DrawTurret.icons()`，其中只有底座 / 界面预览图标 / 顶层，没有模板 `DrawTurret.parts` 里真正绘制的子部件；切到替换模板后，`salvo-side-r`、`salvo-side-l`、`salvo-barrel` 等部件全部消失；
  - 现在自动导入会遍历模板 `parts` 中的 `RegionPart`，逐个导出其 `regions`（支持左右镜像部件），作为主体的可编辑子积木加入层级树；
  - 改为优先导入实际渲染区域：底座使用 `drawer.base`，主体使用 `block.region`，顶层使用 `drawer.top`，不再把带描边和全套部件的界面预览图标错当主体贴图；
  - 像 Salvo 这种没有单独主体贴图、全由部件组成的炮塔，会新建一个「◇ 原版炮塔」主体分组，把 side 右 / side 左 / 炮管作为它的子积木；
  - 子部件保留 `RegionPart` 的待机位置与镜像关系，并默认跟随炮塔朝向、随父主体移动；
  - 已实测 Salvo（ws-block-4）自动导入出底座、炮塔分组和 3 个子部件，预览能完整显示四管炮塔。
- **修复拖动提示不消失**：
  - `removeGhost()` 现在同时清空“拖动中：松手后…”提示，松手 / 取消都会统一清理提示、占位行和浮动卡片；
  - 增加指针释放兜底：若松开鼠标时指针在窗口外（Scene2D 收不到 `touchUp`），浮动卡片会在约 0.2 秒后自动结束拖动并恢复列表，不再残留提示或占位；
  - 同时兼容触摸与桌面鼠标左键的按下检测。
- **积木与子积木显示增强**：
  - 每个积木改为独立卡片：深色卡片底、交替底色、细边框；选中项用橙色底、橙色描边与左侧强调条；
  - 积木高度从 36 提高到 42，缩略图放大到 32，展开箭头使用强调色并增大；
  - **子积木整块卡片（包括背景与左边缘）按层级向右缩进 20px**，不再只是内容内部加空白；因此子积木前端明显比父级短，同时绘制树形连接折线帮助识别父子关系；
  - 拖动占位行也按目标层级同步缩进；
  - 没有贴图的分组积木显示「◇」标记与蓝色占位缩略图，便于区分。

## 1.43.3 更新（图层拖动改为跟随鼠标的浮动卡片）

- 贴图编辑区的拖动不再只显示文字提示和占位条，而是像画世界等绘图软件的图层列表一样动态跟随鼠标：
  - 长按 1 秒后，原积木变为半透明占位，同时从指针位置抬起一张高亮浮动卡片；
  - 卡片包含贴图缩略图（发射点为十字标记）、图层名称、左侧强调条、阴影与「拖动图层 · 松手放置」提示，并会随指针实时移动；
  - 卡片会记住按下时的抓取位置，不会在开始拖动时突然跳到鼠标中心；指针靠近屏幕边缘时卡片仍会限制在可视区域内；
  - 移动过程中，橙色占位条实时移到目标插入位置：上半区=同层排到目标前，下半区=目标自动展开并成为其首个子项，积木间隙=与下方积木同层并让出位置，树外空白=根图层末尾；
  - 松手、取消或编辑器离开场景时浮动卡片自动移除，不会残留在界面顶层；
  - 仍保留长按 1 秒的触发门槛，单击积木只进行选中，不会误拖动。

## 1.43.2 更新（修复原版贴图自动导入、层级拖放与三控制点运动曲线）

- **修复“导入原版炮塔贴图”在游戏内必定失败**：
  - 1.43.1 在编辑页调用 `Core.atlas.getPixmap`，Mindustry 160.8 在 `createIcons` 结束后已释放图集像素，会抛出 `Calling getPixmap outside of createIcons is not supported!`，导致新建编辑器里始终没有自动图层；
  - 现在通过离屏 `FrameBuffer` 复制图集区域并写成独立 PNG，不依赖已释放的图集缓存，支持原版 / MOD / 旋转打包的图集区域，保留透明通道；
  - 已实测 Fuse（fuse，ws-block-6）和 Salvo（salvo，ws-block-4）自动导入出底座、炮管图层，生成的 PNG 方向、尺寸与透明度正确；
  - 「导入原版炮塔贴图」按钮改为强制重新导入，不再被 `originalImported` 标记拦住；旧草稿或删掉图层后可手动重新导入。
- **模拟窗口按炮塔真实数值运行**：
  - 修正摇杆方向：场景坐标向上为北，炮塔贴图 `drawrot = 游戏朝向 - 90°`；摇杆不再反向，也不会在未操作时自动旋转；
  - 使用炮塔的 `reload`（装填时间）驱动发射节奏、`recoil` 与 `recoilTime`（或装填时间）驱动后坐，模拟标题实时显示这两个数值；
  - 跟随炮塔朝向的图层（默认原版炮管）会同步后坐位移，固定底座保持不动；预览会按所有贴图的尺寸自动适配大小；
  - 纯空白炮塔没有模板贴图时，预览区显示“请新建贴图并导入 PNG”，而不是一片无提示的黑屏。
- **重新实现层级积木的长按拖放**：
  - 积木最左改为展开/收起箭头（有子项才显示），其后是缩略图、名称和「导入贴图」；长按整块积木的名称/空白区 1 秒开始拖动；
  - 修复第一次长按会因选中刷新而销毁被按住的积木、导致拖不动的根因：选中只刷新右侧详情/动画和行高亮，不再重建层级；
  - 拖动中显示橙色的“让出位置”占位行：放下半区时目标自动展开并显示子项占位，放在两个积木之间时靠下的积木整体下移一格，空出的位置与该积木同层；
  - 松手后真正重排图层；禁止把积木拖进自己或自己的子项；拖到树外空白处作为根图层追加到末尾。
- **关键帧与运动模式曲线**：
  - 「添加关键帧」默认沿用上一个关键帧（或当前主体）的 X/Y，不再跳回待机位置；
  - 运动模式改为三段可拖速度曲线：左、中、右三个点都可上下拖动，分别控制这一段开始、中间、结束时的速度；中间横线为匀速，向上更快、向下更慢；
  - 速度曲线先积分再归一化，所以无论曲线形状如何，都会在关键帧记录的时间准确到达下一位置；
  - 新增「恢复匀速」按钮；旧数据只有单一 `curve` 值时，开始/结束点默认为 0，保持兼容。
- **其它修正**：
  - 弹药发射点只在编辑器预览中显示十字标记，不再在实际游戏世界中的炮塔上绘制彩色圆圈（它仍可作为子图层的变换父节点）；
  - 新增纯 Java 回归测试 `tools/TurretVisualDataTest.java`，覆盖层级增删/移动/深拷贝、主体与贴图变换、关键帧插值以及三控制点速度曲线的单调性与归一化。

## 1.43.1 更新（贴图动画页按草图重排 + 原版炮塔贴图自动导入）

- 从零打开贴图动画页时，自动把模板 / 原版炮塔的贴图导出为独立 PNG 图层并加入层级树：
  - 通过 `DrawTurret.icons(template)` 读取原版底座、炮管以及附带层级贴图；
  - `WorkshopVisual.importAtlasRegion` 用 `Core.atlas.getPixmap(region).crop()` + `PixmapIO.writePng` 写入 `workshop-textures`，再由新层级节点引用；
  - 第一个图层命名为「原版底座」，默认 `followAim=false`（固定底座）；「原版炮管」默认 `followAim=true`（跟随炮塔朝向）；
  - 自动导入后 `TurretVisualData.replaceTemplate=true`，新渲染器不再重复绘制模板底座/炮管，而由新节点绘制；可由右侧「跟随炮塔朝向」开关修改静态/动态属性；
  - 另外提供「导入原版炮塔贴图」按钮，旧草稿或删掉原版图层后可以手动导入。
- UI 按草图重排为左右两栏：
  - 左栏：上左竖排「取消 / 确定」按钮 + 摇杆，旁边模拟窗口；下方为贴图编辑区（新建贴图 / 新建弹药发射点 / 导入原版炮塔贴图 + 层级积木）；
  - 右栏：上方详细编辑页（主体角度/X/Y/大小、贴图角度/X/Y/大小、跟随炮塔朝向开关），下方动画列表 / 运动模式曲线；
  - 窄屏自动改为上下堆叠，避免竖屏手机挤压。
- `WorkshopTurretRenderer` 支持 `replaceTemplate` 和节点的 `followAim`：
  - `followAim=false` 的根节点固定在建筑中心，不受炮塔旋转/后坐影响；
  - `followAim=true` 的根节点跟随炮塔角度与后坐；
  - 自动导入的底座和炮管即按此规则绘制。

## 1.43.0 更新（全新炮塔贴图/动画编辑器）

- **旧版贴图/动画系统全部舍弃**：
  - 旧的「外观 / 贴图动画」入口已从自定义建筑、兵种和其他内容中移除；
  - `WorkshopVisual.applyAll` 不再应用旧 `WorkshopContent.Visual`，旧数据保留在 workshop.json 但忽略；
  - 炮塔旧贴图/动画控件、旧模拟器不再作为编辑入口；新的编辑器只存在于自定义炮塔的「贴图动画」页和头部「模拟」按钮。
- 新增 `TurretVisualData`：
  - `Node[] nodes`、`Node.parent` 构成树状图层；每个 Node 有主体变换（bodyAngle/bodyX/bodyY/bodyScale）、贴图相对变换（texAngle/texX/texY/texScale）、`emitter` 标记与 `Keyframe[] keys`；
  - 主体移动/旋转/缩放时贴图与所有子项跟随；只改贴图时主体不动；
  - 主体层级变换 `subjectOf`、贴图变换 `textureOf`、位置动画评估 `positionAt`、曲线缓动 `ease`；
  - 新数据存在 `Def.turretVisual`，确认后由 `WorkshopContent.saveTurretVisualData` 保存。
- 新编辑器 `TurretVisualEditor`（`TurretVisualEditor.java`）：
  - 顶部左侧「取消 / 确定」、下方新摇杆 `Joystick`（拖动改变炮塔朝向），旁边全新 `Preview` 模拟窗口（通过模板炮塔 base/barrel 贴图 + 当前炮塔 reload/recoil 值模拟旋转/后坐；不再使用旧贴图系统）；
  - 「新建贴图」「新建弹药发射点」按钮：新节点默认加入根层；
  - 层级积木树：展开/收起箭头（有子项才显示，默认折叠）、贴图缩略图、导入贴图按钮；长按 `≡` / 空白 1 秒拖动，放到积木上半区=同层、下半区=子项、积木之间=与下层同层并让下层后移、空白=根层；
  - 单击积木：模拟窗口绘制选中贴图的橙色轮廓、角度圆环、黄色 X 轴线、蓝色 Y 轴线；右侧显示详细编辑：主体角度/X/Y/大小，贴图角度/X/Y/大小（发射点只有主体字段）；
  - 右下动画区：添加关键帧（记录位置 X/Y，默认 0、1s 递增）、关键帧列表、删除、时间/X/Y 编辑、运动模式曲线 `CurveEditor`（可拖动中心改变曲线，正曲线更快、负曲线更慢）。
- 新渲染接入 `WorkshopTurretRenderer.newVisual`：存在新节点时使用新层级绘制（主体/贴图变换 + 关键帧位置），否则回退模板渲染；旧 `Visual` 字段不再参与炮塔绘制。
- 子项 `TurretVisualData.Node` 同时保留在编辑器 draft 中；取消丢弃 draft，确认才写入存档并即时重装炮塔渲染器。

## 1.42.7 更新（修复自定义冷却液与冷却液依赖过滤器不同步）

- 根因：开启「是否依赖冷却液」时，代码会额外创建一个非 optional 的 `ConsumeCoolant` 门控消费者。这个门控仍使用原版默认过滤器（只接受水 / 冷冻液等原版 coolant），没有跟随 `WorkshopCoolant` 的 `included` / `excluded` 列表。
  - 结果：列表里只添加石油时，门控仍要求水 / 冷冻液，石油不能直接输入；只保留石油冷却液时，水 / 冷冻液仍可通过门控输入。
- 修复：
  - 新增 `syncCoolantGateFilter(Turret)`：把冷却液门的 `filter` 直接绑定到 `WorkshopCoolant.filter`，同步 `amount` 并重新初始化消费者；
  - 在 `applyCoolantEnabled`、`applyCoolantRequired`、`addCoolantLiquid`、`removeCoolantLiquid` 后同步；
  - 在加载后的 `applyPostInitOverrides` 重建自定义冷却液过滤器后同步；
  - 运行时 `coolant.include` / `coolant.exclude` 属性修改后同步；
  - 这样依赖冷却液门与增益冷却液过滤器始终一致：列表中只包含石油时，只接受石油；移除水 / 冷冻液后，它们不再被接受。

## 1.42.6 更新（弹药编辑窗口支持手机横竖屏切换）

- 修复打开「编辑子弹」窗口后旋转屏幕，窗口仍保持旧方向布局、内容被裁切，必须退回上一页才重新排布的问题。
- `showBulletEditor` 新增独立的 `ResizeEvent` 监听器：
  - 旋转/窗口尺寸变化时重新计算右侧 `ScrollPane` 的可用宽度与高度（同时为左侧分类栏与右侧分裂层级圆点预留空间）；
  - 用最小 pane 宽度 (`180`) / 高度 (`200`) 适配竖屏窄屏；
  - 更新 `paneCell` 尺寸后调用 `invalidateHierarchy()`、`pack()`、`centerWindow()`，使对话框在当前方向居中并完整显示；
  - 对话框隐藏时自动 `Events.remove(ResizeEvent.class, ...)`，避免监听器泄漏；
  - 嵌套的分裂弹药编辑窗口也各自拥有 resize 监听器，旋转时同步适配。
- 旋转时主工坊窗口仍通过 `pendingRebuild` 在子弹编辑器关闭后重建，确保返回上一页时布局已经是新方向。

## 1.42.5 更新（卡死保护子弹阶段改为删除兵种死亡印痕）

- 第 3 档现在会实际**删除**现有的全部 `mindustry.gen.Decal`：
  - 遍历 `Groups.draw` 快照，对每个 `Decal` 调用 `decal.remove()`；
  - 左下角提示实际删除数量；
  - 第 3 档期间仍设置 `hideDecals=true`，新产生的死亡印痕也不会渲染；每次 10 秒检测时再次清理阶段 ≥ 3 的残留印痕；
  - 恢复性能或退出时隐藏标记随 `restoreAll()` 还原（已删除的印痕不会恢复）。

## 1.42.4 更新（卡死保护子弹阶段同时隐藏兵种死亡印痕）

- 卡死保护第 3 档（停止子弹渲染）现在同时设置 `hideDecals=true`：
  - 在自定义 `Groups.draw` 过滤器中跳过 `mindustry.gen.Decal`（`DecalComp`：兵种残骸/ scorch / rubble 等死亡印痕）；
  - 子弹本身仍跳过渲染，印痕也不再绘制；
  - 恢复性能或退出时 `hideDecals` 会与其它渲染标记一起还原。
- 提示文字更新为「已停止子弹与兵种死亡印痕渲染」。

## 1.42.3 更新（兵种检测与主机侧 20% 抹除）

- 性能设置新增兵种检测相关项：
  - `兵种检测`：默认 `25000`，可设置；检测值为当前 `Groups.unit.size`（全部单位总数）。
  - `兵种抹除触发 FPS`：默认 `5`
  - `兵种抹除触发 TPS`：默认 `1`
- 触发条件：
  - 必须是主机（单人游戏或多人服务器主机）；`net.client()` 为 true 时（作为客户端加入他人服务器）完全跳过；
  - 当前 FPS < 兵种抹除触发 FPS **且** 当前 TPS < 兵种抹除触发 TPS；
  - 当前单位总数 > 兵种检测值。
- 抹除逻辑：
  - 按单位类型（`UnitType`）分组，对每个类型随机移除该类型约 20%（`floor(count * 0.2)`，至少保证类型内有足够数量时才移除）；
  - 若所有类型都因数量太少得到 0，则回退为全局随机移除总数约 20% 的单位；
  - 跳过玩家正在操控的单位（`isPlayer()`）；
  - 只调用 `Unit.remove()`（主机侧权威删除，不修改兵种模板）；每个 10 秒检测周期最多执行一次；
  - 左下角提示检测值、设置值与本次实际抹除数量。
- 与卡死保护独立：即使关闭卡死保护，只要兵种抹除三个条件满足仍会按检测周期执行（阈值设为 0 或负数即可让对应条件不成立）。

## 1.42.2 更新（卡死保护 TPS / FPS 独立阈值 + 固定退出条件）

- 性能设置中的阈值拆分为两个独立输入：
  - `最小 TPS`：默认 `1`
  - `最小 FPS`：默认 `5`
- 每次 10 秒检测推进保护档位的条件改为必须**同时满足**：
  - `FPS < 最小 FPS` **且** `TPS < 最小 TPS`
  - 只有一项低于阈值不会触发关闭画面档位。
- 退出至主菜单的条件固定为：四档保护（环境光/大气层 → 建筑特效/动态液体 → 子弹渲染 → 兵种/建筑渲染）之后，必须同时满足
  - `FPS < 1` **且** `TPS < 1`
  - 这两个 `1` 为硬编码，不可通过设置修改。
- 触发时的左下角提示会同时显示当前 FPS/TPS 与对应设置阈值；恢复后仍会自动还原画面设置。

## 1.42.1 更新（修复性能渲染分组索引崩溃）

- 修复进入世界后 `EffectState.clipSize` 的 `NullPointerException`：
  - 1.42.0 用来实现子弹渲染上限的自定义 `Groups.draw` 分组在构造时没有传入 `EntityIndexer`；
  - Mindustry 生成实体的 `remove()` 会使用 `index__draw` 调用 `Groups.draw.removeIndex(...)`，索引失效后误删其它 drawable，被回收的 `EffectState.effect` 变成 null 后仍留在绘制列表里，导致下一帧 `clipSize()` 崩溃；
  - 现在 `WorkshopPerformance.RenderGroup` 传入索引器，通过公开的 `setIndex__draw(int)` 维护真实的绘制索引（并带反射字段回退）；
  - 同时保留子弹渲染上限与卡死保护的所有逻辑。

## 1.42.0 更新（弹药编辑分栏 / 分裂弹药递归编辑 / 自定义工坊设置与性能保护）

### 弹药编辑界面分栏

- 左侧新增四个分类按钮：`基础属性` / `炮塔外观` / `单位属性` / `其他属性`。
- 基础属性集中列出：
  - 伤害、范围伤害、范围伤害半径、范围伤害穿透、子弹速度、子弹寿命、加速度；
  - 穿透、无限穿透（开启时自动开启穿透，并设置 `pierceCap=-1`）、穿透上限（-1 表示无限）、穿透建筑；
  - 对空（`collidesAir`）、对地（`collidesGround`）、对建筑（`collidesTiles`）；
  - 装填倍率（`ammoMultiplier`）、速率加成（`reloadMultiplier`）、索敌射程加成（`rangeChange`）；
  - 状态效果、状态维持时长、状态概率（%）；闪电数量、闪电伤害、闪电长度；
  - 分裂弹药相关字段（见下）。
- 炮塔外观分类：显示当前子弹的全部 Sound / Color / Effect 字段；选择列表中的 ▶ 仍可试听 / 预览。
- 单位属性分类：
  - 显示 `spawnUnit`、`despawnUnit`、`despawnUnitChance`、`despawnUnitCount`、`despawnUnitRadius`、`spawnBulletRandomSpread`、`createChance`；
  - 当生成单位是**自定义兵种**时，直接在该页显示并编辑它的全部可编辑属性（包括 Effect / Sound 字段）；
  - 生成单位是原版兵种时提示并提供一个「复制为自定义兵种并编辑」按钮，不直接修改原版（避免再次出现原版被覆盖的问题）；点击后会创建自定义兵种副本并把 `spawnUnit` / `despawnUnit` 切换到该副本。
- 其他属性分类：只显示未被以上分类收纳的剩余字段，避免重复。

### 分裂弹药递归编辑

- `弹药是否分裂` 开关：开启时创建独立的 `fragBullet` 并记录到持久化 override；关闭时移除并清理所有 `fragBullet.*` 分支 override。
- 新建分裂弹时 `fragBullets` 默认为 `0`；必须 `分裂数量 ≥ 1` 且已开启分裂，才能点击「编辑分裂弹」。
- 分裂弹药编辑器有与主子弹相同的四个分类；可继续无限层级编辑（保护上限 8 层）。
- 每进入一层分裂编辑，编辑器右侧会显示祖先子弹 `frontColor` 的小圆点（14px），层级越深圆点越多；回到主子弹不显示。
- 新增 `WorkshopProps`/`WorkshopContent` 支持：`bulletAt`、`ensureFragBullet`、`removeFragBullet`、`fragBullet=add/remove` override 写入。

### 设置：自定义工坊

- 设置中原来的语言分类改名为 **自定义工坊**，中英文切换作为其中一部分保留。
- 新增 **性能** 子卡片：
  - `子弹渲染上限`：默认 5000，可输入任意整数（负数 = 不限制）；通过替换客户端 `Groups.draw` 渲染分组，在每帧绘制时跳过超过上限的可见子弹（子弹仍正常飞行/结算）；设为 0 时完全不渲染子弹；
  - `卡死保护`：开关 + `最小 TPS / FPS`（默认 1）。按真实时间每 10 秒检测一次，连续低于阈值时按顺序：
    1. 关闭环境光（`renderer.drawLight=false`）与行星大气层（`atmosphere=false`）
    2. 关闭建筑特效（`renderer.enableEffects=false`）、动态液体（`renderer.animateWater=false`），跳过特效渲染
    3. 停止子弹渲染
    4. 停止兵种与建筑渲染
    5. 仍低于阈值 → 退出至主菜单（`logic.reset()`）
  - 每一步和恢复都在左下角弹窗提示；恢复后自动还原画面设置；`atmosphere` 原值会在启动时做崩溃恢复。

## 1.41.19 更新（预览按钮移入特效/音效选择列表）

- 预览按钮从字段行移到特效/音效选择列表中，每个选项左侧一个 `▶` 播放按钮：
  - 特效列表点击 `▶` 打开「特效预览」窗口播放该特效；
  - 音效列表点击 `▶` 使用 UI bus 试听该音效；
  - 点击选项本身仍正常选择并关闭列表；
  - 关闭选择列表时停止正在预览的音效；
  - 字段行保留选择按钮，选择后按钮文字仍即时刷新。

## 1.41.18 更新（弹药编辑特效/音效显示刷新 + 特效/音效预览按钮）

- 修复弹药编辑界面中选择新的特效 / 音效后，字段按钮仍显示旧值：
  - 选择结果现在直接 `setText` 更新当前子弹编辑器的字段按钮，不再依赖主界面 rebuild；
  - 同时更新预览按钮使用的当前 Effect / Sound 引用。
- 特效 / 音效字段新增 **预览按钮**（位于选择按钮左侧，图标 `play`）：
  - 音效：按原版世界处理器 `previewSound` 方式使用 `control.sound.uiBus` 播放，重复点击会先停止上一个预览，双击同一音效可停止；
  - 特效：打开一个「特效预览」小窗口，用 `Effect.render(...)` 在窗口内循环播放该特效；
  - 颜色字段在选色后也会直接刷新色块与十六进制值，不依赖 rebuild。
- 保持 1.41.17 的滚动位置恢复逻辑。

## 1.41.17 更新（列表修改时间 / 编辑 UI 不重置 / 移除抛射炮设置 / NewHorizon 崩溃处理）

- 自定义内容列表中的时间显示：
  - 原来显示 `buildTime`（游戏内制造所需秒数），现在改为最后修改时间，格式如 `2026.12.21 12:31`；
  - `WorkshopContent.Def` 新增 `modifiedAt`（毫秒时间戳），创建时写入当前时间；
  - 任何属性/弹药/冷却液/电力/分类/视觉修改通过 `recordOverride` / `touchModified` 更新该时间；
  - 旧数据没有 `modifiedAt` 时回退为 `workshop.json` 的文件修改时间。
- 编辑界面 UI 不重置：
  - `ContentWorkshopDialog.rebuild()` 现在记录并恢复编辑内容 `ScrollPane` 的滚动位置（只有同一内容/同一页签内刷新才恢复，切换内容或页签仍回到顶部）；
  - `rebuild()` 后通过两次 `Core.app.post` 在布局完成后恢复 `setScrollY`；
  - 关闭冷却液依赖开关不再触发整页 rebuild（只保存状态）。
- 删除「抛射炮」设置：
  - 移除「是否为抛射炮塔（使用最小射程）」开关和 `抛射最小射程` 滑块（基础属性页不再显示这部分）。
- 崩溃报告：
  - 崩溃来自 `new-horizon:2.0_v154_1` 调用已被新版 Mindustry 移除的 `Net.registerPacket(Prov)`，与本模组无关；
  - 已将 `D:\MindustryDSH\saves\mods\yuria-shikibenewhorizonmod.zip` 移到 `D:\MindustryDSH\saves\mods-disabled\`，避免启动崩溃；如需 NewHorizon 请更新到兼容 build 160.8 的版本。

## 1.41.16 更新（修复模板子弹共享：复制炮塔的真正残留原因）

- 进一步根因：`BulletType extends Content`，而 `WorkshopProps.copyInto` / `deepCopy` 在遇到 `Content` 时直接按引用共享，**早于 `BulletType` 专用克隆分支**执行；
  - 因此自定义炮塔的 `ammoTypes` 中的每颗子弹、`shootType`、`fragBullet`、单位 weapons 里的 `BulletType` 都与原版模板共用同一个对象；
  - 修改自定义炮塔的弹药伤害/速度/闪电/状态等字段时，原版模板炮塔的同型弹药也被一起修改（启动诊断曾显示 `sameAmmoBullets=5/5`、`2/2`、`3/3`）。
- 修复：
  - `copyInto` / `deepCopy` 的 Content 共享条件排除 `BulletType`，保证进入 BulletType 克隆分支；
  - 子弹内容（包括嵌套的 `fragBullet`、`shootPattern`）现在都是独立副本并加入 `CLONED_BULLETS`；
  - 启动诊断验证：所有自定义炮塔的 `sameAmmoBullets=0/5`、`0/2`、`0/3`、`0/1`，原版与自定义子弹对象完全分离；
  - 同时保留 1.41.15 的 `ShootPattern` 专用深拷贝修复（`ShootSpread` / `ShootMulti` / `ShootHelix` / `ShootSummon`）。
- 诊断代码已移除。启动日志正常。

## 1.41.15 更新（修复复制炮塔的编辑反向修改原版炮塔）

- 根因：`WorkshopProps.deepCopy` 对没有无参构造函数的类回退为**共享原对象**；部分原版炮塔使用的 `ShootPattern` 子类正好没有无参构造函数：
  - `ShootSpread`（如 Salvo / Spectre 等）
  - `ShootHelix`
  - `ShootMulti`
  - `ShootSummon`
  - 结果：复制炮塔的 `shoot` / 子弹 `shootPattern` 与模板是同一个对象，修改复制体的齐射数量、间隔、首发延迟等字段时，原版炮塔也被一起改掉。
- 修复：`deepCopy` 新增 `ShootPattern` 分支，使用 `ShootPattern.copy()` 克隆后再对所有字段执行深度复制；
  - `ShootSpread` / `ShootMulti` 等复制体与原版对象完全独立；
  - `ShootMulti` 的 `source` / `dest` 嵌套 pattern 也会分别深拷贝（已通过独立测试验证）。
- 顺带修复 LiquidTurret：模板的液体弹药过滤 `ConsumeLiquidFilter` 不再共享（自定义 LiquidTurret 会由自己的 `init()` 重建），避免液体弹药修改/显示反向影响模板。
- 之前已修复的模板隔离：`ConsumeCoolant` / `ConsumeLiquid` / `ConsumePower` / `ConsumeItemFilter`、`coolant`、`consPower` 均已单独复制。
- 修复 1.41.15 中 `@powerUse` / `@powerAmmo` 在加载时通过 `applyOverrideMap` 迭代 override map 并 `recordOverride` 触发 `#iterator() cannot be used nested` 的问题：`applyOverrideMap` 现在遍历 key 快照。
- 修复在 ItemTurret（如 fuse）中使用“液体装填”导致 `Liquids$3 cannot be cast to Item` 的启动失败：
  - `applyAmmoProperty` / `addAmmo` / `setLaserAmmo` 会按炮塔类型校验弹药 key 类型；
  - ItemTurret 只接受 Item，LiquidTurret/ContinuousLiquidTurret 只接受 Liquid；
  - 非法旧数据（如已保存的 `ammoTypes.add=oil`）加载时会被安全忽略，不再崩溃；
  - 「添加弹药」弹窗对不适用的分类显示中文提示，不显示会失败的弹药条目。

## 1.41.14 更新（弹药编辑字段中文翻译 / 未翻译字段自动解析精简）

- 新增 `WorkshopProps.WORDS` 单词词典和 `parsedLabel()` 回退：
  - 精确翻译表没有的字段会自动按 camelCase 拆分（如 `fireEffectChance2` → `火焰特效概率2`、`despawnUnitChance` → `消失单位概率`、`laserEndRegion` → `激光末端区域`）；
  - 词典覆盖 bullet 字段中的 angle/offset/damage/effect/color/trail/frag/lightning/liquid/unit/phase 等 90+ 常用词；
  - 无法拆分/翻译的字段仍保留原字段名，不会崩溃。
- 弹药（子弹）编辑界面中的字段标签：
  - 有精确中文翻译的字段只显示中文，不再在后面附加英文 `(fieldName)`；
  - 通用嵌套属性组的标题同样只显示中文。
- 补充常见子弹/绘制类型中文名：PointLaserBulletType、ContinuousFlameBulletType、LaserBoltBulletType、MultiBulletType、SpaceLiquidBulletType、InterceptorBulletType、EmptyBulletType 等。
- 覆盖弹药编辑中的常用及冷门字段，例如 `buildingDamageMultiplier` 建筑伤害倍率、`fireEffectChance2` 火焰特效概率2、`healSoundVolume` 治疗音量、`intervalRandomSpread` 间隔随机散布、`maxDamageFraction` 最大伤害比例、`pierceFragCap` 穿透分裂上限等。

## 1.41.13 更新（炮塔导出新增「导出补丁」：无 MOD 地图数据补丁 ZIP）

- 在自定义炮塔列表右侧「导出该炮塔 / 导入炮塔」旁新增 **导出补丁** 按钮（紧凑布局同样加入）。
- 导出内容为地图编辑器的 Data Patch ZIP：
  - `patches/patch-<uuid>.json`；
  - 顶层 `{ "name": "<炮塔名> 补丁", "block": { "<原版模板方块名>": { ...字段... } } }`，格式与给定的「无限火力补丁.zip」一致。
- 目标方块为当前自定义炮塔的 **原版模板方块**（例如 `scatter`）；地图中不需要安装 MOD，原版游戏即可通过地图编辑器 → 地图资源/数据补丁 → 导入 ZIP 使用。
- 从自定义炮塔的 overrides 转换常见原版 Data Patch 字段：
  - 基础数值/布尔/字符串（health / reload / range / maxAmmo / ammoPerShot / shootCone / 等）；
  - `shoot.*` 嵌套字段（一次性装填、齐射间隔、首发延迟等）；
  - `requirements`（`item:count,...` → `["item/count", ...]`）；
  - `ammoTypes`：模板已有弹药的自定义字段（`ammoTypes.<item>.<field>`）逐个写入补丁；删除的模板弹药写 `"-"`；新增弹药从运行时 BulletType 导出 `{type, ...字段}`；
  - `coolant.amount` / `coolantMultiplier` 等普通冷却字段会嵌套输出；
  - 自动跳过只存在于本 MOD 的自定义字段（`@powerAmmo`、`powerAmmo.*`、`@powerUse`、`coolant.include/exclude`、`coolant.rates.*`、自定义 `@type` 激光预设等），避免生成无效的原版补丁字段。
- 导出使用系统「保存文件」选择器，Android/桌面端均可选择保存位置；建议文件名 `<炮塔id>-map-patch.zip`。
- 没有原版模板的纯空白炮塔会提示无法导出补丁（因为没有可 patch 的原版目标方块）。

## 1.41.12 更新（修复 Android 手机端炮塔 JSON 不被识别）

- 根因：Android 的文件选择器返回的是基于 SAF content URI 的自定义 `Fi`：
  - 它重写了 `read()`，但 `exists()` 仍在检查 URI 的伪路径，返回 false；
  - `TurretTechIO.readFile` 开头有 `if(file == null || !file.exists()) return null;`，导致手机端选择合法 JSON 后直接被判为“不是有效文件”（桌面端真实路径 exists=true，所以桌面正常）。
- 修复：`readFile` 只检查 `file == null`，不再用 `file.exists()` 拒绝 Android content URI；改为直接尝试 `file.readString()`，读取失败时再通过 `lastError` 报错。
- 已验证：模拟 Android `Fi`（覆写 read() 且 exists() 恒为 false）读取 `C:\Users\dawei\Downloads\ws-block-2-dsh-turret.json`，成功得到 1 个炮塔及全部 overrides。
- Android 用 `classes.dex` 打包，1.41.12 构建已重新生成并包含最新 TurretTechIO。

## 1.41.11 更新（修复导出的炮塔 JSON 不能导入）

- 根因：`TurretData.base` / `overrides` 字段声明为 `ObjectMap`，实际实例是 `OrderedMap`；`JsonIO.write(pack)` 因此写出 `base:{class:arc.struct.OrderedMap,...}`，而 Mindustry `JsonIO.read` 随后尝试解析 `arc.struct.OrderedMap` 类失败：
  `Class must implement JsonSerializable or AllowSerialization: arc.struct.OrderedMap`
- 修复一：把 `TurretData.base` / `overrides` 的声明类型改为 `OrderedMap<String,String>`，新导出的单炮塔 JSON 不再带 `class:arc.struct.OrderedMap` 标签（已通过序列化/反序列化 roundtrip 测试）。
- 修复二：读取旧导出文件时自动清理遗留的 `class:arc.struct.OrderedMap` 元数据标签（`cleanLegacyMapTags`），旧版导出的炮塔 JSON 也能重新导入；
  - 应用于 `readFile`、`parsePack`、`readZip`、`completePackFromFolder` 所有读取路径。
- 修复三：运行时导入（`TurretTechIO.importTurrets` 逐个 `setProperty`）现在会真正应用：
  - `@powerUse`（电力消耗）
  - `@powerAmmo`（电力装填）
  - `coolant.include` / `coolant.exclude` / `coolant.rates.<liquid>`
  - 之前这些键在运行时被当作 post-init 延迟应用而直接 return true，导入后设置不生效。
- 修复四：导入后的无标识自定义炮塔按当前默认规则设为 `alwaysUnlocked=true` + `shownPlanets={serpulo}`，不再沿用旧版 1.40.0 的“MOD-only 锁定”逻辑。
- 验证：使用用户导出的 `ws-block-2-dsh-turret.json` 做了 JsonIO 解析测试：清理旧标签后成功读出 `format=dsh-turret-tech`、1 个炮塔、37 项 overrides；新导出 map 类型 roundtrip 通过。

## 1.41.10 更新（修复纯电力装填不索敌 / 状态红）

- 根因：纯电力装填时 `hasAmmo()` 依赖 `power.status > 0`，而炮塔在 `reloadCounter` 满且未索敌时 `shouldConsume()` 为 false，PowerGraph 不请求电力，`power.status` 永远为 0 → 状态显示不可运行（红色）、没有自我索敌，形成死循环。
- 修复：
  - `WorkshopPowerAmmoBuild.hasAmmo()` 只要配置了电力装填（`powerAmmo != null` 且 `consPower.usage > 0`）就返回 true，不再要求当前 `power.status > 0`；
  - 于是炮塔能正常索敌 → `isShooting` 为 true → `shouldConsume()` 为 true → 向电力网络请求电量 → `power.status` 正常上升 → 按比例发射电力装填；
  - 真正开火时仍由 `powerReady()`（power.status、efficiency、usage 都有效）控制，不会凭空开火；
  - 修复后纯电力装填在供电充足时状态不再显示不可运行（红色），会自动索敌。
- 同时确认：存在电力装填时，ItemTurret 自带的 `ConsumeItemFilter` 与 `ConsumePower` 均已设为 optional，避免无物资时整塔 efficiency=0。

## 1.41.9 更新（电力装填独立发射 / 供电不足按原版比例降速 / 电力条展示）

- 修复仅电力装填（无物资弹药）时不能开火：
  - ItemTurret 自带的 `ConsumeItemFilter` 在没有物资弹药时 efficiency=0，导致整座炮塔 efficiency=0；
  - 存在电力装填时把该 item filter 设为 `optional=true`，同时把 `ConsumePower` 设为 optional；
  - 现在没有物资、仅有电力装填时，只要供电正常就可以独立开火；
  - 如果同时有物资弹药，物资弹药仍然正常消耗并发射。
- 供电不足时按原版电力炮塔的方式降低电力装填速率：
  - 例：电力消耗 100/秒，供电只有 50/秒 → `power.status = 0.5`；
  - 电力装填每 2 个正常开火周期发射 1 次电力弹药（等效 50% 速率）；物资装填仍按自己的速率发射；
  - 电力实际消耗由原版 PowerGraph 按可供应比例结算（50/100 时消耗 50、供电不足部分不凭空产生）；
  - 物资装填与电力装填同时存在时，物资每轮发射，电力弹药按 `power.status` 的比例累积发射。
- 简易信息框（HUD）：
  - 为带电力消耗 / 电力装填的 ItemTurret 动态注册原版样式「电力」条（`Block.addBar("power", ...)`，显示 `power.status`）；
  - 只有电力装填、没有物资弹药时，原来的「弹药」条 `getAmmoFraction()` 显示 `power.status`，与 PowerTurret 行为一致。
- 移除电力装填时恢复 item filter 与 power consumer 的 optional=false，电力装填不再存在时行为回到普通炮塔。

## 1.41.8 更新（电力装填成为真正的无物资弹药类型 / 移除状态类其他装填）

- 其他装填 → 电力现在是 **电力装填**（真正弹药类型）：
  - 不消耗任何物资 / 弹药，只需要电力；
  - 电力足够时即可开火；没有物资弹药时也可单独开火；
  - 炮塔的 `ConsumePower` 在存在电力装填时设为 optional，不再因为缺电阻断物资弹药；
  - 若同时存在 **物资装填** 与 **电力装填**，每个开火周期会 **同时发射一份物资弹药与一份电力弹药**（自定义 `WorkshopPowerAmmoBuild` 实现）；
  - 电力装填的子弹默认由 `Bullets.placeholder` 克隆，可在弹药列表行点击「编辑子弹」编辑，覆盖数据保存为 `powerAmmo.*`，持久化标记 `@powerAmmo=1`；
  - 新增 / 移除电力装填：其他装填 → 电力装填按钮；弹药列表中的“电力装填（不消耗物资，仅需电力）”行带「编辑子弹」「移除」。
  - 没有物资弹药、只有电力装填时，HUD 弹药条显示电力状态（`getAmmoFraction` 返回 `power.status`）。
  - 非 ItemTurret 的炮塔（如 PowerTurret）本来就以电力驱动；点击「电力装填」会确保它有电力消耗，并在已有弹药界面继续编辑其 `shootType`。
- 其他装填列表不再包含 `StatusEffect`（静止、燃烧等）与 `Weather`，只保留有实际装填意义的 MOD 特有内容和电力装填。
- 电力装填使用 `WorkshopPowerAmmoBuild`（继承 `ItemTurret.ItemTurretBuild`）通过自定义 `buildType` 接管 `hasAmmo / peekAmmo / useAmmo / bullet / updateShooting`；普通 ItemTurret 行为保持原样。

## 1.41.7 更新（炮塔电力消耗 / 添加弹药分类弹窗）

- 自定义炮塔「基本属性」的 **弹药与射击** 小标题下新增 **电力消耗** 类目：
  - 「电力消耗（每秒）」可编辑；
  - 大于 0 时自动给炮塔安装 `ConsumePower`（非可选），需要接入电量才能正常装填/开火；
  - 设为 0 表示不请求电量；
  - 通过 `@powerUse` 持久化，重启后保留；
  - 模板炮塔原版的 `ConsumePower` 会被深拷贝，修改自定义炮塔不会影响模板炮塔；
  - 原有修改电力消耗的值按 `电力/秒` 显示（内部 `usage = 值 / 60`）。
- 「添加弹药…」弹窗重做为左侧分类：
  - **物资装填**：列出所有物品（已存在的自动跳过）；
  - **液体装填**：列出所有液体（已存在的自动跳过）；
  - **其他装填**：包含「电力」入口以及其他非物品/液体/建筑/兵种/地图的 MOD 特有可装填内容；
    - 点击「电力」会为当前炮塔启用电力消耗（默认 60 电力/秒，可在基本属性里调整），并提示前往调整；
    - 其他 MOD 特有内容按原 `addAmmo` 流程加入 `ammoTypes`。
- `ConsumePower` 在模板复制时也会克隆，避免自定义炮塔的电力消耗修改反向影响原版 / 模板炮塔。

## 1.41.6 更新（修复导入原版炮塔删除的弹药重新出现）

- 根因：删除原版弹药只从当前 `ammoTypes` 映射中移除；重新加载自定义内容时会从模板重新深拷贝 `ammoTypes`，没有持久化的“已删除”记录，所以原版弹药又回来了。
- 修复：
  - `removeAmmo` 现在额外写入持久化标记 `ammoTypes.<物品名> = remove`；
  - 重新加载时 `applyAmmoProperty` 的既有 remove marker 逻辑会再次从模板复制出的弹药映射中删除该物品；
  - `addAmmo` / `setLaserAmmo` 重新添加同一物品时会清除对应的 remove marker；
  - 删除弹药时仍会移除 `ammoTypes.add` 对应项和该物品的 `ammoTypes.<物品>.*` 属性覆盖；
  - 配合 1.41.3 的“ItemTurret 使用自己的 ConsumeItemFilter”修复，简易信息框也不会再残留旧弹药图标。
- 现在每次重启游戏 / 重新打开导入炮塔编辑界面，之前删除的原版弹药不会重新出现，无需反复删除。

## 1.41.5 更新（冷却液列表可编辑开火速率 / 添加 / 删除）

- 删除「冷却液（强化）」独立标题；所有冷却液条目统一放在「冷却液」标题下，原版冷却液与自定义冷却液同属一个可编辑列表。
- 每个冷却液条目现在显示并可编辑：
  - 液体图标 / 名称；
  - 开火速率百分比文本框（例如 `140.00% 开火速率`），可直接修改该液体的实际加速效果；
  - 删除按钮（将该液体从该炮塔的冷却液列表中移除）。
- 「添加冷却液」按钮：
  - 当前没有冷却液时：按模板原版冷却液参数添加冷却液；
  - 已有冷却液时：打开液体选择对话框，可将任意液体（原版 / 自定义）添加进同一列表。
- 数据持久化：
  - `coolant.rates.<liquid>`：该液体的开火速率百分比覆盖值；
  - `coolant.include` / `coolant.exclude`：自定义添加 / 删除的液体名单；
  - 重新进入游戏后仍保留编辑结果。
- 运行时实现：新增 `WorkshopCoolant extends ConsumeCoolant`：
  - 冷却液过滤名单（include/exclude）与每个液体的 fireRates 都存于炮塔自己的 coolant consumer；
  - `efficiency(build)` 按目标开火速率缩放实际冷却收益（保持原版冷却液消耗量不变）；
  - 模板 `ConsumeLiquid`（例如只接受水的埃里克尔炮塔）也会转换为可编辑的 `WorkshopCoolant`（baseFilterEnabled=false，原液体加入 included）。
- 原有 `coolantMultiplier` / `coolant.amount` / allowLiquid / allowGas / maxTemp / maxFlammability / 依赖冷却液设置继续保留。

## 1.41.4 更新（原版冷却液与自定义冷却液统一为同一套原版机制）

- 「冷却液（强化）」栏不再区分“原有冷却液”和“自定义冷却液”，统一按原版冷却机制显示与计算；
- 添加冷却液时优先复用 / 还原**模板炮塔的原版 coolant consumer**：
  - 原版类型（`ConsumeCoolant` / `ConsumeLiquid`）、冷却液消耗量、过滤条件、`booster` / `optional` 标记均沿用模板；
  - 不会为自定义炮塔另造一套参数不同的冷却液；
  - 只有模板本身没有冷却液的自定义炮塔才使用原版默认 `ConsumeCoolant(0.3)`。
- 冷却液列表统一标题为 **「冷却液（强化）」**，原版液体与自定义液体按同一 `turret.coolant::consumes` 过滤规则显示（自定义液体满足冷却液条件时同样列入）。
- 提示文案更新为：原版冷却液与自定义冷却液使用同一套原版冷却规则，添加时沿用模板炮塔的原版冷却液参数。

## 1.41.3 更新（删除弹药后 HUD 仍显示空弹药 / 冷却栏显示原有冷却液）

- 修复导入原版炮塔后删除弹药，游戏内炮塔简易信息框的消耗栏仍显示旧弹药图标：
  - 根因是模板炮塔的 `ConsumeItemFilter` 被共享使用，其 lambda 仍捕获模板的 `ammoTypes` 映射；删除自定义炮塔弹药只改了自定义映射，模板 filter 仍通过旧映射显示图标；
  - 对 `ItemTurret` 不再复用模板的 `ConsumeItemFilter`，由 `ItemTurret.init()` 重新创建绑定到自定义 `ammoTypes` 的新过滤器；
  - 删除弹药后 `displayConsumption()` 中的 MultiReqImage 不再出现旧弹药图标 / 空数据。
- 冷却液编辑栏新增 **「原有冷却液（强化）」** 列表：
  - 使用原版 `StatValues.boosters` 显示当前炮塔 `coolant::consumes` 接受的所有冷却液；
  - 每项显示液体图标、名称、每秒消耗量、按 `液体热容量 × 消耗量 × 冷却速度倍率` 计算出的开火速率百分比（与内容详情里的「强化（可选）」一致）；
  - 对导入原版炮塔（例如只有水的埃里克尔炮塔、水 + 冷冻液的常规炮塔）会显示原有冷却液及各自速度；
  - 修改消耗量 / 冷却速度倍率 / 过滤条件后重新打开该编辑页即可看到更新后的数值。

## 1.41.2 更新（冷却液安全编辑 / 添加冷却液 / 冷却效果可调）

- 崩溃修复：`IllegalStateException: You can only remove consumers before init()`（`WorkshopContent.applyCoolantEnabled` / `removeConsumer`）
  - 运行时不再对已初始化的方块调用 `removeConsumer()`；
  - 关闭冷却液时保留已安装的 consumer，只把 `t.coolant` 置空并设为 optional / update=false，阻止生效但不会修改已烘焙的 consumer 数组；
  - 重新启用时复用已有 coolant consumer；`@coolant=1/0` 在加载后也能正确应用；
  - 依赖冷却液开关不再 remove consumer，而是切换 gate consumer 的 `optional`。
- UI：「启用冷却液」开关改为 **「添加冷却液」** 按钮（不再提供关闭按钮，避免运行时移除 consumer）。
- 冷却液效果可修改（按原版机制）：
  - 冷却速度倍率：`coolantMultiplier`（每个炮塔自己的冷却速度，模板炮默认保留模板值）；
  - 冷却液消耗量：`coolant.amount`（每帧）；
  - 允许液体冷却液：`coolant.allowLiquid`；
  - 允许气体冷却液：`coolant.allowGas`；
  - 冷却液最高温度：`coolant.maxTemp`；
  - 冷却液最大可燃性：`coolant.maxFlammability`；
  - 是否依赖冷却液（缺少冷却液无法开火）；
  - 实际冷却加速 = 液体热容量 × 消耗量 × 冷却速度倍率（原版每种冷却液热容量不同）。
- 模板炮塔的 coolant consumer 现在会**深拷贝**（`ConsumeCoolant` / `ConsumeLiquid`），修改自定义炮塔的冷却液参数不会反向修改原版 / 模板炮塔；也修复了共享 `filter` lambda 仍读取模板字段的问题。
- 修改冷却液过滤字段后自动 `reinitializeConsumers()` 重建 `liquidFilter`，无需重启。

## 1.41.1 更新（科技树强制显示沙盒物品 / 环境墙地归类到其他）

- 在 `CustomTechTrees.prepareBuildableBlock` 中，对**显式加入自定义科技树**的以下方块强制变为可显示、可使用：
  - 沙盒来源类方块：`buildVisibility == sandboxOnly` 或位于 `mindustry.world.blocks.sandbox` 包中的方块（物品源、电力源、液体源、物品/液体/电力/载荷吞噬器等）；
  - 环境墙 / 地板 / 地表物件（`Floor`、`Prop` / `StaticWall`，例如安山岩、安山岩墙、安山岩块等 `isSandboxEnvironmentBlock` 命中的方块）。
  - 具体强制项：`placeablePlayer = true`、`buildVisibility = BuildVisibility.shown`、`alwaysUnlocked = true`；
  - 普通战役中不再受 `sandboxOnly` / 隐藏可见性限制，加入科技树后即可在对应星球的建造栏看到并使用；
  - 仍受 `shownPlanets` 星球归属约束（只在实际加入该科技树的星球可用）。
- 科技树编辑器分类调整：
  - `Floor` / `Prop`（含 `StaticWall`、`StaticProp`、`StaticTree`、矿石地板等环境墙体、地板和物件）不再列在「建筑」中，统一归入「其他 / MOD特有」；
  - 「建筑」保留普通建筑（包括沙盒来源方块、其它星球建筑、MOD 建筑）；
  - 「其他 / MOD特有」= 环境墙 / 地板 / 地表物件 + 液体、状态效果、天气等非物品 / 建筑 / 兵种 / 地图内容。

## 1.41.0 更新（删除重置研究按钮 / 无标识内容默认赛普罗 / 科技分类重新调整）

### 删除「重置研究进度」

- 删除 1.40.9 添加的「重置研究进度」按钮、确认框和重置逻辑；
- 原版 `alwaysUnlocked` 内容（如沙盒的物品源 / 电力源等）本身不受该功能影响，重置按钮已彻底移除。

### 无标识自定义内容默认归赛普罗

- 自定义内容在创建时默认：`alwaysUnlocked = true`、`shownPlanets = {serpulo}`；
  - 即没有指定星球的自定义炮塔 / 物品 / 建筑，在赛普罗默认显示并可以使用，符合原版无标识内容默认归赛普罗的逻辑；
  - 不再要求“必须沙盒或加入科技树才可见”，此前 1.40.0 的 `alwaysUnlocked=false` + 动态 `refreshCustomTurretUnlockState()` 限制已移除。
- 自定义内容一旦被**明确加入某个星球的自定义科技树**：
  - 由科技树接管研究状态：`alwaysUnlocked = false`，并固定到对应星球（`shownPlanets` 按 `applyPlanetExclusivity` 处理）；
  - 从科技树移除后，恢复“无标识内容默认赛普罗、默认解锁”。
- 原版 / 其他 MOD 内容的 `alwaysUnlocked` 和星球绑定不被修改。
- 保留 1.40.8 的无模板靶心占位图标。

### 自定义科技树分类器重新调整

- 选择赛普罗（或其他星球）后，右侧 **物品 / 建筑 / 兵种 / 地图** 类别不再只显示该星球原版科技，而是显示**全游戏 + MOD 的该类全部内容**：
  - 物品：所有物品；
  - 建筑：所有建筑，包括原版赛普罗、埃里克尔建筑、MOD 建筑、沙盒载荷源 / 电力源 / 物品源等；
  - 兵种：所有兵种；地图：所有区块。
- 已加入当前星球自定义科技树的节点仍以高亮（高亮按钮状态 + 强调色文字）显示，方便在完整列表中找到；
- 原「MOD 科技」页签改为 **「其他 / MOD特有」**：
  - 只显示不属于物品 / 建筑 / 兵种 / 地图的 `UnlockableContent`（例如液体、状态效果、天气，及 MOD 新增的非标准类别科技）；
  - 物品 / 建筑 / 兵种 / 地图不再重复出现在该页签；
  - 所有星球都可使用该页签（不再只限原版星球）。
- 科技过滤器不再按 `isOriginalTech(planet, content)` 隐藏其它星球/MOD 科技，原版 / MOD 内容都可在编辑器中搜索、添加。

## 1.40.9 更新（自定义科技树“重置研究进度”按钮，已由 1.41.0 删除）

- 在「自定义科技树」顶部的「科技树中显示 / 科技树中不显示」旁新增 **「重置研究进度」** 按钮；
- 点击会先确认，然后对**当前星球自定义科技树里所有已加入的节点**执行：
  - 清除 `unlocked` 状态及持久化的 `<content>-unlocked` 设置（`UnlockableContent.clearUnlock()`）；
  - 从当前世界的 `state.rules.researched` 中移除；
  - 清空科技节点已投入的研究资源进度（`req-<content>-<item>` 设置 + 原版 `techNode.reset()`）；
  - 不删除科技树配置、节点分类、前置条件、成本等设置；
  - 不影响未加入该自定义树的其它内容；原版 `alwaysUnlocked` 内容保持原版行为；
  - 重置后点击「确认」保存并重建科技树，即可重新进行研究。
- 例：已通过物品来源解锁的物品节点、已研究完成的炮塔节点，重置后会回到未研究/未解锁状态（物品若关闭“获得该物品则显示”，按原逻辑默认解锁）。

## 1.40.8 更新（修复已绑定建造分类的自定义炮塔在建造栏看不到）

- 根因修复：
  - 自定义炮塔在 1.40.0 起默认 `alwaysUnlocked = false`，仅通过自定义科技树或无序章游戏解锁；
  - 但“自定义星球的沙盒区块”（`state.rules.sector != null` 且 `rules.infiniteResources = true`）仍被原版 `unlockedNowHost()` 视为“战役”，导致炮塔虽设置了分类却不在建造栏中；
  - 新增 `WorkshopContent.refreshCustomTurretUnlockState()`：在每次 `WorldLoadEvent`、客户端加载完成以及创建自定义炮塔后，
    - 若当前为 **非战役 / 沙盒规则（infiniteResources）**：自定义炮塔 `alwaysUnlocked = true`；
    - 若为普通战役：重新恢复 `alwaysUnlocked = false`（仍需通过自定义科技树研究）。
  - WorldLoadEvent 的下一帧再次刷新，兼容 `Control.playSector()` 延迟设置 `state.rules.sector` 的情况。
- 分类绑定即时生效：
  - 自定义科技树点击「确认」保存后，除了 `CustomTechTrees.save/apply`，还会直接把所有带 `category` 的建筑节点应用 `block.category = gameCategoryForKey(category)`；
  - 即使节点是引用 / 没有立即重建，保存后也会马上进入绑定的建造分类。
- 空白炮塔图标兜底：
  - 没有任何模板 / 自定义贴图、且 `uiIcon` 无效的自定义炮塔会生成一个简单的黄黑靶心占位图标，避免在编辑器或建造栏中出现空白/不可见图标。
- 验证：1.40.8 构建、安装和启动日志无异常。

## 1.40.7 更新（“分类”改为玩家建造列表分类，仅建筑类显示）

1.40.6 把“分类”理解成了科技树的内容页签（物品/建筑/兵种/地图），现在修正为玩家建造列表的 **建造分类**：

- **只有建筑类（Block）** 的科技会出现「分类」按钮；物品、兵种、地图节点没有该按钮；
- 按钮位置仍在「加入科技树」下方；
- 点击后列出：
  - 原版建造分类：炮塔 / 钻机 / 物品传送带 / 液体传送管道 / 电力 / 防御 / 工厂 / 兵种 / 功能；
  - 自定义建造分类（如果已创建）；
  - 跟随原有分类（默认）；
  - 空（不分类）。
- 默认读取该建筑当前的原版/自定义建造分类（`WorkshopContent.blockCategory(block)`）；
  如果该分类 key 不在当前可用的建造分类列表里，则显示为空；
- 选中分类后会写入该科技节点的 `category`（例如 `turret` / `conveyor` / 自定义分类 key）；
  保存该星球的科技树时，应用科技树会把这个建筑放入所选建造分类（玩家建造栏对应页签）；
- 选择「空（不分类）」或未知分类时，不覆盖建筑自身原有建造分类；
- 本按钮调整的是全局建筑建造分类，会随科技树应用一起生效；如果建筑基础属性里也设置了炮塔分类，后者会被这里保存时的选择覆盖。

## 1.40.6 更新（自定义科技树加入“分类”按钮，已由 1.40.7 修正分类含义）

- 在「自定义科技树」左侧详情面板的 **「加入科技树」** 勾选框下方新增 **「分类：当前分类」** 按钮：
  - 点击后选择该科技加入科技树后的分类：物品 / 建筑 / 兵种 / 地图；
  - 另有「跟随原有分类（默认）」和「空（不分类）」两个选项；
  - 默认自动遵循内容原有分类（Item→物品、Block→建筑、UnitType→兵种、SectorPreset→地图）；
  - 如果内容类型在分类列表里找不到对应分类，默认返回空。
- 分类字段保存到 `NodeData.category`（`null` = 未设置/跟随原有分类，`""` = 明确不分类），随 `techtrees.json` 与 `tech-tree.json` 导出；
- 分类会影响科技树编辑器各分类列表的显示：
  - 自定义内容加入科技树后，按设置的分类显示在对应分类列表里，而不是永远只出现在 MOD 科技；
  - 自定义内容在加入前仍显示在 MOD 科技暂存区；
  - 把分类手动设置为“空”时，该科技不再归入物品/建筑/兵种/地图列表（自定义内容会回到 MOD 科技暂存区显示，方便再次找到并调整）。
- 未加入科技树时分类按钮会提示先勾选「加入科技树」。

## 1.40.5 更新（修复区块发射 ItemSeq 越界崩溃；删除科技树左上角导出/导入按钮）

- 修复发射至其他/敌方区块时的崩溃：
  - 报错：`ArrayIndexOutOfBounds: Index 22 out of bounds for length 22` at `ItemSeq.has` ← `LaunchLoadoutDialog`
  - 原因：`LaunchLoadoutDialog` 在 UI 初始化时创建了 `ItemSeq total`，其内部数组长度固定为当时的物品数；运行中新增自定义物品后，`sector.items().has(total)` 读取到旧长度的 `total` 数组越界；
  - 修复：`WorkshopContent.ensureSectorItemCapacity()` 在刷新 SectorInfo / Block 过滤器时，同步替换 `ui.planet.loadouts` 的 `total` 字段为按当前物品数创建的新 `ItemSeq`，并保留原有数量；
  - 新建自定义物品后、客户端加载完成时都会执行该刷新。
- 删除「自定义科技树」界面左上角的 **「导出炮塔科技」「导入炮塔科技」** 两个按钮：
  - 现在只保留「自定义建筑 → 炮塔」列表右侧的单炮塔「导出该炮塔 / 导入炮塔」入口；
  - 相关 UI 方法与按钮已移除。

## 1.40.4 更新（删除炮塔“是否蓄力”和弹药“添加激光”功能）

- 删除自定义炮塔基础属性页里的 **「是否蓄力」** 开关，以及由它控制的「蓄力时间 / 后摇时间」成组设置；
  - `shoot.firstShotDelay` 仍作为普通基础字段 **「首发延迟（秒）」** 保留；
  - `recoilTime` 不再从「其他属性」隐藏，可在其他属性中按原字段编辑（名称显示为“后坐时间”）。
- 删除弹药页的 **「添加激光…」** 和「添加 / 替换激光…」入口；不再提供光辉 / 熔毁 / 蓝瑟等激光预设选择；
  - 已有存档里已经存在的激光弹药/字段仍按原逻辑加载与保留，不会主动删除数据；
  - 之后新建炮塔时只能通过普通「添加弹药…」选择物品/液体。
- 同步清理了相关界面提示与模板注释中的“蓄力 / 激光预设”说明。

## 1.40.3 更新（星球/炮塔 JSON 框架改为作者编辑模板；移除 ZIP 成 MOD 导出）

### 星球 JSON 框架文件夹重新整理

- 文件夹从“已打包好的 MOD 结构”改为单纯的**作者编辑 / 编译用 JSON + 纹理 + 地图数据**：

```text
<星球>-json/
  planet.json              ← 带中文注释的星球模板
  sectors/
    <slug>-s<编号>.json
  tech/
    tech-tree.json         ← 科技节点（带注释）
  turrets/
    <id>.json              ← 与 tech 同级，带注释的炮塔模板
  maps/
    *.msav
  textures/
    surface.png
  README.md
```

- 不再生成 `mod.hjson`，不再生成 `content/...` 的现成 MOD 结构；
- `planet.json` 参照你给的“星球 JSON 模板”写法重做：关键字段带 `//` 中文注释，并补上模板中的
  `generator`、`allowLaunchSchematics`、`allowLaunchToNumbered`、`allowLaunchLoadout`、
  `allowSectorInvasion`、`orbitSpacing`、`minZoom`、`drawOrbit`、`updateLighting`、`sectorSeed`、
  `bloom`、`allowWaveSimulation`、`clearSectorOnLose`、`allowWaves`、`prebuildBase` 等字段；
- 导出目录默认 `saves/exports/<星球id>-json/`；桌面端仍可选其他父文件夹。

### 炮塔 JSON 模板优化

- `turrets/<id>.json` 不再是单行 `JsonIO` 数据，而是**带注释的作者编辑模板**：
  - 顶部基本信息：`id` / `displayName` / `template` / `blank` / 分类 / `description`；
  - `base`：可读基础数值（生命、护甲、尺寸、射程、开火速率、弹药容量、齐射、冷却液、弹药列表等）；
  - `overrides`：真正用于导入/编译的属性覆盖对象（键 = 属性路径，值 = 字符串），关键键带中文注释；
- `tech/tech-tree.json` 现在只保存科技节点（不再重复塞入完整炮塔对象），使用带缩进的格式化 JSON 和顶部注释；
  炮塔定义从同级 `turrets/*.json` 读取；
- 导入时：
  - 选择 `tech/tech-tree.json` 会自动读取同级 `turrets/` 下全部炮塔模板；
  - 选择 `turrets/` 下某个炮塔 JSON 也会自动找同级 `tech/tech-tree.json` 与整个 `turrets/`；
  - 仍然兼容旧版把 `turrets` 数组直接塞进 `tech-tree.json` 的导出包。

### 移除 ZIP 压缩成 MOD

- 删除星球导出里的 Android「选择保存位置（ZIP）」和 `PlanetModExport.zipFolder`（MOD ZIP 打包功能）；
- 删除单炮塔 JSON 框架导出的 Android「选择保存位置（ZIP）」；
- 现在框架导出只生成普通文件夹；若需要单文件分享，请使用原本的 **DSH 单文件（.json）** 模式；
- 导入功能仍兼容带着 ZIP 的框架包，方便接收其他作者/旧版本给出的包，但游戏内不再提供“压缩成 MOD”的导出。

### 验证

- 框架生成测试：`tech-tree.json` 读取成功并自动合并同级 `turrets/`（`turrets=1, overrides=9`）；
- 直接读取 `turrets/<id>.json` 也能恢复炮塔（`turrets=1`）；
- 星球框架导出成功且 `planet.json` 能被 JSON 解析器按带注释模板读取；
- 测试输出与代码中的临时测试分支已清理。

## 1.40.2 更新（JSON 框架导出可选保存文件夹，Android 无 root 可导出 ZIP）

- 点击「导出该炮塔 → JSON 框架文件夹」后不再直接固定写到应用目录，而是先弹出「选择 JSON 框架导出位置」：
  - **保存到应用目录**：仍是 `saves/exports/<炮塔标识>-turret-tech/`；
  - **桌面端**：新增「选择其他文件夹…」，内含文件夹浏览器（上一级 / 子文件夹 / 手动输入路径），会在所选目录内创建 `<炮塔标识>-turret-tech/`；
  - **Android（非桌面）**：无 root 无法访问应用数据目录，因此提供「选择保存位置（ZIP）…」，把完整框架文件夹打包成 ZIP 保存到用户选择的位置；解压后就是完整的 `tech/ + turrets/` JSON 框架文件夹。
- 仍保留「DSH 单文件（.json）」模式，它本来就通过系统文件选择器保存到用户可选位置。
- 新增 `TurretTechIO.exportSingleTurretFolderTo(turret, parent)`：在指定父文件夹内创建唯一的 `<id>-turret-tech`；
- 原有 `exportSingleTurretFolder` 继续写应用目录；单炮塔导出内容与导入逻辑不变。

## 1.40.1 更新（炮塔列表页：单个炮塔专用的双格式导出 / 导入）

- 在「自定义建筑 → 炮塔」列表页面右侧操作栏新增（仅在炮塔分类显示）：
  - **导出该炮塔**（需要先选中一个炮塔）
  - **导入炮塔**
- 点「导出该炮塔」后弹出格式选择：
  1. **JSON 框架文件夹**：保存到 `saves/exports/<炮塔标识>-turret-tech/`
     - `tech/tech-tree.json` — 该炮塔在**所有星球自定义科技树**中的节点（可能多个）
     - `turrets/*.json` — 炮塔基础信息与完整属性覆盖
     - `README.md`
  2. **DSH 单文件（.json）**：弹出系统保存位置选择器，生成 `<炮塔标识>-dsh-turret.json`
     - 内容与框架包相同（内嵌炮塔 + 它引用的各星球科技节点），只是单文件形式
- 点「导入炮塔」后可选 `.json` 或 `.zip`：
  - 支持上面的 JSON 框架文件夹（选择 `tech/tech-tree.json`，或选择 `turrets/` 里的炮塔 JSON 自动找同级 tech）
  - 支持 DSH 单文件炮塔包
  - 也兼容 DSH 星球单文件 / 星球 JSON 框架（只导入其中携带的炮塔与科技）
  - 导入完成后自动选中该炮塔并切换到它所在的建造分类
  - 若导出包含多个星球的科技节点，且这些星球在当前安装里存在，会把这些炮塔节点合并回对应星球科技树
- 与之前「自定义科技树」里的「导出/导入炮塔科技」并存：
  - 科技树页面的按钮用于导出/导入**当前星球科技树里的一批炮塔**；
  - 炮塔列表页的按钮用于**单座炮塔专用**的两种格式导出/导入。
- 验证：单炮塔包 `single=true turrets=1`；框架读取 `read=true`；DSH 单文件生成成功；测试导出文件与数据改动已清理恢复。

## 1.40.0 更新（自定义炮塔 MOD 科技默认锁定 / 已删除科技隐藏 / 炮塔科技导出导入）

### 自定义炮塔默认只作为 MOD 科技

- 自定义炮塔不再因为存在就自动解锁：`alwaysUnlocked = false`，清空 `shownPlanets`；
- 默认不进入任何星球科技树，也不会在战役中凭空可建造；
- 只有以下两种方式可以建造：
  1. **沙盒模式**（原版沙盒会解锁全部内容）；
  2. 在某个星球的 **自定义科技树** 里把炮塔加入并完成研究；
- 加入自定义科技树后，会按原版流程固定到该星球（`shownPlanets` 只保留该星球）并正常跟随科技解锁。
- 科技树编辑器的 **“MOD 科技”** 分类现在只是待加入内容的暂存区：
  - 未加入科技树的自定义炮塔只在这里显示；
  - **加入科技树后会自动从“MOD 科技”移到正常的游戏内分类列表**（如“建筑”/“物品”/“兵种”），不再重复留在 MOD 科技中；
  - 物品、兵种、建筑和地图遵循同一规则。

### 已删除的 MOD 科技不再显示

- `WorkshopContent.deleteCustom()` 会标记 `content.removed = true`；
- 删除后立即调用 `CustomTechTrees.applyAll()` 重建已自定义的星球科技树；
- `CustomTechTrees` 的读取、构建、保存、候选列表都会跳过已删除内容；
- 科技树编辑器打开时也会跳过 `removed` 内容，避免同名旧节点继续出现。

### 炮塔科技导出 / 导入

- 在「自定义科技树」编辑器的操作栏新增：
  - **导出炮塔科技**
  - **导入炮塔科技**
- 导出只收集当前编辑中科技树里的自定义炮塔节点，生成 `<星球>-turret-tech` 文件夹：
  - `tech/tech-tree.json` — 炮塔科技节点（含前置、成本、显示状态等）；
  - `turrets/<id>.json` — 每座炮塔的基础信息、基础数值和完整字段覆盖（`overrideKeys/overrideValues`，保证能精确恢复）；
  - `README.md`
  - `tech/` 与 `turrets/` 同级；炮塔 JSON 里带人类可读的 `baseKeys/baseValues`（生命、护甲、尺寸、射程、开火速率、弹药容量、齐射、冷却液、激光/弹药列表、分类等）。
- 导入支持：
  - **DSH 自定义 MOD**：DSH 单文件星球导出 `.json`（含 `turretTech` 字段）或导出的 JSON 框架 zip；
  - **JSON 框架文件夹**：选择 `tech/tech-tree.json`（或选择文件夹里某个炮塔 JSON，会自动找同级的 tech 文件）；
  - 也支持把整个文件夹压缩成 `.zip` 后导入。
- 导入时：
  - 缺少的自定义炮塔会按 `blank` 或 `template` 重新创建（模板不存在时回退为空白炮塔），已存在的自定义炮塔会更新字段；
  - 若内部 ID 冲突，会重新分配 ID 并自动重映射科技节点、前置条件以及旧版 `TechConfig.selected`；
  - 导入的炮塔仍遵守“默认只作为 MOD 科技 / 仅沙盒或科技树解锁”的规则；
  - 导入的科技节点会合并进当前星球的科技树，点击「确认」后保存。
- 旧版视觉贴图不随炮塔科技包导出；这次只导出炮塔基础信息与属性/弹药/冷却液/激光配置。

### 星球导出与导入联动

- **DSH 单文件星球导出**（`PlanetIO`）：`PlanetExport` 增加 `turretTech` 字段，导出时自动收集该星球科技树里的自定义炮塔并嵌入；
- 导入 DSH 星球 JSON 时，先创建/更新炮塔、重映射科技项，再创建星球并把炮塔科技合并进新星球的科技树；
- **JSON 框架文件夹导出**（`PlanetModExport`）：在 `content/` 下新增：
  - `content/tech/tech-tree.json`
  - `content/turrets/<id>.json`
  - 两者同级导出，README 同步说明；只要星球科技里引用了自定义炮塔，就一并携带其基础信息。

### 验证

- 构建并启动 1.40.0，启动日志无异常；
- 用现有自定义炮塔做了一次导出 → 读取 `tech/tech-tree.json` → 重新导入 → 合并科技树的往返测试：`pack=true turrets=1 techNodes=1 remap=1 applied`；
- 测试产生的导出文件夹、科技树改动和炮塔改动均已清理并恢复原始用户数据。

## 1.39.1 更新（修复新增自定义物品后卸载器崩溃 / ArrayIndexOutOfBounds）

- 崩溃堆栈：`Block.consumesItem:788` ← `Building.acceptItem:541` ← `Unloader$UnloaderBuild.isPossibleItem:124`
- 原因：
  - 运行中新增自定义物品 / 液体后，`content.items()` / `content.liquids()` 变长，但每个 Block 的 `itemFilter` / `liquidFilter` 仍是在 `init()` 时按旧数量创建的数组；
  - 当 Unloader 遍历 item id 并询问某炮塔 / 容器能否接受该物品时，`Block.consumesItem(item)` 读取 `itemFilter[item.id]` 越界；
  - 此外，运行中给炮塔临时添加弹药（含激光弹药）时，`ItemTurret` 的 `ConsumeItemFilter` 逻辑虽然已引用新的 `ammoTypes`，但 `Block.itemFilter` 的布尔值仍是旧的，新弹药无法被建筑正常接收。
- 修复：
  - 新增 `WorkshopContent.refreshBlockContentCapacity()`：对所有 Block 调用 `checkContentArrayCapacity(items, liquids)` 扩容，然后清空 filter 并重新执行每个 consumer 的 `apply(block)`，同步更新允许接受的物品 / 液体；
  - 在 `ensureSectorItemCapacity()`、客户端加载完成、以及 `addAmmo` / `removeAmmo` / `setLaserAmmo` 后调用；
  - 注册自定义物品或液体后也会调用刷新，而不是只刷新 SectorInfo 的物品容量。
- 验证：修复后重新构建 / 安装 / 启动，加载已有自定义物品的存档无异常。

## 1.39.0 更新（自定义炮塔基础属性重构 / 冷却液 / 激光弹药 / 纯空值新建）

### 基础属性页重构

- 自定义炮塔（`Turret`）改用独立基础页，按以下顺序显示：
  - 名称；描述（**全宽多行输入框**，空描述也占一整行，输入换行时自动增高，完整显示描述）
  - 炮塔分类（可直接选择原版建造分区：炮塔 / 钻机 / 传送带 / 管道 / 电力 / 防御 / 工厂 / 兵种 / 功能，也保留自定义分区）
  - 生命、护甲、尺寸（输入栏后带 `²` 上标）、建造成本、建造时间
  - 弹药容量（**发数**）：与「每发弹药」联动，`maxAmmo = 弹药容量 × 每发弹药`；例如容量 2、每发 20 → 最大弹药 40
  - 每发弹药（`ammoPerShot`）、最大弹药（物资总量，可直接改）、液体容量、索敌范围
  - 开火速率（**秒**，内部换算为 `reload` ticks）、每轮射击只消耗一次弹药（`consumeAmmoOnce`）
  - 齐射弹药量（每轮射击弹药，`shoot.shots`）、齐射间隔（秒，`shoot.shotDelay`）、首发延迟 / 蓄力时间（秒，`shoot.firstShotDelay`）
  - 射击误差（散布角 `inaccuracy`）、射击误差（炮口偏转 `shootCone`）
  - 热量是否需求（开关控制 `heatRequirement` 是否 >0；开启后显示热量需求值）、最大热量效率
  - 对空、对地、对建筑、玩家可操控
  - 是否为抛射炮塔（映射为**最小射程**：开启后设置 `minRange`，默认 50；关闭为 0，适合浪涌这类有最小射程的炮塔）
  - 是否蓄力（`shoot.firstShotDelay > 0`）；开启后显示可调的「后摇时间（秒）」，写入 `recoilTime`

### 「其他属性」不再重复基础字段

- 原「全部属性」页签改名为 **「其他属性」**；
- 对炮塔自动跳过基础页已展示的字段（包括 `shoot.shots/shotDelay/firstShotDelay` 整个 `shoot` 子对象），只显示剩余可编辑 public 字段（包括 MOD 新增字段）；其他内容类型仍按原逻辑列出。

### 新建炮塔：纯空值，不再引用原版

- 空白炮塔不再借用 `duo` 作为视觉模板；
- 不再自带铜弹药 / 默认子弹；
- 建造成本为空、默认无冷却液；
- 描述默认空字符串；
- 仅保留可安全初始化的中性默认值（尺寸 2、生命 100、护甲 0、建造时间 40、射程 100、装填 60 ticks、最大弹药 1、每发 1，对空/对地/对建筑开启）。
- 没有模板贴图的新炮塔图标目前会显示缺失占位；这是为后续新炮塔视觉系统预留的纯空状态。

### 冷却液功能

- 位于弹药页 **弹药列表下方**，新增独立「冷却液」区：
  - 无冷却液时显示「添加冷却液」按钮，可现场给炮塔添加 `ConsumeCoolant`；
  - 有冷却液后可启用 / 禁用、调整 **冷却液消耗量**（`coolant.amount`）与 **冷却液攻速倍率**（`coolantMultiplier`），按原版机制提升装填 / 开火速度；
  - 新增 **「是否依赖冷却液」** 开关：开启后没有冷却液将无法开火；关闭则回到原版可选的增益模式。
  - 原版 `BaseTurret.checkInitCoolant()` 会把冷却液强制设为可选增益；因此“必须依赖”通过额外添加一个非可选 `ConsumeCoolant` 门控 consumer 实现，并持久化到 `@coolantRequired`，重载后仍生效。

### 弹药 → 添加激光

- 弹药列表新增 **「添加激光…」** 按钮，提供三种原版激光预置：
  - 光辉 · 点状激光（`PointLaserBulletType`）
  - 熔毁 · 大型激光爆发（`ContinuousLaserBulletType`）
  - 蓝瑟 · 射状激光（`LaserBulletType`）
- 选择预置后：
  - 有 `ammoTypes` 的炮塔（ItemTurret / LiquidTurret / ContinuousLiquidTurret）：选择对应物品或液体作为弹药键，然后把该弹药替换为激光子弹；
  - 有 `shootType` 的炮塔（PowerTurret / ContinuousTurret / LaserTurret 等）：直接替换 `shootType`；
- 激光子弹同样进入子弹编辑器，可改伤害、宽度、颜色、寿命等字段；
- 子弹类型以 `ammoTypes.<key>.@type` / `shootType.@type` 标记持久化，重载后恢复对应激光预置并重新应用字段修改。

### 旧版炮塔贴图动画

- 自定义炮塔不再显示旧的「贴图动画」页；原页签位置改为 **「模拟」**，保留真实模拟运行；
- 旧的后坐力 / 贴图 / 动画参数界面不再出现在炮塔编辑中，待后续新的炮塔视觉系统重新制作；
- 已有炮塔的旧视觉数据不删除，只暂时不从这里编辑。

### 验证

- 900×800 桌面预览：基础页显示多行描述、炮塔分类选择、尺寸 `²` 后缀等新布局；
- 「其他属性」不再出现基础字段；
- 新建空白炮塔可成功注册，描述为空、无默认弹药、无模板图标；
- 给已有炮塔添加光辉激光（铜）与强制冷却液后重载，弹药列表、冷却液设置与开关状态均保留，日志无异常；
- 打开「模拟」页加载点状激光弹药 + 冷却液门控成功，无异常；测试用用户数据已完整恢复，未留下测试炮塔或测试条目。

## 1.38.11 更新（修复摇杆背景/摇杆心错位；横屏把摇杆移到最右）

- **手机竖屏摇杆背景在心形左下、回正后不居中**
  - 原先 `Joystick` 用固定像素位置：底座 (16,16) 168×168，摇杆心 (72,72) 56×56，但回正时按 `getWidth()/2` / `getHeight()/2` 定位；当父 Table 在 Android 竖屏把 Group 的宽高压成非 200×200 时，底座与摇杆心使用了两套不同中心，导致摇杆心偏到右上、底座留在左下，回正后仍然错位。
  - 修复：`Joystick` 新增 `layoutChildren()`，每次 `layout()`、`act()` 和拖动/回正都按 Group 的**实际宽高**计算：
    - 底座直径 = `min(宽, 高) * 0.84`，始终以 `(宽/2, 高/2)` 为圆心；
    - 摇杆心直径 = 底座直径 / 3，位置 = 中心 + 当前方向 × 限位；
    - `touchUp` 和 `act()` 都强制 `nx = ny = 0` 并重新调用 `layoutChildren()`，即使 Android 丢失了最后一次 `touchUp`，松手后也会自动回到正中心，并通知模拟器 `move(0,0)` 停止开火。
- **手机横屏摇杆应在最右**
  - `WorkshopBlockSim` 的顶部布局改为：左侧预览窗口、`top.add().growX()` 弹性空白、右侧控制列 `side` 靠右对齐（`right()`），并把顶部表格本身 `growX()` 拉满编辑器宽度；
  - 这样横屏时「视野范围 / 摇杆」整列会贴着编辑器右边缘，不再挤在预览窗口旁边；
  - 特别窄的竖屏（可用宽度 < 预览窗 + 200px 控制列 + 间距）时改为上下堆叠：预览在上、控制列在下靠右，避免摇杆被裁到屏幕外。
- **验证**
  - 900×420 横屏窗口：预览窗口在左，视野范围 / 摇杆列靠右边缘；
  - 420×900 竖屏窗口：极窄宽度自动上下堆叠；摇杆底座与黄色摇杆心同心；
  - 桌面 2560×1392 也应用同样布局，无异常日志。

## 1.38.10 更新（修复「1 项」重影 / 抖动，重做黄黑斜纹绘制）

- **炮塔右侧「1 项」重影、两个位置疯狂跳换**
  - 原因：数量标签沿用了 `hint()`，而 `hint()` 的 `Label` 开启了 `wrap(true)` 且没有固定宽度。在 Android 的字体度量下，shrink-to-fit 的按钮行每轮布局可能在两种垂直排布间振荡，肉眼 / 其他设备会看到旧位置与新位置同时残留（本机截图只能抓到其中一帧）。
  - 修复：数量标签改为**非换行、固定宽度 64** 的 `Label`；锁定的「研究中」标签也固定宽度 64，整列数量文字不再参与自动换行布局。
- **黄黑条纹为什么变成竖条 + 斜带**
  - 原因有两层：
    1. `TiledDrawable` 的**部分瓦片（partial tile）绘制路径**没有处理 `AtlasRegion.rotate`；当手机端的图集把 64×64 斜纹精灵旋转打包后，切出来的部分瓦片 UV 就错位；
    2. 我们的行高（44/56）小于 64 的瓦片高度，必然走 partial tile 路径，所以出现“上半截竖条链 + 下半截斜条带”的畸形图。
  - 修复：
    - 条纹优先使用运行时生成的 **未旋转 64×64 纹理**（16px 黄黑斜条），不再依赖可能被旋转打包的图集区域；图集精灵只在运行时纹理创建失败且未旋转时兜底；
    - 类别行与「添加建造分类」按钮高度统一为 **64**，正好等于瓦片高度，垂直方向全部走完整瓦片绘制，避开 partial tile 路径；
    - 桌面截图确认现在每行都是干净的 45° 黄黑斜纹，黄黑条带约 16 UI 单位，和字高接近。
- **验证**：桌面 2560×1392 预览类别页，条纹为连续斜纹；数量标签只显示一份「1 项」；无异常日志。

## 1.38.9 更新（修复冷却液被当成必需消耗、没冷却液就不能开火）

- **1.38.8 之后仍存在的冷却液老 bug**：用模板创建自定义炮塔时，`newContent()` 通过模板的匿名子类构造器 `new ...(id)` 实例化，模板类的实例初始化块会再次执行，先在克隆体的 `consumeBuilder` 中加入一个**新的、非可选的** `ConsumeLiquid`（例如 `diffuse` 的冷却液）。随后 `copyFields()` 跳过 `consumeBuilder`，`BaseTurret.init()` 又把复制后的 coolant 加入一次，结果克隆体同时有：
  - 一个构造器生成的 `optional = false` 冷却液消耗；
  - 一个 `checkInitCoolant()` 生成的 `optional = true` 冷却液消耗。
  非可选的冷却液会进入 `nonOptionalConsumers`，没有冷却液时炮塔效率为 0，`canConsume()` 返回 false，即使有弹药也不能开火——这就是“冷却液仅应提升射速，却变成必需消耗”的根因。
- **修复**
  - `WorkshopContent.newContent()` 在复制模板字段后调用 `copyTemplateConsumers()`：
    - 用模板当前的 `consumeBuilder` 列表重建克隆体的消费者列表（新 `Seq`，`Consume` 描述对象继续共享）；
    - 丢弃克隆体匿名构造器初始化块生成的重复消费者；
    - 模板的电力、液体弹药等其它消费者也一并保留。
  - 结合 1.38.8 的 `Consume` 共享复制，冷却液现在只有一份且为可选 booster：没有冷却液时炮塔仍能用弹药开火，通入冷却液时只提升射速。
- **验证**：用模板 `diffuse` 实时导入，日志得到 `nonOptionalLiquid=0 optionalLiquid=1 consumers=3`，`lastError` 为空；不再出现空指针或非可选冷却液。

## 1.38.8 更新（修复导入埃里克尔炮塔时 ConsumeLiquid 空指针）

- **问题**：从原版内容导入埃里克尔炮塔（日志中对应 `diffuse` / 新炮塔 1，需求为铍 150 / 硅 200 / 石墨 200 / 钨 50）时，报错：
  ```
  Attempt to read from field 'short mindustry.ctype.Content.id' on a null object reference
  in ConsumeLiquid.apply(Block)
  ```
- **原因**：`diffuse` 有 `coolant = consume(new ConsumeLiquid(Liquids.water, ...))`。`WorkshopProps.copyFields()` 用反射复制模板字段时，把 `coolant` 深拷贝成了一个新的 `ConsumeLiquid`；但 `ConsumeLiquid` 的 `liquid` 字段是 `final`，通用深拷贝只调用受保护的无参构造器，导致 `liquid == null`。随后自定义炮塔 `init()` 时 `BaseTurret.checkInitCoolant()` 把这个坏 coolant 加入消费者，`Block.init()` 调用 `ConsumeLiquid.apply()` 就触发空指针。
- **修复**
  - `WorkshopProps.copyInto()` 现在把 `Consume` 类型的字段（包括 `coolant`、`consPower` 等消费描述对象）直接共享模板的实例，不再做丢失 `final` 字段的通用深拷贝；
  - 这样导入 `diffuse` 后冷却液消费者、液体过滤器和 `init()` 都正常，立即生效不再提示失败；
  - 同时 `WorkshopTurretRenderer.draw()` 对 `templateDrawer.draw()` 加了兜底 try/catch，并在基础帧缺失时直接返回，避免某次实时导入初始化失败后又把“模拟”页面的绘制弄崩；日志中的第二个 `TextureRegion.found() on null` 错误不会再出现。
- **验证**：桌面端用 `diffuse` 调用 `WorkshopContent.createNew()`，新版本返回 `ws-block-2`、`lastError` 为空，日志没有 `ConsumeLiquid` NPE；随后已恢复用户原 workshop 配置。发布 zip 内含 `classes.dex`、`scripts/main.js`、图集斜纹图。
- 安卓真机仍建议重新导入一次「diffuse / 新炮塔 1」确认；之前已经保存到手机配置中的错误条目会在 1.38.8 启动时按模板重新创建， coolant 复制修复后即可正常初始化。

## 1.38.7 更新（安卓旋转闪退真正原因：ApplicationListener 缺少 resize 实现）

- **崩溃文件给出的确凿堆栈**
  - `files.zip` 里的 `crash_1797607*.txt`（1.38.3 ~ 1.38.6 的每次旋转）全部是同一个错误：
    ```
    java.lang.AbstractMethodError: abstract method "void arc.ApplicationListener.resize(int, int)"
      on receiver java.lang.Class<dsh.planetforge.LanguageManager$1>
      at arc.backend.android.AndroidGraphics.onSurfaceChanged(...)
    ```
- **原因**：`LanguageManager` 里用于定时扫描界面文字的匿名 `ApplicationListener` 只覆写了 `update()`，依赖 `ApplicationListener` 的接口默认方法来实现 `resize` 等回调。桌面 JVM 可以直接使用默认方法，但安卓接收到的模组 DEX 不会为这个匿名类补齐继承的默认方法；旋转时 `AndroidGraphics.onSurfaceChanged` 调用 `resize` 就抛出 `AbstractMethodError`，进程直接闪退。这与之前的 `last_log` 中看不到异常一致——它不会写进 Mindustry 的普通日志。
- **修复**
  - 在该匿名监听器中**显式实现全部回调**：`init / resize / update / pause / resume / dispose / exit / fileDropped`，其中 `resize` 等为安全空操作，`update()` 保留原有语言扫描逻辑；
  - 因此不再依赖 D8 / ART 对接口默认方法的继承行为，桌面和安卓都能正常收到旋转回调。
  - 保留前几版的所有保护（正常加载器优先的脚本、图集条纹、隐藏地图列表不再重建、按钮尺寸保护等）。
- **验证**：编译后检查 `LanguageManager$1` 确实包含 `resize(int,int)` 等显式方法；构建 release zip 含 `classes.dex`；桌面启动日志无异常。安卓真机旋转仍需你安装后确认。

## 1.38.6 更新（安卓旋转崩溃：不再重建隐藏的地图列表 UI）

- **新日志分析**：`last_log(2) (1).txt` 中：
  - Java 侧只初始化一次，`script` 显示跳过内存 DEX；没有 NPE；
  - 日志停在启动后的 `map-list workshop buttons installed`（第一次由 ResizeEvent 触发，此时地图列表对话框其实还没打开），然后旋转时闪退且没有 Java 异常堆栈。
  - 说明旋转时我们的全局 `ResizeEvent` 监听仍在给**未显示的地图列表**注入按钮；安卓旋转时原生窗口尺寸正在变化，重建隐藏对话框的 UI 存在竞态。
- **修复**
  - `PlanetForgeMod` 的全局 `ResizeEvent` 监听现在只在 `ui.maps.getScene() != null`（地图列表确实显示在舞台上）时才 `Core.app.post(ensureMapListButton)`；
  - 地图列表隐藏时（主菜单 / 游戏中 / 其他界面）旋转不再触碰地图列表 UI；下次打开地图列表时由 `ui.maps.shown` 正常注入按钮行；
  - 地图列表显示时旋转仍会刷新按钮行，配合 1.38.5 的宽度保护 / 1.38.4 的弹窗重建保护。
- **预期日志**：正常启动后不会立刻出现 `map-list workshop buttons installed`；第一次打开地图列表时才出现一次（如果旋转时地图列表可见，`setup()` 后可能会再出现一次，属于正常重建）。
- 当前环境无安卓设备 / adb，仍需要在手机上验证。如果 1.38.6 仍闪退，请提供 `adb logcat -b crash` 的 `FATAL EXCEPTION` 堆栈（`last_log` 本身没有记录到崩溃异常）。

## 1.38.5 更新（安卓旋转闪退加固：图集条纹 + 旋转尺寸保护）

- **新日志分析**：`last_log(1) (1).txt` 显示 1.38.4 的启动重复初始化已修复：
  - `[dsh-planet-js] Java side loaded by normal mod loader; skipping in-memory dex` 只出现一次；
  - `[dsh-planet] language` 只出现一次，无启动 NPE。
  - 后面的第二次 `map-list workshop buttons installed` 是正常现象：地图列表 `setup()` 会清空按钮行，`shown` 回调再把自定义行加回去；不是第二次启动。
- **旋转加固**
  - 黄黑条纹不再用运行时 `new Texture(Pixmap)` 创建裸纹理；改为随 mod 打包的图集精灵 `sprites/dsh-research-stripes.png`（64×64 斜纹），通过 `Core.atlas.find("dsh-research-stripes")` 生成 `TiledDrawable`。图集纹理由引擎管理，安卓旋转/配置变化后不会残留失效的裸 GL 纹理。运行时纹理仅作为图集缺失时的兜底。
  - `build.ps1` 现在会把 `sprites/` 打包进发布 zip 和源码包，并在非 `-SkipDex` 构建时校验 `classes.dex` / `scripts/main.js`。
  - `ensureMapListButton()` 对窗口宽度做最小值保护（至少 280）和按钮宽度正值保护，避免安卓旋转瞬间报告 0/负宽度时把负尺寸喂给按钮布局。
- **验证**
  - 桌面模拟：打开地图列表 → 2560×1392 → 900×420 → 2560×1392 两次旋转重建，无异常，地图列表与自定义工坊按钮行正常；
  - DEX 包含新类；`scripts/main.js` 语法检查通过；启动日志单次初始化。
  - 当前环境仍没有 adb / 安卓设备；请用新包在手机上再测旋转。如果仍闪退，需要在闪退后抓取 `adb logcat -b crash` 或 `FATAL EXCEPTION` 堆栈，因为 `last_log.txt` 本身没有记录到这次异常。

## 1.38.4 更新（修复安卓旋转闪退：重复初始化 Java 侧）

- **从手机日志定位到的问题**
  - 日志出现两次 `[dsh-planet] language: mode=zh_CN ...`、两次 `map-list workshop buttons installed`，以及 `[dsh-planet-js] Android Java bootstrap failed: JavaException: java.lang.NullPointerException`。
  - 原因：Mindustry 在 `mods.loadScripts()` 阶段执行 `scripts/main.js`，此时正常 Android Java 模组已经创建了 `lm.main` 实例，但尚未执行 `loadContent()`，所以 `planet == null`；1.38.3 的脚本仍以 `planet` / 按钮判断初始化，导致它在正常 Java 管线之外又加载了一份内存 DEX、再次初始化并触发 NPE，随后横竖屏切换时重复的监听器 / 状态引发闪退。
- **修复**
  - `scripts/main.js` 现在只要发现正常加载器已创建 `lm.main` 就直接跳过内存 DEX 引导；正常管线会继续调用 `loadContent()`、`init()` 并触发一次 `ClientLoadEvent`。只有 `lm.main == null`（安卓加载器确实无法实例化预编译类）时才走内存 DEX 回退。
  - `PlanetForgeMod` 新增 `javaInitialized` 标记，`init()` 与 `loadContent()` 都做了幂等保护，避免同一实例被重复初始化。
  - 对话框的旋转重建增加 `getScene() != null` / `Core.scene != null` 保护；横竖屏切换时如果弹窗已经关闭或被系统隐藏，不再继续重建已脱离舞台的 UI。
- **验证**：脚本通过 JS 语法检查；桌面最终启动日志保持单次初始化、无异常；打包后 zip 含 `classes.dex` 与新类。由于制作环境仍无安卓设备 / 模拟器，安卓端需要你重新安装后测试横竖屏切换，并把新的 `last_log.txt`（若仍崩溃）发来。

## 1.38.3 更新（条纹与字体匹配 + 自定义兵种锁定 + 安卓基础适配）

- **黄黑条纹加粗**：锁定的行和「添加建造分类」按钮的斜纹平铺尺寸从 28 改为 64（黄/黑条带约 16 个 UI 单位宽），与界面文字字号更接近，原先过密的细条纹改为更清晰的大斜纹。
- **自定义兵种也锁定**：从地图列表进入「自定义兵种」后，「兵种」类别行同样是斜向黄黑条纹背景并显示「研究中」，点击只提示「研究中，未完成」；不会进入自定义列表 / 编辑器。
- **安卓基础适配**
  - 修复 `scripts/main.js` 判断“Java 侧已初始化”时仍使用旧按钮名 `dsh-planet-custom` 的问题：现在同时识别当前按钮行 `dsh-workshop-row`，避免安卓在 Java 初始化完成后再次用内存 DEX 初始化，导致重复注册内容 / 事件。
  - Android 上跳过 `sun.misc.Unsafe` 扩展 `Category` 枚举的代码路径（自定义建造分类目前处于研究中锁定状态）；工作坊数据和界面仍正常加载，避免安卓隐藏 API 限制引发启动问题。
  - 发布 zip 继续同时包含桌面 `.class` 与安卓 `classes.dex`；同一个 `CustomWorkshop-1.38.3.zip` 可直接放入安卓 Mindustry 的 mods 目录或在游戏内导入。
  - **小屏 / 手机布局适配**：
    - 修复紧凑标题栏在竖屏下把「保存 / 返回」留在标题同一行、导致对话框宽度（实测 475）超过 420 窗口的问题；现在窄屏操作按钮只出现在第二行，实测内容宽度 414 ≤ 420，不再左右裁切；
    - 分类列表、条目列表、编辑器滚动区设置 `minHeight(0)`，短屏幕下可真正收缩并在内部滚动；
    - 短横屏（高度 < 560）隐藏副标题、使用紧凑标题 / 行高 / 按钮，分类列表可显示更多行，条目页右侧操作按钮保持可见；
    - 竖屏条目页改用简短数量提示，避免长提示挤压列表；
    - 在 900×420 横屏与 420×900 竖屏窗口下实际检查了类别页与炮塔条目页：无横向裁切，右侧 / 顶部操作区可见，列表可在剩余区域滚动。
  - `build.ps1` 打包后会检查 zip 中同时存在 `classes.dex` 与 `scripts/main.js`，缺失时直接失败，避免产出不完整安卓包。
- **安卓测试说明**：当前工作环境没有 `adb`、Android SDK、模拟器或已连接设备，因此无法在这里直接执行真机/模拟器运行测试；已进行 DEX 打包验证、主入口脚本静态检查与手机尺寸窗口回归，真机测试步骤见 README 末尾的「安卓测试清单」。

## 1.38.2 更新（未完成功能的研究中锁定界面）

- **自定义建筑类别选择**
  - 只有「炮塔」可以选中并进入；
  - 其余类别（钻机、物品传送带、液体传送管道、电力、防御、工厂、兵种、功能以及已有的自定义建造分类）均为斜向黄黑条纹背景，显示「研究中」，不能进入编辑 / 删除；
  - 底部「添加建造分类」按钮同样改为斜向黄黑条纹背景并锁定；
  - 点击任何锁定行或「添加建造分类」都只提示「研究中，未完成」，不会打开列表或创建分类。
- **其他自定义类别选择**
  - 状态、天气、物资、液体、游戏机制均为斜向黄黑条纹背景并显示「研究中」，点击只提示「研究中，未完成」；
  - 「自定义科技树」保持正常可点击。
- **自定义兵种**：未受影响，保持原有流程。
- 条纹由运行时生成的 32×32 黄黑斜纹贴图经 `TiledDrawable` 平铺实现（不依赖外部资源），锁定标签使用 `Styles.outlineLabel` 以保证条纹背景上的可读性；若贴图生成失败会自动退回黑底，不会崩溃。
- **验证**：打开自定义建筑类别页，确认仅炮塔为正常深色行，其他类别与「添加建造分类」为斜向黄黑条纹并带「研究中」；打开其他自定义类别页，确认前五项锁定、仅自定义科技树正常。

## 1.38.1 更新（列表按钮改名 + 建造栏分类校准 + MOD 科技分类）

- **「编辑界面」改名**：自定义建筑类别页选中类别后，下方按钮文字改为「自定义列表」；提示文字同步更新。
- **建造分类按游戏实际建造栏校准**：
  - `WorkshopContent.nativeBlockCategory()` 不再优先使用 `BlockGroup`（核心的 group 是 `walls`，所以以前被误归到防御），改为直接按 `Block.category` 映射。
  - 现在核心 / 仓储 / 效果块进入「功能」，钻机进入「钻机」，传送物流进入「物品传送带」，液体进入「液体传送管道」，工厂进入「工厂」，兵种工厂进入「兵种」等；
  - 原版 `logic` 分类在工坊的 9 个分类中并入「功能」；自定义建造分类仍然优先保留；
  - 入口列表、导入原版浏览器、自定义建筑列表都会自动跟随新的分类规则，历史内容无需手动修改。
- **原版星球的科技树编辑器区分原版 / MOD 科技**：
  - 对原版星球（塞普罗、埃里克尔），「物品 / 建筑 / 兵种 / 地图」四个原版分类现在只列出**该星球原版科技树本来就有的内容**；
  - 新增第五个「MOD 科技」分类：列出所有不在该星球原版科技树中的内容（例如通过自定义科技树加入塞普罗的 `dacite-boulder`、沙盒方块、MOD 内容、自定义内容），可在该分类中查看 / 选择 / 管理；
  - 因此像安山岩块这类由 MOD 添加进原版星球的科技，不会再出现在「建筑」等原版分类中，也不会在原版分类中可选；
  - 详情来源对这类节点显示「MOD 添加」，不再把 `dacite-boulder` 的原版来源误当成原版科技树节点；
  - 自定义星球 / MOD 星球的四个内容分类行为保持不变。
- **验证**：
  - 程序化检查：塞普罗 `duo` 属于原版科技 (`true`)，`dacite-boulder` 不属于原版科技 (`false`)；`coreShard` 的工坊分类与原生分类均为 `other`（功能），`logicDisplay` 为 `other`；
  - 打开塞普罗科技树编辑器：类别栏显示「物品 / 建筑 / 兵种 / 地图 / MOD 科技」，在「MOD 科技」中选中安山岩块时详情显示「标识 dacite-boulder · MOD 科技 · MOD 添加」且节点状态正确；
  - 类别选择页按钮已显示为「自定义列表」，原版类别删除按钮仍为禁用状态。

## 1.38.0 更新（自定义内容工作流重构 + 自定义建造栏分类）

### 工作流优化

- 从地图列表点击「自定义建筑」「自定义兵种」「其他自定义」后，先进入**类别选择页**：
  - 建筑类别改为与玩家建造栏一致的整页单列竖排：**炮塔、钻机、物品传送带、液体传送管道、电力、防御、工厂、兵种、功能**；
  - 兵种类别选择页提供「兵种」入口；其他自定义提供「状态、天气、物资、液体、游戏机制、自定义科技树」；
  - 点击类别行选中，再点底部「编辑界面」进入该类别；
  - 建筑类别页底部有横贯全宽的「添加建造分类」按钮，下方在选择类别后显示「编辑界面」「删除类别」；原版 / MOD 自带类别禁止删除。
- 进入类别后是新的**条目列表页**：
  - 左侧竖排显示该类别下的自定义内容，占据大部分宽度；每行显示图标、名称、**制作时间**、**是否已分配至星球科技树 / 已分配的星球名称**；
  - 右侧固定操作区：「导入原版」「新建」常驻；只有选中条目后才会出现「删除该项」「编辑」；
  - 不再在左侧列表旁强制显示编辑器。
- 只有点击「编辑」或新建 / 导入成功后，才进入**全屏编辑器**；由于左侧分类和列表已收起，编辑器横向占满窗口；返回时回到刚才的条目列表。
- 修复 `WorkshopContent.defOf()` 按当前内容名称反查定义时可能取到同类型第一个自定义条目的问题（现在按内容对象精确匹配；删除 / 修改分类不会再误操作别的内容）。

### 新功能：自定义建造栏分类

- 「自定义建筑类别选择」页的「添加建造分类」打开对话框：可输入名称并从 12 个内置图标中挑选建造栏图标。
- 自定义分类以 `cat-1` 这样的 id 保存在 `workshop.json` 的 `buildCategories` 中，拥有名称、图标；可在条目页「类别设置」中改名称 / 图标。
- **真正进入游戏内建造栏**：运行时通过 `BuildCategories` 扩展 `Category` 枚举，注册对应图标到 `Icon.icons`，并补齐 `PlacementFragment.categoryEmpty`、`blockSelect`、`PrebuildAI.priorities` 等按分类下标使用的数组；随后刷新建造栏分类栏。
  - 在游戏中会看到新增分类按钮（位于原生分类之后），点击后显示属于该分类的自定义建筑；
  - 删除自定义分类会同步移除枚举项及建造栏按钮，并把其中的自定义建筑移回「功能」分类；
  - 运行时若无法扩展枚举（受限环境），工作坊内分类管理仍然可用，只是游戏内不会新增分类按钮。
- 建筑编辑器「基本属性」新增「建造分类」行和「选择分类」：
  - 可把已有自定义建筑移入任意自定义分类，或恢复为「自动（按原版 / MOD 类型）」；
  - 在自定义分类页「新建」或「导入原版」创建的建筑会自动归入该自定义分类；
  - 自定义分类建筑的基本分类枚举可保存 / 重启恢复，分类切换后立即重算建造栏。
- 删除分类时，所属建筑恢复其进入自定义分类前的原版类型分类（如炮塔回到炮塔），不会因悬空枚举而消失。

### 验证

- 2560×1392 横屏下依次检查：类别选择页、选中类别后的三按钮区、条目列表（未选中 / 选中）、全屏编辑器；
- 添加自定义分类「测试分类」，将 `ws-block-6` 归入其中：工作坊分类页显示、条目标记正确；进入塞普罗存档后，游戏右下建造栏出现新的星标分类按钮，点击可看到并选中该自定义建筑；
- 删除该测试分类后：枚举恢复为 10 个原生分类，建筑回到 `turret`，无异常；
- 通过程序化创建、保存、重启加载验证 `buildCategories` 持久化。

## 1.37.1 更新（修复科技跨星球泄漏）

- **问题**：在埃里克尔自定义科技树加入的科技（例如沙盒工具 `remove-wall`，中文名「移除墙」），到塞普罗也能使用。
- **原因**：
  - 1.36.2 为了让沙盒环境方块进入建造栏，把它们的 `buildVisibility` 改成了 `shown`；但 `shownPlanets` 为空时原版 `isOnPlanet()` 会视为「所有星球可用」；
  - 埃里克尔加入的 `remove-wall` 原本没有科技树归属，`shownPlanets` 为空；进入塞普罗时 `restoreContentPlanets()` 又把它恢复为空，导致它在塞普罗也通过了 `environmentBuildable()`；
  - 另外 `Control.playSector()` 是在 `SaveSlot.load()` 返回之后才写入 `state.rules.sector`，所以在 `WorldLoadEvent` 当下用 `state.getPlanet()` 还可能拿到上一个星球。
- **修复**：
  - 新增 `CustomTechTrees.applyPlanetExclusivity(Planet)`：汇总所有自定义科技树里的方块 / 兵种为「受管内容」；当前星球只允许使用**本星球自定义科技树中 inTree 的条目**，其余受管内容清空 `shownPlanets` 后固定到对侧星球作为隐藏标记，避免空集合被原版当成全星球可用；
  - `WorldLoadEvent` 里照常执行第一次处理，并在下一帧再次按真实的 `state.getPlanet()` 执行 `applyPlanetExclusivity()`，覆盖 `playSector()` 后写 `rules.sector` 的时序；
  - 单位同样纳入受管内容；原版未纳入任何自定义树的普通内容保持原行为。
- **验证**：
  - 加载塞普罗区块：`removeWall` → `serpulo=false, erekir=true`；`dacite-boulder` → `serpulo=true, erekir=false`；
  - 加载埃里克尔区块：`removeWall` → `serpulo=false, erekir=true`；`dacite-boulder` → `serpulo=true, erekir=false`（`state.getPlanet()` 均为实际加载的星球）。

## 1.37.0 更新（自定义科技树界面布局优化）

- **横屏 / 桌面布局**
  - 左侧科技选择区撑满整个左半屏：搜索框、科技网格使用剩余全部高度；
  - 原来的左侧下方「科技介绍」移到右下，放在「科技前置」上方，同一滚动区域中先显示科技名称 / 标识 / 描述 / 状态，再显示「加入科技树」与研究前置、研究资源；
  - 科技网格与右下信息区只在内容实际超出可视范围时滚动（`ScrollPane` 自适应高度，关闭强制滚动条，淡出滚动条）；
  - 宽屏下科技网格最多 9 列（原来 6 列），更充分利用横向空间。
- **竖屏 / 窄屏布局**
  - 顶部：科技类别（物品 / 建筑 / 兵种 / 地图）；
  - 其下：科技选择（搜索 + 图标列表）；
  - 再下：科技介绍与科技前置；
  - 最底部：取消 / 确认 / 「科技树中显示 / 科技树中不显示（即引用）」按钮；
  - 高度不足时外层整体可滚动，正常竖屏下内部区域各自按比例分配高度、各自只在溢出时滚动。
- **细节**
  - 取消了左侧科技网格的固定高度，避免桌面下半屏留出大块空白；
  - 左上显示 / 引用按钮与底部按钮统一使用固定合理宽度，避免中文被挤成两行；
  - 英文模式新增「科技介绍」与新版提示文字的离线译文。
- **验证**：在 2560×1392 横屏与 760×1240 竖屏窗口分别打开自定义科技树编辑界面，选中安山岩块 `dacite-boulder`，确认布局、滚动与介绍 / 前置显示正常。

## 1.36.2 更新（沙盒环境类科技自动进入功能区）

- **问题**：安山岩块 `dacite-boulder` 这类环境建筑（`Floor` / `Prop` / `StaticWall` 等）在原版里从未调用 `requirements(...)`，因此只有 `Block` 字段默认类别 `distribution`，`buildVisibility` 还是 `hidden`，也不在当前星球的 `shownPlanets` 里；加入科技树后仍然不会出现在玩家建造栏。
- **修复**：`CustomTechTrees.prepareBuildableBlock()` 处理自定义科技树里的建筑节点：
  - 把当前星球加入方块 `shownPlanets`；每次 `WorldLoadEvent` 中 `restoreContentPlanets()` 后由 `applyPlanetContent()` 重新补上，避免原版内容过滤把它清掉；
  - 仅对可建造科技（`placeablePlayer` 且 `canBeBuilt()` 或沙盒环境方块）自动归类；
  - 沙盒环境方块（`Floor` / `OverlayFloor` / `Prop` / `StaticWall` 等，排除 `air`）自动改为 `Category.effect`（与核心同一栏「功能」区），`hidden` 可见性改为 `shown`；
  - 普通可建造建筑保留原类别，不改变原版分类；`category == null` 的方块也归入 `Category.effect`。
- **兼容**：`Floor` / `OverlayFloor` 在游戏内建造完成时会分别落到地板 / 覆盖层，`Prop` / `StaticWall` 会作为方块放置，仍沿用游戏本身 `ConstructBlock.constructFinish` 的处理逻辑。
- **验证**：读取当前塞普罗自定义树（含 `dacite-boulder`）后：`cat=effect`、`vis=true`、`hidden=false`、`onSerpulo=true`、`canBuild=true`；加载塞普罗区块 23 后仍为 `effect / vis=true / onSerpulo=true / env=true / unlocked=true`。

## 1.36.1 更新（修复自定义物品导致战役区块崩溃）

- **崩溃原因**：游戏在加载基础内容时创建了各区块的 `SectorInfo`，其中的 `ItemSeq.values` 按当时的原版物品数量（22 项）分配；自定义工坊新增物品（例如 `ws-item-1`，第 23 项）后，读写区块信息时 `ItemSeq.write()` 会访问 `values[22]`，抛出 `ArrayIndexOutOfBoundsException: Index 22 out of bounds for length 22`，表现为设置科技后进入 / 加载战役区块时崩溃退出。
- **修复**：`WorkshopContent.ensureSectorItemCapacity()` 在全部内容加载完成后，把所有星球区块的 `SectorInfo.items` 与 `SectorInfo.lastImported` 用 `ItemSeq.copy()` 扩容到当前 `content.items().size`，原有数量不丢失；在启动、客户端加载完成以及运行时新增自定义物品时都会同步执行。
- **顺带修复**：图标选择弹窗（前置需求 / 研究资源）原来默认把第一个图标显示为选中，实际尚未选中；现在默认未选择，点击后才高亮，点「确定」才生效。
- **测试**：在保留当前 `techtrees.json`（塞普罗自定义树，含安山岩块 `dacite-boulder` 节点）与 `ws-item-1` 自定义物品的情况下，分别成功加载了埃里克尔区块 10 与塞普罗区块 23；并打开塞普罗研究科技树确认无异常。

## 1.36.0 更新（自定义科技树）

- **入口**：「其他自定义」分类新增「自定义科技树」按钮；点击后弹出选择星球界面，按「原版星球 / MOD 星球 / 自定义星球」三个小标题分组，点击星球进入编辑界面。
- **编辑界面（横屏）**：左半屏为科技选择、已选科技详情与确认区域；右上为科技类别，右下为科技前置。窄屏 / 竖屏自动上下排列。
- **左侧**：
  - 左上角有「取消」「确认」按钮，以及「科技树中显示 / 科技树中不显示（即引用）」两个切换按钮；
  - 科技类别默认不选，此时科技选择与详细选择面为空；选中类别后显示搜索框、科技图标列表和选中科技的详情；
  - 已加入科技树的科技高亮显示；点击科技仅选中，不直接修改科技树。
- **右上：科技类别**
  - 物品 / 建筑 / 兵种 / 地图四个按钮；默认未选中；切换类别会清空当前选择。
- **右下：科技前置**
  - 未加入科技树时只显示未开启的「加入科技树」开关；开启后展开「研究前置条件」与「研究资源需求」两个折叠项；
  - 「研究前置条件」下分地图前置、科技前置、物品前置；每项已有需求后带「显示」勾选和「删除」按钮，勾选「显示」后游戏内该条需求显示为 `???`；三类需求各带「添加需求」按钮；
  - 点击「添加需求」打开图标网格选择弹窗（类似数据库）；没有贴图的条目显示 `{hono}`；点击选中后下方显示名称，最下方是「取消」「确定」；候选来自原版 / MOD / 已保存的自定义星球科技树（含当前草稿里的节点）；
  - 「研究资源需求」可添加、删除资源并修改数量；默认新资源数量为 100；
  - **物品**：隐藏研究前置与研究资源，只保留「获得该物品则显示」开关。开启后，在战役中获得该物品便解锁该科技与战役数据库的对应内容；关闭则默认已解锁；
  - **地图**：保留研究前置，不显示研究资源需求；**建筑 / 兵种**：两种折叠项均显示。
- **实际生效**：
  - 数据保存在模组配置目录的 `techtrees.json`，按星球持久化；
  - 保存后重建并替换该星球的 `Planet.techTree` 克隆树（原版 / MOD 星球的原树保留在内存中供旧科技选择工具继续使用），不影响其他星球；
  - 「不显示（即引用）」的节点不进入克隆树，但可以作为其他节点的研究前置；
  - 从原有科技树打开编辑器时会先快照当前节点、前置与资源，保存后保留原树布局；
  - 自定义星球保存自定义科技树时同步旧版 `TechConfig.selected` 建造过滤，保证节点对应的建筑 / 兵种可在建造菜单使用。
- **涉及文件**：新增 `CustomTechTrees.java`、`CustomTechTreeDialog.java`、`TechTreePickerDialog.java`；`PlanetTechTreeBuilder.java`、`PlanetForgeMod.java`、`ContentWorkshopDialog.java` 做了接入；英文界面的 54 条新译文已加入 `assets/lang/workshop_en.json`。

## 1.35.0 更新（中 / 英语言切换 + 自动中文翻译 + 界面清理）

- **设置 → 语言翻译 / Language**
  - 在游戏设置中新增语言页，可在 **中文（自动翻译英文）** 与 **English** 之间切换；
  - 默认中文；切换立即生效，不需要重启；语言选择同时写入官方 `locale`，与「设置 → 语言」保持一致；
  - 语言页会显示当前载入的游戏 / 模组词条、工坊界面译文与内容名称数量，并提供「重新扫描翻译库」。
- **中文模式：自动把英文切换为中文**
  - 离线读取游戏自带的 `bundles/bundle.properties` 与 `bundle_zh_CN.properties`，以及所有已启用（含数据类）模组的同类文件，自动建立英文 → 中文词典；
  - 同时切换 `Core.bundle`、全部非自定义 `UnlockableContent` 的 `localizedName / description / details`，以及当前屏幕上的标签（输入框不处理，避免改动玩家输入）；
  - 每 0.35 秒扫描一次场景标签，所以切换前已创建的文本、提示框、动态拼接的标签也会自动转换；
  - 从模板复制出来的自定义内容，若描述 / 详情仍与模板文字一致，会跟随模板语言切换；玩家自己改过的描述不会被覆盖。
- **English 模式**
  - 游戏、原版 / 已安装模组界面与内容名称切回英文原文；
  - 内置 977 条工坊界面英文译文（`assets/lang/workshop_en.json`），自定义工坊 / 星球工坊界面也会一起切换；
  - 运行时不需要联网；`tools/make-ui-en.py` 只是开发时生成、校对词条的辅助脚本。
- **修复与清理**
  - 贴图关系里的模板源原来显示内部 id（如 `scatter`、`duo`），现在改为本地化名称（如「分裂」「双管炮」）；
  - 内容标题下的信息改为「标识 … · 建筑 / 兵种 / … · 来源」；基础属性页不再在每个中文字段名后重复显示英文变量名，「全部属性」技术页仍保留字段 ID 方便排查；
  - 子弹类型、分裂子弹按钮、程序化部件不再直接显示 `BasicBulletType` 等英文类名；
  - 修复「分类常用属性」中「范围」滑块重复出现两次的问题；
  - 在完整英文模式下，工坊的标签按钮改为 2 / 3 列自适应，左侧列表加宽，避免英文标签换行截断。

## 文件结构

- `mod.hjson`：模组元数据（`minGameVersion: 160`、`legacyCompatible`、`hidden`）。
- `icon.png`：512×512 游戏内模组封面/图标。
- `assets/cover.png`：1600×1600 展示封面；`assets/cover-base.jpg` 为原始渲染图。
- `tools/make-cover.py`：封面生成脚本（Pillow，可重新生成标题与图标）。
- `src/dsh/planetforge/`：Java 源码；`scripts/main.js`：Android 引导脚本。
- `assets/lang/workshop_en.json`：工坊界面英文字典（离线）；`tools/make-ui-en.py`：生成与校对该字典的开发脚本。
- 发布包包含 `mod.hjson`、`icon.png`、`classes.dex`、`scripts/` 与 `assets/lang/workshop_en.json`，不包含源码、封面素材和用于生成译文的开发脚本。

## 1.34.0 更新（逐部件替换贴图 + 自动多管轮流射击 + 整行拖动排序）

- **逐部件替换贴图（原版 / MOD 导入炮塔兼容模式）**
  - 「模板贴图关系」中每个可替换的部件 / 通用贴图右侧新增「贴图 ▸」按钮；
  - 展开后可导入 / 更换 / 清除替换贴图，保存为该炮塔的逐部件替换配置；
  - 支持的替换目标：
    - 模板炮管部件 / 装饰部件 / 弹药专属部件（按部件索引，如 `part:0`、`part:1`）；
    - 模板通用贴图：液体显示贴图、顶层贴图、热区贴图、轮廓贴图；
  - 渲染时复制一份模板部件再替换贴图区域，原版 / 其他 MOD 的模板部件不会被修改；
  - 模板部件原有的位置、后坐力槽、预热 / 开火进度动画仍然生效，只替换其贴图；
  - 从「原版内容」导入的炮塔同样适用；没有做替换的炮塔仍直接使用模板绘制器（完全兼容原生表现）。
- **多管射击按「后坐力槽数」自动设置**
  - 设置 `recoils`（后坐力槽数）为 N 后自动把射击模式配置成 N 管轮流射击：
    - 模板原本是 `ShootAlternate` 时只更新 `barrels = N`，保留原有散布 / 齐射设置；
    - 模板是 `ShootBarrel` 且炮管数量恰好等于 N 时保持原样；数量不一致时按原布局间距推导出 N 管 `ShootAlternate`；
    - 其他射击模式（包括空白炮塔的默认模式）自动转为 N 管 `ShootAlternate`，保留原有 `shots / shotDelay / firstShotDelay`；
  - 每次修改后坐力槽数都会自动更新，无需手动再改射击模式。
- **自定义贴图整行可拖动**
  - 不再只能拖 `≡` 手柄：按住自定义贴图行的空白处或任意文字区域即可拖动排序；
  - 行内的「设置 / 删除 / 导入」等按钮仍保持独立点击，不会误触发拖动。

## 1.33.1 更新（后坐力槽数调整修复 + 炮管贴图轮换参与）

- **修复调整「后坐力槽数」后模拟卡住不动**
  - 根因：`TurretBuild.curRecoils` 数组按旧槽数分配，`updateTile()` 按新 `recoils` 循环时越界，模拟线程捕获后停止运行；
  - 新增 `ensureRecoilBuffer()`：只扩容不缩小，修改 `recoils` 时同步当前世界已存在的炮塔建筑，并在模拟每帧 `updateTile()` 前校验一次；
  - 槽数减少时保留旧数组长度，原版/模板绘制器按部件 `recoilIndex` 取值也不会越界；若自定义炮塔的槽数少于模板部件需要的槽位数，会自动切到带安全回退的自定义渲染器。
- **新增「后坐力槽」，让自定义炮管贴图参与轮流射击**
  - 自定义贴图目标选为「炮管」时，其设置里新增「后坐力槽（-1 跟随整体）」；
  - 填 `0 / 1 / 2 …` 对应炮塔的第 1 / 2 / 3 根炮管（例如 Duo 的两个炮管分别是槽 0、槽 1）；
  - 该图层绘制时会读取对应槽位的 `curRecoils`，按 `recoilPow / recoil` 计算后坐位移，和模板炮管部件同步轮流后坐；
  - 填 `-1` 时维持原来的整体后坐行为；只有目标为「炮管」的图层才显示此字段。
  - 注意：射击位置仍由炮塔模板的射击模式决定；`recoils` 要与模板的炮管数量匹配，模板本身为多管轮流射击（如 Duo / Cyclone / Salvo）时对应槽位才会交替开火 / 后坐。

## 1.33.0 更新（贴图设置按贴图拆分 + 自定义贴图拖动分组编辑）

- **位置与动画改成每个贴图独立展开**
  - 底座贴图、炮管贴图、每个自定义贴图都有各自的「设置 ▸ / 收起 ▾」；
  - 底座：独立 X/Y 偏移、缩放、帧数、每行列数、动画速度、循环、开火同步；
  - 炮管：独立 X/Y 偏移、缩放、帧数、每行列数、动画速度、循环、开火同步；
  - 自定义贴图：独立目标类型、X/Y 偏移、缩放、帧数、每行列数、动画速度、循环、开火同步；
  - 字段修改会立即重新加载渲染器并在模拟窗口中预览，不需要切换页签。
- **删除旧版贴图导入区**
  - 移除底部旧的「贴图导入」标题、底座/炮管两行旧导入按钮以及全局「位置与动画」区；
  - 导入 / 更换 / 清除按钮移入各自贴图的设置组内。
- **自定义贴图像组件一样移动、分组编辑**
  - 额外贴图列表每行左侧新增 `≡` 拖动手柄，按住拖动到目标行释放即可调整从上到下的图层顺序，拖动时显示当前目标层；
  - 去掉重复的 ↑ / ↓ 按钮；
  - 每个自定义贴图的类型、导入/清除、位置、缩放、帧动画集中在该贴图自己的展开组里；
  - 旧版已保存的自定义贴图在首次加载时自动继承原来的共享偏移与动画速度（存储版本 2 迁移）。
- **基本属性中的动画相关参数移入「贴图动画」**
  - 「炮塔运动 / 动画参数」新增于贴图动画页（位于模拟运行下方）：
    - 后坐力、后坐时间、后坐力槽数（多炮管）、旋转速度、预热速度、冷却时间、阴影高度、开火震动；
  - 基本属性页不再重复显示后坐力、旋转速度、冷却时间、预热速度；
  - 这些参数仍可在「全部属性」中查看与编辑。

## 1.32.0 更新（多炮管 / 轮流开火兼容大优化 + 贴图关系去重分组）

- **未自定义外观的炮塔直接委托模板绘制器**
  - 没有导入自定义贴图、偏移、缩放或额外图层时，自定义炮塔直接用原版 / MOD 模板自己的 `drawer` 绘制；
  - 多炮管轮流开火 / 轮流后坐（Duo、Cyclone 等）、弹药专属部件（ammoParts）、液体炮塔、自定义 `DrawTurret` / 自定义 `DrawBlock` 子类 MOD 都与模板表现完全一致；
  - 模板绘制器只读复用，不在其身上执行 `load()`，不会改写原版或其它 MOD 的炮塔贴图。
- **自定义外观模式（导入贴图 / 偏移 / 缩放 / 额外图层）下的多炮管兼容**
  - 模板炮管部件仍按各自的后坐力槽（`recoilIndex`）轮流绘制，`curRecoils` 越界时安全回退到 `curRecoil`；
  - 复制模板炮塔的 `recoils`、射击模式、`turretLayer / shadowLayer / heatLayer` 等绘制参数；
  - 无热区贴图的模板（如 Duo）即使开火也不会再触发 `heat` 空指针；
  - 删除已废弃的旧 `WorkshopTurretDrawer` 重复代码。
- **「贴图关系」按类别分组 + 去重**
  - 不再把每个部件的轮廓 / 热区 / 高光重复列成多行；同一部件的同类贴图合并在同一行下方的「同组」行里；
  - 分组显示：通用模板贴图、炮管部件（多管轮流后坐 / 开火）、装饰部件、弹药专属部件、程序化部件（无贴图）、模板贴图、模板绘制器贴图、武器模板贴图；
  - 全局按贴图去重，同一张贴图不会在关系列表里重复出现；
  - 炮管部件标注所属后坐力槽（例如 `-barrel-l · 后坐力槽 0`、`-barrel-r · 后坐力槽 1`），可直接看出交替关系；
  - 补充阴影贴图、自定义阴影贴图、队伍色贴图等缺失关系；装饰部件标注「随预热展开 / 随后坐」等动画来源；
  - 模板中有程序化部件（无独立贴图）时也会列出部件类型，方便确认兼容性。

## 1.31.1 更新（修复新建炮塔模拟点击后卡死）

- **根因：空白/新建炮塔开火时渲染器空指针，且失败后模拟 FBO 未解绑**
  - 新建空白炮塔的视觉模板是 Duo；Duo 没有 `-heat` 贴图，所以自定义渲染器的 `heat` 为 `null`；
  - 炮塔一旦开火、热量大于 0，渲染器调用 `drawHeat()` 就会在 `heat.found()` 处抛出 `NullPointerException`；
  - 该异常发生在模拟 FBO 绑定期间，原代码只在正常路径调用 `fbo.end()`，异常后 FBO 一直保持绑定；主游戏后续画面全部画进了模拟 FBO，屏幕停留在最后一帧，看起来就像游戏卡死；
  - 另外模板装饰部件的 `recoilIndex` 可能超过新建炮塔自身分配的后坐力槽位，也改为越界时回退到 `curRecoil`。
- **修复**
  - `drawHeat` 仅在 `heat != null` 时调用（对没有热区贴图的模板同样生效）；
  - 模板部件的后坐力索引增加数组长度检查；
  - 模拟渲染的 `fbo.end()` 放入 `finally`，任何绘制异常都不会再把主画面留在模拟 FBO 中，界面不会再假死；
  - 模拟异常日志改为带完整堆栈输出，方便以后定位。

## 1.31.0 更新（模拟窗口尺寸拖条 + 完整贴图关系）

- **模拟窗口可用移动条调整显示尺寸**
  - 在模拟运行区域上方新增「显示尺寸」移动条，可拖动调整模拟窗口的像素尺寸；
  - 窗口保持 16:10 比例（如 360×225、1120×700、最大 1600×1000），大屏幕可以放大观察贴图与开火细节；
  - 最大尺寸会根据当前编辑区宽度自动限制，不会超出面板；小屏幕仍保持原来的默认尺寸；
  - 渲染缓冲（FBO）分辨率随窗口尺寸同步提高，放大后仍然清晰；
  - 尺寸设置保存在 `workshop.json` 的 `simWindowWidth` 中，切换页签/重建界面后保持；
  - 原有的「视野范围」格数调节保留（现在改名叫「视野范围」，用于缩放模拟观察范围）。
  - 建筑/炮塔模拟与兵种模拟窗口均支持该移动条。
- **贴图关系显示补全**
  - 炮管帧序列不再只显示前 12 帧，全部帧都会列出；
  - 增加「模板贴图关系」，完整列出原版 / MOD 模板实际使用的其余贴图：
    - 液体显示贴图、顶层贴图、热区贴图、轮廓贴图；
    - 模板装饰部件（`-back` / `-front` / `-nozzle` 等，含部件的轮廓 / 热区 / 高光贴图）；
    - 弹药专属装饰部件（ammoParts）；
    - 其他方块（钻机、工厂等）的模板贴图字段与模板绘制器贴图字段；
    - 兵种武器的模板贴图字段。
  - 额外贴图条目显示序号、目标类型、缩略图，并保持从上到下的图层顺序说明；
  - 自定义炮塔渲染器补上模板热区贴图的绘制，使「热区贴图」关系与实际显示一致。

## 1.30.0 更新（修复实际游戏内自定义炮塔不显示）

- **根因：模板字段深拷贝把 `Block.cacheLayer` 复制成了新对象**
  - 自定义内容复制模板属性时，`CacheLayer` 被深拷贝成新的实例，而不再是 `CacheLayer.normal` 单例；
  - 游戏世界渲染器用 `cacheLayer == CacheLayer.normal` 判断方块是否进入渲染索引，判断失败后方块不会进入 `blockTree`，因此实际游戏内完全不绘制；
  - 建造预览（幽灵）、图标、工坊模拟环境直接调用各自的绘制入口，不受此判断影响，所以之前会出现“预览/图标正常、放下后看不见，连 oh no 都没有”的现象。
- **修复**
  - `cacheLayer` 加入复制跳过列表，`CacheLayer` 在深拷贝时按单例引用保留；
  - 放置后的自定义炮塔现在会进入实际世界渲染流程，使用模板底座、炮管与装饰贴图正常显示。
- **验证**
  - 在真实加载的游戏世界中并排放置自定义炮塔与原版模板炮塔（Hail / Sublimate），自定义炮塔的 `drawer.draw()` 均被调用并截图确认可见；
  - 修复前同样的测试中自定义炮塔从未进入世界渲染。

## 1.29.0 更新（窗口外控件 + 液体需求/摇杆半径）

- **模拟窗口内不再放按钮**
  - 窗口大小调节、摇杆全部移到窗口右侧外部；
  - 窗口内只显示游戏画面；
  - 窗口大小仍可调，上限为 100 格；
  - 摇杆放大为 200×200 圆形，位于右侧。
- **摇杆按炮塔射程工作**
  - 摇杆推离中心的距离按比例映射到炮塔射程；
  - 摇杆半径 = 炮塔索敌半径；
  - 若炮塔有最小射程，推得太近时不会开火；可攻击近点的炮塔（minRange 为 0）可正常近距开火。
- **液体需求分类**
  - 液体弹药炮塔只显示液体弹药选择，不再显示冷却液；
  - 普通弹药炮塔仅在有冷却液需求时显示冷却液选择；
  - 「弹药 / 兵种」页在有冷却需求的炮塔上显示「冷却液需求」，并可通过 `coolantMultiplier` 调整冷却后的数值提升；
  - 「贴图动画」页只调整贴图/图层，不修改弹药、冷却等属性。
- **贴图关系增强**
  - 每个炮塔默认显示底座与炮管关系；
  - 额外贴图可新建并选择目标：炮管、装饰贴图、液体显示贴图；
  - 支持导入 PNG、上移/下移调整上到下图层顺序、删除；
  - 额外贴图会在模拟中按目标绘制。
- **修复实际游戏内炮塔不显示**
  - 自定义炮塔不再让模板绘制器以自定义名称重新加载，避免原版/MOD 炮塔的底座、炮管和装饰贴图区域被覆盖；
  - 模板贴图恢复完整，自定义炮塔在游戏世界与模拟窗口中都使用真实模板区域；
  - 去掉模拟中的额外阴影绘制，减少黑边。

## 1.28.0 更新（液体炮贴图 + 摇杆放大）

- **液体炮塔不再显示冷却液**
  - `LiquidTurret` / `ContinuousLiquidTurret` 等液体炮塔不再显示冷却液选择栏；
  - 液体炮塔的液体弹药即其工作液体，模拟中会自动补满；
  - 普通弹药炮塔仍保留冷却液选择。
- **液体量显示贴图**
  - 液体炮塔模板中的 `-liquid` 液体显示区域会按当前液体量与液体颜色绘制（`Drawf.liquid` 效果）；
  - 模拟中会按实际液量更新，液量变化时显示区域的颜色/填充随之变化；
  - 适用于升华等液体炮塔。
- **修复自定义炮塔贴图不显示 / oh no**
  - 自定义炮塔初始化时不再复用模板的绘制器实例，避免模板的绘制器被自定义名称重新加载而失去底座、炮管、装饰部件贴图；
  - 原版和 MOD 炮塔的贴图区域保持完整；
  - 自定义炮塔的底座、炮管、装饰部件（`-back` / `-front` / `-nozzle` 等）与液体显示贴图都会正常绘制。
- **UI 调整**
  - 删除光效按钮；
  - 摇杆改为圆形，放大到 220×220，放在模拟窗口右侧空白区域；
  - 模拟窗口放大到 500×312（可视面积约为原来的 2 倍）；
  - 窗口视野上限改为 100 格；
  - 摇杆方向与炮塔瞄准方向同步（修复角度顺序/单位问题，旋转方向不再反向）；
  - 保留摇杆拖动时不滚动页面、不打断摇杆的处理。
- **贴图关系 / 多图层**
  - 「贴图关系」为每个炮塔保留默认的底座与炮管贴图关系；
  - 新增「额外贴图」列表，可点「新建贴图」添加：
    - 目标可选：炮管、装饰贴图、液体显示贴图；
    - 每个额外贴图可选择 PNG 并设置目标；
    - 支持上移 / 下移调整图层顺序（越靠上越后绘制，覆盖在下层之上）；
    - 支持删除；
  - 额外贴图会按目标在模拟中实际绘制：炮管随朝向旋转，装饰贴图固定在底座，液体显示贴图按液量和液体颜色显示。

## 1.27.0 更新（摇杆方向 / 页面锁定 / 装饰贴图）

- **修复摇杆方向**
  - 摇杆方向与炮塔瞄准方向现在保持一致（向上推 = 向上瞄准，向右推 = 向右瞄准）。
  - 修复了弧度/角度单位混用导致的瞄准偏差。
- **摇杆操作不再带动界面**
  - 按住摇杆时临时禁用外层页面的纵向滚动；
  - 摇杆的按下 / 拖动 / 松开事件不再传给滚动容器；
  - 松手后恢复页面滚动，不会打断摇杆操作。
- **强化炮塔装饰贴图加载**
  - 修复了自定义炮塔在启动时误用模板绘制器的 `load()`、导致模板贴图区域被改写的问题；
  - 自定义炮塔初始化时先使用独立占位绘制器，模板的底座、炮管、部件贴图保持完整；
  - 「升华」等炮塔的装饰部件（-back / -front / -nozzle 等）现在能够正常加载并显示；
  - 没有有效贴图的部件会自动跳过，避免出现「oh no」错误贴图。
- **窗口放大**
  - 模拟窗口从 320×200 放大到 400×250；
  - 摇杆从 100×100 放大到 110×110；
  - 仍可在窗口右侧调整视野大小（上限为射程 × 1.2）。

## 1.26.0 更新（模拟并入贴图动画 + 摇杆操控）

- **模拟运行移到「贴图动画」页**
  - 删除了单独的「模拟运行」页签；
  - 现在打开「贴图动画」即可看到并操作模拟窗口；
  - 顶部「模拟」按钮也会直接打开贴图动画页；
  - 模拟窗口使用当前贴图草稿渲染，导入/调整的贴图可即时看到。
- **新增摇杆，模拟玩家操控**
  - 窗口右侧新增虚拟摇杆：
    - 拖动方向 = 炮塔瞄准方向；
    - 推离中心 = 开火；
    - 松手 = 待机；
  - 不再需要「开火 / 待机」开关；
  - 炮塔仍使用真实 `updateTile()` / `draw()`，因此旋转限制、后坐力、装填和连续喷射都按游戏内行为运行。
- **移除模拟中的敌方建筑**
  - 模拟世界不再生成/绘制敌方建筑目标；
  - 界面更简洁，射击方向完全由摇杆控制；
  - 炮塔子弹仍真实创建并绘制。
- **贴图兼容**
  - 炮塔模板中带有有效贴图的多部件会一并绘制；
  - 缺失/无效的模板部件会被跳过，避免出现「oh no」错误贴图；
  - 自定义导入的底座/炮管贴图继续覆盖模板外观。

## 1.25.0 更新（炮塔改用真实游戏运行）

- **炮塔模拟改用真实建筑逻辑**
  - 自定义炮塔不再使用简化的假开火模拟，而是和钻机等建筑一样，放进微型世界用真实游戏逻辑运行：
    - 真实 `updateTile()`：瞄准、旋转、预热、装填、开火、后坐力、热量/冷却；
    - 真实 `draw()`：底座、炮管、多层贴图、顶部/液体图层、炮口与发光；
    - 真实子弹/火焰由炮塔自身创建，并在窗口中更新和绘制。
  - 因此后坐力方向、幅度、旋转减速、连续喷射等效果与原版/游戏内运行一致。
  - 已实测：
    - 冰雹（原版 Hail）能真实瞄准、开火、产生子弹与后坐；
    - 升华（ContinuousLiquidTurret）能真实消耗臭氧液体、持续喷射、产生光束/火焰与后坐效果。
  - 炮塔所需的弹药、冷却液、效率与目标由模拟窗口提供：
    - 弹药/冷却液仍可在窗口外切换；
    - 开火/待机开关通过移除/恢复敌方目标实现；
    - 目标为右侧的敌方建筑；窗口大小上限仍为射程 × 1.2；
    - 光效开关继续有效。
  - 炮塔的弹药与冷却液会自动补充到预览所需最低量，避免演示中耗尽停止；这只是预览供给，不修改原版或自定义内容本身。

## 1.24.0 更新（微型太空地图 + 合并展示窗口）

- **微型地图设定（参考「空测试图」）**
  - 模拟世界使用 50×50 的太空地形（`Blocks.space`），并关闭默认生成：
    - 关闭波次、攻击模式、默认核心与单位生成；
    - 地图不依赖物品与核心，不需要采集或供给；
    - 进入模拟即直接开始运行，没有地图加载动画、核心降落动画或玩家入场面。
  - 「空测试图」已复制到 DSH 的 `saves/maps/空测试图.msav`，方便在游戏内直接选择。
  - 炮塔/建筑按比例放在微型世界中央。
  - 调整内容/重新进入模拟时重新创建微型世界，保证场景重置。
- **展示窗口与动画窗口合并**
  - 建筑与兵种的「模拟运行」窗口同时承担贴图、动画和状态展示；
  - 不再需要单独的动画预览窗口。
- **窗口大小调节**
  - 炮塔模拟窗口右侧新增「窗口大小」按钮，可调可视范围；
  - 可视范围上限为炮塔射程 × 1.2（单位为格）；
  - 调整范围时炮塔与目标同步缩放。
- **光效开关**
  - 展示窗口右侧新增「光效」开关；
  - 非炮塔建筑调用真实 `building.drawLight()` 并叠加发光效果；
  - 炮塔/兵种窗口提供发光与亮度变化。
- **太空地形与真实建筑绘制**
  - 非炮塔建筑的模拟窗口使用太空地板，不再使用石头地板；
  - 建筑仍使用真实 `updateTile()` 与 `draw()`，保留模板的多层贴图、旋转部件和动画。

## 1.23.0 更新（模拟窗口内运行真实建筑逻辑）

- **模拟窗口改为真实游戏内容渲染**
  - 非炮塔/非兵种建筑在页面内的「模拟运行」窗口中，使用一个独立的小型游戏世界运行：
    - 建筑使用自身真实的 `updateTile()` 与 `draw()`；
    - 钻机、工厂等带旋转/动画部件的建筑会按真实状态运行；
    - 模板的多层贴图、旋转部件、顶部贴图和动画由建筑自身的绘制流程处理，兼容“不止一个贴图”的建筑。
  - 窗口内背景为黑色，外部可切换钻机下方的矿物（全部原版/MOD 矿物）；切换后建筑的矿物识别、动画与产出状态会随之更新。
  - 预览中会定期清空钻机内部物品，避免钻机装满后停止演示。
- **炮塔/兵种模拟入口保留**
  - 炮塔仍使用窗口内的开火/待机模拟，可调整弹药、冷却液；
  - 兵种使用窗口内的开火模拟；
  - 编辑页页签及按钮名称统一为「模拟运行」。
- **贴图兼容**
  - 非炮塔内容在窗口中走真实的建筑绘制流程，因此模板底座、旋转部件、顶部等所有贴图都会显示；
  - 自定义炮塔继续使用独立贴图渲染器，读取模板底座、炮管、顶部、液体等贴图，并支持导入贴图覆盖。

## 1.22.0 更新（窗口内开火模拟 + 贴图修复）

- **移除整张地图模拟与敌方布置**
  - 删除了启动真实沙盒地图、调整敌方兵种/敌方建筑类型与位置的旧模拟流程。
  - 不再修改或放置原版与 MOD 内容；复制原版/MOD 炮塔只会生成新的自定义副本。
- **自定义页面内「开火模拟」窗口**
  - 建筑/兵种编辑页新增「开火模拟」页，内含黑色背景实时窗口。
  - 窗口内显示自定义炮塔 / 兵种的真实贴图并实时开火 / 待机；窗口外可调整：
    - 弹药种类（来自该炮塔的弹药列表）；
    - 冷却液体种类；
    - 开火 / 待机开关（只有两种选择，因此为开关）。
  - 开火按该炮塔/兵种的装填时间与所选弹药运行，冷却液会降低热量并略微提高射速；为便于观察，预览中的装填间隔最多 1.5 秒。
  - 窗口紧凑显示，弹药、冷却液、状态开关在窗口下方直接可见，无需展开或滚动。
- **炮塔贴图修复**
  - 自定义炮塔改用独立的贴图渲染器（`WorkshopTurretRenderer`），不再共享或替换模板的 `DrawTurret`，也不会改动原版和其他 MOD 的炮塔。
  - 未导入自定义贴图时，默认使用模板 / 原版底座与炮管贴图；模板缺少贴图时使用通用底座或图标兜底，避免出现「oh no」错误贴图或只剩阴影。
  - 自定义炮塔仍支持导入底座、炮管帧序列、偏移、缩放、动画速度和开火同步。

## 1.21.0 更新（分类换行排布 + 真实游戏模拟环境）

- **分类与子项排布**
  - 建筑分类（炮塔/钻机/传送带/液体管道/电力/防御/工厂/兵种建筑/其他）、其他自定义分类和编辑器子页签全部改为 2~4 列向下换行排布，并根据窗口宽度自动切换列数。
  - 移除了这些分类条与子页签的横向滑动（ScrollPane），不再需要左右拖动。
  - 自定义内容列表与原版内容浏览器也按宽度以 2~4 列小图标 + 名称排列。
- **删除预设动画预览**
  - 移除了原来的待机 / 进入预热 / 正常开火 / 热量不足开火 / 停火冷却预设预览。
  - 动画是否正常改为在真实游戏模拟环境中检验。
- **真实游戏模拟环境**
  - 在自定义建筑 / 兵种的编辑页点击「模拟」（或「进入模拟环境测试」）会保存当前内容并启动一个真实运行的沙盒地图。
  - 测试对象会被实际放置到世界中运行（建筑真实工作，兵种真实存在并受游戏逻辑控制）。
  - 游戏内浮动「模拟环境」面板可调整：
    - 敌方兵种类型、数量、X/Y 位置，生成/刷新或清除敌军；
    - 敌方建筑类型、X/Y 位置、朝向，放置/刷新或清除敌方建筑。
  - 坐标以测试对象中心为原点（格）。可关闭面板继续操作游戏；提供「回到测试对象」按钮重新对准镜头。
  - 贴图、动画、炮塔开火、单位行为等均在该模拟世界中直接检验。
- **保存后可运行**
  - 自定义内容在模拟前自动保存；之后无论重新进入模拟还是重启游戏，都会在 `ClientLoadEvent` 阶段完成初始化（包括消费、贴图与覆盖属性），可在游戏内正常放置、运行和看见。

## 1.20.0 更新（内容工坊交互调整 + 动画预览）

- **原版内容独立入口**
  - 建筑 / 兵种 / 其他自定义左侧列表现在只显示在工坊中创建的自定义内容，不再直接编辑原版或其他 MOD 的内容。
  - 列表顶部与「新建」同级的「原版内容」按钮打开原版与 MOD 内容浏览器（小图标 + 名称网格）。点击任意内容会**复制并新建**一个自定义条目，后续所有修改只作用于新条目；原版与其他 MOD 内容保持不变。
  - 老版本留下的、指向原版内容的覆盖修改会被忽略，不再影响原版内容。
- **输入方式调整**
  - 所有数值调节滑条改为输入栏，可直接输入数值；布尔与只有两种选择的属性改为开关。
  - 属性不再折叠，打开对应页即可看到全部输入项和当前值。
  - 建造成本与兵种工厂生产材料改为「物品小图标 + 名称 + 数量输入栏」的逐项排列，可逐项删除或从物资列表（小图标 + 名称）添加。
- **动画预览与贴图关系**
  - 炮塔外观页新增动画预览，可选择查看：待机、进入预热、正常开火、热量不足开火、停火冷却。
  - 预览使用当前草稿贴图；未导入贴图时默认使用模板 / 原版贴图。
  - 列出底座贴图、炮管贴图、帧序列缩略图与来源，并说明「底座固定、炮管随朝向旋转、帧按动画速度切换、开火同步由预热进度选帧」的关系。
- **选择器统一为小图标 + 名称**
  - 建筑 / 兵种 / 状态 / 效果 / 音效 / 物资 / 液体等选择列表均带小图标；枚举选择也改为图标 + 名称列表（两项枚举为开关）。
- **新建默认内容**
  - 建筑分类的「新建」会直接创建对应类型的空白内容（炮塔、钻机、传送带、液体管道、电力、防御、工厂、兵种建筑、其他），兵种与其他类型的「新建」也会创建默认空白条目，再按需修改。

## 1.19.0 更新（内容工坊：自定义建筑 / 兵种 / 其他自定义）

- **入口**：地图列表底部（「星球自定义」同一级）新增「自定义建筑」「自定义兵种」「其他自定义」三个按钮，与「星球自定义」并排；窄屏自动排成 2×2。
- **自定义建筑**（原版与已安装 MOD 的全部可读建筑）
  - 分类：炮塔、钻机、传送带、液体管道、电力、防御、工厂、兵种建筑、其他。
  - 列表按 `BlockGroup` / `Category` / 类继承关系自动归类，因此其他 MOD 新增的建筑也会自动进入对应分类。
  - 选中任意建筑即可编辑：显示名、描述、生命、护甲、尺寸、建造时间、建造成本、常用开关，以及该分类的常用数值；「全部属性」页会列出该建筑及其父类的全部可编辑 public 字段（包括 MOD 新增字段）。
  - **炮塔**：新增「空白炮塔（默认属性）」（生命 800、2×2、铜 30、基础弹道、射程 160），也可从任意现有炮塔复制一个自定义炮塔后再改；可调射程、装填、弹药容量、齐射数量/间隔、散布、旋转、后坐、冷却、对空/对地/对建筑、热量等。
  - **弹药 / 子弹**：可添加/移除弹药（物品或液体），点击「编辑子弹」可调伤害、溅射伤害/半径、状态效果/时长/概率、分裂子弹数量/角度/速度/寿命、穿透、碰撞、命中/消失/拖尾特效、音效等全部子弹字段。编辑现有炮塔的弹药时自动复制子弹，不会影响其他炮塔或原版内容。
  - **兵种建筑**：兵种工厂的 `plans` 可直接增删、更换兵种、调生产时间和材料，自定义兵种可以加入生产计划。
  - **贴图动画（炮塔）**：可导入底座 PNG 和炮管 PNG（支持横向/网格帧），调节底座/炮管偏移、整体缩放、帧数、列数、动画速度（帧/秒）、循环播放、开火同步动画，并可立即应用。非炮塔建筑使用导入图片的第一帧作为纹理/图标。
- **自定义兵种**（原版与 MOD 兵种）
  - 列表与编辑器：生命、护甲、移动速度、碰撞尺寸、阻力、加速度、攻击范围、物品容量、采矿/建造速度、载荷容量、飞行/低空、对空/对地/对建筑、单位上限等；「武器」页可分别编辑每个武器的装填、位置、散布、旋转/镜像和子弹；「全部属性」页覆盖其余 public 字段。
  - 可用任意现有兵种复制新兵种；新兵种会在列表中带 ★ 标记并可直接加入兵种工厂生产计划。
- **其他自定义**
  - 状态（施加效果、持续/间隔伤害、各项倍率、缴械、永久等）、天气（持续时间、状态、音量、不透明度等）、物资（颜色、爆炸性、可燃性、放射性、电荷、硬度、成本等）、液体（颜色、气体、温度、热容、粘度、冷却液等）均可编辑原版与 MOD 内容，也可从现有内容复制新条目。
  - 「游戏机制」页可实时调整当前对局的规则：无限资源、波次/进攻/迷雾/光照、蓝图、核心焚烧、反应堆爆炸、单位上限、单位/建筑/建造倍率、波次间隔等。
- **保存与兼容**
  - 编辑立即作用于当前游戏对象；点「保存」或关闭页面时写入模组配置目录 `dsh-planet/workshop.json`，导入的贴图保存在 `dsh-planet/workshop-textures/`。
  - 启动时在 `loadContent` 阶段重建自定义内容并应用修改，使 `init()` 依赖的属性（射程、消耗等）也正确；若模板来自加载顺序在本模组之后的 MOD，会延迟到所有 MOD 内容加载完成后重建，不依赖固定 MOD 顺序。
  - 自定义建筑/兵种沿用模板贴图作为默认外观，再应用自定义贴图；删除自定义内容后会在当前会话中隐藏，重启后彻底移除。
  - 新增内容若模板来自其他 MOD，卸载该 MOD 后对应条目无法复制（启动时会回退为通用内容并记录日志）。

## 1.18.0 更新（导出 MOD 文件夹时可选择保存位置）

- 点击「导出星球 → MOD 文件夹」后会先选择导出位置：
  - **保存到应用目录**：仍是 `saves/exports/<id>-mod/`。
  - **桌面端**：新增「选择其他文件夹…」，打开游戏内置的文件夹浏览器（可浏览子文件夹、上一级、直接输入路径），选一个可见目录，并在其中创建 `<id>-mod` 文件夹；导出的 `mod.hjson / content / maps / textures / README.md` 直接可编辑，不再只能待在应用数据目录。
  - **Android**：新增「选择保存位置（ZIP）…」，通过 Mindustry 已有的系统文件选择器选保存位置，把完整 MOD 文件夹打包成一个 ZIP 写入。没有 root、看不到 `Android/data` 的设备也能直接在文件管理器里拿到并解压，解压后就是完整文件夹。
- 桌面端的文件夹浏览器直接用 Mindustry/Arc 的 UI 实现；桌面精简 JRE 只带 `java.base`（没有 Swing/AWT），所以不使用 `JFileChooser`，Android 也不会碰到桌面代码。
- 单文件 `.json` 导出原本就走系统文件选择器，保持不变。
- 导出文件夹里的 README 现在会说明「导出位置：导出时选择；默认 `saves/exports/<id>-mod*/`」，不再硬编码应用目录。
- 新增 `PlanetModExport.exportTo(data, parent)`（写入指定父目录）和 `PlanetModExport.zipFolder(folder, target)`（打包 ZIP，根目录保留 `<id>-mod/`）。

## 1.17.0 更新（星球建筑规模渲染全天可见 + 发射限制）

- **「队伍建筑规模发光（夜晚）」改名为「星球建筑规模渲染」**
  - 队伍色光斑不再只在夜半球出现：白天也会按队伍建筑/单位规模渲染，夜半球更亮（约 55% → 100% 混合）。
  - 自定义星球网格改用专门的星球光照 shader，光斑直接混合在绘制地表之上，不会被自定义纹理遮住；队伍/敌方颜色、`SectorInfo.lightCoverage` 规模和原版噪声分布保持不变。
  - 开关仍保存在 `teamGlow`，默认开启；DSH 单文件导出/导入保留。
- **新增「发射限制」开关**（星球设置 → 星球特性；默认关闭）
  - 开启后，对**非主线科技树区块**应用原版塞普罗的发射规则：
    - 发射源区块必须已占领（`hasBase`），并且最佳核心/当前核心达到**次代或终代**（`core-foundation` / `core-nucleus`，尺寸 ≥ 4），否则不能直接发射到该区块。
    - 普通发射只能前往**相邻**于已占领基地的非主线区块（原版 `allowLanding` / `allowNumberedLaunch` 逻辑）。
    - 使用**行星际加速器**发射（`planetLaunch` 模式）可绕过核心与相邻限制。
  - 本模组的绑定区块都没有科技树节点（`SectorPreset.techNode == null`），按定义属于非主线区块，因此开启后它们都会受限制；已经占领/当前正在游玩的区块仍可正常选择。
  - 未绑定的空白数字区块仍然不开放（`allowLaunchToNumbered = false`），需要在 DSH 中绑定地图后才有可发射区块。
  - 开关保存在 `launchRestrictions`，默认关闭；DSH 单文件导出/导入保留。
- **导出兼容**：文件夹导出的原版 JSON 仍可加载；其 README 会记录两个开关的当前状态，并说明原版 JSON 网格/SectorPreset 无法表达这些 DSH 规则，需用 DSH 单文件保留。

## 1.16.0 更新（队伍建筑规模夜晚发光）

- **原版风格的夜间队伍灯光**
  - 星球网格支持原版 `emissive` 发光通道：夜晚（背光面）按区块显示队伍色灯光。
  - 玩家基地的亮度由区块 `SectorInfo.lightCoverage` 决定（原版对发光建筑/单位规模的统计），敌方基地按敌方队伍颜色与原版难度偏移生成红光；颜色取自本星球的「我方队伍 / 敌方队伍」设置。
  - 与 `SerpuloPlanetGenerator` 相同，使用 `Simplex` 噪声在基地周围生成城市场景式散点灯光。
- **刷新时机与原版一致**
  - 覆盖 `onSectorCaptured`、`onSectorLost`、`beforeSaveWrite`，区块占领/失守/保存时异步重载星球网格，灯光随基地状态刷新。
  - 复制星球（`CopiedPlanetGenerator`）也使用本星球的队伍灯光设置，不再套用原版硬编码的 Sharded/Crux 发光。
- **星球设置开关**
  - 「星球设置 → 队伍」新增「队伍建筑规模发光（夜晚）」开关，关闭后星球不再生成夜间队伍灯光；切换后立即重载网格生效。
  - DSH 单文件导出/导入会保留该开关。
- **导出兼容**
  - 单文件 DSH 导出包含 `teamGlow` 开关与队伍设置，导入后保持。
  - 文件夹导出的原版 JSON 仍可正常加载；原版 `NoiseMesh` 没有 emissive 通道，因此该发光只在 DSH 模组中生效（目录 README 会注明当前开关状态和限制）。要完整保留夜间发光请使用 DSH 单文件导出。

## 1.15.0 更新（双模式导出：DSH 单文件 / JSON 模组文件夹）

- **导出星球现在有两种模式**（点击「导出星球」后选择）：
  1. **DSH 单文件（.json）**：和之前一样，一个文件包含星球设置、科技、区块、DSH 区块规则、地图（Base64）和地表；用「导入星球」即可完整还原到本模组。
  2. **MOD 文件夹（JSON + maps + 纹理）**：输出到 `saves/exports/<星球id>-mod/`（重复导出自动加 `-2` 等后缀），是一个可以直接被 Mindustry 作为 JSON 内容模组加载的文件夹。
- **MOD 文件夹结构**：
  - `mod.hjson`：最小模组清单（不需要 Java）。
  - `content/planets/planet.json`：Mindustry 原版星球内容 JSON（名称、半径、轨道、核心、队伍、颜色、大气、`mesh`、`cloudMesh`）。
  - `content/sectors/<slug>-s<编号>.json`：每个绑定区块一个原版 SectorPreset JSON（`planet`、`sector`、`fileName`、`difficulty`、`captureWave`、`rules` 等）。
  - `maps/<slug>-s<编号>.msav`：对应区块地图，与 `fileName` 一致。
  - `textures/surface.png`：绘制地表（等距圆柱投影，第 0 行 = 北纬），方便二次编辑或在自己的自定义网格里使用。
  - `README.md`：上述结构的说明与编辑提示。
- **可直接加载**：整个文件夹（或打包成 zip）放进 `saves/mods/` 后即可被游戏识别为 JSON 模组；星球、区块、地图绑定与区块规则会按导出时的设置生成。已在 1.15.0 实测：星球/3 个区块/地图绑定与规则（生存、进攻、敌方核心填满、无限资源、难度）全部正确加载。
- **导出内容映射**：
  - 模式 → 区块 `rules.waves/waveTimer/waveSending/attackMode/infiniteResources` 与 `captureWave`（进攻=0）。
  - 难度 → `difficulty`（0 自动 / 1 低度 / 3 中度 / 6 高度 / 9 极高 / 10 毁灭 / 13 不合理）。
  - 敌方核心填满 → `rules.teams.<敌方队伍id>.fillItems`；队伍 → 数字队伍 id。
  - 星球颜色/大气/云层 → 原版 JSON 字段；`mesh` 用原版 `NoiseMesh` 近似，`cloudMesh` 用两层 `HexSkyMesh`。
- **限制**：DSH 自定义网格（绘制贴图表面）、星环、专属科技树、DSH 的科技选择/完整数据目录仍只在「DSH 单文件」中保留；文件夹导出面向原版 JSON 模组，使用原版 `NoiseMesh`，并提供 `textures/surface.png` 供进一步自定义。
- 同时把 `ForgePlanetGenerator` 的 Base64 也换成了 `Base64Coder`，旧 Android 设备上的地表读写也兼容 API 21。

## 1.14.1 更新（调色盘颜色条绘制修正）

- 修正 `ValueBar` 的绘制基准：`Fill.rect` 是以**中心点**为基准的，之前按左下角传入，导致饱和度/亮度条整体向左、向下偏移半个宽高，看起来「长出左边」并盖住了「饱和 / 亮度」标签。
- 修正后颜色条严格落在调色盘面板内，`饱和`、`亮度` 标签恢复显示，滑块位置与百分比对应正确。
- 同步修正了色盘预览色块与星球视图深空背景的中心基准绘制。
- 已实测 2560×1369 浮动调色盘：颜色条、标签、六位颜色码均在面板内。

## 1.14.0 更新（调色盘布局与浮动优化）

- **颜色条不再超出界面**
  - 饱和度/亮度条宽度改为按面板比例收窄，右侧百分比列加宽，顶部预览条改为整行显示。
  - 小屏弹窗宽度从 `屏幕宽 - 24` 收紧到 `屏幕宽 - 48`，并给滚动区域留出左右边距，避免颜色条/百分比被裁切。
- **颜色码位置与外观**
  - 颜色码移到圆形色盘右侧，输入框只放 `RRGGBB`，`#` 作为输入框前的固定装饰，不可编辑。
  - 输入框宽度保证 6 位颜色码完整显示，不再被截断；输入合法值后色盘、预览、滑条即时联动。
- **点击其他 UI 不再关闭调色盘**
  - 调色盘改为挂在星球自定义窗口内部的浮层（不再挂到原始舞台），点击画布、滑条、工具按钮等不会让它“消失”或被主窗口盖住。
  - 小屏调色盘弹窗仍不会因点击外部关闭，并且可拖动标题移动。
- **地表绘制页的调色盘自动避让**
  - 宽屏下优先停在工具面板下方空白区，或画布上下空带；没有空白才回退到独立弹窗，不再直接盖住画布。

## 1.13.0 更新（调色盘颜色码输入 · 发布文件名英文化）

- **调色盘内的颜色码输入**
  - 每个调色盘预览右侧原来的静态颜色码改为**可编辑输入框**（`#RRGGBB`，可省略 `#`，也接受 8 位含透明度）。
  - 输入合法颜色码后，色盘、预览、饱和度/亮度滑条立即联动；从色盘拖动时输入框同步更新。
  - 画笔/油漆桶/生成颜色、图标/星环/云层/大气颜色等所有调色入口共用同一套行为。
- **去掉外置的颜色码输入**
  - 星球设置里的「图标颜色」「星环颜色」不再显示 RRGGBB 文本框，只保留色块 + 编辑按钮（与地表绘制的颜色行一致）。
  - 所有颜色统一从调色盘修改；保存时仍会校验颜色值。
- **发布文件名英文化**
  - 发布包改为 `CustomWorkshop-1.13.0.zip`、`CustomWorkshop-1.13.0-source.zip`。
  - 模组内部 id 仍是 `dsh-planet`，旧存档、`planets.json` 与已创建的星球/区块数据不受影响。
- 新增 `调色盘颜色码输入预览.png`、`星球设置色块预览.png`。

## 1.12.0 更新（第一板块完成 · 新封面 · 兼容整理）

- **新封面**
  - 用星球渲染图重制了模组封面：底部「自定义工坊 / CUSTOM WORKSHOP」双语标题，512×512 作为游戏内模组图标，1600×1600 作为展示封面。
  - 封面源图与生成脚本放在 `assets/`、`tools/`，可随时重新生成。
- **Android 兼容**
  - 星球导出/导入的 Base64 从 `java.util.Base64` 换成 Arc 自带的 `Base64Coder`，兼容 Android 7（API 21）及以下的旧设备；导出的 JSON 格式不变。
- **整理**
  - `mod.hjson` 的版本与简介更新，补全区块规则、导出/导入、地表绘制等能力说明。
  - 源码包加入封面素材与生成脚本，发布包保持精简（`mod.hjson`、`icon.png`、`classes.dex`、`scripts/`）。
  - 兼容基线保持 `minGameVersion: 160`、`legacyCompatible: true`，仍不依赖其他模组内容，科技/核心/队伍/地图在导入时继续按原版优先回退。

## 1.11.4 更新（进攻模式与绑定检查）

- **进攻模式 = 原版敌方基地**
  - 选择「进攻」后，该区块会写入 `captureWave = 0`，游戏内区块列表/信息里按原版显示「[scarlet]敌方基地」，和原版进攻区块一致。
  - 规则同时启用 `attackMode` 并暂停防守波次。
- **进攻模式需要敌方核心**
  - 打开「区块规则设置」时会检查当前区块绑定地图内的核心队伍。
  - 若地图里没有敌方队伍的核心，「进攻」按钮会变灰、不可点击，并提示「当前区块没有敌方队伍的核心，进攻模式不可用」。
  - 已选中的进攻规则在检测不到敌方核心时会自动回退为生存，保存也只会写入生存。
- **绑定区块前的核心检查**
  - 绑定地图（地图选择器或地图编辑器）前，会检查地图内所有核心的队伍。
  - 若存在当前星球玩家队伍的核心：正常绑定。
  - 若没有玩家队伍的核心：弹出确认框，列出「地图内核心队伍」「星球队伍：我方/敌方」，由玩家决定「仍然绑定」或「取消」。
  - 若地图里没有任何核心：同样弹出确认框，提示进入区块将没有可用核心。
  - 若当前区块规则是进攻、但地图没有敌方核心：提示进攻不可用、将回退为生存，再确认是否绑定。
- **导出 / 导入**
  - 规则结构不变，`sectorRules` 中的进攻模式在导入后仍会按新规则校验：地图没有敌方核心时自动回退为生存。

## 1.11.3 更新（区块规则设置）

- **入口**
  - 星图页右侧「地图操作」新增「区块规则设置」按钮，作用于当前选中的区块。
  - 「敌方核心填满」「无限资源」已从星球设置页移到这里，改为**按区块单独设置**。
- **模式**
  - **生存**：正常波次，防守并发展；敌方核心填满/无限资源按本区块开关生效。
  - **沙盒**：无限资源并暂停波次（沙滩/测试用）。
  - **进攻**：暂停防守波次，开启原版 attackMode，以主动摧毁敌方核心为目标。
- **难度展示**
  - 可选：自动 / 低度 / 中度 / 高度 / 极高 / 毁灭 / 不合理。
  - 写入区块地图的 `SectorPreset.difficulty`，游戏内星球区块列表的「威胁」会显示对应等级（毁灭/不合理与原版一致）。
  - 「自动」沿用原版逻辑（按区块大小与敌基地数量计算威胁）。
- **保存与生效**
  - 点「保存」写入 `planets.json` 的 `sectorRules`，并立即重建该区块的规则/难度。
  - 规则对未绑定地图的区块也会保存，绑定地图后自动应用。
  - 队伍仍然是星球级设置；区块规则只影响当前区块。
  - 规则在进入区块时生效；已经在该区块里时，需要重新进入区块或重载。
- **导出 / 导入**
  - 星球导出文件已包含每个区块的 `sectorRules`（模式、难度、核心填满、无限资源）。
  - 旧版本导出的文件没有 `sectorRules` 时会自动用星球级的「敌方核心填满 / 无限资源」作为每个区块的默认值，保持原有行为。
  - 导入时会校验模式（0~2）与难度（0~6）范围。

## 1.11.2 更新（星球导出 / 导入）

- **导出星球**
  - 星图页右侧「星球配置」里新增「导出星球」，与「科技选择 / 星球设置」同一层。
  - 导出文件包含该星球的**全部自定义内容**：星球设置（名称、大小、轨道、颜色、山峰、大气、星环、核心、队伍、规则）、专属科技选择、全部区块绑定，以及**每个区块绑定的地图文件本身**；绘制的地表 / 云层纹理（surface）也在其中。
  - 文件是单个 `.json`（文件名形如 `星球名-dshplanet.json`），保存位置由系统文件选择器决定；手机使用系统「保存到文件」。
- **导入星球**
  - 同一个「星球配置」区域新增「导入星球」，选择 `.json` 星球文件即可。
  - 导入会创建一个**新的星球**（内部 id 与名称自动去重，名称重复时追加 `(2)`），不会覆盖现有星球。
  - 文件里的地图会被复制到 `saves/maps/` 并重新绑定到对应区块；缺少地图数据的区块保留为未绑定。
  - 只有点「导出」才读取、点「导入」才写入，不会修改原有星球。
- **原版优先兼容**
  - 导入时按当前已安装内容过滤科技：未安装模组的建筑/兵种会被忽略；全部科技都不可用时回退到原版科技树，并给出提示。
  - 降落核心、队伍、母星、半径、轨道、大气/星环参数都会做范围校验并回退到原版默认值。
  - 地图仍是标准 `.msav`，绑定走原版地图系统，因此其他按原版运行的模组可以正常读取这些区块。
  - 复制星球名称末尾的 `*` 会在导入时去掉，导入后的星球可以正常改名。

## 1.11.1 更新（界面与星球外观）

### 界面重构

- **统一的页面标题栏**
  - 每个子页面顶部都有「强调色竖条 + 标题 + 副标题 + 右侧操作按钮」。
  - 星图、星球设置、地表绘制、星球列表、添加/复制星球、科技选择全部使用同一套标题栏。
  - 分隔线、卡片、提示文字统一为深色风格，不再出现内容全挤在屏幕中间的小表单。

- **卡片式分区**
  - 星球设置拆成左右两列卡片：身份 / 降落核心 / 队伍与规则、色彩 / 山峰 / 大气层 / 星环。
  - 宽屏双列、窄屏自动上下堆叠；内容全部可滚动。
  - 山峰、大气层、星环半径与透明度由文本框改为**滑条**，右侧实时显示数值。

- **星图页**
  - 左侧是完整星球视图，右侧是区块信息卡片（状态、地图、操作按钮分组）。
  - 所有按钮统一高度与间距，「打开地图 / 解除绑定」等次要操作并排显示。
  - 竖屏时星球在上、信息卡片在下，不再挤压底部按钮。

- **地表绘制页**
  - 宽屏为「左侧画布 + 右侧工具栏」，画布最大 1500px，比例固定 2:1。
  - 手机/窄屏改为上下排列，工具区可滚动。
  - 工具、画笔颜色、生成颜色、云层颜色分组到独立卡片，按钮不再互相叠压。
  - 「地表 / 云层」切换按钮在标题栏中，云层页只显示云层设置。

### 旋转 / 软键盘 / 横屏手机修正

- **旋转、软键盘、小键盘不再重置界面**
  - 只在窗口**宽度变化**或横竖屏切换时重建布局；单纯高度变化（软键盘、游戏小键盘、状态栏、文件选择器返回）不再重建。
  - 因此输入框内容、正在导入的图片、正在绘制的地表都不会因为键盘弹出而丢失。
- **绘制中的地表会保留**
  - 旋转屏幕或重排布局时，未保存的画布像素、工具（画笔/橡皮/油漆桶）、笔刷半径、颜色、边缘不透明度会保留并在新布局里恢复。
  - 只有点「保存」才写入配置；「返回」会丢弃本次修改。
- **调色盘打开时推迟重建**
  - 打开调色盘（或 PC 浮动调色盘）期间如果窗口尺寸变化，会等调色盘关闭后再重排，避免颜色选择被重置。
  - 导入图片、自动生成改为操作当前画布，即使中途发生重排也不会写到已销毁的旧画布上。
- **横屏手机也能进入横屏布局**
  - 横屏判断不再依赖绝对高度（部分手机因缩放报告的高度较小），改为按窗口宽高比 + 合理最小值判断。
  - 地表绘制在横屏手机上会固定为「左侧画布 + 右侧工具栏」，工具栏独立滚动，不会再出现工具栏掉到屏幕外的情况。
  - 星球设置的双列布局也按同样的横屏规则切换。
- **调色盘滑动条加大**
  - 饱和度、亮度横条高度提升到 34~52px，短屏幕下也保持可点按的高度。
  - 调色盘高度按窗口自适应，短横屏下取消/确认按钮仍在可见区域。

### 全屏幕 / 安卓适配

- **标题栏自适应**
  - 窗口宽度不足时，页面操作按钮自动换到标题下方第二行。
  - 极窄窗口（< 520）操作区改为横向滚动，标题和按钮都不会被挤出屏幕。
  - 副标题过长时自动截断，避免把右侧按钮顶出窗口。

- **星图页**
  - 横屏：左侧星球 / 数字视图，右侧区块卡片；窗口较窄时区块卡片自动收窄。
  - 竖屏：上下堆叠，区块卡片可滚动；竖屏自动使用数字视图，避免星球和卡片互相挤压。
  - 数字视图的列数按窗口宽度自适应（4~16 列），小屏幕不再横向裁切区块编号。

- **星球设置**
  - 宽屏双列卡片、窄屏单列；窄屏时核心图标每行自动减少。
  - 滑条数值标签增加右侧留白，滚动条不再遮挡数值。

- **地表绘制**
  - 宽屏：左画布 + 右工具栏；窄屏：画布在上、工具栏在下。
  - 画布尺寸同时受窗口宽、高限制，工具栏单独滚动，竖屏画布不会占满整屏。
  - 工具、颜色、生成/导入分组在窄屏下自动铺满整行。

- **列表 / 添加 / 复制 / 科技**
  - 统一使用标题栏并跟随窗口宽度；窄屏按钮改用短标签并自动换行。
  - 科技选择的快速科技按钮在窄屏下改为横向滚动。

- **调色盘**
  - 小窗口下宽度/高度随窗口收缩（最小宽度 270），内容超出时可滚动；手机竖屏不再超出屏幕。

- **安全区与窗口变化**
  - 读取安卓刘海/挖孔安全区并应用到左右、底部边距；横屏时内容不会被挖孔遮挡，标题自动避开状态栏。
  - 窗口宽或高变化都会防抖重建布局；输入框聚焦时跳过重建，避免软键盘弹出时清空输入。

### 星球外观

- **绘制结果直接映射到星球**
  - 绘制或导入的等距柱状图会作为星球表面颜色来源，星球上看到的就是你画的内容。
  - 没有绘制过地表时仍是一颗纯白星球。

- **更高的绘制精度**
  - 新建/打开地表编辑器时使用 512×256 贴图；旧的 256×128 图会自动平滑放大，保存后升级为 512×256。

- **更干净的光照**
  - 关闭自定义星球的 bloom，不再被背景星云染成紫色、也不再过曝发白。
  - 大气层仍然跟随原版 `uiAlpha` 与云层同步淡入淡出。

- **云层修正**
  - 保存/应用星球配置时会重建云网格，云层颜色修改立即生效。
  - 云层外壳会按山峰高度自动抬高，不再插进地表形成「粘在星球上的云」。
  - 编辑器里的云层颜色即时预览与保存走同一套构建函数，预览与游戏内一致。

- **星环优化**
  - 星环改为多个同心环带，带内、外缘透明度渐变，比原来的单色圆盘更像行星环。

- **编辑器星球预览**
  - 星图页左侧的星球预览现在直接用绘制图做球面采样，并带固定方向的光照；绘制后能立即在预览里看到效果。

## 1.11.0 及更早功能

### 1.11.0 第二阶段：颜色调色盘

- 每个颜色输入框右侧有颜色按钮，点击打开调色盘；已移除点状颜色预设。
- PC 宽屏优先显示在设置页旁空白处的浮动卡片；手机/窄屏使用大独立弹窗，带 2px 白色描边。
- 联动布局：颜色预览与 RRGGBB → 饱和度横条 → 色轮 → 亮度横条，任意一处修改其余同步。
- 「确认」写入 6 位 `RRGGBB`；「取消」/ESC/系统返回只关闭调色盘。

### 1.11.0 第二阶段：星球表面绘制

- 星球设置页「返回 / 保存」同一行有「地表绘制」入口。
- 直接在星球等距柱状展开图上绘制：画笔、橡皮、油漆桶、笔刷半径、笔刷边缘不透明度。
- 画笔与桶颜色独立；「自动生成」用两种生成色混合噪声重绘整张图（需二次确认）；「导入图片」铺满整张表面。
- 云层：内云层、外云层、大气层颜色、云层浓度；使用原版云层渲染。
- 修改云层颜色只做内存预览，点「保存」才写入星球配置。

### 1.10.37 及更早功能

- **自定义星球**：在赛普罗/埃里克尔的星系中加入可编辑星球，默认 272 区块。
- **星球设置**：名称、大气颜色、图标颜色、山峰高度/密度、大气层内外半径、星环开关/内外半径/颜色、降落核心。
- **队伍与规则**：我方/敌方队伍可选，默认黄队/红队；敌方核心填满、无限资源同步到本星球所有区块。
- **独立科技树**：每颗自定义星球在科技选择中拥有独立根节点；可按原版科技节点关系生成；需要正常研究；提供一键解锁与重置。
- **物品源 / 液体源兼容**：自定义星球下临时解锁全部物品与液体，切换回原版星球时恢复。
- **复制星球**：复制地形、大小、区块绑定、地图、科技、降落核心和规则默认值；名称固定为「原名*」。
- **区块显示**：星球视图 / 数字视图切换；窗口自适应、列表/设置/科技区域可滚动。
- **地图与存档**：本地地图修改后进入区块自动重读；星球预览与游戏内上下方向一致。

## 安装

把 `CustomWorkshop-1.18.0.zip` 放入：

```text
%APPDATA%\Mindustry\mods\
```

便携版/Steam 数据目录放到对应 `saves/mods/`。重启游戏。

## 使用

1. 主菜单 → 地图编辑器 → 地图列表。
2. 点击底部「星球自定义」。
3. 切换「星球视图 / 数字视图」，点击区块绑定地图。
4. 右上角「星球列表」可切换、复制、创建、删除星球。
5. 右侧「科技选择」配置该星球的科技；「星球设置」修改名称/颜色/山峰/星环；「地表绘制」绘制表面与云层。
6. 「地图操作 → 区块规则设置」为当前区块设置生存/沙盒/进攻、难度、敌方核心填满、无限资源。
6. 在「星球设置」中点击颜色输入框右侧的小颜色按钮，打开调色盘，调整后点「确认」写回。
7. 进入该星球后，研究界面的科技树选择中会出现它的专属科技树。

地图要求：正方形，且包含默认队伍的核心。

## 数据位置

- 星球/科技/区块绑定：`saves/mods/dsh-planet/planets.json`（导入的星球地图在 `saves/maps/`）
- 区块地图：`saves/maps/`
- 区块存档：`saves/saves/sector-<星球内部名>-<id>.msav`

## 构建

需要 JDK 17+ 与 Mindustry 160.8 的 `desktop.jar`：

```powershell
javac --release 17 -encoding UTF-8 -cp desktop.jar -d build/classes (Get-ChildItem src -Recurse -Filter *.java).FullName
Copy-Item mod.hjson build/classes/mod.hjson
Copy-Item icon.png build/classes/icon.png
jar --create --file build/CustomWorkshop-1.18.0.zip -C build/classes .
```

必须使用 `jar` 等能写入 `/` 路径的压缩工具。

## 已知限制

- 星球网格只能取 12 / 32 / 92 / 272 / 812 格，无法直接得到恰好 300。
- 绘制图是等距柱状贴图，两极附近会被压缩；这是球面贴图的固有限制。
- 复制星球的表面配色与地形高度是近似复制。
- 已创建的星球不能原地修改区块数。
- 科技改动后如建造菜单未刷新，重新进入区块或重启游戏。
- 调色盘只写入 6 位 RRGGBB；原有 8 位颜色值在调节时会按 RGB 处理。

## 安卓与多人

- **电脑 / Steam**：Java 完整版，全部功能。
- **安卓**：包内含 `classes.dex`，安卓可执行时优先使用；不执行 Dex 时使用 `scripts/main.js` 的触控核心版：
  - 创建星球
  - 选择核心、队伍、敌方核心填满、无限资源
  - 绑定地图到区块
  - 保存并打开星球
- `mod.hjson` 已设置 `hidden: true` 与 `legacyCompatible: true`，用于多人联机时避免模组校验拒绝。
- 安卓核心版暂不含：专属科技树、绘制图/云层/星环编辑。这些仍由电脑 Java 版编辑。

## 安卓测试清单

> 当前制作环境未安装 `adb`、Android SDK / 模拟器，也没有已连接设备，因此真机 / 模拟器运行测试尚未执行；下面是拿到 `CustomWorkshop-1.38.3.zip` 后可直接照做的测试步骤。

1. **安装**：把 release 里的 `CustomWorkshop-1.38.3.zip` 放入安卓 Mindustry 的 mods 目录，或在游戏「模组 → 导入模组」里选择该 zip；重启游戏后确认「自定义工坊 / dsh-planet」出现在模组列表。
2. **启动日志**：确认没有 `Exception` / `FATAL`；如果能看游戏日志，搜索 `dsh-planet-js`：
   - 正常 Java 初始化应看到 `[dsh-planet-js] Java side loaded by normal mod loader; skipping in-memory dex`（不再重复加载内存 DEX），并且 `[dsh-planet] language` 只出现一次；
   - `map-list workshop buttons installed` 在 1.38.6 中只应于**首次打开地图列表**时出现（旋转/再次显示地图列表后重建时可能再出现，属正常）；
   - 若走内存 DEX 回退，应看到 `[dsh-planet-js] Java side initialized from classes.dex`。
3. **自定义建筑类别页**：
   - 地图列表底部「自定义建筑」→ 仅「炮塔」为正常深色行；
   - 钻机 ~ 功能均为斜向黄黑条纹并带「研究中」，点击只出现「研究中，未完成」；
   - 「添加建造分类」同为斜纹，点击只提示，不打开对话框；
   - 列表上下滑动流畅，横屏 / 竖屏都不裁切。
4. **自定义兵种**：点击「自定义兵种」→「兵种」行黄黑条纹锁定，点击提示「研究中，未完成」。
5. **其他自定义**：状态、天气、物资、液体、游戏机制均为条纹锁定；「自定义科技树」可正常点选并进入星球选择 / 编辑。
6. **炮塔列表页**：进入「炮塔 → 自定义列表」；未选中时只显示「导入原版」「新建」；选中后出现「删除该项」「编辑」；试一次新建、导入原版、编辑保存与返回；条目显示制作时间 / 星球科技树分配。
7. **安卓返回键 / 旋转 / 挖孔 / 软键盘**：
   - 分类页、条目页、编辑页按系统返回键应逐级返回（分类页再返回关闭对话框）；
   - 横竖屏旋转后布局重建、弹窗内容不丢失；
   - 添加分类对话框（目前按钮锁定，但可从炮塔编辑器中打开分类选择）输入名称时软键盘不遮挡确认按钮；
   - 刘海 / 状态栏 / 底部手势条不遮挡标题与底部按钮。
8. **科技树**：进入「其他自定义 → 自定义科技树」，确认可编辑并保存；原版星球有「MOD 科技」分类，安山岩块只在 MOD 科技中可见。
9. **已知安卓限制**：自定义建造分类的运行时枚举扩展在安卓上已主动跳过（基础适配优先级：不启动崩溃）；当前该功能本身处于「研究中」锁定状态，因此不影响正常流程。
