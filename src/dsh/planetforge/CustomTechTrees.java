package dsh.planetforge;

import arc.Core;
import arc.files.Fi;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.content.TechTree.TechNode;
import mindustry.ctype.*;
import mindustry.game.Objectives;
import mindustry.io.JsonIO;
import mindustry.type.*;
import mindustry.type.Category;
import mindustry.world.Block;
import mindustry.world.blocks.environment.Floor;
import mindustry.world.blocks.environment.Prop;
import mindustry.world.meta.BuildVisibility;

import static mindustry.Vars.*;

/**
 * Per-planet custom technology trees.
 *
 * The editor stores a small, plain JSON description (nodes, prerequisites and
 * research costs) in the mod config folder.  When a planet is active its
 * {@link Planet#techTree} is replaced with a freshly built clone tree; the
 * vanilla / mod roots themselves are kept in {@link #savedRoots} so legacy
 * tools and other planets keep working.
 */
public final class CustomTechTrees{
    public static final int REQ_MAP = 0;
    public static final int REQ_TECH = 1;
    public static final int REQ_ITEM = 2;

    public static class ReqData{
        public int type;
        public String target = "";
        /** When true, the in-game research requirements list shows "???" instead of the name. */
        public boolean hideText;
    }

    public static class CostData{
        public String item = "";
        public int amount = 100;
    }

    public static class NodeData{
        public String content = "";
        /** If true this content is part of the custom tree (the "加入科技树" switch). */
        public boolean inTree;
        /** "科技树中显示" vs "科技树中不显示（即引用）". */
        public boolean displayed = true;
        /** Tech category override (item/block/unit/map). null = follow content type; "" = uncategorized. */
        public String category;
        /** Tree layout hint (not added as a prerequisite automatically). */
        public String parent = "";
        public ReqData[] prereqs = new ReqData[0];
        public CostData[] costs = new CostData[0];
        /** Item-only switch: unlock this tree/database entry after the item is obtained. */
        public boolean obtainToUnlock = true;

        public NodeData copy(){
            NodeData n = new NodeData();
            n.content = content;
            n.inTree = inTree;
            n.displayed = displayed;
            n.category = category;
            n.parent = parent;
            n.obtainToUnlock = obtainToUnlock;
            if(prereqs != null){
                n.prereqs = new ReqData[prereqs.length];
                for(int i = 0; i < prereqs.length; i++){
                    if(prereqs[i] == null) continue;
                    ReqData r = new ReqData();
                    r.type = prereqs[i].type;
                    r.target = prereqs[i].target;
                    r.hideText = prereqs[i].hideText;
                    n.prereqs[i] = r;
                }
            }
            if(costs != null){
                n.costs = new CostData[costs.length];
                for(int i = 0; i < costs.length; i++){
                    if(costs[i] == null) continue;
                    CostData c = new CostData();
                    c.item = costs[i].item;
                    c.amount = costs[i].amount;
                    n.costs[i] = c;
                }
            }
            return n;
        }
    }

    public static class Data{
        public String planet = "";
        public NodeData[] nodes = new NodeData[0];
        public boolean customized;

        public Data copy(){
            Data d = new Data();
            d.planet = planet;
            d.customized = customized;
            if(nodes != null){
                d.nodes = new NodeData[nodes.length];
                for(int i = 0; i < nodes.length; i++){
                    if(nodes[i] != null) d.nodes[i] = nodes[i].copy();
                }
            }
            return d;
        }
    }

    public static class Store{
        public Data[] trees = new Data[0];
    }

    private static final ObjectMap<String, Data> trees = new ObjectMap<>();
    private static final ObjectMap<Planet, TechNode> installedRoots = new ObjectMap<>();
    private static final ObjectMap<Planet, TechNode> savedRoots = new ObjectMap<>();
    private static @Nullable Fi file;

    private CustomTechTrees(){
    }

    /* ------------------------------------------------------------------ */
    /* Persistence                                                        */
    /* ------------------------------------------------------------------ */

    public static void load(Fi target){
        file = target;
        trees.clear();
        if(target == null || !target.exists()) return;
        try{
            Store store = JsonIO.read(Store.class, target.readString());
            if(store != null && store.trees != null){
                for(Data data : store.trees){
                    if(data != null && data.planet != null && !data.planet.isEmpty()) trees.put(data.planet, data);
                }
            }
        }catch(Throwable t){
            Log.err("[dsh-planet] failed to read techtrees.json", t);
        }
    }

