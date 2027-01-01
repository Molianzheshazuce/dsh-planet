package dsh.planetforge;

import arc.Core;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Lines;
import arc.graphics.g2d.TextureRegion;
import arc.math.Mathf;
import arc.math.geom.Vec2;
import arc.util.Nullable;
import arc.util.Time;
import arc.util.Tmp;
import mindustry.content.Blocks;
import mindustry.ctype.Content;
import mindustry.ctype.UnlockableContent;
import mindustry.entities.units.BuildPlan;
import mindustry.entities.part.DrawPart;
import mindustry.entities.part.RegionPart;
import mindustry.gen.Building;
import mindustry.graphics.Drawf;
import mindustry.graphics.Pal;
import mindustry.world.Block;
import mindustry.world.blocks.defense.turrets.Turret;
import mindustry.world.blocks.defense.turrets.Turret.TurretBuild;
import mindustry.world.draw.DrawBlock;
import mindustry.world.draw.DrawTurret;
import arc.struct.ObjectMap;
import arc.struct.Seq;

import java.util.IdentityHashMap;

import static mindustry.Vars.*;

/**
 * Self-contained turret renderer for workshop-created turrets.
 *
 * It never shares or mutates the template's DrawTurret instance; the template
 * is only read to obtain fallback regions.  This keeps vanilla and other mods'
 * turrets untouched and guarantees that a custom turret renders even when the
 * template uses a highly custom drawer.
 */
public class WorkshopTurretRenderer extends DrawTurret{
    public WorkshopContent.Visual visual;
    public @Nullable Content template;
    /** Original template drawer (never mutated); used verbatim when nothing is customized. */
    public @Nullable DrawBlock templateDrawer;
    /** New hierarchical editing data; when present legacy Visual data is ignored. */
    public @Nullable TurretVisualData newVisual;
    /** True while the custom block should render with the template's own drawer. */
    public boolean useTemplateDrawer;
    public TextureRegion[] barrelFrames;
    private TextureRegion[] baseFrames = {};
    private final Seq<LayerDraw> extraLayers = new Seq<>();
    private boolean customLiquid;
    private int templateMaxRecoilIndex = -1;

    private static class LayerDraw{
        String target;
        TextureRegion[] frames;
        float offsetX, offsetY;
        float scale = 1f;
        float animSpeed = 8f;
        boolean loop = true;
        boolean fireSync = false;
        int recoilIndex = -1;
    }

    public WorkshopTurretRenderer(@Nullable WorkshopContent.Visual visual, @Nullable Content template){
        configure(template, visual);
    }

    public void configure(@Nullable Content template, @Nullable WorkshopContent.Visual visual){
        this.template = template;
        this.visual = visual != null ? visual : new WorkshopContent.Visual();
        this.templateDrawer = templateDrawerOf(template);
        this.useTemplateDrawer = templateDrawer != null && isDefaultVisual(this.visual);
    }

    private static @Nullable DrawBlock templateDrawerOf(@Nullable Content template){
        if(template instanceof Turret t && t.drawer != null && !(t.drawer instanceof WorkshopTurretRenderer)){
            return t.drawer;
        }
        return null;
    }

    /** True when no texture, offset, scale or extra layer would change the template's own look. */
    public static boolean isDefaultVisual(@Nullable WorkshopContent.Visual v){
        if(v == null) return true;
        if(v.baseTexture != null && !v.baseTexture.isEmpty()) return false;
        if(v.barrelTexture != null && !v.barrelTexture.isEmpty()) return false;
        if(Math.abs(v.baseOffsetX) > 0.0001f || Math.abs(v.baseOffsetY) > 0.0001f
            || Math.abs(v.barrelOffsetX) > 0.0001f || Math.abs(v.barrelOffsetY) > 0.0001f) return false;
        if(v.baseScale > 0.01f && Math.abs(v.baseScale - 1f) > 0.0001f) return false;
        if(v.barrelScale > 0.01f && Math.abs(v.barrelScale - 1f) > 0.0001f) return false;
        if(v.scale > 0.01f && Math.abs(v.scale - 1f) > 0.0001f) return false;
        if(v.partTextures != null){
            for(WorkshopContent.Visual.PartTexture part : v.partTextures){
                if(part != null && part.texture != null && !part.texture.isEmpty()) return false;
            }
        }
        if(v.layers != null){
            for(WorkshopContent.Visual.TextureLayer layer : v.layers){
                if(layer != null && layer.texture != null && !layer.texture.isEmpty()) return false;
            }
        }
        return true;
    }

