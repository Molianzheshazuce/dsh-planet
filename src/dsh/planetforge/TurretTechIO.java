package dsh.planetforge;

import arc.files.Fi;
import arc.struct.*;
import arc.util.*;
import arc.util.serialization.JsonReader;
import arc.util.serialization.JsonValue;
import arc.util.serialization.JsonWriter;
import mindustry.Vars;
import mindustry.content.Planets;
import mindustry.content.TechTree.TechNode;
import mindustry.ctype.*;
import mindustry.io.JsonIO;
import mindustry.type.Planet;
import mindustry.world.Block;
import mindustry.world.blocks.defense.turrets.Turret;

import java.io.InputStream;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static mindustry.Vars.*;
import static dsh.planetforge.PlanetForgeMod.*;
import static dsh.planetforge.WorkshopContent.*;

/**
 * Portable custom-turret technology bundles.
 *
 * A bundle contains custom turret definitions plus the custom tech-tree nodes
 * that reference them.  It can be written as a JSON framework folder or
 * embedded in the DSH planet export JSON/folder.
 */
public class TurretTechIO{
    public static final String FORMAT = "dsh-turret-tech";
    public static final int VERSION = 1;

    public static class TurretData{
        public String id = "";
        public String displayName = "";
        public String template = "";
        public boolean blank;
        public String blankCategory = "turret";
        public String customCategory = "";
        public String nativeCategory = "";
        public String description = "";
        public String[] overrideKeys = {};
        public String[] overrideValues = {};
        /** Human-readable base values; overrides above are the exact restore source. */
        public String[] baseKeys = {};
        public String[] baseValues = {};
        /** Author-friendly map forms; preferred by the new JSON framework files. */
        public OrderedMap<String, String> base = new OrderedMap<>();
        public OrderedMap<String, String> overrides = new OrderedMap<>();
    }

    public static class Pack{
        public String format = FORMAT;
        public int version = VERSION;
        public long exportedAt;
        public String sourcePlanet = "";
        public String[] turretIds = {};
        public TurretData[] turrets = {};
        public CustomTechTrees.Data techTree;
        /** Single-turret exports can reference several planets; each entry is one planet's tree. */
        public CustomTechTrees.Data[] techTrees = {};
    }

    public static String lastError = "";

    /* ------------------------------------------------------------------ */
    /* Collection                                                         */
    /* ------------------------------------------------------------------ */

    public static @Nullable Pack collectFromNodes(Planet planet, ObjectMap<String, CustomTechTrees.NodeData> nodes){
        CustomTechTrees.Data data = new CustomTechTrees.Data();
        data.planet = planet == null ? "" : planet.name;
        data.customized = true;
        if(nodes != null){
            Seq<CustomTechTrees.NodeData> out = new Seq<>();
            for(CustomTechTrees.NodeData n : nodes.values()){
                if(n != null && n.inTree) out.add(n.copy());
            }
            data.nodes = out.toArray(CustomTechTrees.NodeData.class);
        }
        return collectForPlanet(planet, null, data);
    }

    public static @Nullable Pack collectForPlanet(@Nullable Planet planet, @Nullable PlanetData planetData){
        CustomTechTrees.Data tree = planet == null ? null : CustomTechTrees.get(planet);
        return collectForPlanet(planet, planetData, tree);
    }

    /** Collects one turret plus every planet custom-tech node that references it. */
    public static @Nullable Pack collectSingleTurret(Content c){
        if(!(c instanceof Turret) || !isCustom(c) || c.removed) return null;
        TurretData td = collectTurret(c);
        if(td == null) return null;
        Pack pack = new Pack();
        pack.exportedAt = System.currentTimeMillis();
        pack.turrets = new TurretData[]{td};
        pack.turretIds = new String[]{td.id};
        Seq<CustomTechTrees.Data> trees = new Seq<>();
        if(content != null){
            for(Planet planet : content.planets()){
                CustomTechTrees.Data tree = CustomTechTrees.get(planet);
                if(tree == null || !tree.customized || tree.nodes == null) continue;
                CustomTechTrees.Data copy = new CustomTechTrees.Data();
                copy.planet = planet.name;
                copy.customized = true;
                Seq<CustomTechTrees.NodeData> nodes = new Seq<>();
                for(CustomTechTrees.NodeData n : tree.nodes){
                    if(n != null && n.inTree && td.id.equals(n.content)) nodes.add(n.copy());
                }
                if(nodes.size > 0){
                    copy.nodes = nodes.toArray(CustomTechTrees.NodeData.class);
                    trees.add(copy);
                }
            }
        }
        pack.techTrees = trees.toArray(CustomTechTrees.Data.class);
        if(pack.techTrees.length > 0){
            pack.techTree = pack.techTrees[0];
            pack.sourcePlanet = pack.techTrees[0].planet;
        }
        return pack;
    }

