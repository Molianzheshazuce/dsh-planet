package dsh.planetforge;

import arc.*;
import arc.files.*;
import arc.func.*;
import arc.graphics.*;
import arc.graphics.g3d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.content.TechTree.TechNode;
import mindustry.ctype.*;
import mindustry.editor.*;
import mindustry.game.*;
import mindustry.game.EventType.*;
import mindustry.game.Teams.TeamData;
import mindustry.game.Teams.BlockPlan;
import mindustry.gen.Building;
import mindustry.gen.Groups;
import mindustry.gen.Icon;
import mindustry.gen.Player;
import mindustry.gen.Unit;
import mindustry.graphics.*;
import mindustry.graphics.g3d.*;
import mindustry.io.*;
import mindustry.maps.*;
import mindustry.maps.generators.*;
import mindustry.mod.*;
import mindustry.mod.Mods.LoadedMod;
import mindustry.type.*;
import mindustry.ui.*;
import arc.scene.ui.layout.Scl;
import mindustry.ui.dialogs.*;
import mindustry.world.*;
import mindustry.world.blocks.storage.CoreBlock;
import mindustry.world.blocks.defense.turrets.Turret;
import mindustry.world.meta.*;

import static mindustry.Vars.*;

/**
 * A "planet forge" mod.
 *
 * It adds one custom planet (272 sector cells, i.e. the vanilla grid size 3) to the
 * solar system that already contains Serpulo and Erekir.  The planet appearance and its
 * sectors are customizable from the map-selection screen.  Sectors are bound to maps by
 * hand; no sector is generated automatically.
 */
public class PlanetForgeMod extends Mod{
    public static final String MOD_NAME = "dsh-planet";
    public static final String PLANET_NAME = "astra";
    /** 272 cells: PlanetGrid.create(3).tileCount == 10 * 3^3 + 2. */
    public static final int SECTOR_SIZE = 3;
    public static final int DEFAULT_MAP_SIZE = 200;

    public static Planet planet;
    /**
     * True once this classloader's mod instance has completed init() and
     * registered its client listeners.  The Android bootstrap script checks
     * this flag so it does not load classes.dex a second time when the normal
     * Android mod loader already initialized the Java side.
     */
    public static volatile boolean javaInitialized;
    public static ObjectMap<Integer, SectorBinding> bindings = new ObjectMap<>();
    /** Map width for each sector cell; Sector.getSize() must return it before the map is loaded. */
    public static IntIntMap sectorSizes = new IntIntMap();

    public static PlanetConfig planetConfig = new PlanetConfig();
    public static final Color terrainColor1 = Color.valueOf("275a86");
    public static final Color terrainColor2 = Color.valueOf("79c8b7");

    /** All custom planets, including the pre-created Astra. */
    public static final Seq<PlanetData> planetsData = new Seq<>();
    public static final ObjectMap<String, PlanetData> planetDataById = new ObjectMap<>();
    public static final ObjectMap<String, ObjectMap<Integer, SectorBinding>> allBindings = new ObjectMap<>();
    public static final ObjectMap<String, IntIntMap> allSectorSizes = new ObjectMap<>();
    /** Per-sector gameplay rules (mode / difficulty / core fill / infinite resources). */
    public static final ObjectMap<String, ObjectMap<Integer, SectorRule>> allSectorRules = new ObjectMap<>();
    public static ObjectMap<Integer, SectorRule> sectorRules = new ObjectMap<>();
    public static @Nullable PlanetData activeData;
    /** Original shownPlanets for every block/unit, restored when leaving custom planets. */
    private static final ObjectMap<UnlockableContent, ObjectSet<Planet>> originalPlanets = new ObjectMap<>();
    private static final ObjectMap<UnlockableContent, Boolean> originalAlwaysUnlocked = new ObjectMap<>();
    /** Items need their own shownPlanets snapshot: they are not part of block tech filtering. */
    private static final ObjectMap<Item, ObjectSet<Planet>> originalItemPlanets = new ObjectMap<>();
    /** Liquids need the same independent snapshot for the liquid-source selection. */
    private static final ObjectMap<Liquid, ObjectSet<Planet>> originalLiquidPlanets = new ObjectMap<>();

    private static @Nullable Fi configFile;
    private static @Nullable Fi planetFile;
    private static @Nullable Fi planetsFile;
    private static boolean loading;
    private static boolean createdPlanetAtRuntime;

    @Override
    public void loadContent(){
        if(planet != null) return;
        planet = new CustomPlanet(PLANET_NAME, Planets.sun, 1f, SECTOR_SIZE);
        configurePlanet(planet);
        planet.localizedName = "阿斯特拉";
        planet.description = "一颗可自由编辑区块的星球。区块需要在星图工坊中手动添加。";
        planet.details = "地图编辑器 → 星球自定义。";
        //Custom planets are not vanilla tech-tree roots; keep them out of the tree selector.
        planet.techTree = null;
        addLaunchLinks(planet);

        //Load and create workshop custom content (blocks / units / statuses / ...)
        //at the same point in the content lifecycle as normal mod content.
        WorkshopContent.loadContent(this);
    }

    /** Applies the visual / rules defaults shared by the first planet and all added planets. */
    private static void configurePlanet(Planet p){
        p.generator = new ForgePlanetGenerator();
        p.meshLoader = () -> new ForgePlanetMesh(p);
        p.icon = "planet";
        p.iconColor = Color.valueOf("6ec6ff");
        p.atmosphereColor = Color.valueOf("3d8fd1");
        p.landCloudColor = new Color(0.65f, 0.85f, 1f, 0.55f);
        p.cloudMeshLoader = () -> buildCloudMesh(p, planetConfig);
        p.atmosphereRadIn = 0.02f;
        p.atmosphereRadOut = 0.3f;
        p.orbitSpacing = 2f;
        p.drawOrbit = true;
        p.visible = true;
        p.accessible = true;
        p.alwaysUnlocked = true;
        //Vanilla planets do not bloom; blooming a fully custom planet washes
        //its surface out with the nebula colour and hides the painted detail.
        p.bloom = false;
        p.updateLighting = true;
        p.tidalLock = false;
        p.defaultEnv = Env.terrestrial | Env.oxygen | Env.groundWater | Env.groundOil | Env.spores;
        p.defaultCore = Blocks.coreShard;
        p.launchCapacityMultiplier = 0.5f;
        p.allowLaunchSchematics = true;
        p.allowLaunchLoadout = true;
        p.allowLaunchToNumbered = false;
        p.allowSectorInvasion = false;
        p.allowWaves = true;
        p.clearSectorOnLose = false;
        p.startSector = 0;
        p.sectorSeed = 0;
        p.campaignRuleDefaults.fog = false;
        p.campaignRuleDefaults.hideSpawns = true;
        p.campaignRuleDefaults.rtsAI = false;
        p.campaignRuleDefaults.sectorInvasion = false;
        p.ruleSetter = r -> {
            r.waveTeam = Team.crux;
            r.placeRangeCheck = false;
            r.hideSpawns = true;
            r.coreDestroyClear = true;
        };
    }

    private static void addLaunchLinks(Planet p){
        if(!p.launchCandidates.contains(Planets.serpulo)) p.launchCandidates.add(Planets.serpulo);
        if(!p.launchCandidates.contains(Planets.erekir)) p.launchCandidates.add(Planets.erekir);
        if(!Planets.serpulo.launchCandidates.contains(p)) Planets.serpulo.launchCandidates.add(p);
        if(!Planets.erekir.launchCandidates.contains(p)) Planets.erekir.launchCandidates.add(p);
    }

    /** Planet subclass needed because added planets must also override applyRules. */
    public static class CustomPlanet extends Planet{
        private float cloudFade = 1f;

        private final Color oldAtmosphere = new Color();

        public CustomPlanet(String name, Planet parent, float radius, int sectorSize){
            super(name, parent, radius, sectorSize);

            //Sector outlines must sit above the custom terrain; otherwise tall mountains
            //can depth-occlude the whole grid and the planet looks like a plain ball.
            gridMeshLoader = () -> {
                //Keep the grid on the planet surface. Copied terrain is height-clamped
                //so this small lift is enough; custom mountains add only their excess.
                float lift = 0.005f;
                if(generator instanceof ForgePlanetGenerator gen){
                    lift += Math.max(0f, gen.mountainHeight * 0.2f - 0.08f);
                }
                return MeshBuilder.buildPlanetGrid(grid, PlanetRenderer.outlineColor,
                    (PlanetRenderer.outlineRad + lift) * radius);
            };
        }

        @Override
        public void applyRules(Rules rules, boolean customGame){
            super.applyRules(rules, customGame);
            rules.planet = rulesPlanetFor(this);
        }

        @Override
        public void drawClouds(PlanetParams params, Mat3D proj, Mat3D trans){
            //1 - uiAlpha is the same value HexSkyMesh uses for the cloud alpha.
            cloudFade = Mathf.clamp(1f - params.uiAlpha, 0f, 1f);
            super.drawClouds(params, proj, trans);
        }

        @Override
        public void drawAtmosphere(Mesh atmosphere, Camera3D cam){
            //The vanilla atmosphere does not fade during the planet-view transition.
            //It sits over the inner cloud, so the inner layer looks like it pops in
            //while the outer cloud fades. Fade the atmosphere with the same value.
            if(cloudFade <= 0.001f) return;
            if(cloudFade >= 0.999f){
                super.drawAtmosphere(atmosphere, cam);
                return;
            }

            oldAtmosphere.set(atmosphereColor);
            atmosphereColor.mul(cloudFade);
            super.drawAtmosphere(atmosphere, cam);
            atmosphereColor.set(oldAtmosphere);
        }
    }

    /** The rules.planet value that implements the selected tech trees. */
    public static Planet rulesPlanet(){
        return rulesPlanetFor(planet);
    }

    public static Planet rulesPlanetFor(Planet p){
        //A custom planet doubles as its own content-filter planet. Selected blocks have
        //their shownPlanets set to this planet; the build menu calls isOnPlanet(rules.planet).
        return p != null && planetDataById.containsKey(p.name) ? p : Planets.sun;
    }

