package dsh.planetforge;

import arc.Core;
import arc.audio.Sound;
import arc.graphics.Color;
import arc.graphics.Blending;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.TextureRegion;
import arc.math.Mathf;
import arc.scene.Element;
import arc.scene.ui.Label;
import arc.scene.ui.CheckBox;
import arc.scene.ui.TextField;
import arc.scene.ui.layout.Table;
import arc.scene.ui.layout.Scl;
import arc.struct.Seq;
import arc.scene.style.TextureRegionDrawable;
import arc.util.Align;
import arc.util.Time;
import arc.util.Tmp;
import mindustry.content.Blocks;
import mindustry.content.Fx;
import mindustry.ctype.Content;
import mindustry.entities.Effect;
import mindustry.gen.Icon;
import mindustry.gen.Building;
import mindustry.gen.Groups;
import mindustry.gen.Sounds;
import mindustry.graphics.Pal;
import mindustry.ui.Fonts;
import mindustry.ui.FileChooser;
import mindustry.ui.Styles;
import mindustry.world.Block;
import mindustry.world.blocks.production.BeamDrill;
import mindustry.world.blocks.production.BurstDrill;
import mindustry.world.blocks.production.Drill;
import mindustry.world.blocks.production.Pump;
import mindustry.world.blocks.production.SolidPump;
import mindustry.world.blocks.production.WallCrafter;

import static mindustry.Vars.*;
import java.lang.reflect.Field;

/**
 * Texture / animation editor for drills: a static base plus editable
 * idle / run / release phases, with a live preview of the same state machine
 * used by {@link WorkshopDrillRenderer}.
 */
public class DrillVisualEditor extends Table{
    private final Block owner;
    private final DrillVisualData data;
    private final Runnable onConfirm, onCancel;
    private DrillPreview preview;
    private boolean attemptedTemplateImport;

    public DrillVisualEditor(Block owner, DrillVisualData data, Runnable onConfirm, Runnable onCancel){
        this.owner = owner;
        this.data = data;
        this.onConfirm = onConfirm;
        this.onCancel = onCancel;
        build();
    }