    public static @Nullable Pack collectForPlanet(@Nullable Planet planet, @Nullable PlanetData planetData,
                                                   @Nullable CustomTechTrees.Data treeOverride){
        ObjectSet<String> names = new ObjectSet<>();
        CustomTechTrees.Data tree = treeOverride;
        if(tree != null && tree.nodes != null){
            for(CustomTechTrees.NodeData n : tree.nodes){
                if(n != null && n.inTree && n.content != null && isCustomTurretName(n.content)) names.add(n.content);
            }
        }
        if(planetData != null && planetData.tech != null && planetData.tech.selected != null){
            for(String name : planetData.tech.selected){
                if(isCustomTurretName(name)) names.add(name);
            }
        }
        if(tree == null && !names.isEmpty()){
            tree = new CustomTechTrees.Data();
            tree.planet = planet != null ? planet.name : (planetData != null && planetData.id != null ? planetData.id : "");
            tree.customized = true;
            Seq<CustomTechTrees.NodeData> syn = new Seq<>();
            for(String name : names){
                CustomTechTrees.NodeData n = new CustomTechTrees.NodeData();
                n.content = name;
                n.inTree = true;
                n.displayed = true;
                syn.add(n);
            }
            tree.nodes = syn.toArray(CustomTechTrees.NodeData.class);
        }
        Pack pack = new Pack();
        pack.exportedAt = System.currentTimeMillis();
        pack.sourcePlanet = planet != null ? planet.name : (planetData != null && planetData.id != null ? planetData.id : "");
        Seq<TurretData> turrets = new Seq<>();
        for(String name : names){
            Content c = content.byName(name);
            if(c == null || c.removed || !(c instanceof Turret)) continue;
            TurretData td = collectTurret(c);
            if(td != null) turrets.add(td);
        }
        pack.turrets = turrets.toArray(TurretData.class);
        Seq<String> ids = new Seq<>();
        for(TurretData td : pack.turrets) ids.add(td.id);
        pack.turretIds = ids.toArray(String.class);
        pack.techTree = tree == null ? null : tree.copy();
        if(pack.turrets.length == 0 && pack.techTree == null) return null;
        return pack;
    }

    private static boolean isCustomTurretName(String name){
        Content c = name == null ? null : content.byName(name);
        return c instanceof Turret && isCustom(c) && !c.removed;
    }