    private static void saveFile(){
        if(file == null) return;
        try{
            Store store = new Store();
            store.trees = trees.values().toSeq().toArray(Data.class);
            file.parent().mkdirs();
            file.writeString(JsonIO.write(store));
        }catch(Throwable t){
            Log.err("[dsh-planet] failed to save techtrees.json", t);
        }
    }

    public static boolean hasCustom(Planet planet){
        if(planet == null || planet.name == null) return false;
        Data data = trees.get(planet.name);
        return data != null && data.customized;
    }

    public static @Nullable Data get(Planet planet){
        return planet == null ? null : trees.get(planet.name);
    }

    /** Draft for the editor: saved data, or a snapshot of the planet's current tree. */
    public static Data draftFor(Planet planet){
        Data saved = get(planet);
        if(saved != null && saved.customized) return saved.copy();
        Data data = new Data();
        data.planet = planet == null ? "" : planet.name;
        if(planet != null && planet.techTree != null){
            ObjectMap<String, NodeData> map = new ObjectMap<>();
            planet.techTree.each(node -> {
                if(node == planet.techTree || node.content == null || node.content instanceof Planet) return;
                if(node.content.removed) return;
                UnlockableContent u = node.content;
                NodeData n = nodeFromRuntime(u, node);
                map.put(u.name, n);
            });
            data.nodes = map.values().toSeq().toArray(NodeData.class);
        }
        return data;
    }

    private static NodeData nodeFromRuntime(UnlockableContent u, TechNode node){
        NodeData n = new NodeData();
        n.content = u.name;
        n.inTree = true;
        n.displayed = true;
        n.parent = node.parent != null && node.parent != node.rootNode && node.parent.content != null
            ? node.parent.content.name : "";
        boolean item = u instanceof Item;
        boolean map = u instanceof SectorPreset;
        if(!item && !map && node.requirements != null){
            Seq<CostData> costs = new Seq<>();
            for(ItemStack stack : node.requirements){
                if(stack == null || stack.item == null) continue;
                CostData c = new CostData();
                c.item = stack.item.name;
                c.amount = stack.amount;
                costs.add(c);
            }
            n.costs = costs.toArray(CostData.class);
        }
        Seq<ReqData> prereqs = new Seq<>();
        boolean selfProduce = false;
        if(node.objectives != null){
            for(Object objective : node.objectives){
                if(objective instanceof Objectives.SectorComplete sc && sc.preset != null){
                    prereqs.add(req(REQ_MAP, sc.preset.name));
                }else if(objective instanceof Objectives.OnSector os && os.preset != null){
                    prereqs.add(req(REQ_MAP, os.preset.name));
                }else if(objective instanceof Objectives.Research r && r.content != null){
                    if(r.content instanceof Item){
                        addReq(prereqs, REQ_ITEM, r.content.name);
                    }else if(r.content instanceof SectorPreset){
                        addReq(prereqs, REQ_MAP, r.content.name);
                    }else{
                        addReq(prereqs, REQ_TECH, r.content.name);
                    }
                }else if(objective instanceof Objectives.Produce p && p.content != null){
                    if(item && p.content == u) selfProduce = true;
                    else if(p.content instanceof Item) addReq(prereqs, REQ_ITEM, p.content.name);
                    else addReq(prereqs, REQ_TECH, p.content.name);
                }
            }
        }
        n.prereqs = prereqs.toArray(ReqData.class);
        if(item) n.obtainToUnlock = selfProduce;
        return n;
    }

    private static ReqData req(int type, String target){
        ReqData r = new ReqData();
        r.type = type;
        r.target = target;
        return r;
    }

    private static void addReq(Seq<ReqData> list, int type, String target){
        for(ReqData existing : list){
            if(existing.type == type && target.equals(existing.target)) return;
        }
        list.add(req(type, target));
    }

