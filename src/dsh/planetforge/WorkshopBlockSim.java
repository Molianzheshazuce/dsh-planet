package dsh.planetforge;

import arc.Core;
import arc.func.Cons;
import arc.graphics.Camera;
import arc.graphics.Blending;
import arc.graphics.Color;
import arc.graphics.Pixmap;
import arc.graphics.Texture;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.TextureRegion;
import arc.graphics.gl.FrameBuffer;
import arc.math.Mat;
import arc.math.Mathf;
import arc.scene.style.Drawable;
import arc.scene.style.TextureRegionDrawable;
import arc.scene.Group;
import arc.scene.Element;
import arc.scene.event.InputEvent;
import arc.scene.event.InputListener;
import arc.scene.event.Touchable;
import arc.input.KeyCode;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.content.Liquids;
import mindustry.ctype.Content;
import mindustry.graphics.Pal;
import mindustry.type.Item;
import mindustry.type.Liquid;
import mindustry.core.GameState;
import mindustry.core.World;
import mindustry.game.Rules;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.gen.Bullet;
import mindustry.gen.Groups;
import mindustry.gen.Icon;
import mindustry.gen.Tex;
import mindustry.graphics.Layer;
import mindustry.ui.Styles;
import mindustry.ui.dialogs.BaseDialog;
import mindustry.world.Block;
import mindustry.world.Tile;
import mindustry.world.Tiles;
import mindustry.world.blocks.environment.OreBlock;
import mindustry.world.blocks.defense.turrets.Turret;
import mindustry.world.blocks.defense.turrets.ItemTurret;
import mindustry.world.blocks.defense.turrets.LiquidTurret;
import mindustry.world.blocks.defense.turrets.ContinuousLiquidTurret;

/**
 * Window simulation for non-turret buildings.  A tiny private world is built
 * and the selected workshop building is added to it; its real updateTile and
 * real draw() code run, exactly like in game.  Ores under the building can be
 * switched from the controls outside the window.
 */
public class WorkshopBlockSim extends Table{
    private static final float DEFAULT_WINDOW_WIDTH = 360f;
    private static final float MIN_WINDOW_WIDTH = 240f;
    private static final float MAX_WINDOW_WIDTH = 1600f;
    private static final float WINDOW_ASPECT = 0.625f;

    private interface JoyListener{
        void move(float x, float y);
    }
    private final Block block;
    private final SimWorld sim;
    private final FrameBuffer fbo;
    private final Image image;
    private final Cell<Image> imageCell;
    private final Table windowTable;
    private final Table controls = new Table();
    private @Nullable Block ore;
    private boolean failed;
    private final boolean isTurret;
    private final boolean liquidTurret;
    private final boolean hasCoolant;
    private final float maxWindowWidth;
    private float windowWidth;
    private @Nullable Content selectedAmmo;
    private @Nullable Content selectedCoolant = Liquids.water;
    private float viewTiles = 20f;
    private float maxViewTiles = 20f;
    private float viewStep = 1f;
    private @Nullable Label sizeLabel;

    public WorkshopBlockSim(Block block){
        this(block, 0f);
    }