    private static TurretData collectTurret(Content c){
        Def d = defOf(c);
        if(d == null) return null;
        TurretData td = new TurretData();
        td.id = nameOf(c);
        td.displayName = d.displayName == null ? "" : d.displayName;
        td.template = d.template == null ? "" : d.template;
        td.blank = d.blank;
        td.blankCategory = d.blankCategory == null ? "" : d.blankCategory;
        td.customCategory = d.customCategory == null ? "" : d.customCategory;
        td.nativeCategory = d.nativeCategory == null ? "" : d.nativeCategory;
        if(c instanceof UnlockableContent u) td.description = u.description == null ? "" : u.description;
        ObjectMap<String, String> ov = overrides.get(contentKey(c));
        if(ov != null){
            Seq<String> ks = new Seq<>(), vs = new Seq<>();
            for(var entry : ov.entries()){
                ks.add(entry.key);
                vs.add(entry.value);
                td.overrides.put(entry.key, entry.value);
            }
            td.overrideKeys = ks.toArray(String.class);
            td.overrideValues = vs.toArray(String.class);
        }
        Seq<String> bk = new Seq<>(), bv = new Seq<>();
        if(c instanceof Turret t){
            base(bk, bv, "localizedName", ((UnlockableContent)c).localizedName);
            base(bk, bv, "description", td.description);
            base(bk, bv, "category", blockCategory((Block)c));
            base(bk, bv, "health", String.valueOf(t.health));
            base(bk, bv, "armor", String.valueOf(t.armor));
            base(bk, bv, "size", String.valueOf(t.size));
            base(bk, bv, "buildTime", String.valueOf(t.buildTime));
            base(bk, bv, "range", String.valueOf(t.range));
            base(bk, bv, "reload", String.valueOf(t.reload));
            base(bk, bv, "maxAmmo", String.valueOf(t.maxAmmo));
            base(bk, bv, "ammoPerShot", String.valueOf(t.ammoPerShot));
            base(bk, bv, "liquidCapacity", String.valueOf(t.liquidCapacity));
            base(bk, bv, "shoot.shots", String.valueOf(t.shoot == null ? 1 : t.shoot.shots));
            base(bk, bv, "shoot.shotDelay", String.valueOf(t.shoot == null ? 0f : t.shoot.shotDelay));
            base(bk, bv, "shoot.firstShotDelay", String.valueOf(t.shoot == null ? 0f : t.shoot.firstShotDelay));
            base(bk, bv, "consumeAmmoOnce", String.valueOf(t.consumeAmmoOnce));
            base(bk, bv, "inaccuracy", String.valueOf(t.inaccuracy));
            base(bk, bv, "shootCone", String.valueOf(t.shootCone));
            base(bk, bv, "targetAir", String.valueOf(t.targetAir));
            base(bk, bv, "targetGround", String.valueOf(t.targetGround));
            base(bk, bv, "targetBlocks", String.valueOf(t.targetBlocks));
            base(bk, bv, "playerControllable", String.valueOf(t.playerControllable));
            base(bk, bv, "heatRequirement", String.valueOf(t.heatRequirement));
            base(bk, bv, "maxHeatEfficiency", String.valueOf(t.maxHeatEfficiency));
            base(bk, bv, "minRange", String.valueOf(t.minRange));
            base(bk, bv, "recoilTime", String.valueOf(t.recoilTime));
            base(bk, bv, "coolantEnabled", String.valueOf(coolantEnabled(c)));
            base(bk, bv, "coolantRequired", String.valueOf(coolantRequired(c)));
            base(bk, bv, "coolantMultiplier", String.valueOf(t.coolantMultiplier));
            if(t.coolant != null) base(bk, bv, "coolant.amount", String.valueOf(t.coolant.amount));
            base(bk, bv, "ammo", String.join(",", ammoKeys(c)));
        }
        td.baseKeys = bk.toArray(String.class);
        td.baseValues = bv.toArray(String.class);
        for(int i = 0; i < td.baseKeys.length; i++){
            td.base.put(td.baseKeys[i], td.baseValues[i]);
        }
        return td;
    }

    private static void base(Seq<String> keys, Seq<String> values, String key, String value){
        keys.add(key);
        values.add(value == null ? "" : value);
    }

    /* ------------------------------------------------------------------ */
    /* Import                                                             */
    /* ------------------------------------------------------------------ */

    /** Creates/refreshes every imported turret. Returns old-id -> new-content-name. */
    public static ObjectMap<String, String> importTurrets(Pack pack){
        ObjectMap<String, String> remap = new ObjectMap<>();
        if(pack == null || pack.turrets == null) return remap;
        for(TurretData td : pack.turrets){
            if(td == null || td.id == null || td.id.isEmpty()) continue;
            Content existing = findContent(KIND_BLOCK, td.id);
            Content c = existing != null && isCustom(existing) && !existing.removed ? existing : null;
            String display = td.displayName == null || td.displayName.trim().isEmpty() ? td.id : td.displayName.trim();
            if(c == null){
                Content template = td.template == null || td.template.isEmpty() ? null : findContent(KIND_BLOCK, td.template);
                if(td.blank || template == null){
                    c = createNewBlank(KIND_BLOCK, "turret", display);
                }else{
                    c = createNew(KIND_BLOCK, td.template, display);
                }
                if(c == null) continue;
            }
            Def d = defOf(c);
            if(d != null){
                d.displayName = display;
                d.blank = td.blank;
                if(td.blankCategory != null && !td.blankCategory.isEmpty()) d.blankCategory = td.blankCategory;
                if(td.template != null) d.template = td.template;
            }
            if(c instanceof UnlockableContent u){
                u.localizedName = display;
                if(td.description != null){
                    u.description = td.description;
                    setProperty(c, "description", td.description);
                }
                //Imported untagged custom turrets follow the current default:
                //usable on Serpulo, unless a custom tech tree takes over.
                u.alwaysUnlocked = true;
                u.shownPlanets.clear();
                u.shownPlanets.add(Planets.serpulo);
            }
            if(td.customCategory != null && !td.customCategory.isEmpty()) setBlockCategory(c, td.customCategory);
            else if(td.nativeCategory != null && !td.nativeCategory.isEmpty()) setBlockCategory(c, td.nativeCategory);
            if(td.overrides != null && td.overrides.size > 0){
                for(var entry : td.overrides.entries()){
                    if(entry.key == null || entry.key.isEmpty()) continue;
                    setProperty(c, entry.key, entry.value == null ? "" : entry.value);
                }
            }else if(td.overrideKeys != null && td.overrideValues != null){
                int n = Math.min(td.overrideKeys.length, td.overrideValues.length);
                for(int i = 0; i < n; i++){
                    if(td.overrideKeys[i] == null || td.overrideKeys[i].isEmpty()) continue;
                    setProperty(c, td.overrideKeys[i], td.overrideValues[i] == null ? "" : td.overrideValues[i]);
                }
            }
            remap.put(td.id, nameOf(c));
        }
        save();
        return remap;
    }