    public void disposeTextures(){
        barrelFrames = null;
        baseFrames = new TextureRegion[0];
    }

    private static boolean valid(TextureRegion r){
        if(r == null || r.texture == null) return false;
        try{
            if(r == Core.atlas.find("error")) return false;
        }catch(Throwable ignored){
        }
        return r.width > 0 && r.height > 0;
    }

    private static TextureRegion fallbackBase(Content src){
        if(src instanceof Turret t){
            if(t.drawer instanceof DrawTurret dt && valid(dt.base)) return dt.base;
            if(valid(t.region)) return t.region;
        }
        if(src instanceof Block b){
            if(valid(b.region)) return b.region;
            TextureRegion gen = Core.atlas.find("block-" + b.size);
            if(valid(gen)) return gen;
        }
        if(src instanceof UnlockableContent u && valid(u.uiIcon)) return u.uiIcon;
        return Core.atlas.find("block-1");
    }

    private static TextureRegion[] fallbackFrames(Content src){
        if(src instanceof Block b && valid(b.region)){
            return new TextureRegion[]{b.region};
        }
        if(src instanceof UnlockableContent u && valid(u.uiIcon)){
            return new TextureRegion[]{u.uiIcon};
        }
        return new TextureRegion[]{fallbackBase(src)};
    }

