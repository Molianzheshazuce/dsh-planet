package dsh.planetforge;

import arc.Core;
import arc.files.Fi;
import arc.graphics.Color;
import arc.graphics.Pixmap;
import arc.graphics.PixmapIO;
import arc.graphics.Texture;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.PixmapRegion;
import arc.graphics.g2d.TextureRegion;
import arc.math.Mathf;
import arc.math.geom.Vec2;
import arc.struct.*;
import arc.util.Log;
import arc.util.Nullable;
import arc.util.ScreenUtils;
import arc.util.Time;
import arc.util.Tmp;
import mindustry.Vars;
import mindustry.ctype.Content;
import mindustry.ctype.UnlockableContent;
import mindustry.entities.part.DrawPart;
import mindustry.entities.part.RegionPart;
import mindustry.entities.units.BuildPlan;
import mindustry.gen.Building;
import mindustry.graphics.Drawf;
import mindustry.world.Block;
import mindustry.world.blocks.defense.turrets.Turret;
import mindustry.world.blocks.defense.turrets.Turret.TurretBuild;
import mindustry.world.draw.DrawBlock;
import mindustry.world.draw.DrawTurret;

import java.lang.reflect.Field;

import static mindustry.Vars.*;

/**
 * Custom sprites / animation for workshop content.
 *
 * Imported PNG files are stored in the mod config folder (workshop-textures) so
 * they survive game restarts without modifying the mod archive.  Turrets use a
 * custom DrawTurret implementation that supports a base texture, barrel frames,
 * offsets, animation speed and fire-synchronised animation.  Other content uses
 * the first frame as its region/icon.
 */
public class WorkshopVisual{
    private static final ObjectMap<Content, TextureRegion> origRegion = new ObjectMap<>();
    private static final ObjectMap<Content, TextureRegion> origFullIcon = new ObjectMap<>();
    private static final ObjectMap<Content, TextureRegion> origUiIcon = new ObjectMap<>();

    public static Fi textureFolder(){
        Fi folder = mods.getConfigFolder(WorkshopContent.modInstance).child("workshop-textures");
        if(!folder.exists()) folder.mkdirs();
        return folder;
    }

    public static @Nullable String importTexture(Fi source, String desiredName){
        try{
            if(source == null) return null;
            String name = desiredName == null ? source.name() : desiredName;
            name = name.replaceAll("[^a-zA-Z0-9._-]", "_");
            if(!name.toLowerCase().endsWith(".png")) name += ".png";
            Fi folder = textureFolder();
            Fi target = folder.child(name);
            //avoid overwriting the texture an existing visual still points at
            if(target.exists()){
                String base = name.substring(0, name.length() - 4);
                for(int i = 2; i < 10000; i++){
                    Fi candidate = folder.child(base + "-" + i + ".png");
                    if(!candidate.exists()){
                        target = candidate;
                        break;
                    }
                }
            }
            try{
                source.copyTo(target);
            }catch(Throwable copyError){
                //Android SAF content URIs may report exists()==false and reject
                //Fi.copyTo(), while readBytes() still reads the stream.
                target.writeBytes(source.readBytes());
            }
            return target.name();
        }catch(Throwable t){
            Log.err("[dsh-planet] workshop: texture import failed", t);
            WorkshopContent.lastError = "导入贴图失败：" + t.getMessage();
            return null;
        }
    }