    /** Merges a pack's tech nodes into a dialog's editable node map. */
    public static void mergeTechNodes(Pack pack, ObjectMap<String, CustomTechTrees.NodeData> target,
                                      ObjectMap<String, String> remap){
        if(pack == null || pack.techTree == null) return;
        mergeTechData(pack.techTree, target, remap);
    }

    private static void mergeTechData(CustomTechTrees.Data tree, ObjectMap<String, CustomTechTrees.NodeData> target,
                                      ObjectMap<String, String> remap){
        if(tree == null || tree.nodes == null || target == null) return;
        for(CustomTechTrees.NodeData n : tree.nodes){
            if(n == null || !n.inTree || n.content == null || n.content.isEmpty()) continue;
            CustomTechTrees.NodeData copy = n.copy();
            copy.content = remap.get(n.content, n.content);
            if(copy.parent != null && !copy.parent.isEmpty()) copy.parent = remap.get(copy.parent, copy.parent);
            if(copy.prereqs != null){
                for(CustomTechTrees.ReqData req : copy.prereqs){
                    if(req != null && req.type == CustomTechTrees.REQ_TECH && req.target != null){
                        req.target = remap.get(req.target, req.target);
                    }
                }
            }
            Content c = content.byName(copy.content);
            if(c == null || c.removed) continue;
            //If the source parent was not exported, let the node fall back to root.
            if(copy.parent != null && !copy.parent.isEmpty() && content.byName(copy.parent) == null) copy.parent = "";
            target.put(copy.content, copy);
        }
    }

    /** Applies an imported pack to a newly-created / existing planet. */
    public static void applyTechToPlanet(Pack pack, Planet planet, ObjectMap<String, String> remap){
        if(pack == null || planet == null) return;
        if(pack.techTree != null) applyTechData(planet, pack.techTree, remap);
        if(pack.techTrees != null){
            for(CustomTechTrees.Data tree : pack.techTrees){
                if(tree != null && planet.name != null && planet.name.equals(tree.planet)) applyTechData(planet, tree, remap);
            }
        }
    }

    private static void applyTechData(Planet planet, CustomTechTrees.Data source, ObjectMap<String, String> remap){
        if(planet == null || source == null) return;
        CustomTechTrees.Data data = CustomTechTrees.get(planet);
        if(data == null || !data.customized) data = CustomTechTrees.draftFor(planet);
        ObjectMap<String, CustomTechTrees.NodeData> map = new ObjectMap<>();
        if(data.nodes != null){
            for(CustomTechTrees.NodeData n : data.nodes){
                if(n != null && n.inTree && n.content != null) map.put(n.content, n);
            }
        }
        mergeTechData(source, map, remap);
        data.planet = planet.name;
        data.customized = true;
        data.nodes = map.values().toSeq().toArray(CustomTechTrees.NodeData.class);
        CustomTechTrees.save(planet, data);
    }

    /** Used by the single-turret list import: applies each exported planet tree that still exists. */
    public static void applyTechToExistingPlanets(Pack pack, ObjectMap<String, String> remap){
        if(pack == null) return;
        if(pack.techTrees != null && pack.techTrees.length > 0){
            for(CustomTechTrees.Data tree : pack.techTrees){
                if(tree == null) continue;
                Planet planet = content.planet(tree.planet);
                if(planet != null) applyTechData(planet, tree, remap);
            }
        }else if(pack.techTree != null && pack.sourcePlanet != null && !pack.sourcePlanet.isEmpty()){
            Planet planet = content.planet(pack.sourcePlanet);
            if(planet != null) applyTechData(planet, pack.techTree, remap);
        }
    }

