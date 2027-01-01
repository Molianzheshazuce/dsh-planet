package dsh.planetforge;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.Blending;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.TextureRegion;
import arc.math.Mathf;
import arc.scene.Element;
import arc.scene.event.Touchable;
import arc.scene.style.TextureRegionDrawable;
import arc.scene.ui.CheckBox;
import arc.scene.ui.Label;
import arc.scene.ui.layout.Table;
import arc.util.Align;
import arc.util.Time;
import mindustry.gen.Icon;
import mindustry.graphics.Pal;
import mindustry.ui.FileChooser;
import mindustry.ui.Fonts;
import mindustry.ui.Styles;
import mindustry.world.Block;
import mindustry.world.draw.DrawBlock;
import mindustry.world.draw.DrawBlurSpin;
import mindustry.world.draw.DrawLiquidRegion;
import mindustry.world.draw.DrawWarmupRegion;
import mindustry.world.draw.DrawMulti;
import mindustry.world.draw.DrawPlasma;
import mindustry.world.draw.DrawRegion;

import java.util.function.Consumer;
import java.lang.reflect.Field;

import static mindustry.Vars.*;

/** Drill-style layered generator animation editor (base / idle / run / always-on layers). */
public class GeneratorVisualEditor extends Table{
    private final Block owner;
    private final DrillVisualData data;
    private Preview preview = new Preview();
    private boolean previewRunning = false;
    private boolean attemptedTemplateImport = false;

    public GeneratorVisualEditor(Block owner, DrillVisualData data){
        this.owner = owner;
        this.data = data == null ? new DrillVisualData() : data;
        build();
    }

    private void build(){
        clearChildren();
        top().left();
        if(!attemptedTemplateImport){
            attemptedTemplateImport = true;
            autoImportTemplate();
        }
        add(new Label("发电机贴图动画")).color(Pal.accent).left().growX().row();
        add(hint("像钻机一样：静态底座 + 待机 / 运行阶段 + 始终叠加的附加贴图。支持帧序列、列数、帧率、偏移、缩放和旋转速度。"))
            .left().growX().wrap().padBottom(3f).row();
        Table actions = new Table();
        actions.left();
        actions.button("添加贴图", Icon.add, this::addLayer).height(38f).width(120f);
        add(actions).left().row();

        Table previewWrap = new Table();
        previewWrap.background(Styles.black);
        preview = new Preview();
        previewWrap.add(preview).grow();
        add(previewWrap).growX().height(180f).padTop(4f).row();
        Table states = new Table();
        states.left();
        states.button("待机", () -> {
            previewRunning = false;
        }).height(34f).padRight(4f);
        states.button("运行", () -> {
            previewRunning = true;
        }).height(34f).padRight(4f);
        add(states).left().padTop(3f).row();

        sectionTitle("静态底座");
        addTextureHeader(data.baseTexture, () -> importTexture("base", value -> data.baseTexture = value),
            () -> {
                data.baseTexture = "";
                rebuildSelf();
            });
        Table baseFields = new Table();
        baseFields.left();
        addInput(baseFields, "偏移X", String.valueOf(data.baseOffsetX), 58f, s -> data.baseOffsetX = Float.parseFloat(s.trim()));
        addInput(baseFields, "偏移Y", String.valueOf(data.baseOffsetY), 58f, s -> data.baseOffsetY = Float.parseFloat(s.trim()));
        addInput(baseFields, "缩放", String.valueOf(data.baseScale), 58f, s -> data.baseScale = Math.max(0.05f, Float.parseFloat(s.trim())));
        add(baseFields).left().growX().padBottom(4f).row();

        sectionTitle("状态贴图（帧序列）");
        addPhase("待机", data.idle, false);
        addPhase("运行", data.run, true);

        sectionTitle("附加贴图（始终叠加）");
        if(data.layers == null || data.layers.length == 0){
            add(hint("还没有附加贴图。点击上方「添加贴图」导入 PNG。"))
                .left().growX().wrap().row();
        }else{
            for(int i = 0; i < data.layers.length; i++) addLayerSection(i);
        }
        add(hint("坐标为贴图像素单位；游戏内按 Draw.scl 转换为世界单位。预览会自动缩放以适配窗口。"))
            .left().growX().wrap().padTop(4f).row();
    }

