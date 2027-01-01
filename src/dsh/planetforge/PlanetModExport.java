package dsh.planetforge;

import arc.files.*;
import arc.graphics.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import mindustry.Vars;
import mindustry.game.Team;
import mindustry.type.Planet;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static mindustry.Vars.*;
import static dsh.planetforge.PlanetForgeMod.*;

/**
 * Exports one planet as an edit-friendly JSON framework folder for authors:
 *
 *   planet.json
 *   sectors/sector-&lt;cell&gt;.json
 *   tech/tech-tree.json
 *   turrets/&lt;id&gt;.json
 *   maps/&lt;slug&gt;-s&lt;cell&gt;.msav
 *   textures/surface.png
 *
 * It deliberately contains only JSON / textures / maps and no mod.hjson or ZIP
 * packaging; authors compile it with their own pipeline. PlanetIO's
 * single-file export still keeps the DSH-only features.
 */
public class PlanetModExport{
    public static class Result{
        public boolean ok;
        public String error;
        public Fi folder;
        public final Seq<String> warnings = new Seq<>();
    }

    public static Result export(PlanetData data){
        Fi saves = Vars.customMapDirectory != null ? Vars.customMapDirectory.parent()
            : (Vars.saveDirectory != null ? Vars.saveDirectory.parent() : Vars.dataDirectory.child("saves"));
        return exportTo(data, saves.child("exports"));
    }

    /** Exports the MOD folder inside the given parent directory. */
    public static Result exportTo(PlanetData data, Fi parent){
        Result result = new Result();
        if(data == null || data.config == null){
            result.error = "没有可导出的星球。";
            return result;
        }

        Fi dir = null;
        try{
            if(parent == null) throw new IllegalArgumentException("没有选择导出文件夹。");
            parent.mkdirs();

            String slug = slug(data);
            String base = slug + "-json";
            dir = parent.child(base);
            int index = 2;
            while(dir.exists()){
                dir = parent.child(base + "-" + index);
                index++;
            }
            dir.mkdirs();
            Fi sectorsDir = dir.child("sectors");
            Fi mapsDir = dir.child("maps");
            Fi texturesDir = dir.child("textures");
            sectorsDir.mkdirs();
            mapsDir.mkdirs();
            texturesDir.mkdirs();

            write(dir.child("planet.json"), buildPlanetJson(data));

            //Export custom turrets used by this planet's tech tree next to
            //the tech data, so a JSON framework import never loses them.
            try{
                TurretTechIO.Pack pack = TurretTechIO.collectForPlanet(Vars.content.planet(data.id), data);
                if(pack != null && (pack.turrets != null && pack.turrets.length > 0 || pack.techTree != null)){
                    TurretTechIO.writePack(dir.child("tech"), dir.child("turrets"), pack);
                }
            }catch(Throwable t){
                result.warnings.add("炮塔科技导出失败：" + Strings.getFinalMessage(t));
            }

            int sectorCount = 0;
            if(data.sectors != null){
                for(SectorBinding binding : data.sectors){
                    if(binding == null) continue;
                    Fi mapFile = PlanetIO.mapFile(binding);
                    if(mapFile == null || !mapFile.exists()){
                        result.warnings.add("区块 #" + binding.cell + " 的地图文件缺失，已跳过。");
                        continue;
                    }

                    String mapBase = slug + "-s" + binding.cell;
                    Fi target = mapsDir.child(mapBase + ".msav");
                    if(target.exists()) target.delete();
                    target.writeBytes(mapFile.readBytes());

                    SectorRule rule = ruleFor(data, binding.cell);
                    write(sectorsDir.child(mapBase + ".json"),
                        buildSectorJson(data, binding, rule, mapBase));
                    sectorCount++;
                }
            }

            if(!writeSurface(data.config, texturesDir.child("surface.png"))){
                result.warnings.add("星球没有绘制地表，未写入 textures/surface.png。");
            }

            write(dir.child("README.md"), buildReadme(data, slug, sectorCount));
            result.ok = true;
            result.folder = dir;
            Log.info("[dsh-planet] exported JSON mod folder: @", dir.absolutePath());
            return result;
        }catch(Throwable t){
            Log.err("[dsh-planet] JSON mod folder export failed", t);
            if(dir != null){
                try{
                    dir.deleteDirectory();
                }catch(Throwable ignored){
                }
            }
            result.error = Strings.getFinalMessage(t);
            return result;
        }
    }