    @Override
    public void load(Block block){
        baseFrames = new TextureRegion[0];
        barrelFrames = null;
        this.parts = new Seq<>();
        this.ammoParts = new ObjectMap<>();
        Content src = template != null ? template : block;

        TextureRegion fallback = fallbackBase(src);
        TextureRegion[] fallbackFrames = fallbackFrames(src);

        if(visual != null && visual.baseTexture != null && !visual.baseTexture.isEmpty()){
            WorkshopVisual.Loaded l = WorkshopVisual.loadTexture(visual.baseTexture,
                Math.max(1, visual.baseFrames), Math.max(1, visual.baseColumns));
            if(l != null && l.frames.length > 0){
                baseFrames = l.frames;
            }
        }
        if(baseFrames.length == 0) baseFrames = new TextureRegion[]{fallback};

        if(visual != null && visual.barrelTexture != null && !visual.barrelTexture.isEmpty()){
            WorkshopVisual.Loaded l = WorkshopVisual.loadTexture(visual.barrelTexture, Math.max(1, visual.frames), Math.max(1, visual.columns));
            if(l != null && l.frames.length > 0) barrelFrames = l.frames;
        }
        if(barrelFrames == null || barrelFrames.length == 0) barrelFrames = fallbackFrames;

        extraLayers.clear();
        customLiquid = false;
        if(visual != null && visual.layers != null){
            for(WorkshopContent.Visual.TextureLayer layer : visual.layers){
                if(layer == null || layer.texture == null || layer.texture.isEmpty()) continue;
                WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(layer.texture, Math.max(1, layer.frames), Math.max(1, layer.columns));
                if(loaded == null || loaded.frames.length == 0) continue;
                LayerDraw draw = new LayerDraw();
                draw.target = layer.target == null || layer.target.isEmpty() ? "decor" : layer.target;
                draw.frames = loaded.frames;
                draw.offsetX = layer.offsetX;
                draw.offsetY = layer.offsetY;
                draw.scale = layer.scale <= 0.01f ? 1f : layer.scale;
                draw.animSpeed = layer.animSpeed <= 0f ? 4f : layer.animSpeed;
                draw.loop = layer.loop;
                draw.fireSync = layer.fireSync;
                draw.recoilIndex = layer.recoilIndex;
                extraLayers.add(draw);
                if("liquid".equals(draw.target)) customLiquid = true;
            }
        }

        this.base = baseFrames[0];
        this.preview = baseFrames[0];
        this.liquid = null;
        this.top = null;
        this.heat = null;
        this.outline = null;
        if(src instanceof Turret t && t.drawer instanceof DrawTurret dt){
            if(valid(dt.liquid)) this.liquid = dt.liquid;
            if(valid(dt.top)) this.top = dt.top;
            if(valid(dt.heat)) this.heat = dt.heat;
            if(valid(dt.preview)) this.preview = dt.preview;
            if(valid(dt.outline)) this.outline = dt.outline;
            boolean hasPartTextures = hasPartTextureOverrides();
            if(partsValid(dt.parts)) this.parts = hasPartTextures ? cloneParts(dt.parts) : dt.parts;
            if(ammoPartsValid(dt.ammoParts)) this.ammoParts = hasPartTextures ? cloneAmmoParts(dt.ammoParts) : dt.ammoParts;
            this.basePrefix = dt.basePrefix;
            this.liquidDraw = dt.liquidDraw;
            this.turretLayer = dt.turretLayer;
            this.shadowLayer = dt.shadowLayer;
            this.heatLayer = dt.heatLayer;
            templateMaxRecoilIndex = -1;
            if(dt.parts != null){
                for(DrawPart p : dt.parts) templateMaxRecoilIndex = Math.max(templateMaxRecoilIndex, p.recoilIndex);
            }
            if(dt.ammoParts != null){
                for(DrawPart[] arr : dt.ammoParts.values()){
                    if(arr == null) continue;
                    for(DrawPart p : arr) templateMaxRecoilIndex = Math.max(templateMaxRecoilIndex, p.recoilIndex);
                }
            }
        }
        applyPartTextureOverrides();
        if(!valid(this.preview)) this.preview = baseFrames[0];
    }

    private boolean hasPartTextureOverrides(){
        if(visual == null || visual.partTextures == null) return false;
        for(WorkshopContent.Visual.PartTexture part : visual.partTextures){
            if(part != null && part.texture != null && !part.texture.isEmpty()) return true;
        }
        return false;
    }

    private static Seq<DrawPart> cloneParts(Seq<DrawPart> src){
        Seq<DrawPart> out = new Seq<>();
        if(src == null) return out;
        for(DrawPart p : src){
            Object copy = WorkshopProps.deepCopy(p, new IdentityHashMap<>(), 0);
            out.add(copy instanceof DrawPart ? (DrawPart)copy : p);
        }
        return out;
    }

    private static DrawPart[] clonePartArray(DrawPart[] src){
        if(src == null) return null;
        DrawPart[] out = new DrawPart[src.length];
        for(int i = 0; i < src.length; i++){
            Object copy = src[i] == null ? null : WorkshopProps.deepCopy(src[i], new IdentityHashMap<>(), 0);
            out[i] = copy instanceof DrawPart ? (DrawPart)copy : src[i];
        }
        return out;
    }

    private static ObjectMap<UnlockableContent, DrawPart[]> cloneAmmoParts(ObjectMap<UnlockableContent, DrawPart[]> src){
        ObjectMap<UnlockableContent, DrawPart[]> out = new ObjectMap<>();
        if(src == null) return out;
        for(var e : src.entries()){
            out.put(e.key, clonePartArray(e.value));
        }
        return out;
    }

