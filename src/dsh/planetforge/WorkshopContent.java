package dsh.planetforge;

import arc.files.Fi;
import arc.Core;
import arc.graphics.Color;
import arc.graphics.Pixmap;
import arc.graphics.Texture;
import arc.graphics.g2d.TextureRegion;
import arc.graphics.g2d.Draw;
import arc.scene.style.Drawable;
import arc.struct.*;
import arc.util.Log;
import arc.util.Nullable;
import arc.util.Strings;
import arc.util.Time;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.content.Bullets;
import mindustry.content.Fx;
import mindustry.content.Items;
import mindustry.content.Liquids;
import mindustry.content.Planets;
import mindustry.content.StatusEffects;
import mindustry.content.UnitTypes;
import mindustry.content.Weathers;
import mindustry.ctype.Content;
import mindustry.ctype.MappableContent;
import mindustry.ctype.UnlockableContent;
import mindustry.entities.bullet.BasicBulletType;
import mindustry.entities.bullet.BulletType;
import mindustry.entities.bullet.ContinuousLaserBulletType;
import mindustry.entities.bullet.LaserBulletType;
import mindustry.entities.bullet.PointLaserBulletType;
import mindustry.entities.pattern.ShootAlternate;
import mindustry.entities.pattern.ShootBarrel;
import mindustry.entities.pattern.ShootPattern;
import mindustry.game.Rules;
import mindustry.io.JsonIO;
import mindustry.mod.Mod;
import mindustry.mod.Mods.LoadedMod;
import mindustry.type.Category;
import mindustry.gen.Icon;
import mindustry.graphics.Pal;
import mindustry.type.Item;
import mindustry.type.ItemSeq;
import mindustry.type.ItemStack;
import mindustry.type.LiquidStack;
import mindustry.type.Liquid;
import mindustry.type.Planet;
import mindustry.type.Sector;
import mindustry.type.StatusEffect;
import mindustry.type.UnitType;
import mindustry.type.Weapon;
import mindustry.type.weather.ParticleWeather;
import mindustry.world.Block;
import mindustry.world.consumers.Consume;
import mindustry.world.consumers.ConsumeCoolant;
import mindustry.world.consumers.ConsumeItemFilter;
import mindustry.world.consumers.ConsumeLiquid;
import mindustry.world.consumers.ConsumeLiquidBase;
import mindustry.world.consumers.ConsumeLiquidFilter;
import mindustry.world.consumers.ConsumeItems;
import mindustry.world.consumers.ConsumeLiquids;
import mindustry.world.consumers.ConsumeItemDynamic;
import mindustry.world.blocks.units.UnitFactory;
import mindustry.type.UnitType;
import mindustry.world.consumers.ConsumePower;
import mindustry.world.blocks.defense.Wall;
import mindustry.world.blocks.defense.turrets.ItemTurret;
import mindustry.world.blocks.defense.turrets.LiquidTurret;
import mindustry.world.blocks.defense.turrets.ContinuousLiquidTurret;
import mindustry.world.blocks.defense.turrets.Turret;
import mindustry.world.draw.DrawTurret;
import mindustry.world.blocks.production.BeamDrill;
import mindustry.world.blocks.production.Pump;
import mindustry.world.blocks.production.SolidPump;
import mindustry.world.blocks.production.WallCrafter;
import mindustry.world.blocks.distribution.Conveyor;
import mindustry.world.blocks.distribution.StackConveyor;
import mindustry.world.blocks.distribution.OverflowGate;
import mindustry.world.blocks.distribution.ItemBridge;
import mindustry.world.blocks.distribution.BufferedItemBridge;
import mindustry.world.blocks.distribution.Junction;
import mindustry.world.blocks.liquid.Conduit;
import mindustry.world.blocks.liquid.LiquidRouter;
import mindustry.world.blocks.liquid.LiquidJunction;
import mindustry.world.blocks.liquid.LiquidBridge;
import mindustry.world.blocks.power.PowerNode;
import mindustry.world.blocks.production.Drill;
import mindustry.world.blocks.production.GenericCrafter;
import mindustry.world.blocks.storage.StorageBlock;
import mindustry.world.blocks.units.UnitFactory;
import mindustry.world.meta.BlockGroup;
import mindustry.world.meta.BuildVisibility;
import mindustry.world.blocks.power.PowerGenerator;
import mindustry.world.draw.DrawBlock;
import mindustry.world.draw.DrawMulti;
import mindustry.ui.dialogs.LaunchLoadoutDialog;
import mindustry.ui.Bar;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;

import static mindustry.Vars.*;

/**
 * Persistent, mod-compatible custom content registry for the workshop.
 *
 * Startup path: read workshop.json in loadContent(), create custom content from
 * templates, apply saved overrides before content.init() so init-derived values
 * are correct.  A second pass after ClientLoadEvent catches content added by other
 * mods that were loaded after this mod.  Edits made in the UI are applied live to
 * the running objects and written back to workshop.json.
 */
public class WorkshopContent{
    public static final String KIND_BLOCK = "block";
    public static final String KIND_UNIT = "unit";
    public static final String KIND_STATUS = "status";
    public static final String KIND_WEATHER = "weather";
    public static final String KIND_ITEM = "item";
    public static final String KIND_LIQUID = "liquid";

    public static final String[] KINDS = {KIND_BLOCK, KIND_UNIT, KIND_STATUS, KIND_WEATHER, KIND_ITEM, KIND_LIQUID};
    public static final String[] BLOCK_CATEGORIES = {"turret", "drill", "conveyor", "liquid", "power", "defense", "factory", "unitfactory", "other"};
    public static final String[] BLOCK_CATEGORY_NAMES = {"炮塔", "钻机", "物品传送带", "液体传送管道", "电力", "防御", "工厂", "兵种", "功能"};

    public static class Def{
        public String kind = "";
        /** Internal (unprefixed) name used when creating the content. */
        public String id = "";
        /** Existing content name this custom item was copied from. */
        public String template = "";
        public String displayName = "";
        /** True for a blank turret (not copied from a template). */
        public boolean blank = false;
        public String blankCategory = "";
        /** Workshop category key for blocks pinned to a user-defined build category. */
        public String customCategory = "";
        /** Native block category key remembered so a custom assignment can be undone. */
        public String nativeCategory = "";
        /** Last time this custom content was modified, for the list display. */
        public long modifiedAt = 0L;
        /** New hierarchical turret visual/animation data (replaces legacy Visual for turrets). */
        public TurretVisualData turretVisual;
        /** Phase-based drill texture animation (idle / running / release). */
        public DrillVisualData drillVisual;
        /** Optional conveyor texture animation. */
        public ConveyorVisualData conveyorVisual;
        /** Per-region static texture overrides for item blocks / item bridges. */
        public BlockTextureData blockTextures;
        /** Per-connection shell textures for custom fluid conduits. */
        public ConduitVisualData conduitVisual;
        /** Multiple generator fuel entries with per-type power/consumption. */
        public Seq<GeneratorFuel> generatorFuels = new Seq<>();
        /** Terrain placement / efficiency rules. */
        public Seq<TerrainRule> terrainRules = new Seq<>();
        /** Layered generator texture animation (drill-style editor/data). */
        public DrillVisualData generatorVisual;
        /** Editable GenericCrafter input/output items and liquids. */
        public FactoryIoData factoryIo;
        /** Conveyor uses the stacked-conveyor transport mode. */
        public boolean stackConveyor;
        /** Capacity saved before enabling stacked mode. */
        public int preStackItemCapacity = -1;
        /** Explicit drill mode: "", "ground", "wall" or "pump". Empty = infer from class. */
        public String drillMode = "";
        /** Output liquid override for Pump-based blocks (empty = native terrain/template result). */
        public String pumpResult = "";
        /** Per-liquid input/boost settings for drill-like blocks. */
        public Seq<DrillLiquidRate> drillLiquids = new Seq<>();
        /** Per-liquid extraction targets and rate multipliers for pumps. */
        public Seq<PumpLiquidRate> pumpLiquids = new Seq<>();
        /** Optional imported turret icon PNG stored in workshop-textures. */
        public String icon = "";
        /** StatusEffect affinities / opposites (content names), null = template defaults. */
        public Seq<String> statusAffinities;
        public Seq<String> statusOpposites;
        /** Per-affinity reaction handlers (damage / effect / result timing). */
        public Seq<StatusReaction> statusReactions;
        /** Imported particle-weather texture filename. */
        public String weatherTexture = "";
    }

    public static class DrillLiquidRate{
        public String liquid = "";
        /** Liquid consumed per second. */
        public float consume = 0.36f;
        /** Mining-speed multiplier when this liquid is active. */
        public float boost = 1f;

        public DrillLiquidRate copy(){
            DrillLiquidRate d = new DrillLiquidRate();
            d.liquid = liquid;
            d.consume = consume;
            d.boost = boost;
            return d;
        }
    }

    public static class PumpLiquidRate{
        public String liquid = "";
        /** Multiplier of the block's native pumpAmount. */
        public float rate = 1f;

        public PumpLiquidRate copy(){
            PumpLiquidRate p = new PumpLiquidRate();
            p.liquid = liquid;
            p.rate = rate;
            return p;
        }
    }

    public static class Visual{
        /** Replacement texture for one template part / common turret region. */
        public static class PartTexture{
            public String key = "";
            public String texture = "";
        }

        public static class TextureLayer{
            /** barrel, decor or liquid */
            public String target = "decor";
            public String texture = "";
            public int frames = 1;
            public int columns = 1;
            /** Per-layer position / scale / animation (replaces the old shared settings). */
            public float offsetX = 0f, offsetY = 0f;
            public float scale = 1f;
            public float animSpeed = 8f;
            public boolean loop = true;
            public boolean fireSync = false;
            /** Barrel layers only: which recoil slot (alternating barrel) this layer belongs to. -1 = turret-wide recoil. */
            public int recoilIndex = -1;
        }

        public String kind = "";
        public String target = "";
        public String baseTexture = "";
        public String barrelTexture = "";
        public float baseOffsetX = 0f, baseOffsetY = 0f;
        public float barrelOffsetX = 0f, barrelOffsetY = 0f;
        /** Per-texture scale multipliers; the legacy `scale` still multiplies everything. */
        public float baseScale = 1f, barrelScale = 1f;
        /** Base texture animation (only used when a custom base texture is imported). */
        public int baseFrames = 1, baseColumns = 1;
        public float baseAnimSpeed = 8f;
        public boolean baseLoop = true, baseFireSync = false;
        /** Per-part replacement textures (template parts / common turret regions). */
        public PartTexture[] partTextures = {};
        public float scale = 1f;
        /** Animation speed in frames per second. */
        public float animSpeed = 8f;
        public int frames = 1;
        public int columns = 1;
        public boolean loop = true;
        public boolean fireSync = false;
        /** Extra turret texture layers, listed top-to-bottom. */
        public TextureLayer[] layers = {};
    }

    public static class Override{
        public String kind = "";
        public String target = "";
        public String[] keys = {};
        public String[] values = {};
    }

    public static class Store{
        public int version = 1;
        public Def[] custom = {};
        public Visual[] visuals = {};
        public Override[] overrides = {};
        public BuildCategories.Def[] buildCategories = {};
        /** Preferred simulation viewport width (UI units); 0 = default. */
        public float simWindowWidth = 0f;
    }

    public static Store store = new Store();
    public static Mod modInstance;
    public static @Nullable Fi file;
    public static boolean runtimeReady;
    public static String lastError = "";
    public static boolean dirty;

    public static final Seq<Def> defs = new Seq<>();
    public static final ObjectMap<String, Def> defByKey = new ObjectMap<>();
    /** kind:contentName -> newly created Content */
    public static final ObjectMap<String, Content> customContent = new ObjectMap<>();
    /** new Content -> template Content */
    public static final ObjectMap<Content, Content> templates = new ObjectMap<>();
    private static final ObjectMap<String, BulletType> powerAmmos = new ObjectMap<>();
    public static final Seq<Visual> visuals = new Seq<>();
    public static final ObjectMap<String, Visual> visualByKey = new ObjectMap<>();
    public static final ObjectMap<String, ObjectMap<String, String>> overrides = new ObjectMap<>();
    public static final ObjectSet<String> appliedOverrides = new ObjectSet<>();
    private static final ObjectSet<String> resolvedVisually = new ObjectSet<>();
    private static final Seq<Def> pendingDefs = new Seq<>();
    private static boolean contentLoadedOnce;
    private static boolean lateLoad;

    public static void beginLateLoad(){
        lateLoad = true;
    }

    public static void endLateLoad(){
        lateLoad = false;
    }

    public static String key(String kind, String name){
        return kind + ":" + name;
    }

    public static String defKey(Def d){
        return key(d.kind, d.id);
    }

    public static String contentKey(Content c){
        return key(kindOf(c), nameOf(c));
    }

    public static String nameOf(Content c){
        if(c == null) return "";
        if(c instanceof MappableContent m) return m.name;
        return String.valueOf(c);
    }

    public static String locName(Content c){
        if(c instanceof UnlockableContent u && u.localizedName != null) return u.localizedName;
        return nameOf(c);
    }

    public static String kindName(String kind){
        switch(kind){
            case KIND_BLOCK: return "建筑";
            case KIND_UNIT: return "兵种";
            case KIND_STATUS: return "状态";
            case KIND_WEATHER: return "天气";
            case KIND_ITEM: return "物资";
            case KIND_LIQUID: return "液体";
            default: return kind;
        }
    }

    public static String kindOf(Content c){
        if(c instanceof Block) return KIND_BLOCK;
        if(c instanceof UnitType) return KIND_UNIT;
        if(c instanceof StatusEffect) return KIND_STATUS;
        if(c instanceof mindustry.type.Weather) return KIND_WEATHER;
        if(c instanceof Item) return KIND_ITEM;
        if(c instanceof Liquid) return KIND_LIQUID;
        return "";
    }

    public static @Nullable Content findContent(String kind, String name){
        if(name == null || name.isEmpty()) return null;
        switch(kind){
            case KIND_BLOCK: return content.block(name);
            case KIND_UNIT: return content.unit(name);
            case KIND_STATUS: return content.statusEffect(name);
            case KIND_WEATHER: return content.weather(name);
            case KIND_ITEM: return content.item(name);
            case KIND_LIQUID: return content.liquid(name);
        }
        return null;
    }

    public static @Nullable Content templateOf(Content c){
        return templates.get(c);
    }

    /** Raw override map for a custom content item (read-only usage expected). */
    public static @Nullable ObjectMap<String, String> overridesOf(Content c){
        return c == null ? null : overrides.get(contentKey(c));
    }

    public static boolean isCustom(Content c){
        if(c == null) return false;
        if(templates.containsKey(c)) return true;
        for(Content cc : customContent.values()){
            if(cc == c) return true;
        }
        return false;
    }

    /** Single-item blocks and item bridges are placed without scroll-wheel rotation. */
    public static boolean isNonRotatingItemTransport(Content c){
        return c instanceof ItemBridge || c instanceof OverflowGate;
    }

    public static void enforceNoScrollRotation(Content c){
        if(c instanceof Block b && isNonRotatingItemTransport(c)){
            b.rotate = false;
        }
    }

    public static Seq<GeneratorFuel> generatorFuels(Content c){
        Seq<GeneratorFuel> out = new Seq<>();
        Def d = defOf(c);
        if(d != null && d.generatorFuels != null){
            for(GeneratorFuel f : d.generatorFuels) out.add(f.copy());
        }
        return out;
    }

    public static Seq<TerrainRule> terrainRules(Content c){
        Seq<TerrainRule> out = new Seq<>();
        Def d = defOf(c);
        if(d != null && d.terrainRules != null){
            for(TerrainRule r : d.terrainRules) out.add(r.copy());
        }
        return out;
    }

    public static void setTerrainRules(Content c, Seq<TerrainRule> list){
        Def d = defOf(c);
        if(d == null) return;
        d.terrainRules = new Seq<>();
        if(list != null) for(TerrainRule r : list) d.terrainRules.add(r.copy());
        d.modifiedAt = System.currentTimeMillis();
        dirty = true;
        save();
        applyGeneratorConfig(c);
    }

    public static void setGeneratorFuels(Content c, Seq<GeneratorFuel> list){
        Def d = defOf(c);
        if(d == null) return;
        d.generatorFuels = new Seq<>();
        if(list != null) for(GeneratorFuel f : list) d.generatorFuels.add(f.copy());
        d.modifiedAt = System.currentTimeMillis();
        dirty = true;
        save();
        applyGeneratorConfig(c);
    }

    public static void applyGeneratorConfig(Content c){
        if(!(c instanceof WorkshopGenerator g)) return;
        Def d = defOf(c);
        if(d != null){
            if(d.generatorFuels == null) d.generatorFuels = new Seq<>();
            if(d.generatorFuels.size == 0){
                if(!empty(g.fuelItem)){
                    GeneratorFuel f = new GeneratorFuel();
                    f.kind = "item"; f.fuel = g.fuelItem;
                    f.amount = Math.max(1, g.fuelItemAmount);
                    f.duration = Math.max(1f, g.itemDuration);
                    f.power = Math.max(0f, g.powerProduction);
                    d.generatorFuels.add(f);
                }
                if(!empty(g.fuelLiquid)){
                    GeneratorFuel f = new GeneratorFuel();
                    f.kind = "liquid"; f.fuel = g.fuelLiquid;
                    f.amount = Math.max(0.001f, g.fuelLiquidAmount);
                    f.duration = Math.max(1f, g.itemDuration);
                    f.power = Math.max(0f, g.powerProduction);
                    d.generatorFuels.add(f);
                }
            }
        }
        g.fuels = new Seq<>();
        if(d != null && d.generatorFuels != null){
            for(GeneratorFuel f : d.generatorFuels) g.fuels.add(f.copy());
        }
        g.terrainRules = new Seq<>();
        if(d != null && d.terrainRules != null){
            for(TerrainRule r : d.terrainRules) g.terrainRules.add(r.copy());
        }
        g.removeConsumers(cons -> cons instanceof mindustry.world.consumers.ConsumeItems
            || cons instanceof ConsumeLiquidBase
            || cons instanceof mindustry.world.consumers.ConsumeLiquids
            || cons instanceof ConsumePower);
        if(g.startPower > 0f) g.consumePower(g.startPower);
        g.consumesPower = g.startPower > 0f;
        g.filterItem = null;
        g.filterLiquid = null;
        g.reinitializeConsumers();
        g.itemFilter = new boolean[content.items().size];
        g.liquidFilter = new boolean[content.liquids().size];
        g.hasItems = false;
        g.hasLiquids = false;
        if(!g.solarMode){
            for(GeneratorFuel f : g.fuels){
                if("liquid".equals(f.kind)){
                    Content lc = content.byName(f.fuel);
                    if(lc instanceof Liquid liquid && !liquid.removed){
                        g.liquidFilter[liquid.id] = true;
                        g.hasLiquids = true;
                        g.liquidCapacity = Math.max(g.liquidCapacity, 50f);
                    }
                }else{
                    Content ic = content.byName(f.fuel);
                    if(ic instanceof Item item && !item.removed){
                        g.itemFilter[item.id] = true;
                        g.hasItems = true;
                    }
                }
            }
        }
        g.acceptsItems = g.hasItems;
    }

    public static void applyPowerJointConfig(Content c){
        if(!(c instanceof WorkshopPowerJoint p)) return;
        p.drawRange = p.autolink;
        boolean store = p.storePower && p.storageCapacity > 0f;
        p.consumesPower = store;
        p.outputsPower = store;
        p.consPower = store ? new ConsumePower(0f, p.storageCapacity, true) : null;
    }

    public static @Nullable Def defOf(Content c){
        if(c == null) return null;
        Def direct = defByKey.get(key(kindOf(c), nameOf(c)));
        if(direct != null && customContent.get(key(direct.kind, contentNameFor(direct))) == c){
            return direct;
        }
        for(Def d : defs){
            if(kindOf(c).equals(d.kind)){
                Content cc = customContent.get(key(d.kind, contentNameFor(d)));
                if(cc == c) return d;
            }
        }
        return null;
    }

    public static @Nullable String modPrefix(){
        try{
            LoadedMod lm = mods.getMod(PlanetForgeMod.class);
            if(lm != null) return lm.name;
        }catch(Throwable ignored){
        }
        return PlanetForgeMod.MOD_NAME;
    }

    /* ------------------------------------------------------------------ */
    /* Load / save                                                        */
    /* ------------------------------------------------------------------ */

    public static void load(Mod mod){
        modInstance = mod;
        try{
            file = mods.getConfigFolder(mod).child("workshop.json");
        }catch(Throwable t){
            Log.err("[dsh-planet] workshop: cannot resolve config folder", t);
            file = null;
        }
        if(file != null && file.exists()){
            try{
                Store s = JsonIO.read(Store.class, file.readString());
                if(s != null) store = s;
            }catch(Throwable t){
                Log.err("[dsh-planet] workshop: failed to read workshop.json", t);
            }
        }
        normalizeStore();
    }

    private static void normalizeStore(){
        if(store == null) store = new Store();
        if(store.custom == null) store.custom = new Def[0];
        if(store.visuals == null) store.visuals = new Visual[0];
        if(store.overrides == null) store.overrides = new Override[0];
        if(store.buildCategories == null) store.buildCategories = new BuildCategories.Def[0];
        BuildCategories.load(store.buildCategories);

        defs.clear();
        defByKey.clear();
        long fallbackModified = 0L;
        try{
            if(file != null && file.exists()) fallbackModified = file.lastModified();
        }catch(Throwable ignored){
        }
        for(Def d : store.custom){
            if(d == null || d.kind == null || d.id == null) continue;
            if(d.kind.isEmpty() || d.id.isEmpty()) continue;
            if(defByKey.containsKey(defKey(d))) continue;
            if(d.modifiedAt <= 0L) d.modifiedAt = fallbackModified;
            defs.add(d);
            defByKey.put(defKey(d), d);
        }

        visuals.clear();
        visualByKey.clear();
        for(Visual v : store.visuals){
            if(v == null || v.kind == null || v.target == null) continue;
            if(v.kind.isEmpty() || v.target.isEmpty()) continue;
            visuals.add(v);
            visualByKey.put(key(v.kind, v.target), v);
        }

        //Version 2: old extra layers shared base/barrel offsets and the global animation
        //speed. Copy those values into each layer once so existing saved visuals keep
        //their old appearance after every texture became independently adjustable.
        if(store.version < 2){
            for(Visual v : visuals){
                if(v.layers == null) continue;
                for(Visual.TextureLayer layer : v.layers){
                    if(layer == null) continue;
                    boolean barrelLayer = "barrel".equals(layer.target);
                    if(layer.offsetX == 0f && layer.offsetY == 0f){
                        layer.offsetX = barrelLayer ? v.barrelOffsetX : v.baseOffsetX;
                        layer.offsetY = barrelLayer ? v.barrelOffsetY : v.baseOffsetY;
                    }
                    layer.animSpeed = v.animSpeed > 0f ? v.animSpeed : 8f;
                    layer.loop = true;
                    layer.fireSync = false;
                    if(layer.scale <= 0.01f) layer.scale = 1f;
                }
            }
            store.version = 2;
            dirty = true;
        }

        overrides.clear();
        for(Override o : store.overrides){
            if(o == null || o.kind == null || o.target == null) continue;
            ObjectMap<String, String> map = new OrderedMap<>();
            if(o.keys != null && o.values != null){
                int n = Math.min(o.keys.length, o.values.length);
                for(int i = 0; i < n; i++){
                    if(o.keys[i] == null) continue;
                    map.put(o.keys[i], o.values[i] == null ? "" : o.values[i]);
                }
            }
            overrides.put(key(o.kind, o.target), map);
        }
    }