    public static String exportBaseName(PlanetData data){
        return slug(data) + "-json";
    }

    /* ------------------------------------------------------------------ */
    /* Planet JSON                                                        */
    /* ------------------------------------------------------------------ */

    private static String buildPlanetJson(PlanetData data){
        PlanetConfig cfg = data.config;
        float radius = Mathf.clamp(cfg.radius <= 0f ? 1f : cfg.radius, 0.25f, 2.5f);
        String color1 = color6(cfg.terrain1, "275a86");
        String color2 = color6(cfg.terrain2, "79c8b7");
        String cloud = color6(cfg.cloud, "a6dcff");
        String innerCloud = color6(cfg.cloudInner, color6(cfg.cloud, "eba768"));
        String outerCloud = color6(cfg.cloudOuter, color6(cfg.cloud, "eea293"));
        float alpha = Mathf.clamp(cfg.cloudAlpha < 0f ? 0.55f : cfg.cloudAlpha, 0f, 1f);
        float layerAlpha = 0.75f * alpha;
        float terrain = Mathf.clamp(cfg.mountainHeight, 0f, 1.5f) * 0.2f;
        float innerOffset = Math.max(0.12f, terrain + 0.06f);
        float outerOffset = innerOffset + 0.05f;
        Team team = resolveTeam(cfg.team, Team.sharded);
        Team enemy = resolveTeam(cfg.enemyTeam, Team.crux);
        int seed = Math.abs((data.id == null ? "planet" : data.id).hashCode()) % 10000 + 1;

        StringBuilder sb = new StringBuilder();
        sb.append("// 星球 JSON 框架（作者编辑版）\n");
        sb.append("// 参照其他作者的星球 JSON 模板：关键字段带中文注释，可直接编辑后按作者流程编译。\n");
        sb.append("// 本文件是 DSH 导出的编辑框架；不再自动生成 mod.hjson 或压缩为 MOD。\n");
        sb.append("{\n");

        sb.append("  // ===== 基本信息配置 =====\n");
        field(sb, "localizedName", q(planetName(data)), "星球的本地化名称");
        field(sb, "alwaysUnlocked", "true", "是否始终解锁");
        field(sb, "defaultCore", q(resolveCore(cfg.core).name), "默认核心类型");
        field(sb, "parent", q(parentName(data)), "父级系统");
        field(sb, "solarSystem", "\"sun\"", "所属父级系统");
        field(sb, "launchCandidates", "[]", "可发射候选列表（空表示无）");

        String mesh = "    {\n"
            + "      \"type\": \"NoiseMesh\",\n"
            + "      \"divisions\": 6,\n"
            + "      \"seed\": " + seed + ",\n"
            + "      \"radius\": " + n(radius) + ",\n"
            + "      \"color1\": " + q(color1) + ",\n"
            + "      \"color2\": " + q(color2) + ",\n"
            + "      \"octaves\": 3,\n"
            + "      \"persistence\": 0.5,\n"
            + "      \"scale\": 1.0,\n"
            + "      \"mag\": 0.5,\n"
            + "      \"colorOct\": 1,\n"
            + "      \"colorPersistence\": 0.5,\n"
            + "      \"colorScale\": 1.0,\n"
            + "      \"colorThreshold\": 0.5\n"
            + "    }";
        sb.append("  // ===== 星球表面网格配置（用于生成地形和特征） =====\n");
        sb.append("  \"mesh\": [\n").append(mesh).append("\n  ],\n");

        if(alpha > 0.001f){
            String inner = "    {\n"
                + "      \"type\": \"HexSkyMesh\",\n"
                + "      \"seed\": 2,\n"
                + "      \"speed\": 0.6,\n"
                + "      \"radius\": " + n(innerOffset) + ",\n"
                + "      \"divisions\": 6,\n"
                + "      \"color\": " + q(colorWithAlpha(innerCloud, layerAlpha)) + ",\n"
                + "      \"octaves\": 2,\n"
                + "      \"persistence\": 0.75,\n"
                + "      \"scale\": 0.55,\n"
                + "      \"thresh\": 0.60\n"
                + "    }";
            String outer = "    {\n"
                + "      \"type\": \"HexSkyMesh\",\n"
                + "      \"seed\": 3,\n"
                + "      \"speed\": 0.6,\n"
                + "      \"radius\": " + n(outerOffset) + ",\n"
                + "      \"divisions\": 6,\n"
                + "      \"color\": " + q(colorWithAlpha(outerCloud, layerAlpha)) + ",\n"
                + "      \"octaves\": 2,\n"
                + "      \"persistence\": 0.75,\n"
                + "      \"scale\": 1.6,\n"
                + "      \"thresh\": 0.45\n"
                + "    }";
            sb.append("  // ===== 云层 =====\n");
            sb.append("  \"cloudMesh\": [\n").append(inner).append(",\n").append(outer).append("\n  ],\n");
        }else{
            sb.append("  // ===== 云层 =====\n");
            sb.append("  \"cloudMesh\": [],\n");
        }

        sb.append("  // ===== 地图生成器配置（普通星球可参考；DSH 迁移生成器会按需使用/忽略） =====\n");
        sb.append("  \"generator\": {\n")
            .append("    \"octaves\": 4, // 噪声八度数\n")
            .append("    \"persistence\": 0.9, // 噪声持续性\n")
            .append("    \"scale\": 69, // 缩放比例\n")
            .append("    \"mag\": 0.721, // 幅度\n")
            .append("    \"thresh\": 1.18, // 阈值\n")
            .append("    \"min\": 100, // 最小值\n")
            .append("    \"max\": 100, // 最大值\n")
            .append("    \"radMin\": 222, // 最小半径\n")
            .append("    \"radMax\": 666, // 最大半径\n")
            .append("    \"iceChance\": 0.5, // 冰概率\n")
            .append("    \"carbonChance\": 0.3, // 碳概率\n")
            .append("    \"berylChance\": 0, // 绿柱石概率\n")
            .append("    \"ferricChance\": 0.2 // 铁概率\n")
            .append("  },\n");

        sb.append("  // ===== 星球轨道和显示配置 =====\n");
        field(sb, "orbitRadius", n(cfg.orbitRadius > 0f ? Mathf.clamp(cfg.orbitRadius, 0f, 1000f) : 75f), "轨道半径");
        field(sb, "sectorSize", String.valueOf(Mathf.clamp(data.sectorSize <= 0 ? 3 : data.sectorSize, 2, 4)), "区块大小");
        field(sb, "allowLaunchSchematics", "true", "是否允许发射蓝图");
        field(sb, "allowLaunchToNumbered", "false", "是否允许发射到编号位置");
        field(sb, "allowLaunchLoadout", "true", "是否允许发射装载");
        field(sb, "allowSectorInvasion", "true", "是否允许区块入侵");
        field(sb, "startSector", String.valueOf(Math.max(0, data.startSector)), "起始区块");
        field(sb, "orbitSpacing", "2", "轨道间距");
        field(sb, "radius", n(radius), "星球半径（相对值）");
        field(sb, "minZoom", "1", "最小缩放级别");
        field(sb, "drawOrbit", "true", "是否绘制轨道");
        field(sb, "atmosphereRadIn", n(Mathf.clamp(cfg.atmosphereInner, 0f, 1f)), "大气层内半径");
        field(sb, "atmosphereRadOut", n(Mathf.clamp(cfg.atmosphereOuter, 0.02f, 1.5f)), "大气层外半径");
        field(sb, "accessible", "true", "是否可访问");
        field(sb, "updateLighting", "true", "是否更新光照");
        field(sb, "sectorSeed", String.valueOf(seed), "区块随机种子");
        field(sb, "bloom", "true", "是否启用辉光效果");
        field(sb, "visible", "true", "是否可见");
        field(sb, "atmosphereColor", q(color6(cfg.atmosphere, "3d8fd1")), "大气层颜色");
        field(sb, "iconColor", q(color6(cfg.icon, "6ec6ff")), "图标颜色");
        field(sb, "hasAtmosphere", "true", "是否有大气层");
        field(sb, "allowWaveSimulation", "false", "是否允许波浪模拟");
        field(sb, "clearSectorOnLose", "true", "失败时是否清除区块");
        field(sb, "allowWaves", "true", "是否允许波浪");
        field(sb, "prebuildBase", "false", "是否预建基地");
        field(sb, "landCloudColor", q(cloud), "云层颜色");

        sb.append("  // ===== 规则 / 队伍 =====\n");
        sb.append("  \"rules\": {\n")
            .append("    \"defaultTeam\": ").append(team.id).append(", // 玩家队伍\n")
            .append("    \"waveTeam\": ").append(enemy.id).append(", // 敌方队伍\n")
            .append("    \"infiniteResources\": ").append(cfg.infiniteResources ? "true" : "false")
            .append(" // 是否无限资源\n")
            .append("  },\n");
        sb.append("}\n");
        return sb.toString();
    }