    /** Fill an empty visual from the imported template drawer, drill-editor style. */
    private void autoImportTemplate(){
        mindustry.ctype.Content template = WorkshopContent.templateOf(owner);
        Block sourceBlock = template instanceof Block tb ? tb : null;
        if(sourceBlock == null){
            WorkshopContent.Def def = WorkshopContent.defOf(owner);
            if(def != null && def.template != null && !def.template.isEmpty()){
                mindustry.ctype.Content fallback = WorkshopContent.findContent(WorkshopContent.kindOf(owner), def.template);
                if(fallback instanceof Block fb) sourceBlock = fb;
            }
        }
        if(sourceBlock == null && owner != null) sourceBlock = owner;
        normalizeDrawerLayerColors(sourceBlock == null ? null : WorkshopContent.drawerOf(sourceBlock), data);
        boolean hasPhase = (data.idle != null && data.idle.texture != null && !data.idle.texture.isEmpty())
            || (data.run != null && data.run.texture != null && !data.run.texture.isEmpty());
        boolean hasLayers = data.layers != null && data.layers.length > 0;
        //Migrate 1.47.54–1.47.75 auto-imported turbine-condenser data:
        //run was rotator region + always-on "blur" layer, which made the
        //inactive/original turbine look washed out / whitish.
        normalizeBlurSpinData(data);
        normalizeIdleFromRun(data);
        hasPhase = (data.idle != null && data.idle.texture != null && !data.idle.texture.isEmpty())
            || (data.run != null && data.run.texture != null && !data.run.texture.isEmpty());
        hasLayers = data.layers != null && data.layers.length > 0;
        //Older 1.47.54 data may contain only a base texture; fill its missing
        //drawer animation too. Do not re-import over an already complete visual.
        if(data.hasAnyTexture() && (hasPhase || hasLayers)) return;
        DrawBlock drawer = sourceBlock == null ? null : WorkshopContent.drawerOf(sourceBlock);
        String prefix = WorkshopContent.nameOf(owner) + "-gen-";
        if((data.baseTexture == null || data.baseTexture.isEmpty())
            && sourceBlock != null && sourceBlock.region != null && sourceBlock.region.found()){
            String base = WorkshopVisual.importAtlasRegion(sourceBlock.region, prefix + "base");
            if(base != null) data.baseTexture = base;
        }
        int[] runCount = {0};
        int[] layerCount = {0};
        if(drawer != null) collectDrawer(drawer, prefix, runCount, layerCount);
        //Fallback: the custom copy's drawer has the same template regions
        //copied by refreshTemplateRegions().
        if(runCount[0] == 0 && layerCount[0] == 0 && sourceBlock != owner){
            DrawBlock ownDrawer = WorkshopContent.drawerOf(owner);
            if(ownDrawer != null && ownDrawer != drawer){
                collectDrawer(ownDrawer, prefix, runCount, layerCount);
            }
        }
    }