    private void build(){
        top().left();
        clearChildren();
        if(!attemptedTemplateImport){
            attemptedTemplateImport = true;
            autoImportTemplate();
        }
        Table actions = new Table();
        actions.left();
        actions.button("添加贴图", Icon.add, this::addLayer).height(40f).width(104f).padRight(6f);
        add(actions).left().row();

        preview = new DrillPreview(data, WorkshopContent.drillMode(owner));
        Table previewWrap = new Table();
        previewWrap.background(Styles.black);
        previewWrap.add(preview).grow();
        float height = Core.graphics == null ? 720f : Core.graphics.getHeight() / Scl.scl(1f);
        add(previewWrap).growX().height(height < 600f ? 170f : 230f).padTop(5f).row();

        Table states = new Table();
        states.left();
        states.button("待机", () -> preview.show(0)).height(34f).padRight(4f);
        states.button("运行", () -> preview.show(1)).height(34f).padRight(4f);
        states.button("释放", () -> preview.show(2)).height(34f).padRight(4f);
        states.button("待机→运行→释放 循环", Icon.play, () -> preview.play()).height(34f).padLeft(4f);
        add(states).left().padTop(4f).row();
        add(hint("预览状态：待机（循环）→ 运行（循环，钻机 warmup>0）→ 停止后播放一次释放动画 → 待机。每阶段可导入一张 PNG 或横向帧序列精灵表。"))
            .left().growX().wrap().padTop(2f).row();

        sectionTitle("静态底座");
        addTextureHeader(data.baseTexture, () -> importTexture("base", value -> { data.baseTexture = value; }),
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
        addPhase("待机", "idle", "钻机未运行时循环播放；没有待机贴图时只显示底座。", data.idle, false);
        addPhase("运行", "run", "钻机运行时循环播放；可设置旋转速度来模拟钻头的持续转动。", data.run, true);
        addPhase("释放", "release", "停止运行后播放一次并回到待机；留空则用运行贴图减速旋转（如果运行贴图有旋转速度）。", data.release, true);

        sectionTitle("附加贴图（始终叠加）");
        if(data.layers == null || data.layers.length == 0){
            add(hint("还没有附加贴图。点击上方「添加贴图」导入 PNG；附加贴图会叠在底座和当前状态贴图之上，适合不旋转型钻机继续扩展贴图。"))
                .left().growX().wrap().row();
        }else{
            for(int i = 0; i < data.layers.length; i++){
                addLayerSection(i);
            }
        }
        add(hint("所有坐标都按贴图像素填写；1 格 = 32 贴图像素，游戏内自动按 Draw.scl 转换。")).left().growX().wrap().row();
    }

    private void addLayer(){
        FileChooser.open("png").title("选择附加贴图").submit(file -> Core.app.post(() -> {
            String saved = WorkshopVisual.importTexture(file,
                WorkshopContent.nameOf(owner) + "-drill-layer-" + System.currentTimeMillis());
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
        sectionTitle((layer.name == null || layer.name.isEmpty() ? "附加贴图 " + (index + 1) : layer.name));
        addTextureHeader(layer.texture, () -> importTexture("layer-" + index, value -> {
            layer.texture = value;
        }), () -> {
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
        r3.button("删除此贴图", Icon.cancel, () -> {
            DrillVisualData.Layer[] next = new DrillVisualData.Layer[data.layers.length - 1];
            int w = 0;
            for(int i = 0; i < data.layers.length; i++) if(i != index) next[w++] = data.layers[i];
            data.layers = next;
            rebuildSelf();
        }).height(34f).padLeft(6f);
        add(r3).left().growX().row();
        add().height(3f).row();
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

    private void addTextureHeader(String currentTexture, Runnable requestImport, Runnable clear){
        Table head = new Table();
        head.left();
        if(currentTexture != null && !currentTexture.isEmpty()){
            WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(currentTexture, 1, 1);
            if(loaded != null && loaded.frames.length > 0){
                head.image(new TextureRegionDrawable(loaded.frames[0])).size(34f).padRight(6f);
            }
        }
        head.button(currentTexture == null || currentTexture.isEmpty() ? "导入贴图" : "更换贴图", Icon.file, requestImport)
            .height(36f).padRight(4f);
        if(currentTexture != null && !currentTexture.isEmpty()){
            head.button("清除", Icon.cancel, clear).height(36f);
        }
        add(head).left().growX().row();
    }

    private void importTexture(String role, java.util.function.Consumer<String> setter){
        FileChooser.open("png").title("选择钻机贴图").submit(file -> Core.app.post(() -> {
            String saved = WorkshopVisual.importTexture(file,
                WorkshopContent.nameOf(owner) + "-drill-" + role + "-" + System.currentTimeMillis());
            if(saved == null){
                ui.showInfoFade("导入失败：" + (WorkshopContent.lastError == null ? "" : WorkshopContent.lastError));
                return;
            }
            setter.accept(saved);
            rebuildSelf();
        }));
    }

    private void rebuildSelf(){
        //A new preview instance restarts the state cycle; texture field values
        //and the draft data object are kept.
        build();
    }

    private void addPhase(String label, String role, String hintText, DrillVisualData.Phase phase, boolean showSpin){
        sectionTitle(label);
        addTextureHeader(phase.texture, () -> importTexture(role, value -> {
            phase.texture = value;
        }), () -> {
            phase.texture = "";
            rebuildSelf();
        });
        add(hint(hintText)).left().growX().wrap().row();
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
        if(showSpin){
            Table r3 = new Table();
            r3.left();
            addInput(r3, "旋转速度 °/秒", String.valueOf(phase.spinSpeed), 70f, s -> phase.spinSpeed = Float.parseFloat(s.trim()));
            add(r3).left().growX().row();
        }
        add().height(3f).row();
    }

    private void addInput(Table row, String label, String value, float width, java.util.function.Consumer<String> setter){
        row.add(new Label(label)).color(Color.lightGray).padRight(3f);
        TextField field = new TextField(value == null ? "" : value);
        field.setMaxLength(16);
        field.changed(() -> {
            try{
                setter.accept(field.getText());
            }catch(Throwable ignored){
            }
        });
        row.add(field).width(width).height(34f).padRight(8f);
    }

    private void autoImportTemplate(){
        Content template = WorkshopContent.templateOf(owner);
        if(template instanceof BurstDrill){
            //BurstDrill has no spinning rotator. Normalize old auto-imported
            //data too: a missing impact-drill-rotator used to become the
            //game's "oh no" error sprite and was spun at 180 deg/s.
            boolean badRotator = (data.idle != null && data.idle.texture != null && data.idle.texture.contains("rotator"))
                || (data.run != null && data.run.texture != null && data.run.texture.contains("rotator"));
            if(data.idle != null) data.idle.spinSpeed = 0f;
            if(data.run != null) data.run.spinSpeed = 0f;
            BurstDrill source = (BurstDrill)template;
            String prefix = WorkshopContent.nameOf(owner) + "-drill-";
            if(!data.hasAnyTexture() || badRotator){
                if(source.region != null && source.region.texture != null){
                    String base = WorkshopVisual.importAtlasRegion(source.region, prefix + "base");
                    if(base != null) data.baseTexture = base;
                }
                if(source.topRegion != null && source.topRegion.texture != null){
                    String top = WorkshopVisual.importAtlasRegion(source.topRegion, prefix + "top");
                    if(top != null){
                        data.idle.texture = top;
                        data.idle.frames = 1;
                        data.idle.columns = 1;
                        data.idle.fps = 8f;
                        data.run.texture = top;
                        data.run.frames = 1;
                        data.run.columns = 1;
                        data.run.fps = 8f;
                        data.idle.spinSpeed = 0f;
                        data.run.spinSpeed = 0f;
                        data.release.texture = "";
                    }
                }
            }
            importBurstExtras(source, prefix);
            return;
        }
        if(data.hasAnyTexture()) return;
        String prefix = WorkshopContent.nameOf(owner) + "-drill-";
        try{
            if(template instanceof Drill source){
                if(source.region != null && source.region.texture != null){
                    String base = WorkshopVisual.importAtlasRegion(source.region, prefix + "base");
                    if(base != null) data.baseTexture = base;
                }
                if(source.rotatorRegion != null && source.rotatorRegion.texture != null){
                    String rotator = WorkshopVisual.importAtlasRegion(source.rotatorRegion, prefix + "rotator");
                    if(rotator != null){
                        data.idle.texture = rotator;
                        data.idle.frames = 1;
                        data.idle.columns = 1;
                        data.idle.fps = 8f;
                        data.run.texture = rotator;
                        data.run.frames = 1;
                        data.run.columns = 1;
                        data.run.fps = 8f;
                        data.run.spinSpeed = 180f;
                        //No separate release texture: the renderer reuses the run
                        //texture and spins it down over 0.45 s.
                        data.release.texture = "";
                    }
                }
            }else if(template instanceof BeamDrill source){
                //BeamDrill (plasma-bore / laser drill family) has a static
                //region plus an optional top overlay instead of a rotator.
                //A plasma-bore clone has no whirling sprite; use the base as
                //the static base and (when present) the top as a subtle
                //running overlay so the new phase pages can still be tested.
                if(source.region != null && source.region.texture != null){
                    String base = WorkshopVisual.importAtlasRegion(source.region, prefix + "base");
                    if(base != null) data.baseTexture = base;
                }
                if(source.topRegion != null && source.topRegion.texture != null){
                    String top = WorkshopVisual.importAtlasRegion(source.topRegion, prefix + "top");
                    if(top != null){
                        data.idle.texture = top;
                        data.run.texture = top;
                        //Wall-facing laser/bore textures stay static: these
                        //machines cut walls with a beam, not a spinning head.
                        data.run.spinSpeed = 0f;
                        data.idle.spinSpeed = 0f;
                        data.release.texture = "";
                    }
                }
            }else if(template instanceof WallCrafter source){
                if(source.region != null && source.region.texture != null){
                    String base = WorkshopVisual.importAtlasRegion(source.region, prefix + "base");
                    if(base != null) data.baseTexture = base;
                }
                if(source.rotatorRegion != null && source.rotatorRegion.texture != null){
                    String rot = WorkshopVisual.importAtlasRegion(source.rotatorRegion, prefix + "rotator");
                    if(rot != null){
                        data.idle.texture = rot;
                        data.run.texture = rot;
                        data.idle.spinSpeed = 0f;
                        data.run.spinSpeed = 0f;
                        data.release.texture = "";
                    }
                }
            }else if(template instanceof SolidPump source){
                if(source.region != null && source.region.texture != null){
                    String base = WorkshopVisual.importAtlasRegion(source.region, prefix + "base");
                    if(base != null) data.baseTexture = base;
                }
                if(source.rotatorRegion != null && source.rotatorRegion.texture != null){
                    String rot = WorkshopVisual.importAtlasRegion(source.rotatorRegion, prefix + "rotator");
                    if(rot != null){
                        data.idle.texture = rot;
                        data.run.texture = rot;
                        data.run.spinSpeed = 180f;
                        data.release.texture = "";
                    }
                }
            }else if(template instanceof Pump source){
                if(source.region != null && source.region.texture != null){
                    String base = WorkshopVisual.importAtlasRegion(source.region, prefix + "base");
                    if(base != null) data.baseTexture = base;
                }
            }
        }catch(Throwable t){
            arc.util.Log.err("[dsh-planet] workshop: drill template visual import failed", t);
        }
    }

    private boolean hasBurstExtras(){
        if(data.layers == null) return false;
        for(DrillVisualData.Layer layer : data.layers){
            if(layer != null && layer.name != null && layer.name.startsWith("冲击")) return true;
        }
        return false;
    }

    private void importBurstExtras(BurstDrill source, String prefix){
        if(hasBurstExtras()) return;
        Seq<DrillVisualData.Layer> extras = new Seq<>();
        importExtra(source.topInvertRegion, prefix + "top-invert", "冲击顶部反转", false, extras);
        importExtra(source.arrowRegion, prefix + "arrow", "冲击箭头", false, extras);
        importExtra(source.arrowBlurRegion, prefix + "arrow-blur", "冲击箭头模糊", true, extras);
        importExtra(source.glowRegion, prefix + "glow", "冲击发光", true, extras);
        if(extras.size == 0) return;
        DrillVisualData.Layer[] old = data.layers == null ? new DrillVisualData.Layer[0] : data.layers;
        DrillVisualData.Layer[] next = new DrillVisualData.Layer[old.length + extras.size];
        System.arraycopy(old, 0, next, 0, old.length);
        for(int i = 0; i < extras.size; i++) next[old.length + i] = extras.get(i);
        data.layers = next;
    }

    private void importExtra(TextureRegion region, String desiredName, String label, boolean additive,
                             Seq<DrillVisualData.Layer> out){
        if(region == null || region.texture == null) return;
        String saved = WorkshopVisual.importAtlasRegion(region, desiredName);
        if(saved == null) return;
        DrillVisualData.Layer layer = new DrillVisualData.Layer();
        layer.name = label;
        layer.texture = saved;
        layer.frames = 1;
        layer.columns = 1;
        layer.fps = 8f;
        layer.scale = 1f;
        layer.additive = additive;
        out.add(layer);
    }

    /** Live preview of the same idle / run / release logic used in the world. */
    private class DrillPreview extends Element{
        private final DrillVisualData data;
        private final String mode;
        private boolean playing = true;
        private int manualPhase = 0;
        private int autoPhase = 0;
        private float phaseTime = 0f;
        private float spin = 0f;
        private final Effect updateEffect;
        private final Effect drillEffect;
        private final float updateEffectChance;
        private final float drillEffectChance;
        private final float drillEffectRnd;
        private final Sound ambientSound;
        private final Sound drillSound;
        private final float ambientSoundVolume;
        private final float drillSoundVolume;
        private final float drillSoundPitchRand;
        private final Seq<ActiveEffect> activeEffects = new Seq<>();
        private float ambientTimer;
        private int previousPhase = -1;
        private final BurstDrill burst;
        private float burstProgress;
        private float burstSmooth;
        private float burstInvert;
        private final float burstDrillTime;

        private class ActiveEffect{
            Effect effect;
            Color color;
            float time, lifetime, x, y;
            int id = 1;
        }

        DrillPreview(DrillVisualData data, String mode){
            this.data = data;
            this.mode = mode == null ? WorkshopContent.DRILL_MODE_GROUND : mode;
            this.burst = WorkshopContent.templateOf(owner) instanceof BurstDrill b ? b : null;
            float effectiveTime = burst == null ? 1f : Math.max(1f, burst.drillTime);
            float effectiveSpeed = 1f;
            if(burst != null){
                try{
                    for(Building building : Groups.build){
                        if(building != null && building.block == owner
                            && building instanceof BurstDrill.BurstDrillBuild drillBuild
                            && drillBuild.dominantItem != null){
                            effectiveTime = Math.max(1f, burst.getDrillTime(drillBuild.dominantItem));
                            float boost = Mathf.lerp(1f, burst.liquidBoostIntensity, building.optionalEfficiency);
                            effectiveSpeed = Math.max(0.05f, building.efficiency * boost);
                            break;
                        }
                    }
                }catch(Throwable ignored){
                }
            }
            this.burstDrillTime = Math.max(1f, effectiveTime / effectiveSpeed);
            updateEffect = effectField("updateEffect");
            drillEffect = effectField("drillEffect");
            updateEffectChance = floatField("updateEffectChance", 0.02f);
            drillEffectChance = floatField("drillEffectChance", 0.02f);
            drillEffectRnd = floatField("drillEffectRnd", 3f);
            ambientSound = soundField("ambientSound");
            drillSound = soundField("drillSound");
            ambientSoundVolume = floatField("ambientSoundVolume", 0.3f);
            drillSoundVolume = floatField("drillSoundVolume", 0.6f);
            drillSoundPitchRand = floatField("drillSoundPitchRand", 0.1f);
        }

        private Effect effectField(String name){
            Field f = WorkshopProps.findField(owner.getClass(), name);
            Object v = f == null ? null : WorkshopProps.get(f, owner);
            return v instanceof Effect e && e != Fx.none ? e : null;
        }

        private Sound soundField(String name){
            Field f = WorkshopProps.findField(owner.getClass(), name);
            Object v = f == null ? null : WorkshopProps.get(f, owner);
            return v instanceof Sound s && s != Sounds.none ? s : null;
        }

        private float floatField(String name, float fallback){
            Field f = WorkshopProps.findField(owner.getClass(), name);
            Object v = f == null ? null : WorkshopProps.get(f, owner);
            return v instanceof Number n ? n.floatValue() : fallback;
        }

        private void spawnEffect(Effect effect, Color color, float range){
            if(effect == null) return;
            ActiveEffect fx = new ActiveEffect();
            fx.effect = effect;
            fx.color = color;
            fx.x = Mathf.range(range);
            fx.y = Mathf.range(range);
            fx.lifetime = Math.max(1f, effect.lifetime);
            activeEffects.add(fx);
        }

        private void playSound(Sound sound, float volume, float pitch){
            if(sound == null) return;
            try{
                sound.play(Math.max(0.05f, volume), Math.max(0.05f, pitch), 0f,
                    false, true, control.sound.uiBus);
            }catch(Throwable ignored){
            }
        }

        void show(int phase){
            playing = false;
            manualPhase = Mathf.clamp(phase, 0, 2);
            phaseTime = 0f;
            spin = 0f;
        }

        void play(){
            playing = true;
            autoPhase = 0;
            phaseTime = 0f;
            spin = 0f;
        }

        @Override
        public void act(float delta){
            super.act(delta);
            int phase = playing ? autoPhase : manualPhase;
            float limit = phase == 0 ? 1.1f
                : phase == 1 ? (burst != null ? Math.max(2.2f, burstDrillTime / 60f) : 2.2f)
                : releasePlayDuration();
            if(playing){
                phaseTime += delta;
                if(phaseTime >= limit){
                    phaseTime = 0f;
                    autoPhase = (autoPhase + 1) % 3;
                    spin = 0f;
                    phase = autoPhase;
                }
            }
            DrillVisualData.Phase ph = phase(phase);
            if(ph != null && phase != 0){
                float factor = 1f;
                if(phase == 2 && hasTexture(data.release)){
                    factor = 1f - 0.75f * Mathf.clamp(phaseTime / Math.max(0.05f, limit));
                }
                spin += ph.spinSpeed * factor * delta;
            }
            if(phase == 0) spin = 0f;
            updateBurstSim(delta, phase);
            previousPhase = phase;
        }

        private void updateBurstSim(float delta, int phase){
            if(burst == null) return;
            float drillTime = burstDrillTime;
            if(phase == 1){
                burstProgress += delta * 60f;
                if(burstProgress >= drillTime){
                    burstProgress %= drillTime;
                    burstInvert = 1f;
                }
            }
            burstSmooth = Mathf.lerpDelta(burstSmooth,
                burstProgress / Math.max(1f, drillTime - 20f), 0.1f);
            if(phase != 2){
                burstInvert = Mathf.approachDelta(burstInvert, 0f,
                    delta * 60f / Math.max(1f, burst.invertedTime));
            }
        }

        private void updateEffects(float delta, int phase, float limit){
            if(phase == 1 && updateEffect != null && updateEffectChance > 0f
                && Mathf.chance(delta * 60f * Math.max(0.05f, updateEffectChance))){
                spawnEffect(updateEffect, Color.white, 10f);
            }
            if(phase == 1){
                ambientTimer += delta;
                if(ambientTimer >= 0.9f){
                    ambientTimer = 0f;
                    playSound(ambientSound, ambientSoundVolume, 1f);
                }
            }else{
                ambientTimer = 0.5f;
            }
            if(phase == 2 && previousPhase != 2){
                if(drillEffect != null){
                    spawnEffect(drillEffect, Pal.accent, Math.max(4f, drillEffectRnd * 4f + 4f));
                }
                playSound(drillSound, drillSoundVolume, 1f + Mathf.range(drillSoundPitchRand));
            }
            for(int i = activeEffects.size - 1; i >= 0; i--){
                ActiveEffect fx = activeEffects.get(i);
                fx.time += delta;
                if(fx.time >= fx.lifetime) activeEffects.remove(i);
            }
        }

        private float releasePlayDuration(){
            if(hasTexture(data.release)) return Math.max(0.15f, data.releaseDuration());
            if(hasTexture(data.run) && data.run.spinSpeed != 0f) return 0.45f;
            return 0.45f;
        }

        private static boolean hasTexture(DrillVisualData.Phase phase){
            return phase != null && phase.texture != null && !phase.texture.isEmpty();
        }

        private DrillVisualData.Phase phase(int index){
            if(index == 1) return data.run;
            if(index == 2) return hasTexture(data.release) ? data.release : data.run;
            if(index == 0) return data.idle;
            return null;
        }

        @Override
        public void draw(){
            if(data == null || !data.hasAnyTexture()){
                Fonts.outline.draw("尚无贴图，请在下方导入", x + width * 0.5f, y + height * 0.5f, Color.gray, 0.85f, false, Align.center);
                return;
            }
            int phaseIndex = playing ? autoPhase : manualPhase;
            DrillVisualData.Phase phase = phase(phaseIndex);
            //Find the largest texture to pick a stable fit scale that doesn't
            //jump while switching phases.
            float maxDim = 64f;
            maxDim = Math.max(maxDim, textureDim(data.baseTexture, 1, 1));
            maxDim = Math.max(maxDim, textureDim(data.idle.texture, data.idle.frames, data.idle.columns));
            maxDim = Math.max(maxDim, textureDim(data.run.texture, data.run.frames, data.run.columns));
            maxDim = Math.max(maxDim, textureDim(data.release.texture, data.release.frames, data.release.columns));
            if(data.layers != null){
                for(DrillVisualData.Layer layer : data.layers){
                    if(layer != null) maxDim = Math.max(maxDim, textureDim(layer.texture, layer.frames, layer.columns));
                }
            }
            maxDim = Math.max(maxDim, textureDim(phase == null ? "" : phase.texture,
                phase == null ? 1 : phase.frames, phase == null ? 1 : phase.columns));
            float fit = Math.min(width * 0.82f, height * 0.78f) / Math.max(1f, maxDim);
            float cx = x + width * 0.5f, cy = y + height * 0.5f;
            Draw.color();
            drawLayer(data.baseTexture, 1, 1, 0, data.baseOffsetX, data.baseOffsetY, data.baseScale, fit, cx, cy, 0f);
            if(phase != null && hasTexture(phase)){
                int frames = Math.max(1, phase.frames);
                float fps = Math.max(0.1f, phase.fps);
                int frame = phaseIndex == 2 && !playing && manualPhase == 2
                    ? Mathf.clamp((int)(0.5f * frames), 0, frames - 1)
                    : (phaseIndex == 2 ? Mathf.clamp((int)(phaseTime / Math.max(0.05f, releasePlayDuration()) * frames), 0, frames - 1)
                        : (int)Mathf.mod((Time.time / 60f) * fps, frames));
                drawLayer(phase.texture, frames, Math.max(1, phase.columns), frame,
                    phase.offsetX, phase.offsetY, phase.scale, fit, cx, cy, phaseIndex == 0 ? 0f : spin);
            }
            if(data.layers != null){
                for(DrillVisualData.Layer layer : data.layers){
                    if(layer == null || !hasTexture(layer)) continue;
                    if(burst != null && layer.name != null && layer.name.startsWith("冲击")) continue;
                    int frames = Math.max(1, layer.frames);
                    int frame = (int)Mathf.mod((Time.time / 60f) * Math.max(0.1f, layer.fps), frames);
                    float rotation = (Time.time / 60f) * layer.spinSpeed;
                    drawLayer(layer.texture, frames, Math.max(1, layer.columns), frame,
                        layer.offsetX, layer.offsetY, layer.scale, fit, cx, cy, rotation, layer.additive);
                }
            }
            if(burst != null){
                drawBurstOverlay(burst, cx, cy, fit, phaseIndex, phaseTime);
            }
            Draw.reset();
            String label = phaseIndex == 0 ? "待机" : phaseIndex == 1 ? "运行" : "释放";
            Fonts.outline.draw("预览：" + label, x + 8f, y + height - 18f, Color.lightGray, 0.72f, false, Align.left);
            String modeLabel = WorkshopContent.DRILL_MODE_WALL.equals(mode) ? "对墙 · 默认朝右 →"
                : WorkshopContent.DRILL_MODE_PUMP.equals(mode) ? "抽水模式" : "对地 · 检测地面";
            Fonts.outline.draw(modeLabel, x + width - 8f, y + height - 18f, Color.lightGray, 0.72f, false, Align.right);
        }

        private void drawBurstOverlay(BurstDrill burst, float cx, float cy, float fit, int phaseIndex, float phaseTime){
            //Manual「运行」state keeps phaseTime frozen; use real animation time
            //so the arrow / glow overlay still animates when inspecting it.
            float fract = burstSmooth;
            if(burst.arrowRegion != null && burst.arrowRegion.found()){
                //BurstDrill stores arrowSpacing / arrowOffset in WORLD units,
                //while preview draws textures in sprite pixels: 1 world unit =
                //1 / Draw.scl texture pixels, and 1 texture pixel = fit UI units.
                float worldToUi = fit / Math.max(0.0001f, Draw.scl);
                for(int i = 0; i < 4; i++){
                    for(int j = 0; j < burst.arrows; j++){
                        float arrowFract = burst.arrows - 1 - j;
                        float a = Mathf.clamp(fract * burst.arrows - arrowFract);
                        Tmp.v1.trns(i * 90 + 45, j * burst.arrowSpacing + burst.arrowOffset);
                        float ax = cx + Tmp.v1.x * worldToUi;
                        float ay = cy + Tmp.v1.y * worldToUi;
                        Draw.color(burst.baseArrowColor, burst.arrowColor, a);
                        Draw.rect(burst.arrowRegion, ax, ay,
                            burst.arrowRegion.width * fit, burst.arrowRegion.height * fit, i * 90);
                        Draw.color(burst.arrowColor);
                        if(burst.arrowBlurRegion != null && burst.arrowBlurRegion.found()){
                            Draw.blend(Blending.additive);
                            Draw.alpha(Mathf.pow(a, 10f));
                            Draw.rect(burst.arrowBlurRegion, ax, ay,
                                burst.arrowBlurRegion.width * fit, burst.arrowBlurRegion.height * fit, i * 90);
                            Draw.blend(Blending.normal);
                        }
                    }
                }
            }
            Draw.color();
            if(burst.glowRegion != null && burst.glowRegion.found()){
                Draw.blend(Blending.additive);
                Draw.alpha(Mathf.pow(fract, 3f) * burst.glowColor.a);
                Draw.color(burst.glowColor);
                Draw.rect(burst.glowRegion, cx, cy, burst.glowRegion.width * fit, burst.glowRegion.height * fit);
                Draw.blend(Blending.normal);
            }
            Draw.reset();
        }

        private static float textureDim(String file, int frames, int columns){
            if(file == null || file.isEmpty()) return 0f;
            WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(file, Math.max(1, frames), Math.max(1, columns));
            if(loaded == null || loaded.frames.length == 0) return 0f;
            return Math.max(loaded.frames[0].width, loaded.frames[0].height);
        }

        private static void drawLayer(String file, int frames, int columns, int frame, float offsetX, float offsetY,
                                      float scale, float fit, float cx, float cy, float rotation){
            drawLayer(file, frames, columns, frame, offsetX, offsetY, scale, fit, cx, cy, rotation, false);
        }

        private static void drawLayer(String file, int frames, int columns, int frame, float offsetX, float offsetY,
                                      float scale, float fit, float cx, float cy, float rotation, boolean additive){
            if(file == null || file.isEmpty()) return;
            WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(file, Math.max(1, frames), Math.max(1, columns));
            if(loaded == null || loaded.frames.length == 0) return;
            TextureRegion region = loaded.frames[Mathf.clamp(frame, 0, loaded.frames.length - 1)];
            Draw.blend(additive ? Blending.additive : Blending.normal);
            Draw.rect(region, cx + offsetX * fit, cy + offsetY * fit,
                region.width * scale * fit, region.height * scale * fit, rotation);
            Draw.blend(Blending.normal);
        }
    }
}