    private static void field(StringBuilder sb, String key, String value, String comment){
        sb.append("  \"").append(key).append("\": ").append(value).append(",");
        if(comment != null && !comment.isEmpty()) sb.append(" // ").append(comment);
        sb.append('\n');
    }

    /* ------------------------------------------------------------------ */
    /* Sector JSON                                                        */
    /* ------------------------------------------------------------------ */

    private static String buildSectorJson(PlanetData data, SectorBinding binding, SectorRule rule, String mapBase){
        PlanetConfig cfg = data.config;
        Team enemyTeam = resolveTeam(cfg.enemyTeam, Team.crux);
        Team teamTeam = resolveTeam(cfg.team, Team.sharded);

        boolean sandbox = rule.mode == 1;
        boolean attack = rule.mode == 2;
        boolean waves = !sandbox && !attack;
        boolean infinite = sandbox || rule.infiniteResources;

        List<String> fields = new ArrayList<>();
        fields.add("  \"localizedName\": " + q(binding.name == null || binding.name.trim().isEmpty() ? ("Sector " + binding.cell) : binding.name));
        fields.add("  \"planet\": \"planet\"");
        fields.add("  \"sector\": " + binding.cell);
        fields.add("  \"fileName\": " + q(mapBase));
        fields.add("  \"captureWave\": " + (attack ? 0 : 1));
        fields.add("  \"difficulty\": " + n(difficultyValue(rule.difficulty)));
        fields.add("  \"alwaysUnlocked\": true");
        fields.add("  \"requireUnlock\": false");
        fields.add("  \"showHidden\": true");
        fields.add("  \"rules\": {\n"
            + "    \"defaultTeam\": " + teamTeam.id + ",\n"
            + "    \"waveTeam\": " + enemyTeam.id + ",\n"
            + "    \"waves\": " + (waves ? "true" : "false") + ",\n"
            + "    \"waveTimer\": " + (waves ? "true" : "false") + ",\n"
            + "    \"waveSending\": " + (waves ? "true" : "false") + ",\n"
            + "    \"infiniteResources\": " + (infinite ? "true" : "false") + ",\n"
            + "    \"attackMode\": " + (attack ? "true" : "false") + ",\n"
            + "    \"teams\": {\n"
            + "      \"" + enemyTeam.id + "\": {\n"
            + "        \"fillItems\": " + (rule.fillEnemyCore ? "true" : "false") + "\n"
            + "      }\n"
            + "    }\n"
            + "  }");
        return "{\n" + String.join(",\n", fields) + "\n}\n";
    }

