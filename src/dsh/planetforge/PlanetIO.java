package dsh.planetforge;

import arc.*;
import arc.files.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import mindustry.Vars;
import mindustry.core.Version;
import mindustry.ctype.*;
import mindustry.game.Team;
import mindustry.io.JsonIO;
import mindustry.io.MapIO;
import mindustry.maps.Map;
import mindustry.type.*;
import mindustry.world.Block;

import arc.util.serialization.Base64Coder;

import static dsh.planetforge.PlanetForgeMod.*;

/**
 * Portable export / import for one custom planet.
 *
 * The exported file is a single JSON document that contains the planet config
 * (including the painted surface), its tech selection, every sector binding and
 * the bound map files themselves.  Importing re-creates the planet under a new
 * internal id, copies the maps into saves/maps and filters the tech selection
 * against the content that is actually installed, so a file exported on a
 * modded setup still works on a vanilla-first setup.
 */
public class PlanetIO{
    public static final String FORMAT = "dsh-planet";
    public static final int FORMAT_VERSION = 1;

    /** Maximum decoded size of one embedded map (64 MB). */
    private static final int MAX_MAP_BYTES = 64 << 20;
    /** Maximum surface string length, to avoid loading absurd configs. */
    private static final int MAX_SURFACE_CHARS = 8 << 20;

    public static class PlanetExport{
        public String format = FORMAT;
        public int formatVersion = FORMAT_VERSION;
        public String modVersion = "1.34.0";
        public int gameVersion = Version.build;
        public long exportedAt;
        public PlanetData planet;
        public ExportMap[] maps = new ExportMap[0];
        /** Custom turrets referenced by this planet's tech tree, embedded at the same level as tech data. */
        public @Nullable TurretTechIO.Pack turretTech;
    }

    public static class ExportMap{
        public int cell;
        public String name;
        public int size;
        /** Base64 of the .msav file bytes. */
        public String data;
    }

    public static class ImportResult{
        public boolean ok;
        public String error;
        public Planet planet;
        public PlanetData data;
        public int skippedSectors;
        public int missingTech;
        public final Seq<String> warnings = new Seq<>();
        public final Seq<Fi> writtenMaps = new Seq<>();

        ImportResult fail(String message){
            this.ok = false;
            this.error = message;
            return this;
        }
    }

    /* ------------------------------------------------------------------ */
    /* Export                                                             */
    /* ------------------------------------------------------------------ */

    /** Builds the portable JSON for one planet. Never touches any file itself. */
    public static @Nullable String exportJson(PlanetData data){
        if(data == null) return null;
        PlanetExport out = new PlanetExport();
        out.exportedAt = System.currentTimeMillis();
        out.planet = copyData(data);
        try{
            out.turretTech = TurretTechIO.collectForPlanet(Vars.content.planet(data.id), data);
        }catch(Throwable ignored){
        }

        Seq<ExportMap> maps = new Seq<>();
        if(data.sectors != null){
            for(SectorBinding binding : data.sectors){
                if(binding == null) continue;
                Fi file = mapFile(binding);
                if(file == null || !file.exists()) continue;
                try{
                    byte[] bytes = file.readBytes();
                    if(bytes == null || bytes.length == 0 || bytes.length > MAX_MAP_BYTES) continue;
                    ExportMap map = new ExportMap();
                    map.cell = binding.cell;
                    map.name = binding.mapFile;
                    map.size = binding.size;
                    map.data = new String(Base64Coder.encode(bytes));
                    maps.add(map);
                }catch(Throwable t){
                    Log.err("[dsh-planet] export: cannot read map for sector @", binding.cell, t);
                }
            }
        }
        out.maps = maps.toArray(ExportMap.class);
        try{
            return JsonIO.write(out);
        }catch(Throwable t){
            Log.err("[dsh-planet] export failed", t);
            return null;
        }
    }

