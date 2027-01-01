package dsh.planetforge;

import arc.audio.Sound;
import arc.files.Fi;
import arc.func.Cons;
import arc.func.Func;
import arc.func.Prov;
import arc.graphics.Color;
import arc.graphics.Pixmap;
import arc.graphics.g2d.TextureRegion;
import arc.math.Mathf;
import arc.struct.*;
import arc.util.*;
import mindustry.Vars;
import mindustry.content.Fx;
import mindustry.ctype.Content;
import mindustry.ctype.MappableContent;
import mindustry.entities.Effect;
import mindustry.entities.bullet.BulletType;
import mindustry.entities.bullet.BasicBulletType;
import mindustry.entities.pattern.ShootPattern;
import mindustry.gen.Sounds;
import mindustry.graphics.CacheLayer;
import mindustry.type.Item;
import mindustry.type.ItemStack;
import mindustry.world.Block;
import mindustry.world.consumers.Consume;
import mindustry.world.draw.DrawBlock;
import mindustry.world.meta.Stats;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.IdentityHashMap;
import java.util.Locale;

/**
 * Reflection helpers for the content workshop.
 *
 * A large part of Mindustry's content is configured with plain public fields, so
 * the workshop can expose the complete attribute set of vanilla and modded
 * content without a hand-written description for every block class.  Only the
 * value types that can be edited safely in-game are listed; special collections
 * (requirements, ammo, weapons, plans) are edited by dedicated pages.
 */
public class WorkshopProps{
    public static final Object INVALID = new Object();
    /** Bullet types created by the workshop; they are safe to edit without touching vanilla content. */
    public static final ObjectSet<BulletType> CLONED_BULLETS = new ObjectSet<>();

    /** Fields that are never shown in the generic property list. */
    private static final ObjectSet<String> UI_SKIP = ObjectSet.with(
        "name", "id", "minfo", "removed", "region", "fullIcon", "uiIcon", "fullOverride",
        "regionRotated1", "regionRotated2", "variants", "variantRegions", "variantShadowRegions",
        "teamRegion", "teamRegions", "icon", "icons", "stats", "consumes", "consumers",
        "drawer", "buildType", "cache", "constructor", "sample", "parts", "ammoParts",
        "base", "liquid", "top", "heat", "preview", "outline", "baseRegion", "barrelRegion",
        "barrelRegions", "heatRegion", "liquidRegion", "topRegion", "requirements",
        "ammoTypes", "shootType", "bullet", "fragBullet", "weapons", "plans", "upgrades",
        "type", "shownPlanets", "originalPlanets", "minfo", "hidden" // hidden is shown separately for items/liquids
    );

    /** Fields that must keep the freshly constructed object's own value when cloning content. */
    private static final ObjectSet<String> COPY_SKIP = ObjectSet.with(
        "name", "id", "minfo", "removed", "region", "fullIcon", "uiIcon", "fullOverride",
        "stats", "buildType", "cache", "constructor", "sample", "consumes", "consumers",
        "consumeBuilder",
        "variants", "variantRegions", "variantShadowRegions", "teamRegion", "teamRegions",
        "icon", "icons", "shownPlanets", "hidden",
        //CacheLayer instances are singletons compared by identity; a deep copy
        //would make BlockRenderer.indexBlock() reject the custom block, so it
        //would never be drawn in the real world (only the build ghost / the
        //workshop simulation, which draw directly, would show up).
        "cacheLayer"
    );

    public static final ObjectMap<String, String> LABELS = new ObjectMap<>();

