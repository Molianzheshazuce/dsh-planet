package dsh.planetforge;

import arc.Core;
import arc.func.Cons;
import arc.graphics.Color;
import arc.graphics.g2d.TextureRegion;
import arc.math.Mathf;
import arc.scene.Group;
import arc.scene.event.Touchable;
import arc.scene.style.Drawable;
import arc.scene.style.TextureRegionDrawable;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.content.Liquids;
import mindustry.ctype.Content;
import mindustry.ctype.MappableContent;
import mindustry.ctype.UnlockableContent;
import mindustry.entities.bullet.BulletType;
import mindustry.gen.Icon;
import mindustry.gen.Tex;
import mindustry.graphics.Pal;
import mindustry.ui.Styles;
import mindustry.ui.dialogs.BaseDialog;
import mindustry.world.Block;
import mindustry.world.blocks.defense.turrets.Turret;
import mindustry.type.UnitType;
import mindustry.type.Weapon;

import java.util.Locale;

import static mindustry.Vars.*;

/**
 * Embedded firing simulation for workshop content.
 *
 * Rendered in a black viewport inside the workshop dialog.  Ammo and coolant
 * can be changed from the controls outside the viewport; the content itself is
 * never mutated by the simulation.
 */
public class WorkshopTurretSim extends Table{
    private static final float DEFAULT_WINDOW_WIDTH = 400f;
    private static final float MIN_WINDOW_WIDTH = 240f;
    private static final float MAX_WINDOW_WIDTH = 1600f;
    private static final float WINDOW_ASPECT = 0.625f;

    private final Content content;
    private final @Nullable WorkshopContent.Visual visual;
    private final SimViewport viewport;
    private final Cell<SimViewport> viewportCell;
    private final Table windowTable;
    private final float maxWindowWidth;
    private float windowWidth;
    private @Nullable MappableContent selectedAmmo;
    private @Nullable MappableContent selectedCoolant;
    private final Table controls = new Table();
    private boolean firing = true;
    private float viewTiles = 8f;
    private float maxViewTiles = 12f;
    private float viewStep = 1f;
    private @Nullable Label sizeLabel;

    public WorkshopTurretSim(Content content, @Nullable WorkshopContent.Visual visual){
        this(content, visual, 0f);
    }

    public WorkshopTurretSim(Content content, @Nullable WorkshopContent.Visual visual, float availableWidth){
        this.content = content;
        this.visual = visual;
        this.maxWindowWidth = maxWindowWidth(availableWidth);
        float saved = WorkshopContent.store == null ? 0f : WorkshopContent.store.simWindowWidth;
        this.windowWidth = Mathf.clamp(saved > 0f ? saved : DEFAULT_WINDOW_WIDTH, MIN_WINDOW_WIDTH, maxWindowWidth);
        background(Styles.grayPanelDark);
        margin(8f);
        top().left();

        Seq<MappableContent> ammoList = ammoCandidates(content);
        if(ammoList.size > 0) selectedAmmo = ammoList.first();
        selectedCoolant = Liquids.water;

        viewport = new SimViewport(content, visual);
        if(content instanceof Turret t){
            maxViewTiles = Math.max(6f, t.range / tilesize * 1.2f);
            viewTiles = Math.min(8f, maxViewTiles);
            viewStep = Math.max(1f, maxViewTiles / 20f);
            viewport.setViewTiles(viewTiles);
        }

        Table window = new Table();
        this.windowTable = window;
        if(Blocks.space != null && Blocks.space.region != null){
            window.background(new TextureRegionDrawable(Blocks.space.region));
        }else{
            window.background(Styles.black);
        }
        viewport.setSize(windowWidth, windowWidth * WINDOW_ASPECT);
        viewportCell = window.add(viewport).size(windowWidth, windowWidth * WINDOW_ASPECT).pad(4f);
        Table side = new Table();
        side.top().left();
        CheckBox lightSwitch = new CheckBox("光效");
        lightSwitch.setChecked(true);
        lightSwitch.changed(() -> viewport.setLight(lightSwitch.isChecked()));
        side.add(lightSwitch).left().row();
        if(content instanceof Turret){
            side.add(new Label("窗口大小")).left().padTop(4f).row();
            Table sizeRow = new Table();
            sizeRow.add(smallButton("−", () -> adjustView(-viewStep))).size(32f).padRight(3f);
            sizeLabel = new Label(viewText());
            sizeRow.add(sizeLabel).width(52f);
            sizeRow.add(smallButton("+", () -> adjustView(viewStep))).size(32f).padLeft(3f);
            side.add(sizeRow).left().padTop(2f).row();
            Label cap = new Label("上限 射程×1.2");
            cap.setColor(Color.lightGray);
            side.add(cap).left().padTop(2f).row();
        }
        Table top = new Table();
        top.add(window).left().padRight(8f);
        top.add(side).top().left();
        Table header = new Table();
        header.left();
        addWindowSizeSlider(header);
        add(header).left().padBottom(2f).row();
        add(top).left().padBottom(6f).row();

        controls.left();
        add(controls).growX().row();
        buildControls();
    }