    public WorkshopBlockSim(Block block, float availableWidth){
        this.block = block;
        this.sim = new SimWorld(block);
        this.isTurret = block instanceof Turret;
        this.liquidTurret = block instanceof ContinuousLiquidTurret || block instanceof LiquidTurret;
        java.lang.reflect.Field coolantField = WorkshopProps.findField(block.getClass(), "coolant");
        this.hasCoolant = coolantField != null && WorkshopProps.get(coolantField, block) != null;
        this.maxWindowWidth = maxWindowWidth(availableWidth);
        float saved = WorkshopContent.store == null ? 0f : WorkshopContent.store.simWindowWidth;
        this.windowWidth = Mathf.clamp(saved > 0f ? saved : DEFAULT_WINDOW_WIDTH, MIN_WINDOW_WIDTH, maxWindowWidth);
        int fboW = fboWidth(windowWidth);
        int fboH = Math.max(1, Math.round(fboW * WINDOW_ASPECT));
        this.fbo = new FrameBuffer(fboW, fboH);
        background(Styles.grayPanelDark);
        margin(8f);
        top().left();

        TextureRegion region = new TextureRegion(fbo.getTexture());
        region.flip(false, true);
        image = new Image(new TextureRegionDrawable(region));
        image.setScaling(Scaling.fit);

        Table window = new Table();
        this.windowTable = window;
        window.background(Styles.black);
        imageCell = window.add(image).size(windowWidth, windowWidth * WINDOW_ASPECT).pad(4f);
        Table side = new Table();
        side.top().left();
        if(isTurret){
            Turret t = (Turret)block;
            maxViewTiles = 100f;
            int targetDist = targetDistance(t);
            viewTiles = Math.min(maxViewTiles, Math.max(14f, targetDist * 2.2f));
            viewStep = 5f;
            sim.setViewTiles(viewTiles);
            side.add(new Label("视野范围")).left().padTop(4f).row();
            Table sizeRow = new Table();
            sizeRow.add(smallButton("−", () -> adjustView(-viewStep))).size(32f).padRight(3f);
            sizeLabel = new Label(viewText());
            sizeRow.add(sizeLabel).width(52f);
            sizeRow.add(smallButton("+", () -> adjustView(viewStep))).size(32f).padLeft(3f);
            side.add(sizeRow).left().padTop(2f).row();
            Label cap = new Label("上限 100 格");
            cap.setColor(Color.lightGray);
            side.add(cap).left().padTop(2f).row();
            Joystick joy = new Joystick((x, y) -> sim.setJoystick(x, y));
            side.add(joy).size(200f).padTop(4f).row();
            side.add(new Label("摇杆")).left().padTop(2f).row();
        }else{
            side.add(new Label("太空地形\n无生成\n无核心\n50×50")).left().padTop(6f).row();
        }
        Table top = new Table();
        boolean stackSide = availableWidth > 0f && availableWidth < windowWidth + 4f + 200f + 12f;
        if(stackSide){
            //Very narrow portrait viewports cannot fit the 360px preview and
            //the 200px aim controls side-by-side; stack them instead of
            //clipping the joystick off the right edge.
            top.add(window).left().row();
            top.add(side).right().padTop(4f);
        }else{
            //Keep the preview on the left and push the aim controls (joystick)
            //to the far right edge, especially on landscape phones where the
            //editor is much wider than the preview window.
            top.add(window).left().padRight(4f);
            top.add().growX();
            top.add(side).top().right();
        }
        Table header = new Table();
        header.left();
        addWindowSizeSlider(header);
        add(header).left().padBottom(2f).row();
        add(top).growX().left().padBottom(4f).row();

        Seq<OreBlock> ores = new Seq<>();
        for(Block b : Vars.content.blocks()){
            if(b instanceof OreBlock o) ores.add(o);
        }
        if(ores.size > 0) ore = ores.first();
        if(isTurret){
            Seq<Content> ammo = ammoCandidates();
            if(ammo.size > 0) selectedAmmo = ammo.first();
            sim.setAmmo(selectedAmmo);
            if(!liquidTurret && hasCoolant) sim.setCoolant(selectedCoolant);
        }else{
            sim.setOre(ore);
        }

        controls.left();
        buildControls(ores);
        Table lower = new Table();
        lower.left();
        lower.add(controls).top().left();
        add(lower).left().row();
        renderFrame();
    }

    private static float maxWindowWidth(float availableWidth){
        //Margins (16) + window pad (8) + padRight (4) + side control column (200).
        float avail = availableWidth > 0f ? availableWidth : 592f;
        float max = Math.max(MIN_WINDOW_WIDTH, Math.min(MAX_WINDOW_WIDTH, avail - 228f));
        //Keep the historical 360-wide default on small screens.
        return Math.max(DEFAULT_WINDOW_WIDTH, (float)Math.floor(max / 10f) * 10f);
    }