    @Override
    public void init(){
        if(headless) return;
        if(javaInitialized) return;

        LanguageManager.installSettings();
        WorkshopPerformance.init();

        configFile = mods.getConfigFolder(this).child("sectors.json");
        planetFile = mods.getConfigFolder(this).child("planet.json");
        planetsFile = mods.getConfigFolder(this).child("planets.json");
        CustomTechTrees.load(mods.getConfigFolder(this).child("techtrees.json"));

        //The New Horizon mod's repository check frequently fails on some networks
        //with "Connection reset"; this is only an update check, not a mod error.
        //Clear its repo metadata before ModsDialog starts its background checks.
        for(LoadedMod other : mods.getMods()){
            String display = other.meta == null ? "" : String.valueOf(other.meta.displayName);
            if(("new-horizon".equals(other.name) || display.contains("新视野") || display.contains("New Horizon"))
                && other.meta != null){
                other.meta.repo = null;
            }
        }

        Events.on(ClientLoadEvent.class, e -> {
            WorkshopPerformance.install();
            //Android loads the pre-dexed classes but may call init() without the
            //normal loadContent() pass. Create the pre-built planet defensively.
            if(planet == null){
                WorkshopContent.beginLateLoad();
                loadContent();
                WorkshopContent.endLateLoad();
                if(planet != null){
                    planet.init();
                    if(!headless) planet.load();
                }
            }

            snapshotContentPlanets();
            createdPlanetAtRuntime = false;
            loadPlanets();
            WorkshopContent.ensureSectorItemCapacity();
            CustomTechTrees.applyAll();
            LanguageManager.init();
            //Custom planets are created after the initial save scan; rescan so sector saves
            //on those planets attach correctly. Do not redo it for the pre-created Astra.
            if(createdPlanetAtRuntime){
                for(Planet p : content.planets()){
                    for(Sector sector : p.sectors){
                        sector.save = null;
                    }
                }
                control.saves.load();
            }
            installMapListButton();

            WorkshopContent.onClientLoaded();
            WorkshopContent.ensureSectorItemCapacity();

            String dev = System.getProperty("dshplanet.dev");
            if(dev != null){
                String d = dev.trim();
                if("20".equals(d)){
                    Core.app.post(() -> ContentWorkshopDialog.open(ContentWorkshopDialog.MODE_BLOCK));
                }else if("21".equals(d)){
                    Core.app.post(() -> ContentWorkshopDialog.open(ContentWorkshopDialog.MODE_UNIT));
                }else if("22".equals(d)){
                    Core.app.post(() -> ContentWorkshopDialog.open(ContentWorkshopDialog.MODE_OTHER));
                }else if(d.startsWith("visual:")){
                    String id = d.substring("visual:".length()).trim();
                    Core.app.post(() -> ContentWorkshopDialog.openVisualDev(id));
                }
            }

        });

        //Only refresh the injected workshop row while the map-list dialog is
        //actually on stage. On Android a rotation fires ResizeEvent while the
        //main menu is visible; rebuilding UI inside a hidden dialog during the
        //surface change is unnecessary and can race the native window resize.
        Events.on(ResizeEvent.class, e -> {
            if(ui.maps != null && ui.maps.getScene() != null){
                Core.app.post(this::ensureMapListButton);
            }
        });


        // Unlock the full tech tree only after the player actually lands on this planet.
        // This avoids changing a vanilla campaign that has never touched the new planet.
        Events.on(SectorLaunchLoadoutEvent.class, e -> {
            if(e.sector == null || e.sector.planet == null || e.loadout == null) return;
            if(!planetDataById.containsKey(e.sector.planet.name)) return;

            if(e.sector.planet.defaultCore instanceof CoreBlock core){
                for(Schematic.Stile tile : e.loadout.tiles){
                    if(tile.block instanceof CoreBlock){
                        tile.block = core;
                    }
                }
            }
        });

        //SectorLaunchEvent only fires for new sector play/landing, not for loading
        //an existing save. Replace the landing core there so existing saves are not
        //touched when merely loaded.
        Events.on(SectorLaunchEvent.class, e -> {
            if(e.sector == null || e.sector.planet == null) return;
            //A sector with an existing core keeps it/its block: the landing-core
            //helper is only for a sector that has no core yet.
            if(e.sector.info != null && e.sector.info.hasCore) return;
            if(planetDataById.containsKey(e.sector.planet.name)){
                replaceLandingCore(e.sector.planet);
            }
        });

        Events.on(SaveLoadEvent.class, e -> {
            if(e.isMap || net.client()) return;
            Sector sector = state.rules == null ? null : state.rules.sector;
            if(sector == null || sector.planet == null) return;
            if(!planetDataById.containsKey(sector.planet.name)) return;
            convertExistingSectorTeams(sector);
            applyCurrentSectorRuleToState();
        });

        Events.on(EventType.WorldLoadEvent.class, e -> {
            Planet activePlanet = state.getPlanet();
            if(state.rules.sector != null && planetDataById.containsKey(state.rules.sector.planet.name)){
                Planet target = state.rules.sector.planet;
                if(target != planet){
                    switchPlanet(target, true);
                }
                applyTechFilter(target, activeData == null ? null : activeData.tech);
                //Logic's WorldLoadEvent resets infiniteResources=false for all
                //campaign worlds. Re-apply our sector rule after that reset.
                applyCurrentSectorRuleToState();
                unlockEverythingOnce();
            }else{
                restoreContentPlanets();
            }
            if(activePlanet != null) CustomTechTrees.applyPlanetExclusivity(activePlanet);
            //Control.playSector() assigns state.rules.sector only after
            //SaveSlot.load() returns, i.e. after WorldLoadEvent listeners ran.
            //Apply the actual planet's availability again on the next frame so
            //Erekir-added blocks cannot leak into Serpulo (and vice versa).
            Core.app.post(() -> {
                Planet actual = state.getPlanet();
                if(actual != null) CustomTechTrees.applyPlanetExclusivity(actual);
            });
        });

        Events.run(Trigger.afterGameUpdate, () -> {
            if(state == null || !state.isGame() || state.rules == null
                || state.rules.sector == null || state.rules.sector.planet == null) return;
            if(!planetDataById.containsKey(state.rules.sector.planet.name)) return;
            SectorRule rule = sectorRuleFor(state.rules.sector.planet, state.rules.sector.id);
            if(rule != null && rule.mode == 1){
                state.rules.infiniteResources = true;
            }
            if(rule != null && state.rules.waveTeam != null){
                state.rules.waveTeam.rules().fillItems = rule.fillEnemyCore;
            }
            if(rule != null && rule.mode == 1 && !state.gameOver
                && !state.rules.sector.info.wasCaptured){
                //Logic disables waves when a sandbox map has no enemy spawns,
                //which makes Sector.isCaptured() true. Keep the flag on while
                //leaving the timer off so manual "skip wave" still works and
                //the sector can be defended/captured at the normal win wave.
                state.rules.waves = true;
                state.rules.attackMode = false;
                state.rules.winWave = rule.winWave > 0 ? rule.winWave : DEFAULT_SURVIVAL_WIN_WAVE;
                state.rules.waveTimer = false;
                state.rules.waveSending = true;
            }
        });
        javaInitialized = true;
    }

    /* --------------------------------------------------------------------- */
    /* Map-list button                                                       */
    /* --------------------------------------------------------------------- */

    private void installMapListButton(){
        //MapListDialog.setup() rebuilds its button row every time it is shown or resized.
        //These late listeners run after the built-in setup() listener, so re-add our button.
        ui.maps.shown(() -> Core.app.post(this::ensureMapListButton));
    }

    private void ensureMapListButton(){
        for(var child : ui.maps.buttons.getChildren()){
            if("dsh-workshop-row".equals(child.name)) return;
        }

        //The four workshop entries sit on one level (custom planet, buildings,
        //units, other). Narrow screens wrap them into a 2x2 block so the
        //dialog never grows wider than the screen.
        float available = Core.graphics.getWidth() / Scl.scl(1f);
        if(Core.scene != null && Core.scene.getWidth() > 4f){
            available = Math.min(available, Core.scene.getWidth());
        }
        //Android may deliver a resize event while the reported window size is
        //still zero/very small during a rotation. Never feed a negative width
        //into the button cells.
        available = Math.max(280f, available);
        boolean fourAcross = available >= 860f;
        Table row = new Table();
        row.name = "dsh-workshop-row";
        float w = fourAcross ? 190f : Math.max(100f, Math.min(170f, (available - 48f) / 2f));
        String[][] entries = {
            {"星球自定义", "0"},
            {"自定义建筑", "1"},
            {"自定义单位", "2"},
            {"其他自定义", "3"}
        };
        for(int i = 0; i < entries.length; i++){
            final int idx = i;
            if(!fourAcross && i > 0 && i % 2 == 0) row.row();
            Table cell = new Table();
            Runnable action = () -> {
                if(idx == 0) new PlanetMapDialog().show();
                else ContentWorkshopDialog.open(idx == 1 ? ContentWorkshopDialog.MODE_BLOCK
                    : idx == 2 ? ContentWorkshopDialog.MODE_UNIT : ContentWorkshopDialog.MODE_OTHER);
            };
            if(fourAcross){
                cell.button(entries[i][0], idx == 0 ? Icon.planet : Icon.settings, action)
                    .size(w, 64f).padLeft(i == 0 ? 0f : 4f);
            }else{
                cell.button(entries[i][0], idx == 0 ? Icon.planet : Icon.settings, action)
                    .size(w, 58f).pad(2f);
            }
            row.add(cell);
        }
        ui.maps.buttons.row();
        ui.maps.buttons.add(row).colspan(8).padTop(4f).left();

        Log.info("[dsh-planet] map-list workshop buttons installed");
    }

    /* --------------------------------------------------------------------- */
    /* Binding model                                                          */
    /* --------------------------------------------------------------------- */

    public static class SectorBinding{
        public int cell;
        public String name;
        public String mapFile;
        public String mapPath;
        public int size;
        /** Last known map-file modification time, used to pick up map patches. */
        public long modified;

        public SectorBinding(){}

        public SectorBinding(int cell, String name, Map map){
            this.cell = cell;
            this.name = name;
            this.mapFile = map.file.name();
            this.mapPath = map.file.path();
            this.size = map.width;
            this.modified = map.file.lastModified();
        }
    }

    public static class SaveData{
        public int startSector = 0;
        public SectorBinding[] sectors = new SectorBinding[0];
    }

    /** Rules for one sector cell; independent from map binding. */
    public static class SectorRule{
        public int cell;
        /** 0 = survival, 1 = sandbox, 2 = attack. */
        public int mode;
        /** 0 = auto, 1 = low, 2 = medium, 3 = high, 4 = extreme, 5 = eradication, 6 = unreasonable. */
        public int difficulty;
        public boolean fillEnemyCore = true;
        public boolean infiniteResources = false;
        /** 0 = follow the bound map's winWave (30 when the map has none). */
        public int winWave = 0;

        public SectorRule(){}

        public SectorRule copy(){
            SectorRule r = new SectorRule();
            r.cell = cell;
            r.mode = mode;
            r.difficulty = difficulty;
            r.fillEnemyCore = fillEnemyCore;
            r.infiniteResources = infiniteResources;
            r.winWave = winWave;
            return r;
        }
    }