    /**
     * Exports a vanilla/template atlas region into the workshop-textures folder
     * so the new hierarchy editor can treat original turret base/barrel sprites
     * like ordinary imported PNG layers.
     */
    public static @Nullable String importAtlasRegion(TextureRegion region, String desiredName){
        arc.graphics.gl.FrameBuffer buffer = null;
        Pixmap pixels = null;
        boolean began = false;
        arc.math.Mat oldProj = new arc.math.Mat(Draw.proj());
        arc.math.Mat oldTrans = new arc.math.Mat(Draw.trans());
        arc.graphics.Blending oldBlend = Draw.getBlend();
        try{
            if(region == null || region.texture == null) return null;
            try{
                if(!Core.atlas.isFound(region)) return null;
                if(Core.atlas.find("error") == region) return null;
            }catch(Throwable ignored){
            }
            //Mindustry disposes the atlas source pixmaps after createIcons, so
            //Core.atlas.getPixmap cannot be used at edit time.  Copy the region
            //through a tiny offscreen framebuffer instead: this works for
            //vanilla, modded, rotated and generated atlas regions alike.
            int w = region.width, h = region.height;
            if(region instanceof arc.graphics.g2d.TextureAtlas.AtlasRegion ar){
                int rw = Math.round(ar.getRotatedPackedWidth());
                int rh = Math.round(ar.getRotatedPackedHeight());
                if(rw > 0) w = rw;
                if(rh > 0) h = rh;
            }
            w = Math.max(1, w);
            h = Math.max(1, h);

            Draw.flush();
            buffer = new arc.graphics.gl.FrameBuffer(w, h);
            buffer.begin(Color.clear);
            began = true;
            Draw.blend(arc.graphics.Blending.disabled);
            Draw.proj().setOrtho(0f, 0f, w, h);
            Draw.trans().idt();
            Draw.color();
            Draw.rect(region, w * 0.5f, h * 0.5f, w, h);
            Draw.flush();
            Pixmap raw = ScreenUtils.getFrameBufferPixmap(0, 0, w, h);
            //OpenGL framebuffer rows start at the bottom; PNG rows start at the top.
            pixels = raw.flipY();
            raw.dispose();
            buffer.end();
            began = false;

            String name = desiredName == null ? "turret-original" : desiredName;
            name = name.replaceAll("[^a-zA-Z0-9._-]", "_");
            if(name.toLowerCase().endsWith(".png")) name = name.substring(0, name.length() - 4);
            Fi folder = textureFolder();
            Fi target = folder.child(name + ".png");
            if(target.exists()){
                for(int i = 2; i < 10000; i++){
                    Fi candidate = folder.child(name + "-" + i + ".png");
                    if(!candidate.exists()){
                        target = candidate;
                        break;
                    }
                }
            }
            PixmapIO.writePng(target, pixels);
            return target.name();
        }catch(Throwable t){
            Log.err("[dsh-planet] workshop: original atlas texture import failed", t);
            return null;
        }finally{
            if(buffer != null){
                try{
                    if(began) buffer.end();
                }catch(Throwable ignored){
                }
                buffer.dispose();
            }
            Draw.proj(oldProj);
            Draw.trans(oldTrans);
            Draw.blend(oldBlend);
            Draw.flush();
            if(pixels != null && !pixels.isDisposed()) pixels.dispose();
        }
    }

    /** Renders a region scaled to width x height and stores it under workshop-textures. */
    public static @Nullable String exportScaledTexture(TextureRegion region, int width, int height, String desiredName){
        arc.graphics.gl.FrameBuffer buffer = null;
        Pixmap pixels = null;
        boolean began = false;
        arc.math.Mat oldProj = new arc.math.Mat(Draw.proj());
        arc.math.Mat oldTrans = new arc.math.Mat(Draw.trans());
        arc.graphics.Blending oldBlend = Draw.getBlend();
        try{
            if(region == null || region.texture == null) return null;
            int w = Math.max(1, width), h = Math.max(1, height);
            Draw.flush();
            buffer = new arc.graphics.gl.FrameBuffer(w, h);
            buffer.begin(Color.clear);
            began = true;
            Draw.blend(arc.graphics.Blending.disabled);
            Draw.proj().setOrtho(0f, 0f, w, h);
            Draw.trans().idt();
            Draw.color();
            Draw.rect(region, w * 0.5f, h * 0.5f, w, h);
            Draw.flush();
            Pixmap raw = ScreenUtils.getFrameBufferPixmap(0, 0, w, h);
            pixels = raw.flipY();
            raw.dispose();
            buffer.end();
            began = false;

            String name = desiredName == null ? "scaled-icon" : desiredName;
            name = name.replaceAll("[^a-zA-Z0-9._-]", "_");
            if(name.toLowerCase().endsWith(".png")) name = name.substring(0, name.length() - 4);
            Fi folder = textureFolder();
            Fi target = folder.child(name + ".png");
            if(target.exists()){
                for(int i = 2; i < 10000; i++){
                    Fi candidate = folder.child(name + "-" + i + ".png");
                    if(!candidate.exists()){
                        target = candidate;
                        break;
                    }
                }
            }
            PixmapIO.writePng(target, pixels);
            return target.name();
        }catch(Throwable t){
            Log.err("[dsh-planet] workshop: scaled texture export failed", t);
            return null;
        }finally{
            if(buffer != null){
                try{
                    if(began) buffer.end();
                }catch(Throwable ignored){
                }
                buffer.dispose();
            }
            Draw.proj(oldProj);
            Draw.trans(oldTrans);
            Draw.blend(oldBlend);
            Draw.flush();
            if(pixels != null && !pixels.isDisposed()) pixels.dispose();
        }
    }