    static{
        //common block / content
        put("localizedName", "显示名称");
        put("description", "描述");
        put("details", "详情");
        put("health", "生命值");
        put("armor", "护甲");
        put("size", "尺寸");
        put("buildTime", "建造时间");
        put("buildCost", "建造成本");
        put("buildVisibility", "可见性");
        put("category", "分类");
        put("group", "功能组");
        put("requirements", "建造成本");
        put("solid", "实体");
        put("update", "需要更新");
        put("destructible", "可摧毁");
        put("hasItems", "可存物品");
        put("itemCapacity", "物品容量");
        put("liquidCapacity", "液体容量");
        put("rotate", "可旋转");
        put("rotateSpeed", "旋转速度");
        put("breakable", "可破坏");
        put("alwaysUnlocked", "始终解锁");
        put("priority", "目标优先级");
        put("configurable", "可配置");
        put("saveConfig", "保存配置");
        put("copyConfig", "复制配置");
        put("logicConfigurable", "逻辑可配置");
        put("outputsPower", "输出电力");
        put("consumesPower", "消耗电力");
        put("powerProduction", "发电量");
        put("maxNodes", "最大连接数");
        put("laserRange", "激光范围");
        put("range", "范围");
        put("fogRadius", "战争迷雾半径");
        put("lightRadius", "光照半径");
        put("clipSize", "裁剪尺寸");
        put("selectionSize", "选中尺寸");
        put("mapColor", "地图颜色");
        put("customShadow", "自定义阴影");
        put("hasShadow", "有阴影");
        put("underBullets", "在子弹下层");
        put("drawArrow", "绘制箭头");
        put("rebuildCost", "重建成本");
        put("offset", "偏移");
        put("outlinedIcon", "描边图标");
        put("squareSprite", "方形贴图");
        put("variants", "变体数");
        //turrets
        put("reload", "装填时间");
        put("maxAmmo", "最大弹药");
        put("ammoPerShot", "每次射击弹药");
        put("consumeAmmoOnce", "每次消耗弹药");
        put("inaccuracy", "散布角");
        put("velocityRnd", "速度随机");
        put("extraVelocity", "额外速度");
        put("lifeRnd", "寿命随机");
        put("extraLife", "额外寿命");
        put("shootCone", "射击角度");
        put("shootX", "炮口X偏移");
        put("shootY", "炮口Y偏移");
        put("xRand", "X随机");
        put("minRange", "最小射程");
        put("trackingRange", "追踪范围");
        put("targetAir", "攻击空军");
        put("targetGround", "攻击地面");
        put("targetBlocks", "攻击建筑");
        put("targetHealing", "攻击治疗目标");
        put("targetUnderBlocks", "攻击下层建筑");
        put("predictTarget", "预测目标");
        put("playerControllable", "玩家可控");
        put("displayAmmoMultiplier", "显示弹药倍率");
        put("alwaysShooting", "始终射击");
        put("shootWarmupSpeed", "预热速度");
        put("minWarmup", "最小预热");
        put("warmupMaintainTime", "预热保持时间");
        put("heatRequirement", "热量需求");
        put("maxHeatEfficiency", "最大热量效率");
        put("heatColor", "热量颜色");
        put("coolantMultiplier", "冷却液倍率");
        put("recoil", "后坐力");
        put("recoils", "后坐次数");
        put("recoilTime", "后坐时间");
        put("recoilPow", "后坐力度");
        put("cooldownTime", "冷却时间");
        put("elevation", "高度");
        put("shake", "屏幕震动");
        put("shootSoundVolume", "射击音量");
        put("shootSound", "射击音效");
        put("chargeSound", "蓄力音效");
        put("loopSound", "循环音效");
        put("loopSoundVolume", "循环音量");
        put("soundPitchMin", "音调下限");
        put("soundPitchMax", "音调上限");
        put("ammoUseEffect", "弹药使用特效");
        put("shootEffect", "射击特效");
        put("smokeEffect", "烟雾特效");
        put("coolEffect", "冷却特效");
        put("chargeEffect", "蓄力特效");
        put("shootFirstDelay", "首发延迟");
        put("shots", "齐射数量");
        put("shotDelay", "射击间隔");
        put("firstShotDelay", "首发延迟");
        put("spread", "散射");
        put("barrelOffset", "炮管偏移");
        put("rotationOffset", "旋转偏移");
        put("moveWhileCharging", "蓄力时移动");
        put("reloadWhileCharging", "蓄力时装填");
        put("accurateDelay", "精确延迟");
        put("trackingRange", "追踪范围");
        put("placeOverlapMargin", "放置重叠边距");
        put("disableOverlapCheck", "禁用重叠检查");
        put("activationTime", "激活时间");
        //drills / production
        put("drillTime", "挖掘时间");
        put("hardnessDrillMultiplier", "硬度挖掘倍率");
        put("tier", "挖掘等级");
        put("range", "范围");
        put("warmupSpeed", "预热速度");
        put("liquidBoostIntensity", "液体加速倍率");
        put("dominantItem", "主要产出");
        put("outputItem", "产出物品");
        put("drawMineItem", "绘制矿物");
        put("hardnessDrillMultiplier", "硬度倍率");
        put("oreDefault", "默认矿");
        put("oreScale", "矿脉缩放");
        put("oreThreshold", "矿脉阈值");
        //transport
        put("speed", "速度");
        put("displayFlow", "显示流量");
        put("displayedSpeed", "显示速度");
        put("bridgeWidth", "桥接宽度");
        put("leakResistance", "泄露抗性");
        put("pressure", "压力");
        put("underBullets", "下层通过");
        put("allowConfig", "允许配置");
        //power
        put("baseExplosiveness", "基础爆炸性");
        put("lightning", "闪电");
        put("consumes", "消耗");
        put("outputs", "输出");
        put("powerProduction", "发电量");
        put("maxNodes", "最大连接数");
        put("laserRange", "连接范围");
        put("reload", "装填");
        //defense
        put("absorbLasers", "吸收激光");
        put("insulated", "绝缘");
        put("chanceDeflect", "偏转概率");
        put("flashHit", "受击闪光");
        put("healAmount", "治疗量");
        put("reload", "恢复时间");
        put("range", "范围");
        put("phaseRangeBoost", "相位范围加成");
        put("phaseUseTime", "相位使用时间");
        //crafters
        put("craftTime", "制作时间");
        put("outputItems", "产出物品");
        put("updateEffect", "工作特效");
        put("craftEffect", "制作特效");
        put("updateEffectChance", "工作特效概率");
        put("dumpRate", "输出速率");
        put("ignoreLiquidFullness", "忽略液体满溢");
        put("liquidFuel", "液体燃料");
        put("ambientSound", "环境音效");
        put("ambientSoundVolume", "环境音量");
        put("outputLiquid", "产出液体");
        //unit factories
        put("plans", "生产计划");
        put("command", "命令");
        put("createSound", "建造音效");
        put("createSoundVolume", "建造音量");
        put("currentPlan", "当前计划");
        put("commandPos", "命令位置");
        //units
        put("flying", "飞行");
        put("lowAltitude", "低空");
        put("drag", "阻力");
        put("accel", "加速度");
        put("hitSize", "碰撞尺寸");
        put("range", "攻击范围");
        put("maxRange", "最大范围");
        put("mineRange", "采矿范围");
        put("buildRange", "建造范围");
        put("circleTargetRadius", "绕圈半径");
        put("itemCapacity", "物品容量");
        put("payloadCapacity", "载荷容量");
        put("buildSpeed", "建造速度");
        put("mineSpeed", "采矿速度");
        put("mineTier", "采矿等级");
        put("useUnitCap", "占用单位上限");
        put("canBoost", "可加速");
        put("boostMultiplier", "加速倍率");
        put("targetAir", "攻击空军");
        put("targetGround", "攻击地面");
        put("targetBlocks", "攻击建筑");
        put("targetable", "可被瞄准");
        put("hittable", "可被击中");
        put("allowedInPayloads", "允许载荷");
        put("playerControllable", "玩家可控");
        put("logicControllable", "逻辑可控");
        put("commandable", "可命令");
        put("aiController", "AI控制器");
        put("controller", "控制器");
        put("defaultCommand", "默认命令");
        put("weapons", "武器");
        put("bullet", "子弹");
        put("reload", "装填时间");
        put("x", "X偏移");
        put("y", "Y偏移");
        put("inaccuracy", "散布");
        put("shake", "震动");
        put("mirror", "镜像");
        put("top", "在单位上层");
        put("showStatSprite", "显示属性");
        put("continuous", "持续射击");
        put("alwaysContinuous", "始终持续");
        put("autoTarget", "自动索敌");
        put("aimChangeSpeed", "瞄准速度");
        put("baseRotation", "基础旋转");
        put("flipSprite", "翻转贴图");
        put("altOffset", "交替偏移");
        //bullets
        put("damage", "伤害");
        put("splashDamage", "溅射伤害");
        put("splashDamageRadius", "溅射半径");
        put("splashDamagePierce", "溅射穿透");
        put("scaledSplashDamage", "溅射按比例");
        put("status", "状态效果");
        put("statusDuration", "状态时长");
        put("statusChance", "状态概率");
        put("statusAir", "影响空军");
        put("statusGround", "影响地面");
        put("fragBullets", "分裂数量");
        put("fragBullet", "分裂子弹");
        put("fragSpread", "分裂散布");
        put("fragRandomSpread", "分裂随机散布");
        put("fragAngle", "分裂角度");
        put("fragVelocityMin", "分裂速度下限");
        put("fragVelocityMax", "分裂速度上限");
        put("fragLifeMin", "分裂寿命下限");
        put("fragLifeMax", "分裂寿命上限");
        put("fragOnHit", "命中分裂");
        put("fragOnDespawn", "消失分裂");
        put("fragDelay", "分裂延迟");
        put("fragOffset", "分裂偏移");
        put("fragOffsetRand", "分裂偏移随机");
        put("fragAbsorb", "吸收分裂");
        put("fragOnAbsorb", "吸收时分裂");
        put("fragPierce", "分裂穿透");
        put("fragPierceCap", "分裂穿透上限");
        put("pierce", "穿透");
        put("pierceBuilding", "穿透建筑");
        put("pierceCap", "穿透上限");
        put("pierceDamageFactor", "穿透伤害衰减");
        put("removeAfterPierce", "穿透后消失");
        put("lifetime", "寿命");
        put("speed", "速度");
        put("drag", "阻力");
        put("accel", "加速度");
        put("hitSize", "命中尺寸");
        put("drawSize", "绘制尺寸");
        put("hitEffect", "命中特效");
        put("despawnEffect", "消失特效");
        put("shootEffect", "射击特效");
        put("smokeEffect", "烟雾特效");
        put("trailEffect", "拖尾特效");
        put("trailChance", "拖尾概率");
        put("trailInterval", "拖尾间隔");
        put("trailLength", "拖尾长度");
        put("trailWidth", "拖尾宽度");
        put("trailColor", "拖尾颜色");
        put("hitSound", "命中音效");
        put("hitSoundPitch", "命中音调");
        put("hitSoundPitchRange", "命中音调范围");
        put("hitSoundVolume", "命中音量");
        put("hitColor", "命中颜色");
        put("lightColor", "光照颜色");
        put("frontColor", "前部颜色");
        put("backColor", "后部颜色");
        put("frontLength", "前部长度");
        put("backLength", "后部长度");
        put("width", "宽度");
        put("height", "高度");
        put("recoil", "后坐力");
        put("knockback", "击退");
        put("collides", "碰撞");
        put("collidesAir", "碰撞空军");
        put("collidesGround", "碰撞地面");
        put("collidesTiles", "碰撞方块");
        put("collidesTeam", "碰撞友军");
        put("absorbable", "可吸收");
        put("hittable", "可击中");
        put("reflectable", "可反射");
        put("scaleLife", "缩放寿命");
        put("scaleVelocity", "缩放速度");
        put("incendChance", "点燃概率");
        put("incendAmount", "点燃数量");
        put("incendSpread", "点燃扩散");
        put("incendDuration", "点燃时长");
        put("lightning", "闪电数量");
        put("lightningLength", "闪电长度");
        put("lightningLengthRand", "闪电长度随机");
        put("lightningDamage", "闪电伤害");
        put("lightningColor", "闪电颜色");
        put("healPercent", "治疗百分比");
        put("healAmount", "治疗量");
        put("pierceEffect", "穿透特效");
        put("absorbEffect", "吸收特效");
        put("instantDisappear", "立即消失");
        put("keepVelocity", "保持速度");
        put("changeSpeed", "速度变化");
        put("rangeChange", "射程加成");
        put("ammoMultiplier", "弹药倍率");
        put("reloadMultiplier", "装填倍率");
        put("chargeEffect", "蓄力特效");
        put("layer", "图层");
        put("spin", "旋转");
        put("sprite", "贴图");
        put("parts", "部件");
        //items / liquids / status / weather
        put("color", "颜色");
        put("explosiveness", "爆炸性");
        put("flammability", "可燃性");
        put("radioactivity", "放射性");
        put("charge", "电荷");
        put("hardness", "硬度");
        put("cost", "成本");
        put("healthScaling", "生命缩放");
        put("lowPriority", "低优先级");
        put("frames", "帧数");
        put("frameTime", "帧时间");
        put("buildable", "可建造");
        put("hidden", "隐藏");
        put("gas", "气体");
        put("temperature", "温度");
        put("heatCapacity", "热容");
        put("viscosity", "粘度");
        put("blockReactive", "与方块反应");
        put("coolant", "冷却液");
        put("moveThroughBlocks", "穿墙");
        put("incinerable", "可焚烧");
        put("particleSpacing", "粒子间距");
        put("boilPoint", "沸点");
        put("capPuddles", "限制水洼");
        put("damageMultiplier", "伤害倍率");
        put("healthMultiplier", "生命倍率");
        put("speedMultiplier", "速度倍率");
        put("reloadMultiplier", "装填倍率");
        put("buildSpeedMultiplier", "建造速度倍率");
        put("dragMultiplier", "阻力倍率");
        put("damage", "持续伤害");
        put("intervalDamageTime", "间隔伤害时间");
        put("intervalDamage", "间隔伤害");
        put("intervalDamagePierce", "间隔伤害穿透");
        put("transitionDamage", "切换伤害");
        put("effectChance", "特效概率");
        put("effect", "特效");
        put("applyEffect", "应用特效");
        put("disarm", "缴械");
        put("permanent", "永久");
        put("reactive", "反应");
        put("dynamic", "动态");
        put("show", "显示");
        put("outline", "描边");
        put("duration", "持续时间");
        put("opacityMultiplier", "不透明度倍率");
        put("attrs", "天气属性");
        put("sound", "音效");
        put("soundVol", "音量");
        put("soundVolMin", "最小音量");
        put("soundVolOscMag", "音量摆动幅度");
        put("soundVolOscScl", "音量摆动速度");
        put("statusDuration", "状态时长");
    }