    public static class PlanetConfig{
        public String name = "阿斯特拉";
        /** Internal content name of the parent planet, or "sun". */
        public String parent = "sun";
        /** World units from the parent centre. -1 uses the constructor's default orbit. */
        public float orbitRadius = -1f;
        /** Planet sphere radius. */
        public float radius = 1f;
        public String terrain1 = "275a86";
        public String terrain2 = "79c8b7";
        /** Brush and paint-bucket colours (independent). */
        public String brushColor = "3d8fd1";
        public String bucketColor = "79c8b7";
        public String atmosphere = "3d8fd1";
        public String icon = "6ec6ff";
        public String cloud = "a6dcff";
        /** Two vanilla-style cloud shells. */
        public String cloudInner = "eba768";
        public String cloudOuter = "eea293";
        /** Cloud layer opacity; negative means "not set yet" (old configs use 0.55). */
        public float cloudAlpha = -1f;
        /** Painted equirectangular surface map, compressed as Base64. Empty = procedural default. */
        public String surface = "";
        public int surfaceW = 256, surfaceH = 128;
        /** True = smoothly blend neighbours; false = original hard-painted pixels. */
        public boolean surfaceBlend = true;
        /** Brush edge opacity, 0 = fully soft, 1 = hard edge. */
        public float brushEdge = 0.85f;
        /** Internal block name of the landing core. */
        public String core = "core-shard";
        /** Player team for every sector on this planet. */
        public String team = "sharded";
        /** Enemy/wave team for every sector on this planet. */
        public String enemyTeam = "crux";
        /** Keep enemy team cores stocked with items. */
        public boolean fillEnemyCore = true;
        /** Give the player infinite building resources. */
        public boolean infiniteResources = false;
        /** Vanilla-style team-coloured night lights driven by sector base scale. */
        public boolean teamGlow = true;
        /** Vanilla Serpulo-style launch restrictions for non-mainline sectors. */
        public boolean launchRestrictions = false;
        /** Relative mountain height, 0 = flat. */
        public float mountainHeight = 0f;
        /** Mountain noise frequency. */
        public float mountainScale = 1.5f;
        /** Atmosphere shell inner/outer radius, relative to planet radius. */
        public float atmosphereInner = 0.02f;
        public float atmosphereOuter = 0.3f;
        /** Decorative ring. */
        public boolean ring = false;
        public float ringInner = 1.35f;
        public float ringOuter = 1.95f;
        public String ringColor = "b8d8ff";
        public float ringAlpha = 0.4f;
        /** Internal name of the planet whose terrain generator was copied. */
        public String copiedFrom = "";

        public PlanetConfig copy(){
            PlanetConfig c = new PlanetConfig();
            c.name = name;
            c.parent = parent;
            c.orbitRadius = orbitRadius;
            c.radius = radius;
            c.terrain1 = terrain1;
            c.terrain2 = terrain2;
            c.brushColor = brushColor;
            c.bucketColor = bucketColor;
            c.atmosphere = atmosphere;
            c.icon = icon;
            c.cloud = cloud;
            c.cloudInner = cloudInner;
            c.cloudOuter = cloudOuter;
            c.cloudAlpha = cloudAlpha;
            c.surface = surface;
            c.surfaceW = surfaceW;
            c.surfaceH = surfaceH;
            c.surfaceBlend = surfaceBlend;
            c.brushEdge = brushEdge;
            c.core = core;
            c.team = team;
            c.enemyTeam = enemyTeam;
            c.fillEnemyCore = fillEnemyCore;
            c.infiniteResources = infiniteResources;
            c.teamGlow = teamGlow;
            c.launchRestrictions = launchRestrictions;
            c.mountainHeight = mountainHeight;
            c.mountainScale = mountainScale;
            c.atmosphereInner = atmosphereInner;
            c.atmosphereOuter = atmosphereOuter;
            c.ring = ring;
            c.ringInner = ringInner;
            c.ringOuter = ringOuter;
            c.ringColor = ringColor;
            c.ringAlpha = ringAlpha;
            c.copiedFrom = copiedFrom;
            return c;
        }
    }

    public static class TechConfig{
        /** Exactly one of these is used during gameplay. */
        public boolean serpulo = true;
        public boolean erekir = false;
        /** If true, every non-sector content item is available. */
        public boolean all = false;
        /** Internal content names selected when all == false. */
        public String[] selected = new String[0];
        /** False for legacy/auto defaults; true after the player edits this tech tree. */
        public boolean customized = false;

        public TechConfig copy(){
            TechConfig c = new TechConfig();
            c.serpulo = serpulo;
            c.erekir = erekir;
            c.all = all;
            c.selected = selected == null ? new String[0] : selected.clone();
            c.customized = customized;
            return c;
        }
    }

    public static class PlanetData{
        public String id;
        public PlanetConfig config = new PlanetConfig();
        public TechConfig tech = new TechConfig();
        /** PlanetGrid subdivision: 2 = 92 cells, 3 = 272 cells, 4 = 812 cells. */
        public int sectorSize = 3;
        /** Copied planets get a fixed "name*" and cannot be renamed. */
        public boolean lockedName;
        public int startSector;
        public SectorBinding[] sectors = new SectorBinding[0];
        public SectorRule[] sectorRules = new SectorRule[0];

        public PlanetData(){}

        public PlanetData(String id, String name){
            this.id = id;
            this.config.name = name;
        }

        public PlanetData copy(){
            PlanetData d = new PlanetData();
            d.id = id;
            d.config = config.copy();
            d.tech = tech.copy();
            d.sectorSize = sectorSize;
            d.lockedName = lockedName;
            d.startSector = startSector;
            d.sectors = sectors == null ? new SectorBinding[0] : sectors.clone();
            d.sectorRules = new SectorRule[sectorRules == null ? 0 : sectorRules.length];
            for(int i = 0; i < d.sectorRules.length; i++){
                d.sectorRules[i] = sectorRules[i] == null ? null : sectorRules[i].copy();
            }
            return d;
        }
    }

    public static class PlanetsSave{
        public String active;
        public PlanetData[] planets = new PlanetData[0];
    }

    public static @Nullable SectorBinding binding(int cell){
        return bindings.get(cell);
    }

    public static @Nullable Map mapFor(SectorBinding binding){
        if(binding == null) return null;

        if(binding.mapPath != null){
            //Custom maps can be patched while the game is running. Reload the local
            //file when its modification time changes so every bound sector sees it.
            try{
                Fi local = new Fi(binding.mapPath);
                if(local.exists() && local.name().endsWith(".msav")){
                    long stamp = local.lastModified();
                    if(binding.modified == 0 || binding.modified != stamp){
                        Map fresh = MapIO.createMap(local, true);
                        if(fresh != null){
                            binding.mapFile = fresh.file.name();
                            binding.mapPath = fresh.file.path();
                            binding.size = fresh.width;
                            binding.modified = stamp;
                            return fresh;
                        }
                    }
                }
            }catch(Throwable ignored){
            }

            Map m = maps.all().find(x -> x.file.path().equals(binding.mapPath));
            if(m != null) return m;

            //Campaign maps live inside the game jar and are not part of Maps.all().
            //Resolve them relative to maps/ and load them as internal maps.
            String path = binding.mapPath.replace('\\', '/');
            int mapsIndex = path.lastIndexOf("maps/");
            String relative = mapsIndex >= 0 ? path.substring(mapsIndex + 5) : path;
            if(relative.endsWith(".msav")) relative = relative.substring(0, relative.length() - 5);

            try{
                Map internal = maps.loadInternalMap(relative);
                if(internal != null) return internal;
            }catch(Throwable ignored){
            }
        }
        if(binding.mapFile != null){
            return maps.all().find(x -> x.file.name().equals(binding.mapFile));
        }
        return null;
    }

    /* --------------------------------------------------------------------- */
    /* Multi-planet data                                                     */
    /* --------------------------------------------------------------------- */

    /** Removes duplicate PlanetData entries, preferring the canonical Astra. */
    private static void dedupePlanetData(){
        Seq<PlanetData> original = new Seq<>(planetsData);
        ObjectMap<String, PlanetData> keep = new ObjectMap<>();

        for(PlanetData data : original){
            if(data == null) continue;
            String key = data.config != null && data.config.name != null && !data.config.name.trim().isEmpty()
                ? data.config.name.trim() : data.id;
            if(key == null || key.isEmpty()) continue;

            PlanetData current = keep.get(key);
            if(current == null){
                keep.put(key, data);
            }else if("dsh-planet-astra".equals(data.id) && !"dsh-planet-astra".equals(current.id)){
                planetDataById.remove(current.id);
                allBindings.remove(current.id);
                allSectorSizes.remove(current.id);
                Planet replaced = content.planet(current.id);
                if(replaced != null) content.remove(replaced);
                keep.put(key, data);
            }else if(!data.id.equals(current.id)){
                planetDataById.remove(data.id);
                allBindings.remove(data.id);
                allSectorSizes.remove(data.id);
                Planet duplicate = content.planet(data.id);
                if(duplicate != null) content.remove(duplicate);
                Log.info("[dsh-planet] removed duplicate planet @ (@)", data.id, key);
            }
        }

        planetsData.clear();
        for(PlanetData data : original){
            if(data == null) continue;
            String key = data.config != null && data.config.name != null && !data.config.name.trim().isEmpty()
                ? data.config.name.trim() : data.id;
            PlanetData kept = keep.get(key);
            if(kept == data && !planetsData.contains(data)){
                planetsData.add(data);
            }
        }
    }

    public static void loadPlanets(){
        if(loading) return;
        loading = true;

        try{
            PlanetsSave save = null;
            if(planetsFile != null && planetsFile.exists()){
                try{
                    save = JsonIO.read(PlanetsSave.class, planetsFile.readString());
                }catch(Throwable t){
                    Log.err("[dsh-planet] failed to read planets.json", t);
                }
            }

            if(save != null && save.planets != null){
                for(PlanetData data : save.planets){
                    registerPlanetData(data);
                }
            }

            //Migrate the original single-planet files.
            if(planetsData.isEmpty()){
                PlanetConfig cfg = planetConfig;
                if(planetFile != null && planetFile.exists()){
                    try{
                        PlanetConfig old = JsonIO.read(PlanetConfig.class, planetFile.readString());
                        if(old != null) cfg = old;
                    }catch(Throwable ignored){}
                }
                cfg.parent = "sun";
                cfg.orbitRadius = planet.orbitRadius;
                cfg.radius = planet.radius;

                PlanetData data = new PlanetData(planet.name, cfg.name == null || cfg.name.trim().isEmpty() ? "阿斯特拉" : cfg.name);
                data.config = cfg;

                if(configFile != null && configFile.exists()){
                    try{
                        SaveData old = JsonIO.read(SaveData.class, configFile.readString());
                        if(old != null){
                            data.startSector = old.startSector;
                            data.sectors = old.sectors;
                        }
                    }catch(Throwable ignored){}
                }
                registerPlanetData(data);
            }

            //Remove orphan/duplicate custom planets left by older test sessions.
            //Prefer the canonical dsh-planet-astra entry when several have the same
            //visible planet name.
            dedupePlanetData();

            for(Planet p : new Seq<>(content.planets())){
                if(p.name != null && p.name.startsWith("dsh-planet-") && !planetDataById.containsKey(p.name)){
                    content.remove(p);
                }
            }

            for(PlanetData data : planetsData){
                if(data.id == null || data.id.isEmpty()) continue;

                //Old versions pre-created this planet under the content name
                //"astra", while the saved data id is "dsh-planet-astra". Reusing
                //both created two planets with the same visible name.
                if("dsh-planet-astra".equals(data.id) && content.planet(data.id) == null
                    && planet != null && "astra".equals(planet.name)){
                    content.remove(planet);
                    planet = null;
                }

                Planet p = content.planet(data.id);
                if(p == null){
                    p = createPlanet(data);
                }
                applyPlanetData(p, data);
                loadDataBindings(p, data);
            }

            Planet active = null;
            if(save != null && save.active != null) active = content.planet(save.active);
            if(active == null && planetsData.size > 0) active = content.planet(planetsData.first().id);
            if(active == null) active = planet;

            switchPlanet(active, false);
        }catch(Throwable t){
            Log.err("[dsh-planet] failed to load planets", t);
        }finally{
            loading = false;
        }

        savePlanets();
    }

