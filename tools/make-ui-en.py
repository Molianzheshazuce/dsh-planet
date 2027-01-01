"""Generate English translations for every Chinese UI literal in this mod.

Development-time helper only: the game itself never accesses the network.
Translations are stored in assets/lang/workshop_en.json and read offline.
"""
import concurrent.futures
import glob
import json
import os
import re
import sys
import time
import urllib.parse
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "src", "dsh", "planetforge")
OUT = os.path.join(ROOT, "assets", "lang", "workshop_en.json")
CACHE = os.path.join(ROOT, "build", "workshop_en_cache.json")

# Hand-polished labels for the most frequently seen workshop terms.  The rest
# of the text comes from the offline dictionary generated below.
OVERRIDES = {
    "返回": "Back",
    "保存": "Save",
    "删除": "Delete",
    "取消": "Cancel",
    "确认": "Confirm",
    "关闭": "Close",
    "清空": "Clear",
    "清除": "Clear",
    "移除": "Remove",
    "添加": "Add",
    "复制": "Copy",
    "新建": "New ",
    "模拟": "Simulate",
    "模拟运行": "Simulation",
    "基本属性": "General",
    "全部属性": "All properties",
    "外观": "Appearance",
    "武器": "Weapons",
    "武器 ": "Weapon ",
    "武器列表": "Weapon list",
    "武器属性": "Weapon properties",
    "弹药 / 兵种": "Ammo / Units",
    "自定义建筑": "Custom blocks",
    "自定义建筑：": "Custom blocks: ",
    "自定义兵种": "Custom units",
    "自定义兵种：": "Custom units: ",
    "其他自定义": "Other content",
    "自定义建筑：": "Custom blocks: ",
    "原版": "Vanilla",
    "原版内容": "Vanilla / Mod content",
    "原版内容 · ": "Vanilla / Mod content · ",
    "自定义": "Custom ",
    "自定义：": "Custom: ",
    "  ·  自定义": "  ·  Custom",
    "标识 ": "ID ",
    "炮塔": "Turrets",
    "钻机": "Drills",
    "传送带": "Conveyors",
    "液体管道": "Pipes",
    "电力": "Power",
    "防御": "Defense",
    "工厂": "Factories",
    "兵种建筑": "Unit factories",
    "其他": "Other",
    "状态": "Status",
    "天气": "Weather",
    "物资": "Items",
    "液体": "Liquids",
    "游戏机制": "Mechanics",
    "兵种": "Units",
    "新兵种": "New unit",
    "新兵种 ": "New unit ",
    "新建兵种": "New unit",
    "更换兵种": "Change unit",
    "添加兵种计划…": "Add unit plan…",
    "选择生产兵种": "Select unit",
    "该兵种没有武器。": "This unit has no weapons.",
    "该内容不是兵种。": "This content is not a unit.",
    "原版与 MOD 兵种：属性、武器、子弹与外观": "Vanilla and mod units: stats, weapons, bullets and visuals",
    "炮塔、钻机、传送带、管道、电力、防御、工厂、兵种建筑与其他：原版与 MOD 通用":
        "Turrets, drills, conveyors, pipes, power, defense, factories, unit factories and more — vanilla and mod content",
    "状态、天气、物资、液体与游戏机制：原版与 MOD 通用":
        "Statuses, weather, items, liquids and mechanics — vanilla and mod content",
    "只有自定义建筑和兵种可以模拟运行。": "Only custom blocks and units can be simulated.",
    "只有自定义建筑和兵种可以打开模拟运行": "Only custom blocks and units can be simulated",
    "只有自定义建筑和兵种支持模拟。": "Only custom blocks and units can be simulated.",
    "（「原版内容」可从原版与 MOD 建筑复制）": " (copy vanilla or mod blocks via “Vanilla / Mod content”)",
    " 个（「原版内容」可从原版与 MOD 建筑复制）": " (copy vanilla or mod blocks via “Vanilla / Mod content”)",
    " 个（「原版内容」可从原版与 MOD 兵种复制）": " (copy vanilla or mod units via “Vanilla / Mod content”)",
    "原版内容 · 兵种": "Vanilla / Mod content · Units",
    "使用兵种武器子弹": "Use unit weapon bullets",
    "兵种属性": "Unit properties",
    "兵种生产计划 (plans)": "Unit production plans",
    "建筑": "Blocks",
    "建筑伤害倍率": "Block damage multiplier",
    "建筑生命倍率": "Block health multiplier",
    "星球建筑规模渲染": "Planet block scale rendering",
    "显示名称": "Display name",
    "描述": "Description",
    "详情": "Details",
    "生命值": "Health",
    "护甲": "Armor",
    "尺寸": "Size",
    "建造时间": "Build time",
    "建造成本": "Build cost",
    "可旋转": "Rotatable",
    "实体": "Solid",
    "需要更新": "Update",
    "可摧毁": "Destructible",
    "可存物品": "Stores items",
    "可配置": "Configurable",
    "保存配置": "Save config",
    "物品容量": "Item capacity",
    "液体容量": "Liquid capacity",
    "炮塔属性": "Turret stats",
    "攻击范围": "Range",
    "装填时间": "Reload",
    "最大弹药": "Max ammo",
    "每次射击弹药": "Ammo per shot",
    "齐射数量": "Shots",
    "齐射间隔": "Shot delay",
    "首发延迟": "First shot delay",
    "射击角度": "Shoot cone",
    "散布角": "Inaccuracy",
    "速度随机": "Velocity random",
    "额外速度": "Extra velocity",
    "寿命随机": "Lifetime random",
    "额外寿命": "Extra lifetime",
    "热量需求": "Heat requirement",
    "最大热量效率": "Max heat efficiency",
    "攻击空军": "Targets air",
    "攻击地面": "Targets ground",
    "攻击建筑": "Targets blocks",
    "攻击治疗目标": "Targets healing",
    "玩家可控": "Player controllable",
    "始终射击": "Always shooting",
    "可建造": "Buildable",
    "可破坏": "Destructible",
    "可见性": "Visibility",
    "分类": "Category",
    "分类（枚举名）": "Category (enum name)",
    "分类常用属性": "Common properties",
    "基础数值": "Basic stats",
    "常用开关": "Toggles",
    "后坐力": "Recoil",
    "后坐时间": "Recoil time",
    "后坐力槽数（多炮管）": "Recoil slots (multi-barrel)",
    "后坐时间（-1 跟随装填）": "Recoil time (-1 follows reload)",
    "旋转速度": "Rotate speed",
    "预热速度": "Warmup speed",
    "冷却时间": "Cooldown",
    "开火震动": "Shake",
    "屏幕震动": "Screen shake",
    "阴影高度（-1 自动）": "Elevation (-1 auto)",
    "尺寸（放置后需重启）": "Size (restart after placement)",
    "显示尺寸": "Display size",
    "视野范围": "Field of view",
    "摇杆": "Joystick",
    "贴图": "Texture",
    "贴图 ▸": "Texture ▸",
    "贴图 ▾": "Texture ▾",
    "贴图关系": "Texture layers",
    "贴图动画": "Textures & Animation",
    "底座贴图": "Base texture",
    "炮管贴图": "Barrel texture",
    "模板贴图": "Template textures",
    "通用模板贴图": "Common template textures",
    "武器模板贴图": "Weapon template textures",
    "模板绘制器贴图": "Template painter texture",
    "装饰贴图": "Decorative texture",
    "轮廓贴图": "Outline texture",
    "阴影贴图": "Shadow texture",
    "预览阴影贴图": "Preview shadow texture",
    "自定义阴影贴图": "Custom shadow texture",
    "液体显示贴图": "Liquid display texture",
    "矿物显示贴图": "Mineral display texture",
    "顶层贴图": "Top texture",
    "顶部贴图": "Top texture",
    "热区贴图": "Heat texture",
    "队伍色贴图": "Team color texture",
    "边缘贴图": "Edge texture",
    "主贴图": "Main texture",
    "侧面贴图": "Side texture",
    "弹药装饰贴图": "Ammo decorative texture",
    "选择贴图目标": "Choose texture target",
    "替换贴图": "Replacement texture",
    "导入替换贴图…": "Import replacement texture…",
    "更换替换贴图…": "Replace texture…",
    "导入贴图…": "Import texture…",
    "更换贴图…": "Change texture…",
    "翻转贴图": "Flip texture",
    "旋转贴图": "Rotate texture",
    "旋转部件贴图": "Rotate part texture",
    "新建贴图": "New texture",
    "方形贴图": "Square texture",
    "（原版 / 模板贴图）": "(vanilla / template texture)",
    "（原版 / 模板贴图，1 帧）": "(vanilla / template texture, 1 frame)",
    "（无贴图）": "(no texture)",
    "（使用模板原贴图）": "(uses the template's texture)",
    "模板贴图关系（原版 / MOD 模板实际使用的其余贴图）":
        "Template textures (all remaining textures used by the vanilla / mod template)",
    "程序化部件（无独立贴图）": "Procedural parts (no texture)",
    "底座帧数 / 动画参数在导入自定义底座贴图后生效。":
        "Base frame count / animation options apply after importing a custom base texture.",
    "炮管帧数 / 动画参数在导入自定义炮管贴图后生效。":
        "Barrel frame count / animation options apply after importing a custom barrel texture.",
    "其它类型当前只替换主贴图。": "Other types currently replace only the main texture.",
    "默认：": "Default: ",
    "自定义：": "Custom: ",
    "（未设置）": "(not set)",
    "（空）": "(empty)",
    "后坐力槽": "Recoil slot",
    "后坐力度": "Recoil power",
    "图层次序": "Layer order",
    "图层": "Layers",
    "收起 ▾": "Collapse ▾",
    "展开 ▸": "Expand ▸",
    "设置 ▸": "Settings ▸",
    "装填": "Reload",
    "装填 / 间隔": "Reload / interval",
    "装填倍率": "Reload multiplier",
    "星环": "Rings",
    "星环颜色": "Ring color",
    "云层": "Clouds",
    "内云层": "Inner clouds",
    "外云层": "Outer clouds",
    "大气层": "Atmosphere",
    "大气层颜色": "Atmosphere color",
    "地表": "Surface",
    "地表绘制": "Surface painting",
    "山峰": "Mountains",
    "山峰密度": "Mountain density",
    "星球设置": "Planet settings",
    "星球自定义": "Planet editor",
    "星球名称": "Planet name",
    "星球列表": "Planet list",
    "创建星球": "Create planet",
    "复制星球": "Copy planet",
    "删除当前星球": "Delete current planet",
    "导入星球": "Import planet",
    "导出星球": "Export planet",
    "母星：": "Home planet: ",
    "母星：太阳": "Home planet: Sun",
    "切换母星": "Switch home planet",
    "卫星": "Satellite",
    "恒星": "Star",
    "行星": "Planet",
    "出生区块": "Starting sector",
    "★ 出生区块": "★ Starting sector",
    "设为出生区块": "Set as starting sector",
    "区块 ": "Sector ",
    "区块 #": "Sector #",
    "区块名称": "Sector name",
    "区块规则": "Sector rules",
    "区块规则设置": "Sector rule settings",
    "绑定区块检查": "Sector binding check",
    "自定义星球区块": "Custom planet sector",
    "星星": "Stars",
    "自定义科技树": "Custom Tech Tree",
    "选择星球": "Choose a planet",
    "选择要编辑科技树的星球": "Choose a planet whose tech tree to edit",
    "原版星球、MOD 星球和自定义星球分开显示；点击星球后进入科技树编辑界面。":
        "Vanilla, mod and custom planets are grouped below; click a planet to open the tech tree editor.",
    "原版星球": "Vanilla planets",
    "MOD 星球": "Mod planets",
    "自定义星球": "Custom planets",
    "没有原版星球": "No vanilla planets",
    "当前没有已启用的 MOD 星球": "No enabled mod planets",
    "当前没有自定义星球": "No custom planets",
    "取消": "Cancel",
    "确认": "Confirm",
    "科技树中显示": "Shown in tech tree",
    "科技树中不显示（即引用）": "Hidden (reference only)",
    "科技选择与显示": "Tech selection & display",
    "科技选择 · ": "Tech selection · ",
    "请先在右上的「科技类别」选择物品、建筑、兵种或地图。":
        "First choose Items, Blocks, Units or Maps under Tech category at the top right.",
    "或地图": "or Maps",
    "科技选择与显示\n请先在右上的「科技类别」选择物品、建筑、兵种或地图。":
        "Tech selection & display\nFirst choose Items, Blocks, Units or Maps under Tech category at the top right.",
    "搜索名称…": "Search names…",
    "没有匹配的科技": "No matching tech",
    "（无描述）": "(No description)",
    "科技树状态：未加入": "Tech tree status: not added",
    "科技树状态：已加入 · 科技树中显示": "Tech tree status: added · shown in tree",
    "科技树状态：已加入 · 不显示（即引用）": "Tech tree status: added · hidden (reference only)",
    "星球：": "Planet: ",
    " · 自定义科技树": " · Custom Tech Tree",
    "科技类别": "Tech category",
    "物品": "Items",
    "地图": "Maps",
    "科技前置": "Prerequisites",
    "请先在左侧选择一个科技。": "First select a tech on the left.",
    "加入科技树": "Add to tech tree",
    "获得该物品则显示": "Unlock after obtaining item",
    "开启：在战役中获得该物品后，解锁这个科技树科技和战役数据库；关闭：默认已解锁。":
        "On: obtaining this item in campaign unlocks this tech tree entry and the campaign database; Off: unlocked by default.",
    "研究前置条件": "Research prerequisites",
    "研究资源需求": "Research resources",
    "每项需求右侧的「显示」勾选后，游戏内此条需求显示为 ???。":
        "Tick “Show” on a requirement to display it as ??? in game.",
    "“显示”勾选后，游戏内此条需求显示为 ???。":
        "Tick “Show” to display this requirement as ??? in game.",
    "地图前置需求": "Map prerequisite",
    "科技前置需求": "Tech prerequisite",
    "物品前置需求": "Item prerequisite",
    "显示": "Show",
    "尚未添加": "Not added",
    "添加需求": "Add requirement",
    "尚未添加研究资源": "No research resources",
    "添加资源": "Add resource",
    "选择研究资源": "Choose research resource",
    "选择地图前置需求": "Choose map prerequisite",
    "选择科技前置需求": "Choose tech prerequisite",
    "选择物品前置需求": "Choose item prerequisite",
    "点击图标选择；没有贴图的项目显示为 {hono}。":
        "Click an icon to choose; entries without a texture show {hono}.",
    "没有可添加的前置需求": "No requirements available",
    "请先选择一个项目": "Choose an item first",
    "未选择": "Not selected",
    "自定义科技树已保存": "Custom tech tree saved",
    "科技介绍": "Tech info",
    "科技选择与显示\n请先选择科技类别（物品 / 建筑 / 兵种 / 地图）。":
        "Tech selection & display\nFirst choose a tech category (Items / Blocks / Units / Maps).",
    "请先选择科技类别（物品 / 建筑 / 兵种 / 地图）。":
        "First choose a tech category (Items / Blocks / Units / Maps).",
    "自定义建筑类别选择": "Custom building categories",
    "自定义兵种类别选择": "Custom unit categories",
    "其他自定义类别选择": "Other custom categories",
    "点击类别选中，再按「编辑界面」进入；原版 / MOD 自带的类别不可删除。":
        "Select a category, then press “Open editor”. Vanilla / mod categories cannot be deleted.",
    "点击类别选中，再按「编辑界面」进入。": "Select a category, then press “Open editor”.",
    "编辑界面": "Open editor",
    "自定义列表": "Custom list",
    "点击类别选中，再按「自定义列表」进入；原版 / MOD 自带的类别不可删除。":
        "Select a category, then press “Custom list”. Vanilla / mod categories cannot be deleted.",
    "点击类别选中，再按「自定义列表」进入。": "Select a category, then press “Custom list”.",
    "MOD 科技": "MOD tech",
    "MOD 添加": "MOD-added",
    "研究中，未完成": "Under research, not yet available",
    "研究中": "In research",
    "添加建造分类": "Add build category",
    "编辑建造分类": "Edit build category",
    "删除建造分类": "Delete build category",
    "删除类别": "Delete category",
    "类别设置": "Category settings",
    "类别名称": "Category name",
    "建造栏图标": "Build-bar icon",
    "建造分类": "Build category",
    "选择分类": "Choose category",
    "自动（按原版 / MOD 类型）": "Automatic (vanilla / mod type)",
    "导入原版": "Import from vanilla",
    "未分配至星球科技树": "Not assigned to a planet tech tree",
    "原版 / MOD 已有的类别不可删除。": "Vanilla / mod categories cannot be deleted.",
    "尚未添加自定义建造分类。可在「自定义建筑类别选择」页面底部添加。":
        "No custom build categories yet. Add one at the bottom of the Custom building categories page.",
    "自定义类别会出现在游戏内建造栏；未解锁时由星球科技树控制。":
        "Custom categories appear in the in-game build bar; unlocks are controlled by the planet tech tree.",
    "此类别会出现在游戏内建造栏。": "This category appears in the in-game build bar.",
    "先点选一项，再按右侧「编辑」或「删除该项」。":
        "Select an item first, then use “Edit” or “Delete” on the right.",
    "这里还没有自定义内容。\n点击右侧「导入原版」或「新建」开始制作。":
        "No custom content here yet.\nUse “Import from vanilla” or “New” on the right to start.",
    "制作时间：": "Build time: ",
    "星球科技树：": "Planet tech tree: ",
}