    public static class Loaded{
        public Texture texture;
        public TextureRegion[] frames;
    }

    private static final ObjectMap<String, Loaded> textureCache = new ObjectMap<>();

    public static @Nullable Loaded loadTexture(String fileName, int frames, int columns){
        if(fileName == null || fileName.isEmpty()) return null;
        String cacheKey = fileName + "|" + frames + "|" + columns;
        Loaded cached = textureCache.get(cacheKey);
        if(cached != null) return cached;
        try{
            Fi file = textureFolder().child(fileName);
            if(!file.exists()) return null;
            Texture tex = new Texture(file);
            int f = Math.max(1, frames);
            int cols = Math.max(1, columns);
            int rows = Math.max(1, (int)Math.ceil(f / (float)cols));
            int fw = tex.width / cols;
            int fh = tex.height / rows;
            if(fw <= 0 || fh <= 0) return null;
            TextureRegion[] out = new TextureRegion[f];
            int idx = 0;
            //TextureRegion.split returns rows of regions; use it so the texture's own
            //atlas coordinates (including vertical orientation) remain consistent.
            TextureRegion[][] grid = TextureRegion.split(tex, fw, fh);
            for(int row = 0; row < grid.length && idx < f; row++){
                for(int col = 0; col < grid[row].length && idx < f; col++){
                    TextureRegion r = new TextureRegion(grid[row][col]);
                    r.flip(false, false);
                    out[idx++] = r;
                }
            }
            while(idx < f) out[idx++] = new TextureRegion(tex, 0, 0, fw, fh);
            Loaded l = new Loaded();
            l.texture = tex;
            l.frames = out;
            textureCache.put(cacheKey, l);
            return l;
        }catch(Throwable t){
            Log.err("[dsh-planet] workshop: cannot load texture @", fileName, t);
            return null;
        }
    }

    private static void captureOriginals(Content c){
        if(c instanceof Block b){
            if(!origRegion.containsKey(c)) origRegion.put(c, b.region);
        }
        if(c instanceof UnlockableContent u){
            if(!origFullIcon.containsKey(c)) origFullIcon.put(c, u.fullIcon);
            if(!origUiIcon.containsKey(c)) origUiIcon.put(c, u.uiIcon);
        }
    }

    private static void restoreOriginals(Content c){
        if(c instanceof Block b && origRegion.containsKey(c)) b.region = origRegion.get(c);
        if(c instanceof UnlockableContent u){
            if(origFullIcon.containsKey(c)) u.fullIcon = origFullIcon.get(c);
            if(origUiIcon.containsKey(c)) u.uiIcon = origUiIcon.get(c);
        }
    }

    public static void applyAll(){
        //The legacy texture/animation system is retired.  Only the new
        //hierarchical turret visual data is loaded; old Visual entries stay in
        //workshop.json for compatibility but are intentionally ignored.
        Seq<Content> custom = new Seq<>();
        for(Content cc : WorkshopContent.customContent.values()) custom.add(cc);
        for(Content c : custom){
            try{
                if(c != null && WorkshopContent.isCustom(c)) applyTo(c);
            }catch(Throwable t){
                Log.err("[dsh-planet] workshop: apply visual @ failed", c == null ? "null" : WorkshopContent.nameOf(c), t);
            }
        }
    }

    public static void applyTo(Content c){
        if(c == null || !WorkshopContent.isCustom(c)) return;
        if(c instanceof Turret){
            installCustomTurret(c, null);
        }
        //Legacy non-turret region replacement is retired together with the old
        //texture/animation editor.
    }

    public static void applyTo(WorkshopContent.Visual v){
        if(v == null) return;
        Content c = WorkshopContent.findContent(v.kind, v.target);
        if(c != null && WorkshopContent.isCustom(c)) applyTo(c, v);
    }