    private static void ensureDefaultTech(TechConfig tech){
        if(tech == null || tech.customized || tech.all) return;
        if(tech.selected != null && tech.selected.length > 0) return;

        ObjectSet<String> names = new ObjectSet<>();
        TechNode root = Planets.serpulo.techTree;
        if(root != null){
            root.each(node -> {
                UnlockableContent c = node.content;
                if(c == null || c instanceof SectorPreset || c instanceof Planet) return;
                if(c instanceof Block || c instanceof UnitType) names.add(c.name);
            });
        }

        tech.selected = new String[names.size];
        int i = 0;
        for(String name : names) tech.selected[i++] = name;
    }

    private static void registerPlanetData(PlanetData data){
        if(data == null || data.id == null || data.id.isEmpty()) return;
        if(data.config == null) data.config = new PlanetConfig();
        if(data.tech == null) data.tech = new TechConfig();
        if(data.sectors == null) data.sectors = new SectorBinding[0];
        if(data.sectorRules == null) data.sectorRules = new SectorRule[0];
        ensureDefaultTech(data.tech);

        if(!planetDataById.containsKey(data.id)){
            planetsData.add(data);
            planetDataById.put(data.id, data);
        }else{
            PlanetData old = planetDataById.get(data.id);
            old.config = data.config;
            old.tech = data.tech;
            old.startSector = data.startSector;
            old.sectors = data.sectors;
        }
    }

    @Nullable
    private static Planet resolveParent(String parentName){
        if(parentName == null || parentName.isEmpty() || "sun".equals(parentName)) return Planets.sun;
        Planet parent = content.planet(parentName);
        return parent == null ? Planets.sun : parent;
    }

    private static Planet createPlanet(PlanetData data){
        createdPlanetAtRuntime = true;
        PlanetConfig cfg = data.config == null ? new PlanetConfig() : data.config;
        Planet parent = resolveParent(cfg.parent);
        float radius = cfg.radius > 0.2f ? cfg.radius : 1f;
        int size = Mathf.clamp(data.sectorSize, 2, 4);

        CustomPlanet p = new CustomPlanet(data.id, parent, radius, size);
        configurePlanet(p);
        p.localizedName = cfg.name == null || cfg.name.trim().isEmpty() ? data.id : cfg.name;
        p.techTree = null;

        if(cfg.orbitRadius > 0f){
            p.orbitRadius = cfg.orbitRadius;
            p.orbitTime = Mathf.pow(p.orbitRadius, 1.5f) * 1000f;
        }

        p.init();
        if(!headless) p.load();
        addLaunchLinks(p);
        parent.updateTotalRadius();
        return p;
    }

    private static void applyPlanetData(Planet p, PlanetData data){
        PlanetConfig cfg = data.config == null ? new PlanetConfig() : data.config;

        String name = cfg.name == null ? "" : cfg.name.trim();
        p.localizedName = name.isEmpty() ? "阿斯特拉" : name;
        p.techTree = null;

        Planet parent = resolveParent(cfg.parent);
        if(p.parent != parent){
            if(p.parent != null) p.parent.children.remove(p);
            p.parent = parent;
            if(parent != null && !parent.children.contains(p)) parent.children.add(p);
            for(p.solarSystem = p; p.solarSystem.parent != null; p.solarSystem = p.solarSystem.parent);
            if(parent != null) parent.updateTotalRadius();
        }

        if(cfg.radius > 0.2f) p.radius = cfg.radius;
        if(cfg.orbitRadius > 0f){
            p.orbitRadius = cfg.orbitRadius;
            p.orbitTime = Mathf.pow(p.orbitRadius, 1.5f) * 1000f;
        }

        p.defaultCore = resolveCore(cfg.core);
        p.atmosphereColor.set(parseColor(cfg.atmosphere, Color.valueOf("3d8fd1")));
        p.iconColor.set(parseColor(cfg.icon, Color.valueOf("6ec6ff")));
        p.landCloudColor.set(parseColor(cfg.cloud, Color.valueOf("a6dcff")))
            .a(Mathf.clamp(cfg.cloudAlpha < 0f ? 0.55f : cfg.cloudAlpha, 0f, 1f));
        p.cloudMeshLoader = () -> buildCloudMesh(p, cfg);
        //Setting the loader is not enough: the planet already has a cloud mesh built
        //from the previous colours. Rebuild it so saved colours apply immediately.
        rebuildCloudMesh(p, cfg);
        p.atmosphereRadIn = Mathf.clamp(cfg.atmosphereInner, 0f, 1f);
        p.atmosphereRadOut = Mathf.clamp(cfg.atmosphereOuter, 0.02f, 1.5f);
        p.hasAtmosphere = true;

        Color terrain1 = parseColor(cfg.terrain1, Color.valueOf("275a86"));
        Color terrain2 = parseColor(cfg.terrain2, Color.valueOf("79c8b7"));

        ForgePlanetGenerator generator;
        Planet copiedSource = cfg.copiedFrom == null || cfg.copiedFrom.isEmpty() ? null : content.planet(cfg.copiedFrom);
        //Only vanilla generators are safe to delegate to. Third-party planet
        //generators can depend on their own mod state and crash when rendered
        //through a copied planet.
        if(copiedSource != null && copiedSource != p && copiedSource.generator != null
            && (copiedSource == Planets.serpulo || copiedSource == Planets.erekir)){
            generator = new CopiedPlanetGenerator(copiedSource.generator);
        }else{
            generator = new ForgePlanetGenerator();
        }
        generator.setColors(terrain1, terrain2);
        generator.setAppearance(cfg);
        generator.setSurface(cfg);
        generator.planet = p;
        p.generator = generator;
        p.meshLoader = () -> new ForgePlanetMesh(p);

        if(p == planet){
            //The painted RGB surface is the source of truth now; the sector globe
            //uses a plain white base until the planet mesh paints it.
            terrainColor1.set(Color.white);
            terrainColor2.set(Color.white);
        }

        p.totalRadius = p.radius;
        p.updateTotalRadius();
        if(p.parent != null) p.parent.updateTotalRadius();

        if(!headless && p.mesh != null){
            p.reloadMesh();
            if(p.gridMesh != null){
                p.gridMesh.dispose();
                p.gridMesh = p.gridMeshLoader.get();
            }
        }

        if(copiedSource != null){
            applyCopiedPlanetRules(p, copiedSource);
        }

        if(!headless){
            PlanetTechTreeBuilder.rebuild(p, data.tech);
        }

        applyPlanetTeamRules(p, cfg);
    }

    private static void applyCopiedPlanetRules(Planet target, Planet source){
        target.defaultEnv = source.defaultEnv;
        target.allowWaves = source.allowWaves;
        target.allowSectorInvasion = source.allowSectorInvasion;
        target.allowLaunchSchematics = source.allowLaunchSchematics;
        target.allowLaunchLoadout = source.allowLaunchLoadout;
        target.allowLaunchToNumbered = source.allowLaunchToNumbered;
        target.clearSectorOnLose = source.clearSectorOnLose;
        target.launchCapacityMultiplier = source.launchCapacityMultiplier;
        if(source.campaignRuleDefaults != null){
            target.campaignRuleDefaults.difficulty = source.campaignRuleDefaults.difficulty;
            target.campaignRuleDefaults.fog = source.campaignRuleDefaults.fog;
            target.campaignRuleDefaults.hideSpawns = source.campaignRuleDefaults.hideSpawns;
            target.campaignRuleDefaults.sectorInvasion = source.campaignRuleDefaults.sectorInvasion;
            target.campaignRuleDefaults.randomWaveAI = source.campaignRuleDefaults.randomWaveAI;
            target.campaignRuleDefaults.legacyLaunchPads = source.campaignRuleDefaults.legacyLaunchPads;
            target.campaignRuleDefaults.rtsAI = source.campaignRuleDefaults.rtsAI;
            target.campaignRuleDefaults.clearSectorOnLose = source.campaignRuleDefaults.clearSectorOnLose;
            target.campaignRuleDefaults.pauseDisabled = source.campaignRuleDefaults.pauseDisabled;
        }
        if(source.ruleSetter != null){
            target.ruleSetter = source.ruleSetter;
        }
    }

    public static void switchPlanet(Planet target, boolean saveCurrent){
        if(target == null) return;
        if(saveCurrent && activeData != null) syncActiveData();

        planet = target;
        activeData = planetDataById.get(target.name);
        if(activeData == null){
            activeData = new PlanetData(target.name, target.localizedName);
            registerPlanetData(activeData);
        }

        planetConfig = activeData.config;
        terrainColor1.set(parseColor(planetConfig.terrain1, Color.valueOf("275a86")));
        terrainColor2.set(parseColor(planetConfig.terrain2, Color.valueOf("79c8b7")));

        ObjectMap<Integer, SectorBinding> map = allBindings.get(target.name);
        if(map == null){
            map = new ObjectMap<>();
            allBindings.put(target.name, map);
        }
        bindings = map;

        IntIntMap sizes = allSectorSizes.get(target.name);
        if(sizes == null){
            sizes = new IntIntMap();
            allSectorSizes.put(target.name, sizes);
        }
        sectorSizes = sizes;

        ObjectMap<Integer, SectorRule> rules = allSectorRules.get(target.name);
        if(rules == null){
            rules = new ObjectMap<>();
            allSectorRules.put(target.name, rules);
        }
        sectorRules = rules;

        target.startSector = Mathf.clamp(activeData.startSector, 0, target.sectors.size - 1);
    }

    public static String nextPlanetId(){
        int index = 1;
        while(content.planet("dsh-planet-custom-" + index) != null || planetDataById.containsKey("dsh-planet-custom-" + index)){
            index++;
        }
        return "dsh-planet-custom-" + index;
    }

    public static @Nullable Planet copyPlanet(Planet source){
        try{
            return copyPlanetUnsafe(source);
        }catch(Throwable t){
            reportCrash("复制星球失败", t);
            return null;
        }
    }