    public static void save(){
        try{
            if(file == null) return;
            store.custom = defs.toArray(Def.class);
            store.visuals = visuals.toArray(Visual.class);
            store.buildCategories = BuildCategories.toArray();
            Seq<Override> os = new Seq<>();
            for(var entry : overrides.entries()){
                String k = entry.key;
                int idx = k.indexOf(':');
                if(idx < 0) continue;
                Override o = new Override();
                o.kind = k.substring(0, idx);
                o.target = k.substring(idx + 1);
                ObjectMap<String, String> map = entry.value;
                Seq<String> keys = new Seq<>();
                Seq<String> values = new Seq<>();
                for(var e : map.entries()){
                    keys.add(e.key);
                    values.add(e.value);
                }
                o.keys = keys.toArray(String.class);
                o.values = values.toArray(String.class);
                os.add(o);
            }
            store.overrides = os.toArray(Override.class);
            file.parent().mkdirs();
            file.writeString(JsonIO.write(store));
            dirty = false;
        }catch(Throwable t){
            Log.err("[dsh-planet] workshop: save failed", t);
            lastError = "保存失败：" + Strings.getFinalMessage(t);
        }
    }

    /** Startup content creation. Call from Mod.loadContent(). */
    public static void loadContent(Mod mod){
        if(contentLoadedOnce){
            applyPendingOverrides();
            return;
        }
        contentLoadedOnce = true;
        pendingDefs.clear();
        load(mod);
        for(Def d : defs){
            try{
                Content template = findContent(d.kind, d.template);
                if(d.blank){
                    createBlankDefNow(d, lateLoad);
                    continue;
                }
                if(template == null && d.template != null && !d.template.isEmpty()){
                    //The template may belong to a mod that is loaded after this one.
                    pendingDefs.add(d);
                    continue;
                }
                createDefNow(d, template, lateLoad);
            }catch(Throwable t){
                Log.err("[dsh-planet] workshop: failed to load custom @ (@): @", d.id, d.kind, t);
            }
        }
        applyPendingOverrides();
    }

    private static void createDefNow(Def d, @Nullable Content template, boolean runtime){
        Content c = newContent(d.kind, d.id, template);
        if(c == null){
            Log.err("[dsh-planet] workshop: cannot create @ (@)", d.id, d.kind);
            return;
        }
        initCustom(c, template, d);
        customContent.put(key(d.kind, nameOf(c)), c);
        if(template != null) templates.put(c, template);
        if(runtime){
            applyOverridesFor(c);
            if(c instanceof Block b) applyStoredCategory(b, d);
            try{
                registerRuntime(c, template);
            }catch(Throwable t){
                Log.err("[dsh-planet] workshop: deferred registration failed for " + d.id, t);
            }
        }
    }

    private static void createBlankDefNow(Def d, boolean runtime){
        Content c;
        try{
            c = newBlankContent(d);
        }catch(Throwable t){
            Log.err("[dsh-planet] workshop: blank content creation failed for @", d.id, t);
            c = null;
        }
        if(c == null) return;
        initCustom(c, null, d);
        Content visualTemplate = blankVisualTemplate(d);
        if(visualTemplate != null) templates.put(c, visualTemplate);
        customContent.put(key(d.kind, nameOf(c)), c);
        if(runtime){
            applyOverridesFor(c);
            if(c instanceof Block b) applyStoredCategory(b, d);
            try{
                registerRuntime(c, visualTemplate);
            }catch(Throwable t){
                Log.err("[dsh-planet] workshop: blank registration failed for " + d.id, t);
            }
        }
    }

    private static void applyOverridesFor(Content c){
        if(c == null) return;
        String k = key(kindOf(c), nameOf(c));
        ObjectMap<String, String> map = overrides.get(k);
        if(map != null){
            applyOverrideMap(c, map);
            appliedOverrides.add(k);
        }
    }

    private static @Nullable Content blankVisualTemplate(Def d){
        if(KIND_BLOCK.equals(d.kind)){
            switch(d.blankCategory == null ? "" : d.blankCategory){
                //New turrets deliberately do not borrow a vanilla turret as
                //their visual/functional template. Turret visuals will be
                //rebuilt in the planned new visual system.
                case "turret": return null;
                case "drill": return Blocks.mechanicalDrill;
                case "conveyor": return Blocks.conveyor;
                case "itemblock": return Blocks.overflowGate;
                case "itembridge": return Blocks.itemBridge;
                case "itemjunction": return Blocks.junction;
                case "powergenerator": return Blocks.combustionGenerator;
                case "powerjoint": return Blocks.powerNode;
                case "liquid": return Blocks.conduit;
                case "liquidblock": return Blocks.liquidRouter;
                case "liquidjunction": return Blocks.liquidJunction;
                case "liquidbridge": return Blocks.bridgeConduit;
                case "power": return Blocks.powerNode;
                case "defense": return Blocks.copperWall;
                case "factory": return Blocks.graphitePress;
                case "unitfactory": return Blocks.groundFactory;
                default: return Blocks.container;
            }
        }
        switch(d.kind){
            case KIND_UNIT: return UnitTypes.dagger;
            case KIND_STATUS: return StatusEffects.none;
            case KIND_WEATHER: return Weathers.rain;
            case KIND_ITEM: return Items.copper;
            case KIND_LIQUID: return Liquids.water;
        }
        return null;
    }

    private static void finishNewBullet(BulletType bullet){
        if(bullet == null) return;
        if(runtimeReady){
            try{
                bullet.init();
                bullet.load();
            }catch(Throwable ignored){
            }
        }
    }

    private static ItemStack[] blankCost(int copper){
        return new ItemStack[]{new ItemStack(Items.copper, copper)};
    }

    private static ItemTurret blankTurret(String id){
        ItemTurret t = new ItemTurret(id);
        //Every brand-new turret starts from Duo's complete configuration
        //(stats, size, requirements, shoot pattern, targeting, etc.).  The
        //texture/animation, ammo list and coolant consumers are cleared below
        //so it still starts visually blank and without ammo/coolant.
        try{
            WorkshopProps.copyFields(Blocks.duo, t);
            copyTemplateConsumers(Blocks.duo, t);
        }catch(Throwable ex){
            Log.err("[dsh-planet] workshop: copying Duo defaults to blank turret failed", ex);
        }
        clearBlockConsumers(t);
        t.coolant = null;
        if(t.ammoTypes != null) t.ammoTypes.clear();
        //No inherited textures or procedural animations: use a plain drawer and
        //empty regions; the generic placeholder icon is installed on load.
        t.drawer = new DrawTurret();
        t.region = new TextureRegion();
        t.fullIcon = new TextureRegion();
        t.uiIcon = new TextureRegion();
        t.category = Category.turret;
        t.buildVisibility = BuildVisibility.shown;
        return t;
    }

    private static void clearBlockConsumers(Block b){
        try{
            Field f = WorkshopProps.findField(Block.class, "consumeBuilder");
            if(f != null){
                f.setAccessible(true);
                f.set(b, new Seq<Consume>());
            }
        }catch(Throwable t){
            Log.err("[dsh-planet] workshop: could not clear blank turret consumers", t);
        }
    }

    private static @Nullable Content newBlankContent(Def d) throws Exception{
        String id = d.id;
        if(KIND_BLOCK.equals(d.kind)){
            Block b;
            switch(d.blankCategory == null ? "" : d.blankCategory){
                case "turret":
                    b = blankTurret(id);
                    break;
                case "drill": {
                    Drill drill = new Drill(id);
                    drill.size = 2;
                    drill.health = 160;
                    drill.armor = 0;
                    drill.buildTime = 80;
                    drill.requirements = blankCost(20);
                    drill.drillTime = 300f;
                    drill.tier = 2;
                    drill.hardnessDrillMultiplier = 50f;
                    drill.rotateSpeed = 2f;
                    drill.category = Category.production;
                    drill.buildVisibility = BuildVisibility.shown;
                    b = drill;
                    break;
                }
                case "conveyor": {
                    Conveyor c = new WorkshopConveyorBlock(id);
                    c.size = 1;
                    c.health = 45;
                    c.buildTime = 20;
                    c.requirements = blankCost(1);
                    c.speed = 0.03f;
                    c.category = Category.distribution;
                    c.buildVisibility = BuildVisibility.shown;
                    b = c;
                    break;
                }
                case "itemblock": {
                    OverflowGate gate = new OverflowGate(id);
                    gate.size = 1;
                    gate.health = 45;
                    gate.buildTime = 20;
                    gate.requirements = blankCost(1);
                    gate.speed = 0.03f;
                    gate.rotate = false;
                    gate.category = Category.distribution;
                    gate.buildVisibility = BuildVisibility.shown;
                    b = gate;
                    break;
                }
                case "itembridge": {
                    BufferedItemBridge bridge = new BufferedItemBridge(id);
                    bridge.size = 1;
                    bridge.health = 45;
                    bridge.buildTime = 30;
                    bridge.requirements = blankCost(5);
                    bridge.range = 4;
                    bridge.speed = 74f;
                    bridge.bufferCapacity = 14;
                    bridge.rotate = false;
                    bridge.category = Category.distribution;
                    bridge.buildVisibility = BuildVisibility.shown;
                    b = bridge;
                    break;
                }
                case "itemjunction": {
                    Junction junction = new Junction(id);
                    junction.size = 1;
                    junction.health = 45;
                    junction.buildTime = 20;
                    junction.requirements = blankCost(3);
                    junction.speed = 26f;
                    junction.capacity = 6;
                    junction.displayedSpeed = 13f;
                    junction.rotate = false;
                    junction.category = Category.distribution;
                    junction.buildVisibility = BuildVisibility.shown;
                    b = junction;
                    break;
                }
                case "powergenerator": {
                    WorkshopGenerator g = new WorkshopGenerator(id);
                    g.size = 2;
                    g.health = 160;
                    g.buildTime = 80;
                    g.requirements = blankCost(30);
                    g.powerProduction = 60f;
                    g.itemDuration = 120f;
                    g.itemCapacity = 10;
                    g.liquidCapacity = 50f;
                    g.fuelItem = "coal";
                    g.fuelItemAmount = 1;
                    g.fuelLiquid = "";
                    g.fuelLiquidAmount = 0.1f;
                    g.solarMode = false;
                    g.solarMinPower = 0f;
                    g.itemFullEfficiency = false;
                    g.startTime = 0f;
                    g.startPower = 0f;
                    g.category = Category.power;
                    g.buildVisibility = BuildVisibility.shown;
                    b = g;
                    break;
                }
                case "powerjoint": {
                    WorkshopPowerJoint p = new WorkshopPowerJoint(id);
                    p.size = 1;
                    p.health = 50;
                    p.buildTime = 30;
                    p.requirements = blankCost(3);
                    p.laserRange = 6f;
                    p.maxNodes = 3;
                    p.autolink = true;
                    p.storePower = false;
                    p.storageCapacity = 4000f;
                    p.category = Category.power;
                    p.buildVisibility = BuildVisibility.shown;
                    b = p;
                    break;
                }
                case "liquid": {
                    Conduit c = new Conduit(id);
                    c.size = 1;
                    c.health = 45;
                    c.buildTime = 20;
                    c.requirements = blankCost(1);
                    c.liquidCapacity = 10f;
                    c.category = Category.liquid;
                    c.buildVisibility = BuildVisibility.shown;
                    b = c;
                    break;
                }
                case "liquidblock": {
                    LiquidRouter r = new LiquidRouter(id);
                    r.size = 1;
                    r.health = 80;
                    r.buildTime = 30;
                    r.requirements = blankCost(5);
                    r.liquidCapacity = 120f;
                    r.solid = false;
                    r.underBullets = true;
                    r.rotate = false;
                    r.category = Category.liquid;
                    r.buildVisibility = BuildVisibility.shown;
                    b = r;
                    break;
                }
                case "liquidjunction": {
                    LiquidJunction j = new LiquidJunction(id);
                    j.size = 1;
                    j.health = 45;
                    j.buildTime = 20;
                    j.requirements = blankCost(3);
                    j.rotate = false;
                    j.category = Category.liquid;
                    j.buildVisibility = BuildVisibility.shown;
                    b = j;
                    break;
                }
                case "liquidbridge": {
                    LiquidBridge lb = new LiquidBridge(id);
                    lb.size = 1;
                    lb.health = 45;
                    lb.buildTime = 30;
                    lb.requirements = blankCost(5);
                    lb.range = 4;
                    lb.liquidCapacity = 100f;
                    lb.hasPower = false;
                    lb.arrowSpacing = 6f;
                    lb.fadeIn = false;
                    lb.moveArrows = false;
                    lb.noAcceptDisabled = true;
                    lb.category = Category.liquid;
                    lb.buildVisibility = BuildVisibility.shown;
                    b = lb;
                    break;
                }
                case "power": {
                    PowerNode p = new PowerNode(id);
                    p.size = 1;
                    p.health = 50;
                    p.buildTime = 30;
                    p.requirements = blankCost(3);
                    p.laserRange = 6f;
                    p.maxNodes = 10;
                    p.category = Category.power;
                    p.buildVisibility = BuildVisibility.shown;
                    b = p;
                    break;
                }
                case "defense": {
                    Wall w = new Wall(id);
                    w.size = 1;
                    w.health = 200;
                    w.buildTime = 40;
                    w.requirements = blankCost(6);
                    w.category = Category.defense;
                    w.buildVisibility = BuildVisibility.shown;
                    b = w;
                    break;
                }
                case "factory": {
                    GenericCrafter c = new GenericCrafter(id);
                    c.size = 2;
                    c.health = 160;
                    c.buildTime = 80;
                    c.requirements = blankCost(30);
                    c.craftTime = 60f;
                    c.category = Category.crafting;
                    c.buildVisibility = BuildVisibility.shown;
                    b = c;
                    break;
                }
                case "unitfactory": {
                    UnitFactory f = new UnitFactory(id);
                    f.size = 3;
                    f.health = 400;
                    f.buildTime = 120;
                    f.requirements = blankCost(50);
                    f.category = Category.units;
                    f.buildVisibility = BuildVisibility.shown;
                    b = f;
                    break;
                }
                default: {
                    StorageBlock s = new StorageBlock(id);
                    s.size = 2;
                    s.health = 500;
                    s.buildTime = 80;
                    s.requirements = blankCost(50);
                    s.itemCapacity = 100;
                    s.category = Category.effect;
                    s.buildVisibility = BuildVisibility.shown;
                    b = s;
                    break;
                }
            }
            if(b instanceof UnlockableContent){
                UnlockableContent u = (UnlockableContent)b;
                u.alwaysUnlocked = true;
                u.shownPlanets.clear();
            }
            b.buildVisibility = BuildVisibility.shown;
            return b;
        }
        if(KIND_UNIT.equals(d.kind)){
            UnitType u = new UnitType(id);
            u.health = 100;
            u.armor = 0;
            u.speed = 1.1f;
            u.hitSize = 8f;
            u.rotateSpeed = 5f;
            u.itemCapacity = 0;
            u.buildSpeed = 0;
            u.mineSpeed = 0;
            u.mineTier = 0;
            u.useUnitCap = true;
            u.flying = false;
            Weapon w = new Weapon();
            w.name = "weapon";
            w.reload = 30f;
            w.x = 0f;
            w.y = 0f;
            BasicBulletType bullet = new BasicBulletType(3f, 10f);
            bullet.lifetime = 60f;
            bullet.width = 6f;
            bullet.height = 8f;
            bullet.hitSize = 4f;
            bullet.sprite = "bullet";
            w.bullet = bullet;
            u.weapons.add(w);
            finishNewBullet(bullet);
            u.alwaysUnlocked = true;
            u.shownPlanets.clear();
            return u;
        }
        if(KIND_STATUS.equals(d.kind)){
            StatusEffect s = new StatusEffect(id);
            s.color.set(1f, 1f, 1f, 1f);
            s.effect = Fx.none;
            s.applyEffect = Fx.none;
            s.alwaysUnlocked = true;
            s.shownPlanets.clear();
            return s;
        }
        if(KIND_WEATHER.equals(d.kind)){
            ParticleWeather w = new WorkshopWeather(id);
            w.particleRegion = "particle";
            w.color.set(1f, 1f, 1f, 1f);
            w.duration = 600f;
            w.alwaysUnlocked = true;
            w.shownPlanets.clear();
            return w;
        }
        if(KIND_ITEM.equals(d.kind)){
            Item item = new Item(id, new Color(1f, 1f, 1f, 1f));
            item.cost = 1f;
            item.alwaysUnlocked = true;
            item.shownPlanets.clear();
            return item;
        }
        if(KIND_LIQUID.equals(d.kind)){
            Liquid l = new Liquid(id);
            l.color.set(0.45f, 0.65f, 1f, 1f);
            l.alwaysUnlocked = true;
            l.shownPlanets.clear();
            return l;
        }
        return null;
    }

    /** Creates a new blank custom content at runtime. */
    public static @Nullable Content createNewBlank(String kind, String category, String displayName){
        return createNewBlank(kind, category, displayName, "");
    }

    public static @Nullable Content createNewBlank(String kind, String category, String displayName,
                                                    @Nullable String blankType){
        String id = uniqueId(kind);
        Def def = new Def();
        def.kind = kind;
        def.id = id;
        def.template = "";
        def.displayName = displayName == null || displayName.trim().isEmpty() ? id : displayName.trim();
        def.blank = true;
        def.modifiedAt = System.currentTimeMillis();
        if(KIND_BLOCK.equals(kind) && BuildCategories.isCustom(category)){
            //Blank blocks always start from the generic "other" base; the
            //chosen custom build category is applied separately.
            def.blankCategory = blankType == null || blankType.isEmpty() ? "other" : blankType;
            def.customCategory = category;
        }else{
            def.blankCategory = blankType == null || blankType.isEmpty()
                ? (category == null ? "" : category) : blankType;
        }
        Content c;
        try{
            c = newBlankContent(def);
        }catch(Throwable t){
            Log.err("[dsh-planet] workshop: blank content creation failed", t);
            c = null;
        }
        if(c == null){
            lastError = "无法创建空白" + kindName(kind);
            return null;
        }
        initCustom(c, null, def);
        Content visualTemplate = blankVisualTemplate(def);
        if(visualTemplate != null) templates.put(c, visualTemplate);
        defs.add(def);
        defByKey.put(defKey(def), def);
        customContent.put(key(kind, nameOf(c)), c);
        lastError = "";
        if(runtimeReady){
            try{
                registerRuntime(c, visualTemplate);
            }catch(Throwable t){
                Log.err("[dsh-planet] workshop: blank turret registration failed", t);
                lastError = "已保存，但立即生效失败（重启游戏后生效）：" + Strings.getFinalMessage(t);
            }
        }
        dirty = true;
        save();
        return c;
    }

    private static void createPendingDefs(){
        if(pendingDefs.isEmpty()) return;
        Seq<Def> todo = pendingDefs.copy();
        pendingDefs.clear();
        for(Def d : todo){
            try{
                if(d.blank){
                    createBlankDefNow(d, true);
                    continue;
                }
                Content template = findContent(d.kind, d.template);
                createDefNow(d, template, true);
            }catch(Throwable t){
                Log.err("[dsh-planet] workshop: failed to create deferred @ (@)", d.id, d.kind, t);
            }
        }
    }

    /** Second pass after the client has loaded atlas and all other mods' content. */
    public static void onClientLoaded(){
        runtimeReady = true;
        createPendingDefs();
        applyPendingOverrides();
        refreshAllCustom();
        WorkshopVisual.applyAll();
        ensureSectorItemCapacity();
        BuildCategories.refreshGameUi(true);
    }

    /**
     * Vanilla builds SectorInfo while creating the base planets, before mod
     * content exists.  Adding a custom item later makes the ItemSeq arrays in
     * those SectorInfo objects too short; saving sector info then dies with
     * "Index N out of bounds for length N" in ItemSeq.write().
     *
     * ItemSeq.copy() allocates a new array using the current content.items()
     * size, so rebinding the two ItemSeq fields expands them without losing
     * existing item counts.
     */
    public static void ensureSectorItemCapacity(){
        if(content == null || headless) return;
        try{
            //Adding a custom item/liquid at runtime grows content.items()/liquids().
            //Every Block caches itemFilter/liquidFilter arrays sized at init();
            //refresh those arrays, otherwise Unloader / acceptsItem can crash with
            //ArrayIndexOutOfBoundsException when a newly added content id is tested.
            refreshBlockContentCapacity();
            refreshUiItemSeqs();
            for(Planet planet : content.planets()){
                if(planet == null || planet.sectors == null) continue;
                for(Sector sector : planet.sectors){
                    if(sector == null || sector.info == null) continue;
                    if(sector.info.items != null) sector.info.items = sector.info.items.copy();
                    if(sector.info.lastImported != null) sector.info.lastImported = sector.info.lastImported.copy();
                }
            }
        }catch(Throwable t){
            Log.err("[dsh-planet] workshop: failed to expand sector item arrays", t);
        }
    }

    /**
     * LaunchLoadoutDialog is created once when the UI initializes, while its
     * private total ItemSeq is allocated with the item count at that moment.
     * Adding a custom item later leaves that array too short, causing
     * ItemSeq.has(total) to throw IndexOutOfBounds when launching to another
     * sector. Replace the total sequence with one sized for current items.
     */
    private static void refreshUiItemSeqs(){
        if(headless || ui == null || ui.planet == null) return;
        try{
            Object dialog = ui.planet.loadouts;
            if(dialog == null) return;
            Field field = LaunchLoadoutDialog.class.getDeclaredField("total");
            field.setAccessible(true);
            Object current = field.get(dialog);
            ItemSeq fresh = new ItemSeq();
            if(current instanceof ItemSeq old){
                old.each((item, amount) -> fresh.add(item, amount));
            }
            field.set(dialog, fresh);
        }catch(Throwable ignored){
        }
    }

    public static void refreshBlockContentCapacity(){
        if(content == null || headless || content.blocks() == null) return;
        int items = content.items().size;
        int liquids = content.liquids().size;
        for(Block b : content.blocks()){
            if(b == null) continue;
            try{
                b.checkContentArrayCapacity(items, liquids);
                java.util.Arrays.fill(b.itemFilter, false);
                java.util.Arrays.fill(b.liquidFilter, false);
                if(b.consumers != null){
                    for(Consume consume : b.consumers){
                        consume.apply(b);
                    }
                }
            }catch(Throwable ignored){
            }
        }
    }

    /**
     * Custom turrets are MOD-only research entries in campaign, but should be
     * available in sandbox mode - including sandbox-rule sectors on custom
     * planets (which still have state.rules.sector != null and therefore count
     * as campaign for UnlockableContent.unlockedNowHost()).
     */
    private static @Nullable TextureRegion placeholderTurretIcon;

    private static @Nullable TextureRegion placeholderTurretIcon(){
        if(placeholderTurretIcon == null){
            try{
                Pixmap pm = new Pixmap(64, 64);
                Color dark = Color.valueOf("202833");
                Color yellow = Color.valueOf("f2c21a");
                pm.fill(dark);
                pm.fillCircle(32, 32, 25, Color.rgba8888(yellow.r, yellow.g, yellow.b, yellow.a));
                pm.fillCircle(32, 32, 17, Color.rgba8888(dark.r, dark.g, dark.b, dark.a));
                pm.fillCircle(32, 32, 6, Color.rgba8888(yellow.r, yellow.g, yellow.b, yellow.a));
                Texture texture = new Texture(pm);
                pm.dispose();
                placeholderTurretIcon = new TextureRegion(texture);
            }catch(Throwable ignored){
            }
        }
        return placeholderTurretIcon;
    }

    /** Called from Mod.init on ClientLoadEvent before/after other hooks. */
    public static void onInit(){
        if(runtimeReady) return;
        //content.init()/load() has completed by the time init() runs in normal clients.
        runtimeReady = true;
    }