    private static void put(String key, String value){
        LABELS.put(key, value);
    }

    private static final ObjectMap<String, String> WORDS = new ObjectMap<>();

    static{
        words(
            "angle", "角度", "offset", "偏移", "armor", "护甲", "multiplier", "倍率",
            "back", "后部", "front", "前部", "region", "区域", "sprite", "贴图", "sprites", "贴图",
            "beam", "光束", "effect", "特效", "interval", "间隔", "size", "尺寸", "block", "方块",
            "blocks", "方块", "boil", "沸腾", "time", "时间", "building", "建筑", "bullet", "子弹",
            "bullets", "子弹", "chain", "连锁", "circle", "圆环", "radius", "半径", "smooth", "平滑",
            "rotate", "旋转", "speed", "速度", "collide", "碰撞", "floor", "地板", "terrain", "地形",
            "color", "颜色", "from", "起始", "mid", "中间", "to", "结束", "colors", "颜色列表",
            "create", "生成", "chance", "概率", "damage", "伤害", "delay", "延迟", "frags", "分裂",
            "despawn", "消失", "shake", "震动", "sound", "音效", "unit", "单位", "count", "数量",
            "divisions", "分段", "end", "末端", "explode", "爆炸", "range", "射程", "extra", "额外",
            "margin", "余量", "face", "朝向", "outwards", "向外", "fade", "淡出", "fire", "火焰",
            "trail", "拖尾", "flak", "防空", "follow", "跟随", "aim", "瞄准", "frag", "分裂",
            "min", "最小", "max", "最大", "heal", "治疗", "large", "大型", "hit", "命中",
            "power", "能量", "under", "下层", "units", "单位", "homing", "追踪", "ignore", "忽略",
            "spawn", "生成", "impact", "撞击", "random", "随机", "spread", "散布", "kill", "击杀",
            "shooter", "射手", "laser", "激光", "absorb", "吸收", "length", "长度", "falloff", "衰减",
            "rand", "随机", "life", "寿命", "scale", "缩放", "lifesteal", "吸血", "light", "光照",
            "opacity", "不透明度", "stroke", "描边", "lightning", "闪电", "spacing", "间距", "type", "类型",
            "line", "线条", "liquid", "液体", "make", "生成", "fraction", "比例", "change", "变化",
            "mix", "混合", "optimal", "最佳", "orb", "球体", "osc", "振荡", "mag", "幅度", "scl", "速度",
            "pierce", "穿透", "point", "点状", "pointy", "尖头", "space", "太空", "decrease", "衰减",
            "puddle", "积液", "puddles", "积液", "amount", "数量", "repeat", "重复", "sap", "吸血",
            "strength", "强度", "keep", "保持", "velocity", "速度", "serration", "锯齿", "serrations", "锯齿",
            "len", "长度", "set", "设置", "defaults", "默认", "shield", "护盾", "shoot", "射击",
            "pattern", "模式", "show", "显示", "stats", "属性", "shrink", "收缩", "x", "X", "y", "Y",
            "side", "侧边", "stat", "属性", "consumed", "消耗", "sticky", "粘性", "suppress", "压制",
            "suppression", "压制", "duration", "时长", "target", "目标", "missiles", "导弹",
            "increase", "增加", "timescale", "时间倍率", "interp", "插值", "mult", "倍率", "param", "参数",
            "rotation", "旋转", "sin", "正弦", "underwater", "水下", "water", "水", "vel", "速度",
            "weave", "编织", "width", "宽度", "height", "高度", "energy", "能量", "darkness", "黑暗",
            "alpha", "透明度", "glow", "发光", "draw", "绘制", "keepVelocity", "保持速度"
            , "cap", "上限", "cone", "锥角", "fract", "比例", "override", "覆盖",
            "scaling", "缩放", "volume", "音量"
        );
    }