    private void collectDrawer(DrawBlock drawer, String prefix, int[] runCount, int[] layerCount){
        if(drawer == null) return;
        if(drawer instanceof DrawMulti multi && multi.drawers != null){
            for(DrawBlock part : multi.drawers) collectDrawer(part, prefix, runCount, layerCount);
            return;
        }
        if(drawer instanceof DrawRegion regionDraw){
            if(regionDraw.region == null || !regionDraw.region.found()) return;
            boolean rotating = Math.abs(regionDraw.rotateSpeed) > 0.0001f
                || (regionDraw.suffix != null && regionDraw.suffix.contains("turbine"));
            if(rotating && runCount[0] == 0){
                String file = WorkshopVisual.importAtlasRegion(regionDraw.region, prefix + "run");
                if(file != null){
                    String color = regionDraw.color == null ? "" : WorkshopProps.colorHex(regionDraw.color, true);
                    data.run.texture = file;
                    data.run.frames = 1;
                    data.run.columns = 1;
                    data.run.fps = 8f;
                    data.run.spinSpeed = regionDraw.rotateSpeed * 60f;
                    data.run.offsetX = regionDraw.x * 4f;
                    data.run.offsetY = regionDraw.y * 4f;
                    data.run.color = color;
                    //DrawRegion is still drawn while idle (its rotation just
                    //stops because totalProgress() freezes). Keep an idle copy
                    //so imported steam generators show both static turbine
                    //pairs instead of only the extra layer pair.
                    if(data.idle.texture == null || data.idle.texture.isEmpty()){
                        data.idle.texture = data.run.texture;
                        data.idle.frames = data.run.frames;
                        data.idle.columns = data.run.columns;
                        data.idle.fps = data.run.fps;
                        data.idle.offsetX = data.run.offsetX;
                        data.idle.offsetY = data.run.offsetY;
                        data.idle.scale = data.run.scale;
                        data.idle.spinSpeed = data.run.spinSpeed;
                        data.idle.color = data.run.color;
                    }
                    runCount[0]++;
                }
            }else{
                String file = WorkshopVisual.importAtlasRegion(regionDraw.region,
                    prefix + "layer-" + layerCount[0]);
                if(file != null){
                    DrillVisualData.Layer layer = new DrillVisualData.Layer();
                    layer.name = regionDraw.suffix == null || regionDraw.suffix.isEmpty()
                        ? "drawer " + layerCount[0] : regionDraw.suffix;
                    layer.texture = file;
                    layer.spinSpeed = regionDraw.rotateSpeed * 60f;
                    layer.offsetX = regionDraw.x * 4f;
                    layer.offsetY = regionDraw.y * 4f;
                    layer.color = regionDraw.color == null ? "" : WorkshopProps.colorHex(regionDraw.color, true);
                    appendLayer(layer);
                    layerCount[0]++;
                }
            }
        }else if(drawer instanceof DrawBlurSpin spin){
            //DrawBlurSpin is a two-state sprite: crisp region before warmup
            //passes blurThresh, blurRegion after. Map region -> idle and
            //blurRegion -> run; do not draw both as simultaneous layers.
            if(spin.region != null && spin.region.found()){
                String file = WorkshopVisual.importAtlasRegion(spin.region, prefix + "idle");
                if(file != null){
                    data.idle.texture = file;
                    data.idle.frames = 1;
                    data.idle.columns = 1;
                    data.idle.fps = 8f;
                    data.idle.spinSpeed = spin.rotateSpeed * 60f;
                    data.idle.offsetX = spin.x * 4f;
                    data.idle.offsetY = spin.y * 4f;
                }
            }
            if(spin.blurRegion != null && spin.blurRegion.found()){
                String file = WorkshopVisual.importAtlasRegion(spin.blurRegion, prefix + "run");
                if(file != null){
                    data.run.texture = file;
                    data.run.frames = 1;
                    data.run.columns = 1;
                    data.run.fps = 8f;
                    data.run.spinSpeed = spin.rotateSpeed * 60f;
                    data.run.offsetX = spin.x * 4f;
                    data.run.offsetY = spin.y * 4f;
                    runCount[0]++;
                }
            }
        }else if(drawer instanceof DrawLiquidRegion liquidDrawer){
            if(liquidDrawer.liquid != null && liquidDrawer.liquid.found()){
                String file = WorkshopVisual.importAtlasRegion(liquidDrawer.liquid, prefix + "liquid");
                if(file != null){
                    DrillVisualData.Layer layer = new DrillVisualData.Layer();
                    layer.name = "liquid";
                    layer.texture = file;
                    layer.liquid = true;
                    layer.liquidName = liquidDrawer.drawLiquid == null ? "" : liquidDrawer.drawLiquid.name;
                    layer.liquidAlpha = liquidDrawer.alpha;
                    appendLayer(layer);
                    layerCount[0]++;
                }
            }
        }else if(drawer instanceof DrawPlasma plasma && plasma.regions != null){
            int plasmaCount = Math.max(1, plasma.regions.length);
            for(int i = 0; i < plasma.regions.length; i++){
                if(plasma.regions[i] == null || !plasma.regions[i].found()) continue;
                String file = WorkshopVisual.importAtlasRegion(plasma.regions[i],
                    prefix + "plasma-" + i);
                if(file == null) continue;
                DrillVisualData.Layer layer = new DrillVisualData.Layer();
                layer.name = "plasma " + (i + 1);
                layer.texture = file;
                layer.frames = 1;
                layer.columns = 1;
                layer.fps = 8f;
                layer.spinSpeed = (12f + i * 6f) * 60f;
                layer.additive = true;
                Color col = plasma.plasma1.cpy().lerp(plasma.plasma2, i / (float)plasmaCount);
                layer.color = WorkshopProps.colorHex(col, true);
                layer.alpha = 0.3f;
                layer.pulseMag = 0.3f + i * 0.05f;
                layer.pulseScl = 2f + i * 2f;
                layer.warmupAlpha = true;
                appendLayer(layer);
            }
            if(plasma.top != null && plasma.top.found()){
                String file = WorkshopVisual.importAtlasRegion(plasma.top, prefix + "plasma-top");
                if(file != null){
                    DrillVisualData.Layer layer = new DrillVisualData.Layer();
                    layer.name = "plasma top";
                    layer.texture = file;
                    layer.additive = true;
                    appendLayer(layer);
                }
            }
        }else{
            //Fallback for other drawer types (DrawWarmupRegion, DrawGlowRegion,
            //DrawFlame, DrawFade, DrawSoftParticles, DrawFrames, ...): export
            //every direct TextureRegion / TextureRegion[] field as an extra layer.
            String simple = drawer.getClass().getSimpleName();
            //DrawWarmupRegion is normally alpha-blended (not additive). Marking
            //it additive made the active warmup glow far too bright / white.
            boolean additive = simple.contains("Glow") || simple.contains("Flame");
            String drawerColor = "";
            for(Field cf : WorkshopProps.allPublicFields(drawer.getClass())){
                if(Color.class.isAssignableFrom(cf.getType())){
                    Object cv = WorkshopProps.get(cf, drawer);
                    if(cv instanceof Color c){
                        drawerColor = WorkshopProps.colorHex(c, true);
                        break;
                    }
                }
            }
            for(Field f : WorkshopProps.allPublicFields(drawer.getClass())){
                try{
                    f.setAccessible(true);
                    Object value = f.get(drawer);
                    if(value instanceof TextureRegion region){
                        if(!region.found()) continue;
                        String file = WorkshopVisual.importAtlasRegion(region,
                            prefix + "generic-" + layerCount[0]);
                        if(file == null) continue;
                        DrillVisualData.Layer layer = new DrillVisualData.Layer();
                        layer.name = simple + "." + f.getName();
                        layer.texture = file;
                        layer.additive = additive;
                        layer.color = drawerColor;
                        if(drawer instanceof DrawWarmupRegion warm){
                            layer.warmupSinMag = warm.sinMag;
                            layer.warmupSinScl = warm.sinScl;
                        }
                        appendLayer(layer);
                        layerCount[0]++;
                    }else if(value instanceof TextureRegion[] regions){
                        for(int i = 0; i < regions.length; i++){
                            TextureRegion region = regions[i];
                            if(region == null || !region.found()) continue;
                            String file = WorkshopVisual.importAtlasRegion(region,
                                prefix + "generic-" + layerCount[0]);
                            if(file == null) continue;
                            DrillVisualData.Layer layer = new DrillVisualData.Layer();
                            layer.name = simple + "." + f.getName() + "[" + i + "]";
                            layer.texture = file;
                            layer.additive = additive;
                            layer.color = drawerColor;
                            if(drawer instanceof DrawWarmupRegion warm){
                                layer.warmupSinMag = warm.sinMag;
                                layer.warmupSinScl = warm.sinScl;
                            }
                            appendLayer(layer);
                            layerCount[0]++;
                        }
                    }
                }catch(Throwable ignored){
                }
            }
        }
    }