    private static float maxWindowWidth(float availableWidth){
        float avail = availableWidth > 0f ? availableWidth : 640f;
        float max = Math.max(MIN_WINDOW_WIDTH, Math.min(MAX_WINDOW_WIDTH, avail - 232f));
        return Math.max(DEFAULT_WINDOW_WIDTH, (float)Math.floor(max / 10f) * 10f);
    }

    private String windowSizeText(){
        return ((int)Math.round(windowWidth)) + "×" + ((int)Math.round(windowWidth * WINDOW_ASPECT));
    }

    private void addWindowSizeSlider(Table target){
        target.add(new Label("显示尺寸")).left().width(64f);
        Slider slider = new Slider(MIN_WINDOW_WIDTH, maxWindowWidth, 10f, false);
        slider.setValue(windowWidth);
        Label value = new Label(windowSizeText());
        value.setColor(Color.lightGray);
        slider.moved(v -> {
            float nv = Mathf.clamp(Math.round(v / 10f) * 10f, MIN_WINDOW_WIDTH, maxWindowWidth);
            if(Math.abs(nv - windowWidth) < 0.5f) return;
            applyWindowWidth(nv);
            value.setText(windowSizeText());
        });
        target.add(slider).width(200f).padLeft(6f);
        target.add(value).left().width(76f).padLeft(6f);
    }

    private void applyWindowWidth(float width){
        windowWidth = Mathf.clamp(width, MIN_WINDOW_WIDTH, maxWindowWidth);
        viewport.setSize(windowWidth, windowWidth * WINDOW_ASPECT);
        viewportCell.size(windowWidth, windowWidth * WINDOW_ASPECT);
        try{
            windowTable.invalidateHierarchy();
            invalidateHierarchy();
        }catch(Throwable ignored){
        }
        if(WorkshopContent.store != null){
            WorkshopContent.store.simWindowWidth = windowWidth;
            WorkshopContent.dirty = true;
        }
    }

    private Button smallButton(String text, Runnable action){
        Button b = new Button(Styles.flatTogglet);
        b.add(new Label(text)).center();
        b.clicked(action);
        return b;
    }

    private String viewText(){
        return fmt(viewTiles, 0) + " 格";
    }

    private void adjustView(float delta){
        viewTiles = Mathf.clamp(viewTiles + delta, 2f, maxViewTiles);
        if(sizeLabel != null) sizeLabel.setText(viewText());
        viewport.setViewTiles(viewTiles);
    }

    private void buildControls(){
        controls.clear();
        boolean turret = content instanceof Turret;
        boolean unit = content instanceof UnitType;

        controls.add(new Label("弹药")).left().width(64f);
        Seq<MappableContent> ammo = ammoCandidates(content);
        if(ammo.size > 0){
            controls.add(choiceButton(selectedAmmo, () -> showChoice("选择弹药", ammo, selectedAmmo, false, picked -> {
                selectedAmmo = picked;
                viewport.setAmmo(picked);
                rebuildControls();
            }))).width(240f).height(34f);
        }else{
            controls.add(new Label(hasShootType() ? "使用建筑自身子弹" : (unit ? "使用兵种武器子弹" : "无弹药"))).left().padLeft(4f);
        }
        controls.row();

        controls.add(new Label("冷却液")).left().width(64f).padTop(3f);
        Seq<MappableContent> liquids = new Seq<>();
        for(mindustry.type.Liquid l : Vars.content.liquids()) liquids.add(l);
        controls.add(choiceButton(selectedCoolant, () -> showChoice("选择冷却液", liquids, selectedCoolant, true, picked -> {
            selectedCoolant = picked;
            viewport.setCoolant(picked);
            rebuildControls();
        }))).width(240f).height(34f).padTop(3f);
        controls.row();

        controls.add(new Label("状态")).left().width(64f).padTop(3f);
        CheckBox fireSwitch = new CheckBox("开火（关闭为待机）");
        fireSwitch.setChecked(firing);
        fireSwitch.changed(() -> {
            firing = fireSwitch.isChecked();
            viewport.setFiring(firing);
        });
        controls.add(fireSwitch).left().padTop(3f).row();

        controls.add(hint("黑色窗口内为实时开火/待机模拟；弹药与冷却液在窗口外调整。冷却液会降低炮塔热量并略微提高射速。")).left().growX().wrap().padTop(4f).row();
        if(turret){
            Turret t = (Turret)content;
            controls.add(hint("装填 " + fmt(t.reload / 60f, 2) + " 秒  ·  射程 " + fmt(t.range, 0) + " 格  ·  热量需求 " + fmt(t.heatRequirement, 0))).left().growX().wrap().padTop(2f).row();
        }
    }