    private static void words(String... pairs){
        for(int i = 0; i + 1 < pairs.length; i += 2){
            WORDS.put(pairs[i], pairs[i + 1]);
        }
    }

    public static String label(String field){
        String s = LABELS.get(field);
        if(s != null) return s;
        String parsed = parsedLabel(field);
        if(parsed != null) return parsed;
        return field;
    }

    /**
     * Fallback for fields without an exact translation: split camelCase into
     * words and assemble a concise Chinese label from the word dictionary.
     */
    private static @Nullable String parsedLabel(String field){
        if(field == null || field.isEmpty()) return null;
        Seq<String> tokens = new Seq<>();
        StringBuilder cur = new StringBuilder();
        for(int i = 0; i < field.length(); i++){
            char c = field.charAt(i);
            if(!Character.isLetterOrDigit(c)){
                if(cur.length() > 0){ tokens.add(cur.toString()); cur.setLength(0); }
                continue;
            }
            if(cur.length() > 0 && Character.isUpperCase(c)){
                char prev = field.charAt(i - 1);
                if(Character.isLowerCase(prev) || Character.isDigit(prev)){
                    tokens.add(cur.toString());
                    cur.setLength(0);
                }
            }
            cur.append(Character.toLowerCase(c));
        }
        if(cur.length() > 0) tokens.add(cur.toString());
        if(tokens.isEmpty()) return null;

        StringBuilder out = new StringBuilder();
        boolean translated = false;
        for(String token : tokens){
            String digits = "";
            String key = token;
            int cut = key.length();
            while(cut > 0 && Character.isDigit(key.charAt(cut - 1))) cut--;
            if(cut < key.length()){
                digits = key.substring(cut);
                key = key.substring(0, cut);
            }
            String zh = WORDS.get(key);
            if(zh == null) zh = LABELS.get(key);
            if(zh != null){
                out.append(zh);
                translated = true;
            }else{
                out.append(token);
            }
            out.append(digits);
        }
        return translated ? out.toString() : null;
    }