    private void appendLayer(DrillVisualData.Layer layer){
        DrillVisualData.Layer[] next = new DrillVisualData.Layer[(data.layers == null ? 0 : data.layers.length) + 1];
        if(data.layers != null) System.arraycopy(data.layers, 0, next, 0, data.layers.length);
        next[next.length - 1] = layer;
        data.layers = next;
    }

    private static void normalizeDrawerLayerColors(DrawBlock drawer, DrillVisualData data){
        if(drawer == null || data == null || data.layers == null) return;
        for(DrillVisualData.Layer layer : data.layers){
            if(layer == null || layer.color != null && !layer.color.isEmpty()) continue;
            String color = drawerColorForLayerName(drawer, layer.name);
            if(color != null && !color.isEmpty()) layer.color = color;
        }
    }

    private static String drawerColorForLayerName(DrawBlock drawer, String layerName){
        if(drawer == null || layerName == null) return "";
        if(drawer instanceof DrawMulti multi && multi.drawers != null){
            for(DrawBlock part : multi.drawers){
                String color = drawerColorForLayerName(part, layerName);
                if(color != null && !color.isEmpty()) return color;
            }
        }
        String simple = drawer.getClass().getSimpleName();
        if(layerName.startsWith(simple + ".")){
            for(String fieldName : new String[]{"color", "flameColor"}){
                Field cf = WorkshopProps.findField(drawer.getClass(), fieldName);
                if(cf != null && Color.class.isAssignableFrom(cf.getType())){
                    Object cv = WorkshopProps.get(cf, drawer);
                    if(cv instanceof Color c) return WorkshopProps.colorHex(c, true);
                }
            }
        }
        if(drawer instanceof DrawRegion region && region.color != null
            && (layerName.equals(region.suffix) || layerName.equals("drawer"))){
            return WorkshopProps.colorHex(region.color, true);
        }
        return "";
    }