    public static String remapTechSelection(TechConfig tech, ObjectMap<String, String> remap){
        if(tech == null || tech.selected == null) return "";
        int changed = 0;
        for(int i = 0; i < tech.selected.length; i++){
            String mapped = remap.get(tech.selected[i], tech.selected[i]);
            if(!mapped.equals(tech.selected[i])){
                tech.selected[i] = mapped;
                changed++;
            }
        }
        return changed > 0 ? "已把 " + changed + " 项炮塔科技映射到新导入的炮塔。" : "";
    }

    /* ------------------------------------------------------------------ */
    /* Folder / file IO                                                   */
    /* ------------------------------------------------------------------ */

    public static Fi exportsRoot(){
        Fi saves = Vars.customMapDirectory != null ? Vars.customMapDirectory.parent()
            : (Vars.saveDirectory != null ? Vars.saveDirectory.parent() : Vars.dataDirectory.child("saves"));
        return saves.child("exports");
    }

    public static @Nullable Fi exportStandalone(Planet planet, ObjectMap<String, CustomTechTrees.NodeData> nodes){
        lastError = "";
        Pack pack = collectFromNodes(planet, nodes);
        if(pack == null || (pack.turrets == null || pack.turrets.length == 0)){
            lastError = "当前星球科技树里没有自定义炮塔。";
            return null;
        }
        Fi parent = exportsRoot();
        parent.mkdirs();
        String base = (planet == null || planet.name == null ? "turret" : planet.name) + "-turret-tech";
        Fi dir = parent.child(base);
        int index = 2;
        while(dir.exists()){
            dir = parent.child(base + "-" + index);
            index++;
        }
        dir.mkdirs();
        writePack(dir.child("tech"), dir.child("turrets"), pack);
        write(dir.child("README.md"), "# " + base + "\n\n"
            + "本文件夹是自定义炮塔科技导出包：\n\n"
            + "- `tech/tech-tree.json` — 科技树节点（引用 `turrets/` 下的炮塔标识）。\n"
            + "- `turrets/*.json` — 每座炮塔的基础信息与完整字段覆盖。\n\n"
            + "在游戏内「自定义科技树 → 导入炮塔科技」选择 `tech/tech-tree.json`，"
            + "或把整个文件夹压缩为 zip 后导入。\n");
        return dir;
    }

    public static @Nullable Fi exportSingleTurretFolder(Content turret){
        lastError = "";
        Pack pack = collectSingleTurret(turret);
        if(pack == null || pack.turrets == null || pack.turrets.length == 0){
            lastError = "只能导出有效的自定义炮塔。";
            return null;
        }
        return writeSingleTurretFolder(turret, pack, exportsRoot());
    }

    /** Same as exportSingleTurretFolder but creates the package inside a chosen folder. */
    public static @Nullable Fi exportSingleTurretFolderTo(Content turret, Fi parent){
        lastError = "";
        Pack pack = collectSingleTurret(turret);
        if(pack == null || pack.turrets == null || pack.turrets.length == 0){
            lastError = "只能导出有效的自定义炮塔。";
            return null;
        }
        if(parent == null){
            lastError = "没有选择导出文件夹。";
            return null;
        }
        return writeSingleTurretFolder(turret, pack, parent);
    }

    private static @Nullable Fi writeSingleTurretFolder(Content turret, Pack pack, Fi parent){
        if(parent == null){
            lastError = "没有可用的导出文件夹。";
            return null;
        }
        try{
            parent.mkdirs();
            if(!parent.exists()){
                lastError = "无法创建导出文件夹：" + parent.absolutePath();
                return null;
            }
        }catch(Throwable t){
            lastError = Strings.getFinalMessage(t);
            return null;
        }
        parent.mkdirs();
        String base = safeFile(nameOf(turret)) + "-turret-tech";
        Fi dir = parent.child(base);
        int index = 2;
        while(dir.exists()){
            dir = parent.child(base + "-" + index);
            index++;
        }
        dir.mkdirs();
        writePack(dir.child("tech"), dir.child("turrets"), pack);
        write(dir.child("README.md"), "# " + base + "\n\n"
            + "单炮塔导出包：\n\n"
            + "- `tech/tech-tree.json` — 该炮塔在所有星球自定义科技树中的节点。\n"
            + "- `turrets/*.json` — 炮塔基础信息与完整字段覆盖。\n\n"
            + "在「自定义建筑 → 炮塔」列表右侧点「导入炮塔」选择 `tech/tech-tree.json`，"
            + "或把整个文件夹压缩为 zip 后导入；也可以在自定义科技树编辑器导入。\n");
        return dir;
    }