    /** Describes one field for the generic editor. */
    public static boolean editableField(Field f){
        int mod = f.getModifiers();
        if(Modifier.isStatic(mod) || Modifier.isFinal(mod) || f.isSynthetic()) return false;
        if(UI_SKIP.contains(f.getName())) return false;
        Class<?> t = f.getType();
        return editableType(t) || nestedType(t, f.getName());
    }

    public static boolean editableType(Class<?> t){
        if(t == boolean.class || t == Boolean.class
            || t == int.class || t == Integer.class
            || t == long.class || t == Long.class
            || t == short.class || t == Short.class
            || t == byte.class || t == Byte.class
            || t == float.class || t == Float.class
            || t == double.class || t == Double.class
            || t == char.class || t == Character.class
            || t == String.class
            || t.isEnum()
            || t == Color.class
            || Effect.class.isAssignableFrom(t)
            || Sound.class.isAssignableFrom(t)) return true;
        if(MappableContent.class.isAssignableFrom(t) && !BulletType.class.isAssignableFrom(t)) return true;
        return false;
    }

    private static final ObjectSet<String> NESTED_SKIP = ObjectSet.with(
        "drawer", "parts", "ammoParts", "stats", "minfo", "region", "fullIcon", "uiIcon",
        "shownPlanets", "type", "constructor", "sample", "cache", "buildType", "consumes", "consumers"
    );

    public static boolean nestedType(Class<?> t, String fieldName){
        if(t.isPrimitive() || t.isArray() || t.isEnum() || t == String.class || t == Color.class) return false;
        if(Content.class.isAssignableFrom(t) || Effect.class.isAssignableFrom(t) || Sound.class.isAssignableFrom(t)) return false;
        if(TextureRegion.class.isAssignableFrom(t) || Pixmap.class.isAssignableFrom(t) || Stats.class.isAssignableFrom(t)) return false;
        if(DrawBlock.class.isAssignableFrom(t) || Prov.class.isAssignableFrom(t) || Func.class.isAssignableFrom(t) || Cons.class.isAssignableFrom(t)) return false;
        if(Seq.class.isAssignableFrom(t) || ObjectMap.class.isAssignableFrom(t) || ObjectSet.class.isAssignableFrom(t)) return false;
        if(NESTED_SKIP.contains(fieldName)) return false;
        String n = t.getName();
        return n.startsWith("mindustry.") || n.startsWith("arc.");
    }

    public static @Nullable Field findField(Class<?> cls, String name){
        for(Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()){
            try{
                Field f = c.getDeclaredField(name);
                try{
                    f.setAccessible(true);
                }catch(Throwable ignored){
                }
                return f;
            }catch(NoSuchFieldException ignored){
            }
        }
        return null;
    }

    /** All public editable fields in declaration order, child class first. */
    public static Seq<Field> editableFields(Class<?> cls){
        Seq<Field> out = new Seq<>();
        ObjectSet<String> seen = new ObjectSet<>();
        for(Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()){
            for(Field f : c.getDeclaredFields()){
                if(!seen.add(f.getName())) continue;
                try{
                    f.setAccessible(true);
                }catch(Throwable ignored){
                }
                if(editableField(f)) out.add(f);
            }
        }
        return out;
    }

    public static Seq<Field> allPublicFields(Class<?> cls){
        Seq<Field> out = new Seq<>();
        ObjectSet<String> seen = new ObjectSet<>();
        for(Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()){
            for(Field f : c.getDeclaredFields()){
                if(Modifier.isStatic(f.getModifiers()) || f.isSynthetic()) continue;
                if(!seen.add(f.getName())) continue;
                try{
                    f.setAccessible(true);
                }catch(Throwable ignored){
                }
                out.add(f);
            }
        }
        return out;
    }

    public static @Nullable Object get(Field f, Object owner){
        try{
            return f.get(owner);
        }catch(Throwable t){
            return null;
        }
    }

    public static boolean set(Field f, Object owner, Object value){
        try{
            f.set(owner, value);
            return true;
        }catch(Throwable t){
            return false;
        }
    }

    public static @Nullable Object getPath(Object root, String path){
        String[] parts = path.split("\\.");
        Object cur = root;
        for(String part : parts){
            if(cur == null) return null;
            Field f = findField(cur.getClass(), part);
            if(f == null) return null;
            cur = get(f, cur);
        }
        return cur;
    }

    public static boolean setPath(Object root, String path, String text){
        return setPath(root, path, text, 0);
    }