    public static void save(Planet planet, Data data){
        if(planet == null || data == null) return;
        Data stored = data.copy();
        stored.planet = planet.name;
        stored.customized = true;
        if(stored.nodes != null){
            Seq<NodeData> kept = new Seq<>();
            for(NodeData n : stored.nodes){
                if(n == null || n.content == null || n.content.isEmpty()) continue;
                UnlockableContent u = resolve(n.content);
                if(u == null || u.removed) continue;
                kept.add(n);
            }
            stored.nodes = kept.toArray(NodeData.class);
        }
        trees.put(planet.name, stored);
        saveFile();
        apply(planet);
    }

    /** Removes saved custom data for a planet being deleted. */
    public static void removePlanet(Planet planet){
        if(planet == null) return;
        trees.remove(planet.name);
        saveFile();
        TechNode installed = installedRoots.remove(planet);
        if(installed != null){
            TechTree.roots.remove(installed, true);
            TechTree.all.remove(installed, true);
        }
        TechNode base = savedRoots.remove(planet);
        if(base != null){
            TechTree.roots.remove(base, true);
        }
        planet.techTree = null;
    }

    /* ------------------------------------------------------------------ */
    /* Runtime tree building                                              */
    /* ------------------------------------------------------------------ */

    public static void applyAll(){
        if(content == null) return;
        for(Planet planet : content.planets()){
            if(hasCustom(planet)) apply(planet);
        }
    }

    /** All current and saved original roots; used for prerequisite candidates. */
    public static Seq<TechNode> allKnownRoots(){
        Seq<TechNode> out = new Seq<>();
        ObjectSet<TechNode> seen = new ObjectSet<>();
        for(TechNode root : TechTree.roots){
            if(root != null && seen.add(root)) out.add(root);
        }
        for(TechNode root : savedRoots.values()){
            if(root != null && seen.add(root)) out.add(root);
        }
        return out;
    }

    /** Original roots for the legacy PlanetTechTreeBuilder. */
    public static Seq<TechNode> legacyRoots(){
        Seq<TechNode> out = new Seq<>();
        ObjectSet<TechNode> seen = new ObjectSet<>();
        ObjectSet<TechNode> installed = new ObjectSet<>();
        for(TechNode root : installedRoots.values()) if(root != null) installed.add(root);
        for(TechNode root : TechTree.roots){
            if(root != null && !installed.contains(root) && seen.add(root)) out.add(root);
        }
        for(TechNode root : savedRoots.values()){
            if(root != null && seen.add(root)) out.add(root);
        }
        return out;
    }

    public static void apply(Planet planet){
        if(planet == null || headless) return;
        Data data = trees.get(planet.name);
        if(data == null || !data.customized) return;

        TechNode previous = installedRoots.remove(planet);
        if(previous != null){
            TechTree.roots.remove(previous, true);
            TechTree.all.remove(previous, true);
        }

        if(!savedRoots.containsKey(planet)){
            TechNode base = planet.techTree;
            savedRoots.put(planet, base);
            if(base != null) TechTree.roots.remove(base, true);
        }

        TechNode root = build(planet, data);
        installedRoots.put(planet, root);
        TechTree.roots.add(root);
        planet.techTree = root;
        applyPlanetExclusivity(planet);
        Log.info("[dsh-planet] custom tech tree installed for @ (@ visible nodes)", planet.name, visibleNodeCount(root));
    }

    private static int visibleNodeCount(TechNode root){
        int[] count = {0};
        root.each(node -> count[0]++);
        return count[0];
    }

    private static @Nullable UnlockableContent resolve(String name){
        if(name == null || name.isEmpty()) return null;
        Content c = content.byName(name);
        if(c instanceof UnlockableContent u) return u.removed ? null : u;
        return content.sector(name);
    }