    private static SectorRule ruleFor(PlanetData data, int cell){
        if(data.sectorRules != null){
            for(SectorRule rule : data.sectorRules){
                if(rule != null && rule.cell == cell) return rule;
            }
        }
        SectorRule rule = new SectorRule();
        rule.cell = cell;
        rule.mode = 0;
        rule.difficulty = 0;
        rule.fillEnemyCore = data.config == null || data.config.fillEnemyCore;
        rule.infiniteResources = data.config != null && data.config.infiniteResources;
        return rule;
    }

    /* ------------------------------------------------------------------ */
    /* README                                                             */
    /* ------------------------------------------------------------------ */

    private static String buildModHjson(PlanetData data, String slug){
        String name = planetName(data);
        String modName = "cw-" + slug + "-json";
        List<String> fields = new ArrayList<>();
        fields.add("  \"name\": " + q(modName));
        fields.add("  \"displayName\": " + q(name + " (JSON)"));
        fields.add("  \"author\": \"Custom Workshop export\"");
        fields.add("  \"description\": " + q("由自定义工坊导出的 JSON 星球模组；可直接编辑 content/ 下的 JSON、maps/ 地图与 textures/ 纹理。"));
        fields.add("  \"version\": \"1.0\"");
        fields.add("  \"minGameVersion\": \"160\"");
        fields.add("  \"legacyCompatible\": true");
        return "{\n" + String.join(",\n", fields) + "\n}\n";
    }