    private static boolean setPath(Object root, String path, String text, int depth){
        String[] parts = path.split("\\.");
        Object cur = root;
        for(int i = 0; i < parts.length - 1; i++){
            if(cur == null) return false;
            Field f = findField(cur.getClass(), parts[i]);
            if(f == null) return false;
            cur = get(f, cur);
            if(cur == null) return false;
        }
        if(cur == null) return false;
        Field f = findField(cur.getClass(), parts[parts.length - 1]);
        if(f == null || Modifier.isFinal(f.getModifiers())) return false;
        Object parsed = deserialize(f.getType(), text, get(f, cur));
        if(parsed == INVALID) return false;
        return set(f, cur, parsed);
    }

    /* ------------------------------------------------------------------ */
    /* Value text conversion                                              */
    /* ------------------------------------------------------------------ */

    public static String serialize(Object value){
        if(value == null) return "none";
        if(value instanceof Color c) return colorHex(c, true);
        if(value instanceof Effect e){
            String n = effectName(e);
            return n == null ? "" : n;
        }
        if(value instanceof Sound s){
            String n = soundName(s);
            return n == null ? "" : n;
        }
        if(value instanceof MappableContent mc) return mc.name;
        if(value instanceof Enum<?> e) return e.name();
        if(value instanceof Float f) return trimFloat(f);
        if(value instanceof Double d) return trimFloat((float)(double)d);
        return String.valueOf(value);
    }

    private static String trimFloat(float f){
        if(Float.isNaN(f) || Float.isInfinite(f)) return "0";
        if(Math.abs(f - Math.round(f)) < 0.0001f) return String.valueOf(Math.round(f));
        String s = String.format(Locale.ROOT, "%.4f", f);
        while(s.contains(".") && (s.endsWith("0") || s.endsWith("."))) s = s.substring(0, s.length() - 1);
        return s;
    }

    public static Object deserialize(Class<?> type, String text, Object old){
        if(text == null) return INVALID;
        text = text.trim();
        try{
            if(type == boolean.class || type == Boolean.class){
                if("true".equalsIgnoreCase(text) || "1".equals(text) || "yes".equalsIgnoreCase(text)) return Boolean.TRUE;
                if("false".equalsIgnoreCase(text) || "0".equals(text) || "no".equalsIgnoreCase(text)) return Boolean.FALSE;
                return INVALID;
            }
            if(type == int.class || type == Integer.class) return Integer.parseInt(text);
            if(type == long.class || type == Long.class) return Long.parseLong(text);
            if(type == short.class || type == Short.class) return Short.parseShort(text);
            if(type == byte.class || type == Byte.class) return Byte.parseByte(text);
            if(type == float.class || type == Float.class) return Float.parseFloat(text);
            if(type == double.class || type == Double.class) return Double.parseDouble(text);
            if(type == char.class || type == Character.class) return text.isEmpty() ? INVALID : text.charAt(0);
            if(type == String.class) return text;
            if(type.isEnum()){
                Object[] values = type.getEnumConstants();
                for(Object v : values){
                    if(((Enum<?>)v).name().equalsIgnoreCase(text)) return v;
                }
                return INVALID;
            }
            if(type == Color.class) return parseColor(text, Color.white);
            if(Effect.class.isAssignableFrom(type)){
                if(text.isEmpty() || "none".equalsIgnoreCase(text)) return Fx.none;
                Effect e = effectByName(text);
                return e == null ? INVALID : e;
            }
            if(Sound.class.isAssignableFrom(type)){
                if(text.isEmpty() || "none".equalsIgnoreCase(text)) return Sounds.none;
                Sound s = soundByName(text);
                return s == null ? INVALID : s;
            }
            if(MappableContent.class.isAssignableFrom(type)){
                if(text.isEmpty() || "none".equalsIgnoreCase(text)) return null;
                MappableContent c = Vars.content.byName(text);
                return type.isInstance(c) ? c : INVALID;
            }
        }catch(Throwable ignored){
        }
        return INVALID;
    }

    public static String colorHex(Color c, boolean alpha){
        if(c == null) return alpha ? "ffffffff" : "ffffff";
        int r = (int)(Mathf.clamp(c.r, 0f, 1f) * 255f + 0.5f);
        int g = (int)(Mathf.clamp(c.g, 0f, 1f) * 255f + 0.5f);
        int b = (int)(Mathf.clamp(c.b, 0f, 1f) * 255f + 0.5f);
        int a = (int)(Mathf.clamp(c.a, 0f, 1f) * 255f + 0.5f);
        return String.format(Locale.ROOT, alpha ? "%02x%02x%02x%02x" : "%02x%02x%02x", r, g, b, a);
    }

    public static Color parseColor(String text, Color fallback){
        if(text == null) return fallback == null ? Color.white : fallback;
        String s = text.trim();
        if(s.startsWith("#")) s = s.substring(1);
        try{
            if(s.length() == 6 || s.length() == 8){
                int r = Integer.parseInt(s.substring(0, 2), 16);
                int g = Integer.parseInt(s.substring(2, 4), 16);
                int b = Integer.parseInt(s.substring(4, 6), 16);
                int a = s.length() == 8 ? Integer.parseInt(s.substring(6, 8), 16) : 255;
                return new Color(r / 255f, g / 255f, b / 255f, a / 255f);
            }
        }catch(Throwable ignored){
        }
        return fallback == null ? Color.white : fallback;
    }

    private static ObjectMap<Effect, String> effectToName;
    private static ObjectMap<String, Effect> nameToEffect;
    private static ObjectMap<Sound, String> soundToName;
    private static ObjectMap<String, Sound> nameToSound;