    private void rebuildControls(){
        buildControls();
    }

    private static String fmt(float v, int decimals){
        return String.format(Locale.ROOT, "%." + decimals + "f", v);
    }

    private Label hint(String text){
        Label l = new Label(text);
        l.setColor(Color.lightGray);
        l.setWrap(true);
        try{
            l.setFontScale(0.86f);
        }catch(Throwable ignored){
        }
        return l;
    }

    private boolean hasShootType(){
        try{
            java.lang.reflect.Field f = WorkshopProps.findField(content.getClass(), "shootType");
            return f != null && WorkshopProps.get(f, content) instanceof BulletType;
        }catch(Throwable t){
            return false;
        }
    }

    private static Seq<MappableContent> ammoCandidates(Content content){
        Seq<MappableContent> out = new Seq<>();
        for(String key : WorkshopContent.ammoKeys(content)){
            MappableContent c = Vars.content.byName(key);
            if(c != null) out.add(c);
        }
        return out;
    }

    private Button choiceButton(@Nullable MappableContent current, Runnable action){
        Button b = new Button(Styles.flatTogglet);
        b.left();
        b.margin(4f);
        Drawable icon = null;
        if(current instanceof UnlockableContent u && u.uiIcon != null){
            try{
                icon = new TextureRegionDrawable(u.uiIcon);
            }catch(Throwable ignored){
            }
        }
        if(icon != null) b.image(icon).size(24f).padRight(6f);
        Label l = new Label(current == null ? "无" : WorkshopContent.locName(current));
        l.setColor(Color.white);
        b.add(l).left().growX().padRight(2f);
        b.clicked(action);
        return b;
    }

    private void showChoice(String title, Seq<? extends MappableContent> all, @Nullable MappableContent current, boolean allowNone, Cons<MappableContent> onPick){
        BaseDialog d = new BaseDialog(title);
        Table list = new Table();
        list.top().left();
        ScrollPane pane = new ScrollPane(list);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        d.cont.add(pane).width(Math.min(Core.scene.getWidth() - 100f, 420f)).height(Math.min(Core.scene.getHeight() - 240f, 420f)).pad(6f).row();
        Runnable fill = () -> {
            list.clear();
            if(allowNone){
                list.add(choiceRawButton(null, "无", false, () -> {
                    d.hide();
                    onPick.get(null);
                })).growX().height(38f).padBottom(2f).row();
            }
            for(MappableContent c : all){
                Drawable icon = null;
                if(c instanceof UnlockableContent u && u.uiIcon != null){
                    try{
                        icon = new TextureRegionDrawable(u.uiIcon);
                    }catch(Throwable ignored){
                    }
                }
                list.add(choiceRawButton(icon, WorkshopContent.locName(c), c == current, () -> {
                    d.hide();
                    onPick.get(c);
                })).growX().height(38f).padBottom(2f).row();
            }
        };
        fill.run();
        d.buttons.button("@back", Icon.left, d::hide).size(220f, 54f);
        d.closeOnBack();
        d.show();
    }

    private Button choiceRawButton(@Nullable Drawable icon, String label, boolean active, Runnable action){
        Button b = new Button(Styles.flatTogglet);
        b.left();
        b.margin(4f);
        if(icon != null) b.image(icon).size(24f).padRight(6f);
        Label l = new Label(label);
        l.setColor(active ? Pal.accent : Color.white);
        b.add(l).left().growX().padRight(2f);
        b.clicked(action);
        return b;
    }