    private void applyPartTextureOverrides(){
        if(visual == null || visual.partTextures == null) return;
        for(WorkshopContent.Visual.PartTexture part : visual.partTextures){
            if(part == null || part.key == null || part.key.isEmpty() || part.texture == null || part.texture.isEmpty()) continue;
            WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(part.texture, 1, 1);
            if(loaded == null || loaded.frames.length == 0) continue;
            TextureRegion reg = loaded.frames[0];
            String key = part.key;
            if(key.startsWith("part:")){
                int index = parseIndex(key.substring("part:".length()));
                if(index >= 0 && index < parts.size && parts.get(index) instanceof RegionPart rp){
                    rp.regions = new TextureRegion[]{reg};
                }
            }else if(key.startsWith("ammo:")){
                int sep = key.lastIndexOf(':');
                if(sep <= "ammo:".length()) continue;
                String ammoId = key.substring("ammo:".length(), sep);
                int index = parseIndex(key.substring(sep + 1));
                if(index < 0) continue;
                for(var e : ammoParts.entries()){
                    String name = String.valueOf(e.key);
                    if(e.key instanceof UnlockableContent) name = ((UnlockableContent)e.key).name;
                    if(name.equals(ammoId) && e.value != null && index < e.value.length && e.value[index] instanceof RegionPart rp){
                        rp.regions = new TextureRegion[]{reg};
                    }
                }
            }else if("common:liquid".equals(key)){
                this.liquid = reg;
            }else if("common:top".equals(key)){
                this.top = reg;
            }else if("common:heat".equals(key)){
                this.heat = reg;
            }else if("common:outline".equals(key)){
                this.outline = reg;
            }
        }
    }

    private static int parseIndex(String text){
        try{
            return Integer.parseInt(text);
        }catch(Throwable ignored){
            return -1;
        }
    }

    private static boolean partValid(DrawPart part){
        if(part instanceof RegionPart rp){
            if(rp.regions == null || rp.regions.length == 0) return false;
            for(TextureRegion reg : rp.regions){
                if(!valid(reg)) return false;
            }
            if(rp.outlines != null){
                for(TextureRegion reg : rp.outlines){
                    if(reg != null && !valid(reg)) return false;
                }
            }
        }
        return true;
    }

    private static boolean partsValid(Seq<DrawPart> parts){
        if(parts == null) return false;
        for(DrawPart p : parts){
            if(!partValid(p)) return false;
        }
        return true;
    }

    private static boolean ammoPartsValid(ObjectMap<?, DrawPart[]> map){
        if(map == null) return false;
        for(DrawPart[] arr : map.values()){
            for(DrawPart p : arr){
                if(!partValid(p)) return false;
            }
        }
        return true;
    }

    @Override
    public TextureRegion[] icons(Block block){
        if(useTemplateDrawer && templateDrawer != null){
            TextureRegion[] ref = templateDrawer.icons(block);
            if(ref != null && ref.length > 0) return ref;
        }
        if(baseFrames.length == 0 || barrelFrames == null || barrelFrames.length == 0){
            return new TextureRegion[]{baseFrames.length == 0 ? Core.atlas.find("error") : baseFrames[0]};
        }
        if(top != null && top.found()) return new TextureRegion[]{baseFrames[0], barrelFrames[0], top};
        return new TextureRegion[]{baseFrames[0], barrelFrames[0]};
    }