    private static PlanetData copyData(PlanetData data){
        PlanetData copy = new PlanetData();
        copy.id = data.id;
        copy.config = data.config == null ? new PlanetConfig() : data.config.copy();
        copy.tech = data.tech == null ? new TechConfig() : data.tech.copy();
        copy.sectorSize = data.sectorSize;
        copy.lockedName = data.lockedName;
        copy.startSector = data.startSector;

        copy.sectorRules = new SectorRule[data.sectorRules == null ? 0 : data.sectorRules.length];
        for(int i = 0; i < copy.sectorRules.length; i++){
            copy.sectorRules[i] = data.sectorRules[i] == null ? null : data.sectorRules[i].copy();
        }

        Seq<SectorBinding> bindings = new Seq<>();
        if(data.sectors != null){
            for(SectorBinding b : data.sectors){
                if(b == null) continue;
                SectorBinding c = new SectorBinding();
                c.cell = b.cell;
                c.name = b.name;
                c.mapFile = b.mapFile;
                c.mapPath = null;   //never leak the local absolute path
                c.size = b.size;
                c.modified = 0;
                bindings.add(c);
            }
        }
        copy.sectors = bindings.toArray(SectorBinding.class);
        return copy;
    }

    public static @Nullable Fi mapFile(SectorBinding binding){
        if(binding == null) return null;
        if(binding.mapPath != null){
            Fi local = new Fi(binding.mapPath);
            if(local.exists() && local.name().endsWith(".msav")) return local;
        }
        try{
            Map map = PlanetForgeMod.mapFor(binding);
            if(map != null && map.file != null && map.file.exists()) return map.file;
        }catch(Throwable ignored){
        }
        return null;
    }

    /* ------------------------------------------------------------------ */
    /* Import                                                             */
    /* ------------------------------------------------------------------ */