    public static @Nullable String singleTurretJson(Content turret){
        lastError = "";
        Pack pack = collectSingleTurret(turret);
        if(pack == null) return null;
        try{
            return JsonIO.write(pack);
        }catch(Throwable t){
            lastError = Strings.getFinalMessage(t);
            return null;
        }
    }

    public static void writePack(Fi techDir, Fi turretDir, Pack pack){
        techDir.mkdirs();
        turretDir.mkdirs();
        Pack techOnly = new Pack();
        techOnly.format = pack.format;
        techOnly.version = pack.version;
        techOnly.exportedAt = pack.exportedAt;
        techOnly.sourcePlanet = pack.sourcePlanet;
        techOnly.turretIds = pack.turretIds;
        techOnly.techTree = pack.techTree;
        techOnly.techTrees = pack.techTrees;
        techOnly.turrets = new TurretData[0];
        write(techDir.child("tech-tree.json"),
            withHeader(prettyJson(techOnly),
                "  \"format\": \"dsh-turret-tech\",\n"
                + "  \"version\": 1,\n"
                + "  // DSH 炮塔科技框架（可编辑 JSON）\n"
                + "  // 这里只保存科技树节点；炮塔属性在 ../turrets/<id>.json 中编辑。\n"
                + "  // 导入时选择本文件或整个框架文件夹/ZIP 均可。\n"));
        if(pack.turrets != null){
            for(TurretData td : pack.turrets){
                if(td == null || td.id == null || td.id.isEmpty()) continue;
                write(turretDir.child(safeFile(td.id) + ".json"), turretTemplate(td));
            }
        }
    }

    private static void write(Fi file, String text){
        file.parent().mkdirs();
        file.writeString(text == null ? "" : text);
    }