    private static void refreshAllCustom(){
        for(var entry : customContent.entries()){
            Content c = entry.value;
            Content template = templates.get(c);
            refreshTemplateRegions(c, template);
            if(c instanceof Block b && b instanceof Turret && isCustom(c)){
                WorkshopVisual.installCustomTurret(c, null);
            }
            if(c instanceof Block b && isDrillBlock(b) && isCustom(c)){
                WorkshopDrillRenderer.install(b);
            }
            if(c instanceof Block b && isCustom(c)
                && (b instanceof Conveyor || b instanceof StackConveyor)){
                WorkshopConveyorRenderer.install(b);
                if(b instanceof StackConveyor || stackConveyor(c)) ensureStackVisualDefaults(c);
            }
            if(c instanceof Conduit && isCustom(c)){
                ensureConduitVisualDefaults(c);
                applyConduitTextures(c);
            }
            applyPostInitOverrides(c);
            if(c instanceof StatusEffect) applyStatusRelations(c);
            if(c instanceof ParticleWeather) applyWeatherTexture(c);
            if(c instanceof UnlockableContent && !(c instanceof Block)){
                applyCustomIcon(c);
            }
            if(c instanceof Block b && !(b instanceof Turret)){
                applyCustomIcon(c);
                applyBlockTextures(c);
                enforceNoScrollRotation(c);
                if(c instanceof WorkshopGenerator) applyGeneratorConfig(c);
                if(c instanceof WorkshopPowerJoint) applyPowerJointConfig(c);
                if(c instanceof PowerGenerator) applyGeneratorVisual(c);
                if(c instanceof GenericCrafter
                    || (c instanceof PowerGenerator && !(c instanceof WorkshopGenerator))){
                    ensureFactoryIoDefaults(c);
                }
                if(c instanceof UnitFactory) rebindUnitFactory(c);
            }
        }
    }

    /* ------------------------------------------------------------------ */
    /* Creating custom content                                            */
    /* ------------------------------------------------------------------ */

    public static String uniqueId(String kind){
        String base = kind.equals(KIND_BLOCK) ? "ws-block-" : kind.equals(KIND_UNIT) ? "ws-unit-" :
            kind.equals(KIND_STATUS) ? "ws-status-" : kind.equals(KIND_WEATHER) ? "ws-weather-" :
            kind.equals(KIND_ITEM) ? "ws-item-" : "ws-liquid-";
        for(int i = 1; i < 100000; i++){
            String id = base + i;
            boolean taken = defByKey.containsKey(key(kind, id));
            if(!taken){
                String full = modPrefix() + "-" + id;
                //ContentLoader keeps a nameMap even for custom content that
                //is hidden / has just been deleted in this session. Check it
                //directly so recreating a block never reuses a live ID.
                if(findContent(kind, full) == null && findContent(kind, id) == null
                    && content.byName(full) == null && content.byName(id) == null){
                    return id;
                }
            }
        }
        return base + System.currentTimeMillis();
    }

    public static @Nullable Content newContent(String kind, String id, @Nullable Content template){
        Content c = null;
        if(template instanceof BeamDrill){
            c = new WorkshopBeamDrill(id);
        }else if(template instanceof Conveyor){
            c = new WorkshopConveyorBlock(id);
        }else if(template instanceof StackConveyor){
            c = new WorkshopStackConveyorBlock(id);
        }else if(template instanceof ParticleWeather){
            c = new WorkshopWeather(id);
        }else if(template != null){
            boolean idWasFree = findContent(kind, id) == null
                && content.byName(id) == null;
            try{
                Constructor<?> ctor = template.getClass().getDeclaredConstructor(String.class);
                ctor.setAccessible(true);
                c = (Content)ctor.newInstance(id);
            }catch(Throwable t){
                //A template subclass can register the MappableContent in its
                //super constructor and then throw in its field initializers.
                //Remove that half-created ghost before instantiating the
                //generic fallback with the same id, otherwise the fallback
                //gets "Two content objects defined with the same name".
                if(idWasFree){
                    try{
                        Content ghost = findContent(kind, id);
                        if(ghost == null){
                            ghost = content.byName(id);
                        }
                        if(ghost != null && ghost != template){
                            content.remove(ghost);
                        }
                    }catch(Throwable ignored){
                    }
                }
                c = instantiateTemplateSuperclass(template, id);
                if(c == null){
                    Log.err("[dsh-planet] workshop: constructor of @ failed, using fallback: @: @",
                        template.getClass().getName(), t.getClass().getName(), String.valueOf(t.getMessage()));
                }
            }
        }
        if(c == null){
            switch(kind){
                case KIND_BLOCK:
                    c = new ItemTurret(id);
                    break;
                case KIND_UNIT:
                    c = new UnitType(id);
                    break;
                case KIND_STATUS:
                    c = new StatusEffect(id);
                    break;
                case KIND_WEATHER:
                    c = new WorkshopWeather(id);
                    break;
                case KIND_ITEM:
                    c = new Item(id);
                    break;
                case KIND_LIQUID:
                    c = new Liquid(id);
                    break;
                default:
                    return null;
            }
        }
        if(template != null){
            try{
                WorkshopProps.copyFields(template, c);
                if(template instanceof Block tb && c instanceof Block b){
                    copyTemplateConsumers(tb, b);
                }
            }catch(Throwable t){
                Log.err("[dsh-planet] workshop: copying template fields failed", t);
            }
        }
        if(c instanceof UnlockableContent u){
            //Custom turrets are MOD-only research entries: they must not be
            //unlocked on every planet just because they exist.  Sandbox mode
            //still unlocks them, and adding one to a custom tech tree makes it
            //researchable normally.
            boolean customTurret = c instanceof Turret;
            u.alwaysUnlocked = !customTurret;
            u.shownPlanets.clear();
        }
        if(c instanceof Block b){
            if(b.buildVisibility == BuildVisibility.hidden || b.buildVisibility == BuildVisibility.debugOnly){
                b.buildVisibility = BuildVisibility.shown;
            }
            //Never run load() on the shared template drawer: it would rewrite
            //the original/mod block's regions with our custom block name.
            if(b instanceof Turret t && template instanceof Turret){
                t.drawer = new DrawTurret();
            }
        }
        if(c instanceof Item item){
            item.hidden = false;
        }
        if(c instanceof Liquid liquid){
            liquid.hidden = false;
        }
        if(c instanceof mindustry.type.Weather w){
            w.hidden = false;
        }
        if(c instanceof UnitType u){
            //make sure a newly constructed unit type always has a usable entity constructor
            if(u.constructor == null){
                u.constructor = mindustry.gen.UnitEntity::create;
            }
        }
        return c;
    }

    /**
     * Vanilla blocks are often anonymous subclasses (Blocks$NNN) whose anonymous
     * constructors cannot be invoked by reflection. Walk up to the first concrete
     * superclass that has a String constructor (Door -> Wall, anonymous Wall -> Wall,
     * projectors / repair blocks / etc.), so imports keep their real block class
     * instead of falling back to ItemTurret (which wrongly exposed turret editors).
     */
    private static @Nullable Content instantiateTemplateSuperclass(Content template, String id){
        if(template == null) return null;
        for(Class<?> cls = template.getClass().getSuperclass();
            cls != null && cls != Object.class && Content.class.isAssignableFrom(cls);
            cls = cls.getSuperclass()){
            try{
                Constructor<?> ctor = cls.getDeclaredConstructor(String.class);
                ctor.setAccessible(true);
                Object value = ctor.newInstance(id);
                if(value instanceof Content contentValue) return contentValue;
            }catch(NoSuchMethodException ignored){
            }catch(Throwable ignored){
                return null;
            }
        }
        return null;
    }

    private static void initCustom(Content c, @Nullable Content template, Def def){
        if(c instanceof UnlockableContent u){
            String dn = def.displayName == null || def.displayName.trim().isEmpty() ? def.id : def.displayName.trim();
            u.localizedName = dn;
            boolean blankTurret = KIND_BLOCK.equals(def.kind) && def.blank
                && "turret".equals(def.blankCategory == null ? "" : def.blankCategory);
            if(blankTurret){
                u.description = "";
            }else{
                u.description = u.description == null || u.description.isEmpty()
                    ? "由自定义工坊创建。" : u.description;
            }
            //Untagged custom content follows vanilla defaulting to Serpulo:
            //it is usable by default, and the tech tree editor / planet
            //exclusivity pass may later bind it to a specific planet.
            u.alwaysUnlocked = true;
            u.shownPlanets.clear();
            u.shownPlanets.add(Planets.serpulo);
        }
        if(c instanceof Block b) applyStoredCategory(b, def);
    }

    /** Creates a new custom content instance at runtime, saves it, and registers it live. */
    public static @Nullable Content createNew(String kind, String templateName, String displayName){
        Content template = findContent(kind, templateName);
        if(template == null){
            lastError = "找不到模板：" + templateName;
            return null;
        }
        String id = uniqueId(kind);
        Def def = new Def();
        def.kind = kind;
        def.id = id;
        def.template = templateName;
        def.displayName = displayName == null || displayName.trim().isEmpty() ? id : displayName.trim();
        def.modifiedAt = System.currentTimeMillis();

        Content c;
        try{
            c = newContent(kind, id, template);
        }catch(Throwable t){
            Log.err("[dsh-planet] workshop: new content id @ collided or failed: @: @",
                id, t.getClass().getName(), String.valueOf(t.getMessage()));
            lastError = "创建失败：" + Strings.getFinalMessage(t);
            return null;
        }
        if(c == null){
            lastError = "无法创建内容";
            return null;
        }
        initCustom(c, template, def);
        defs.add(def);
        defByKey.put(defKey(def), def);
        customContent.put(key(kind, nameOf(c)), c);
        templates.put(c, template);
        lastError = "";

        if(runtimeReady){
            try{
                registerRuntime(c, template);
            }catch(Throwable t){
                Log.err("[dsh-planet] workshop: live registration failed", t);
                lastError = "已保存，但立即生效失败（重启游戏后生效）：" + Strings.getFinalMessage(t);
            }
        }
        dirty = true;
        save();
        return c;
    }

    public static boolean deleteCustom(Def def){
        if(def == null) return false;
        Content c = customContent.get(key(def.kind, def.id));
        if(c == null) c = findContent(def.kind, contentNameFor(def));
        defs.remove(def);
        defByKey.remove(defKey(def));
        if(c != null){
            customContent.remove(key(def.kind, nameOf(c)));
            templates.remove(c);
            //Hide it immediately; content ids cannot be removed safely at runtime.
            if(c instanceof Block b){
                b.buildVisibility = BuildVisibility.hidden;
            }else if(c instanceof UnitType u){
                u.hidden = true;
            }else if(c instanceof UnlockableContent u){
                u.alwaysUnlocked = false;
            }
            overrides.remove(key(def.kind, nameOf(c)));
            c.removed = true;
        }
        dirty = true;
        save();
        try{
            CustomTechTrees.applyAll();
        }catch(Throwable ignored){
        }
        return true;
    }

    public static String contentNameFor(Def def){
        return def.id;
    }

    /** Registers new content after the normal content load has already finished. */
    public static void registerRuntime(Content c, @Nullable Content template){
        if(c instanceof Block b){
            b.init();
            b.loadIcon();
            b.load();
            refreshTemplateRegions(c, template);
            if(b instanceof Turret) WorkshopVisual.applyTo(c);
            if(isDrillBlock(b) && isCustom(c)){
                WorkshopDrillRenderer.install(b);
            }
            if(isCustom(c) && (b instanceof Conveyor || b instanceof StackConveyor)){
                WorkshopConveyorRenderer.install(b);
                if(b instanceof StackConveyor || stackConveyor(c)) ensureStackVisualDefaults(c);
            }
            if(b instanceof Conduit && isCustom(c)){
                ensureConduitVisualDefaults(c);
                applyConduitTextures(c);
            }
            if(b instanceof Turret && isCustom(c)){
                boolean validIcon = b.uiIcon != null && (Core.atlas == null || Core.atlas.isFound(b.uiIcon));
                if(!validIcon){
                    TextureRegion placeholder = placeholderTurretIcon();
                    if(placeholder != null){
                        b.uiIcon = placeholder;
                        b.fullIcon = placeholder;
                    }
                }
            }
            applyPostInitOverrides(c);
            if(!(b instanceof Turret)){
                applyCustomIcon(c);
                applyBlockTextures(c);
                enforceNoScrollRotation(c);
                if(c instanceof WorkshopGenerator) applyGeneratorConfig(c);
                if(c instanceof WorkshopPowerJoint) applyPowerJointConfig(c);
                if(c instanceof PowerGenerator) applyGeneratorVisual(c);
                if(c instanceof GenericCrafter
                    || (c instanceof PowerGenerator && !(c instanceof WorkshopGenerator))){
                    ensureFactoryIoDefaults(c);
                }
                if(c instanceof UnitFactory) rebindUnitFactory(c);
            }
        }else if(c instanceof UnitType u){
            u.init();
            u.loadIcon();
            u.load();
            refreshTemplateRegions(c, template);
        }else{
            c.init();
            c.loadIcon();
            c.load();
            refreshTemplateRegions(c, template);
        }
        if(c instanceof StatusEffect) applyStatusRelations(c);
        if(c instanceof ParticleWeather) applyWeatherTexture(c);
        if(c instanceof UnlockableContent && !(c instanceof Block)){
            applyCustomIcon(c);
        }
        if(c instanceof Item || c instanceof Liquid) ensureSectorItemCapacity();
    }

    /** Copies texture regions from a template onto a custom copy so it still renders. */
    public static void refreshTemplateRegions(Content c, @Nullable Content template){
        if(c == null || template == null) return;
        if(c instanceof Block b && template instanceof Block tb){
            copyRegions(tb, b);
            DrawBlock bd = drawerOf(b);
            DrawBlock td = drawerOf(tb);
            if(bd != null && td != null && bd != td){
                copyDrawerRegions(td, bd, 0);
            }
            b.fullIcon = tb.fullIcon;
            b.uiIcon = tb.uiIcon;
            if(b instanceof Turret bt && tb instanceof Turret tt && bt.drawer != tt.drawer){
                //Blank turrets and custom drawers need the template's turret regions.
                copyRegions(tt.drawer, bt.drawer);
            }
        }else if(c instanceof UnitType u && template instanceof UnitType tu){
            copyRegions(tu, u);
            u.fullIcon = tu.fullIcon;
            u.uiIcon = tu.uiIcon;
            int n = Math.min(u.weapons.size, tu.weapons.size);
            for(int i = 0; i < n; i++){
                copyRegions(tu.weapons.get(i), u.weapons.get(i));
            }
        }
        if(c instanceof UnlockableContent u && template instanceof UnlockableContent tu){
            u.fullIcon = tu.fullIcon;
            u.uiIcon = tu.uiIcon;
        }
    }

    /**
     * Cloning an anonymous template class runs its instance initializer, which
     * has already added fresh consumers (e.g. diffuse's coolant ConsumeLiquid)
     * to the clone.  copyFields intentionally skips the consumer arrays, so
     * those fresh consumers stayed non-optional and made imported turrets
     * require coolant just to fire.  Replace the clone's consumeBuilder with a
     * new list holding the template's consumer descriptors: consumers stay
     * shared configuration objects, template-only consumers (power, liquid
     * ammo, etc.) are preserved, and the constructor duplicates are removed.
     */
    private static void copyTemplateConsumers(Block from, Block to){
        try{
            Field f = WorkshopProps.findField(Block.class, "consumeBuilder");
            if(f == null) return;
            f.setAccessible(true);
            Object src = f.get(from);
            if(!(src instanceof Seq<?> seq)) return;
            Seq<Consume> list = new Seq<>();
            Turret fromT = from instanceof Turret t ? t : null;
            Turret toT = to instanceof Turret t ? t : null;
            boolean coolantCloned = false;
            for(Object o : seq){
                if(!(o instanceof Consume con)) continue;
                //ItemTurret.init() creates a fresh ammo filter bound to its
                //own ammoTypes map. Copying the template's filter would keep
                //its lambda pointing at the template map, so deleted ammo
                //icons remained visible in the HUD info panel.
                if(to instanceof ItemTurret && con instanceof ConsumeItemFilter) continue;
                //LiquidTurret.init() similarly creates its own liquid-ammo
                //filter; the template filter's lambda would still read the
                //template ammo map and keep stale liquid ammo / mutate state.
                if(to instanceof LiquidTurret && con instanceof ConsumeLiquidFilter
                    && !(con instanceof ConsumeCoolant) && !(con instanceof ConsumeLiquid)) continue;
                boolean coolantRole = fromT != null && toT != null && con == fromT.coolant;
                Consume copy = cloneTemplateConsume(con, coolantRole);
                list.add(copy);
                if(fromT != null && toT != null && con == fromT.coolant){
                    if(copy instanceof ConsumeLiquidBase lb){
                        toT.coolant = lb;
                        coolantCloned = true;
                    }
                }
            }
            if(fromT != null && toT != null && fromT.coolant != null && !coolantCloned){
                Consume copy = cloneTemplateConsume(fromT.coolant, true);
                if(copy instanceof ConsumeLiquidBase lb){
                    list.add(copy);
                    toT.coolant = lb;
                }
            }
            f.set(to, list);
        }catch(Throwable t){
            Log.err("[dsh-planet] workshop: copying template consumers failed", t);
        }
    }

    /**
     * Coolant consumers must be per-copy: vanilla/custom template turrets each
     * have their own coolant amount/effect, and a lambda filter captured by a
     * shared ConsumeCoolant would otherwise keep reading the template's
     * fields.  Clone at least the liquid-based consumers used as coolant.
     */
    private static Consume cloneTemplateConsume(Consume con){
        return cloneTemplateConsume(con, false);
    }

    private static Consume cloneTemplateConsume(Consume con, boolean coolantRole){
        if(con instanceof ConsumeCoolant cc){
            WorkshopCoolant copy = new WorkshopCoolant(cc.amount, cc.allowLiquid, cc.allowGas);
            copy.maxTemp = cc.maxTemp;
            copy.maxFlammability = cc.maxFlammability;
            copy.optional = cc.optional;
            copy.booster = cc.booster;
            copy.update = cc.update;
            copy.multiplier = cc.multiplier;
            if(cc instanceof WorkshopCoolant wc){
                copy.included.addAll(wc.included);
                copy.excluded.addAll(wc.excluded);
                copy.fireRates.putAll(wc.fireRates);
                copy.baseFilterEnabled = wc.baseFilterEnabled;
                copy.rebuildFilter();
            }
            return copy;
        }
        if(con instanceof ConsumeLiquid cl){
            if(coolantRole){
                //A vanilla ConsumeLiquid coolant (e.g. Erekir turrets that
                //accept only water) becomes one entry in the same editable
                //WorkshopCoolant list.
                WorkshopCoolant copy = new WorkshopCoolant(cl.amount, true, false);
                copy.baseFilterEnabled = false;
                copy.included.add(cl.liquid.name);
                copy.optional = cl.optional;
                copy.booster = cl.booster;
                copy.update = cl.update;
                copy.multiplier = cl.multiplier;
                copy.rebuildFilter();
                return copy;
            }
            ConsumeLiquid copy = new ConsumeLiquid(cl.liquid, cl.amount);
            copy.optional = cl.optional;
            copy.booster = cl.booster;
            copy.update = cl.update;
            copy.multiplier = cl.multiplier;
            return copy;
        }
        if(con instanceof ConsumePower cp){
            ConsumePower copy = new ConsumePower(cp.usage, cp.capacity, cp.buffered);
            copy.optional = cp.optional;
            copy.update = cp.update;
            copy.multiplier = cp.multiplier;
            return copy;
        }
        return con;
    }

    private static void copyRegions(Object src, Object dst){
        if(src == null || dst == null) return;
        for(Field sf : WorkshopProps.allPublicFields(src.getClass())){
            boolean direct = TextureRegion.class.isAssignableFrom(sf.getType());
            boolean array = isTextureRegionArray(sf.getType());
            if(!direct && !array) continue;
            Field df = WorkshopProps.findField(dst.getClass(), sf.getName());
            if(df == null) continue;
            Object value = WorkshopProps.get(sf, src);
            if(value == null) continue;
            try{
                df.setAccessible(true);
                if(direct){
                    df.set(dst, value);
                }else{
                    df.set(dst, copyTextureRegionArray(value, sf.getType()));
                }
            }catch(Throwable ignored){
            }
        }
    }

    private static void copyDrawerRegions(DrawBlock src, DrawBlock dst, int depth){
        if(src == null || dst == null || src == dst || depth > 8) return;
        copyRegions(src, dst);
        if(src instanceof DrawMulti sm && dst instanceof DrawMulti dm
            && sm.drawers != null && dm.drawers != null){
            int n = Math.min(sm.drawers.length, dm.drawers.length);
            for(int i = 0; i < n; i++) copyDrawerRegions(sm.drawers[i], dm.drawers[i], depth + 1);
        }
    }

    private static boolean isTextureRegionArray(Class<?> type){
        if(type == null || !type.isArray()) return false;
        Class<?> component = type;
        while(component.isArray()) component = component.getComponentType();
        return TextureRegion.class.isAssignableFrom(component);
    }

    private static Object copyTextureRegionArray(Object value, Class<?> arrayType){
        int length = java.lang.reflect.Array.getLength(value);
        Class<?> component = arrayType.getComponentType();
        Object copy = java.lang.reflect.Array.newInstance(component, length);
        for(int i = 0; i < length; i++){
            Object item = java.lang.reflect.Array.get(value, i);
            if(item != null && component.isArray()){
                java.lang.reflect.Array.set(copy, i, copyTextureRegionArray(item, component));
            }else{
                java.lang.reflect.Array.set(copy, i, item);
            }
        }
        return copy;
    }

    /* ------------------------------------------------------------------ */
    /* Overrides                                                           */
    /* ------------------------------------------------------------------ */

    /** Applies all not-yet-applied overrides whose target now exists. */
    public static void applyPendingOverrides(){
        if(overrides.isEmpty()) return;
        for(var entry : overrides.entries()){
            String k = entry.key;
            int idx = k.indexOf(':');
            if(idx < 0) continue;
            String kind = k.substring(0, idx);
            String target = k.substring(idx + 1);
            if(appliedOverrides.contains(k)) continue;
            Content c = findContent(kind, target);
            if(c == null){
                //Backward compatibility: older builds prefixed custom names with the mod id.
                String prefix = modPrefix() + "-";
                if(target.startsWith(prefix)){
                    c = findContent(kind, target.substring(prefix.length()));
                }
            }
            if(c == null) continue;
            if(!isCustom(c)){
                //The workshop never modifies vanilla or other mods' content.
                appliedOverrides.add(k);
                continue;
            }
            applyOverrideMap(c, entry.value);
            appliedOverrides.add(k);
        }
    }

    private static void applyOverrideMap(Content c, ObjectMap<String, String> map){
        if(map == null) return;
        //Some override handlers (@powerUse/@powerAmmo) record overrides while
        //applying. Iterate a snapshot so Arc's ObjectMap iterator is not
        //mutated/nested during the loop.
        Seq<String> keys = map.keys().toSeq();
        //additions first
        for(String entryKey : keys){
            if(entryKey.endsWith(".add")){
                applyOverrideProperty(c, entryKey, map.get(entryKey), false);
            }
        }
        for(String entryKey : keys){
            if(entryKey.endsWith(".add")) continue;
            if(!map.containsKey(entryKey)) continue;
            applyOverrideProperty(c, entryKey, map.get(entryKey), false);
        }
    }

    private static boolean applyOverrideProperty(Content target, String path, String value, boolean record){
        boolean ok = applyProperty(target, path, value);
        if(record){
            recordOverride(kindOf(target), nameOf(target), path, value == null ? "" : value);
        }
        return ok;
    }

    /** UI entry point for a normal property edit. Applies live and records for persistence. */
    public static boolean setProperty(Content target, String path, String value){
        if(target == null || !isCustom(target)) return false;
        if("rotate".equals(path) && isNonRotatingItemTransport(target)) return false;
        boolean ok = applyProperty(target, path, value);
        if(ok){
            recordOverride(kindOf(target), nameOf(target), path, value == null ? "" : value);
            if("size".equals(path) && target instanceof Block){
                applyCustomIcon(target);
            }
            if(target instanceof WorkshopGenerator) applyGeneratorConfig(target);
            if(target instanceof WorkshopPowerJoint) applyPowerJointConfig(target);
        }
        return ok;
    }