    public static ImportResult importJson(String text){
        ImportResult result = new ImportResult();

        PlanetExport in;
        try{
            in = JsonIO.read(PlanetExport.class, text);
        }catch(Throwable t){
            Log.err("[dsh-planet] import: parse failed", t);
            return result.fail("文件不是有效的星球导出文件。");
        }
        if(in == null || in.planet == null) return result.fail("文件里没有星球数据。");
        if(!FORMAT.equals(in.format)) return result.fail("文件格式不匹配：" + in.format);
        if(in.formatVersion > FORMAT_VERSION){
            result.warnings.add("文件来自更新的模组版本，部分内容可能被忽略。");
        }

        PlanetData data = in.planet;
        if(data.config == null) data.config = new PlanetConfig();
        if(data.tech == null) data.tech = new TechConfig();
        if(data.sectors == null) data.sectors = new SectorBinding[0];

        //A fresh internal id / name so importing never overwrites an existing planet.
        data.id = PlanetForgeMod.nextPlanetId();
        data.lockedName = false;
        data.sectorSize = Mathf.clamp(data.sectorSize <= 0 ? 3 : data.sectorSize, 2, 4);
        String baseName = data.config.name == null ? "" : data.config.name.trim();
        //Copied planets use a trailing "*" and cannot be renamed; an imported copy
        //should be editable again.
        while(baseName.endsWith("*")) baseName = baseName.substring(0, baseName.length() - 1).trim();
        if(baseName.isEmpty()) baseName = "导入星球";
        data.config.name = uniqueName(baseName);

        clampConfig(data.config);

        ObjectMap<String, String> turretRemap = new ObjectMap<>();
        if(in.turretTech != null){
            try{
                turretRemap = TurretTechIO.importTurrets(in.turretTech);
                String remapMessage = TurretTechIO.remapTechSelection(data.tech, turretRemap);
                if(!remapMessage.isEmpty()) result.warnings.add(remapMessage);
            }catch(Throwable t){
                Log.err("[dsh-planet] import: turret tech failed", t);
                result.warnings.add("炮塔科技导入不完整：" + Strings.getFinalMessage(t));
            }
        }

        if(data.sectorRules != null){
            for(SectorRule rule : data.sectorRules){
                if(rule == null) continue;
                rule.cell = Mathf.clamp(rule.cell, 0, 100000);
                rule.mode = Mathf.clamp(rule.mode, 0, 2);
                rule.difficulty = Mathf.clamp(rule.difficulty, 0, 6);
            }
        }else{
            data.sectorRules = new SectorRule[0];
        }

        //Vanilla-first compatibility: drop tech entries whose mod/content is missing.
        result.missingTech = filterTech(data.tech);
        if(result.missingTech > 0){
            result.warnings.add("已忽略 " + result.missingTech + " 项当前未安装内容的科技。");
        }
        if(!data.tech.all && data.tech.selected.length == 0 && result.missingTech > 0){
            //Everything the file selected is gone; fall back to the vanilla tree
            //instead of leaving an empty tech tree behind.
            data.tech.serpulo = true;
            data.tech.erekir = false;
            data.tech.all = false;
            result.warnings.add("科技内容全部不可用，已回退为原版科技树。");
        }

        ObjectMap<Integer, ExportMap> mapByCell = new ObjectMap<>();
        for(ExportMap map : in.maps){
            if(map != null && map.data != null && !map.data.isEmpty()) mapByCell.put(map.cell, map);
        }

        Seq<SectorBinding> kept = new Seq<>();
        for(SectorBinding binding : data.sectors){
            if(binding == null) continue;
            ExportMap map = mapByCell.get(binding.cell);
            if(map == null){
                result.skippedSectors++;
                continue;
            }
            try{
                byte[] bytes = Base64Coder.decode(map.data);
                if(bytes.length == 0 || bytes.length > MAX_MAP_BYTES) throw new IllegalArgumentException("map too large");
                Fi file = writeMap(data.id, binding.cell, map.name, bytes);
                Map loaded = MapIO.createMap(file, true);
                if(loaded == null || loaded.width <= 0) throw new IllegalArgumentException("invalid map");
                binding.mapFile = file.name();
                binding.mapPath = file.absolutePath();
                binding.size = loaded.width;
                //Force the first bind to reload the freshly written map.
                binding.modified = 0;
                kept.add(binding);
                result.writtenMaps.add(file);
            }catch(Throwable t){
                Log.err("[dsh-planet] import: cannot restore sector @", binding.cell, t);
                result.skippedSectors++;
            }
        }
        data.sectors = kept.toArray(SectorBinding.class);
        if(result.skippedSectors > 0){
            result.warnings.add(result.skippedSectors + " 个区块没有可用地图，已保留为未绑定。");
        }

        Planet planet;
        try{
            planet = PlanetForgeMod.addPlanet(data);
        }catch(Throwable t){
            Log.err("[dsh-planet] import: create planet failed", t);
            for(Fi f : result.writtenMaps) f.delete();
            return result.fail("创建星球失败：" + Strings.getFinalMessage(t));
        }
        if(planet == null){
            for(Fi f : result.writtenMaps) f.delete();
            return result.fail("创建星球失败。");
        }

        result.ok = true;
        result.planet = planet;
        result.data = data;
        if(in.turretTech != null){
            try{
                TurretTechIO.applyTechToPlanet(in.turretTech, planet, turretRemap);
            }catch(Throwable t){
                Log.err("[dsh-planet] import: applying turret tech failed", t);
                result.warnings.add("炮塔科技树合并失败：" + Strings.getFinalMessage(t));
            }
        }
        return result;
    }

    private static Fi writeMap(String planetId, int cell, String originalName, byte[] bytes){
        String safe = originalName == null ? "sector" : originalName.replaceAll("[^A-Za-z0-9._ -]", "_");
        if(safe.isEmpty()) safe = "sector";
        if(!safe.toLowerCase().endsWith(".msav")) safe += ".msav";
        if(safe.length() > 60) safe = safe.substring(safe.length() - 60);

        Fi dir = Vars.customMapDirectory;
        dir.mkdirs();
        Fi file = dir.child("dsh-" + planetId + "-" + cell + "-" + safe);
        int index = 2;
        while(file.exists()){
            file = dir.child("dsh-" + planetId + "-" + cell + "-" + index + "-" + safe);
            index++;
        }
        file.writeBytes(bytes);
        return file;
    }