REPLACEMENTS = [
    (r"\bStickers\b", "Textures"),
    (r"\bstickers\b", "textures"),
    (r"\bSticker\b", "Texture"),
    (r"\bsticker\b", "texture"),
    (r"\bmodules\b", "mods"),
    (r"\bmodule\b", "mod"),
    (r"\bModules\b", "Mods"),
    (r"\bModule\b", "Mod"),
    (r"\barchitecture\b", "blocks"),
    (r"\bArchitecture\b", "Blocks"),
    (r"\bCooling time\b", "Cooldown"),
    (r"\bcooling time\b", "cooldown"),
    (r"\bTroops\b", "Units"),
    (r"\btroops\b", "units"),
    (r"\bArms\b", "Units"),
    (r"\barms\b", "units"),
    (r"\bMilitary building\b", "Unit factory"),
    (r"\bBirth block\b", "Starting sector"),
    (r"\bbirth block\b", "starting sector"),
]


def decode_java(raw):
    out = []
    i = 0
    while i < len(raw):
        c = raw[i]
        if c != "\\":
            out.append(c)
            i += 1
            continue
        i += 1
        if i >= len(raw):
            break
        c = raw[i]
        escapes = {"n": "\n", "r": "\r", "t": "\t", "b": "\b", "f": "\f", '"': '"', "'": "'", "\\": "\\"}
        if c in escapes:
            out.append(escapes[c])
            i += 1
        elif c == "u" and i + 4 < len(raw):
            try:
                out.append(chr(int(raw[i + 1:i + 5], 16)))
                i += 5
            except ValueError:
                out.append(c)
                i += 1
        elif c in "01234567":
            j = i
            while j < len(raw) and j < i + 3 and raw[j] in "01234567":
                j += 1
            out.append(chr(int(raw[i:j], 8)))
            i = j
        else:
            out.append(c)
            i += 1
    return "".join(out)