    @Override
    public void drawPlan(Block block, BuildPlan plan, arc.util.Eachable<BuildPlan> list){
        boolean hasNewVisual = newVisual != null && newVisual.nodes != null && newVisual.nodes.length > 0;
        //Placement ghost must match the small build-menu icon after a turret
        //import / icon / size change. Vanilla Block.getPlanRegion() uses
        //fullIcon, and fullIcon is what applyCustomIcon() updates.
        if(hasNewVisual || WorkshopContent.hasCustomIcon(block)){
            TextureRegion icon = block.fullIcon != null && block.fullIcon.found()
                ? block.fullIcon : block.uiIcon;
            if(icon != null && icon.found()){
                float rot = block.rotate ? plan.rotation * 90f - 90f : 0f;
                //Icon placement preview must also follow the turret's size.
                //Fit the icon inside the block footprint (size * tilesize)
                //while preserving its aspect ratio.
                float footprint = Math.max(1, block.size) * tilesize;
                float iconScale = footprint / Math.max(1f, Math.max(icon.width, icon.height));
                Draw.rect(icon, plan.drawx(), plan.drawy(),
                    icon.width * iconScale, icon.height * iconScale, rot);
                return;
            }
        }
        if(useTemplateDrawer && templateDrawer != null){
            templateDrawer.drawPlan(block, plan, list);
            return;
        }
        if(baseFrames.length == 0 || barrelFrames == null || barrelFrames.length == 0) return;
        float rot = block.rotate ? plan.rotation * 90f - 90f : 0f;
        drawBase(plan.drawx() + visual.baseOffsetX, plan.drawy() + visual.baseOffsetY, 0);
        TextureRegion reg = barrelFrames[0];
        float s = barrelScaleFactor();
        Draw.rect(reg, plan.drawx() + visual.barrelOffsetX, plan.drawy() + visual.barrelOffsetY,
            reg.width * Draw.scl * s, reg.height * Draw.scl * s, rot);
    }

    @Override
    public void draw(Building build){
        boolean hasNewVisual = newVisual != null && newVisual.nodes != null && newVisual.nodes.length > 0;
        if(useTemplateDrawer && templateDrawer != null && templateRecoilSafe(build) && !hasNewVisual){
            //Unmodified turrets render with the template's own drawer: this keeps
            //multi-barrel alternating recoils, ammo parts and custom mod drawers exact.
            try{
                templateDrawer.draw(build);
                return;
            }catch(Throwable ignored){
                //A live-imported block may have failed its first init(); fall
                //through to the safe region renderer instead of crashing the
                //workshop preview on a missing template region.
            }
        }
        if((baseFrames.length == 0 || barrelFrames == null || barrelFrames.length == 0) && !hasNewVisual) return;
        Turret turret = (Turret)build.block;
        TurretBuild tb = (TurretBuild)build;
        boolean replaceTemplate = hasNewVisual && newVisual.replaceTemplate;
        if(!replaceTemplate){
            drawBase(build.x + visual.baseOffsetX, build.y + visual.baseOffsetY, baseFrameIndex(tb));
            Draw.color();
            Draw.z(turretLayer);
            drawTurret(turret, tb);
            if(heat != null) drawHeat(turret, tb);
        }else{
            Draw.z(turretLayer);
        }
        if(parts.size > 0){
            if(outline != null && outline.found()){
                Draw.z(turretLayer - 0.01f);
                Draw.rect(outline, build.x + tb.recoilOffset.x, build.y + tb.recoilOffset.y, tb.drawrot());
                Draw.z(turretLayer);
            }
            float progress = tb.progress();
            var params = DrawPart.params.set(build.warmup(), 1f - progress, 1f - progress,
                tb.heat, tb.curRecoil, tb.charge, tb.x + tb.recoilOffset.x, tb.y + tb.recoilOffset.y, tb.rotation);
            for(var part : parts){
                params.setRecoil(recoilOf(tb, part));
                part.draw(params);
            }
        }
        if(ammoParts.size > 0 && tb.getAmmoContent() != null){
            float progress = tb.progress();
            var params = DrawPart.params.set(build.warmup(), 1f - progress, 1f - progress,
                tb.heat, tb.curRecoil, tb.charge, tb.x + tb.recoilOffset.x, tb.y + tb.recoilOffset.y, tb.rotation);
            var list = ammoParts.get(tb.getAmmoContent());
                if(list != null){
                    for(var part : list){
                        params.setRecoil(recoilOf(tb, part));
                        part.draw(params);
                    }
                }
        }
        for(int i = extraLayers.size - 1; i >= 0; i--){
            drawLayer(extraLayers.get(i), build, turret, tb);
        }
        if(hasNewVisual){
            drawNewVisual(build, turret, tb);
        }
    }