    private static String buildReadme(PlanetData data, String slug, int sectorCount){
        String name = planetName(data);
        return "# " + name + " — Custom Workshop JSON 框架（作者编辑版）\n\n"
            + "这个文件夹是可编辑的 JSON / 纹理 / 地图数据框架，不再预生成 `mod.hjson`，"
            + "也不会自动压缩成 MOD ZIP；请作者按自己的编译流程打包。\n\n"
            + "## 文件夹结构\n\n"
            + "- `planet.json` — 带注释的星球 JSON 模板（主编辑文件）。\n"
            + "- `sectors/<slug>-s<编号>.json` — 区块定义：本地化名、所属星球、`fileName`、难度、`captureWave` 和规则。\n"
            + "- `tech/tech-tree.json` — 星球科技配置与自定义科技树（含自定义炮塔节点）。\n"
            + "- `turrets/<id>.json` — 与 `tech/` 同级导出的自定义炮塔 JSON 模板（基础信息 + overrides）。\n"
            + "- `maps/*.msav` — 区块地图文件，`fileName` 与这里的文件名对应。\n"
            + "- `textures/surface.png` — 星球绘制地表（等距圆柱投影，第 0 行是北纬）。\n\n"
            + "默认导出位置：`saves/exports/" + slug + "-json*/`。\n\n"
            + "## 文件说明\n\n"
            + "- `planet.json`：参考你提供的星球模板格式，关键字段带中文注释，包括基本信息、"
            + "`mesh` / `cloudMesh`、`generator`、轨道、发射与可见性、大气、规则等。\n"
            + "- `tech/` 与 `turrets/` 是同级目录；炮塔模板内 `base` 是只读参考，真正生效的是 `overrides`。\n"
            + "本次导出包含 " + sectorCount + " 个绑定区块。\n\n"
            + "## 编辑提示\n\n"
            + "- 星球：改 `planet.json` 的 `radius`、`orbitRadius`、`sectorSize`、颜色、`mesh`、`cloudMesh`、`generator` 等。\n"
            + "- 区块规则：改 `sectors/<slug>-s*.json` 的 `difficulty`（0 自动 / 1 低度 / 3 中度 / 6 高度 / 9 极高 / 10 毁灭 / 13 不合理）、`captureWave` 和 `rules`。\n"
            + "- 地图：在游戏地图编辑器里打开/替换 `maps/` 里的 `.msav`；文件名不要变。\n"
            + "- 纹理：`textures/surface.png` 可用于作者自己的网格/贴图编译流程；`planet.json` 中的 `mesh` 使用 `NoiseMesh` 近似显示。\n\n"
            + "## 与 DSH 单文件导出的区别\n\n"
            + "- 这里只提供作者编辑用的 JSON / 纹理 / 地图数据文件夹。\n"
            + "- DSH 的自定义星球网格（绘制贴图）、星环、专属科技树、DSH 区块规则等，若需要完整保留，请使用「导出星球 → DSH 单文件」。\n";
    }