    private static void normalizeBlurSpinData(DrillVisualData data){
        if(data == null || data.run == null || data.run.texture == null || data.run.texture.isEmpty()
            || data.layers == null || data.layers.length == 0) return;
        int blurIndex = -1;
        for(int i = 0; i < data.layers.length; i++){
            DrillVisualData.Layer layer = data.layers[i];
            if(layer != null && "blur".equals(layer.name)
                && layer.texture != null && !layer.texture.isEmpty()){
                blurIndex = i;
                break;
            }
        }
        if(blurIndex < 0) return;
        DrillVisualData.Layer blur = data.layers[blurIndex];
        //Old data: run = crisp rotator, blur layer = blurRegion.
        if(data.idle.texture == null || data.idle.texture.isEmpty()){
            data.idle.texture = data.run.texture;
            data.idle.frames = data.run.frames;
            data.idle.columns = data.run.columns;
            data.idle.fps = data.run.fps;
            data.idle.offsetX = data.run.offsetX;
            data.idle.offsetY = data.run.offsetY;
            data.idle.scale = data.run.scale;
            data.idle.spinSpeed = data.run.spinSpeed;
        }
        data.run.texture = blur.texture;
        data.run.frames = blur.frames;
        data.run.columns = blur.columns;
        data.run.fps = blur.fps;
        data.run.offsetX = blur.offsetX;
        data.run.offsetY = blur.offsetY;
        data.run.scale = blur.scale;
        data.run.spinSpeed = blur.spinSpeed;
        DrillVisualData.Layer[] next = new DrillVisualData.Layer[data.layers.length - 1];
        int w = 0;
        for(int i = 0; i < data.layers.length; i++) if(i != blurIndex) next[w++] = data.layers[i];
        data.layers = next;
    }

    private static void normalizeIdleFromRun(DrillVisualData data){
        if(data == null || data.run == null || data.run.texture == null || data.run.texture.isEmpty()
            || (data.idle.texture != null && !data.idle.texture.isEmpty())
            || data.layers == null) return;
        boolean hasTurbineLayer = false;
        for(DrillVisualData.Layer layer : data.layers){
            if(layer != null && layer.name != null && layer.name.contains("turbine")){
                hasTurbineLayer = true;
                break;
            }
        }
        if(!hasTurbineLayer) return;
        data.idle.texture = data.run.texture;
        data.idle.frames = data.run.frames;
        data.idle.columns = data.run.columns;
        data.idle.fps = data.run.fps;
        data.idle.offsetX = data.run.offsetX;
        data.idle.offsetY = data.run.offsetY;
        data.idle.scale = data.run.scale;
        data.idle.spinSpeed = data.run.spinSpeed;
        data.idle.color = data.run.color;
    }

    private void rebuildSelf(){
        build();
    }

    private void sectionTitle(String text){
        add(new Label(text)).color(Pal.accent).left().padTop(5f).row();
    }

    private Label hint(String text){
        Label label = new Label(text);
        label.setColor(Color.lightGray);
        label.setWrap(true);
        try{
            label.setFontScale(0.86f);
        }catch(Throwable ignored){
        }
        return label;
    }