    /* ------------------------------------------------------------------ */
    /* Viewport                                                           */
    /* ------------------------------------------------------------------ */

    private static class SimViewport extends Group{
        private final Content content;
        private final @Nullable WorkshopContent.Visual visual;
        private final Image baseImg = new Image();
        private final Image barrelImg = new Image();
        private final Image lightImg = new Image(Tex.whiteui);
        private final Image targetImg = new Image(Tex.whiteui);
        private TextureRegion[] frames;
        private final Seq<Shot> shots = new Seq<>();
        private final Seq<Flash> flashes = new Seq<>();
        private MappableContent ammo;
        private MappableContent coolant = Liquids.water;
        private boolean firing = true;
        private float time, cooldown, heat, recoil;
        private float reload = 0.5f;
        private float viewTiles = 8f;
        private boolean light = true;

        SimViewport(Content content, @Nullable WorkshopContent.Visual visual){
            this.content = content;
            this.visual = visual;
            touchable = Touchable.disabled;
            baseImg.setScaling(Scaling.fit);
            barrelImg.setScaling(Scaling.fit);
            targetImg.setColor(Color.valueOf("ff4d4d"));
            lightImg.setColor(Pal.accent.r, Pal.accent.g, Pal.accent.b, 0.15f);
            addChild(lightImg);
            addChild(baseImg);
            addChild(barrelImg);
            addChild(targetImg);
            WorkshopVisual.PreviewData pd = WorkshopVisual.previewData(content, visual);
            TextureRegion base = pd.base != null ? pd.base : Core.atlas.find("error");
            frames = pd.frames != null && pd.frames.length > 0 ? pd.frames : new TextureRegion[]{base};
            baseImg.setDrawable(new TextureRegionDrawable(base));
            barrelImg.setDrawable(new TextureRegionDrawable(frames[0]));
            if(content instanceof Turret t){
                reload = Math.max(0.08f, t.reload / 60f);
            }else if(content instanceof UnitType u && u.weapons.size > 0){
                reload = Math.max(0.08f, u.weapons.first().reload / 60f);
            }
            reload = Math.min(reload, 1.5f);
            if(!(content instanceof Turret)) barrelImg.visible = false;
            setSize(400f, 250f);
        }

        void setAmmo(@Nullable MappableContent ammo){
            this.ammo = ammo;
        }

        void setCoolant(@Nullable MappableContent coolant){
            this.coolant = coolant;
        }

        void setFiring(boolean firing){
            this.firing = firing;
        }

        void setViewTiles(float viewTiles){
            this.viewTiles = Math.max(2f, viewTiles);
        }

        void setLight(boolean light){
            this.light = light;
        }

        @Override
        public void act(float delta){
            super.act(delta);
            time += delta;
            cooldown -= delta;
            float coolRate = coolant != null ? 0.55f : 0.12f;
            heat = Mathf.clamp(heat - coolRate * delta + (firing ? 0.0f : 0f), 0f, 1f);
            if(firing && cooldown <= 0f){
                fireShot();
                cooldown = reload * (coolant != null ? 0.8f : 1f);
                heat = Mathf.clamp(heat + 0.12f, 0f, 1f);
            }
            recoil = Mathf.approachDelta(recoil, 0f, delta * 7f);
            updateShots(delta);
            updateFlashes(delta);
            updateSprites();
        }

        private BulletType currentBullet(){
            if(ammo != null){
                BulletType b = WorkshopContent.ammoBullet(content, WorkshopContent.nameOf(ammo));
                if(b != null) return b;
            }
            if(content instanceof UnitType u && u.weapons.size > 0){
                Weapon w = u.weapons.first();
                if(w != null) return w.bullet;
            }
            try{
                java.lang.reflect.Field f = WorkshopProps.findField(content.getClass(), "shootType");
                if(f != null && WorkshopProps.get(f, content) instanceof BulletType b) return b;
            }catch(Throwable ignored){
            }
            return null;
        }