    public static void applyTo(Content c, WorkshopContent.Visual v){
        if(c == null || v == null) return;
        captureOriginals(c);

        if(c instanceof Turret){
            installCustomTurret(c, v);
            return;
        }

        //Non-turret content: use the first frame as its region / icon.
        String file = !v.baseTexture.isEmpty() ? v.baseTexture : v.barrelTexture;
        Loaded loaded = loadTexture(file, Math.max(1, v.frames), Math.max(1, v.columns));
        if(loaded == null) return;
        TextureRegion region = loaded.frames[0];
        if(c instanceof Block b){
            b.region = region;
            b.fullIcon = region;
            b.uiIcon = region;
        }else if(c instanceof UnlockableContent u){
            u.fullIcon = region;
            u.uiIcon = region;
        }
    }

    /** Installs the self-contained renderer on a workshop turret only. */
    public static void installCustomTurret(Content c, @Nullable WorkshopContent.Visual override){
        if(!(c instanceof Turret turret) || !WorkshopContent.isCustom(c)) return;
        captureOriginals(c);
        //Legacy Visual data is discarded; the new renderer reads TurretVisualData from the Def.
        WorkshopContent.Visual v = null;
        TurretVisualData newVisual = WorkshopContent.turretVisualData(c, false);
        Content template = WorkshopContent.templateOf(c);
        boolean customTexture = v != null && ((v.baseTexture != null && !v.baseTexture.isEmpty())
            || (v.barrelTexture != null && !v.barrelTexture.isEmpty()));

        WorkshopTurretRenderer drawer;
        if(turret.drawer instanceof WorkshopTurretRenderer old){
            drawer = old;
        }else{
            drawer = new WorkshopTurretRenderer(v, template);
            turret.drawer = drawer;
        }
        drawer.configure(template, v);
        drawer.newVisual = newVisual;
        if(drawer.useTemplateDrawer && turret.recoils > 0 && !templateRecoilSafe(turret, template)){
            //The template drawer indexes curRecoils directly by each part's
            //recoilIndex; if the custom turret has fewer slots, use our renderer
            //which safely falls back to the whole-turret recoil.
            drawer.useTemplateDrawer = false;
        }
        drawer.disposeTextures();
        try{
            drawer.load(turret);
        }catch(Throwable t){
            Log.err("[dsh-planet] workshop: turret renderer load failed for " + WorkshopContent.nameOf(c), t);
        }
        if(customTexture && drawer.barrelFrames != null && drawer.barrelFrames.length > 0){
            turret.uiIcon = drawer.barrelFrames[0];
            turret.fullIcon = drawer.barrelFrames[0];
        }else{
            if(origUiIcon.containsKey(c)) turret.uiIcon = origUiIcon.get(c);
            if(origFullIcon.containsKey(c)) turret.fullIcon = origFullIcon.get(c);
        }
        //A user-imported turret icon (or the generic blank-turret placeholder)
        //wins over template/legacy icons on every reload.
        WorkshopContent.applyCustomIcon(c);
    }

    private static boolean templateRecoilSafe(Turret turret, @Nullable Content template){
        int max = -1;
        if(template instanceof Turret t && t.drawer instanceof DrawTurret dt){
            if(dt.parts != null){
                for(DrawPart p : dt.parts) max = Math.max(max, p.recoilIndex);
            }
            if(dt.ammoParts != null){
                for(DrawPart[] arr : dt.ammoParts.values()){
                    if(arr == null) continue;
                    for(DrawPart p : arr) max = Math.max(max, p.recoilIndex);
                }
            }
        }
        return max < turret.recoils;
    }

    public static void clear(Content c){
        if(c == null) return;
        if(c instanceof Turret && WorkshopContent.isCustom(c)){
            installCustomTurret(c, null);
            return;
        }
        restoreOriginals(c);
    }

    /* ------------------------------------------------------------------ */
    /* Preview data                                                       */
    /* ------------------------------------------------------------------ */

    public static class PreviewData{
        public TextureRegion base;
        public TextureRegion[] frames;
        public String baseSource = "";
        public String barrelSource = "";
    }

    private static Content visualSource(Content c){
        Content t = WorkshopContent.templateOf(c);
        return t != null ? t : c;
    }

    /* ------------------------------------------------------------------ */
    /* Complete texture relationship listing                              */
    /* ------------------------------------------------------------------ */