    private static void ensureEffects(){
        if(effectToName != null) return;
        effectToName = new ObjectMap<>();
        nameToEffect = new ObjectMap<>();
        for(Field f : Fx.class.getFields()){
            if(!Modifier.isStatic(f.getModifiers())) continue;
            if(!Effect.class.isAssignableFrom(f.getType())) continue;
            try{
                Object v = f.get(null);
                if(v instanceof Effect e){
                    if(!effectToName.containsKey(e)){
                        effectToName.put(e, f.getName());
                        nameToEffect.put(f.getName(), e);
                    }
                }
            }catch(Throwable ignored){
            }
        }
        try{
            registerEffect("dshMiningSpark", WorkshopEffects.MINING_SPARK);
            registerEffect("dshMiningRing", WorkshopEffects.MINING_RING);
        }catch(Throwable ignored){
        }
    }

    private static void registerEffect(String name, Effect effect){
        if(effect == null || effectToName.containsKey(effect)) return;
        effectToName.put(effect, name);
        nameToEffect.put(name, effect);
    }

    public static @Nullable Effect effectByName(String name){
        ensureEffects();
        Effect e = nameToEffect.get(name);
        if(e != null) return e;
        //"none" is a very common alias
        if("none".equalsIgnoreCase(name)) return Fx.none;
        return null;
    }

    public static @Nullable String effectName(Effect effect){
        ensureEffects();
        return effectToName.get(effect);
    }

    public static Seq<String> effectNames(){
        ensureEffects();
        Seq<String> out = new Seq<>();
        for(String n : nameToEffect.keys()) out.add(n);
        out.sort();
        return out;
    }

    private static void ensureSounds(){
        if(soundToName != null) return;
        soundToName = new ObjectMap<>();
        nameToSound = new ObjectMap<>();
        for(Field f : Sounds.class.getFields()){
            if(!Modifier.isStatic(f.getModifiers())) continue;
            if(!Sound.class.isAssignableFrom(f.getType())) continue;
            try{
                Object v = f.get(null);
                if(v instanceof Sound s){
                    if(!soundToName.containsKey(s)){
                        soundToName.put(s, f.getName());
                        nameToSound.put(f.getName(), s);
                    }
                }
            }catch(Throwable ignored){
            }
        }
    }

    public static @Nullable Sound soundByName(String name){
        ensureSounds();
        Sound s = nameToSound.get(name);
        if(s != null) return s;
        if("none".equalsIgnoreCase(name)) return Sounds.none;
        return null;
    }

    public static @Nullable String soundName(Sound sound){
        ensureSounds();
        return soundToName.get(sound);
    }

    public static Seq<String> soundNames(){
        ensureSounds();
        Seq<String> out = new Seq<>();
        for(String n : nameToSound.keys()) out.add(n);
        out.sort();
        return out;
    }

    /* ------------------------------------------------------------------ */
    /* Requirements                                                       */
    /* ------------------------------------------------------------------ */

    public static String requirementsText(ItemStack[] stacks){
        if(stacks == null || stacks.length == 0) return "";
        StringBuilder sb = new StringBuilder();
        for(ItemStack stack : stacks){
            if(stack == null || stack.item == null) continue;
            if(sb.length() > 0) sb.append(',');
            sb.append(stack.item.name).append(':').append(stack.amount);
        }
        return sb.toString();
    }

    public static ItemStack[] parseRequirements(String text){
        Seq<ItemStack> out = new Seq<>();
        if(text != null){
            for(String token : text.split("[,;\\s]+")){
                if(token.isEmpty()) continue;
                String[] parts = token.split(":");
                Item item = Vars.content.item(parts[0].trim());
                if(item == null) continue;
                int amount = 1;
                try{
                    if(parts.length > 1) amount = Math.max(1, Integer.parseInt(parts[1].trim()));
                }catch(Throwable ignored){
                }
                out.add(new ItemStack(item, amount));
            }
        }
        return out.toArray(ItemStack.class);
    }

    /* ------------------------------------------------------------------ */
    /* Deep copying (used for custom content created from a template)     */
    /* ------------------------------------------------------------------ */

    public static void copyFields(Object src, Object dst){
        if(src == null || dst == null) return;
        IdentityHashMap<Object, Object> seen = new IdentityHashMap<>();
        seen.put(src, dst);
        copyInto(src, dst, seen);
    }