    /* ------------------------------------------------------------------ */
    /* Surface PNG                                                        */
    /* ------------------------------------------------------------------ */

    private static boolean writeSurface(PlanetConfig cfg, Fi target){
        int w = Mathf.clamp(cfg.surfaceW <= 0 ? 256 : cfg.surfaceW, 32, 1024);
        int h = Mathf.clamp(cfg.surfaceH <= 0 ? 128 : cfg.surfaceH, 16, 512);
        byte[] data = ForgePlanetGenerator.decodeSurface(cfg.surface);
        if(data == null) return false;

        boolean rgb = data.length == w * h * 3;
        boolean gray = data.length == w * h;
        if(!rgb && !gray) return false;

        Pixmap pix = new Pixmap(w, h);
        try{
            for(int y = 0; y < h; y++){
                for(int x = 0; x < w; x++){
                    int i = y * w + x;
                    int r, g, b;
                    if(rgb){
                        r = data[i * 3] & 0xff;
                        g = data[i * 3 + 1] & 0xff;
                        b = data[i * 3 + 2] & 0xff;
                    }else{
                        r = g = b = data[i] & 0xff;
                    }
                    pix.set(x, y, Color.rgba8888(r / 255f, g / 255f, b / 255f, 1f));
                }
            }
            PixmapIO.writePng(target, pix);
            return true;
        }finally{
            pix.dispose();
        }
    }

    /* ------------------------------------------------------------------ */
    /* Helpers                                                            */
    /* ------------------------------------------------------------------ */

    private static String planetName(PlanetData data){
        String name = data.config == null || data.config.name == null ? "" : data.config.name.trim();
        while(name.endsWith("*")) name = name.substring(0, name.length() - 1).trim();
        return name.isEmpty() ? "未命名星球" : name;
    }

    private static String parentName(PlanetData data){
        String p = data.config.parent;
        if(p == null || p.trim().isEmpty() || "sun".equals(p)) return "sun";
        if(planetDataById.containsKey(p)) return "sun";
        Planet planet = content.planet(p);
        return planet != null ? p : "sun";
    }

    private static String slug(PlanetData data){
        String raw = data.id != null && !data.id.isEmpty() ? data.id : planetName(data);
        String s = raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
        while(s.startsWith("-")) s = s.substring(1);
        while(s.endsWith("-")) s = s.substring(0, s.length() - 1);
        if(s.isEmpty()) s = "planet";
        if(s.length() > 48) s = s.substring(0, 48);
        return s;
    }

    private static void write(Fi file, String text){
        file.parent().mkdirs();
        file.writeString(text);
    }

    private static String q(String value){
        return "\"" + escape(value == null ? "" : value) + "\"";
    }

    private static String escape(String value){
        StringBuilder out = new StringBuilder(value.length() + 8);
        for(int i = 0; i < value.length(); i++){
            char c = value.charAt(i);
            switch(c){
                case '\\' -> out.append("\\\\");
                case '"' -> out.append("\\\"");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if(c < 0x20) out.append(String.format(Locale.ROOT, "\\u%04x", (int)c));
                    else out.append(c);
                }
            }
        }
        return out.toString();
    }

    private static String n(float value){
        if(Float.isNaN(value) || Float.isInfinite(value)) return "0";
        String text = String.format(Locale.ROOT, "%.4f", value);
        int end = text.length();
        while(end > 0 && text.charAt(end - 1) == '0') end--;
        if(end > 0 && text.charAt(end - 1) == '.') end--;
        return end <= 0 ? "0" : text.substring(0, end);
    }

    private static String color6(String value, String fallback){
        String s = value == null ? "" : value.trim();
        if(s.startsWith("#")) s = s.substring(1);
        if(!s.matches("[0-9a-fA-F]{6,8}")) return fallback;
        return s.substring(0, 6).toLowerCase(Locale.ROOT);
    }

    private static String colorWithAlpha(String hex6, float alpha){
        int a = Mathf.clamp(Math.round(alpha * 255f), 0, 255);
        return hex6 + String.format(Locale.ROOT, "%02x", a);
    }
}