    /** A secondary texture attached to one relationship (outline / heat / highlight ...). */
    public static class SubTexture{
        public String label = "";
        public TextureRegion[] frames = {};
    }

    /** One texture relationship exposed by the template (base/barrel are listed separately). */
    public static class Relation{
        /** Stable key of the template part / region for per-part texture replacement. */
        public String key = "";
        public String label = "";
        public String detail = "";
        public TextureRegion[] frames = {};
        /** Secondary textures grouped into the same row instead of repeated rows. */
        public Seq<SubTexture> extras = new Seq<>();
    }

    /** Similar relations are grouped together; empty groups are removed. */
    public static class RelationGroup{
        public String label = "";
        public Seq<Relation> items = new Seq<>();
    }

    /** Whether a template relation key can be replaced with an imported texture. */
    public static boolean supportsPartOverride(@Nullable String key){
        if(key == null || key.isEmpty()) return false;
        return key.startsWith("part:") || key.startsWith("ammo:")
            || "common:liquid".equals(key) || "common:top".equals(key)
            || "common:heat".equals(key) || "common:outline".equals(key);
    }

    private static final ObjectSet<String> SKIP_BLOCK_TEXTURE_FIELDS = ObjectSet.with(
        "region", "fullIcon", "uiIcon", "fullOverride", "teamRegions",
        "variantRegions", "variantShadowRegions",
        "regionRotated1", "regionRotated2", "icon", "icons"
    );

    private static String friendlyFieldName(String name){
        switch(name){
            case "rimRegion": return "边缘贴图";
            case "rotatorRegion": return "旋转部件贴图";
            case "topRegion": return "顶部贴图";
            case "itemRegion": return "矿物显示贴图";
            case "rotRegion": return "旋转贴图";
            case "sideRegion": return "侧面贴图";
            case "teamRegion": return "队伍色贴图";
            case "liquid": case "liquidRegion": return "液体显示贴图";
            case "top": return "顶层贴图";
            case "heat": case "heatRegion": return "热区贴图";
            case "outline": return "轮廓贴图";
            case "base": return "底座贴图";
            case "region": return "主贴图";
            case "parts": return "装饰贴图";
            case "ammoParts": return "弹药装饰贴图";
            case "preview": return "预览阴影贴图";
            case "customShadowRegion": return "自定义阴影贴图";
            default: return name;
        }
    }

    private static boolean validFrames(TextureRegion[] frames){
        if(frames == null) return false;
        for(TextureRegion r : frames){
            if(r != null && r.texture != null && r.width > 0 && r.height > 0) return true;
        }
        return false;
    }

    private static RelationGroup group(Seq<RelationGroup> groups, String label){
        RelationGroup g = new RelationGroup();
        g.label = label;
        groups.add(g);
        return g;
    }

    private static void removeEmptyGroups(Seq<RelationGroup> groups){
        for(int i = groups.size - 1; i >= 0; i--){
            if(groups.get(i).items.isEmpty()) groups.remove(i);
        }
    }

    private static boolean isBarrelPart(DrawPart part){
        if(!(part instanceof RegionPart rp)) return false;
        String n = ((rp.name == null ? "" : rp.name) + " " + (rp.suffix == null ? "" : rp.suffix)).toLowerCase();
        try{
            return rp.recoilIndex >= 0 || n.contains("barrel") || rp.progress == DrawPart.PartProgress.recoil;
        }catch(Throwable ignored){
            return rp.recoilIndex >= 0 || n.contains("barrel");
        }
    }

