package dsh.planetforge;

import arc.graphics.Blending;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.TextureRegion;
import arc.math.Mathf;
import arc.util.Eachable;
import arc.util.Time;
import mindustry.entities.units.BuildPlan;
import mindustry.gen.Building;
import mindustry.world.Block;
import mindustry.world.draw.DrawBlock;

/**
 * Generator animation overlay.  It is appended after the original drawer so
 * imported generators (turbine, impact reactor, etc.) keep their original
 * animation while custom generator textures can be layered on top.
 */
public class WorkshopGeneratorOverlayDrawer extends DrawBlock{
    @Override
    public void drawPlan(Block block, BuildPlan plan, Eachable<BuildPlan> list){
        block.drawDefaultPlanRegion(plan, list);
    }

    @Override
    public TextureRegion[] icons(Block block){
        return new TextureRegion[]{block.region};
    }

    @Override
    public void draw(Building build){
        if(build == null || build.block == null) return;
        DrillVisualData data = WorkshopContent.generatorVisualData(build.block, false);
        if(data == null || !data.hasAnyTexture()) return;
        boolean active = build.warmup() > 0.05f;
        float progress = build.totalProgress();
        float scl = Draw.scl;
        float x = build.x, y = build.y;
        if(!data.baseTop) drawBase(data, x, y, scl);
        //Original generator drawers draw DrawWarmupRegion before the rotating
        //parts. Keep the same order so additive warmup does not tint only one
        //side of the turbine / cap.
        if(data.layers != null){
            for(DrillVisualData.Layer layer : data.layers){
                if(layer != null && layer.name != null && layer.name.contains("Warmup")){
                    drawExtraLayer(build, x, y, layer, scl);
                }
            }
        }
        DrillVisualData.Phase phase = active ? data.run : data.idle;
        if(!active && (phase == null || phase.texture == null || phase.texture.isEmpty())
            && data.run != null && data.run.texture != null && !data.run.texture.isEmpty()){
            //Idle DrawRegion in the template still renders (frozen at the last
            //totalProgress angle). Old auto-import only filled run; fall back
            //to it so both turbine pairs stay visible while idle.
            phase = data.run;
        }
        if(phase != null && phase.texture != null && !phase.texture.isEmpty()){
            int frames = Math.max(1, phase.frames);
            int frame = (int)Mathf.mod((progress / 60f) * Math.max(0.1f, phase.fps), frames);
            float rotation = (progress / 60f) * phase.spinSpeed;
            drawLayer(x, y, phase.texture, frames, Math.max(1, phase.columns),
                phase.offsetX, phase.offsetY, phase.scale, frame, rotation, scl, false,
                phase.color, 1f);
        }
        if(data.layers != null){
            for(DrillVisualData.Layer layer : data.layers){
                if(layer != null && layer.name != null && layer.name.contains("Warmup")) continue;
                drawExtraLayer(build, x, y, layer, scl);
            }
        }
        if(data.baseTop) drawBase(data, x, y, scl);
        Draw.reset();
    }

    private static void drawBase(DrillVisualData data, float x, float y, float scl){
        drawLayer(x, y, data.baseTexture, 1, 1, data.baseOffsetX, data.baseOffsetY,
            data.baseScale, 0, 0f, scl, false, "", 1f);
    }