    private static TechNode build(Planet planet, Data data){
        ObjectMap<String, NodeData> defs = new ObjectMap<>();
        if(data.nodes != null){
            for(NodeData n : data.nodes){
                if(n != null && n.inTree && n.content != null && !n.content.isEmpty()) defs.put(n.content, n);
            }
        }

        ObjectMap<String, TechNode> nodes = new ObjectMap<>();
        ObjectMap<UnlockableContent, TechNode> previousNode = new ObjectMap<>();
        Seq<TechNode> created = new Seq<>();

        TechNode root = new TechNode(null, Blocks.coreShard, new ItemStack[0]);
        root.name = planet.localizedName;
        root.planet = planet;
        root.requiresUnlock = false;
        previousNode.put(Blocks.coreShard, Blocks.coreShard.techNode);
        created.add(root);

        for(NodeData n : defs.values()){
            if(!n.displayed) continue;
            UnlockableContent u = resolve(n.content);
            if(u == null || u instanceof Planet || u.removed) continue;
            if(!previousNode.containsKey(u)) previousNode.put(u, u.techNode);

            boolean special = u instanceof Item || u instanceof SectorPreset;
            ItemStack[] requirements = special ? new ItemStack[0] : toStacks(n.costs);
            TechNode node = new TechNode(root, u, requirements);
            node.planet = planet;
            node.requiresUnlock = false;
            //The constructor auto-adds dependency objectives; a custom tree only
            //shows the objectives configured by the player.
            node.objectives.clear();
            nodes.put(n.content, node);
            created.add(node);
        }

        //Reparent according to the stored parent hint or first visible tech prerequisite.
        for(NodeData n : defs.values()){
            if(!n.displayed) continue;
            TechNode node = nodes.get(n.content);
            if(node == null) continue;

            TechNode parent = null;
            if(n.parent != null && !n.parent.isEmpty() && !n.parent.equals(n.content)){
                parent = nodes.get(n.parent);
            }
            if(parent == null && n.prereqs != null){
                for(ReqData req : n.prereqs){
                    if(req == null || req.type != REQ_TECH || req.target == null || req.target.equals(n.content)) continue;
                    TechNode candidate = nodes.get(req.target);
                    if(candidate != null){
                        parent = candidate;
                        break;
                    }
                }
            }
            if(parent == null || parent == node) parent = root;

            boolean cycle = false;
            for(TechNode p = parent; p != null; p = p.parent){
                if(p == node){
                    cycle = true;
                    break;
                }
            }
            if(cycle) parent = root;

            if(node.parent != parent){
                TechNode oldParent = node.parent;
                if(oldParent != null && oldParent != node){
                    oldParent.children.remove(node, true);
                }
                parent.children.add(node);
                node.parent = parent;
            }
        }

        fixHierarchy(root, planet);
        attachObjectives(planet, defs, nodes);

        //Restore global content pointers; only our cloned tree references clones.
        for(TechNode clone : created){
            if(clone.content == null) continue;
            clone.content.techNodes.remove(clone, true);
            TechNode old = previousNode.get(clone.content);
            clone.content.techNode = old;
            TechTree.all.remove(clone, true);
        }
        return root;
    }

    private static void fixHierarchy(TechNode node, Planet planet){
        node.planet = planet;
        for(TechNode child : node.children){
            child.parent = node;
            child.rootNode = node.rootNode == null ? null : node.rootNode;
            if(node.parent == null) child.rootNode = node;
            child.depth = node.depth + 1;
            fixHierarchy(child, planet);
        }
    }

    private static void attachObjectives(Planet planet, ObjectMap<String, NodeData> defs, ObjectMap<String, TechNode> nodes){
        for(NodeData def : defs.values()){
            TechNode node = nodes.get(def.content);
            if(node == null || node.content == null) continue;
            UnlockableContent u = node.content;
            u.databaseTabs.add(planet);
            if(u instanceof Block block){
                prepareBuildableBlock(block, planet, def);
            }

            if(u instanceof Item item){
                if(def.obtainToUnlock){
                    node.objectives.add(new HiddenProduce(item, false));
                }else{
                    //"关闭则默认已解锁"
                    item.quietUnlock();
                }
                continue;
            }
            if(def.prereqs != null){
                for(ReqData req : def.prereqs){
                    if(req == null) continue;
                    Objectives.Objective objective = objectiveFor(req);
                    if(objective != null) node.objectives.add(objective);
                }
            }
        }
    }