    /**
     * Lists every texture the template actually renders besides the primary base/barrel.
     * Relations are grouped (common regions / barrels / decorations / ammo parts / procedural)
     * and every texture is listed once: sub-textures such as outline/heat/highlight stay in
     * the same row as their part instead of being repeated as separate rows.
     */
    public static Seq<RelationGroup> templateRelationGroups(Content c){
        Seq<RelationGroup> groups = new Seq<>();
        Content src = visualSource(c);
        if(src == null) return groups;
        ObjectSet<TextureRegion> seen = new ObjectSet<>();

        if(src instanceof Block b){
            if(b instanceof Turret t && t.drawer instanceof DrawTurret dt){
                //Base and primary barrel are shown by the caller.
                if(validRegion(dt.base)) seen.add(dt.base);
                if(validRegion(b.region)) seen.add(b.region);

                RelationGroup common = group(groups, "通用模板贴图");
                addSingle(common, seen, "液体显示贴图", "按炮管内液体量与液体颜色绘制", "common:liquid", dt.liquid);
                addSingle(common, seen, "顶层贴图", "随炮管旋转，绘制在炮管上方", "common:top", dt.top);
                addSingle(common, seen, "热区贴图", "随炮塔热量发光", "common:heat", dt.heat);
                addSingle(common, seen, "轮廓贴图", "模板装饰部件轮廓", "common:outline", dt.outline);
                addSingle(common, seen, "阴影贴图", "炮管投影（预览阴影）", "common:preview", dt.preview);
                addSingle(common, seen, "队伍色贴图", "队伍颜色覆盖层", "common:team", b.teamRegion);

                RelationGroup barrels = group(groups, "炮管部件（多管轮流后坐 / 开火）");
                RelationGroup decor = group(groups, "装饰部件");
                RelationGroup procedural = group(groups, "程序化部件（无独立贴图）");
                if(dt.parts != null){
                    for(int i = 0; i < dt.parts.size; i++){
                        DrawPart p = dt.parts.get(i);
                        addPartTo(isBarrelPart(p) ? barrels : decor, seen, p, "", isBarrelPart(p), procedural, "part:" + i);
                    }
                }
                if(dt.ammoParts != null && !dt.ammoParts.isEmpty()){
                    RelationGroup ammo = group(groups, "弹药专属部件");
                    for(var e : dt.ammoParts.entries()){
                        if(e.value == null) continue;
                        String ammoName = e.key instanceof Content ? WorkshopContent.locName((Content)e.key) : String.valueOf(e.key);
                        String ammoId = e.key instanceof Content ? WorkshopContent.nameOf((Content)e.key) : String.valueOf(e.key);
                        for(int i = 0; i < e.value.length; i++){
                            DrawPart p = e.value[i];
                            addPartTo(ammo, seen, p, "弹药：" + ammoName + " · ", isBarrelPart(p), null, "ammo:" + ammoId + ":" + i);
                        }
                    }
                }
                removeEmptyGroups(groups);
                return groups;
            }

            //Non-turret block: primary region is already listed as the main texture.
            if(validRegion(b.region)) seen.add(b.region);
            RelationGroup blockGroup = group(groups, "模板贴图");
            for(Field f : WorkshopProps.allPublicFields(b.getClass())){
                if(SKIP_BLOCK_TEXTURE_FIELDS.contains(f.getName())) continue;
                addFieldRelations(blockGroup, seen, f.getName(), WorkshopProps.get(f, b), "模板贴图", true);
            }
            Field drawerField = WorkshopProps.findField(b.getClass(), "drawer");
            Object drawer = drawerField == null ? null : WorkshopProps.get(drawerField, b);
            if(drawer instanceof DrawBlock db){
                RelationGroup drawerGroup = group(groups, "模板绘制器贴图");
                for(Field f : WorkshopProps.allPublicFields(db.getClass())){
                    addFieldRelations(drawerGroup, seen, f.getName(), WorkshopProps.get(f, db), "模板绘制器", true);
                }
            }
            removeEmptyGroups(groups);
            return groups;
        }

        if(src instanceof mindustry.type.UnitType u){
            RelationGroup weapons = group(groups, "武器模板贴图");
            for(int i = 0; i < u.weapons.size; i++){
                mindustry.type.Weapon w = u.weapons.get(i);
                String prefix = "武器 " + (i + 1);
                for(Field f : WorkshopProps.allPublicFields(w.getClass())){
                    addFieldRelations(weapons, seen, f.getName(), WorkshopProps.get(f, w), prefix, true);
                }
            }
            removeEmptyGroups(groups);
        }
        return groups;
    }