    private void addPhase(String title, DrillVisualData.Phase phase, boolean spin){
        sectionTitle(title);
        String role = phase == data.idle ? "idle" : "run";
        addTextureHeader(phase.texture, () -> importTexture(role, value -> phase.texture = value), () -> {
            clearPhase(phase);
            rebuildSelf();
        });
        Table r1 = new Table();
        r1.left();
        addInput(r1, "帧数", String.valueOf(phase.frames), 54f, s -> phase.frames = Math.max(1, Integer.parseInt(s.trim())));
        addInput(r1, "列数", String.valueOf(phase.columns), 54f, s -> phase.columns = Math.max(1, Integer.parseInt(s.trim())));
        addInput(r1, "帧率", String.valueOf(phase.fps), 54f, s -> phase.fps = Math.max(0.1f, Float.parseFloat(s.trim())));
        add(r1).left().growX().row();
        Table r2 = new Table();
        r2.left();
        addInput(r2, "偏移X", String.valueOf(phase.offsetX), 54f, s -> phase.offsetX = Float.parseFloat(s.trim()));
        addInput(r2, "偏移Y", String.valueOf(phase.offsetY), 54f, s -> phase.offsetY = Float.parseFloat(s.trim()));
        addInput(r2, "缩放", String.valueOf(phase.scale), 54f, s -> phase.scale = Math.max(0.05f, Float.parseFloat(s.trim())));
        add(r2).left().growX().row();
        if(spin){
            Table r3 = new Table();
            r3.left();
            addInput(r3, "旋转速度 °/秒", String.valueOf(phase.spinSpeed), 70f, s -> phase.spinSpeed = Float.parseFloat(s.trim()));
            add(r3).left().growX().row();
        }
        add().height(3f).row();
    }

    private void addLayer(){
        FileChooser.open("png").title("选择附加贴图").submit(file -> Core.app.post(() -> {
            String saved = WorkshopVisual.importTexture(file,
                WorkshopContent.nameOf(owner) + "-generator-layer-" + System.currentTimeMillis());
            if(saved == null){
                ui.showInfoFade("导入失败：" + (WorkshopContent.lastError == null ? "" : WorkshopContent.lastError));
                return;
            }
            DrillVisualData.Layer layer = new DrillVisualData.Layer();
            layer.name = "贴图 " + ((data.layers == null ? 0 : data.layers.length) + 1);
            layer.texture = saved;
            layer.frames = 1;
            layer.columns = 1;
            layer.fps = 8f;
            layer.scale = 1f;
            DrillVisualData.Layer[] next = new DrillVisualData.Layer[(data.layers == null ? 0 : data.layers.length) + 1];
            if(data.layers != null) System.arraycopy(data.layers, 0, next, 0, data.layers.length);
            next[next.length - 1] = layer;
            data.layers = next;
            rebuildSelf();
        }));
    }

    private void addLayerSection(int index){
        if(data.layers == null || index < 0 || index >= data.layers.length) return;
        if(data.layers[index] == null) data.layers[index] = new DrillVisualData.Layer();
        final DrillVisualData.Layer layer = data.layers[index];
        sectionTitle(layer.name == null || layer.name.isEmpty() ? "附加贴图 " + (index + 1) : layer.name);
        addTextureHeader(layer.texture, () -> importTexture("layer-" + index, value -> layer.texture = value), () -> {
            layer.texture = "";
            rebuildSelf();
        });
        Table r1 = new Table();
        r1.left();
        addInput(r1, "帧数", String.valueOf(layer.frames), 54f, s -> layer.frames = Math.max(1, Integer.parseInt(s.trim())));
        addInput(r1, "列数", String.valueOf(layer.columns), 54f, s -> layer.columns = Math.max(1, Integer.parseInt(s.trim())));
        addInput(r1, "帧率", String.valueOf(layer.fps), 54f, s -> layer.fps = Math.max(0.1f, Float.parseFloat(s.trim())));
        add(r1).left().growX().row();
        Table r2 = new Table();
        r2.left();
        addInput(r2, "偏移X", String.valueOf(layer.offsetX), 54f, s -> layer.offsetX = Float.parseFloat(s.trim()));
        addInput(r2, "偏移Y", String.valueOf(layer.offsetY), 54f, s -> layer.offsetY = Float.parseFloat(s.trim()));
        addInput(r2, "缩放", String.valueOf(layer.scale), 54f, s -> layer.scale = Math.max(0.05f, Float.parseFloat(s.trim())));
        add(r2).left().growX().row();
        Table r3 = new Table();
        r3.left();
        addInput(r3, "旋转速度 °/秒", String.valueOf(layer.spinSpeed), 70f, s -> layer.spinSpeed = Float.parseFloat(s.trim()));
        CheckBox additive = new CheckBox("叠加发光");
        additive.setChecked(layer.additive);
        additive.changed(() -> layer.additive = additive.isChecked());
        r3.add(additive).padLeft(6f);
        r3.button("移除此贴图", Icon.cancel, () -> {
            DrillVisualData.Layer[] next = new DrillVisualData.Layer[data.layers.length - 1];
            int w = 0;
            for(int i = 0; i < data.layers.length; i++) if(i != index) next[w++] = data.layers[i];
            data.layers = next;
            rebuildSelf();
        }).height(34f).padLeft(6f);
        add(r3).left().growX().row();
        add().height(3f).row();
    }