        private void fireShot(){
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            BulletType bullet = currentBullet();
            Color color = bullet != null && bullet.hitColor != null ? bullet.hitColor : Pal.accent;
            float muzzleX = cx + (content instanceof Turret ? Math.max(18f, baseImg.getWidth() * 0.25f) : 16f);
            float muzzleY = cy;
            if(bullet != null || content instanceof Turret || content instanceof UnitType){
                Shot s = new Shot();
                s.x = muzzleX;
                s.y = muzzleY;
                s.vx = 430f;
                s.vy = Mathf.range(6f);
                s.life = 0.55f;
                s.img = new Image(Tex.whiteui);
                s.img.setColor(col2(color));
                s.img.setSize(12f, 4f);
                addChild(s.img);
                shots.add(s);
            }
            Flash f = new Flash();
            f.x = muzzleX;
            f.y = muzzleY;
            f.life = 0.12f;
            f.maxLife = 0.12f;
            f.img = new Image(Tex.whiteui);
            f.img.setColor(Color.valueOf("ffe27a"));
            f.img.setSize(18f, 18f);
            addChild(f.img);
            flashes.add(f);
            recoil = 1f;
        }

        private static Color col2(Color c){
            return new Color(c.r, c.g, c.b, 1f);
        }

        private void updateShots(float delta){
            for(int i = shots.size - 1; i >= 0; i--){
                Shot s = shots.get(i);
                s.x += s.vx * delta;
                s.y += s.vy * delta;
                s.life -= delta;
                if(s.life <= 0f || s.x > getWidth() - 8f){
                    s.img.remove();
                    shots.remove(i);
                }else{
                    s.img.setPosition(s.x - s.img.getWidth() / 2f, s.y - s.img.getHeight() / 2f);
                }
            }
        }

        private void updateFlashes(float delta){
            for(int i = flashes.size - 1; i >= 0; i--){
                Flash f = flashes.get(i);
                f.life -= delta;
                if(f.life <= 0f){
                    f.img.remove();
                    flashes.remove(i);
                }else{
                    float p = f.life / f.maxLife;
                    float sz = 18f + (1f - p) * 26f;
                    f.img.setSize(sz, sz);
                    f.img.setPosition(f.x - sz / 2f, f.y - sz / 2f);
                    f.img.setColor(1f, 0.85f, 0.3f, p);
                }
            }
        }

        private void updateSprites(){
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float scale = visual == null || visual.scale <= 0.01f ? 1f : visual.scale;
            float pxPerTile = w / Math.max(1f, viewTiles);
            float worldSize = content instanceof Block b ? Math.max(1f, b.size) : 1.5f;
            float bs = Mathf.clamp(worldSize * 1.55f * pxPerTile, 18f, 260f);
            baseImg.setSize(bs * scale, bs * scale);
            baseImg.setPosition(cx - bs * scale / 2f + (visual == null ? 0f : visual.baseOffsetX), cy - bs * scale / 2f + (visual == null ? 0f : visual.baseOffsetY));
            barrelImg.setSize(bs * scale, bs * scale);
            barrelImg.setPosition(cx - bs * scale / 2f - recoil * 6f, cy - bs * scale / 2f);
            barrelImg.setOrigin(Align.center);
            float idle = Mathf.sin(time * 1.2f) * 9f;
            float angle = firing ? -90f + idle * 0.15f : -90f + idle;
            barrelImg.setRotation(angle);
            int idx = 0;
            if(frames.length > 1){
                float speed = visual == null || visual.animSpeed <= 0f ? 4f : visual.animSpeed;
                float phase = visual != null && visual.fireSync ? (firing ? time * speed : time * speed * 0.4f) : time * speed;
                idx = ((int)phase) % frames.length;
                if(visual != null && !visual.loop) idx = Math.min(idx, frames.length - 1);
            }
            barrelImg.setDrawable(new TextureRegionDrawable(frames[Mathf.clamp(idx, 0, frames.length - 1)]));
            if(light){
                lightImg.visible = true;
                lightImg.setSize(bs * 1.75f, bs * 1.75f);
                lightImg.setPosition(cx - bs * 0.875f, cy - bs * 0.875f);
                lightImg.setRotation(45f);
            }else{
                lightImg.visible = false;
            }
            float dim = light ? 1f : 0.72f;
            baseImg.setColor(dim, dim, dim, 1f);
            barrelImg.setColor(dim, dim, dim, 1f);
            targetImg.setSize(16f, 16f);
            targetImg.setPosition(w - 34f, cy - 8f);
            targetImg.visible = firing;
        }

        private static class Shot{
            Image img;
            float x, y, vx, vy, life;
        }

        private static class Flash{
            Image img;
            float x, y, life, maxLife;
        }
    }
}