    /**
     * Sandbox/environment props normally have no build category and are hidden
     * from the player build bar.  Once such a block is explicitly accepted into
     * a custom tech tree, make it a real build-bar entry next to the core
     * blocks (Category.effect).  Only placeable blocks are changed; floors and
     * internal/debug blocks are left alone.
     */
    private static void prepareBuildableBlock(Block block, Planet planet, @Nullable NodeData node){
        if(block == null) return;
        block.shownPlanets.add(planet);
        boolean envBlock = isSandboxEnvironmentBlock(block);
        boolean sandboxSource = block.buildVisibility == BuildVisibility.sandboxOnly
            || block.getClass().getName().startsWith("mindustry.world.blocks.sandbox.");
        boolean forceShow = envBlock || sandboxSource;
        if(forceShow) block.placeablePlayer = true;
        boolean placeable = block.placeablePlayer && (block.canBeBuilt() || forceShow);
        if(!placeable) return;

        //Props never call requirements(...), so their category is only the
        //Block-field default and their visibility is hidden.  Put them in the
        //same function category as the core instead of leaving them in a
        //category where the build bar never lists them.
        if(block.category == null || envBlock){
            block.category = Category.effect;
        }
        if(node != null && node.category != null && !node.category.isEmpty()){
            Category chosen = WorkshopContent.gameCategoryForKey(node.category);
            if(chosen != null) block.category = chosen;
        }
        if(forceShow){
            //Explicitly adding a sandbox source or an environment wall/floor
            //to a tech tree makes it a real, visible and unlocked building.
            block.buildVisibility = BuildVisibility.shown;
            block.alwaysUnlocked = true;
            block.placeablePlayer = true;
        }
    }

    private static boolean isSandboxEnvironmentBlock(Block block){
        if(block == null || block == Blocks.air) return false;
        return block instanceof Floor || block instanceof Prop
            || block.getClass().getName().startsWith("mindustry.world.blocks.environment.");
    }

    /**
     * Re-applies planet availability after vanilla content-filter restores.
     *
     * shownPlanets is global state.  Blocks/units that appear in any custom
     * tech tree are treated as managed: an active planet may use one only if
     * it is in THAT planet's custom tree; otherwise we pin it to the opposite
     * planet as a hidden marker.  This also handles blocks whose original
     * shownPlanets is empty (which vanilla interprets as "available on every
     * planet") and environment blocks that were made buildable by 1.36.2.
     */
    public static void applyPlanetExclusivity(Planet planet){
        if(planet == null) return;
        ObjectSet<String> allowed = new ObjectSet<>();
        Data current = trees.get(planet.name);
        if(current == null || !current.customized || current.nodes == null){
            //This planet uses the ordinary TechConfig/PlanetTechTreeBuilder path
            //(no custom tree override). applyTechFilter already pinned its
            //blocks/units according to that planet's selection. Do not hide
            //everything because OTHER planets (Serpulo/Erekir) have custom trees.
            return;
        }
        if(current != null && current.customized && current.nodes != null){
            for(NodeData n : current.nodes){
                if(n != null && n.inTree && n.content != null) allowed.add(n.content);
            }
        }

        ObjectSet<String> managed = new ObjectSet<>();
        for(Data data : trees.values()){
            if(data == null || !data.customized || data.nodes == null) continue;
            for(NodeData n : data.nodes){
                if(n != null && n.inTree && n.content != null) managed.add(n.content);
            }
        }

        Planet hiddenMarker = planet == Planets.erekir ? Planets.serpulo : Planets.erekir;
        for(String name : managed){
            Content c = content.byName(name);
            if(!(c instanceof Block) && !(c instanceof UnitType)) continue;
            if(c.removed) continue;
            UnlockableContent u = (UnlockableContent)c;
            u.shownPlanets.clear();
            if(allowed.contains(name)) u.shownPlanets.add(planet);
            else u.shownPlanets.add(hiddenMarker);
        }

        //Custom content defaults: untagged content behaves like an untagged
        //vanilla entry - usable on Serpulo by default.  Once explicitly added
        //to a custom tech tree it becomes research-controlled and is pinned to
        //the planet(s) whose tree contains it.
        content.each(c -> {
            if(!(c instanceof UnlockableContent u) || !WorkshopContent.isCustom(c) || u.removed) return;
            if(managed.contains(u.name)){
                u.alwaysUnlocked = false;
                if(!(u instanceof Block) && !(u instanceof UnitType)){
                    u.shownPlanets.clear();
                    u.shownPlanets.add(allowed.contains(u.name) ? planet : hiddenMarker);
                }
            }else{
                u.alwaysUnlocked = true;
                u.shownPlanets.clear();
                u.shownPlanets.add(Planets.serpulo);
            }
        });
    }