    /* ------------------------------------------------------------------ */
    /* Turret coolant and laser helpers                                   */
    /* ------------------------------------------------------------------ */

    public static boolean coolantEnabled(Content c){
        return c instanceof Turret t && t.coolant != null;
    }

    public static boolean coolantRequired(Content c){
        if(!(c instanceof Turret t)) return false;
        ConsumeCoolant gate = coolantGate(t);
        return gate != null && !gate.optional;
    }

    public static boolean setCoolantEnabled(Content target, boolean enabled){
        if(!(target instanceof Turret t)) return false;
        if(!applyCoolantEnabled(t, enabled)) return false;
        recordOverride(kindOf(target), nameOf(target), "@coolant", enabled ? "1" : "0");
        dirty = true;
        return true;
    }

    public static boolean setCoolantRequired(Content target, boolean required){
        if(!(target instanceof Turret t)) return false;
        if(!applyCoolantRequired(t, required)) return false;
        recordOverride(kindOf(target), nameOf(target), "@coolantRequired", required ? "1" : "0");
        dirty = true;
        return true;
    }

    private static boolean applyCoolantEnabled(Turret t, boolean enabled){
        if(enabled){
            ConsumeCoolant coolant = coolantBooster(t);
            if(coolant == null){
                if(t.coolant != null){
                    //A template may use another ConsumeLiquidBase type; keep
                    //its existing coolant consumer and simply activate it.
                    t.coolant.optional = true;
                    t.coolant.booster = true;
                    t.coolant.update = false;
                    t.reinitializeConsumers();
                    return true;
                }
                //Treat custom-added coolant exactly like the original vanilla
                //coolant: if this turret came from a template that has a
                //coolant consumer, recreate that original consumer (class,
                //amount, liquid filter and flags) instead of inventing a
                //different default coolant.
                if(templates.get(t) instanceof Turret template && template.coolant != null){
                    Consume original = cloneTemplateConsume(template.coolant, true);
                    if(original != null){
                        t.consume(original);
                        original.apply(t);
                        if(original instanceof ConsumeLiquidBase lb){
                            lb.booster = true;
                            lb.optional = true;
                            lb.update = false;
                            t.coolant = lb;
                            ConsumeCoolant gate = coolantGate(t);
                            if(gate != null){
                                gate.optional = true;
                                gate.update = false;
                            }
                            t.reinitializeConsumers();
                            return true;
                        }
                    }
                }
                coolant = new WorkshopCoolant(0.3f, true, false);
                coolant.booster = true;
                coolant.optional = true;
                coolant.update = false;
                t.consume(coolant);
                coolant.apply(t);
            }
            coolant.booster = true;
            coolant.optional = true;
            coolant.update = false;
            t.coolant = coolant;
            ConsumeCoolant gate = coolantGate(t);
            if(gate != null){
                gate.optional = true;
                gate.update = false;
            }
            t.reinitializeConsumers();
            syncCoolantGateFilter(t);
            return true;
        }
        if(t.coolant == null) return true;

        ConsumeCoolant gate = coolantGate(t);
        ConsumeCoolant booster = coolantBooster(t);
        ConsumeLiquidBase old = t.coolant;
        t.coolant = null;

        if(t.consumers.length == 0){
            //Only safe before init(). After init consumers are baked into
            //arrays; removing them throws IllegalStateException.
            if(gate != null) t.removeConsumer(gate);
            if(booster != null) t.removeConsumer(booster);
            else if(old != null) t.removeConsumer(old);
        }else{
            //Keep the consumer objects installed, but make them optional /
            //inactive.  t.coolant == null is what actually stops the vanilla
            //reload boost; optional + update=false stops validity/liquid use.
            if(old != null){
                old.optional = true;
                old.update = false;
                old.booster = old instanceof ConsumeCoolant;
            }
            if(gate != null){
                gate.optional = true;
                gate.update = false;
            }
            t.reinitializeConsumers();
        }
        return true;
    }

    private static boolean applyCoolantRequired(Turret t, boolean required){
        if(t.coolant == null) return true;
        //BaseTurret.checkInitCoolant always marks the booster coolant as
        //optional, so a mandatory requirement is represented by a second,
        //non-optional coolant gate consumer. The booster still supplies the
        //vanilla reload-speed bonus when liquid is present.
        ConsumeCoolant gate = coolantGate(t);
        if(required){
            if(gate == null){
                gate = new ConsumeCoolant(Math.max(0.0001f, t.coolant.amount));
                gate.optional = false;
                gate.booster = false;
                gate.update = false;
                t.consume(gate);
                gate.apply(t);
            }else{
                gate.amount = Math.max(0.0001f, t.coolant.amount);
                gate.optional = false;
                gate.update = false;
            }
        }else if(gate != null){
            gate.optional = true;
            gate.update = false;
        }
        t.coolant.booster = true;
        t.coolant.optional = true;
        t.coolant.update = false;
        t.reinitializeConsumers();
        syncCoolantGateFilter(t);
        return true;
    }

    /**
     * The non-optional "coolant required" gate is a separate ConsumeCoolant
     * that vanilla creates with its own default coolant filter. Keep its filter
     * bound to the editable booster filter so a custom coolant list (e.g. oil
     * only) accepts exactly the same liquids for input and dependency checks.
     */
    private static void syncCoolantGateFilter(Turret t){
        if(t == null || !(t.coolant instanceof WorkshopCoolant wc)) return;
        ConsumeCoolant gate = coolantGate(t);
        if(gate == null) return;
        gate.filter = wc.filter;
        gate.amount = Math.max(0.0001f, wc.amount);
        t.reinitializeConsumers();
    }

    private static @Nullable ConsumeCoolant coolantGate(Turret t){
        return t.findConsumer(c -> c instanceof ConsumeCoolant cc && !cc.booster);
    }

    private static @Nullable ConsumeCoolant coolantBooster(Turret t){
        if(t.coolant instanceof ConsumeCoolant cc) return cc;
        if(t.coolant != null) return null;
        return t.findConsumer(c -> c instanceof ConsumeCoolant cc && cc.booster);
    }

    /** All liquids currently accepted by this turret's coolant consumer. */
    public static Seq<Liquid> coolantLiquids(Turret turret){
        Seq<Liquid> out = new Seq<>();
        if(turret == null || turret.coolant == null) return out;
        for(Liquid liquid : content.liquids()){
            if(liquid != null && !liquid.removed && turret.coolant.consumes(liquid)){
                out.add(liquid);
            }
        }
        return out;
    }

    /** Effective fire-rate percentage for one coolant entry. */
    public static float coolantFireRate(Turret turret, Liquid liquid){
        if(turret == null || liquid == null || turret.coolant == null) return 100f;
        if(turret.coolant instanceof WorkshopCoolant wc){
            Float override = wc.fireRates.get(liquid.name);
            if(override != null) return override;
        }
        return WorkshopCoolant.defaultRate(turret, liquid, turret.coolant.amount, turret.coolantMultiplier);
    }

    /** Sets the per-liquid fire-rate percentage (100 = normal reload speed). */
    public static boolean setCoolantFireRate(Content target, String liquidName, float percent){
        if(!(target instanceof Turret turret) || !(turret.coolant instanceof WorkshopCoolant wc)) return false;
        if(liquidName == null || liquidName.isEmpty()) return false;
        float value = Math.max(0f, percent);
        wc.fireRates.put(liquidName, value);
        recordOverride(kindOf(target), nameOf(target), "coolant.rates." + liquidName, Float.toString(value));
        dirty = true;
        save();
        return true;
    }

    /** Adds one liquid entry to the same editable coolant list. */
    public static boolean addCoolantLiquid(Content target, String liquidName){
        if(!(target instanceof Turret turret) || !(turret.coolant instanceof WorkshopCoolant wc)) return false;
        Content c = content.byName(liquidName);
        if(!(c instanceof Liquid liquid) || liquid.removed) return false;
        wc.included.add(liquidName);
        wc.excluded.remove(liquidName);
        wc.rebuildFilter();
        turret.reinitializeConsumers();
        syncCoolantGateFilter(turret);
        saveCoolantLists(target, wc);
        dirty = true;
        save();
        return true;
    }

    /** Removes one liquid entry from the coolant list (vanilla or custom). */
    public static boolean removeCoolantLiquid(Content target, String liquidName){
        if(!(target instanceof Turret turret) || !(turret.coolant instanceof WorkshopCoolant wc)) return false;
        if(liquidName == null || liquidName.isEmpty()) return false;
        wc.included.remove(liquidName);
        wc.excluded.add(liquidName);
        wc.fireRates.remove(liquidName);
        clearOverridePrefix(target, "coolant.rates." + liquidName);
        wc.rebuildFilter();
        turret.reinitializeConsumers();
        syncCoolantGateFilter(turret);
        saveCoolantLists(target, wc);
        dirty = true;
        save();
        return true;
    }

    private static void saveCoolantLists(Content target, WorkshopCoolant wc){
        recordOverride(kindOf(target), nameOf(target), "coolant.include", wc.included.toString(","));
        recordOverride(kindOf(target), nameOf(target), "coolant.exclude", wc.excluded.toString(","));
    }

    /** Current turret power consumption in power units per second. */
    public static float turretPowerConsumption(Content target){
        if(target instanceof Turret turret && turret.consPower != null){
            return turret.consPower.usage * 60f;
        }
        return 0f;
    }

    /** Sets turret power usage (units/second); 0 disables the requested power. */
    public static boolean setTurretPowerConsumption(Content target, float perSecond){
        if(!(target instanceof Turret turret)) return false;
        float value = Math.max(0f, perSecond);
        float usage = value / 60f;
        ConsumePower power = turret.consPower;
        if(power == null){
            Consume existing = turret.findConsumer(c -> c instanceof ConsumePower);
            if(existing instanceof ConsumePower cp) power = cp;
        }
        if(power == null){
            if(usage <= 0f){
                recordOverride(kindOf(target), nameOf(target), "@powerUse", "0");
                dirty = true;
                return true;
            }
            power = new ConsumePower(usage, 0f, false);
            turret.consume(power);
            power.apply(turret);
        }else{
            power.usage = usage;
            power.optional = powerAmmo(target) != null;
        }
        turret.reinitializeConsumers();
        ensurePowerBar(turret);
        recordOverride(kindOf(target), nameOf(target), "@powerUse", trimFloat(value));
        dirty = true;
        return true;
    }

    /** The power-only ammo bullet of this turret, if any. */
    public static @Nullable BulletType powerAmmo(Content target){
        return target == null ? null : powerAmmos.get(nameOf(target));
    }

    public static boolean hasPowerAmmo(Content target){
        return powerAmmo(target) != null;
    }

    /**
     * Adds a power-only ammo type.  It consumes no items and requires power;
     * if normal item ammo is present the custom build fires both together.
     */
    public static boolean addPowerAmmo(Content target){
        if(!(target instanceof ItemTurret turret)) return false;
        if(powerAmmos.containsKey(nameOf(target))){
            setPowerAmmoSupport(turret);
            return true;
        }
        powerAmmos.put(nameOf(target), cloneOwned(Bullets.placeholder));
        recordOverride(kindOf(target), nameOf(target), "@powerAmmo", "1");
        setPowerAmmoSupport(turret);
        dirty = true;
        save();
        return true;
    }

    public static boolean removePowerAmmo(Content target){
        if(!(target instanceof ItemTurret turret)) return false;
        powerAmmos.remove(nameOf(target));
        clearOverridePrefix(target, "powerAmmo.");
        ObjectMap<String, String> ov = overrides.get(contentKey(target));
        if(ov != null) ov.remove("@powerAmmo");
        if(turret.consPower != null){
            turret.consPower.optional = false;
        }
        Consume filter = turret.findConsumer(c -> c instanceof ConsumeItemFilter);
        if(filter != null) filter.optional = false;
        turret.reinitializeConsumers();
        dirty = true;
        touchModified(target);
        save();
        return true;
    }

    private static void setPowerAmmoBuildType(ItemTurret turret){
        if(turret.buildType instanceof WorkshopPowerAmmoBuildSupplier) return;
        turret.buildType = new WorkshopPowerAmmoBuildSupplier(turret);
    }

    private static void setPowerAmmoSupport(ItemTurret turret){
        if(turret.consPower == null){
            setTurretPowerConsumption(turret, 60f);
        }
        if(turret.consPower != null){
            turret.consPower.optional = true;
        }
        Consume itemFilter = turret.findConsumer(c -> c instanceof ConsumeItemFilter);
        if(itemFilter != null){
            //The item ammo filter must not zero out efficiency when only
            //power ammo is available.  Actual ammo handling is overridden in
            //WorkshopPowerAmmoBuild.
            itemFilter.optional = true;
        }
        turret.reinitializeConsumers();
        ensurePowerBar(turret);
        setPowerAmmoBuildType(turret);
    }

    private static void ensurePowerBar(Turret turret){
        if(turret.consPower == null) return;
        ConsumePower cp = turret.consPower;
        turret.addBar("power", entity -> new Bar(
            () -> Core.bundle.get("bar.power"),
            () -> Pal.powerBar,
            () -> arc.math.Mathf.zero(cp.requestedPower(entity))
                && entity.power.graph.getPowerProduced() + entity.power.graph.getBatteryStored() > 0f
                ? 1f : entity.power.status
        ));
    }

    private static final class WorkshopPowerAmmoBuildSupplier
        implements arc.func.Prov<mindustry.gen.Building>{
        private final ItemTurret turret;
        WorkshopPowerAmmoBuildSupplier(ItemTurret turret){
            this.turret = turret;
        }
        @java.lang.Override
        public mindustry.gen.Building get(){
            return new WorkshopPowerAmmoBuild(turret);
        }
    }

    private static void applyPostInitOverrides(Content c){
        ObjectMap<String, String> map = overrides.get(key(kindOf(c), nameOf(c)));
        if(c instanceof Block drill && isDrillBlock(drill)){
            if(map != null && map.containsKey("drillBoost.include")){
                Seq<String> names = new Seq<>();
                String value = map.get("drillBoost.include");
                if(value != null){
                    for(String token : value.split(",")){
                        if(!token.trim().isEmpty()) names.add(token.trim());
                    }
                }
                applyDrillBoostLiquids(drill, names);
            }
            Def def = defOf(c);
            if(def != null && def.drillLiquids != null && def.drillLiquids.size > 0){
                Seq<String> names = new Seq<>();
                for(DrillLiquidRate r : def.drillLiquids){
                    if(r != null && r.liquid != null && !r.liquid.isEmpty()) names.add(r.liquid);
                }
                applyDrillBoostLiquids(drill, names);
                ConsumeLiquidBase consumer = drillBoostConsumer(drill);
                if(consumer instanceof WorkshopCoolant wc){
                    wc.consumeAmounts.clear();
                    wc.drillBoostRates.clear();
                    float maxBoost = 1f;
                    for(DrillLiquidRate r : def.drillLiquids){
                        if(r == null || r.liquid == null) continue;
                        wc.consumeAmounts.put(r.liquid, Math.max(0f, r.consume / 60f));
                        wc.drillBoostRates.put(r.liquid, Math.max(1f, r.boost));
                        maxBoost = Math.max(maxBoost, Math.max(1f, r.boost));
                    }
                    if(drill instanceof Drill d) d.liquidBoostIntensity = maxBoost;
                    else if(drill instanceof BeamDrill b) b.optionalBoostIntensity = maxBoost;
                }
            }
            if(def != null && drill instanceof SolidPump sp && def.pumpLiquids != null && def.pumpLiquids.size > 0){
                PumpLiquidRate first = def.pumpLiquids.first();
                Content found = content.byName(first.liquid);
                if(found instanceof Liquid liquid) sp.result = liquid;
            }
            return;
        }
        if(map == null) return;
        if(!(c instanceof Turret t)) return;
        if(map.containsKey("@coolant")){
            applyCoolantEnabled(t, "1".equals(map.get("@coolant")));
        }
        if(t.coolant != null && map.containsKey("@coolantRequired")){
            applyCoolantRequired(t, "1".equals(map.get("@coolantRequired")));
        }
        if(t.coolant instanceof WorkshopCoolant wc){
            boolean filterChanged = false;
            if(map.containsKey("coolant.include")){
                wc.included.clear();
                for(String token : map.get("coolant.include").split(",")){
                    if(!token.trim().isEmpty()) wc.included.add(token.trim());
                }
                filterChanged = true;
            }
            if(map.containsKey("coolant.exclude")){
                wc.excluded.clear();
                for(String token : map.get("coolant.exclude").split(",")){
                    if(!token.trim().isEmpty()) wc.excluded.add(token.trim());
                }
                filterChanged = true;
            }
            for(var entry : map.entries()){
                if(entry.key.startsWith("coolant.rates.")){
                    String liquidName = entry.key.substring("coolant.rates.".length());
                    try{
                        wc.fireRates.put(liquidName, Float.parseFloat(entry.value));
                    }catch(Throwable ignored){
                    }
                }
            }
            if(filterChanged){
                wc.rebuildFilter();
                t.reinitializeConsumers();
            }
            syncCoolantGateFilter(t);
        }
        if(map.containsKey("@powerUse")){
            try{
                setTurretPowerConsumption(t, Float.parseFloat(map.get("@powerUse")));
            }catch(Throwable ignored){
            }
        }
        if(t instanceof ItemTurret itemTurret && map.containsKey("@powerAmmo")){
            BulletType bullet = powerAmmos.get(nameOf(t));
            if(bullet == null){
                bullet = cloneOwned(Bullets.placeholder);
                powerAmmos.put(nameOf(t), bullet);
            }
            for(var entry : map.entries()){
                if(entry.key.startsWith("powerAmmo.")){
                    applyBulletPath(bullet, entry.key.substring("powerAmmo.".length()), entry.value);
                }
            }
            setPowerAmmoSupport(itemTurret);
        }
    }

    public static final String LASER_POINT = "point";
    public static final String LASER_BURST = "burst";
    public static final String LASER_LANCE = "lance";

    public static String laserPresetLabel(String preset){
        if(LASER_POINT.equals(preset)) return "光辉 · 点状激光";
        if(LASER_BURST.equals(preset)) return "熔毁 · 大型激光爆发";
        if(LASER_LANCE.equals(preset)) return "蓝瑟 · 射状激光";
        return "激光";
    }

    /** Creates one of the three laser bullet presets used by vanilla laser turrets. */
    public static @Nullable BulletType newLaserBullet(String preset){
        if(preset == null) return null;
        BulletType bullet;
        switch(preset){
            case LASER_POINT: {
                PointLaserBulletType p = new PointLaserBulletType();
                p.damage = 210f;
                p.damageInterval = 5f;
                p.buildingDamageMultiplier = 0.3f;
                p.color = Color.valueOf("fda981");
                p.hitColor = Color.valueOf("fda981");
                bullet = p;
                break;
            }
            case LASER_BURST: {
                ContinuousLaserBulletType b = new ContinuousLaserBulletType(78f);
                b.hitColor = Pal.meltdownHit;
                b.colors = new Color[]{Pal.meltdownHit.cpy().a(0.4f), Pal.meltdownHit, Color.white};
                bullet = b;
                break;
            }
            case LASER_LANCE: {
                LaserBulletType l = new LaserBulletType(140f);
                l.colors = new Color[]{Pal.lancerLaser.cpy().a(0.4f), Pal.lancerLaser, Color.white};
                l.hitEffect = Fx.hitLancer;
                bullet = l;
                break;
            }
            default:
                return null;
        }
        WorkshopProps.CLONED_BULLETS.add(bullet);
        if(runtimeReady){
            try{
                bullet.init();
                bullet.load();
            }catch(Throwable ignored){
            }
        }
        return bullet;
    }

    private static void clearOverridePrefix(Content target, String prefix){
        ObjectMap<String, String> map = overrides.get(contentKey(target));
        if(map == null) return;
        Seq<String> remove = new Seq<>();
        for(String k : map.keys()){
            if(k.startsWith(prefix)) remove.add(k);
        }
        for(String k : remove) map.remove(k);
    }

    private static void ensureAmmoAddMarker(Content target, String ammoKey){
        String addKey = "ammoTypes.add";
        ObjectMap<String, String> map = overrides.get(contentKey(target));
        String old = map == null ? null : map.get(addKey);
        if(old != null){
            for(String token : old.split(",")){
                if(token.trim().equals(ammoKey)) return;
            }
        }
        recordOverride(kindOf(target), nameOf(target), addKey,
            old == null || old.isEmpty() ? ammoKey : old + "," + ammoKey);
    }

    public static boolean setLaserAmmo(Content target, String ammoKey, String preset){
        if(target == null || ammoKey == null) return false;
        Field ammoField = WorkshopProps.findField(target.getClass(), "ammoTypes");
        if(ammoField == null) return false;
        Object mapObj = WorkshopProps.get(ammoField, target);
        if(!(mapObj instanceof ObjectMap<?, ?> raw)) return false;
        MappableContent key = content.byName(ammoKey);
        BulletType laser = newLaserBullet(preset);
        if(key == null || laser == null) return false;
        if(!isAmmoCompatible(target, key)) return false;
        @SuppressWarnings("unchecked")
        ObjectMap<Object, Object> map = (ObjectMap<Object, Object>)raw;
        clearOverridePrefix(target, "ammoTypes." + ammoKey + ".");
        clearAmmoRemoveMarker(target, ammoKey);
        map.put(key, laser);
        ensureAmmoAddMarker(target, ammoKey);
        recordOverride(kindOf(target), nameOf(target), "ammoTypes." + ammoKey + ".@type", preset);
        refreshBlockContentCapacity();
        dirty = true;
        return true;
    }

    public static boolean setLaserShootType(Content target, String preset){
        if(target == null) return false;
        Field f = WorkshopProps.findField(target.getClass(), "shootType");
        BulletType laser = newLaserBullet(preset);
        if(f == null || laser == null || !WorkshopProps.set(f, target, laser)) return false;
        clearOverridePrefix(target, "shootType.");
        recordOverride(kindOf(target), nameOf(target), "shootType.@type", preset);
        dirty = true;
        return true;
    }

    public static void recordOverride(String kind, String target, String path, String value){
        String k = key(kind, target);
        ObjectMap<String, String> map = overrides.get(k);
        if(map == null){
            map = new OrderedMap<>();
            overrides.put(k, map);
        }
        map.put(path, value == null ? "" : value);
        dirty = true;
        Def d = defByKey.get(k);
        if(d != null) d.modifiedAt = System.currentTimeMillis();
    }

    public static void clearOverrides(String kind, String target){
        String k = key(kind, target);
        overrides.remove(k);
        appliedOverrides.remove(k);
        dirty = true;
    }