    private static @Nullable Planet copyPlanetUnsafe(Planet source){
        if(source == null || source == Planets.sun) return null;
        if(source.localizedName != null && source.localizedName.endsWith("*")) return null;
        //Custom planets only support the standard 92/272/812 grids; skip tiny asteroids.
        if(source.sectors.size < 92) return null;

        String baseName = source.localizedName == null || source.localizedName.isEmpty() ? source.name : source.localizedName;
        String name = baseName + "*";
        for(PlanetData existing : planetsData){
            if(existing.config != null && name.equals(existing.config.name)) return null;
        }

        PlanetData sourceData = planetDataById.get(source.name);
        PlanetData data = new PlanetData(nextPlanetId(), name);
        data.lockedName = true;

        //Start from the source configuration when copying another custom planet, then
        //override only the identity/orbit fields.
        if(sourceData != null && sourceData.config != null){
            data.config = sourceData.config.copy();
        }
        data.config.name = name;
        data.config.parent = source.parent == null ? "sun" : source.parent.name;
        data.config.orbitRadius = source.orbitRadius + 10f;
        data.config.radius = source.radius;
        data.config.copiedFrom = source.name;

        //Prefer the source planet's own player/enemy team rules when copying.
        Team[] inheritedTeams = sourceTeams(source);
        if(sourceData == null || data.config.team == null || data.config.team.isEmpty()){
            data.config.team = inheritedTeams[0].name;
        }
        if(sourceData == null || data.config.enemyTeam == null || data.config.enemyTeam.isEmpty()){
            data.config.enemyTeam = inheritedTeams[1].name;
        }

        if(sourceData == null){
            //Vanilla/mod planet: use its representative colours. Its terrain generator is
            //copied at runtime via copiedFrom, so the surface still looks like the source.
            data.config.terrain1 = colorHex(source.iconColor);
            data.config.terrain2 = colorHex(source.atmosphereColor);
            data.config.atmosphere = colorHex(source.atmosphereColor);
            data.config.icon = colorHex(source.iconColor);
            data.config.cloud = colorHex(source.landCloudColor);
            if(source.defaultCore != null){
                data.config.core = source.defaultCore.name;
            }
        }

        data.sectorSize = sourceData != null ? sourceData.sectorSize
            : source.sectors.size >= 700 ? 4 : source.sectors.size >= 200 ? 3 : 2;

        if(sourceData == null){
            //Vanilla/mod planets with hand-authored campaign sectors can share those
            //map files directly. Procedural sectors remain empty for manual binding.
            Seq<SectorBinding> copied = new Seq<>();
            for(Sector sector : source.sectors){
                if(sector.preset == null) continue;

                Map map = sector.preset.generator == null ? null : sector.preset.generator.map;
                if(map == null){
                    map = loadPresetMap(source, sector.preset);
                }
                if(map == null) continue;

                SectorBinding binding = new SectorBinding(sector.id, sector.name(), map);
                copied.add(binding);
            }
            data.sectors = copied.toArray(SectorBinding.class);
            data.startSector = source.startSector;
            Log.info("[dsh-planet] copied @ fixed-map sectors: @/@", source.name, copied.size, source.sectors.size);
        }

        if(sourceData != null && sourceData.tech != null){
            data.tech = sourceData.tech.copy();
            data.startSector = sourceData.startSector;
            data.sectors = new SectorBinding[sourceData.sectors.length];
            for(int i = 0; i < sourceData.sectors.length; i++){
                SectorBinding old = sourceData.sectors[i];
                if(old == null) continue;
                SectorBinding copy = new SectorBinding();
                copy.cell = old.cell;
                copy.name = old.name;
                copy.mapFile = old.mapFile;
                copy.mapPath = old.mapPath;
                copy.size = old.size;
                copy.modified = old.modified;
                data.sectors[i] = copy;
            }
        }else if(source.techTree != null){
            ObjectSet<String> names = new ObjectSet<>();
            source.techTree.each(node -> {
                UnlockableContent c = node.content;
                if(c == null || c instanceof SectorPreset || c instanceof Planet) return;
                if(c instanceof Block || c instanceof UnitType) names.add(c.name);
            });

            data.tech.all = false;
            data.tech.customized = true;
            data.tech.selected = new String[names.size];
            int index = 0;
            for(String contentName : names) data.tech.selected[index++] = contentName;
        }else{
            data.tech.all = true;
            data.tech.customized = true;
        }

        Planet copy = addPlanet(data);

        //Carry over the source planet's campaign/sector rule defaults.
        copy.defaultEnv = source.defaultEnv;
        copy.allowWaves = source.allowWaves;
        copy.allowSectorInvasion = source.allowSectorInvasion;
        copy.allowLaunchSchematics = source.allowLaunchSchematics;
        copy.allowLaunchLoadout = source.allowLaunchLoadout;
        copy.allowLaunchToNumbered = source.allowLaunchToNumbered;
        copy.clearSectorOnLose = source.clearSectorOnLose;
        copy.launchCapacityMultiplier = source.launchCapacityMultiplier;
        if(source.campaignRuleDefaults != null){
            copy.campaignRuleDefaults.difficulty = source.campaignRuleDefaults.difficulty;
            copy.campaignRuleDefaults.fog = source.campaignRuleDefaults.fog;
            copy.campaignRuleDefaults.hideSpawns = source.campaignRuleDefaults.hideSpawns;
            copy.campaignRuleDefaults.sectorInvasion = source.campaignRuleDefaults.sectorInvasion;
            copy.campaignRuleDefaults.randomWaveAI = source.campaignRuleDefaults.randomWaveAI;
            copy.campaignRuleDefaults.legacyLaunchPads = source.campaignRuleDefaults.legacyLaunchPads;
            copy.campaignRuleDefaults.rtsAI = source.campaignRuleDefaults.rtsAI;
            copy.campaignRuleDefaults.clearSectorOnLose = source.campaignRuleDefaults.clearSectorOnLose;
            copy.campaignRuleDefaults.pauseDisabled = source.campaignRuleDefaults.pauseDisabled;
        }
        if(source.ruleSetter != null){
            copy.ruleSetter = source.ruleSetter;
        }

        return copy;
    }

    private static @Nullable Map loadPresetMap(Planet source, SectorPreset preset){
        String[] candidates = {
            source.name + "/" + preset.name,
            preset.name
        };

        for(String candidate : candidates){
            try{
                Map map = maps.loadInternalMap(candidate);
                if(map != null) return map;
            }catch(Throwable ignored){
            }
        }
        return null;
    }

    private static String colorHex(Color color){
        if(color == null) return "ffffff";
        return String.format("%02x%02x%02x",
            (int)(Mathf.clamp(color.r, 0f, 1f) * 255f),
            (int)(Mathf.clamp(color.g, 0f, 1f) * 255f),
            (int)(Mathf.clamp(color.b, 0f, 1f) * 255f));
    }

    public static Block resolveCore(String name){
        Block block = name == null ? null : content.block(name);
        return block instanceof CoreBlock ? block : Blocks.coreShard;
    }

    public static Team resolveTeam(String name, Team fallback){
        for(Team team : Team.baseTeams){
            if(team.name.equals(name)) return team;
        }
        return fallback == null ? Team.sharded : fallback;
    }

    private static Team[] sourceTeams(Planet source){
        Team player = Team.sharded;
        Team enemy = Team.crux;

        try{
            Rules rules = new Rules();
            SectorPreset representative = null;
            for(Sector sector : source.sectors){
                if(sector.preset != null){
                    representative = sector.preset;
                    break;
                }
            }
            if(representative != null && representative.rules != null){
                representative.rules.get(rules);
            }
            if(source.ruleSetter != null){
                source.ruleSetter.get(rules);
            }
            if(rules.defaultTeam != null) player = rules.defaultTeam;
            if(rules.waveTeam != null) enemy = rules.waveTeam;
        }catch(Throwable ignored){
        }

        return new Team[]{player, enemy};
    }

    /**
     * Team changes must also migrate an already-played sector save.  Without
     * this the loaded world still has the old defaultTeam's cores while the
     * planet rule setter switches defaultTeam, so Control.playSector thinks
     * the player has no core and regenerates the map.
     */
    private static void convertExistingSectorTeams(Sector sector){
        if(sector == null || sector.info == null || !sector.info.hasCore
            || sector.planet == null) return;

        Team newPlayer = teamFor(sector.planet, false);
        Team newEnemy = teamFor(sector.planet, true);
        Team oldPlayer = state.rules.defaultTeam;
        Team oldEnemy = state.rules.waveTeam;

        //If the team was changed more than once, the cached defaultTeam may
        //belong to an intermediate team. Recover the actual saved core team.
        TeamData playerData = oldPlayer == null ? null : state.teams.get(oldPlayer);
        if(playerData == null || playerData.cores.size == 0){
            for(Tile tile : world.tiles){
                if(tile.build instanceof CoreBlock.CoreBuild core
                    && core.team != Team.derelict && core.team != oldEnemy){
                    oldPlayer = core.team;
                    break;
                }
            }
        }
        if(oldPlayer == null) oldPlayer = newPlayer;
        if(oldEnemy == null || oldEnemy == Team.derelict) oldEnemy = newEnemy;

        boolean playerChange = oldPlayer != newPlayer;
        boolean enemyChange = oldEnemy != newEnemy && oldEnemy != oldPlayer;
        state.rules.defaultTeam = newPlayer;
        state.rules.waveTeam = newEnemy;
        if(!playerChange && !enemyChange) return;

        Seq<Building> buildings = new Seq<>();
        for(Tile tile : world.tiles){
            if(tile.build != null) buildings.add(tile.build);
        }
        Seq<Unit> units = new Seq<>();
        Groups.unit.each(u -> units.add(u));

        for(Building building : buildings){
            Team from = building.team;
            Team target = from;
            if(playerChange && from == oldPlayer) target = newPlayer;
            else if(enemyChange && from == oldEnemy) target = newEnemy;
            if(target != from) building.changeTeam(target);
        }
        for(Unit unit : units){
            Team from = unit.team();
            Team target = from;
            if(playerChange && from == oldPlayer) target = newPlayer;
            else if(enemyChange && from == oldEnemy) target = newEnemy;
            if(target != from) unit.team(target);
        }
        for(Player p : Groups.player){
            Team from = p.team();
            Team target = from;
            if(playerChange && from == oldPlayer) target = newPlayer;
            else if(enemyChange && from == oldEnemy) target = newEnemy;
            if(target != from) p.team(target);
        }
        if(playerChange) moveTeamPlans(oldPlayer, newPlayer);
        if(enemyChange) moveTeamPlans(oldEnemy, newEnemy);
    }

    private static void moveTeamPlans(Team from, Team to){
        if(from == null || to == null || from == to) return;
        TeamData a = state.teams.get(from), b = state.teams.get(to);
        if(a == null || b == null) return;
        for(BlockPlan plan : a.plans) b.plans.addLast(plan);
        a.plans.clear();
    }