    private void addTextureHeader(String current, Runnable requestImport, Runnable clear){
        Table head = new Table();
        head.left();
        if(current != null && !current.isEmpty()){
            WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(current, 1, 1);
            if(loaded != null && loaded.frames.length > 0){
                head.image(new TextureRegionDrawable(loaded.frames[0])).size(34f).padRight(6f);
            }
        }
        head.button(current == null || current.isEmpty() ? "导入贴图" : "更换贴图", Icon.file, requestImport)
            .height(36f).padRight(4f);
        if(current != null && !current.isEmpty()){
            head.button("清除", Icon.cancel, clear).height(36f);
        }
        add(head).left().growX().row();
    }

    private void importTexture(String role, Consumer<String> setter){
        FileChooser.open("png").title("选择发电机贴图").submit(file -> Core.app.post(() -> {
            String saved = WorkshopVisual.importTexture(file,
                WorkshopContent.nameOf(owner) + "-generator-" + role + "-" + System.currentTimeMillis());
            if(saved == null){
                ui.showInfoFade("导入失败：" + (WorkshopContent.lastError == null ? "" : WorkshopContent.lastError));
                return;
            }
            setter.accept(saved);
            rebuildSelf();
        }));
    }

    private void addInput(Table row, String label, String value, float width, Consumer<String> setter){
        row.add(new Label(label)).color(Color.lightGray).padLeft(4f);
        arc.scene.ui.TextField field = new arc.scene.ui.TextField(value == null ? "" : value);
        field.setMaxLength(16);
        field.changed(() -> {
            try{
                setter.accept(field.getText());
            }catch(Throwable ignored){
            }
        });
        row.add(field).width(width).padRight(4f);
    }

    private static void clearPhase(DrillVisualData.Phase phase){
        if(phase == null) return;
        phase.texture = "";
        phase.frames = 1;
        phase.columns = 1;
        phase.fps = 8f;
        phase.offsetX = 0f;
        phase.offsetY = 0f;
        phase.scale = 1f;
        phase.spinSpeed = 0f;
    }

    private class Preview extends Element{
        private Preview(){
            touchable = Touchable.disabled;
        }

        @Override
        public void draw(){
            Draw.color(Color.black);
            Draw.rect("white", x + width * 0.5f, y + height * 0.5f, width, height);
            Draw.reset();
            float maxDim = 64f;
            if(data.baseTexture != null && !data.baseTexture.isEmpty()){
                WorkshopVisual.Loaded base = WorkshopVisual.loadTexture(data.baseTexture, 1, 1);
                if(base != null && base.frames.length > 0){
                    maxDim = Math.max(maxDim, Math.max(base.frames[0].width, base.frames[0].height)
                        * Math.max(0.05f, data.baseScale));
                }
            }
            for(DrillVisualData.Phase p : new DrillVisualData.Phase[]{data.idle, data.run}){
                if(p != null && p.texture != null && !p.texture.isEmpty()){
                    WorkshopVisual.Loaded l = WorkshopVisual.loadTexture(p.texture, 1, 1);
                    if(l != null && l.frames.length > 0) maxDim = Math.max(maxDim, Math.max(l.frames[0].width, l.frames[0].height) * Math.max(0.05f, p.scale));
                }
            }
            if(data.layers != null){
                for(DrillVisualData.Layer layer : data.layers){
                    if(layer == null || layer.texture == null || layer.texture.isEmpty()) continue;
                    WorkshopVisual.Loaded l = WorkshopVisual.loadTexture(layer.texture, 1, 1);
                    if(l != null && l.frames.length > 0) maxDim = Math.max(maxDim, Math.max(l.frames[0].width, l.frames[0].height) * Math.max(0.05f, layer.scale));
                }
            }
            float fit = Math.min(width * 0.7f, height * 0.75f) / Math.max(1f, maxDim * Draw.scl);
            float scl = Draw.scl * fit;
            float cx = x + width * 0.5f, cy = y + height * 0.5f;
            boolean running = previewRunning;
            float warmup = running ? 1f : 0f;
            float progress = running ? Time.time : 0f;
            if(!data.baseTop) drawBase(cx, cy, scl);
            if(data.layers != null){
                for(DrillVisualData.Layer layer : data.layers){
                    if(layer != null && layer.name != null && layer.name.contains("Warmup")){
                        drawExtraLayer(cx, cy, layer, scl, progress, warmup);
                    }
                }
            }
            DrillVisualData.Phase phase = running ? data.run : data.idle;
            if(!running && (phase == null || phase.texture == null || phase.texture.isEmpty())
                && data.run != null && data.run.texture != null && !data.run.texture.isEmpty()){
                phase = data.run;
            }
            if(phase != null && phase.texture != null && !phase.texture.isEmpty()){
                int frames = Math.max(1, phase.frames);
                int frame = (int)Mathf.mod((progress / 60f) * Math.max(0.1f, phase.fps), frames);
                drawLayer(cx, cy, phase.texture, frames, Math.max(1, phase.columns),
                    phase.offsetX, phase.offsetY, phase.scale, frame,
                    (progress / 60f) * phase.spinSpeed, scl, false, phase.color, 1f);
            }
            if(data.layers != null){
                for(DrillVisualData.Layer layer : data.layers){
                    if(layer != null && layer.name != null && layer.name.contains("Warmup")) continue;
                    drawExtraLayer(cx, cy, layer, scl, progress, warmup);
                }
            }
            if(data.baseTop) drawBase(cx, cy, scl);
            Draw.reset();
            String text = previewRunning ? "预览 · 运行" : "预览 · 待机";
            Fonts.outline.draw(text, x + width * 0.5f, y + 14f, Color.lightGray, 0.72f, false, Align.center);
        }