    /** Applies one property to live content. */
    public static boolean applyProperty(Content target, String path, String value){
        if(target == null || path == null) return false;
        try{
            if(target instanceof Turret turret && "@coolant".equals(path)){
                return applyCoolantEnabled(turret, "1".equals(value));
            }
            if(target instanceof Turret turret && "@coolantRequired".equals(path)){
                return applyCoolantRequired(turret, "1".equals(value));
            }
            if(target instanceof Turret turret && "@powerUse".equals(path)){
                try{
                    return setTurretPowerConsumption(turret, Float.parseFloat(value));
                }catch(Throwable ignored){
                    return false;
                }
            }
            if(target instanceof Turret turret && "@powerAmmo".equals(path)){
                if("1".equals(value)) return addPowerAmmo(turret);
                if("0".equals(value)) return removePowerAmmo(turret);
                return true;
            }
            if(target instanceof Turret turret && path != null
                && (path.equals("coolant.include") || path.equals("coolant.exclude"))){
                if(turret.coolant instanceof WorkshopCoolant wc){
                    ObjectSet<String> set = "coolant.include".equals(path) ? wc.included : wc.excluded;
                    set.clear();
                    if(value != null){
                        for(String token : value.split(",")){
                            if(!token.trim().isEmpty()) set.add(token.trim());
                        }
                    }
                    wc.rebuildFilter();
                    turret.reinitializeConsumers();
                    syncCoolantGateFilter(turret);
                }
                return true;
            }
            if(target instanceof Block drill && isDrillBlock(drill) && "drillBoost.include".equals(path)){
                Seq<String> names = new Seq<>();
                if(value != null){
                    for(String token : value.split(",")){
                        if(!token.trim().isEmpty()) names.add(token.trim());
                    }
                }
                applyDrillBoostLiquids(drill, names);
                return true;
            }
            if(target instanceof Turret turret && path != null && path.startsWith("coolant.rates.")){
                if(turret.coolant instanceof WorkshopCoolant wc){
                    try{
                        wc.fireRates.put(path.substring("coolant.rates.".length()), Float.parseFloat(value));
                    }catch(Throwable ignored){
                    }
                }
                return true;
            }
            if(target instanceof Turret && "shootType.@type".equals(path)){
                Field f = WorkshopProps.findField(target.getClass(), "shootType");
                BulletType laser = newLaserBullet(value);
                boolean ok = f != null && laser != null && WorkshopProps.set(f, target, laser);
                if(ok) reloadBulletTree(laser);
                return ok;
            }
            if(target instanceof Block b && "requirements".equals(path)){
                b.requirements = WorkshopProps.parseRequirements(value);
                return true;
            }
            if(target instanceof UnitFactory factory && "plans".equals(path)){
                return applyPlans(factory, value);
            }
            if(path.startsWith("ammoTypes.")){
                return applyAmmoProperty(target, path, value);
            }
            if(target instanceof Turret && path != null && path.startsWith("powerAmmo.")){
                BulletType bullet = powerAmmos.get(nameOf(target));
                if(bullet == null){
                    bullet = cloneOwned(Bullets.placeholder);
                    powerAmmos.put(nameOf(target), bullet);
                }
                return applyBulletPath(bullet, path.substring("powerAmmo.".length()), value);
            }
            if(path.startsWith("shootType.")){
                Field f = WorkshopProps.findField(target.getClass(), "shootType");
                if(f == null) return false;
                Object o = WorkshopProps.get(f, target);
                if(o instanceof BulletType bullet){
                    if(!isOwned(bullet)){
                        BulletType clone = cloneOwned(bullet);
                        if(!WorkshopProps.set(f, target, clone)) return false;
                        bullet = clone;
                    }
                    return applyBulletPath(bullet, path.substring("shootType.".length()), value);
                }
                return false;
            }
            if(path.startsWith("weapons.") && target instanceof UnitType u){
                String rest = path.substring("weapons.".length());
                int dot = rest.indexOf('.');
                if(dot < 0) return false;
                int index;
                try{
                    index = Integer.parseInt(rest.substring(0, dot));
                }catch(Throwable t){
                    return false;
                }
                if(index < 0 || index >= u.weapons.size) return false;
                Weapon w = u.weapons.get(index);
                String sub = rest.substring(dot + 1);
                if(sub.startsWith("bullet.")){
                    if(!isOwned(w.bullet)){
                        w.bullet = cloneOwned(w.bullet);
                    }
                    return applyBulletPath(w.bullet, sub.substring("bullet.".length()), value);
                }
                return WorkshopProps.setPath(w, sub, value);
            }
            boolean ok = WorkshopProps.setPath(target, path, value);
            if(ok && target instanceof Turret t){
                if(path != null && path.startsWith("coolant.") && t.coolant != null){
                    //Filter fields (allowLiquid/allowGas/maxTemp/...) are
                    //cached in liquidFilter; rebuild those arrays in place.
                    t.reinitializeConsumers();
                }
                //Changing the number of recoil slots must not leave existing
                //TurretBuild.curRecoils arrays shorter than the loop in updateTile.
                int slots = Math.max(0, t.recoils);
                for(mindustry.gen.Building b : mindustry.gen.Groups.build){
                    if(b != null && b.block == target && b instanceof Turret.TurretBuild tb){
                        ensureRecoilBuffer(tb, slots);
                    }
                }
                if("recoils".equals(path)){
                    applyAutoMultiBarrel(t);
                }
            }
            return ok;
        }catch(Throwable t){
            Log.err("[dsh-planet] workshop: apply property @ failed", path, t);
            return false;
        }
    }

    /** Grows (never shrinks) a turret building's per-barrel recoil buffer to at least `slots` entries. */
    public static void ensureRecoilBuffer(Turret.TurretBuild tb, int slots){
        if(tb == null || slots <= 0) return;
        if(tb.curRecoils == null){
            tb.curRecoils = new float[slots];
        }else if(tb.curRecoils.length < slots){
            float[] next = new float[slots];
            System.arraycopy(tb.curRecoils, 0, next, 0, tb.curRecoils.length);
            tb.curRecoils = next;
        }
    }

    /**
     * Multi-barrel fire is configured automatically from the recoil slot count:
     * recoils = N makes the turret alternate its shots between N barrels.
     */
    public static void applyAutoMultiBarrel(Turret turret){
        if(turret == null) return;
        int n = turret.recoils;
        if(n <= 0) return;

        ShootPattern pattern = turret.shoot;
        if(pattern instanceof ShootAlternate sa){
            sa.barrels = n;
            return;
        }
        if(pattern instanceof ShootBarrel sb){
            int existing = sb.barrels == null ? 1 : Math.max(1, sb.barrels.length / 3);
            if(existing == n) return;
        }
        float spread = -1f;
        if(pattern instanceof ShootBarrel sb && sb.barrels != null && sb.barrels.length >= 6){
            float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
            int count = sb.barrels.length / 3;
            for(int i = 0; i + 2 < sb.barrels.length; i += 3){
                minX = Math.min(minX, sb.barrels[i]);
                maxX = Math.max(maxX, sb.barrels[i]);
            }
            if(count > 1 && maxX > minX) spread = (maxX - minX) / (count - 1);
        }
        if(spread <= 0f) spread = Math.max(2f, turret.size * 1.5f);

        ShootAlternate alt = new ShootAlternate(spread);
        alt.barrels = n;
        if(pattern != null){
            alt.shots = pattern.shots;
            alt.shotDelay = pattern.shotDelay;
            alt.firstShotDelay = pattern.firstShotDelay;
        }
        turret.shoot = alt;
    }

    private static boolean applyAmmoProperty(Content target, String path, String value){
        Field ammoField = WorkshopProps.findField(target.getClass(), "ammoTypes");
        if(ammoField == null) return false;
        Object mapObj = WorkshopProps.get(ammoField, target);
        if(!(mapObj instanceof ObjectMap<?, ?> raw)) return false;
        @SuppressWarnings("unchecked")
        ObjectMap<Object, Object> map = (ObjectMap<Object, Object>)raw;
        String rest = path.substring("ammoTypes.".length());
        int dot = rest.indexOf('.');
        String keyName = dot < 0 ? rest : rest.substring(0, dot);

        if("add".equals(keyName)){
            if(value == null || value.isEmpty()) return true;
            for(String token : value.split(",")){
                String n = token.trim();
                if(n.isEmpty()) continue;
                MappableContent key = content.byName(n);
                if(key == null || map.containsKey(key) || !isAmmoCompatible(target, key)) continue;
                map.put(key, newDefaultBullet(map));
            }
            return true;
        }
        MappableContent key = content.byName(keyName);
        if(key == null) return false;
        if(!isAmmoCompatible(target, key)) return true;
        if(dot >= 0 && "@type".equals(rest.substring(dot + 1))){
            BulletType laser = newLaserBullet(value);
            if(laser == null) return false;
            map.put(key, laser);
            reloadBulletTree(laser);
            return true;
        }
        if(dot < 0){
            //remove marker
            if("remove".equals(value)){
                map.remove(key);
                return true;
            }
            return false;
        }
        Object current = map.get(key);
        BulletType bullet;
        if(current instanceof BulletType b){
            bullet = b;
        }else{
            bullet = newDefaultBullet(map);
            map.put(key, bullet);
        }
        if(!isOwned(bullet)){
            BulletType clone = cloneOwned(bullet);
            map.put(key, clone);
            bullet = clone;
        }
        String fieldPath = rest.substring(dot + 1);
        return applyBulletPath(bullet, fieldPath, value);
    }

    private static BulletType newDefaultBullet(ObjectMap<Object, Object> map){
        for(Object v : map.values()){
            if(v instanceof BulletType b){
                return WorkshopProps.cloneBullet(b);
            }
        }
        return WorkshopProps.cloneBullet(Bullets.placeholder);
    }

    private static boolean applyBulletPath(BulletType root, String rel, String value){
        boolean ok = applyBulletPathValue(root, rel, value);
        if(ok) reloadBulletTree(root);
        return ok;
    }

    /** Bullet sprite strings only take effect after load() rebuilds front/back regions. */
    private static void reloadBulletTree(BulletType bullet){
        reloadBulletTree(bullet, 0);
    }

    private static void reloadBulletTree(BulletType bullet, int depth){
        if(bullet == null || depth > 8) return;
        try{
            bullet.load();
        }catch(Throwable ignored){
        }
        try{
            if(bullet.fragBullet != null && bullet.fragBullet != bullet){
                reloadBulletTree(bullet.fragBullet, depth + 1);
            }
            if(bullet.spawnBullets != null){
                for(BulletType child : bullet.spawnBullets){
                    if(child != null && child != bullet) reloadBulletTree(child, depth + 1);
                }
            }
        }catch(Throwable ignored){
        }
    }

    private static boolean applyBulletPathValue(BulletType root, String rel, String value){
        String[] parts = rel.split("\\.");
        if(parts.length == 1 && "fragBullet".equals(parts[0])){
            Field fragField = WorkshopProps.findField(root.getClass(), "fragBullet");
            if(fragField == null) return false;
            if("remove".equals(value)){
                WorkshopProps.set(fragField, root, null);
                Field countField = WorkshopProps.findField(root.getClass(), "fragBullets");
                if(countField != null){
                    try{
                        countField.setAccessible(true);
                        countField.setInt(root, 0);
                    }catch(Throwable ignored){
                    }
                }
                return true;
            }
            if("add".equals(value) || "true".equals(value)){
                Object existing = WorkshopProps.get(fragField, root);
                BulletType child = existing instanceof BulletType b
                    ? (isOwned(b) ? b : cloneOwned(b))
                    : newFragBullet(root);
                return child != null && WorkshopProps.set(fragField, root, child);
            }
            return false;
        }
        BulletType cur = root;
        for(int i = 0; i < parts.length - 1; i++){
            if("fragBullet".equals(parts[i])){
                Field f = WorkshopProps.findField(cur.getClass(), "fragBullet");
                if(f == null) return false;
                Object childObj = WorkshopProps.get(f, cur);
                BulletType child;
                if(childObj instanceof BulletType b){
                    child = isOwned(b) ? b : cloneOwned(b);
                }else{
                    child = newFragBullet(cur);
                }
                if(child == null || !WorkshopProps.set(f, cur, child)){
                    return false;
                }
                cur = child;
            }else{
                StringBuilder sb = new StringBuilder();
                for(int j = i; j < parts.length; j++){
                    if(j > i) sb.append('.');
                    sb.append(parts[j]);
                }
                return WorkshopProps.setPath(cur, sb.toString(), value);
            }
        }
        String last = parts[parts.length - 1];
        Field f = WorkshopProps.findField(cur.getClass(), last);
        if(f == null || Modifier.isFinal(f.getModifiers())) return false;
        Object parsed = WorkshopProps.deserialize(f.getType(), value, WorkshopProps.get(f, cur));
        if(parsed == WorkshopProps.INVALID) return false;
        return WorkshopProps.set(f, cur, parsed);
    }

    private static BulletType newFragBullet(BulletType parent){
        BulletType frag = WorkshopProps.cloneBullet(Bullets.placeholder);
        frag.damage = Math.max(1f, parent.damage * 0.5f);
        frag.speed = Math.max(1f, parent.speed);
        frag.lifetime = Math.max(10f, parent.lifetime * 0.6f);
        frag.fragBullets = 0;
        frag.fragBullet = null;
        if(runtimeReady){
            try{
                frag.init();
                frag.load();
            }catch(Throwable ignored){
            }
        }
        WorkshopProps.CLONED_BULLETS.add(frag);
        return frag;
    }

    /** Resolves the BulletType addressed by an editor prefix such as ammoTypes.titanium or ...fragBullet. */
    public static @Nullable BulletType bulletAt(Content target, String prefix){
        if(target == null || prefix == null || prefix.isEmpty()) return null;
        try{
            if(prefix.startsWith("ammoTypes.")){
                String rest = prefix.substring("ammoTypes.".length());
                int dot = rest.indexOf('.');
                String keyName = dot < 0 ? rest : rest.substring(0, dot);
                BulletType root = ammoBullet(target, keyName);
                return walkFrag(root, dot < 0 ? "" : rest.substring(dot + 1));
            }
            if(target instanceof Turret && (prefix.equals("powerAmmo") || prefix.startsWith("powerAmmo."))){
                BulletType root = powerAmmos.get(nameOf(target));
                return walkFrag(root, prefix.equals("powerAmmo") ? "" : prefix.substring("powerAmmo.".length()));
            }
            if(prefix.equals("shootType") || prefix.startsWith("shootType.")){
                Field f = WorkshopProps.findField(target.getClass(), "shootType");
                if(f == null) return null;
                Object o = WorkshopProps.get(f, target);
                return o instanceof BulletType root
                    ? walkFrag(root, prefix.substring("shootType".length()).replaceFirst("^\\.", ""))
                    : null;
            }
            if(prefix.startsWith("weapons.") && target instanceof UnitType u){
                String rest = prefix.substring("weapons.".length());
                int dot = rest.indexOf('.');
                if(dot < 0) return null;
                int index = Integer.parseInt(rest.substring(0, dot));
                if(index < 0 || index >= u.weapons.size) return null;
                String sub = rest.substring(dot + 1);
                if(!sub.startsWith("bullet")) return null;
                BulletType root = u.weapons.get(index).bullet;
                return walkFrag(root, sub.length() > 6 ? sub.substring(7) : "");
            }
        }catch(Throwable ignored){
        }
        return null;
    }

    private static @Nullable BulletType walkFrag(@Nullable BulletType root, String nested){
        BulletType cur = root;
        if(cur == null || nested == null || nested.isEmpty()) return cur;
        for(String part : nested.split("\\.")){
            if(!"fragBullet".equals(part)) return null;
            Field f = WorkshopProps.findField(cur.getClass(), "fragBullet");
            if(f == null) return null;
            Object child = WorkshopProps.get(f, cur);
            if(!(child instanceof BulletType b)) return null;
            cur = b;
        }
        return cur;
    }

    /** Creates/owns the fragBullet of the bullet at the editor prefix and records the creation. */
    public static @Nullable BulletType ensureFragBullet(Content target, String prefix){
        BulletType parent = bulletAt(target, prefix);
        if(parent == null) return null;
        Field fragField = WorkshopProps.findField(parent.getClass(), "fragBullet");
        if(fragField == null) return null;
        Object existing = WorkshopProps.get(fragField, parent);
        BulletType frag;
        if(existing instanceof BulletType b){
            frag = b;
            if(!isOwned(frag)){
                frag = cloneOwned(frag);
                if(!WorkshopProps.set(fragField, parent, frag)) return null;
            }
        }else{
            frag = newFragBullet(parent);
            if(!WorkshopProps.set(fragField, parent, frag)) return null;
            parent.fragBullets = 0;
            recordOverride(kindOf(target), nameOf(target), prefix + ".fragBullets", "0");
            recordOverride(kindOf(target), nameOf(target), prefix + ".fragBullet", "add");
        }
        return frag;
    }

    /** Removes the fragBullet and clears all its sub-overrides. */
    public static boolean removeFragBullet(Content target, String prefix){
        BulletType parent = bulletAt(target, prefix);
        if(parent == null) return false;
        Field fragField = WorkshopProps.findField(parent.getClass(), "fragBullet");
        if(fragField == null) return false;
        clearOverridePrefix(target, prefix + ".fragBullet.");
        WorkshopProps.set(fragField, parent, null);
        parent.fragBullets = 0;
        recordOverride(kindOf(target), nameOf(target), prefix + ".fragBullet", "remove");
        recordOverride(kindOf(target), nameOf(target), prefix + ".fragBullets", "0");
        return true;
    }

    public static boolean isOwned(BulletType b){
        return b != null && WorkshopProps.CLONED_BULLETS.contains(b);
    }

    public static BulletType cloneOwned(BulletType src){
        BulletType clone = WorkshopProps.cloneBullet(src);
        if(runtimeReady){
            try{
                clone.init();
                clone.load();
            }catch(Throwable ignored){
            }
        }
        return clone;
    }

    /** Makes a bullet private to the owner and records any subsequent edits. */
    public static @Nullable BulletType privatizeAmmoBullet(Content target, String itemName){
        Field ammoField = WorkshopProps.findField(target.getClass(), "ammoTypes");
        if(ammoField == null) return null;
        Object mapObj = WorkshopProps.get(ammoField, target);
        if(!(mapObj instanceof ObjectMap<?, ?> raw)) return null;
        @SuppressWarnings("unchecked")
        ObjectMap<Object, Object> map = (ObjectMap<Object, Object>)raw;
        MappableContent key = content.byName(itemName);
        if(key == null) return null;
        Object v = map.get(key);
        if(!(v instanceof BulletType bullet)) return null;
        if(!isOwned(bullet)){
            bullet = cloneOwned(bullet);
            map.put(key, bullet);
        }
        return bullet;
    }

    public static @Nullable BulletType ammoBullet(Content target, String itemName){
        Field ammoField = WorkshopProps.findField(target.getClass(), "ammoTypes");
        if(ammoField == null) return null;
        Object mapObj = WorkshopProps.get(ammoField, target);
        if(!(mapObj instanceof ObjectMap<?, ?> raw)) return null;
        @SuppressWarnings("unchecked")
        ObjectMap<Object, Object> map = (ObjectMap<Object, Object>)raw;
        MappableContent key = content.byName(itemName);
        if(key == null) return null;
        Object v = map.get(key);
        return v instanceof BulletType b ? b : null;
    }

    public static Seq<String> ammoKeys(Content target){
        Seq<String> out = new Seq<>();
        Field ammoField = WorkshopProps.findField(target.getClass(), "ammoTypes");
        if(ammoField == null) return out;
        Object mapObj = WorkshopProps.get(ammoField, target);
        if(!(mapObj instanceof ObjectMap<?, ?> raw)) return out;
        for(Object k : raw.keys()){
            if(k instanceof MappableContent m) out.add(m.name);
        }
        return out;
    }

    public static boolean addAmmo(Content target, String itemName){
        Field ammoField = WorkshopProps.findField(target.getClass(), "ammoTypes");
        if(ammoField == null) return false;
        Object mapObj = WorkshopProps.get(ammoField, target);
        if(!(mapObj instanceof ObjectMap<?, ?> raw)) return false;
        @SuppressWarnings("unchecked")
        ObjectMap<Object, Object> map = (ObjectMap<Object, Object>)raw;
        MappableContent key = content.byName(itemName);
        if(key == null || map.containsKey(key)) return false;
        if(!isAmmoCompatible(target, key)) return false;
        map.put(key, newDefaultBullet(map));
        clearAmmoRemoveMarker(target, itemName);
        String addKey = "ammoTypes.add";
        String old = null;
        ObjectMap<String, String> ov = overrides.get(contentKey(target));
        if(ov != null) old = ov.get(addKey);
        String now = old == null || old.isEmpty() ? itemName : old + "," + itemName;
        recordOverride(kindOf(target), nameOf(target), addKey, now);
        refreshBlockContentCapacity();
        dirty = true;
        return true;
    }

    public static boolean removeAmmo(Content target, String itemName){
        Field ammoField = WorkshopProps.findField(target.getClass(), "ammoTypes");
        if(ammoField == null) return false;
        Object mapObj = WorkshopProps.get(ammoField, target);
        if(!(mapObj instanceof ObjectMap<?, ?> raw)) return false;
        @SuppressWarnings("unchecked")
        ObjectMap<Object, Object> map = (ObjectMap<Object, Object>)raw;
        MappableContent key = content.byName(itemName);
        if(key == null) return false;
        map.remove(key);
        ObjectMap<String, String> ov = overrides.get(contentKey(target));
        if(ov != null){
            String add = ov.get("ammoTypes.add");
            if(add != null){
                Seq<String> keep = new Seq<>();
                for(String s : add.split(",")){
                    if(!s.trim().isEmpty() && !s.trim().equals(itemName)) keep.add(s.trim());
                }
                ov.put("ammoTypes.add", keep.toString(","));
            }
            Seq<String> removeKeys = new Seq<>();
            String prefix = "ammoTypes." + itemName + ".";
            for(String k : ov.keys()){
                if(k.startsWith(prefix)) removeKeys.add(k);
            }
            for(String k : removeKeys) ov.remove(k);
        }
        //Persist the removal: otherwise the next content load copies the
        //template's ammoTypes map again and the original ammo reappears.
        recordOverride(kindOf(target), nameOf(target), "ammoTypes." + itemName, "remove");
        refreshBlockContentCapacity();
        dirty = true;
        return true;
    }

    private static void clearAmmoRemoveMarker(Content target, String itemName){
        ObjectMap<String, String> ov = overrides.get(contentKey(target));
        if(ov != null && "remove".equals(ov.get("ammoTypes." + itemName))){
            ov.remove("ammoTypes." + itemName);
        }
    }

    /** ItemTurret maps are keyed by Item; LiquidTurret maps by Liquid. */
    public static boolean isAmmoCompatible(Content target, MappableContent key){
        if(target instanceof ItemTurret) return key instanceof Item;
        if(target instanceof LiquidTurret || target instanceof ContinuousLiquidTurret){
            return key instanceof Liquid;
        }
        return true;
    }

    /* ------------------------------------------------------------------ */
    /* Unit factory plans                                                 */
    /* ------------------------------------------------------------------ */

    public static String serializePlans(UnitFactory factory){
        if(factory == null || factory.plans == null) return "";
        StringBuilder sb = new StringBuilder();
        for(UnitFactory.UnitPlan plan : factory.plans){
            if(plan == null || plan.unit == null) continue;
            if(sb.length() > 0) sb.append(';');
            sb.append(plan.unit.name).append(':').append(trimFloat(plan.time)).append(':');
            ItemStack[] req = plan.requirements == null ? ItemStack.empty : plan.requirements;
            for(int i = 0; i < req.length; i++){
                if(req[i] == null || req[i].item == null) continue;
                if(i > 0) sb.append(',');
                sb.append(req[i].item.name).append('=').append(req[i].amount);
            }
        }
        return sb.toString();
    }

    private static String trimFloat(float f){
        if(Math.abs(f - Math.round(f)) < 0.0001f) return String.valueOf(Math.round(f));
        String s = String.format(java.util.Locale.ROOT, "%.3f", f);
        while(s.contains(".") && (s.endsWith("0") || s.endsWith("."))) s = s.substring(0, s.length() - 1);
        return s;
    }

    public static boolean applyPlans(UnitFactory factory, String text){
        if(factory == null) return false;
        Seq<UnitFactory.UnitPlan> plans = new Seq<>();
        if(text != null && !text.trim().isEmpty()){
            for(String token : text.split(";")){
                if(token.trim().isEmpty()) continue;
                String[] parts = token.split(":", 3);
                UnitType unit = content.unit(parts[0].trim());
                if(unit == null) continue;
                float time = 60f;
                if(parts.length > 1){
                    try{
                        time = Float.parseFloat(parts[1].trim());
                    }catch(Throwable ignored){
                    }
                }
                ItemStack[] reqs = ItemStack.empty;
                if(parts.length > 2){
                    Seq<ItemStack> list = new Seq<>();
                    for(String r : parts[2].split(",")){
                        String[] p = r.split("=");
                        if(p.length < 2) continue;
                        Item item = content.item(p[0].trim());
                        if(item == null) continue;
                        int amount = 1;
                        try{
                            amount = Math.max(1, Integer.parseInt(p[1].trim()));
                        }catch(Throwable ignored){
                        }
                        list.add(new ItemStack(item, amount));
                    }
                    reqs = list.toArray(ItemStack.class);
                }
                plans.add(new UnitFactory.UnitPlan(unit, time, reqs));
            }
        }
        factory.plans = plans;
        rebindUnitFactory(factory);
        return true;
    }