    private static void addFieldRelations(RelationGroup g, ObjectSet<TextureRegion> seen, String fieldName, Object value,
                                          String prefix, boolean includeParts){
        if(value instanceof TextureRegion reg){
            addSingle(g, seen, friendlyFieldName(fieldName), prefix + " · " + fieldName, reg);
        }else if(value instanceof TextureRegion[] arr){
            addFrames(g, seen, friendlyFieldName(fieldName),
                prefix + " · " + fieldName + (validFrames(arr) && arr.length > 1 ? "（" + arr.length + " 帧）" : ""), arr);
        }else if(value instanceof TextureRegion[][] grid){
            Seq<TextureRegion> flat = new Seq<>();
            for(TextureRegion[] row : grid){
                if(row != null) for(TextureRegion reg : row) if(validRegion(reg)) flat.add(reg);
            }
            if(!flat.isEmpty()){
                addFrames(g, seen, friendlyFieldName(fieldName),
                    prefix + " · " + fieldName + "（" + flat.size + " 帧）", flat.toArray(TextureRegion.class));
            }
        }else if(includeParts && value instanceof Seq<?> seq && !seq.isEmpty() && seq.first() instanceof DrawPart){
            @SuppressWarnings("unchecked")
            Seq<DrawPart> parts = (Seq<DrawPart>)seq;
            for(DrawPart p : parts) addPartTo(g, seen, p, prefix + " · ", isBarrelPart(p), null, "");
        }else if(includeParts && value instanceof DrawPart[] parts){
            for(DrawPart p : parts) addPartTo(g, seen, p, prefix + " · ", isBarrelPart(p), null, "");
        }else if(includeParts && value instanceof ObjectMap<?, ?> map){
            for(var e : map.entries()){
                if(e.value instanceof DrawPart[] parts){
                    for(DrawPart p : parts) addPartTo(g, seen, p, prefix + " · ", isBarrelPart(p), null, "");
                }
            }
        }
    }

    private static void addSingle(RelationGroup g, ObjectSet<TextureRegion> seen, String label, String detail, @Nullable TextureRegion region){
        addSingle(g, seen, label, detail, "", region);
    }

    private static void addSingle(RelationGroup g, ObjectSet<TextureRegion> seen, String label, String detail, String key, @Nullable TextureRegion region){
        if(!validRegion(region) || !seen.add(region)) return;
        Relation r = new Relation();
        r.key = key == null ? "" : key;
        r.label = label;
        r.detail = detail;
        r.frames = new TextureRegion[]{region};
        g.items.add(r);
    }

    private static TextureRegion[] uniqueFrames(TextureRegion[] raw, ObjectSet<TextureRegion> seen){
        if(raw == null || raw.length == 0) return new TextureRegion[0];
        Seq<TextureRegion> unique = new Seq<>();
        for(TextureRegion reg : raw){
            if(!validRegion(reg)) continue;
            if(seen.add(reg)) unique.add(reg);
        }
        return unique.toArray(TextureRegion.class);
    }

    private static void addFrames(RelationGroup g, ObjectSet<TextureRegion> seen, String label, String detail, TextureRegion[] raw){
        TextureRegion[] frames = uniqueFrames(raw, seen);
        if(frames.length == 0) return;
        Relation r = new Relation();
        r.label = label;
        r.detail = detail;
        r.frames = frames;
        g.items.add(r);
    }

    private static void addPartTo(RelationGroup g, ObjectSet<TextureRegion> seen, @Nullable DrawPart part,
                                  String detailPrefix, boolean barrel, @Nullable RelationGroup proceduralGroup, String key){
        if(part == null) return;
        if(!(part instanceof RegionPart rp)){
            if(proceduralGroup != null){
                Relation r = new Relation();
                r.label = LanguageManager.typeLabel(part.getClass());
                r.detail = detailPrefix + "程序化部件（无独立贴图）";
                proceduralGroup.items.add(r);
            }
            return;
        }
        String partName = rp.name != null && !rp.name.isEmpty() ? rp.name : rp.suffix;
        if(partName == null) partName = "";

        Relation r = new Relation();
        r.key = key == null ? "" : key;
        r.label = partName.isEmpty() ? (barrel ? "炮管部件" : "模板装饰部件") : partName;
        String detail = detailPrefix + (barrel ? "炮管部件" : "模板装饰部件");
        if(barrel && rp.recoilIndex >= 0){
            detail += " · 后坐力槽 " + rp.recoilIndex;
        }else{
            try{
                if(rp.progress == DrawPart.PartProgress.recoil) detail += " · 随后坐";
                else if(rp.progress == DrawPart.PartProgress.warmup) detail += " · 随预热展开";
            }catch(Throwable ignored){
            }
        }
        r.detail = detail;
        r.frames = uniqueFrames(rp.regions, seen);
        addExtra(r, seen, "轮廓", rp.outlines);
        if(rp.heat != null) addExtra(r, seen, "热区", new TextureRegion[]{rp.heat});
        if(rp.light != null) addExtra(r, seen, "高光", new TextureRegion[]{rp.light});
        if(r.frames.length == 0 && r.extras.isEmpty()) return;
        g.items.add(r);
    }