    private static String safeFile(String name){
        return name.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    public static @Nullable Pack readFile(Fi file){
        lastError = "";
        //Android SAF returns a Fi backed by a content URI: read() is
        //overridden, but exists() still checks the fake URI path and returns
        //false.  Do not reject the chosen file based on exists().
        if(file == null) return null;
        try{
            String nm = file.name().toLowerCase(Locale.ROOT);
            if(nm.endsWith(".zip")) return readZip(file);
            String text = cleanLegacyMapTags(file.readString());
            Pack pack = parsePack(text);
            if(pack != null){
                completePackFromFolder(pack, file);
                return pack;
            }
            //DSH single-file planet export
            try{
                PlanetIO.PlanetExport pe = JsonIO.read(PlanetIO.PlanetExport.class, text);
                if(pe != null && pe.turretTech != null) return pe.turretTech;
            }catch(Throwable ignored){
            }
            //A turret JSON picked from a framework folder: use the whole turret folder.
            Fi parent = file.parent();
            if(parent != null && "turrets".equals(parent.name())){
                Fi root = parent.parent();
                if(root != null){
                    Fi tech = root.child("tech").child("tech-tree.json");
                    if(!tech.exists()) tech = root.child("content").child("tech").child("tech-tree.json");
                    if(tech.exists()){
                        Pack folderPack = parsePack(tech.readString());
                        if(folderPack != null){
                            completePackFromFolder(folderPack, tech);
                            return folderPack;
                        }
                    }
                    TurretData td = JsonIO.read(TurretData.class, text);
                    if(td != null){
                        Pack single = new Pack();
                        single.turrets = new TurretData[]{td};
                        single.turretIds = new String[]{td.id};
                        return single;
                    }
                }
            }
        }catch(Throwable t){
            lastError = Strings.getFinalMessage(t);
        }
        return null;
    }

    /**
     * Older single-turret exports stored TurretData.base/overrides with an
     * explicit arc.struct.OrderedMap class tag; Mindustry's JsonIO cannot
     * resolve that class when reading the file back.  Remove only that
     * legacy metadata marker so existing exported files import correctly.
     */
    private static String cleanLegacyMapTags(String text){
        if(text == null || text.indexOf("arc.struct.OrderedMap") < 0) return text;
        text = text.replace("class:arc.struct.OrderedMap,", "");
        text = text.replace(",class:arc.struct.OrderedMap", "");
        text = text.replace("class:arc.struct.OrderedMap", "");
        text = text.replace("\"class\":\"arc.struct.OrderedMap\",", "");
        text = text.replace(",\"class\":\"arc.struct.OrderedMap\"", "");
        text = text.replace("\"class\":\"arc.struct.OrderedMap\"", "");
        return text;
    }

    private static @Nullable Pack parsePack(String text){
        if(text == null || text.isEmpty()) return null;
        text = cleanLegacyMapTags(text);
        try{
            //A plain TurretData JSON also deserializes into Pack's default
            //fields, so require the format marker in the source object.
            JsonValue root = new JsonReader().parse(text);
            if(root == null || !root.isObject() || root.get("id") != null) return null;
            if(root.get("format") == null && root.get("turretIds") == null
                && root.get("techTree") == null && root.get("techTrees") == null
                && root.get("exportedAt") == null) return null;
            Pack pack = JsonIO.read(Pack.class, text);
            return pack != null && FORMAT.equals(pack.format) ? pack : null;
        }catch(Throwable ignored){
            return null;
        }
    }

    private static @Nullable Pack readZip(Fi file){
        try(ZipInputStream in = new ZipInputStream(file.read())){
            ZipEntry entry;
            String techJson = null;
            Seq<String> turretJson = new Seq<>();
            while((entry = in.getNextEntry()) != null){
                String name = entry.getName().replace('\\', '/');
                if(name.endsWith("tech/tech-tree.json") || name.equals("tech-tree.json")){
                    techJson = cleanLegacyMapTags(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                }else if((name.startsWith("turrets/") || name.contains("/turrets/"))
                    && name.toLowerCase(Locale.ROOT).endsWith(".json")){
                    turretJson.add(cleanLegacyMapTags(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)));
                }
            }
            if(techJson == null) return null;
            Pack pack = parsePack(techJson);
            if(pack == null) return null;
            if((pack.turrets == null || pack.turrets.length == 0) && turretJson.size > 0){
                Seq<TurretData> list = new Seq<>();
                for(String text : turretJson){
                    try{
                        TurretData td = JsonIO.read(TurretData.class, text);
                        if(td != null && td.id != null) list.add(td);
                    }catch(Throwable ignored){
                    }
                }
                pack.turrets = list.toArray(TurretData.class);
            }
            return pack;
        }catch(Throwable t){
            lastError = Strings.getFinalMessage(t);
        }
        return null;
    }

    /* ------------------------------------------------------------------ */
    /* Author-friendly framework writers                                  */
    /* ------------------------------------------------------------------ */

    private static void completePackFromFolder(Pack pack, Fi packFile){
        if(pack == null || (pack.turrets != null && pack.turrets.length > 0)) return;
        Fi parent = packFile == null ? null : packFile.parent();
        Fi root = parent != null && "tech".equals(parent.name()) ? parent.parent() : parent;
        Fi turretDir = root == null ? null : root.child("turrets");
        if(turretDir == null || !turretDir.exists()) return;
        Seq<TurretData> list = new Seq<>();
        Fi[] files = turretDir.list();
        if(files != null){
            for(Fi f : files){
                if(f == null || f.isDirectory() || !f.name().toLowerCase(Locale.ROOT).endsWith(".json")) continue;
                try{
                    TurretData td = JsonIO.read(TurretData.class, cleanLegacyMapTags(f.readString()));
                    if(td != null && td.id != null) list.add(td);
                }catch(Throwable ignored){
                }
            }
        }
        if(list.size > 0) pack.turrets = list.toArray(TurretData.class);
    }

    private static String withHeader(String prettyJson, String header){
        if(prettyJson == null || !prettyJson.startsWith("{")) return header + prettyJson;
        return "{\n" + header + prettyJson.substring(prettyJson.indexOf('\n') + 1);
    }

    private static String prettyJson(Object obj){
        try{
            String raw = JsonIO.write(obj);
            JsonValue root = new JsonReader().parse(raw);
            StringBuilder sb = new StringBuilder();
            appendJson(sb, root, 0);
            return sb.toString();
        }catch(Throwable t){
            return JsonIO.write(obj);
        }
    }

    private static void appendJson(StringBuilder sb, JsonValue v, int indent){
        if(v == null || v.isNull()){ sb.append("null"); return; }
        if(v.isObject()){
            sb.append("{\n");
            JsonValue c = v.child;
            while(c != null){
                indent(sb, indent + 1);
                sb.append(quote(c.name)).append(": ");
                appendJson(sb, c, indent + 1);
                if(c.next != null) sb.append(',');
                sb.append('\n');
                c = c.next;
            }
            indent(sb, indent);
            sb.append('}');
        }else if(v.isArray()){
            if(v.child == null){ sb.append("[]"); return; }
            sb.append("[\n");
            for(JsonValue c = v.child; c != null; c = c.next){
                indent(sb, indent + 1);
                appendJson(sb, c, indent + 1);
                if(c.next != null) sb.append(',');
                sb.append('\n');
            }
            indent(sb, indent);
            sb.append(']');
        }else{
            sb.append(v.toJson(JsonWriter.OutputType.json));
        }
    }

    private static void indent(StringBuilder sb, int n){
        for(int i = 0; i < n; i++) sb.append("  ");
    }

    private static String quote(String s){
        if(s == null) return "\"\"";
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t") + "\"";
    }

    private static String turretFieldComment(String key){
        if(key == null) return "";
        switch(key){
            case "reload": return "开火速率（ticks；游戏内按秒显示）";
            case "maxAmmo": return "最大弹药（物资总量）";
            case "ammoPerShot": return "每发弹药（物资）";
            case "range": return "索敌/攻击范围";
            case "health": return "生命";
            case "armor": return "护甲";
            case "size": return "尺寸（格）";
            case "buildTime": return "建造时间（ticks）";
            case "shoot.shots": return "齐射弹药量（每轮射击发数）";
            case "shoot.shotDelay": return "齐射间隔（ticks）";
            case "shoot.firstShotDelay": return "首发延迟（ticks）";
            case "recoilTime": return "后坐时间（ticks）";
            case "ammoTypes.add": return "添加的弹药键（物品/液体，逗号分隔）";
            case "coolantMultiplier": return "冷却液攻速倍率";
            case "coolant.amount": return "冷却液消耗（每帧）";
            case "@coolant": return "1=启用冷却液，0=禁用";
            case "@coolantRequired": return "1=没有冷却液不能开火，0=可选增益";
            default:
                if(key.startsWith("ammoTypes.") && key.endsWith(".@type")) return "旧版弹药类型覆盖";
                return "";
        }
    }

    private static String turretTemplate(TurretData td){
        StringBuilder sb = new StringBuilder();
        sb.append("// DSH 自定义炮塔 JSON 模板（作者编辑版）\n");
        sb.append("// 可修改基础字段与下方 overrides；base 是只读参考。\n");
        sb.append("// 导入时选择本文件、tech/tech-tree.json 或整个框架文件夹压缩包。\n");
        sb.append("{\n");
        appendStringField(sb, "id", td.id, "内部标识，需唯一", true);
        appendStringField(sb, "displayName", td.displayName, "显示名称", true);
        appendStringField(sb, "template", td.template, "模板标识；空白炮塔为空字符串", true);
        appendBoolField(sb, "blank", td.blank, "是否为纯空值新建炮塔", true);
        appendStringField(sb, "blankCategory", td.blankCategory, "新建时的建造分类", true);
        appendStringField(sb, "customCategory", td.customCategory, "自定义建造分类 key", true);
        appendStringField(sb, "nativeCategory", td.nativeCategory, "原版建造分类 key", true);
        appendStringField(sb, "description", td.description, "描述（支持多行字符串）", false);
        sb.append(",\n  // 可读基础信息（只读参考；真正导入请修改下面的 overrides）\n");
        sb.append("  \"base\": {\n");
        int i = 0;
        for(var entry : td.base.entries()){
            String c = turretFieldComment(entry.key);
            sb.append("    ").append(quote(entry.key)).append(": ").append(quote(entry.value == null ? "" : entry.value));
            if(++i < td.base.size) sb.append(',');
            if(!c.isEmpty()) sb.append("  // ").append(c);
            sb.append('\n');
        }
        sb.append("  },\n");
        sb.append("  // 精确属性覆盖（导入/编译时读取；键=属性路径，值=字符串）\n");
        sb.append("  \"overrides\": {\n");
        i = 0;
        for(var entry : td.overrides.entries()){
            String c = turretFieldComment(entry.key);
            sb.append("    ").append(quote(entry.key)).append(": ").append(quote(entry.value == null ? "" : entry.value));
            if(++i < td.overrides.size) sb.append(',');
            if(!c.isEmpty()) sb.append("  // ").append(c);
            sb.append('\n');
        }
        sb.append("  }\n}\n");
        return sb.toString();
    }

    private static void appendStringField(StringBuilder sb, String key, String value, String comment, boolean comma){
        sb.append("  ").append(quote(key)).append(": ").append(quote(value == null ? "" : value));
        if(comma) sb.append(',');
        sb.append("  // ").append(comment).append('\n');
    }

    private static void appendBoolField(StringBuilder sb, String key, boolean value, String comment, boolean comma){
        sb.append("  ").append(quote(key)).append(": ").append(value);
        if(comma) sb.append(',');
        sb.append("  // ").append(comment).append('\n');
    }
}