def extract():
    strings = set()
    pattern = re.compile(r'"((?:[^"\\]|\\.)*)"')
    for path in glob.glob(os.path.join(SRC, "*.java")):
        text = open(path, encoding="utf-8").read()
        for match in pattern.finditer(text):
            try:
                value = decode_java(match.group(1))
            except Exception:
                continue
            if re.search(r"[\u4e00-\u9fff]", value):
                strings.add(value)
    return sorted(strings)


def mask_tags(text):
    tags = []

    def repl(match):
        tags.append(match.group(0))
        return f"@@TAG{len(tags) - 1}@@"

    return re.sub(r"\[[^\]]*\]", repl, text), tags


def unmask_tags(text, tags):
    for idx, tag in enumerate(tags):
        text = text.replace(f"@@TAG{idx}@@", tag).replace(f"@@TAG{idx} @@", tag)
    return text


def polish(src, dst):
    custom = src in OVERRIDES
    if custom:
        dst = OVERRIDES[src]
    for pattern, repl in REPLACEMENTS:
        dst = re.sub(pattern, repl, dst)
    # In sample labels the source word decides the context of ambiguous
    # machine translations (block = 区块 sector, building = 建筑 buildable block).
    if "区块" in src and "方块" not in src:
        dst = re.sub(r"\bblocks\b", "sectors", dst, flags=re.I)
        dst = re.sub(r"\bblock\b", "sector", dst, flags=re.I)
        dst = re.sub(r"\bSectors\b", "Sectors", dst)
    if "建筑" in src and "建造" not in src and "兵种建筑" not in src:
        dst = re.sub(r"\bbuildings\b", "blocks", dst, flags=re.I)
        dst = re.sub(r"\bbuilding\b", "block", dst, flags=re.I)
    if "贴图" in src:
        dst = re.sub(r"\bMaps\b", "Textures", dst)
        dst = re.sub(r"\bmaps\b", "textures", dst)
        dst = re.sub(r"\bMap\b", "Texture", dst)
        dst = re.sub(r"\bmap\b", "texture", dst)
    if "装填" in src:
        dst = dst.replace("Loading/Interval", "Reload / interval")
        dst = dst.replace("Loading rate", "Reload multiplier")
        dst = dst.replace("loading", "reload").replace("Loading", "Reload")
    dst = dst.replace("Ammunition", "Ammo").replace("ammunition", "ammo")
    if not custom:
        # The translation endpoint trims surrounding whitespace.  Many labels
        # are concatenated ("prefix" + value), so preserve it exactly.
        lead_len = len(src) - len(src.lstrip())
        trail_len = len(src) - len(src.rstrip())
        dst = src[:lead_len] + dst.strip() + (src[len(src) - trail_len:] if trail_len else "")
    return dst