    /** Backwards-compatible alias used by older call sites. */
    public static void applyPlanetContent(Planet planet){
        applyPlanetExclusivity(planet);
    }

    /** Planets whose (custom or untouched) tech tree contains the named content. */
    public static Seq<Planet> planetsContaining(String contentName){
        Seq<Planet> out = new Seq<>();
        if(contentName == null || contentName.isEmpty()) return out;
        for(Planet planet : content.planets()){
            boolean found = false;
            Data data = trees.get(planet.name);
            if(data != null && data.customized && data.nodes != null){
                for(NodeData n : data.nodes){
                    if(n != null && n.inTree && contentName.equals(n.content) && resolve(n.content) != null){
                        found = true;
                        break;
                    }
                }
            }else if(planet.techTree != null){
                found = treeContains(planet.techTree, contentName);
            }
            if(found) out.add(planet);
        }
        return out;
    }

    private static boolean treeContains(TechNode root, String name){
        if(root == null) return false;
        if(root.content != null && name.equals(root.content.name)) return true;
        for(TechNode child : root.children){
            if(treeContains(child, name)) return true;
        }
        return false;
    }

    /** The two vanilla campaign planets; MOD/custom planets are not "original" planets. */
    public static boolean isOriginalPlanet(Planet planet){
        return planet == Planets.serpulo || planet == Planets.erekir;
    }

    /**
     * Whether the content originally belongs to this planet's unmodified tech
     * tree.  Content added only through this MOD's custom tree (for example
     * dacite-boulder added to Serpulo) is treated as "MOD added".
     */
    public static boolean isOriginalTech(Planet planet, UnlockableContent content){
        if(planet == null || content == null) return false;
        TechNode root = savedRoots.get(planet);
        if(root == null) root = planet.techTree;
        return root != null && treeContains(root, content.name);
    }

    private static @Nullable Objectives.Objective objectiveFor(ReqData req){
        if(req.target == null || req.target.isEmpty()) return null;
        if(req.type == REQ_MAP){
            SectorPreset preset = content.sector(req.target);
            return preset == null ? null : new HiddenSectorComplete(preset, req.hideText);
        }
        if(req.type == REQ_TECH){
            Content c = content.byName(req.target);
            return c instanceof UnlockableContent u ? new HiddenResearch(u, req.hideText) : null;
        }
        if(req.type == REQ_ITEM){
            Item item = content.item(req.target);
            return item == null ? null : new HiddenProduce(item, req.hideText);
        }
        return null;
    }

    private static ItemStack[] toStacks(CostData[] costs){
        if(costs == null || costs.length == 0) return new ItemStack[0];
        Seq<ItemStack> out = new Seq<>();
        for(CostData cost : costs){
            if(cost == null) continue;
            Item item = content.item(cost.item);
            if(item == null || cost.amount <= 0) continue;
            out.add(new ItemStack(item, cost.amount));
        }
        return out.toArray(ItemStack.class);
    }

    /* ------------------------------------------------------------------ */
    /* Objectives                                                         */
    /* ------------------------------------------------------------------ */

    private static String requirementName(String key, String value){
        return Core.bundle.format(key, value);
    }

    public static class HiddenResearch extends Objectives.Research{
        public boolean hidden;

        public HiddenResearch(UnlockableContent content, boolean hidden){
            super(content);
            this.hidden = hidden;
        }

        @Override
        public String display(){
            return hidden ? "???" : requirementName("requirement.research", content.emoji() + " " + content.localizedName);
        }
    }

    public static class HiddenProduce extends Objectives.Produce{
        public boolean hidden;

        public HiddenProduce(UnlockableContent content, boolean hidden){
            super(content);
            this.hidden = hidden;
        }

        @Override
        public String display(){
            return hidden ? "???" : requirementName("requirement.produce", content.emoji() + " " + content.localizedName);
        }
    }

    public static class HiddenSectorComplete extends Objectives.SectorComplete{
        public boolean hidden;

        public HiddenSectorComplete(SectorPreset preset, boolean hidden){
            super(preset);
            this.hidden = hidden;
        }

        @Override
        public boolean complete(){
            return preset != null && preset.sector != null && super.complete();
        }

        @Override
        public String display(){
            return hidden ? "???" : requirementName("requirement.capture", preset.localizedName);
        }
    }
}