    private static int fboWidth(float width){
        float density = 1f;
        try{
            density = Math.max(1f, Scl.scl(1f));
        }catch(Throwable ignored){
        }
        return Math.max(1, Math.min(2400, Math.round(width * density)));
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
        int fboW = fboWidth(windowWidth);
        int fboH = Math.max(1, Math.round(fboW * WINDOW_ASPECT));
        fbo.resize(fboW, fboH);
        TextureRegion region = new TextureRegion(fbo.getTexture());
        region.flip(false, true);
        image.setDrawable(new TextureRegionDrawable(region));
        imageCell.size(windowWidth, windowWidth * WINDOW_ASPECT);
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
        return ((int)viewTiles) + " 格";
    }

    private void adjustView(float delta){
        viewTiles = Mathf.clamp(viewTiles + delta, 2f, maxViewTiles);
        if(sizeLabel != null) sizeLabel.setText(viewText());
        sim.setViewTiles(viewTiles);
        renderFrame();
    }

    private static int targetDistance(Turret t){
        float rangeTiles = t.range / Vars.tilesize;
        float minTiles = t.minRange / Vars.tilesize;
        return Math.max(4, (int)Math.min(rangeTiles * 0.6f, Math.max(6f, minTiles + 2f)));
    }

    private void buildControls(Seq<OreBlock> ores){
        controls.clear();
        if(isTurret){
            controls.add(new Label("弹药")).left().width(64f);
            Seq<Content> ammo = ammoCandidates();
            if(ammo.size > 0){
                controls.add(choiceButton(selectedAmmo, () -> showChoice("选择弹药", ammo, selectedAmmo, false, picked -> {
                    selectedAmmo = picked;
                    sim.setAmmo(picked);
                    buildControls(ores);
                }))).width(240f).height(34f);
            }else{
                controls.add(new Label("使用建筑自身弹药")).left().padLeft(4f);
            }
            controls.row();
            if(!liquidTurret && hasCoolant){
                controls.add(new Label("冷却液")).left().width(64f).padTop(3f);
                Seq<Content> liquids = new Seq<>();
                for(Liquid l : Vars.content.liquids()) liquids.add(l);
                controls.add(choiceButton(selectedCoolant, () -> showChoice("选择冷却液", liquids, selectedCoolant, true, picked -> {
                    selectedCoolant = picked;
                    sim.setCoolant(picked);
                    buildControls(ores);
                }))).width(240f).height(34f).padTop(3f);
                controls.row();
            }
            controls.add(hint(liquidTurret
                ? "窗口内为真实游戏渲染与运行：液体炮塔无需冷却液；液体显示贴图会按内含液体量显示颜色。拖动右侧摇杆瞄准并开火，松手待机。"
                : hasCoolant
                    ? "窗口内为真实游戏渲染与运行：拖动右侧摇杆瞄准并开火，松手待机。弹药和冷却液在窗口外调整。"
                    : "窗口内为真实游戏渲染与运行：拖动右侧摇杆瞄准并开火，松手待机。弹药在窗口外调整。")).left().growX().wrap().padTop(4f).row();
            return;
        }
        controls.add(new Label("下方矿物")).left().width(64f);
        Button b = new Button(Styles.flatTogglet);
        b.left();
        b.margin(4f);
        Drawable icon = null;
        if(ore instanceof OreBlock) icon = new TextureRegionDrawable(ore.uiIcon);
        if(icon != null) b.image(icon).size(24f).padRight(6f);
        b.add(new Label(ore == null ? "无" : WorkshopContent.locName(ore))).left().growX().padRight(2f);
        b.clicked(() -> showOrePicker(ores));
        controls.add(b).width(260f).height(36f).left();
        controls.row();
        controls.add(hint("窗口内为真实游戏渲染与运行：建筑使用自身的 updateTile 与 draw()，支持模板的多层贴图与动画；钻机下方矿物可在上方切换。")).left().growX().wrap().padTop(4f).row();
    }