    private void drawNewVisual(Building build, Turret turret, TurretBuild tb){
        try{
            TurretVisualData data = newVisual;
            if(data == null || data.nodes == null) return;
            float rootX = build.x + tb.recoilOffset.x;
            float rootY = build.y + tb.recoilOffset.y;
            float rootAngle = tb.drawrot();
            float max = data.maxTime();
            float time = max > 0.0001f ? (Time.time / 60f) % max : 0f;
            TurretVisualData.AnimState state = new TurretVisualData.AnimState();
            state.loopTime = time;
            state.warmup = Mathf.clamp(tb.warmup(), 0f, 1f);
            state.recoil = Mathf.clamp(tb.curRecoil, 0f, 1f);
            state.recoilSlots = tb.curRecoils;
            Draw.z(turretLayer + 0.001f);
            for(TurretVisualData.Node n : data.nodes){
                if(n != null && n.parent < 0){
                    boolean follow = n.followAim;
                    drawNewVisualNode(data, n, turret, tb,
                        follow ? rootX : build.x,
                        follow ? rootY : build.y,
                        follow ? rootAngle : 0f, state);
                }
            }
        }catch(Throwable ignored){
        }
    }

    private void drawNewVisualNode(TurretVisualData data, TurretVisualData.Node n,
                                   Turret turret, TurretBuild tb,
                                   float rootX, float rootY, float rootAngle, TurretVisualData.AnimState state){
        //Node coordinates / keyframes / texture offsets are stored in sprite
        //pixels (the same space as the preview), while the world uses Mindustry
        //world units (Draw.scl = 0.25 -> 4 pixels per world unit).  Evaluate the
        //hierarchy at a local zero origin and scale the resulting offsets here;
        //otherwise the preview and the placed turret differ by a factor of 4
        //and moving parts scatter far away from the base in game.
        float pxScale = Draw.scl;
        TurretVisualData.Transform subject = data.subjectOf(n, 0f, 0f, rootAngle, state);
        //Emission points are editor-only markers.  They still act as transform
        //parents for child layers, but must never draw as coloured circles on a
        //real turret in the world.
        if(!n.emitter && n.texture != null && !n.texture.isEmpty()){
            WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(n.texture, 1, 1);
            if(loaded != null && loaded.frames.length > 0){
                TurretVisualData.Transform tex = TurretVisualData.textureOf(subject, n);
                TextureRegion r = TurretVisualData.orientedRegion(n, loaded.frames[0]);
                float s = tex.scale * pxScale;
                if(n.liquid){
                    mindustry.type.Liquid liquid = null;
                    if(n.liquidName != null && !n.liquidName.isEmpty()){
                        liquid = content.liquid(n.liquidName);
                    }
                    if(liquid == null && tb.liquids != null) liquid = tb.liquids.current();
                    if(liquid != null && tb.liquids != null){
                        float fraction = Mathf.clamp(tb.liquids.get(liquid)
                            / Math.max(1f, turret.liquidCapacity)
                            * (n.liquidAlpha <= 0f ? 1f : n.liquidAlpha));
                        if(fraction > 0f){
                            Draw.color(liquid.color, fraction * liquid.color.a);
                            Draw.rect(r, rootX + tex.x * pxScale, rootY + tex.y * pxScale,
                                r.width * s, r.height * s, tex.angle);
                            Draw.color();
                        }
                    }
                }else{
                    Draw.rect(r, rootX + tex.x * pxScale, rootY + tex.y * pxScale,
                        r.width * s, r.height * s, tex.angle);
                }
            }
        }
        for(TurretVisualData.Node child : data.nodes){
            if(child != null && child.parent == n.id){
                drawNewVisualNode(data, child, turret, tb, rootX, rootY, rootAngle, state);
            }
        }
    }

    private boolean templateRecoilSafe(Building build){
        if(!(build instanceof TurretBuild tb)) return true;
        //The template DrawTurret indexes curRecoils directly by each part's recoilIndex.
        if(tb.curRecoils == null) return true;
        return templateMaxRecoilIndex < tb.curRecoils.length;
    }