    /**
     * A copied UnitFactory shares template config lambdas and ConsumeItemDynamic
     * closures unless they are rebuilt. Rebind every callback/consumer to the
     * custom factory so custom plans, custom unit resources and in-game unit
     * switching use this block's plans instead of the vanilla template's.
     */
    public static void rebindUnitFactory(Content c){
        if(!(c instanceof UnitFactory factory)) return;
        factory.config(Integer.class, (UnitFactory.UnitFactoryBuild build, Integer i) -> {
            if(!factory.configurable) return;
            if(build.currentPlan == i) return;
            build.currentPlan = i < 0 || i >= factory.plans.size ? -1 : i;
            build.progress = 0;
            if(build.command != null && (build.unit() == null || !build.unit().commands.contains(build.command))){
                build.command = null;
            }
        });
        factory.config(UnitType.class, (UnitFactory.UnitFactoryBuild build, UnitType val) -> {
            if(!factory.configurable) return;
            int next = factory.plans.indexOf(p -> p.unit == val);
            if(build.currentPlan == next) return;
            build.currentPlan = next;
            build.progress = 0;
            if(build.command != null && val != null && !val.commands.contains(build.command)){
                build.command = null;
            }
        });
        factory.config(mindustry.ai.UnitCommand.class,
            (UnitFactory.UnitFactoryBuild build, mindustry.ai.UnitCommand command) -> build.command = command);
        factory.configClear((UnitFactory.UnitFactoryBuild build) -> build.command = null);
        factory.removeConsumers(cons -> cons instanceof ConsumeItemDynamic);
        factory.consume(new ConsumeItemDynamic((UnitFactory.UnitFactoryBuild e) ->
            e.currentPlan != -1 && e.currentPlan >= 0 && e.currentPlan < factory.plans.size
                ? factory.plans.get(e.currentPlan).requirements : ItemStack.empty));
        factory.reinitializeConsumers();
        factory.configurable = factory.plans.size > 1;
        try{
            factory.initCapacities();
        }catch(Throwable ignored){
        }
    }

    /* ------------------------------------------------------------------ */
    /* Visuals                                                            */
    /* ------------------------------------------------------------------ */

    public static Visual visualOf(String kind, String target, boolean create){
        String k = key(kind, target);
        Visual v = visualByKey.get(k);
        if(v == null && create){
            v = new Visual();
            v.kind = kind;
            v.target = target;
            visuals.add(v);
            visualByKey.put(k, v);
        }
        return v;
    }

    /** New turret visual hierarchy/animation data stored on the custom Def. */
    public static @Nullable TurretVisualData turretVisualData(Content c, boolean create){
        Def d = defOf(c);
        if(d == null) return null;
        if(d.turretVisual == null && create) d.turretVisual = new TurretVisualData();
        return d.turretVisual;
    }

    public static void saveTurretVisualData(Content c, TurretVisualData data){
        Def d = defOf(c);
        if(d == null) return;
        d.turretVisual = data;
        d.modifiedAt = System.currentTimeMillis();
        dirty = true;
        save();
    }

    public static @Nullable DrillVisualData drillVisualData(Content c, boolean create){
        Def d = defOf(c);
        if(d == null) return null;
        if(d.drillVisual == null && create) d.drillVisual = new DrillVisualData();
        return d.drillVisual;
    }

    public static void saveDrillVisualData(Content c, DrillVisualData data){
        Def d = defOf(c);
        if(d == null) return;
        d.drillVisual = data;
        d.modifiedAt = System.currentTimeMillis();
        dirty = true;
        save();
    }

    public static @Nullable ConveyorVisualData conveyorVisualData(Content c, boolean create){
        Def d = defOf(c);
        if(d == null) return null;
        if(d.conveyorVisual == null && create) d.conveyorVisual = new ConveyorVisualData();
        return d.conveyorVisual;
    }

    public static @Nullable BlockTextureData blockTextureData(Content c, boolean create){
        Def d = defOf(c);
        if(d == null) return null;
        if(d.blockTextures == null && create) d.blockTextures = new BlockTextureData();
        return d.blockTextures;
    }

    public static @Nullable ConduitVisualData conduitVisualData(Content c, boolean create){
        Def d = defOf(c);
        if(d == null) return null;
        if(d.conduitVisual == null && create) d.conduitVisual = new ConduitVisualData();
        return d.conduitVisual;
    }

    public static void saveConduitVisualData(Content c, ConduitVisualData data){
        Def d = defOf(c);
        if(d == null) return;
        d.conduitVisual = data;
        d.modifiedAt = System.currentTimeMillis();
        dirty = true;
        save();
        applyConduitTextures(c);
    }

    public static @Nullable DrillVisualData generatorVisualData(Content c, boolean create){
        Def d = defOf(c);
        if(d == null) return null;
        if(d.generatorVisual == null && create) d.generatorVisual = new DrillVisualData();
        return d.generatorVisual;
    }

    public static void saveGeneratorVisualData(Content c, DrillVisualData data){
        Def d = defOf(c);
        if(d == null) return;
        d.generatorVisual = data;
        d.modifiedAt = System.currentTimeMillis();
        dirty = true;
        save();
        applyGeneratorVisual(c);
    }

    public static void applyGeneratorVisual(Content c){
        if(!(c instanceof PowerGenerator generator) || !(c instanceof Block block)) return;
        Def d = defOf(c);
        if(d == null || d.generatorVisual == null || !d.generatorVisual.hasAnyTexture()) return;
        DrillVisualData gv = d.generatorVisual;
        applyGeneratorTemplateHints(c, block, gv);
        Content templateContent = templateOf(c);
        if(templateContent instanceof Block tb
            && hasBlurSpinDrawer(drawerOf(tb)) && hasLegacyBlurLayer(gv)){
            //Legacy auto-import: run=region plus always-on blur layer. Skip
            //the overlay until GeneratorVisualEditor migrates it to
            //idle=region / run=blurRegion; otherwise the always-on blur layer
            //makes the imported turbine look white / washed out.
            return;
        }
        boolean onlyBase = gv.baseTexture != null && !gv.baseTexture.isEmpty()
            && (gv.idle == null || gv.idle.texture == null || gv.idle.texture.isEmpty())
            && (gv.run == null || gv.run.texture == null || gv.run.texture.isEmpty())
            && (gv.release == null || gv.release.texture == null || gv.release.texture.isEmpty())
            && (gv.layers == null || gv.layers.length == 0);
        if(onlyBase){
            if(templateContent instanceof Block tb && hasAnimatedGeneratorDrawer(drawerOf(tb))) return;
        }
        DrawBlock drawer = drawerOf(block);
        if(drawer == null) return;
        if(drawer instanceof WorkshopGeneratorOverlayDrawer) return;
        //Replace the template drawer instead of appending an overlay: the
        //overlay already renders base + phases + warmup/turbine/cap/liquid
        //layers in the original order. Appending would draw warmup/turbines
        //twice (additive orange becomes too bright/white and colors differ
        //from the original).
        generator.drawer = new WorkshopGeneratorOverlayDrawer();
    }

    private static void applyGeneratorTemplateHints(Content c, Block block, DrillVisualData gv){
        Content template = templateOf(c);
        if(!(template instanceof Block tb) || gv == null) return;
        DrawBlock td = drawerOf(tb);
        if(td == null) return;
        Seq<DrawBlock> parts = new Seq<>();
        flattenDrawer(td, parts);
        int defaultIndex = -1;
        for(int i = 0; i < parts.size; i++){
            if(parts.get(i) instanceof mindustry.world.draw.DrawDefault) defaultIndex = i;
        }
        if(defaultIndex >= 0){
            boolean texturedBefore = false;
            for(int i = 0; i < defaultIndex; i++){
                DrawBlock part = parts.get(i);
                if(part != null && !(part instanceof mindustry.world.draw.DrawDefault)){
                    texturedBefore = true;
                    break;
                }
            }
            gv.baseTop = texturedBefore;
        }
        mindustry.world.draw.DrawPlasma plasma = null;
        for(DrawBlock part : parts){
            if(part instanceof mindustry.world.draw.DrawPlasma p){
                plasma = p;
                break;
            }
        }
        if(plasma != null && gv.layers != null){
            int count = plasma.regions != null && plasma.regions.length > 0
                ? plasma.regions.length : Math.max(1, plasma.plasmas);
            for(DrillVisualData.Layer layer : gv.layers){
                if(layer == null || layer.name == null || !layer.name.startsWith("plasma ")) continue;
                if(layer.color != null && !layer.color.isEmpty() && layer.pulseMag > 0f) continue;
                int index = 0;
                try{
                    index = Integer.parseInt(layer.name.substring("plasma ".length()).trim()) - 1;
                }catch(Throwable ignored){
                }
                index = Math.max(0, Math.min(count - 1, index));
                Color col = plasma.plasma1.cpy().lerp(plasma.plasma2, index / (float)Math.max(1, count));
                layer.color = WorkshopProps.colorHex(col, true);
                layer.alpha = 0.3f;
                layer.pulseMag = 0.3f + index * 0.05f;
                layer.pulseScl = 2f + index * 2f;
                layer.warmupAlpha = true;
                layer.additive = true;
            }
        }
    }

    private static void flattenDrawer(DrawBlock drawer, Seq<DrawBlock> out){
        if(drawer == null) return;
        if(drawer instanceof DrawMulti multi && multi.drawers != null){
            for(DrawBlock part : multi.drawers) flattenDrawer(part, out);
        }else{
            out.add(drawer);
        }
    }

    private static boolean hasLegacyBlurLayer(DrillVisualData gv){
        if(gv == null || gv.layers == null || gv.run == null
            || gv.run.texture == null || gv.run.texture.isEmpty()) return false;
        for(DrillVisualData.Layer layer : gv.layers){
            if(layer != null && "blur".equals(layer.name)
                && layer.texture != null && !layer.texture.isEmpty()) return true;
        }
        return false;
    }

    private static boolean hasBlurSpinDrawer(@Nullable DrawBlock drawer){
        if(drawer == null) return false;
        if(drawer instanceof mindustry.world.draw.DrawBlurSpin) return true;
        if(drawer instanceof mindustry.world.draw.DrawMulti multi && multi.drawers != null){
            for(DrawBlock part : multi.drawers) if(hasBlurSpinDrawer(part)) return true;
        }
        return false;
    }

    private static boolean hasAnimatedGeneratorDrawer(@Nullable DrawBlock drawer){
        if(drawer == null) return false;
        if(drawer instanceof mindustry.world.draw.DrawMulti multi && multi.drawers != null){
            for(DrawBlock part : multi.drawers) if(hasAnimatedGeneratorDrawer(part)) return true;
            return false;
        }
        if(drawer instanceof mindustry.world.draw.DrawBlurSpin) return true;
        if(drawer instanceof mindustry.world.draw.DrawPlasma) return true;
        if(drawer instanceof mindustry.world.draw.DrawRegion region && Math.abs(region.rotateSpeed) > 0.0001f) return true;
        if(drawer instanceof mindustry.world.draw.DrawFrames) return true;
        return drawer instanceof mindustry.world.draw.DrawGlowRegion;
    }

    public static FactoryIoData factoryIo(Content c){
        Def d = defOf(c);
        return d == null || d.factoryIo == null ? new FactoryIoData() : d.factoryIo.copy();
    }

    public static void setFactoryIo(Content c, FactoryIoData data){
        Def d = defOf(c);
        if(d == null) return;
        d.factoryIo = data == null ? new FactoryIoData() : data.copy();
        d.modifiedAt = System.currentTimeMillis();
        dirty = true;
        save();
        applyFactoryIo(c);
    }

    public static void ensureFactoryIoDefaults(Content c){
        if(!(c instanceof Block block)) return;
        if(c instanceof WorkshopGenerator) return;
        if(!(c instanceof GenericCrafter) && !(c instanceof PowerGenerator)) return;
        Def d = defOf(c);
        if(d == null) return;
        if(d.factoryIo == null){
            FactoryIoData data = new FactoryIoData();
            Field consumeField = WorkshopProps.findField(Block.class, "consumeBuilder");
            if(consumeField != null){
                try{
                    consumeField.setAccessible(true);
                    Object value = consumeField.get(block);
                    if(value instanceof Seq<?> seq){
                        for(Object o : seq){
                            if(o instanceof ConsumeItems ci){
                                for(ItemStack stack : ci.items){
                                    if(stack != null && stack.item != null){
                                        FactoryStack fs = new FactoryStack();
                                        fs.kind = "item"; fs.name = stack.item.name; fs.amount = stack.amount;
                                        data.inputItems.add(fs);
                                    }
                                }
                            }else if(o instanceof ConsumeLiquids cls){
                                for(LiquidStack stack : cls.liquids){
                                    if(stack != null && stack.liquid != null){
                                        FactoryStack fs = new FactoryStack();
                                        fs.kind = "liquid"; fs.name = stack.liquid.name; fs.amount = stack.amount;
                                        data.inputLiquids.add(fs);
                                    }
                                }
                            }else if(o instanceof ConsumeLiquid cl && cl.liquid != null){
                                FactoryStack fs = new FactoryStack();
                                fs.kind = "liquid"; fs.name = cl.liquid.name; fs.amount = cl.amount;
                                data.inputLiquids.add(fs);
                            }
                        }
                    }
                }catch(Throwable ignored){
                }
            }
            Field outItemsField = WorkshopProps.findField(block.getClass(), "outputItems");
            Object outItemsValue = outItemsField == null ? null : WorkshopProps.get(outItemsField, block);
            if(outItemsValue instanceof ItemStack[] outputItems){
                for(ItemStack stack : outputItems){
                    if(stack != null && stack.item != null){
                        FactoryStack fs = new FactoryStack();
                        fs.kind = "item"; fs.name = stack.item.name; fs.amount = stack.amount;
                        data.outputItems.add(fs);
                    }
                }
            }else{
                Field outItemField = WorkshopProps.findField(block.getClass(), "outputItem");
                Object outItemValue = outItemField == null ? null : WorkshopProps.get(outItemField, block);
                if(outItemValue instanceof ItemStack stack && stack.item != null){
                    FactoryStack fs = new FactoryStack();
                    fs.kind = "item"; fs.name = stack.item.name; fs.amount = stack.amount;
                    data.outputItems.add(fs);
                }
            }
            Field outLiquidsField = WorkshopProps.findField(block.getClass(), "outputLiquids");
            Object outLiquidsValue = outLiquidsField == null ? null : WorkshopProps.get(outLiquidsField, block);
            if(outLiquidsValue instanceof LiquidStack[] outputLiquids){
                for(LiquidStack stack : outputLiquids){
                    if(stack != null && stack.liquid != null){
                        FactoryStack fs = new FactoryStack();
                        fs.kind = "liquid"; fs.name = stack.liquid.name; fs.amount = stack.amount;
                        data.outputLiquids.add(fs);
                    }
                }
            }else{
                Field outLiquidField = WorkshopProps.findField(block.getClass(), "outputLiquid");
                Object outLiquidValue = outLiquidField == null ? null : WorkshopProps.get(outLiquidField, block);
                if(outLiquidValue instanceof LiquidStack stack && stack.liquid != null){
                    FactoryStack fs = new FactoryStack();
                    fs.kind = "liquid"; fs.name = stack.liquid.name; fs.amount = stack.amount;
                    data.outputLiquids.add(fs);
                }
            }
            d.factoryIo = data;
        }
        applyFactoryIo(c);
    }

    public static void applyFactoryIo(Content c){
        if(!(c instanceof Block block)) return;
        if(c instanceof WorkshopGenerator) return;
        if(!(c instanceof GenericCrafter) && !(c instanceof PowerGenerator)) return;
        Def d = defOf(c);
        if(d == null || d.factoryIo == null) return;
        FactoryIoData data = d.factoryIo;
        Field consumeField = WorkshopProps.findField(Block.class, "consumeBuilder");
        if(consumeField != null){
            try{
                consumeField.setAccessible(true);
                Object value = consumeField.get(block);
                if(value instanceof Seq<?> seq){
                    seq.removeAll(o -> o instanceof ConsumeItems
                        || o instanceof ConsumeLiquid
                        || o instanceof ConsumeLiquids);
                }
            }catch(Throwable ignored){
            }
        }
        Seq<ItemStack> inputItems = new Seq<>();
        Seq<LiquidStack> inputLiquids = new Seq<>();
        Seq<ItemStack> outputItems = new Seq<>();
        Seq<LiquidStack> outputLiquids = new Seq<>();
        if(data.inputItems != null) for(FactoryStack s : data.inputItems){
            if(s == null) continue;
            Item item = content.item(s.name);
            if(item != null && !item.removed) inputItems.add(new ItemStack(item, Math.max(1, Math.round(s.amount))));
        }
        if(data.inputLiquids != null) for(FactoryStack s : data.inputLiquids){
            if(s == null) continue;
            Liquid liquid = content.liquid(s.name);
            if(liquid != null && !liquid.removed) inputLiquids.add(new LiquidStack(liquid, Math.max(0.001f, s.amount)));
        }
        if(data.outputItems != null) for(FactoryStack s : data.outputItems){
            if(s == null) continue;
            Item item = content.item(s.name);
            if(item != null && !item.removed) outputItems.add(new ItemStack(item, Math.max(1, Math.round(s.amount))));
        }
        if(data.outputLiquids != null) for(FactoryStack s : data.outputLiquids){
            if(s == null) continue;
            Liquid liquid = content.liquid(s.name);
            if(liquid != null && !liquid.removed) outputLiquids.add(new LiquidStack(liquid, Math.max(0.001f, s.amount)));
        }
        if(inputItems.size > 0) block.consumeItems(inputItems.toArray(ItemStack.class));
        if(inputLiquids.size > 0) block.consumeLiquids(inputLiquids.toArray(LiquidStack.class));
        block.reinitializeConsumers();

        ItemStack[] outItems = outputItems.size > 0 ? outputItems.toArray(ItemStack.class) : null;
        ItemStack outItem = outItems != null ? outItems[0] : null;
        LiquidStack[] outLiquids = outputLiquids.size > 0 ? outputLiquids.toArray(LiquidStack.class) : null;
        LiquidStack outLiquid = outLiquids != null ? outLiquids[0] : null;
        setBlockField(block, "outputItems", outItems);
        setBlockField(block, "outputItem", outItem);
        setBlockField(block, "outputLiquids", outLiquids);
        setBlockField(block, "outputLiquid", outLiquid);
        Field dirsField = WorkshopProps.findField(block.getClass(), "liquidOutputDirections");
        if(dirsField != null && outLiquids != null){
            Object old = WorkshopProps.get(dirsField, block);
            int[] oldDirs = old instanceof int[] arr ? arr : null;
            if(oldDirs == null || oldDirs.length < outLiquids.length){
                int[] dirs = new int[outLiquids.length];
                java.util.Arrays.fill(dirs, -1);
                if(oldDirs != null) System.arraycopy(oldDirs, 0, dirs, 0, Math.min(dirs.length, oldDirs.length));
                setBlockField(block, "liquidOutputDirections", dirs);
            }
        }
        if(outLiquids != null) setBlockField(block, "outputsLiquid", true);
        if(outItems != null || inputItems.size > 0) block.hasItems = true;
        if(outLiquids != null || inputLiquids.size > 0) block.hasLiquids = true;
    }

    private static void setBlockField(Block block, String name, Object value){
        if(block == null) return;
        Field f = WorkshopProps.findField(block.getClass(), name);
        if(f == null) return;
        try{
            f.setAccessible(true);
            f.set(block, value);
        }catch(Throwable ignored){
        }
    }

    public static void applyConduitTextures(Content c){
        if(!(c instanceof Conduit conduit)) return;
        Def d = defOf(c);
        if(d == null) return;
        Content templateContent = templateOf(c);
        Conduit template = templateContent instanceof Conduit tc ? tc : null;
        ConduitVisualData data = d.conduitVisual;
        for(int i = 0; i < ConduitVisualData.ROWS; i++){
            String topFile = data == null || data.topTextures == null || i >= data.topTextures.length
                ? "" : data.topTextures[i];
            String bottomFile = data == null || data.bottomTextures == null || i >= data.bottomTextures.length
                ? "" : data.bottomTextures[i];
            TextureRegion top = topFile == null || topFile.isEmpty() ? null
                : loadFirstFrame(topFile);
            TextureRegion bottom = bottomFile == null || bottomFile.isEmpty() ? null
                : loadFirstFrame(bottomFile);
            if(top == null && template != null && template.topRegions != null && i < template.topRegions.length){
                top = template.topRegions[i];
            }
            if(bottom == null && template != null && template.botRegions != null && i < template.botRegions.length){
                bottom = template.botRegions[i];
            }
            if(conduit.topRegions != null && i < conduit.topRegions.length && top != null) conduit.topRegions[i] = top;
            if(conduit.botRegions != null && i < conduit.botRegions.length && bottom != null) conduit.botRegions[i] = bottom;
        }
        String capFile = data == null ? "" : data.capTexture;
        TextureRegion cap = capFile == null || capFile.isEmpty() ? null : loadFirstFrame(capFile);
        if(cap == null && template != null) cap = template.capRegion;
        if(cap != null) conduit.capRegion = cap;
    }

    private static @Nullable TextureRegion loadFirstFrame(String file){
        WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(file, 1, 1);
        return loaded != null && loaded.frames.length > 0 ? loaded.frames[0] : null;
    }

    public static void ensureConduitVisualDefaults(Content c){
        if(!(c instanceof Conduit conduit) || !isCustom(c)) return;
        Def d = defOf(c);
        if(d == null) return;
        ConduitVisualData data = conduitVisualData(c, true);
        if(data.topTextures == null || data.topTextures.length < ConduitVisualData.ROWS){
            data.topTextures = new String[ConduitVisualData.ROWS];
        }
        if(data.bottomTextures == null || data.bottomTextures.length < ConduitVisualData.ROWS){
            data.bottomTextures = new String[ConduitVisualData.ROWS];
        }
        boolean changed = false;
        for(int i = 0; i < ConduitVisualData.ROWS; i++){
            if(empty(data.topTextures[i]) && conduit.topRegions != null && i < conduit.topRegions.length
                && conduit.topRegions[i] != null && conduit.topRegions[i].found()){
                String saved = WorkshopVisual.importAtlasRegion(conduit.topRegions[i],
                    nameOf(c) + "-conduit-top-" + i);
                if(saved != null){ data.topTextures[i] = saved; changed = true; }
            }
            if(empty(data.bottomTextures[i]) && conduit.botRegions != null && i < conduit.botRegions.length
                && conduit.botRegions[i] != null && conduit.botRegions[i].found()){
                String saved = WorkshopVisual.importAtlasRegion(conduit.botRegions[i],
                    nameOf(c) + "-conduit-bottom-" + i);
                if(saved != null){ data.bottomTextures[i] = saved; changed = true; }
            }
        }
        if(empty(data.capTexture) && conduit.capRegion != null && conduit.capRegion.found()){
            String saved = WorkshopVisual.importAtlasRegion(conduit.capRegion,
                nameOf(c) + "-conduit-cap");
            if(saved != null){ data.capTexture = saved; changed = true; }
        }
        if(changed) saveConduitVisualData(c, data);
        else applyConduitTextures(c);
    }

    public static boolean hasEditableBlockTextures(Content c){
        if(!(c instanceof Block b) || c instanceof Turret || c instanceof Conduit
            || c instanceof Conveyor || c instanceof StackConveyor || isDrillBlock(b)){
            return false;
        }
        return textureSlots(b).size > 0;
    }