    private Seq<Content> ammoCandidates(){
        Seq<Content> out = new Seq<>();
        for(String key : WorkshopContent.ammoKeys(block)){
            Content c = Vars.content.byName(key);
            if(c != null) out.add(c);
        }
        return out;
    }

    private Button choiceButton(@Nullable Content current, Runnable action){
        Button b = new Button(Styles.flatTogglet);
        b.left();
        b.margin(4f);
        if(current instanceof mindustry.ctype.UnlockableContent u && u.uiIcon != null){
            b.image(new TextureRegionDrawable(u.uiIcon)).size(24f).padRight(6f);
        }
        b.add(new Label(current == null ? "无" : WorkshopContent.locName(current))).left().growX().padRight(2f);
        b.clicked(action);
        return b;
    }

    private void showChoice(String title, Seq<? extends Content> all, @Nullable Content current, boolean allowNone, Cons<Content> onPick){
        BaseDialog d = new BaseDialog(title);
        Table list = new Table();
        list.top().left();
        ScrollPane pane = new ScrollPane(list);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        d.cont.add(pane).width(Math.min(Core.scene.getWidth() - 100f, 420f)).height(Math.min(Core.scene.getHeight() - 240f, 420f)).pad(6f).row();
        if(allowNone){
            Button b = new Button(Styles.flatTogglet);
            b.left();
            b.add(new Label("无")).left().growX().padRight(2f);
            b.clicked(() -> {
                d.hide();
                onPick.get(null);
            });
            list.add(b).growX().height(38f).padBottom(2f).row();
        }
        for(Content c : all){
            Button b = new Button(Styles.flatTogglet);
            b.left();
            if(c instanceof mindustry.ctype.UnlockableContent u && u.uiIcon != null){
                b.image(new TextureRegionDrawable(u.uiIcon)).size(24f).padRight(6f);
            }
            Label l = new Label(WorkshopContent.locName(c));
            l.setColor(c == current ? Pal.accent : Color.white);
            b.add(l).left().growX().padRight(2f);
            b.clicked(() -> {
                d.hide();
                onPick.get(c);
            });
            list.add(b).growX().height(38f).padBottom(2f).row();
        }
        d.buttons.button("@back", Icon.left, d::hide).size(220f, 54f);
        d.closeOnBack();
        d.show();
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

    private void showOrePicker(Seq<OreBlock> ores){
        BaseDialog d = new BaseDialog("选择下方矿物");
        Table list = new Table();
        list.top().left();
        ScrollPane pane = new ScrollPane(list);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        d.cont.add(pane).width(Math.min(Core.scene.getWidth() - 100f, 420f)).height(Math.min(Core.scene.getHeight() - 240f, 420f)).pad(6f).row();
        for(OreBlock o : ores){
            Button b = new Button(Styles.flatTogglet);
            b.left();
            b.margin(4f);
            b.image(new TextureRegionDrawable(o.uiIcon)).size(24f).padRight(6f);
            Label l = new Label(WorkshopContent.locName(o));
            l.setColor(o == ore ? mindustry.graphics.Pal.accent : Color.white);
            b.add(l).left().growX().padRight(2f);
            b.clicked(() -> {
                ore = o;
                sim.setOre(o);
                d.hide();
                buildControls(ores);
                renderFrame();
            });
            list.add(b).growX().height(38f).padBottom(2f).row();
        }
        d.buttons.button("@back", Icon.left, d::hide).size(220f, 54f);
        d.closeOnBack();
        d.show();
    }

    @Override
    public void act(float delta){
        super.act(delta);
        if(failed) return;
        try{
            sim.step(delta);
            renderFrame();
        }catch(Throwable t){
            failed = true;
            Log.err("[dsh-planet] workshop: block simulation failed for " + WorkshopContent.nameOf(block), t);
        }
    }

    private void renderFrame(){
        try{
            sim.render(fbo);
        }catch(Throwable t){
            failed = true;
            Log.err("[dsh-planet] workshop: block simulation render failed for " + WorkshopContent.nameOf(block), t);
        }
    }

    /** Small private world; Vars.world/state are swapped only around calls. */
    private static class SimWorld{
        final Block block;
        final World world;
        final Tiles tiles;
        final GameState state;
        final Tile center;
        final Building building;
        final Camera camera = new Camera();
        final int size = 50;
        @Nullable Content ammo;
        @Nullable Content coolant;
        boolean manualActive;
        boolean manualFire;
        float manualMag;
        float aimAngle;
        float viewTiles = 20f;

        SimWorld(Block block){
            this.block = block;
            World oldWorld = Vars.world;
            GameState oldState = Vars.state;
            try{
                world = new World();
                tiles = new Tiles(size, size);
                world.tiles = tiles;
                Vars.world = world;
                for(int x = 0; x < size; x++){
                    for(int y = 0; y < size; y++){
                        tiles.set(x, y, new Tile(x, y, Blocks.space, Blocks.air, Blocks.air));
                    }
                }
                state = new GameState();
                state.rules = new Rules();
                state.rules.defaultTeam = Team.sharded;
                state.rules.infiniteResources = true;
                state.rules.waves = false;
                state.rules.attackMode = false;
                state.rules.canGameOver = false;
                state.rules.teams.get(Team.sharded).cheat = true;
                state.rules.teams.get(Team.sharded).infiniteResources = true;
                state.set(GameState.State.playing);
                Vars.state = state;

                center = tiles.get(size / 2, size / 2);
                center.setBlock(block, Team.sharded, 0);
                building = center.build;
                if(building != null){
                    building.enabled = true;
                    building.efficiency = 1f;
                    building.optionalEfficiency = 1f;
                    building.potentialEfficiency = 1f;
                    try{
                        building.updateProximity();
                    }catch(Throwable ignored){
                    }
                }
            }finally{
                Vars.world = oldWorld;
                Vars.state = oldState;
            }
        }

        void setOre(@Nullable Block ore){
            World oldWorld = Vars.world;
            GameState oldState = Vars.state;
            try{
                Vars.world = world;
                Vars.state = state;
                for(Tile t : tiles){
                    t.setOverlay(ore == null ? Blocks.air : ore);
                }
                if(building != null && building.isValid()){
                    building.enabled = true;
                    building.efficiency = 1f;
                    building.optionalEfficiency = 1f;
                    building.potentialEfficiency = 1f;
                    try{
                        building.updateProximity();
                    }catch(Throwable ignored){
                    }
                }
            }finally{
                Vars.world = oldWorld;
                Vars.state = oldState;
            }
        }

        void setViewTiles(float value){
            viewTiles = Math.max(2f, value);
        }

        void setAmmo(@Nullable Content value){
            ammo = value;
            World oldWorld = Vars.world;
            GameState oldState = Vars.state;
            try{
                Vars.world = world;
                Vars.state = state;
                applyAmmoNow();
            }finally{
                Vars.world = oldWorld;
                Vars.state = oldState;
            }
        }

        private void applyAmmoNow(){
            if(building == null || !building.isValid()) return;
            if(ammo instanceof Item item && building instanceof ItemTurret.ItemTurretBuild itb){
                try{
                    itb.handleItem(null, item);
                }catch(Throwable ignored){
                }
            }else if(ammo instanceof Liquid liquid){
                try{
                    building.liquids.set(liquid, Math.max(1f, block.liquidCapacity));
                }catch(Throwable ignored){
                }
            }
        }

        void setCoolant(@Nullable Content value){
            coolant = value;
        }

        void setJoystick(float dx, float dy){
            float len = (float)Math.sqrt(dx * dx + dy * dy);
            manualActive = len > 0.12f;
            manualFire = len > 0.3f;
            manualMag = Math.min(1f, len);
            if(manualActive){
                aimAngle = (float)Math.toDegrees(Math.atan2(dy, dx));
            }
        }

        void step(float delta){
            World oldWorld = Vars.world;
            GameState oldState = Vars.state;
            try{
                Vars.world = world;
                Vars.state = state;
                if(building != null && building.isValid()){
                    if(building instanceof Turret.TurretBuild tb){
                        if(ammo instanceof Item item && building instanceof ItemTurret.ItemTurretBuild itb && !itb.hasAmmo()){
                            itb.handleItem(null, item);
                        }
                        if(ammo instanceof Liquid liquid){
                            building.liquids.set(liquid, Math.max(1f, block.liquidCapacity));
                        }
                        if(!(ammo instanceof Liquid) && coolant instanceof Liquid liq && building.liquids != null){
                            building.liquids.set(liq, Math.max(1f, block.liquidCapacity));
                        }
                        if(block instanceof Turret turret){
                            float dist = manualMag * tb.range();
                            turret.alwaysShooting = manualActive && manualFire && dist >= tb.minRange() && dist <= tb.range();
                            if(manualActive) tb.rotation = aimAngle;
                            //The workshop can change recoils live; keep the per-barrel
                            //recoil buffer big enough for updateTile's loop.
                            WorkshopContent.ensureRecoilBuffer(tb, Math.max(0, turret.recoils));
                        }
                    }
                    building.updateTile();
                    Seq<Bullet> bs = Groups.bullet.copy();
                    for(Bullet b : bs){
                        try{
                            b.update();
                        }catch(Throwable ignored){
                        }
                    }
                    try{
                        if(building.items != null && building.items.total() >= block.itemCapacity){
                            building.items.clear();
                        }
                    }catch(Throwable ignored){
                    }
                }
            }finally{
                Vars.world = oldWorld;
                Vars.state = oldState;
            }
        }

        void render(FrameBuffer fbo){
            World oldWorld = Vars.world;
            GameState oldState = Vars.state;
            Mat oldProj = new Mat(Draw.proj());
            Mat oldTrans = new Mat(Draw.trans());
            float oldScl = Draw.scl;
            try{
                Vars.world = world;
                Vars.state = state;
                fbo.begin(Color.black);
                try{
                    Camera cam = camera;
                    if(block instanceof Turret){
                        float w = viewTiles * Vars.tilesize;
                        cam.resize(w, w * 0.625f);
                    }else{
                        cam.resize(48f, 30f);
                    }
                    cam.position.set(center.worldx(), center.worldy());
                    cam.update();
                    Draw.proj(cam);
                    Draw.trans(new Mat());
                    Draw.scl = 1f / 4f;
                    Draw.z(Layer.block);
                    Draw.color();

                    int cx = center.x, cy = center.y;
                    int tileRadius = block instanceof Turret ? 13 : 7;
                    for(Tile t : tiles){
                        if(Math.abs(t.x - cx) > tileRadius || Math.abs(t.y - cy) > tileRadius) continue;
                        if(t.floor() != null && t.floor().region != null){
                            Draw.rect(t.floor().region, t.worldx(), t.worldy());
                        }
                        if(t.overlay() != null && t.overlay() != Blocks.air && t.overlay().region != null){
                            Draw.color();
                            Draw.rect(t.overlay().region, t.worldx(), t.worldy());
                        }
                    }
                    if(building != null && building.isValid()){
                        building.draw();
                        Draw.z(Layer.bullet);
                        for(Bullet b : Groups.bullet){
                            if(b.team == Team.sharded){
                                try{
                                    b.draw();
                                }catch(Throwable ignored){
                                }
                            }
                        }
                        Draw.z(Layer.block);
                    }
                    Draw.flush();
                }finally{
                    //Never leave the simulation FBO bound after a failed draw, or the
                    //real game would keep rendering into it and appear frozen.
                    try{
                        Draw.flush();
                    }catch(Throwable ignored){
                    }
                    fbo.end();
                }
            }finally{
                Draw.proj(oldProj);
                Draw.trans(oldTrans);
                Draw.scl = oldScl;
                Vars.world = oldWorld;
                Vars.state = oldState;
                Draw.color();
            }
        }
    }

    /** Simple two-axis on-screen joystick. */
    private static class Joystick extends Group{
        private final Image base = new Image();
        private final Image knob = new Image();
        private final JoyListener listener;
        private float nx, ny;
        private ScrollPane scroll;
        private boolean scrollX, scrollY;

        Joystick(JoyListener listener){
            this.listener = listener;
            touchable = Touchable.enabled;
            TextureRegion circle = circleRegion();
            if(circle != null){
                base.setDrawable(new TextureRegionDrawable(circle));
                knob.setDrawable(new TextureRegionDrawable(circle));
            }
            base.setScaling(Scaling.fit);
            knob.setScaling(Scaling.fit);
            base.setColor(Color.valueOf("3a3f4a"));
            knob.setColor(Pal.accent);
            addChild(base);
            addChild(knob);
            setSize(200f, 200f);
            layoutChildren();
            addListener(new InputListener(){
                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    event.stop();
                    Element p = parent;
                    while(p != null && !(p instanceof ScrollPane)) p = p.parent;
                    if(p instanceof ScrollPane s){
                        scroll = s;
                        scrollX = s.isScrollingDisabledX();
                        scrollY = s.isScrollingDisabledY();
                        s.setScrollingDisabled(true, true);
                    }
                    dragging = true;
                    update(x, y);
                    return true;
                }

                @Override
                public void touchDragged(InputEvent event, float x, float y, int pointer){
                    event.stop();
                    update(x, y);
                }

                @Override
                public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                    event.stop();
                    dragging = false;
                    if(scroll != null){
                        scroll.setScrollingDisabled(scrollX, scrollY);
                        scroll = null;
                    }
                    nx = ny = 0f;
                    layoutChildren();
                    listener.move(0f, 0f);
                }
            });
        }