    private static void applyPlanetTeamRules(Planet target, PlanetConfig cfg){
        Team player = resolveTeam(cfg == null ? null : cfg.team, Team.sharded);
        Team enemy = resolveTeam(cfg == null ? null : cfg.enemyTeam, Team.crux);

        Cons<Rules> oldPlanet = target.ruleSetter;
        target.ruleSetter = r -> {
            if(oldPlanet != null) oldPlanet.get(r);
            //Loading an existing sector save must keep the teams stored in its
            //save: changing the planet's player team only affects new sectors.
            //Overwriting defaultTeam here made defaultTeam.cores() empty and
            //made Control.playSector regenerate the sector, losing its core.
            boolean savedCore = r.sector != null && r.sector.save != null
                && r.sector.info != null && r.sector.info.hasCore;
            if(!savedCore){
                r.defaultTeam = player;
                r.waveTeam = enemy;
            }
        };

        for(Sector sector : target.sectors){
            if(sector.preset == null) continue;

            Cons<Rules> oldSector = sector.preset.rules;
            sector.preset.rules = r -> {
                if(oldSector != null) oldSector.get(r);
                r.defaultTeam = player;
                r.waveTeam = enemy;
            };
        }
    }

    /** Difficulty preset values that map to the vanilla threat labels. */
    public static float difficultyValue(int level){
        switch(level){
            case 1: return 1f;
            case 2: return 3f;
            case 3: return 6f;
            case 4: return 9f;
            case 5: return 10f;
            case 6: return 13f;
            default: return 0f;
        }
    }

    public static String difficultyName(int level){
        switch(level){
            case 1: return "低度";
            case 2: return "中度";
            case 3: return "高度";
            case 4: return "极高";
            case 5: return "毁灭";
            case 6: return "不合理";
            default: return "自动";
        }
    }

    public static String modeName(int mode){
        switch(mode){
            case 1: return "沙盒";
            case 2: return "进攻";
            default: return "生存";
        }
    }

    /** Returns (and lazily creates) the rules of one sector of a planet. */
    public static SectorRule sectorRuleFor(Planet target, int cell){
        if(target == null) target = planet;
        if(target == null) return new SectorRule();

        ObjectMap<Integer, SectorRule> rules = allSectorRules.get(target.name);
        if(rules == null){
            rules = new ObjectMap<>();
            allSectorRules.put(target.name, rules);
        }

        SectorRule rule = rules.get(cell);
        if(rule == null){
            PlanetData data = planetDataById.get(target.name);
            PlanetConfig cfg = data != null ? data.config : planetConfig;
            rule = new SectorRule();
            rule.cell = cell;
            rule.mode = 0;
            rule.difficulty = 0;
            rule.fillEnemyCore = cfg == null || cfg.fillEnemyCore;
            rule.infiniteResources = cfg != null && cfg.infiniteResources;
            rules.put(cell, rule);
        }
        return rule;
    }

    /** Copy of the active planet's rule for the editor. */
    public static SectorRule currentSectorRule(int cell){
        return sectorRuleFor(planet, cell).copy();
    }

    /** Stores a sector rule, re-applies it to the sector preset and saves. */
    public static void setSectorRule(SectorRule rule){
        if(planet == null || rule == null) return;
        SectorRule previousRule = sectorRules.get(rule.cell);
        SectorRule stored = rule.copy();
        sectorRules.put(stored.cell, stored);
        if(activeData != null){
            activeData.sectorRules = sectorRules.values().toSeq().toArray(SectorRule.class);
        }

        SectorBinding binding = bindings.get(stored.cell);
        if(binding != null){
            Map map = mapFor(binding);
            if(map != null){
                bind(planet, stored.cell, map, binding.name, bindings, sectorSizes);
                applyPlanetTeamRules(planet, planetConfig);
            }
        }
        if(previousRule != null && previousRule.mode != stored.mode){
            resetSectorCaptureState(planet.sectors.get(stored.cell), stored, true);
        }
        planet.updateBaseCoverage();
        savePlanets();
    }

    private static final int DEFAULT_SURVIVAL_WIN_WAVE = 30;

    /** Clear a stale captured state (the old captureWave=1 bug) when rules/map change. */
    private static void resetSectorCaptureState(Sector sector, SectorRule rule, boolean clearSave){
        if(sector == null || sector.info == null || rule == null) return;
        boolean attack = rule.mode == 2;
        sector.info.waves = !attack;
        sector.info.attack = attack;
        sector.info.winWave = rule.mode == 2 ? 0
            : (rule.winWave > 0 ? rule.winWave : DEFAULT_SURVIVAL_WIN_WAVE);
        sector.info.wave = 1;
        sector.info.wasCaptured = false;
        if(clearSave) sector.save = null;
    }

    /** Per-sector rules applied inside each sector preset's rules callback. */
    private static void applySectorRule(Rules r, Planet target, SectorRule rule){
        boolean sandbox = rule.mode == 1;
        boolean attack = rule.mode == 2;
        boolean survival = !sandbox && !attack;

        r.infiniteResources = sandbox;
        //Sandbox keeps the wave flag on (but pauses timers) so Sector.isCaptured()
        //does not immediately mark a custom sandbox sector as completed.
        r.waves = !attack;
        r.waveTimer = survival;
        r.waveSending = !attack;
        r.attackMode = attack;
        r.winWave = attack ? 0 : (rule.winWave > 0 ? rule.winWave : DEFAULT_SURVIVAL_WIN_WAVE);

        PlanetData data = planetDataById.get(target.name);
        PlanetConfig cfg = data != null ? data.config : planetConfig;
        Team enemy = resolveTeam(cfg == null ? null : cfg.enemyTeam, Team.crux);
        r.teams.get(enemy).fillItems = rule.fillEnemyCore;
    }

    /** Called after a world load / save load: reapply the sector's current rule. */
    private static void applyCurrentSectorRuleToState(){
        if(state == null || state.rules == null || state.rules.sector == null) return;
        Sector sector = state.rules.sector;
        if(sector.planet == null || !planetDataById.containsKey(sector.planet.name)) return;
        SectorRule rule = sectorRuleFor(sector.planet, sector.id);
        if(rule != null) applySectorRule(state.rules, sector.planet, rule);
    }

    /** Surface a mod failure in-game instead of letting it kill the process. */
    public static void reportCrash(String stage, Throwable t){
        Log.err("[dsh-planet] " + stage, t);
        if(headless) return;
        try{
            Core.app.post(() -> {
                try{
                    ui.showException("[dsh-planet] " + stage, t);
                }catch(Throwable ignored){
                }
            });
        }catch(Throwable ignored){
        }
    }

    public static Planet addPlanet(PlanetData data){
        try{
            return addPlanetUnsafe(data);
        }catch(Throwable t){
            reportCrash("创建星球失败", t);
            return null;
        }
    }

    private static Planet addPlanetUnsafe(PlanetData data){
        if(data == null) return null;
        if(data.id == null || data.id.isEmpty() || content.planet(data.id) != null || planetDataById.containsKey(data.id)){
            data.id = nextPlanetId();
        }
        if(data.config == null) data.config = new PlanetConfig();
        if(data.tech == null) data.tech = new TechConfig();

        Planet p = createPlanet(data);
        registerPlanetData(data);
        applyPlanetData(p, data);
        loadDataBindings(p, data);
        switchPlanet(p, true);
        savePlanets();
        return p;
    }

    public static void removePlanet(PlanetData data){
        if(data == null || planetsData.size <= 1) return;
        Planet p = content.planet(data.id);
        if(p == null) return;

        CustomTechTrees.removePlanet(p);
        PlanetTechTreeBuilder.remove(p);
        planetsData.remove(data);
        planetDataById.remove(data.id);
        allBindings.remove(data.id);
        allSectorSizes.remove(data.id);
        allSectorRules.remove(data.id);

        if(p.parent != null) p.parent.children.remove(p);
        if(p == planet){
            Planet next = null;
            for(PlanetData other : planetsData){
                next = content.planet(other.id);
                if(next != null) break;
            }
            if(next != null) switchPlanet(next, false);
        }

        for(Sector sector : p.sectors){
            if(sector.preset != null){
                SectorPreset preset = sector.preset;
                sector.preset = null;
                content.remove(preset);
            }
        }

        content.remove(p);
        savePlanets();
    }

    private static void loadDataBindings(Planet target, PlanetData data){
        ObjectMap<Integer, SectorBinding> map = new ObjectMap<>();
        IntIntMap sizes = new IntIntMap();
        allBindings.put(target.name, map);
        allSectorSizes.put(target.name, sizes);

        ObjectMap<Integer, SectorRule> rules = new ObjectMap<>();
        if(data.sectorRules != null){
            for(SectorRule rule : data.sectorRules){
                if(rule != null) rules.put(rule.cell, rule);
            }
        }
        allSectorRules.put(target.name, rules);

        if(data.sectors != null){
            for(SectorBinding binding : data.sectors){
                if(binding == null || binding.cell < 0 || binding.cell >= target.sectors.size) continue;
                Map m = mapFor(binding);
                if(m == null){
                    Log.warn("[dsh-planet] missing map for @ sector @: @", target.name, binding.cell, binding.mapFile);
                    continue;
                }
                bind(target, binding.cell, m, binding.name, map, sizes);
            }
        }

        applyPlanetTeamRules(target, data.config);
        target.updateBaseCoverage();
        target.startSector = Mathf.clamp(data.startSector, 0, target.sectors.size - 1);
    }

    public static void syncActiveData(){
        if(activeData == null || planet == null) return;
        activeData.config = planetConfig.copy();
        activeData.config.parent = planet.parent == null ? "sun" : planet.parent.name;
        activeData.config.orbitRadius = planet.orbitRadius;
        activeData.config.radius = planet.radius;
        activeData.startSector = planet.startSector;
        activeData.sectors = bindings.values().toSeq().toArray(SectorBinding.class);
        activeData.sectorRules = sectorRules.values().toSeq().toArray(SectorRule.class);
    }

    public static void savePlanets(){
        if(planetsFile == null || loading) return;

        try{
            syncActiveData();
            PlanetsSave save = new PlanetsSave();
            save.active = planet == null ? null : planet.name;
            save.planets = planetsData.toArray(PlanetData.class);
            planetsFile.parent().mkdirs();
            planetsFile.writeString(JsonIO.write(save));
        }catch(Throwable t){
            Log.err("[dsh-planet] failed to save planets", t);
        }
    }

    /* --------------------------------------------------------------------- */
    /* Planet appearance                                                     */
    /* --------------------------------------------------------------------- */

    private static Color parseColor(String hex, Color fallback){
        try{
            return Color.valueOf(hex == null ? "" : hex.replace("#", "").trim());
        }catch(Throwable t){
            return fallback;
        }
    }