    private static void addExtra(Relation r, ObjectSet<TextureRegion> seen, String label, @Nullable TextureRegion[] raw){
        TextureRegion[] frames = uniqueFrames(raw, seen);
        if(frames.length == 0) return;
        SubTexture sub = new SubTexture();
        sub.label = label;
        sub.frames = frames;
        r.extras.add(sub);
    }

    private static boolean validRegion(@Nullable TextureRegion r){
        if(r == null || r.texture == null) return false;
        try{
            TextureRegion err = Core.atlas.find("error");
            if(r == err) return false;
        }catch(Throwable ignored){
        }
        return r.width > 0 && r.height > 0;
    }

    public static @Nullable TextureRegion defaultBase(Content c){
        if(c == null) return null;
        Content src = visualSource(c);
        if(src instanceof Turret t){
            if(t.drawer instanceof DrawTurret dt && validRegion(dt.base)){
                return dt.base;
            }
            if(src instanceof Block b){
                TextureRegion generic = Core.atlas.find("block-" + b.size);
                if(validRegion(generic)) return generic;
                if(validRegion(b.region)) return b.region;
            }
            if(src instanceof UnlockableContent u && validRegion(u.uiIcon)) return u.uiIcon;
        }
        if(src instanceof Block b && validRegion(b.region)) return b.region;
        if(src instanceof UnlockableContent u && validRegion(u.uiIcon)) return u.uiIcon;
        return Core.atlas.find("error");
    }

    public static @Nullable TextureRegion[] defaultFrames(Content c){
        if(c == null) return null;
        Content src = visualSource(c);
        if(src instanceof Turret t){
            if(validRegion(t.region)) return new TextureRegion[]{t.region};
            if(src instanceof UnlockableContent u && validRegion(u.uiIcon)) return new TextureRegion[]{u.uiIcon};
        }
        if(src instanceof Block b){
            if(validRegion(b.region)) return new TextureRegion[]{b.region};
            if(src instanceof UnlockableContent u && validRegion(u.uiIcon)) return new TextureRegion[]{u.uiIcon};
        }
        if(src instanceof UnlockableContent u){
            if(validRegion(u.uiIcon)) return new TextureRegion[]{u.uiIcon};
        }
        return new TextureRegion[]{Core.atlas.find("error")};
    }

    /** Resolves the textures the preview should show for the current (possibly unsaved) visual draft. */
    public static PreviewData previewData(Content c, @Nullable WorkshopContent.Visual v){
        PreviewData pd = new PreviewData();
        Content src = visualSource(c);
        String srcName = src == null ? "" : WorkshopContent.locName(src);
        if(v != null && v.baseTexture != null && !v.baseTexture.isEmpty()){
            Loaded l = loadTexture(v.baseTexture, Math.max(1, v.baseFrames), Math.max(1, v.baseColumns));
            if(l != null && l.frames.length > 0){
                pd.base = l.frames[0];
                pd.baseSource = "自定义：" + v.baseTexture;
            }
        }
        if(pd.base == null){
            pd.base = defaultBase(c);
            pd.baseSource = "默认：" + srcName + "（原版 / 模板贴图）";
        }
        if(v != null && v.barrelTexture != null && !v.barrelTexture.isEmpty()){
            Loaded l = loadTexture(v.barrelTexture, Math.max(1, v.frames), Math.max(1, v.columns));
            if(l != null && l.frames.length > 0){
                pd.frames = l.frames;
                pd.barrelSource = "自定义：" + v.barrelTexture + "（" + l.frames.length + " 帧）";
            }
        }
        if(pd.frames == null){
            pd.frames = defaultFrames(c);
            pd.barrelSource = "默认：" + srcName + "（原版 / 模板贴图，1 帧）";
        }
        return pd;
    }

    public static @Nullable TextureRegion previewRegion(Content c, @Nullable WorkshopContent.Visual v){
        PreviewData pd = previewData(c, v);
        if(pd.base != null) return pd.base;
        if(pd.frames != null && pd.frames.length > 0) return pd.frames[0];
        return null;
    }
}