    @Override
    public void drawLight(Building build){
        if(useTemplateDrawer && templateDrawer != null){
            templateDrawer.drawLight(build);
            return;
        }
        super.drawLight(build);
    }

    @Override
    public void getRegionsToOutline(Block block, Seq<TextureRegion> out){
        if(useTemplateDrawer && templateDrawer != null){
            templateDrawer.getRegionsToOutline(block, out);
            return;
        }
        super.getRegionsToOutline(block, out);
    }

    /** Template parts can reference more recoil slots than a blank custom turret allocates. */
    private static float recoilOf(TurretBuild tb, DrawPart part){
        if(part.recoilIndex >= 0 && tb.curRecoils != null && part.recoilIndex < tb.curRecoils.length){
            return tb.curRecoils[part.recoilIndex];
        }
        return tb.curRecoil;
    }



    private void drawLayer(LayerDraw layer, Building build, Turret block, TurretBuild tb){
        if(layer.frames == null || layer.frames.length == 0) return;
        int idx = layerFrameIndex(layer, tb);
        TextureRegion reg = layer.frames[Mathf.clamp(idx, 0, layer.frames.length - 1)];
        float s = layerScaleFactor(layer);
        if("barrel".equals(layer.target)){
            float ox = layer.offsetX, oy = layer.offsetY;
            if(ox != 0f || oy != 0f){
                Vec2 v = new Vec2(ox, oy).rotate(tb.drawrot());
                ox = v.x;
                oy = v.y;
            }
            float rx = 0f, ry = 0f;
            if(layer.recoilIndex >= 0 && tb.curRecoils != null && layer.recoilIndex < tb.curRecoils.length){
                //Alternating barrels: use this layer's own recoil slot instead of the whole-turret recoil.
                float rec = tb.curRecoils[layer.recoilIndex];
                float dist = Mathf.pow(rec, block.recoilPow) * block.recoil;
                rx = -Mathf.cosDeg(tb.rotation) * dist;
                ry = -Mathf.sinDeg(tb.rotation) * dist;
            }else{
                rx = tb.recoilOffset.x;
                ry = tb.recoilOffset.y;
            }
            Draw.rect(reg, build.x + rx + ox, build.y + ry + oy,
                reg.width * Draw.scl * s, reg.height * Draw.scl * s, tb.drawrot());
        }else if("liquid".equals(layer.target)){
            var liquid = tb.liquids == null ? null : tb.liquids.current();
            if(liquid != null){
                float amount = Mathf.clamp(tb.liquids.get(liquid) / Math.max(1f, block.liquidCapacity));
                if(amount >= 1f / 255f){
                    var color = liquid.color.write(Tmp.c1).a(1f);
                    Draw.color(color, amount * color.a);
                    Draw.rect(reg, build.x + tb.recoilOffset.x + layer.offsetX, build.y + tb.recoilOffset.y + layer.offsetY,
                        reg.width * Draw.scl * s, reg.height * Draw.scl * s, tb.drawrot());
                    Draw.color();
                }
            }
        }else{
            Draw.rect(reg, build.x + layer.offsetX, build.y + layer.offsetY,
                reg.width * Draw.scl * s, reg.height * Draw.scl * s, 0f);
        }
    }

    private int layerFrameIndex(LayerDraw layer, TurretBuild tb){
        int n = layer.frames.length;
        if(n <= 1) return 0;
        int idx;
        float speed = layer.animSpeed <= 0f ? 4f : layer.animSpeed;
        if(layer.fireSync){
            float w = tb.shootWarmup;
            if(w <= 0.001f){
                idx = (int)((Time.time / 60f) * speed) % n;
            }else{
                idx = Mathf.clamp((int)(w * n), 0, n - 1);
            }
        }else{
            idx = (int)((Time.time / 60f) * speed) % n;
        }
        if(!layer.loop) idx = Math.min(n - 1, idx);
        return idx;
    }