    /** One editable TextureRegion field, including regions nested inside a Block.drawer. */
    public static class TextureSlot{
        public final Object owner;
        public final Field field;
        public final String key;
        public final String label;
        public final int index;

        TextureSlot(Object owner, Field field, String key, String label, int index){
            this.owner = owner;
            this.field = field;
            this.key = key;
            this.label = label;
            this.index = index;
        }

        public TextureRegion get(){
            try{
                field.setAccessible(true);
                Object value = field.get(owner);
                if(index >= 0 && value instanceof TextureRegion[] arr){
                    return index < arr.length ? arr[index] : null;
                }
                return value instanceof TextureRegion tr ? tr : null;
            }catch(Throwable ignored){
                return null;
            }
        }

        public void set(TextureRegion region){
            try{
                field.setAccessible(true);
                if(index >= 0){
                    Object value = field.get(owner);
                    if(value instanceof TextureRegion[] arr && index < arr.length){
                        arr[index] = region;
                    }
                }else{
                    field.set(owner, region);
                }
            }catch(Throwable ignored){
            }
        }
    }

    public static Seq<TextureSlot> textureSlots(Block b){
        Seq<TextureSlot> out = new Seq<>();
        collectTextureSlots(b, "", out);
        DrawBlock drawer = drawerOf(b);
        if(drawer != null){
            collectDrawerSlots(drawer, "drawer", out);
        }
        ObjectSet<String> seen = new ObjectSet<>();
        Seq<TextureSlot> unique = new Seq<>();
        for(TextureSlot slot : out){
            if(seen.add(slot.key)) unique.add(slot);
        }
        return unique;
    }

    public static @Nullable DrawBlock drawerOf(Block block){
        if(block == null) return null;
        Field f = WorkshopProps.findField(block.getClass(), "drawer");
        if(f == null) return null;
        try{
            f.setAccessible(true);
            Object value = f.get(block);
            return value instanceof DrawBlock db ? db : null;
        }catch(Throwable ignored){
            return null;
        }
    }

    private static void collectTextureSlots(Object owner, String prefix, Seq<TextureSlot> out){
        for(Field f : WorkshopProps.allPublicFields(owner.getClass())){
            String name = f.getName();
            if("fullIcon".equals(name) || "uiIcon".equals(name)
                || "teamRegion".equals(name) || "teamRegions".equals(name)
                || "customShadowRegion".equals(name)
                || "variantRegions".equals(name) || "variantShadowRegions".equals(name)) continue;
            if(TextureRegion.class.isAssignableFrom(f.getType())){
                String key = prefix.isEmpty() ? name : prefix + "." + name;
                out.add(new TextureSlot(owner, f, key, key, -1));
            }else if(TextureRegion[].class.isAssignableFrom(f.getType())){
                try{
                    f.setAccessible(true);
                    Object value = f.get(owner);
                    if(value instanceof TextureRegion[] arr){
                        for(int i = 0; i < arr.length; i++){
                            String key = (prefix.isEmpty() ? name : prefix + "." + name) + "[" + i + "]";
                            out.add(new TextureSlot(owner, f, key, key, i));
                        }
                    }
                }catch(Throwable ignored){
                }
            }
        }
    }

    private static void collectDrawerSlots(DrawBlock drawer, String prefix, Seq<TextureSlot> out){
        if(drawer == null) return;
        collectTextureSlots(drawer, prefix, out);
        if(drawer instanceof DrawMulti multi && multi.drawers != null){
            for(int i = 0; i < multi.drawers.length; i++){
                collectDrawerSlots(multi.drawers[i], prefix + "." + i, out);
            }
        }
    }

    public static void saveBlockTextureData(Content c, BlockTextureData data){
        Def d = defOf(c);
        if(d == null) return;
        d.blockTextures = data;
        d.modifiedAt = System.currentTimeMillis();
        dirty = true;
        save();
        applyBlockTextures(c);
    }

    public static void applyBlockTextures(Content c){
        if(!(c instanceof Block b)) return;
        Def d = defOf(c);
        if(d == null || d.blockTextures == null || d.blockTextures.textures == null) return;
        for(TextureSlot slot : textureSlots(b)){
            String file = d.blockTextures.get(slot.key);
            if(file == null || file.isEmpty()) continue;
            WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(file, 1, 1);
            if(loaded == null || loaded.frames.length == 0) continue;
            slot.set(loaded.frames[0]);
        }
    }

    public static void ensureBlockTextureDefaults(Content c){
        if(!hasEditableBlockTextures(c)) return;
        Block b = (Block)c;
        Def d = defOf(c);
        if(d == null) return;
        BlockTextureData data = blockTextureData(c, true);
        boolean changed = false;
        for(TextureSlot slot : textureSlots(b)){
            if(data.get(slot.key) != null && !data.get(slot.key).isEmpty()) continue;
            TextureRegion region = slot.get();
            if(region != null && region.found()){
                String safe = slot.key.replaceAll("[^a-zA-Z0-9._-]", "_");
                String saved = WorkshopVisual.importAtlasRegion(region,
                    nameOf(c) + "-tex-" + safe);
                if(saved != null){
                    data.set(slot.key, saved);
                    changed = true;
                }
            }
        }
        if(changed) saveBlockTextureData(c, data);
        else applyBlockTextures(c);
    }

    public static void saveConveyorVisualData(Content c, ConveyorVisualData data){
        Def d = defOf(c);
        if(d == null) return;
        d.conveyorVisual = data;
        d.modifiedAt = System.currentTimeMillis();
        dirty = true;
        save();
        if(c instanceof Block block && (block instanceof Conveyor || block instanceof StackConveyor)){
            WorkshopConveyorRenderer.install(block);
        }
    }

    public static boolean stackConveyor(Content c){
        Def d = c == null ? null : defOf(c);
        return d != null && d.stackConveyor;
    }

    public static void setStackConveyor(Content c, boolean stacked){
        if(!(c instanceof Conveyor block)) return;
        Def d = defOf(c);
        if(d == null || d.stackConveyor == stacked) return;
        if(stacked){
            d.preStackItemCapacity = block.itemCapacity;
            block.itemCapacity = Math.max(10, block.itemCapacity);
        }else if(d.preStackItemCapacity > 0){
            block.itemCapacity = d.preStackItemCapacity;
            d.preStackItemCapacity = -1;
        }
        d.stackConveyor = stacked;
        d.modifiedAt = System.currentTimeMillis();
        dirty = true;
        save();
        if(stacked) ensureStackVisualDefaults(c);
        WorkshopConveyorRenderer.install(block);
    }

    /** Copies vanilla plastanium-conveyor stack textures into workshop-textures for inspection/testing. */
    public static int copyVanillaStackTextures(Content c){
        if(!(c instanceof Conveyor) && !(c instanceof StackConveyor)) return 0;
        int copied = 0;
        try{
            Block source = Blocks.plastaniumConveyor;
            for(Field field : WorkshopProps.allPublicFields(source.getClass())){
                try{
                    Object value = field.get(source);
                    if(value instanceof TextureRegion region){
                        if(WorkshopVisual.importAtlasRegion(region,
                            nameOf(c) + "-vanilla-stack-" + field.getName()) != null) copied++;
                    }else if(value instanceof TextureRegion[] regions){
                        for(int i = 0; i < regions.length; i++){
                            if(regions[i] != null && WorkshopVisual.importAtlasRegion(regions[i],
                                nameOf(c) + "-vanilla-stack-" + field.getName() + "-" + (i + 1)) != null) copied++;
                        }
                    }
                }catch(Throwable ignored){
                }
            }
        }catch(Throwable ignored){
        }
        return copied;
    }

    /** On a stacked conveyor, import vanilla stack state/edge textures if they were not overridden yet. */
    public static void ensureStackVisualDefaults(Content c){
        boolean stackedBlock = c instanceof StackConveyor
            || (c instanceof Conveyor && stackConveyor(c));
        if(!stackedBlock || !(c instanceof Block)) return;
        Def d = defOf(c);
        if(d == null || !(Blocks.plastaniumConveyor instanceof StackConveyor src)) return;
        ConveyorVisualData data = conveyorVisualData(c, true);
        boolean changed = false;
        try{
            if(src.regions != null && src.regions.length > 0 && empty(data.stackMoveTexture)){
                String f = WorkshopVisual.importAtlasRegion(src.regions[0], nameOf(c) + "-stack-move");
                if(f != null){ data.stackMoveTexture = f; changed = true; }
            }
            if(src.regions != null && src.regions.length > 1 && empty(data.stackLoadTexture)){
                String f = WorkshopVisual.importAtlasRegion(src.regions[1], nameOf(c) + "-stack-load");
                if(f != null){ data.stackLoadTexture = f; changed = true; }
            }
            if(src.regions != null && src.regions.length > 2 && empty(data.stackUnloadTexture)){
                String f = WorkshopVisual.importAtlasRegion(src.regions[2], nameOf(c) + "-stack-unload");
                if(f != null){ data.stackUnloadTexture = f; changed = true; }
            }
            if(src.edgeRegion != null && empty(data.stackEdgeTexture)){
                String f = WorkshopVisual.importAtlasRegion(src.edgeRegion, nameOf(c) + "-stack-edge");
                if(f != null){ data.stackEdgeTexture = f; changed = true; }
            }
        }catch(Throwable ignored){
        }
        if(changed){
            d.modifiedAt = System.currentTimeMillis();
            dirty = true;
            save();
            WorkshopConveyorRenderer.install((Block)c);
        }
    }

    private static boolean empty(String s){
        return s == null || s.isEmpty();
    }

    /* ------------------------------------------------------------------ */
    /* Drill editable input liquids                                       */
    /* ------------------------------------------------------------------ */

    /** True for mining drills, beam/wall drills and liquid pumps. */
    public static boolean isDrillBlock(Content c){
        return c instanceof Drill || c instanceof BeamDrill || c instanceof WallCrafter || c instanceof Pump;
    }

    /** Game-native defense mechanics: walls / projectors, excluding cores and turrets. */
    public static boolean isDefenseMechanism(Content c){
        if(!(c instanceof Block block)) return false;
        if(block instanceof mindustry.world.blocks.storage.CoreBlock) return false;
        if(block instanceof Turret) return false;
        return block.group == BlockGroup.walls || block.group == BlockGroup.projectors
            || (block.group == BlockGroup.turrets && !(block instanceof Turret));
    }

    public static final String DRILL_MODE_GROUND = "ground";
    public static final String DRILL_MODE_WALL = "wall";
    public static final String DRILL_MODE_PUMP = "pump";

    /** Explicit mode or the natural mode of the block's class. */
    public static String drillMode(Content c){
        Def d = c == null ? null : defOf(c);
        if(d != null && d.drillMode != null && !d.drillMode.isEmpty()) return d.drillMode;
        if(c instanceof Pump) return DRILL_MODE_PUMP;
        if(c instanceof BeamDrill || c instanceof WallCrafter) return DRILL_MODE_WALL;
        return DRILL_MODE_GROUND;
    }

    public static void setDrillMode(Content c, String mode){
        Def d = c == null ? null : defOf(c);
        if(d == null) return;
        d.drillMode = mode == null ? "" : mode;
        d.modifiedAt = System.currentTimeMillis();
        dirty = true;
        save();
    }

    /** Currently configured extracted liquid for a pump (may be null). */
    public static @Nullable Liquid pumpResultLiquid(Content c){
        if(!(c instanceof Pump pump)) return null;
        Def d = defOf(c);
        String name = d == null || d.pumpResult == null ? "" : d.pumpResult;
        if(name.isEmpty() && pump instanceof SolidPump sp && sp.result != null) return sp.result;
        if(name.isEmpty()) return null;
        Content found = content.byName(name);
        return found instanceof Liquid liquid && !liquid.removed ? liquid : null;
    }

    /** Sets (or clears) the liquid a Pump should output. */
    public static boolean setPumpResultLiquid(Content target, String liquidName){
        if(!(target instanceof Pump pump)) return false;
        Def d = defOf(target);
        if(d == null) return false;
        String name = liquidName == null ? "" : liquidName.trim();
        if(!name.isEmpty()){
            Content found = content.byName(name);
            if(!(found instanceof Liquid liquid) || liquid.removed) return false;
            d.pumpResult = liquid.name;
            if(target instanceof SolidPump){
                setProperty(target, "result", liquid.name);
            }
        }else{
            d.pumpResult = "";
            if(target instanceof SolidPump && templates.get(target) instanceof SolidPump tpl && tpl.result != null){
                setProperty(target, "result", tpl.result.name);
            }
        }
        d.modifiedAt = System.currentTimeMillis();
        dirty = true;
        save();
        return true;
    }

    private static @Nullable ConsumeLiquidBase drillBoostConsumer(Block drill){
        if(drill == null) return null;
        boolean pump = drill instanceof Pump;
        Consume c = drill.findConsumer(x -> x instanceof ConsumeLiquidBase lb && (pump || lb.booster));
        return c instanceof ConsumeLiquidBase lb ? lb : null;
    }

    private static void replaceDrillBoostConsumer(Block drill, @Nullable ConsumeLiquidBase old, WorkshopCoolant coolant){
        try{
            Field f = WorkshopProps.findField(Block.class, "consumeBuilder");
            if(f == null) return;
            f.setAccessible(true);
            Object src = f.get(drill);
            if(!(src instanceof Seq<?> raw)) return;
            @SuppressWarnings("unchecked")
            Seq<Consume> list = (Seq<Consume>)raw;
            boolean replaced = false;
            for(int i = 0; i < list.size; i++){
                Consume c = list.get(i);
                if(c == old || (c instanceof ConsumeLiquidBase lb && lb.booster)){
                    list.set(i, coolant);
                    replaced = true;
                    break;
                }
            }
            if(!replaced) list.add(coolant);
        }catch(Throwable t){
            Log.err("[dsh-planet] workshop: could not replace drill liquid consumer", t);
        }
    }

    private static void applyDrillBoostLiquids(Block drill, Seq<String> names){
        ConsumeLiquidBase old = drillBoostConsumer(drill);
        WorkshopCoolant coolant = old instanceof WorkshopCoolant wc ? wc : null;
        boolean oldOptional = old == null || old.optional;
        boolean oldBooster = old == null || old.booster;
        if(coolant == null){
            float amount = old != null ? old.amount : 0.1f;
            boolean allowGas = old instanceof ConsumeCoolant cc && cc.allowGas;
            coolant = new WorkshopCoolant(Math.max(0.0001f, amount), true, allowGas);
            coolant.optional = oldOptional;
            coolant.booster = oldBooster;
            coolant.update = false;
            replaceDrillBoostConsumer(drill, old, coolant);
        }
        coolant.baseFilterEnabled = false;
        coolant.included.clear();
        coolant.excluded.clear();
        for(String name : names){
            if(name != null && !name.trim().isEmpty()) coolant.included.add(name.trim());
        }
        coolant.optional = oldOptional;
        coolant.booster = oldBooster;
        coolant.update = false;
        coolant.rebuildFilter();
        drill.reinitializeConsumers();
    }

    /** All liquids currently accepted as liquid-speed input by this drill. */
    public static Seq<Liquid> drillBoostLiquids(Content c){
        Seq<Liquid> out = new Seq<>();
        if(!(c instanceof Block drill) || !isDrillBlock(drill)) return out;
        ConsumeLiquidBase boost = drillBoostConsumer(drill);
        if(boost == null) return out;
        if(boost instanceof ConsumeLiquid cl && !(boost instanceof WorkshopCoolant)){
            if(cl.liquid != null && !cl.liquid.removed) out.add(cl.liquid);
            return out;
        }
        for(Liquid liquid : content.liquids()){
            if(liquid != null && !liquid.removed && boost.consumes(liquid)) out.add(liquid);
        }
        return out;
    }

    /** Fully replaces the drill's editable liquid input list. */
    public static boolean setDrillBoostLiquids(Content target, Seq<String> liquidNames){
        if(!(target instanceof Block drill) || !isDrillBlock(drill)) return false;
        Seq<String> clean = new Seq<>();
        if(liquidNames != null){
            for(String raw : liquidNames){
                if(raw == null) continue;
                String name = raw.trim();
                if(name.isEmpty()) continue;
                Content found = content.byName(name);
                if(!(found instanceof Liquid liquid) || liquid.removed) return false;
                if(!clean.contains(liquid.name)) clean.add(liquid.name);
            }
        }
        applyDrillBoostLiquids(drill, clean);
        recordOverride(KIND_BLOCK, nameOf(target), "drillBoost.include", clean.toString(","));
        dirty = true;
        save();
        return true;
    }

    public static boolean addDrillBoostLiquid(Content target, String liquidName){
        Seq<Liquid> current = drillBoostLiquids(target);
        Seq<String> names = new Seq<>();
        for(Liquid l : current) names.add(l.name);
        if(liquidName != null && !names.contains(liquidName.trim())) names.add(liquidName.trim());
        return setDrillBoostLiquids(target, names);
    }

    /** Per-liquid settings for the "强化液体类型" section (defaults from imported/template consumers). */
    public static Seq<DrillLiquidRate> drillLiquidRates(Content c){
        Seq<DrillLiquidRate> out = new Seq<>();
        if(!(c instanceof Block block) || !isDrillBlock(block)) return out;
        Def d = defOf(c);
        if(d != null && d.drillLiquids != null && d.drillLiquids.size > 0){
            for(DrillLiquidRate r : d.drillLiquids) if(r != null && r.liquid != null && !r.liquid.isEmpty()) out.add(r.copy());
            return out;
        }
        //Migrate imported/native input liquids into the editable list.
        ConsumeLiquidBase consumer = drillBoostConsumer(block);
        if(consumer == null) return out;
        WorkshopCoolant wc = consumer instanceof WorkshopCoolant w ? w : null;
        Float defaultBoost = null;
        if(block instanceof Drill drill) defaultBoost = drill.liquidBoostIntensity;
        else if(block instanceof BeamDrill beam) defaultBoost = beam.optionalBoostIntensity;
        for(Liquid liquid : content.liquids()){
            if(liquid == null || liquid.removed || !consumer.consumes(liquid)) continue;
            DrillLiquidRate r = new DrillLiquidRate();
            r.liquid = liquid.name;
            float amount = wc == null ? consumer.amount : wc.amountFor(liquid);
            r.consume = Math.max(0f, amount * 60f);
            r.boost = defaultBoost == null ? 1f : Math.max(1f, wc != null ? wc.drillBoostRates.get(liquid.name, defaultBoost) : defaultBoost);
            out.add(r);
        }
        return out;
    }

    /** Saves the 强化液体类型 list: liquid names, per-second consumption and mining boost multiplier. */
    public static boolean setDrillLiquidRates(Content target, Seq<DrillLiquidRate> rates){
        if(!(target instanceof Block block) || !isDrillBlock(block)) return false;
        Seq<String> names = new Seq<>();
        Def d = defOf(target);
        if(d == null) return false;
        Seq<DrillLiquidRate> clean = new Seq<>();
        float maxBoost = 1f;
        if(rates != null){
            for(DrillLiquidRate r : rates){
                if(r == null || r.liquid == null) continue;
                String name = r.liquid.trim();
                if(name.isEmpty() || names.contains(name)) continue;
                Content found = content.byName(name);
                if(!(found instanceof Liquid liquid) || liquid.removed) return false;
                names.add(name);
                DrillLiquidRate copy = r.copy();
                copy.liquid = name;
                copy.consume = Math.max(0f, copy.consume);
                copy.boost = Math.max(1f, copy.boost);
                maxBoost = Math.max(maxBoost, copy.boost);
                clean.add(copy);
            }
        }
        applyDrillBoostLiquids(block, names);
        ConsumeLiquidBase consumer = drillBoostConsumer(block);
        if(consumer instanceof WorkshopCoolant wc){
            wc.consumeAmounts.clear();
            wc.drillBoostRates.clear();
            for(DrillLiquidRate r : clean){
                wc.consumeAmounts.put(r.liquid, Math.max(0f, r.consume / 60f));
                wc.drillBoostRates.put(r.liquid, r.boost);
            }
        }
        //Match the native boost field to the largest configured target so the
        //per-liquid efficiency ratio produces the exact requested multiplier.
        if(block instanceof Drill drill) drill.liquidBoostIntensity = maxBoost;
        else if(block instanceof BeamDrill beam) beam.optionalBoostIntensity = maxBoost;
        d.drillLiquids.clear();
        for(DrillLiquidRate r : clean) d.drillLiquids.add(r.copy());
        d.modifiedAt = System.currentTimeMillis();
        dirty = true;
        save();
        return true;
    }

    /** Per-liquid "抽水液体目标" list (includes imported/native result). */
    public static Seq<PumpLiquidRate> pumpLiquidRates(Content c){
        Seq<PumpLiquidRate> out = new Seq<>();
        if(!(c instanceof Pump)) return out;
        Def d = defOf(c);
        if(d != null && d.pumpLiquids != null && d.pumpLiquids.size > 0){
            for(PumpLiquidRate r : d.pumpLiquids) if(r != null && r.liquid != null && !r.liquid.isEmpty()) out.add(r.copy());
            return out;
        }
        String fallback = d != null && d.pumpResult != null ? d.pumpResult : "";
        if(fallback.isEmpty() && c instanceof SolidPump sp && sp.result != null) fallback = sp.result.name;
        if(!fallback.isEmpty()){
            Content found = content.byName(fallback);
            if(found instanceof Liquid liquid && !liquid.removed){
                PumpLiquidRate r = new PumpLiquidRate();
                r.liquid = liquid.name;
                r.rate = 1f;
                out.add(r);
            }
        }
        return out;
    }

    /** Saves per-liquid pump targets and rate multipliers. */
    public static boolean setPumpLiquidRates(Content target, Seq<PumpLiquidRate> rates){
        if(!(target instanceof Pump pump)) return false;
        Def d = defOf(target);
        if(d == null) return false;
        Seq<PumpLiquidRate> clean = new Seq<>();
        Seq<String> seen = new Seq<>();
        if(rates != null){
            for(PumpLiquidRate r : rates){
                if(r == null || r.liquid == null) continue;
                String name = r.liquid.trim();
                if(name.isEmpty() || seen.contains(name)) continue;
                Content found = content.byName(name);
                if(!(found instanceof Liquid liquid) || liquid.removed) return false;
                seen.add(name);
                PumpLiquidRate copy = r.copy();
                copy.liquid = name;
                copy.rate = Math.max(0f, copy.rate);
                clean.add(copy);
            }
        }
        d.pumpLiquids.clear();
        for(PumpLiquidRate r : clean) d.pumpLiquids.add(r.copy());
        d.pumpResult = clean.size > 0 ? clean.first().liquid : "";
        if(target instanceof SolidPump){
            if(clean.size > 0) setProperty(target, "result", clean.first().liquid);
            else if(templates.get(target) instanceof SolidPump tpl && tpl.result != null) setProperty(target, "result", tpl.result.name);
        }
        d.modifiedAt = System.currentTimeMillis();
        dirty = true;
        save();
        return true;
    }

    public static boolean addPumpLiquidRate(Content target, String liquidName, float rate){
        Seq<PumpLiquidRate> list = pumpLiquidRates(target);
        PumpLiquidRate r = new PumpLiquidRate();
        r.liquid = liquidName == null ? "" : liquidName.trim();
        r.rate = Math.max(0f, rate);
        list.add(r);
        return setPumpLiquidRates(target, list);
    }

    public static boolean removeDrillBoostLiquid(Content target, String liquidName){
        Seq<Liquid> current = drillBoostLiquids(target);
        Seq<String> names = new Seq<>();
        for(Liquid l : current){
            if(liquidName == null || !l.name.equals(liquidName)) names.add(l.name);
        }
        return setDrillBoostLiquids(target, names);
    }

    /** Saves an optional imported turret icon filename and applies it immediately. */
    public static boolean setTurretIcon(Content c, @Nullable String file){
        return setCustomIcon(c, file);
    }