def translate_one(text):
    masked, tags = mask_tags(text)
    query = urllib.parse.urlencode({"client": "gtx", "sl": "zh-CN", "tl": "en", "dt": "t", "q": masked})
    url = "https://translate.googleapis.com/translate_a/single?" + query
    last_error = None
    for attempt in range(5):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
            with urllib.request.urlopen(req, timeout=20) as resp:
                data = json.loads(resp.read().decode("utf-8"))
            parts = []
            for chunk in data[0]:
                if chunk and chunk[0]:
                    parts.append(chunk[0])
            translated = "".join(parts).strip()
            if not translated:
                raise RuntimeError("empty translation")
            return unmask_tags(translated, tags)
        except Exception as exc:  # noqa: BLE001 - retry any network/parse error
            last_error = exc
            time.sleep(0.7 * (attempt + 1))
    raise RuntimeError(f"translation failed for {text!r}: {last_error}")


def main():
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    os.makedirs(os.path.dirname(CACHE), exist_ok=True)
    strings = extract()
    print("unique Chinese literals:", len(strings))
    cache = {}
    if os.path.exists(CACHE):
        try:
            cache = json.load(open(CACHE, encoding="utf-8"))
        except Exception:
            cache = {}
    todo = [s for s in strings if s not in cache]
    print("to translate:", len(todo), "cached:", len(cache))
    done = 0
    with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
        futures = {pool.submit(translate_one, s): s for s in todo}
        for future in concurrent.futures.as_completed(futures):
            src = futures[future]
            try:
                cache[src] = future.result()
                done += 1
                if done % 25 == 0:
                    print(f"  {done}/{len(todo)}", flush=True)
                    with open(CACHE, "w", encoding="utf-8") as f:
                        json.dump(cache, f, ensure_ascii=False, indent=1)
            except Exception as exc:  # noqa: BLE001
                print("FAILED", repr(src), exc, file=sys.stderr, flush=True)
    with open(CACHE, "w", encoding="utf-8") as f:
        json.dump(cache, f, ensure_ascii=False, indent=1)
    for s in list(cache):
        cache[s] = polish(s, cache[s])
    pairs = [[s, cache[s]] for s in strings if s in cache]
    with open(OUT, "w", encoding="utf-8") as f:
        json.dump(pairs, f, ensure_ascii=False, indent=1)
    print("wrote", OUT, "pairs", len(pairs))


if __name__ == "__main__":
    main()