    public static void loadPlanetConfig(){
        if(planetFile == null) return;

        try{
            if(planetFile.exists()){
                PlanetConfig loaded = JsonIO.read(PlanetConfig.class, planetFile.readString());
                if(loaded != null) planetConfig = loaded;
            }
            applyPlanetConfig();
        }catch(Throwable t){
            Log.err("[dsh-planet] failed to load planet config", t);
        }
    }

    public static void savePlanetConfig(){
        if(activeData != null){
            if(activeData.lockedName && (planetConfig.name == null || !planetConfig.name.endsWith("*"))){
                planetConfig.name = activeData.config.name;
            }
            activeData.config = planetConfig.copy();
        }
        if(planetFile != null){
            try{
                planetFile.parent().mkdirs();
                planetFile.writeString(JsonIO.write(planetConfig));
            }catch(Throwable t){
                Log.err("[dsh-planet] failed to save planet config", t);
            }
        }
        savePlanets();
    }

    public static void applyPlanetConfig(){
        if(activeData != null) activeData.config = planetConfig.copy();
        if(planet != null) applyPlanetData(planet, activeData == null ? new PlanetData(planet.name, planet.localizedName) : activeData);
    }

    /**
     * Vanilla-style two-shell cloud layer; no custom shader needed.
     *
     * The shells are lifted above the highest mountain so they can never be
     * depth-occluded by terrain, which used to look like clouds stuck to the surface.
     */
    private static @Nullable GenericMesh buildCloudMesh(Planet p, PlanetConfig cfg){
        float alpha = Mathf.clamp(cfg.cloudAlpha < 0f ? 0.55f : cfg.cloudAlpha, 0f, 1f);
        if(alpha <= 0.001f) return null;

        float layerAlpha = 0.75f * alpha;
        Color inner = parseColor(cfg.cloudInner, parseColor(cfg.cloud, Color.valueOf("eba768")));
        Color outer = parseColor(cfg.cloudOuter, parseColor(cfg.cloud, Color.valueOf("eea293")));

        float terrain = Mathf.clamp(cfg.mountainHeight, 0f, 1.5f) * 0.2f;
        float innerOffset = Math.max(0.12f, terrain + 0.06f);
        float outerOffset = innerOffset + 0.05f;

        //Use vanilla HexSkyMesh directly: its uiAlpha fade is the same code path
        //the outer cloud already used successfully, so the two layers and the
        //atmosphere now share the engine's standard fade.
        return new MultiMesh(
            new HexSkyMesh(p, 2, 0.6f, innerOffset, 6, inner.cpy().a(layerAlpha), 2, 0.75f, 0.55f, 0.60f),
            new HexSkyMesh(p, 3, 0.6f, outerOffset, 6, outer.cpy().a(layerAlpha), 2, 0.75f, 1.6f, 0.45f)
        );
    }

    /**
     * Rebuilds a planet's cloud shell from its config. Disposing the old mesh keeps
     * colour/size changes in sync with the editor preview.
     */
    public static void rebuildCloudMesh(Planet p, PlanetConfig cfg){
        if(headless || p == null) return;
        if(p.cloudMesh != null){
            p.cloudMesh.dispose();
            p.cloudMesh = null;
        }
        p.cloudMesh = buildCloudMesh(p, cfg);
    }

    /** Repaints the clouds for the editor's colour pickers without writing any file. */
    public static void previewClouds(PlanetConfig cfg){
        if(planet == null || cfg == null) return;

        float alpha = Mathf.clamp(cfg.cloudAlpha < 0f ? 0.55f : cfg.cloudAlpha, 0f, 1f);
        planet.landCloudColor.set(parseColor(cfg.cloudInner, parseColor(cfg.cloud, Color.valueOf("eba768")))).a(alpha);
        planet.atmosphereColor.set(parseColor(cfg.atmosphere, Color.valueOf("3d8fd1")));
        planet.cloudMeshLoader = () -> buildCloudMesh(planet, cfg);
        rebuildCloudMesh(planet, cfg);
    }

    private static String hexColor(Color color){
        int r = Mathf.clamp(Math.round(color.r * 255f), 0, 255);
        int g = Mathf.clamp(Math.round(color.g * 255f), 0, 255);
        int b = Mathf.clamp(Math.round(color.b * 255f), 0, 255);
        String hex = Integer.toHexString((r << 16) | (g << 8) | b);
        while(hex.length() < 6) hex = "0" + hex;
        return hex;
    }

    public static void saveBindings(){
        savePlanets();
    }

    /** Team of a planet's config (player/enemy), with vanilla fallbacks. */
    public static Team teamFor(Planet target, boolean enemy){
        PlanetData data = target == null ? null : planetDataById.get(target.name);
        PlanetConfig cfg = data != null ? data.config : planetConfig;
        return resolveTeam(cfg == null ? null : (enemy ? cfg.enemyTeam : cfg.team),
            enemy ? Team.crux : Team.sharded);
    }

    /** True when a map contains at least one core owned by the given team. */
    public static boolean mapHasTeam(Map map, Team team){
        return map != null && map.teams != null && team != null && map.teams.contains(team.id);
    }

    /** True when the bound map of a sector has a core of the given team. */
    public static boolean sectorHasCore(int cell, boolean enemy){
        if(planet == null) return false;
        SectorBinding binding = bindings.get(cell);
        Map map = mapFor(binding);
        return mapHasTeam(map, teamFor(planet, enemy));
    }

    private static SectorBinding bind(Planet target, int cell, Map map, String displayName,
                                      ObjectMap<Integer, SectorBinding> targetBindings, IntIntMap targetSizes){
        Sector sector = target.sectors.get(cell);

        if(sector.preset != null){
            SectorPreset old = sector.preset;
            sector.preset = null;
            content.remove(old);
        }

        String name = displayName == null || displayName.trim().isEmpty() ? "区块 " + cell : displayName.trim();
        String contentName = "dshplanet-" + target.name + "-sector-" + cell;

        SectorPreset preset = new SectorPreset(contentName, (LoadedMod)null);
        preset.generator = new TeamFileMapGenerator(map, preset);
        preset.initialize(target, cell, true);
        preset.localizedName = name;
        preset.description = "自定义星球区块";
        preset.requireUnlock = false;
        preset.alwaysUnlocked = true;
        preset.showHidden = true;
        //0 means 'enemy base' in vanilla; a user map is a normal playable sector.
        //Per-sector rules/difficulty live outside the map so they survive rebinding.
        SectorRule sectorRule = sectorRuleFor(target, cell);
        Team targetEnemy = teamFor(target, true);
        boolean mapAttack = sectorRule.mode == 2 && mapHasTeam(map, targetEnemy);
        if(sectorRule.mode == 2 && !mapAttack){
            //Imported/legacy data may claim attack mode without an enemy core.
            //Fall back to survival so the sector stays playable.
            sectorRule.mode = 0;
        }
        Rules mapRules = map.rules();
        int mapWinWave = mapRules != null && mapRules.winWave > 0
            ? mapRules.winWave : DEFAULT_SURVIVAL_WIN_WAVE;
        sectorRule.winWave = mapAttack ? 0 : mapWinWave;
        preset.captureWave = mapAttack ? 0
            : (sectorRule.winWave > 0 ? sectorRule.winWave : DEFAULT_SURVIVAL_WIN_WAVE);
        preset.difficulty = difficultyValue(sectorRule.difficulty);
        Cons<Rules> baseRules = preset.rules;
        preset.rules = r -> {
            if(baseRules != null) baseRules.get(r);
            applySectorRule(r, target, sectorRule);
        };
        preset.uiIcon = Fonts.getLargeIcon("terrain");
        preset.fullIcon = preset.uiIcon;

        sector.info.name = name;
        if(sectorRule.mode == 0 && sector.info.winWave == 1){
            //Old custom binding used captureWave=1, which completed on entry.
            resetSectorCaptureState(sector, sectorRule, true);
        }
        sector.saveInfo();

        SectorBinding binding = new SectorBinding(cell, name, map);
        targetBindings.put(cell, binding);
        int size = map.width;
        targetSizes.put(cell, size % 2 == 0 ? size : size + 1);

        if(targetBindings.size == 1){
            target.startSector = cell;
        }

        return binding;
    }

    private static void applyBinding(int cell, Map map, String displayName, boolean persist){
        SectorRule rule = sectorRuleFor(planet, cell);
        if(rule != null){
            boolean hasEnemyCore = mapHasTeam(map, teamFor(planet, true));
            //Imported maps default to survival/base when they have an enemy
            //core; maps without an enemy base stay uncaptured sandboxes.
            rule.mode = hasEnemyCore ? 0 : 1;
            if(activeData != null){
                activeData.sectorRules = sectorRules.values().toSeq().toArray(SectorRule.class);
            }
        }
        bind(planet, cell, map, displayName, bindings, sectorSizes);
        resetSectorCaptureState(planet.sectors.get(cell), rule, true);
        applyPlanetTeamRules(planet, planetConfig);
        planet.updateBaseCoverage();
        if(persist) saveBindings();
    }

    public static boolean bindCurrentMap(int cell, String displayName, PlanetMapDialog dialog){
        if(cell < 0 || cell >= planet.sectors.size) return false;

        if(!ui.editor.isShown()){
            ui.showInfoFade("请先打开地图编辑器。");
            return false;
        }

        if(editor.width() != editor.height()){
            ui.showInfoFade("区块地图必须是正方形（当前为 " + editor.width() + "x" + editor.height() + "）。");
            return false;
        }

        IntSet coreTeams = new IntSet();
        for(Tile tile : world.tiles){
            if(tile.block() instanceof CoreBlock) coreTeams.add(tile.team().id);
        }

        String name = displayName == null ? "" : displayName.trim();
        if(name.isEmpty()) name = "区块 " + cell;
        final String finalName = name;

        confirmBinding(checkBinding(coreTeams, cell), () -> {
            String mapName = finalName + " [" + cell + "]";
            if(maps.byName(mapName) != null){
                mapName += " " + (System.currentTimeMillis() % 100000);
            }

            editor.tags.put("name", mapName);

            Map saved = ui.editor.save();
            if(saved == null){
                ui.showInfoFade("地图保存失败。");
                return;
            }

            applyBinding(cell, saved, finalName, true);
            if(dialog != null) dialog.rebuild();
            ui.showInfoFade("区块 " + cell + " 已绑定地图");
        });
        return true;
    }