    /* ------------------------------------------------------------------ */
    /* Compatibility                                                      */
    /* ------------------------------------------------------------------ */

    private static void clampConfig(PlanetConfig cfg){
        cfg.radius = Mathf.clamp(cfg.radius <= 0f ? 1f : cfg.radius, 0.25f, 2.5f);
        if(cfg.orbitRadius < -1f) cfg.orbitRadius = -1f;
        cfg.mountainHeight = Mathf.clamp(cfg.mountainHeight, 0f, 1.5f);
        cfg.mountainScale = Mathf.clamp(cfg.mountainScale < 0.2f ? 1.5f : cfg.mountainScale, 0.2f, 8f);
        cfg.atmosphereInner = Mathf.clamp(cfg.atmosphereInner, 0f, 1f);
        cfg.atmosphereOuter = Mathf.clamp(cfg.atmosphereOuter < 0.02f ? 0.3f : cfg.atmosphereOuter, 0.02f, 1.5f);
        cfg.ringInner = Mathf.clamp(cfg.ringInner, 1.01f, 4f);
        cfg.ringOuter = Mathf.clamp(cfg.ringOuter, 1.02f, 5f);
        if(cfg.ringOuter <= cfg.ringInner) cfg.ringOuter = cfg.ringInner + 0.25f;
        cfg.ringAlpha = Mathf.clamp(cfg.ringAlpha, 0f, 1f);
        cfg.cloudAlpha = Mathf.clamp(cfg.cloudAlpha, -1f, 1f);
        cfg.brushEdge = Mathf.clamp(cfg.brushEdge, 0f, 1f);
        cfg.surfaceW = Mathf.clamp(cfg.surfaceW <= 0 ? 256 : cfg.surfaceW, 32, 1024);
        cfg.surfaceH = Mathf.clamp(cfg.surfaceH <= 0 ? 128 : cfg.surfaceH, 16, 512);
        if(cfg.surface != null && cfg.surface.length() > MAX_SURFACE_CHARS) cfg.surface = "";

        //Unknown cores / teams fall back to vanilla ones.
        cfg.core = PlanetForgeMod.resolveCore(cfg.core).name;
        cfg.team = PlanetForgeMod.resolveTeam(cfg.team, Team.sharded).name;
        cfg.enemyTeam = PlanetForgeMod.resolveTeam(cfg.enemyTeam, Team.crux).name;
    }

    private static int filterTech(TechConfig tech){
        if(tech.selected == null) tech.selected = new String[0];

        ObjectSet<String> available = new ObjectSet<>();
        for(Block block : Vars.content.blocks()) available.add(block.name);
        for(UnitType unit : Vars.content.units()) available.add(unit.name);

        Seq<String> kept = new Seq<>();
        int missing = 0;
        for(String name : tech.selected){
            if(name != null && available.contains(name)) kept.add(name);
            else missing++;
        }
        tech.selected = kept.toArray(String.class);
        return missing;
    }

    private static String uniqueName(String base){
        ObjectSet<String> used = new ObjectSet<>();
        for(PlanetData data : PlanetForgeMod.planetsData){
            if(data != null && data.config != null && data.config.name != null){
                used.add(data.config.name.trim());
            }
        }
        if(!used.contains(base)) return base;

        int index = 2;
        while(used.contains(base + " (" + index + ")")) index++;
        return base + " (" + index + ")";
    }

    /** File-system friendly base name for the export chooser. */
    public static String exportFileName(PlanetData data){
        String name = data == null || data.config == null || data.config.name == null
            ? "planet" : data.config.name;
        name = name.replaceAll("[\\\\/:*?\"<>|\\s]+", "_");
        if(name.isEmpty()) name = "planet";
        return name + "-dshplanet";
    }
}