    public static boolean setCustomIcon(Content c, @Nullable String file){
        Def d = defOf(c);
        if(d == null) return false;
        d.icon = file == null ? "" : file;
        d.modifiedAt = System.currentTimeMillis();
        dirty = true;
        save();
        if(applyCustomIcon(c)) return true;
        if(c instanceof Turret){
            //Removing the custom icon: let the renderer restore the template /
            //legacy icon (or the blank placeholder for new turrets).
            WorkshopVisual.installCustomTurret(c, null);
            return d.icon.isEmpty();
        }
        if(d.icon.isEmpty() && restoreDefaultIcon(c)) return true;
        return false;
    }

    /** Restores a block's template uiIcon/fullIcon after removing a custom icon. */
    public static boolean restoreDefaultIcon(Content c){
        Content template = templateOf(c);
        if(c instanceof Block b && template instanceof Block tb){
            b.uiIcon = tb.uiIcon;
            b.fullIcon = scaledFullIcon(c, tb.fullIcon);
            return true;
        }
        if(c instanceof UnlockableContent u && template instanceof UnlockableContent tu){
            u.uiIcon = tu.uiIcon;
            u.fullIcon = tu.fullIcon;
            return true;
        }
        return false;
    }

    public static boolean hasCustomIcon(Content c){
        Def d = defOf(c);
        return d != null && d.icon != null && !d.icon.isEmpty();
    }

    public static String weatherTexture(Content c){
        Def d = defOf(c);
        return d == null || d.weatherTexture == null ? "" : d.weatherTexture;
    }

    public static void setWeatherTexture(Content c, @Nullable String file){
        Def d = defOf(c);
        if(d == null) return;
        d.weatherTexture = file == null ? "" : file;
        d.modifiedAt = System.currentTimeMillis();
        dirty = true;
        save();
        applyWeatherTexture(c);
    }

    /** Apply an imported particle texture to vanilla ParticleWeather rendering. */
    public static void applyWeatherTexture(Content c){
        if(!(c instanceof ParticleWeather weather)) return;
        Def d = defOf(c);
        if(d == null) return;
        if(d.weatherTexture != null && !d.weatherTexture.isEmpty()){
            WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(d.weatherTexture, 1, 1);
            if(loaded != null && loaded.frames.length > 0){
                weather.region = loaded.frames[0];
                //Vanilla fog disables particles and only draws noise. An
                //imported particle texture must still be visible.
                weather.drawParticles = true;
                return;
            }
        }
        TextureRegion fallback = null;
        Content template = templateOf(c);
        if(template instanceof ParticleWeather tp) fallback = tp.region;
        if(fallback == null && Core.atlas != null && weather.particleRegion != null){
            fallback = Core.atlas.find(weather.particleRegion);
        }
        if(fallback != null) weather.region = fallback;
    }

    public static Seq<String> statusRelations(Content c, boolean affinity){
        Seq<String> out = new Seq<>();
        if(!(c instanceof StatusEffect status)) return out;
        Def d = defOf(c);
        Seq<String> stored = d == null ? null : (affinity ? d.statusAffinities : d.statusOpposites);
        if(stored != null){
            out.addAll(stored);
        }else{
            for(StatusEffect relation : (affinity ? status.affinities : status.opposites)){
                if(relation != null) out.add(relation.name);
            }
        }
        return out;
    }

    public static Seq<StatusReaction> statusReactions(Content c){
        Seq<StatusReaction> out = new Seq<>();
        if(!(c instanceof StatusEffect status)) return out;
        Def d = defOf(c);
        Seq<String> names = statusRelations(c, true);
        if(d != null && d.statusReactions != null){
            for(StatusReaction r : d.statusReactions){
                if(r != null && r.target != null && names.contains(r.target)
                    && out.find(o -> o != null && o.target.equals(r.target)) == null){
                    out.add(r.copy());
                }
            }
        }
        for(String name : names){
            if(out.find(o -> o != null && o.target.equals(name)) == null){
                out.add(defaultStatusReaction(status, name));
            }
        }
        return out;
    }

    private static StatusReaction defaultStatusReaction(StatusEffect status, String target){
        StatusReaction r = new StatusReaction();
        r.target = target;
        r.damage = Math.max(0f, status.transitionDamage);
        r.pierce = true;
        r.effect = "";
        r.resultStatus = status.name;
        r.timing = "add";
        r.duration = 0f;
        r.cap = 0f;
        return r;
    }

    public static void setStatusReactions(Content c, Seq<StatusReaction> list){
        if(!(c instanceof StatusEffect status)) return;
        Def d = defOf(c);
        if(d == null) return;
        Seq<StatusReaction> clean = new Seq<>();
        Seq<String> names = new Seq<>();
        if(list != null){
            for(StatusReaction r : list){
                if(r == null || r.target == null || r.target.equals(status.name) || names.contains(r.target)) continue;
                if(content.statusEffects().find(s -> s != null && s.name.equals(r.target)) == null) continue;
                clean.add(r.copy());
                names.add(r.target);
            }
        }
        d.statusReactions = clean;
        d.statusAffinities = names;
        d.modifiedAt = System.currentTimeMillis();
        dirty = true;
        save();
        applyStatusRelations(c);
    }

    public static void updateStatusReaction(Content c, StatusReaction reaction){
        if(reaction == null) return;
        Seq<StatusReaction> list = statusReactions(c);
        for(int i = 0; i < list.size; i++){
            if(list.get(i) != null && reaction.target.equals(list.get(i).target)){
                list.set(i, reaction.copy());
                break;
            }
        }
        setStatusReactions(c, list);
    }

    public static void setStatusRelations(Content c, boolean affinity, Seq<String> names){
        if(!(c instanceof StatusEffect status)) return;
        Def d = defOf(c);
        if(d == null) return;
        Seq<String> clean = new Seq<>();
        if(names != null){
            for(String name : names){
                if(name == null || name.equals(status.name) || clean.contains(name)) continue;
                if(content.statusEffects().find(s -> s != null && s.name.equals(name)) != null) clean.add(name);
            }
        }
        if(affinity){
            Seq<StatusReaction> old = statusReactions(c);
            Seq<StatusReaction> next = new Seq<>();
            for(String name : clean){
                StatusReaction existing = old.find(r -> r != null && name.equals(r.target));
                next.add(existing == null ? defaultStatusReaction(status, name) : existing.copy());
            }
            d.statusReactions = next;
            d.statusAffinities = clean.copy();
        }else{
            d.statusOpposites = clean.copy();
        }
        d.modifiedAt = System.currentTimeMillis();
        dirty = true;
        save();
        applyStatusRelations(c);
    }

    public static void applyStatusRelations(Content c){
        if(!(c instanceof StatusEffect status) || !isCustom(c)) return;
        Def d = defOf(c);
        if(d == null) return;
        if(d.statusAffinities == null && d.statusOpposites == null) return;
        //Remove the reciprocal marker from opposite targets that are no longer related.
        Seq<StatusEffect> oldOpposites = new Seq<>();
        for(StatusEffect old : status.opposites) oldOpposites.add(old);
        for(StatusEffect old : oldOpposites){
            if(old != null && old != status){
                old.opposites.remove(status);
                ObjectMap<StatusEffect, StatusEffect.TransitionHandler> map = statusTransitions(old);
                if(map != null) map.remove(status);
            }
        }
        status.affinities.clear();
        status.opposites.clear();
        ObjectMap<StatusEffect, StatusEffect.TransitionHandler> ownTransitions = statusTransitions(status);
        if(ownTransitions != null) ownTransitions.clear();

        if(d.statusAffinities != null){
            for(StatusReaction reaction : statusReactions(c)){
                StatusEffect relation = content.statusEffects().find(s -> s != null && s.name.equals(reaction.target));
                if(relation == null || relation == status) continue;
                status.affinities.add(relation);
                final StatusReaction captured = reaction.copy();
                status.trans(relation, (unit, result, time) ->
                    applyAffinityReaction(status, captured, unit, result, time));
            }
        }
        if(d.statusOpposites != null){
            for(String name : d.statusOpposites){
                StatusEffect relation = content.statusEffects().find(s -> s != null && s.name.equals(name));
                if(relation == null || relation == status) continue;
                status.opposites.add(relation);
                relation.opposites.add(status);
                status.trans(relation, (unit, result, time) -> {
                    result.time -= time * 0.5f;
                    if(result.time <= 0f){
                        result.time = time;
                        result.effect = relation;
                    }
                });
                relation.trans(status, (unit, result, time) -> {
                    result.time -= time * 0.5f;
                    if(result.time <= 0f){
                        result.time = time;
                        result.effect = status;
                    }
                });
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static @Nullable ObjectMap<StatusEffect, StatusEffect.TransitionHandler> statusTransitions(StatusEffect status){
        Field f = WorkshopProps.findField(StatusEffect.class, "transitions");
        if(f == null) return null;
        try{
            f.setAccessible(true);
            Object value = f.get(status);
            return value instanceof ObjectMap<?, ?> map ? (ObjectMap<StatusEffect, StatusEffect.TransitionHandler>)map : null;
        }catch(Throwable ignored){
            return null;
        }
    }

    private static void applyAffinityReaction(StatusEffect source, StatusReaction reaction,
                                              mindustry.gen.Unit unit,
                                              mindustry.entities.units.StatusEntry result, float time){
        if(unit == null || reaction == null) return;
        if(reaction.damage > 0f){
            if(reaction.pierce) unit.damagePierce(reaction.damage);
            else unit.damage(reaction.damage);
        }
        if(reaction.effect != null && !reaction.effect.isEmpty()){
            mindustry.entities.Effect effect = WorkshopProps.effectByName(reaction.effect);
            if(effect != null && effect != Fx.none){
                effect.at(unit.x + arc.math.Mathf.range(unit.bounds() / 2f),
                    unit.y + arc.math.Mathf.range(unit.bounds() / 2f));
            }
        }
        if(reaction.resultStatus != null && !reaction.resultStatus.isEmpty() && result != null){
            StatusEffect target = content.statusEffects().find(s -> s != null && s.name.equals(reaction.resultStatus));
            if(target != null){
                float newTime = result.time;
                if("add".equals(reaction.timing)){
                    newTime = time + result.time;
                    if(reaction.cap > 0f) newTime = Math.min(newTime, reaction.cap);
                }else if("set".equals(reaction.timing)){
                    newTime = reaction.duration;
                }
                result.set(target, newTime);
            }
        }
    }

    /**
     * Applies a stored custom icon to uiIcon/fullIcon, or the generic blank
     * turret placeholder when a new turret has no icon yet.
     */
    public static boolean applyCustomIcon(Content c){
        if(!(c instanceof UnlockableContent u)) return false;
        Def d = defOf(c);
        if(d == null) return false;
        if(d.icon != null && !d.icon.isEmpty()){
            WorkshopVisual.Loaded l = WorkshopVisual.loadTexture(d.icon, 1, 1);
            if(l != null && l.frames.length > 0){
                u.uiIcon = l.frames[0];
                u.fullIcon = scaledFullIcon(c, l.frames[0]);
                return true;
            }
        }
        if(c instanceof Turret && d.blank && "turret".equals(d.blankCategory == null ? "" : d.blankCategory)){
            TextureRegion ph = placeholderTurretIcon();
            if(ph != null){
                u.uiIcon = ph;
                u.fullIcon = scaledFullIcon(c, ph);
                return true;
            }
        }
        if(c instanceof Turret && u.fullIcon != null && u.fullIcon.found()){
            TextureRegion scaled = scaledFullIcon(c, u.fullIcon);
            if(scaled != u.fullIcon){
                u.fullIcon = scaled;
                return true;
            }
        }
        return false;
    }

    /**
     * Vanilla BlockRenderer.drawDestroyed() draws fullIcon at its native pixel
     * size. A user-imported turret icon can be larger than the resized block
     * footprint, so make a scaled copy of fullIcon matching size * tilesize;
     * uiIcon stays the original build-menu icon.
     */
    private static TextureRegion scaledFullIcon(Content c, TextureRegion icon){
        if(!(c instanceof Block block) || icon == null || !icon.found()) return icon;
        try{
            //Mindustry draws world sprites at 4 pixels per world unit
            //(Draw.scl == 0.25, tilesize == 8): one tile is 32 pixels.
            int target = Math.max(1, block.size * 32);
            if(Math.abs(icon.width - target) <= 1 && Math.abs(icon.height - target) <= 1) return icon;
            String base = nameOf(c) + "-full-" + target + "-"
                + Integer.toHexString((icon.width + "x" + icon.height + ":" + System.identityHashCode(icon.texture)).hashCode());
            Fi folder = WorkshopVisual.textureFolder();
            Fi file = folder.child(base + ".png");
            String fileName = file.exists() ? file.name()
                : WorkshopVisual.exportScaledTexture(icon, target, target, base);
            if(fileName != null){
                WorkshopVisual.Loaded scaled = WorkshopVisual.loadTexture(fileName, 1, 1);
                if(scaled != null && scaled.frames.length > 0) return scaled.frames[0];
            }
        }catch(Throwable ignored){
        }
        return icon;
    }

    public static void saveVisual(Visual v){
        if(v == null) return;
        String k = key(v.kind, v.target);
        if(visualByKey.get(k) != v){
            //replace existing entry
            Visual old = visualByKey.get(k);
            if(old != null) visuals.remove(old);
            visuals.add(v);
            visualByKey.put(k, v);
        }
        dirty = true;
        touchModified(findContent(v.kind, v.target));
        save();
        WorkshopVisual.applyTo(v);
    }

    public static void removeVisual(String kind, String target){
        String k = key(kind, target);
        Visual v = visualByKey.remove(k);
        if(v != null) visuals.remove(v);
        dirty = true;
        touchModified(findContent(kind, target));
        save();
        Content c = findContent(kind, target);
        if(c != null){
            WorkshopVisual.clear(c);
            refreshTemplateRegions(c, templates.get(c));
        }
    }

    /* ------------------------------------------------------------------ */
    /* Content lists                                                      */
    /* ------------------------------------------------------------------ */

    public static String blockCategory(Block b){
        String custom = BuildCategories.idFor(b.category);
        if(custom != null) return custom;
        return nativeBlockCategory(b);
    }

    public static String nativeBlockCategory(Block b){
        //Follow the actual in-game build-bar category. BlockGroup is much
        //broader (for example core blocks have group.walls), so using it here
        //used to put cores and other effect blocks into the defense category.
        Category cat = b == null ? null : b.category;
        if(cat == Category.turret) return "turret";
        if(cat == Category.production) return "drill";
        if(cat == Category.distribution) return "conveyor";
        if(cat == Category.liquid) return "liquid";
        if(cat == Category.power) return "power";
        if(cat == Category.defense) return "defense";
        if(cat == Category.crafting) return "factory";
        if(cat == Category.units) return "unitfactory";
        return "other";
    }

    public static String[] blockCategoryKeys(){
        Seq<String> out = new Seq<>();
        out.addAll(BLOCK_CATEGORIES);
        for(BuildCategories.Def d : BuildCategories.all()) out.add(d.id);
        return out.toArray(String.class);
    }

    public static String blockCategoryName(String key){
        if(key != null){
            for(int i = 0; i < BLOCK_CATEGORIES.length; i++){
                if(BLOCK_CATEGORIES[i].equals(key)) return BLOCK_CATEGORY_NAMES[i];
            }
            BuildCategories.Def d = BuildCategories.get(key);
            if(d != null) return d.name;
        }
        return "建筑";
    }

    public static @Nullable Category gameCategoryForKey(String key){
        if(key == null) return null;
        switch(key){
            case "turret": return Category.turret;
            case "drill": return Category.production;
            case "conveyor": return Category.distribution;
            case "liquid": return Category.liquid;
            case "power": return Category.power;
            case "defense": return Category.defense;
            case "factory": return Category.crafting;
            case "unitfactory": return Category.units;
            case "other": return Category.effect;
            default: return BuildCategories.category(key);
        }
    }

    public static @Nullable Drawable blockCategoryIcon(String key){
        BuildCategories.Def d = BuildCategories.get(key);
        if(d != null) return BuildCategories.iconFor(key);
        Category c = gameCategoryForKey(key);
        if(c != null) return Icon.icons.get(c.name());
        return null;
    }

    public static String addBuildCategory(String name, String iconKey){
        String id = BuildCategories.add(name, iconKey);
        BuildCategories.refreshGameUi(true);
        dirty = true;
        save();
        return id;
    }

    public static void updateBuildCategory(String id, String name, String iconKey){
        if(BuildCategories.get(id) == null) return;
        BuildCategories.update(id, name, iconKey);
        BuildCategories.refreshGameUi(true);
        dirty = true;
        save();
    }

    public static void deleteBuildCategory(String catId){
        if(BuildCategories.get(catId) == null) return;
        for(Def def : defs){
            if(catId.equals(def.customCategory)){
                Content c = customContent.get(key(def.kind, def.id));
                if(c instanceof Block b){
                    Category nativeCat = gameCategoryForKey(def.nativeCategory);
                    b.category = nativeCat != null ? nativeCat : Category.effect;
                }
                def.customCategory = "";
                def.nativeCategory = "";
            }
        }
        BuildCategories.remove(catId);
        BuildCategories.refreshGameUi(true);
        dirty = true;
        save();
    }

    /** Moves a block into a custom build category, or back to automatic when key is empty. */
    public static void setBlockCategory(Content c, String categoryKey){
        if(!(c instanceof Block b)) return;
        Def def = defOf(c);
        if(categoryKey != null && !categoryKey.isEmpty() && BuildCategories.isCustom(categoryKey)){
            if(def != null){
                if(def.nativeCategory == null || def.nativeCategory.isEmpty()){
                    def.nativeCategory = nativeBlockCategory(b);
                }
                def.customCategory = categoryKey;
            }
            Category custom = BuildCategories.category(categoryKey);
            if(custom != null) b.category = custom;
        }else if(categoryKey != null && !categoryKey.isEmpty() && gameCategoryForKey(categoryKey) != null){
            if(def != null){
                def.nativeCategory = categoryKey;
                def.customCategory = "";
            }
            b.category = gameCategoryForKey(categoryKey);
        }else{
            if(def != null){
                Category nativeCat = gameCategoryForKey(def.nativeCategory);
                if(nativeCat != null) b.category = nativeCat;
                def.customCategory = "";
                def.nativeCategory = "";
            }
        }
        dirty = true;
        touchModified(c);
        save();
    }

    private static void touchModified(Content c){
        if(c == null) return;
        Def d = defByKey.get(key(kindOf(c), nameOf(c)));
        if(d != null) d.modifiedAt = System.currentTimeMillis();
    }

    private static void applyStoredCategory(Block b, Def d){
        if(b == null || d == null) return;
        if(d.customCategory != null && !d.customCategory.isEmpty()){
            Category custom = BuildCategories.category(d.customCategory);
            if(custom != null){
                if(d.nativeCategory == null || d.nativeCategory.isEmpty()){
                    d.nativeCategory = nativeBlockCategory(b);
                }
                b.category = custom;
                return;
            }
        }
        if(d.nativeCategory != null && !d.nativeCategory.isEmpty()){
            Category nativeCat = gameCategoryForKey(d.nativeCategory);
            if(nativeCat != null) b.category = nativeCat;
        }
    }

    public static boolean blockListable(Block b){
        if(b == null) return false;
        if(b.buildVisibility == BuildVisibility.hidden || b.buildVisibility == BuildVisibility.debugOnly) return false;
        if(b.isHidden() && !isCustom(b)) return false;
        return true;
    }

    public static Seq<Block> blocksFor(String category){
        Seq<Block> out = new Seq<>();
        for(Block b : content.blocks()){
            if(!blockListable(b)) continue;
            if(category.equals(blockCategory(b))) out.add(b);
        }
        out.sort((a, c) -> locName(a).compareToIgnoreCase(locName(c)));
        return out;
    }

    public static Seq<Block> allBlocks(){
        Seq<Block> out = new Seq<>();
        for(Block b : content.blocks()){
            if(blockListable(b)) out.add(b);
        }
        out.sort((a, c) -> a.localizedName.compareToIgnoreCase(c.localizedName));
        return out;
    }

    public static Seq<UnitType> allUnits(){
        Seq<UnitType> out = new Seq<>();
        for(UnitType u : content.units()){
            if(u.isHidden() && !isCustom(u)) continue;
            out.add(u);
        }
        out.sort((a, c) -> a.localizedName.compareToIgnoreCase(c.localizedName));
        return out;
    }

    public static Seq<Content> otherList(String kind){
        Seq<Content> out = new Seq<>();
        switch(kind){
            case KIND_STATUS:
                for(StatusEffect s : content.statusEffects()){
                    if(s.isHidden() && !isCustom(s)) continue;
                    out.add(s);
                }
                break;
            case KIND_WEATHER:
                for(mindustry.type.Weather w : content.weathers()){
                    //Weather.isHidden() is always true in vanilla (weather is
                    //not shown as ordinary unlockable content), so filtering on
                    //isHidden() hid every original weather and made the
                    //original-weather browser empty.
                    if(w == null || w.removed) continue;
                    out.add(w);
                }
                break;
            case KIND_ITEM:
                for(Item i : content.items()) out.add(i);
                break;
            case KIND_LIQUID:
                for(Liquid l : content.liquids()) out.add(l);
                break;
        }
        out.sort((a, c) -> locName(a).compareToIgnoreCase(locName(c)));
        return out;
    }

    /** Only content created in this workshop. */
    public static Seq<Content> customList(String kind){
        Seq<Content> out = new Seq<>();
        for(Content c : customContent.values()){
            if(kindOf(c).equals(kind)) out.add(c);
        }
        out.sort((a, c) -> locName(a).compareToIgnoreCase(locName(c)));
        return out;
    }

    public static Seq<Block> customBlocksFor(String category){
        Seq<Block> out = new Seq<>();
        for(Content c : customContent.values()){
            if(c instanceof Block b && category.equals(blockCategory(b))) out.add(b);
        }
        out.sort((a, c) -> locName(a).compareToIgnoreCase(locName(c)));
        return out;
    }

    public static Seq<UnitType> customUnits(){
        Seq<UnitType> out = new Seq<>();
        for(Content c : customContent.values()){
            if(c instanceof UnitType u) out.add(u);
        }
        out.sort((a, c) -> locName(a).compareToIgnoreCase(locName(c)));
        return out;
    }

    /** Existing content shown by the "原版内容" browser (vanilla + other mods, never workshop content). */
    public static Seq<Block> originalBlocksFor(String category){
        Seq<Block> out = new Seq<>();
        if(BuildCategories.isCustom(category)){
            //A user-defined category can import any vanilla/mod block.
            for(Block b : allBlocks()){
                if(!isCustom(b)) out.add(b);
            }
            return out;
        }
        for(Block b : blocksFor(category)){
            if(!isCustom(b)) out.add(b);
        }
        return out;
    }

    public static Seq<UnitType> originalUnits(){
        Seq<UnitType> out = new Seq<>();
        for(UnitType u : allUnits()){
            if(!isCustom(u)) out.add(u);
        }
        return out;
    }

    public static Seq<Content> originalOtherList(String kind){
        Seq<Content> out = new Seq<>();
        for(Content c : otherList(kind)){
            if(!isCustom(c)) out.add(c);
        }
        return out;
    }

    public static Seq<Block> blocksWithAmmo(){
        Seq<Block> out = new Seq<>();
        for(Block b : content.blocks()){
            if(WorkshopProps.findField(b.getClass(), "ammoTypes") != null || WorkshopProps.findField(b.getClass(), "shootType") != null){
                out.add(b);
            }
        }
        out.sort((a, c) -> a.localizedName.compareToIgnoreCase(c.localizedName));
        return out;
    }

    /* ------------------------------------------------------------------ */
    /* Game mechanics (current rules)                                     */
    /* ------------------------------------------------------------------ */

    public static boolean gamesRulesEditable(){
        return state != null && state.rules != null;
    }

    public static @Nullable Rules currentRules(){
        return state == null ? null : state.rules;
    }
}