    private void drawBase(float x, float y, int frameIdx){
        if(baseFrames == null || baseFrames.length == 0) return;
        TextureRegion reg = baseFrames[Mathf.clamp(frameIdx, 0, baseFrames.length - 1)];
        float s = baseScaleFactor();
        if(Math.abs(visual.baseOffsetX) < 0.0001f && Math.abs(visual.baseOffsetY) < 0.0001f && Math.abs(s - 1f) < 0.0001f){
            Draw.rect(reg, x, y);
        }else{
            Draw.rect(reg, x, y, reg.width * Draw.scl * s, reg.height * Draw.scl * s, 0f);
        }
    }

    private float globalScaleFactor(){
        return visual == null || visual.scale <= 0.01f ? 1f : visual.scale;
    }

    private float baseScaleFactor(){
        float s = visual == null || visual.baseScale <= 0.01f ? 1f : visual.baseScale;
        return globalScaleFactor() * s;
    }

    private float barrelScaleFactor(){
        float s = visual == null || visual.barrelScale <= 0.01f ? 1f : visual.barrelScale;
        return globalScaleFactor() * s;
    }

    private float layerScaleFactor(LayerDraw layer){
        return globalScaleFactor() * (layer.scale <= 0.01f ? 1f : layer.scale);
    }

    private int baseFrameIndex(TurretBuild build){
        int n = baseFrames.length;
        if(n <= 1 || visual == null) return 0;
        int idx;
        float animSpeed = visual.baseAnimSpeed <= 0f ? 4f : visual.baseAnimSpeed;
        if(visual.baseFireSync){
            float w = build.shootWarmup;
            if(w <= 0.001f){
                idx = (int)((Time.time / 60f) * animSpeed) % n;
            }else{
                idx = Mathf.clamp((int)(w * n), 0, n - 1);
            }
        }else{
            idx = (int)((Time.time / 60f) * animSpeed) % n;
        }
        if(!visual.baseLoop) idx = Math.min(n - 1, idx);
        return idx;
    }

    private int frameIndex(TurretBuild build){
        int n = barrelFrames.length;
        if(n <= 1) return 0;
        int idx;
        float animSpeed = visual.animSpeed <= 0f ? 4f : visual.animSpeed;
        if(visual.fireSync){
            float w = build.shootWarmup;
            if(w <= 0.001f){
                idx = (int)((Time.time / 60f) * animSpeed) % n;
            }else{
                idx = Mathf.clamp((int)(w * n), 0, n - 1);
            }
        }else{
            idx = (int)((Time.time / 60f) * animSpeed) % n;
        }
        if(!visual.loop) idx = Math.min(n - 1, idx);
        return idx;
    }

    @Override
    public void drawTurret(Turret block, TurretBuild build){
        if(barrelFrames == null || barrelFrames.length == 0) return;
        TextureRegion reg = barrelFrames[Mathf.clamp(frameIndex(build), 0, barrelFrames.length - 1)];
        float ox = visual.barrelOffsetX, oy = visual.barrelOffsetY;
        if(ox != 0f || oy != 0f){
            Vec2 v = new Vec2(ox, oy).rotate(build.drawrot());
            ox = v.x;
            oy = v.y;
        }
        float s = barrelScaleFactor();
        Draw.rect(reg, build.x + build.recoilOffset.x + ox, build.y + build.recoilOffset.y + oy,
            reg.width * Draw.scl * s, reg.height * Draw.scl * s, build.drawrot());
        if(!customLiquid && liquid != null && liquid.found()){
            var toDraw = liquidDraw == null ? build.liquids.current() : liquidDraw;
            Drawf.liquid(liquid, build.x + build.recoilOffset.x, build.y + build.recoilOffset.y,
                build.liquids.get(toDraw) / block.liquidCapacity, toDraw.color.write(Tmp.c1).a(1f), build.drawrot());
        }
        if(top != null && top.found()){
            Draw.rect(top, build.x + build.recoilOffset.x, build.y + build.recoilOffset.y, build.drawrot());
        }
    }
}