        private void drawBase(float cx, float cy, float scl){
            drawLayer(cx, cy, data.baseTexture, 1, 1, data.baseOffsetX, data.baseOffsetY,
                data.baseScale, 0, 0f, scl, false, "", 1f);
        }

        private void drawExtraLayer(float cx, float cy, DrillVisualData.Layer layer, float scl,
                                    float progress, float warmup){
            if(layer == null || layer.texture == null || layer.texture.isEmpty()) return;
            int frames = Math.max(1, layer.frames);
            int frame = (int)Mathf.mod((progress / 60f) * Math.max(0.1f, layer.fps), frames);
            boolean liquidLayer = layer.liquid
                || (layer.name != null && layer.name.startsWith("DrawLiquidRegion."));
            if(liquidLayer){
                drawLayer(cx, cy, layer.texture, frames, Math.max(1, layer.columns),
                    layer.offsetX, layer.offsetY, layer.scale, frame,
                    (progress / 60f) * layer.spinSpeed, scl, false,
                    WorkshopProps.colorHex(mindustry.content.Liquids.water.color, true),
                    0.75f * layer.liquidAlpha);
                return;
            }
            boolean warmupLayer = layer.name != null && layer.name.contains("Warmup");
            float alpha;
            if(warmupLayer){
                float sinMag = layer.warmupSinMag <= 0f ? 0.6f : Math.min(1f, layer.warmupSinMag);
                float sinScl = layer.warmupSinScl <= 0f ? 8f : layer.warmupSinScl;
                alpha = warmup * (1f - sinMag)
                    + Mathf.absin(Time.time, sinScl, sinMag) * warmup;
            }else{
                alpha = layer.alpha <= 0f ? 1f : layer.alpha;
                if(layer.pulseMag > 0f){
                    float pulseScl = layer.pulseScl <= 0f ? 8f : layer.pulseScl;
                    alpha += Mathf.absin(Time.time, pulseScl, layer.pulseMag);
                }
                if(layer.warmupAlpha) alpha *= warmup;
            }
            alpha = Math.max(0f, Math.min(1f, alpha));
            String tint = layer.color;
            if((tint == null || tint.isEmpty()) && warmupLayer) tint = "ff9b59";
            drawLayer(cx, cy, layer.texture, frames, Math.max(1, layer.columns),
                layer.offsetX, layer.offsetY, layer.scale, frame,
                (progress / 60f) * layer.spinSpeed, scl,
                warmupLayer ? false : layer.additive, tint, alpha);
        }

        private void drawLayer(float cx, float cy, String file, int frames, int columns,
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
            Draw.rect(region, cx + offsetX * scl, cy + offsetY * scl,
                region.width * scale * scl, region.height * scale * scl, rotation);
            Draw.color();
            Draw.blend(Blending.normal);
        }
    }
}