        private static @Nullable TextureRegion circleRegion;
        private boolean dragging;

        @Override
        public void layout(){
            super.layout();
            layoutChildren();
        }

        @Override
        public void act(float delta){
            super.act(delta);
            //Android can occasionally drop the final touchUp (finger slides off
            //the control, system gesture cancels the pointer, etc.).  When no
            //pointer is down, force the knob back to the exact base center so
            //the joystick never stays stuck at an old aim offset.
            if(!dragging && (nx != 0f || ny != 0f)){
                nx = ny = 0f;
                listener.move(0f, 0f);
            }
            layoutChildren();
        }

        private void layoutChildren(){
            float w = getWidth(), h = getHeight();
            if(w <= 0f || h <= 0f) return;
            float cx = w / 2f, cy = h / 2f;
            float diameter = Math.min(w, h) * 0.84f;
            float knobDiameter = diameter / 3f;
            base.setSize(diameter, diameter);
            base.setPosition(cx - diameter / 2f, cy - diameter / 2f);
            knob.setSize(knobDiameter, knobDiameter);
            float limitX = cx - knobDiameter / 2f - 4f;
            float limitY = cy - knobDiameter / 2f - 4f;
            knob.setPosition(cx + nx * limitX - knobDiameter / 2f,
                cy + ny * limitY - knobDiameter / 2f);
        }

        private static @Nullable TextureRegion circleRegion(){
            if(circleRegion == null){
                try{
                    Pixmap pm = new Pixmap(128, 128);
                    pm.fillCircle(64, 64, 62, Color.white.rgba8888());
                    Texture texture = new Texture(pm);
                    pm.dispose();
                    circleRegion = new TextureRegion(texture);
                }catch(Throwable ignored){
                }
            }
            return circleRegion;
        }

        private void update(float px, float py){
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float diameter = Math.min(getWidth(), getHeight()) * 0.84f;
            float knobDiameter = diameter / 3f;
            float limitX = cx - knobDiameter / 2f - 4f;
            float limitY = cy - knobDiameter / 2f - 4f;
            float nx = (px - cx) / limitX;
            float ny = (py - cy) / limitY;
            float len = (float)Math.sqrt(nx * nx + ny * ny);
            if(len > 1f){
                nx /= len;
                ny /= len;
                len = 1f;
            }
            this.nx = nx;
            this.ny = ny;
            layoutChildren();
            listener.move(nx, ny);
        }
    }
}