    private static void drawExtraLayer(Building build, float x, float y,
                                       DrillVisualData.Layer layer, float scl){
        if(layer == null || layer.texture == null || layer.texture.isEmpty()) return;
        float progress = build == null ? 0f : build.totalProgress();
        int frames = Math.max(1, layer.frames);
        int frame = (int)Mathf.mod((progress / 60f) * Math.max(0.1f, layer.fps), frames);
        float rotation = (progress / 60f) * layer.spinSpeed;
        boolean liquidLayer = layer.liquid
            || (layer.name != null && layer.name.startsWith("DrawLiquidRegion."));
        if(liquidLayer){
            drawLiquidLayer(build, x, y, layer.texture, frames, Math.max(1, layer.columns),
                layer.offsetX, layer.offsetY, layer.scale, frame, rotation, scl,
                layer.liquidName, layer.liquidAlpha);
            return;
        }
        boolean warmupLayer = layer.name != null && layer.name.contains("Warmup");
        String tint = layer.color;
        if((tint == null || tint.isEmpty()) && warmupLayer) tint = "ff9b59";
        float alpha = 1f;
        if(warmupLayer){
            float w = Math.max(0f, Math.min(1f, build.warmup()));
            float sinMag = layer.warmupSinMag <= 0f ? 0.6f : Math.min(1f, layer.warmupSinMag);
            float sinScl = layer.warmupSinScl <= 0f ? 8f : layer.warmupSinScl;
            alpha = Math.max(0f, Math.min(1f,
                w * (1f - sinMag) + Mathf.absin(Time.time, sinScl, sinMag) * w));
        }else{
            alpha = layer.alpha <= 0f ? 1f : layer.alpha;
            if(layer.pulseMag > 0f){
                float pulseScl = layer.pulseScl <= 0f ? 8f : layer.pulseScl;
                alpha += Mathf.absin(Time.time, pulseScl, layer.pulseMag);
            }
            if(layer.warmupAlpha) alpha *= Math.max(0f, Math.min(1f, build.warmup()));
            alpha = Math.max(0f, Math.min(1f, alpha));
        }
        drawLayer(x, y, layer.texture, frames, Math.max(1, layer.columns),
            layer.offsetX, layer.offsetY, layer.scale, frame, rotation, scl,
            warmupLayer ? false : layer.additive,
            tint, alpha);
    }

    private static void drawLayer(float x, float y, String file, int frames, int columns,
                                  float offsetX, float offsetY, float scale, int frame,
                                  float rotation, float scl, boolean additive,
                                  String colorHex, float alpha){
        if(file == null || file.isEmpty()) return;
        WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(file, frames, columns);
        if(loaded == null || loaded.frames.length == 0) return;
        TextureRegion region = loaded.frames[Mathf.clamp(frame, 0, loaded.frames.length - 1)];
        Draw.blend(additive ? Blending.additive : Blending.normal);
        Color tint = Color.white;
        if(colorHex != null && !colorHex.isEmpty()){
            try{
                tint = Color.valueOf(colorHex);
            }catch(Throwable ignored){
            }
        }
        Draw.color(tint.r, tint.g, tint.b, tint.a * alpha);
        Draw.rect(region, x + offsetX * scl, y + offsetY * scl,
            region.width * scale * scl, region.height * scale * scl, rotation);
        Draw.color();
        Draw.blend(Blending.normal);
    }

    private static void drawLiquidLayer(Building build, float x, float y, String file,
                                        int frames, int columns, float offsetX, float offsetY,
                                        float scale, int frame, float rotation, float scl,
                                        String liquidName, float liquidAlpha){
        if(build == null || build.liquids == null || build.block == null) return;
        mindustry.type.Liquid liquid = null;
        if(liquidName != null && !liquidName.isEmpty()){
            mindustry.ctype.Content found = WorkshopContent.findContent(
                WorkshopContent.KIND_LIQUID, liquidName);
            if(found instanceof mindustry.type.Liquid l) liquid = l;
        }
        if(liquid == null) liquid = build.liquids.current();
        if(liquid == null) return;
        float capacity = Math.max(1f, build.block.liquidCapacity);
        float fraction = Mathf.clamp(build.liquids.get(liquid) / capacity
            * (liquidAlpha <= 0f ? 1f : liquidAlpha));
        if(fraction <= 0f) return;
        WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(file, frames, columns);
        if(loaded == null || loaded.frames.length == 0) return;
        TextureRegion region = loaded.frames[Mathf.clamp(frame, 0, loaded.frames.length - 1)];
        Draw.blend(Blending.normal);
        Draw.color(liquid.color, fraction * liquid.color.a);
        Draw.rect(region, x + offsetX * scl, y + offsetY * scl,
            region.width * scale * scl, region.height * scale * scl, rotation);
        Draw.color();
        Draw.blend(Blending.normal);
    }
}