    private static void copyInto(Object src, Object dst, IdentityHashMap<Object, Object> seen){
        Class<?> c = src.getClass();
        while(c != null && c != Object.class){
            for(Field f : c.getDeclaredFields()){
                int mod = f.getModifiers();
                if(Modifier.isStatic(mod) || Modifier.isFinal(mod) || f.isSynthetic()) continue;
                String n = f.getName();
                if(COPY_SKIP.contains(n)) continue;
                try{
                    f.setAccessible(true);
                    Object v = f.get(src);
                    if(v == null) continue;
                    Class<?> t = f.getType();
                    Object copy;
                    if(t.isPrimitive() || t == String.class || t.isEnum()
                        || (v instanceof Content && !(v instanceof BulletType))
                        || v instanceof Effect || v instanceof Sound
                        || v instanceof TextureRegion || v instanceof Pixmap || v instanceof Stats
                        || v instanceof CacheLayer || v instanceof Func || v instanceof Cons || v instanceof Prov){
                        copy = v;
                    }else if(v instanceof Consume){
                        //Consumer descriptors are immutable configuration objects
                        //shared with the template. A generic deep-copy of e.g.
                        //ConsumeLiquid constructs it through the protected no-arg
                        //constructor, leaving its final liquid field null and
                        //crashing Block.init (seen when importing Erekir's diffuse
                        //turret, whose coolant is a ConsumeLiquid).
                        copy = v;
                    }else if(v instanceof Color col){
                        copy = new Color(col);
                    }else{
                        copy = deepCopy(v, seen, 0);
                    }
                    if(copy != null || !t.isPrimitive()){
                        try{
                            f.set(dst, copy);
                        }catch(Throwable ignored){
                        }
                    }
                }catch(Throwable ignored){
                }
            }
            c = c.getSuperclass();
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Object deepCopy(Object v, IdentityHashMap<Object, Object> seen, int depth){
        if(v == null) return null;
        if(depth > 8) return v;
        Object old = seen.get(v);
        if(old != null) return old;

        if(v instanceof String || v instanceof Number || v instanceof Boolean || v instanceof Character || v instanceof Enum){
            return v;
        }
        if(v instanceof Color col) return new Color(col);
        if((v instanceof Content && !(v instanceof BulletType))
            || v instanceof Effect || v instanceof Sound || v instanceof TextureRegion
            || v instanceof Pixmap || v instanceof CacheLayer
            || v instanceof Func || v instanceof Cons || v instanceof Prov){
            return v;
        }
        if(v instanceof DrawBlock){
            //Drawers store loaded TextureRegions and animation state. Sharing a
            //template drawer means Block.load() on the custom copy re-resolves
            //regions using the custom name (usually missing -> error region)
            //and mutates the vanilla template drawer as well. Clone each
            //drawer so refreshTemplateRegions() can safely copy the template
            //regions onto the custom copy afterwards.
            DrawBlock copy = null;
            //Vanilla often creates anonymous drawer subclasses (for example
            //Blocks$265$1 extends DrawBlurSpin for turbine-condenser). Their
            //anonymous constructor has no matching no-arg form; instantiate the
            //first concrete DrawBlock superclass and copy all fields into it.
            for(Class<?> cls = v.getClass();
                cls != null && cls != Object.class && DrawBlock.class.isAssignableFrom(cls);
                cls = cls.getSuperclass()){
                try{
                    Constructor<?> ctor = cls.getDeclaredConstructor();
                    ctor.setAccessible(true);
                    copy = (DrawBlock)ctor.newInstance();
                    seen.put(v, copy);
                    copyInto(v, copy, seen);
                    break;
                }catch(NoSuchMethodException ignored){
                }catch(Throwable ignored){
                    copy = null;
                    break;
                }
            }
            if(copy != null){
                return copy;
            }
            return v;
        }
        if(v instanceof ShootPattern sp){
            //Several vanilla shoot patterns have no no-arg constructor
            //(ShootSpread, ShootHelix, ShootMulti, ShootSummon); the generic
            //constructor-based copy below would silently share the template's
            //pattern, so editing a copied turret's shoot settings mutated the
            //original vanilla turret.
            try{
                ShootPattern copy = sp.copy();
                seen.put(v, copy);
                copyInto(v, copy, seen);
                return copy;
            }catch(Throwable ignored){
            }
        }
        if(v instanceof BulletType b){
            BulletType copy = newBulletInstance(b);
            seen.put(v, copy);
            copyInto(b, copy, seen);
            CLONED_BULLETS.add(copy);
            return copy;
        }
        if(v instanceof Seq<?> seq){
            Seq copy = new Seq();
            seen.put(v, copy);
            for(Object o : seq) copy.add(deepCopy(o, seen, depth + 1));
            return copy;
        }
        if(v instanceof ObjectMap<?, ?> map){
            OrderedMap copy = new OrderedMap();
            seen.put(v, copy);
            for(ObjectMap.Entry e : map.entries()){
                Object k = deepCopy(e.key, seen, depth + 1);
                Object val = deepCopy(e.value, seen, depth + 1);
                copy.put(k, val);
            }
            return copy;
        }
        if(v instanceof ObjectSet<?> set){
            ObjectSet copy = new ObjectSet();
            seen.put(v, copy);
            for(Object o : set) copy.add(deepCopy(o, seen, depth + 1));
            return copy;
        }
        if(v.getClass().isArray()){
            int len = Array.getLength(v);
            Object copy = Array.newInstance(v.getClass().getComponentType(), len);
            seen.put(v, copy);
            for(int i = 0; i < len; i++){
                Array.set(copy, i, deepCopy(Array.get(v, i), seen, depth + 1));
            }
            return copy;
        }
        String n = v.getClass().getName();
        if(n.startsWith("mindustry.") || n.startsWith("arc.")){
            try{
                Constructor<?> ctor = v.getClass().getDeclaredConstructor();
                ctor.setAccessible(true);
                Object copy = ctor.newInstance();
                seen.put(v, copy);
                copyInto(v, copy, seen);
                return copy;
            }catch(Throwable ignored){
            }
        }
        return v;
    }

    public static BulletType newBulletInstance(BulletType src){
        if(src != null){
            for(Class<?> c = src.getClass(); c != null && c != Object.class; c = c.getSuperclass()){
                if(!BulletType.class.isAssignableFrom(c)) break;
                try{
                    Constructor<?> ctor = c.getDeclaredConstructor();
                    ctor.setAccessible(true);
                    return (BulletType)ctor.newInstance();
                }catch(Throwable ignored){
                }
            }
        }
        return new BasicBulletType();
    }

    public static BulletType cloneBullet(BulletType src){
        if(src == null) return null;
        IdentityHashMap<Object, Object> seen = new IdentityHashMap<>();
        return (BulletType)deepCopy(src, seen, 0);
    }

    /** Copies a single field value from one object to another (used for live edits). */
    public static boolean copyFieldByName(Object src, Object dst, String name){
        Field sf = findField(src.getClass(), name);
        Field df = findField(dst.getClass(), name);
        if(sf == null || df == null) return false;
        Object v = get(sf, src);
        if(v instanceof BulletType b) v = cloneBullet(b);
        else if(v instanceof Color c) v = new Color(c);
        return set(df, dst, v);
    }

    public static boolean isBulletFieldType(Class<?> t){
        return BulletType.class.isAssignableFrom(t);
    }
}