    public static void showMapPicker(int cell, String displayName, PlanetMapDialog dialog){
        BaseDialog picker = new BaseDialog("选择要绑定的地图");
        picker.setFillParent(true);
        picker.background(Styles.black8);
        picker.cont.background(Styles.black8);
        picker.cont.top().center();

        float uiW = Core.graphics.getWidth() / Scl.scl(1f);
        float uiH = Core.graphics.getHeight() / Scl.scl(1f);
        if(Core.scene != null){
            uiW = Math.min(uiW, Core.scene.getWidth());
            uiH = Math.min(uiH, Core.scene.getHeight());
        }
        float paneW = Math.max(300f, Math.min(620f, uiW - 40f));
        float paneH = Math.max(260f, Math.min(520f, uiH - 170f));

        picker.cont.pane(p -> {
            p.defaults().growX().height(46f).padBottom(2f);

            for(Map map : maps.all()){
                String label = map.name() + (map.custom ? "  [gray](自定义)" : "  [gray](内置)");
                p.button(label, () -> {
                    picker.hide();
                    bindExistingMap(cell, map, displayName, dialog);
                }).left().row();
            }
        }).size(paneW, paneH);

        picker.cont.row();
        picker.cont.button("取消", Icon.left, picker::hide).size(Math.min(210f, paneW - 20f), 50f).padTop(6f);
        picker.show();
    }

    public static class BindCheck{
        public boolean needsConfirm;
        public boolean hasPlayerCore;
        public boolean hasEnemyCore;
        public String message;
    }

    /** Checks a candidate map against the planet's teams and the sector rule. */
    public static BindCheck checkBinding(Map map, int cell){
        return checkBinding(map == null || map.teams == null ? new IntSet() : map.teams, cell);
    }

    public static BindCheck checkBinding(IntSet coreTeamIds, int cell){
        BindCheck check = new BindCheck();
        Team player = teamFor(planet, false);
        Team enemy = teamFor(planet, true);
        check.hasPlayerCore = coreTeamIds != null && coreTeamIds.contains(player.id);
        check.hasEnemyCore = coreTeamIds != null && coreTeamIds.contains(enemy.id);

        Seq<String> coreTeams = new Seq<>();
        if(coreTeamIds != null){
            for(Team team : Team.all){
                if(coreTeamIds.contains(team.id)) coreTeams.add(team.localized());
            }
        }
        String teamText = coreTeams.isEmpty() ? "无" : coreTeams.toString(", ");
        SectorRule rule = sectorRuleFor(planet, cell);

        if(!check.hasPlayerCore){
            check.needsConfirm = true;
            if(coreTeams.isEmpty()){
                check.message = "该地图中没有任何核心。\n\n星球队伍：我方 " + player.localized()
                    + " / 敌方 " + enemy.localized()
                    + "\n绑定后进入区块将没有可用核心。\n\n是否仍然绑定？";
            }else{
                check.message = "该地图中没有我方队伍（" + player.localized() + "）的核心。\n\n地图内核心队伍：" + teamText
                    + "\n星球队伍：我方 " + player.localized() + " / 敌方 " + enemy.localized()
                    + "\n\n是否仍然绑定？";
            }
        }else if(!check.hasEnemyCore && rule.mode == 2){
            check.needsConfirm = true;
            check.message = "该地图没有敌方队伍（" + enemy.localized() + "）的核心，进攻模式不可用，将被回退为生存。\n\n地图内核心队伍："
                + teamText + "\n星球队伍：我方 " + player.localized() + " / 敌方 " + enemy.localized()
                + "\n\n是否仍然绑定？";
        }
        return check;
    }

    /** Shows the binding check dialog, or binds directly when nothing is wrong. */
    private static void confirmBinding(BindCheck check, Runnable onConfirm){
        if(!check.needsConfirm){
            onConfirm.run();
            return;
        }

        BaseDialog dialog = new BaseDialog("绑定区块检查");
        dialog.setFillParent(true);
        dialog.background(Styles.black8);
        dialog.cont.background(Styles.black8);
        Label label = new Label(check.message);
        label.setWrap(true);
        label.setAlignment(Align.center);
        float width = Core.scene == null ? 520f : Math.min(560f, Math.max(280f, Core.scene.getWidth() - 60f));
        dialog.cont.add(label).width(width).pad(16f).row();

        Table buttons = new Table();
        buttons.button("取消", Icon.left, dialog::hide).size(150f, 46f).padRight(8f);
        buttons.button("仍然绑定", Icon.ok, () -> {
            dialog.hide();
            onConfirm.run();
        }).size(170f, 46f);
        dialog.cont.add(buttons).padTop(8f).row();
        dialog.show();
    }

    public static boolean bindExistingMap(int cell, Map map, String displayName, PlanetMapDialog dialog){
        if(cell < 0 || cell >= planet.sectors.size || map == null) return false;

        String name = displayName == null ? "" : displayName.trim();
        final String finalName = name.isEmpty() || name.equals("区块 " + cell) ? map.name() : name;
        confirmBinding(checkBinding(map, cell), () -> {
            applyBinding(cell, map, finalName, true);
            if(dialog != null) dialog.rebuild();
            ui.showInfoFade("区块 " + cell + " 已绑定地图");
        });
        return true;
    }

    public static void openSectorMap(int cell){
        SectorBinding binding = bindings.get(cell);
        Map map = mapFor(binding);
        if(map == null){
            ui.showInfoFade("这个区块还没有绑定地图。");
            return;
        }

        ui.maps.hide();
        ui.editor.beginEditMap(map.file);
    }

    public static void unbindSector(int cell, PlanetMapDialog dialog){
        if(bindings.get(cell) == null) return;

        //No modal confirmation here: dialogs opened on top of this custom planet dialog can
        //capture input incorrectly. The save file itself is never deleted, only the binding.
        doUnbind(cell);
        if(dialog != null) dialog.rebuild();
        ui.showInfoFade("已解除区块 " + cell + " 的绑定");
    }

    private static void doUnbind(int cell){
        Sector sector = planet.sectors.get(cell);
        if(sector.preset != null){
            SectorPreset preset = sector.preset;
            sector.preset = null;
            content.remove(preset);
        }

        sector.info.name = null;
        sector.saveInfo();
        bindings.remove(cell);
        sectorSizes.remove(cell);

        if(planet.startSector == cell){
            planet.startSector = bindings.isEmpty() ? 0 : bindings.keys().toSeq().first();
        }

        saveBindings();
    }

    public static void setStartSector(int cell){
        if(!bindings.containsKey(cell)) return;
        planet.startSector = cell;
        saveBindings();
    }

    private static void replaceLandingCore(Planet target){
        if(target == null || target.defaultCore == null || net.client()) return;

        Block desired = target.defaultCore;
        Team team = state.rules.defaultTeam;
        if(team == null) return;

        //Only the core created for this landing may change. Other cores already
        //owned by the team must keep their original block.
        CoreBlock.CoreBuild landing = team.core();
        if(landing == null && player != null && player.unit() != null){
            float px = player.unit().x, py = player.unit().y;
            float best = Float.MAX_VALUE;
            for(CoreBlock.CoreBuild core : team.cores()){
                float dst = core.dst2(px, py);
                if(dst < best){
                    best = dst;
                    landing = core;
                }
            }
        }
        if(landing == null || landing.block == desired) return;

        Tile tile = landing.tile;
        var carried = landing.items.copy();
        tile.setBlock(desired, team);
        if(tile.build instanceof CoreBlock.CoreBuild core){
            core.items.set(carried);
        }
    }

    /* --------------------------------------------------------------------- */
    /* Content filtering                                                     */
    /* --------------------------------------------------------------------- */

    private static void snapshotContentPlanets(){
        originalPlanets.clear();
        originalAlwaysUnlocked.clear();
        originalItemPlanets.clear();
        originalLiquidPlanets.clear();
        for(Block block : content.blocks()){
            originalPlanets.put(block, new ObjectSet<>(block.shownPlanets));
            originalAlwaysUnlocked.put(block, block.alwaysUnlocked);
        }
        for(UnitType unit : content.units()){
            originalPlanets.put(unit, new ObjectSet<>(unit.shownPlanets));
            originalAlwaysUnlocked.put(unit, unit.alwaysUnlocked);
        }
        //Items are not part of the per-planet block/unit tech tree. Keep their
        //original unlock state so item sources and sorters always have resources.
        for(Item item : content.items()){
            originalAlwaysUnlocked.put(item, item.alwaysUnlocked);
            originalItemPlanets.put(item, new ObjectSet<>(item.shownPlanets));
        }
        for(Liquid liquid : content.liquids()){
            originalAlwaysUnlocked.put(liquid, liquid.alwaysUnlocked);
            originalLiquidPlanets.put(liquid, new ObjectSet<>(liquid.shownPlanets));
        }
    }

    public static void restoreContentPlanets(){
        for(var entry : originalPlanets.entries()){
            entry.key.shownPlanets.clear();
            entry.key.shownPlanets.addAll(entry.value);
        }
        for(var entry : originalAlwaysUnlocked.entries()){
            entry.key.alwaysUnlocked = entry.value;
        }
        for(var entry : originalItemPlanets.entries()){
            entry.key.shownPlanets.clear();
            entry.key.shownPlanets.addAll(entry.value);
        }
        for(var entry : originalLiquidPlanets.entries()){
            entry.key.shownPlanets.clear();
            entry.key.shownPlanets.addAll(entry.value);
        }
    }

    public static void applyTechFilter(Planet target, TechConfig tech){
        if(target == null || originalPlanets.isEmpty()) return;

        boolean all = tech == null || tech.all;
        ObjectSet<String> selected = new ObjectSet<>();
        if(!all && tech != null && tech.selected != null){
            selected.addAll(tech.selected);
        }

        Planet hiddenMarker = Planets.erekir == target ? Planets.serpulo : Planets.erekir;

        for(var entry : originalPlanets.entries()){
            UnlockableContent u = entry.key;
            boolean visible = all || selected.contains(u.name);

            u.shownPlanets.clear();
            u.shownPlanets.add(visible ? target : hiddenMarker);
        }

        //Sorter/item-source selection filters by unlockedNow() and isOnPlanet().
        //Custom planets have no vanilla item tech nodes, so unlock all items while
        //that planet is active; restoreContentPlanets() puts the originals back.
        for(Item item : content.items()){
            item.alwaysUnlocked = true;
            //Some mods attach items to their own planets. Clear that restriction
            //while a custom planet is active so the sorter/source list is complete.
            item.shownPlanets.clear();
        }
        //LiquidSource uses the same ItemSelection filter as ItemSource. Custom
        //planets have no vanilla liquid tech nodes either, so liquids must be
        //unlocked and detached from their home planet while this planet is active.
        for(Liquid liquid : content.liquids()){
            liquid.alwaysUnlocked = true;
            liquid.shownPlanets.clear();
        }

        int visibleBlocks = 0;
        for(Block block : content.blocks()){
            if(block.isOnPlanet(target)) visibleBlocks++;
        }
        Log.info("[dsh-planet] tech filter on @: @/@ blocks visible", target.name, visibleBlocks, content.blocks().size);
    }

    /* --------------------------------------------------------------------- */
    /* Tech                                                                  */
    /* --------------------------------------------------------------------- */

    private void unlockEverythingOnce(){
        //Technology is intentionally NOT force-unlocked. The per-planet tech tree
        //controls what can be researched/built; the player unlocks it normally.
        //(Older versions quiet-unlocked everything, so the tech dialog offers a reset.)
    }
}
