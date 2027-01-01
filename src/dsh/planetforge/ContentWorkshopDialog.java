package dsh.planetforge;

import arc.*;
import arc.audio.Sound;
import arc.files.Fi;
import arc.func.*;
import arc.graphics.*;
import arc.graphics.g2d.TextureRegion;
import arc.graphics.g2d.TextureAtlas;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Lines;
import arc.input.*;
import arc.math.*;
import arc.math.geom.Vec2;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.core.UI;
import mindustry.ctype.*;
import mindustry.entities.Effect;
import mindustry.entities.bullet.BulletType;
import mindustry.game.EventType.ResizeEvent;
import mindustry.game.Rules;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import mindustry.world.Block;
import mindustry.world.blocks.defense.turrets.Turret;
import mindustry.world.blocks.defense.turrets.ItemTurret;
import mindustry.world.blocks.defense.turrets.LaserTurret;
import mindustry.world.blocks.defense.turrets.ReloadTurret;
import mindustry.world.blocks.distribution.Conveyor;
import mindustry.world.blocks.distribution.StackConveyor;
import mindustry.world.blocks.liquid.Conduit;
import mindustry.world.blocks.environment.Floor;
import mindustry.world.blocks.power.PowerGenerator;
import mindustry.world.blocks.power.Battery;
import mindustry.world.blocks.power.PowerNode;
import mindustry.world.blocks.power.BeamNode;
import mindustry.world.blocks.production.GenericCrafter;
import mindustry.world.blocks.power.ThermalGenerator;
import mindustry.world.blocks.storage.CoreBlock;
import mindustry.world.blocks.storage.StorageBlock;
import mindustry.world.blocks.defense.OverdriveProjector;
import mindustry.world.blocks.defense.MendProjector;
import mindustry.world.blocks.defense.ForceProjector;
import mindustry.world.blocks.defense.BaseShield;
import mindustry.world.blocks.defense.ShieldWall;
import mindustry.world.blocks.defense.Radar;
import mindustry.world.blocks.defense.BuildTurret;
import mindustry.world.blocks.defense.Wall;
import mindustry.world.blocks.units.RepairTurret;
import mindustry.world.blocks.units.RepairTower;
import mindustry.world.blocks.logic.LogicBlock;
import mindustry.world.blocks.distribution.ItemBridge;
import mindustry.world.blocks.distribution.Junction;
import mindustry.world.blocks.distribution.OverflowGate;
import mindustry.world.blocks.distribution.StackConveyor;
import mindustry.world.blocks.distribution.Conveyor;
import mindustry.world.blocks.liquid.Conduit;
import mindustry.world.blocks.liquid.LiquidRouter;
import mindustry.world.blocks.liquid.LiquidJunction;
import mindustry.world.blocks.units.UnitFactory;
import mindustry.world.meta.BuildVisibility;
import mindustry.world.meta.StatValues;
import mindustry.type.weather.ParticleWeather;

import java.lang.reflect.Field;
import java.util.Locale;

import static mindustry.Vars.*;

/**
 * Content workshop dialogs: custom buildings, custom units and other custom
 * content types (statuses, weather, items, liquids, game mechanics).
 *
 * All vanilla and installed mod content is listed and editable; saved changes
 * live in the mod config folder and are re-applied on startup.
 */
public class ContentWorkshopDialog extends BaseDialog{
    public static final String MODE_BLOCK = WorkshopContent.KIND_BLOCK;
    public static final String MODE_UNIT = WorkshopContent.KIND_UNIT;
    public static final String MODE_OTHER = "other";
    private static final int PAGE_CATEGORY = 0;
    private static final int PAGE_ITEMS = 1;
    private static final int PAGE_EDITOR = 2;
    private static final int PAGE_MECHANICS = 3;

    private interface SetFn{
        boolean set(String path, String value);
    }

    private final String mode;
    private String otherKind = WorkshopContent.KIND_STATUS;
    private String category = "turret";
    private @Nullable String categoryChoice;
    private int page = PAGE_CATEGORY;
    private String editorTab = "basic";
    private Content selected;
    private String selectedName;
    private @Nullable WorkshopContent.Visual visualDraft;
    private Content visualDraftFor;
    private @Nullable TurretVisualData turretVisualDraft;
    private Content turretVisualDraftFor;
    private @Nullable DrillVisualData drillVisualDraft;
    private Content drillVisualDraftFor;
    private @Nullable ConveyorVisualData conveyorVisualDraft;
    private Content conveyorVisualDraftFor;
    private @Nullable BlockTextureData blockTextureDraft;
    private Content blockTextureDraftFor;
    private @Nullable ConduitVisualData conduitVisualDraft;
    private Content conduitVisualDraftFor;
    private @Nullable DrillVisualData generatorVisualDraft;
    private Content generatorVisualDraftFor;
    /** Which per-texture settings groups are expanded (keys include the content name). */
    private final ObjectSet<String> visualExpanded = new ObjectSet<>();
    private int safeLeft, safeTop, safeRight, safeBottom;
    private int pickerDepth;
    private boolean pendingRebuild;
    private float lastW = -1f, lastH = -1f;
    private boolean lastPortrait;
    private @Nullable Cons2<String, String> bulletSetter;
    private @Nullable ScrollPane editorScroll;
    private String editorScrollKey = "";
    private @Nullable Sound lastPreviewSound;
    private final Runnable languageListener = this::onLanguageChanged;

    public ContentWorkshopDialog(String mode){
        super(titleFor(mode));
        this.mode = mode;
        //Custom units have no category level: open directly on the custom unit list.
        if(MODE_UNIT.equals(mode)) page = PAGE_ITEMS;
        setFillParent(true);
        background(Styles.black8);
        try{
            int[] insets = Core.graphics.getSafeInsets();
            float scale = Math.max(0.01f, Scl.scl(1f));
            if(insets != null && insets.length >= 4){
                safeLeft = Math.round(insets[0] / scale);
                safeTop = Math.round(insets[1] / scale);
                safeRight = Math.round(insets[2] / scale);
                safeBottom = Math.round(insets[3] / scale);
            }
        }catch(Throwable ignored){
        }
        if(Core.app.isAndroid()) safeTop = Math.max(safeTop, 24);
        applySafeInsets();
        cont.background(Styles.black8);

        Events.on(ResizeEvent.class, e -> {
            if(getScene() == null || isTextInputActive()) return;
            if(pickerDepth > 0){
                pendingRebuild = true;
                return;
            }
            updateSafeInsets();
            float w = uiWidth(), h = uiHeight();
            boolean portrait = w < h;
            boolean orientationChanged = portrait != lastPortrait;
            boolean widthChanged = lastW < 0f || Math.abs(w - lastW) > 24f;
            if(orientationChanged || widthChanged){
                lastW = w;
                lastH = h;
                lastPortrait = portrait;
                applySafeInsets();
                Core.app.post(() -> {
                    if(getScene() != null) rebuild();
                });
            }
        });
        lastW = uiWidth();
        lastH = uiHeight();
        lastPortrait = lastW < lastH;
        rebuild();
        LanguageManager.addChangeListener(languageListener);

        addListener(new InputListener(){
            @Override
            public boolean keyDown(InputEvent event, KeyCode key){
                if(key == KeyCode.escape || key == KeyCode.back){
                    goBack();
                    return true;
                }
                return false;
            }
        });
    }

    private static String titleFor(String mode){
        switch(mode){
            case MODE_BLOCK: return "自定义建筑";
            case MODE_UNIT: return "自定义单位";
            default: return "其他自定义";
        }
    }

    private static String modeTitle(String mode){
        return titleFor(mode);
    }

    private static String subtitleFor(String mode){
        switch(mode){
            case MODE_BLOCK: return "炮塔、钻机、传送带、管道、电力、防御、工厂、单位建筑与其他：原版与 MOD 通用";
            case MODE_UNIT: return "原版与 MOD 单位：属性、武器、子弹与外观";
            default: return "状态、天气、物资、液体与游戏机制：原版与 MOD 通用";
        }
    }

    @Override
    public void hide(){
        LanguageManager.removeChangeListener(languageListener);
        commitPendingVisualDrafts();
        if(WorkshopContent.dirty) WorkshopContent.save();
        super.hide();
    }

    /**
     * The outer editor's 保存 / close must commit the in-progress texture
     * animation drafts; otherwise edits such as texScale are only in the draft
     * object and disappear when the editor is reopened.
     */
    private void commitPendingVisualDrafts(){
        if(turretVisualDraft != null && turretVisualDraftFor instanceof Turret){
            Content target = turretVisualDraftFor;
            WorkshopContent.saveTurretVisualData(target, turretVisualDraft);
            WorkshopVisual.installCustomTurret(target, null);
        }
        if(drillVisualDraft != null && drillVisualDraftFor != null){
            WorkshopContent.saveDrillVisualData(drillVisualDraftFor, drillVisualDraft);
        }
        if(conveyorVisualDraft != null && conveyorVisualDraftFor != null){
            WorkshopContent.saveConveyorVisualData(conveyorVisualDraftFor, conveyorVisualDraft);
        }
        if(blockTextureDraft != null && blockTextureDraftFor != null){
            WorkshopContent.saveBlockTextureData(blockTextureDraftFor, blockTextureDraft);
        }
        if(conduitVisualDraft != null && conduitVisualDraftFor != null){
            WorkshopContent.saveConduitVisualData(conduitVisualDraftFor, conduitVisualDraft);
        }
        if(generatorVisualDraft != null && generatorVisualDraftFor != null){
            WorkshopContent.saveGeneratorVisualData(generatorVisualDraftFor, generatorVisualDraft);
        }
        turretVisualDraft = null;
        turretVisualDraftFor = null;
        drillVisualDraft = null;
        drillVisualDraftFor = null;
        conveyorVisualDraft = null;
        conveyorVisualDraftFor = null;
        blockTextureDraft = null;
        blockTextureDraftFor = null;
        conduitVisualDraft = null;
        conduitVisualDraftFor = null;
        generatorVisualDraft = null;
        generatorVisualDraftFor = null;
    }

    private void onLanguageChanged(){
        if(getScene() == null) return;
        if(pickerDepth > 0){
            pendingRebuild = true;
            return;
        }
        rebuild();
    }

    private void updateSafeInsets(){
        try{
            int[] insets = Core.graphics.getSafeInsets();
            float scale = Math.max(0.01f, Scl.scl(1f));
            if(insets != null && insets.length >= 4){
                safeLeft = Math.round(insets[0] / scale);
                safeTop = Math.round(insets[1] / scale);
                safeRight = Math.round(insets[2] / scale);
                safeBottom = Math.round(insets[3] / scale);
            }
        }catch(Throwable ignored){
        }
        if(Core.app.isAndroid()) safeTop = Math.max(safeTop, 24);
    }

    private void applySafeInsets(){
        cont.margin(8f + safeLeft, 8f, 8f + safeRight, 8f + safeBottom);
        if(safeTop > 0) titleTable.marginTop(safeTop);
    }

    private float uiWidth(){
        float w = Core.graphics == null ? 1280f : Core.graphics.getWidth() / Scl.scl(1f);
        if(Core.scene != null && Core.scene.getWidth() > 4f) w = Math.min(w, Core.scene.getWidth());
        return Math.max(240f, w);
    }

    private float uiHeight(){
        float h = Core.graphics == null ? 720f : Core.graphics.getHeight() / Scl.scl(1f);
        if(Core.scene != null && Core.scene.getHeight() > 4f) h = Math.min(h, Core.scene.getHeight());
        return Math.max(240f, h);
    }

    private boolean landscapeScreen(){
        return uiWidth() >= uiHeight() * 1.10f;
    }

    private boolean sideBySide(){
        return landscapeScreen() && uiWidth() >= 820f && uiHeight() >= 320f;
    }

    private boolean compact(){
        return uiWidth() < 620f;
    }

    private boolean shortScreen(){
        return uiHeight() < 560f;
    }

    private boolean isTextInputActive(){
        if(getScene() == null || getScene().getKeyboardFocus() == null) return false;
        return getScene().getKeyboardFocus() instanceof TextField;
    }

    /** Inner width available to the editor content; used to cap simulation window size. */
    private float simAvailableWidth(){
        float w = uiWidth() - safeLeft - safeRight;
        float outer = 16f;
        //cont margins (16), list/card, editor card margins (16), content margin (4), scrollbar reserve (10)
        float inner = w - 16f - outer - 4f - 10f;
        return Math.max(220f, inner);
    }

    /* ------------------------------------------------------------------ */
    /* Shared UI pieces                                                   */
    /* ------------------------------------------------------------------ */

    private Table card(){
        Table table = new Table(Styles.grayPanelDark);
        table.top().left();
        table.margin(8f);
        return table;
    }

    private Label hint(String text){
        Label l = new Label(text);
        l.setColor(Color.lightGray);
        try{
            l.setFontScale(0.88f);
        }catch(Throwable ignored){
        }
        l.setWrap(true);
        return l;
    }

    private void sectionTitle(Table table, String text){
        Label label = new Label(text);
        label.setColor(Pal.accent);
        table.add(label).left().padTop(6f).padBottom(3f).row();
        Image line = new Image(Tex.whiteui);
        line.setColor(1f, 1f, 1f, 0.10f);
        table.add(line).growX().height(1f).padBottom(5f).row();
    }

    private void addHeader(){
        Table header = new Table();
        header.left();
        header.margin(2f, 0f, 2f, 0f);
        Image bar = new Image(Tex.whiteui);
        bar.setColor(Pal.accent);
        header.add(bar).width(4f).growY().padRight(9f);

        Table titles = new Table();
        titles.left();
        Label title = new Label(modeTitle(mode));
        title.setColor(Color.white);
        try{
            title.setFontScale(shortScreen() ? 1f : 1.10f);
        }catch(Throwable ignored){
        }
        titles.add(title).left().row();
        if(!shortScreen()){
            Label sub = hint(subtitleFor(mode));
            titles.add(sub).left().width(Math.max(120f, uiWidth() - (compact() ? 180f : 360f))).row();
        }

        header.add(titles).left().growX().expandX();

        Table actions = new Table();
        float actionH = shortScreen() ? 44f : 50f;
        actions.button("返回", Icon.left, this::goBack).height(actionH);
        boolean compactHeader = compact();
        if(!compactHeader){
            header.add(actions).right().padLeft(8f);
        }

        if(compactHeader){
            header.row();
            header.add().width(4f).padRight(9f);
            header.add(actions).right().growX().padTop(5f);
        }

        cont.add(header).growX().pad(shortScreen() ? 4f : 8f, 8f, shortScreen() ? 3f : 6f, 8f).row();
        Image line = new Image(Tex.whiteui);
        line.setColor(1f, 1f, 1f, 0.14f);
        cont.add(line).growX().height(1f).pad(0f, 8f, shortScreen() ? 3f : 6f, 8f).row();
    }

    private void tabButton(Table parent, String label, boolean active, Runnable onClick){
        TextButton b = parent.button(label, onClick).height(42f).padRight(4f).get();
        if(active) b.getLabel().setColor(Pal.accent);
        else b.getLabel().setColor(Color.white);
    }

    /** Responsive 2~4 column wrapping tab grid without any scroll pane. */
    private void addTabGrid(Table target, String[] labels, String[] values, String active, Cons<String> onSelect, float availableWidth){
        boolean chinese = LanguageManager.isChinese();
        int cols = chinese
            ? (availableWidth >= 520f ? 4 : availableWidth >= 240f ? 3 : 2)
            : (availableWidth >= 520f ? 3 : 2);
        float cellW = Math.max(76f, (availableWidth - cols * 4f) / cols);
        int col = 0;
        for(int i = 0; i < labels.length; i++){
            String value = values == null ? labels[i] : values[i];
            Cell<TextButton> cell = target.button(labels[i], () -> onSelect.get(value)).height(chinese ? 36f : 40f).pad(2f);
            TextButton b = cell.get();
            if(!chinese) b.getLabel().setFontScale(0.88f);
            b.getLabel().setColor(active != null && active.equals(value) ? Pal.accent : Color.white);
            cell.width(cellW);
            if(++col >= cols){
                col = 0;
                target.row();
            }
        }
    }

    /** A flat list entry with a small icon and a single-line label. */
    private Button contentButton(@Nullable Drawable icon, String label, boolean active, Runnable action){
        Button b = new Button(Styles.flatTogglet);
        b.left();
        b.margin(4f, 6f, 4f, 6f);
        if(icon != null) b.image(icon).size(26f).padRight(6f);
        Label l = new Label(label);
        l.setColor(active ? Pal.accent : Color.white);
        try{
            l.setEllipsis(true);
        }catch(Throwable ignored){
        }
        b.add(l).left().growX().padRight(2f);
        b.clicked(action);
        return b;
    }

    /* ------------------------------------------------------------------ */
    /* Page construction                                                  */
    /* ------------------------------------------------------------------ */

    public void rebuild(){
        if(Core.scene == null || cont == null) return;
        //Edit-as-save: commit any open visual-editor draft before rebuilding
        //tabs / returning to the list / switching to another content.
        commitPendingVisualDrafts();
        ScrollPane oldScroll = editorScroll;
        float oldScrollY = oldScroll == null ? -1f : oldScroll.getScrollY();
        String oldKey = editorScrollKey;
        boolean keepScroll = oldScroll != null && oldScrollY > 0.5f
            && oldKey != null && oldKey.equals(editorScrollKey());
        editorScroll = null;
        closeSubDialogs();
        cont.clear();
        buttons.clear();
        addHeader();

        if(MODE_UNIT.equals(mode) && page == PAGE_CATEGORY){
            page = PAGE_ITEMS;
        }
        if(page == PAGE_CATEGORY){
            buildCategorySelectPage();
        }else if(page == PAGE_ITEMS){
            buildItemsPage();
        }else if(page == PAGE_MECHANICS){
            buildMechanicsPage();
        }else{
            buildEditorPage();
        }
        if(keepScroll){
            Core.app.post(() -> {
                if(editorScroll != null){
                    editorScroll.layout();
                    editorScroll.setScrollY(oldScrollY);
                    Core.app.post(() -> {
                        if(editorScroll != null) editorScroll.setScrollY(oldScrollY);
                    });
                }
            });
        }
    }

    private String editorScrollKey(){
        return page + "|" + (selectedName == null ? "" : selectedName) + "|" + editorTab;
    }

    private void goBack(){
        if(page == PAGE_EDITOR){
            page = PAGE_ITEMS;
            visualDraft = null;
            visualDraftFor = null;
            editorTab = "basic";
            rebuild();
        }else if(page == PAGE_ITEMS || page == PAGE_MECHANICS){
            if(MODE_UNIT.equals(mode) && page == PAGE_ITEMS){
                hide();
                return;
            }
            page = PAGE_CATEGORY;
            rebuild();
        }else{
            hide();
        }
    }

    /* ------------------------------------------------------------------ */
    /* New category -> item list -> full-screen editor flow               */
    /* ------------------------------------------------------------------ */

    private String categorySelectTitle(){
        switch(mode){
            case MODE_BLOCK: return "自定义建筑类别选择";
            case MODE_UNIT: return "自定义单位类别选择";
            default: return "其他自定义类别选择";
        }
    }

    private String[] selectableCategoryKeys(){
        if(MODE_BLOCK.equals(mode)) return WorkshopContent.blockCategoryKeys();
        if(MODE_UNIT.equals(mode)) return new String[0];
        return new String[]{WorkshopContent.KIND_STATUS, WorkshopContent.KIND_WEATHER, WorkshopContent.KIND_ITEM,
            WorkshopContent.KIND_LIQUID, "mechanics", "techtree"};
    }

    private String[] selectableCategoryNames(){
        if(MODE_BLOCK.equals(mode)){
            String[] keys = WorkshopContent.blockCategoryKeys();
            String[] names = new String[keys.length];
            for(int i = 0; i < keys.length; i++) names[i] = WorkshopContent.blockCategoryName(keys[i]);
            return names;
        }
        if(MODE_UNIT.equals(mode)) return new String[0];
        return new String[]{"状态", "天气", "物资", "液体", "游戏机制", "自定义科技树"};
    }

    private int selectableCategoryCount(String key){
        if(MODE_BLOCK.equals(mode)) return WorkshopContent.customBlocksFor(key).size;
        if(MODE_UNIT.equals(mode)) return WorkshopContent.customUnits().size;
        if("techtree".equals(key) || "mechanics".equals(key)) return 0;
        return WorkshopContent.customList(key).size;
    }

    private Drawable categoryIcon(String key){
        if(MODE_BLOCK.equals(mode)) return WorkshopContent.blockCategoryIcon(key);
        if(MODE_UNIT.equals(mode)) return Icon.icons.get("units");
        switch(key == null ? "" : key){
            case WorkshopContent.KIND_STATUS: return Icon.icons.get("effect");
            case WorkshopContent.KIND_WEATHER: return Icon.icons.get("rain", Icon.effect);
            case WorkshopContent.KIND_ITEM: return Icon.icons.get("box");
            case WorkshopContent.KIND_LIQUID: return Icon.icons.get("liquid");
            case "mechanics": return Icon.icons.get("settings");
            case "techtree": return Icon.icons.get("star");
            default: return Icon.effect;
        }
    }

    private static Drawable researchStripeDrawable;
    private static Texture researchStripeTexture;

    private static Drawable researchStripes(){
        if(researchStripeDrawable != null) return researchStripeDrawable;
        try{
            //Always prefer the unrotated runtime texture. TiledDrawable's
            //partial tile path ignores AtlasRegion.rotate; on Android the
            //packer may rotate our square sprite, which produced the garbled
            //vertical+diagonal stripes in the screenshot. A runtime 64px
            //texture has no rotation flag and tiles cleanly at 45 degrees.
            int size = 64;
            Pixmap pm = new Pixmap(size, size);
            Color yellow = Color.valueOf("f2c21a");
            Color dark = Color.valueOf("1a1a1a");
            for(int y = 0; y < size; y++){
                for(int x = 0; x < size; x++){
                    boolean yellowBand = (((x + y) / 16) & 1) == 0;
                    Color c = yellowBand ? yellow : dark;
                    pm.set(x, y, Color.rgba8888(c.r, c.g, c.b, c.a));
                }
            }
            researchStripeTexture = new Texture(pm);
            pm.dispose();
            TiledDrawable tiled = new TiledDrawable(new TextureRegion(researchStripeTexture));
            tiled.setTileSize(64f, 64f);
            researchStripeDrawable = tiled;
        }catch(Throwable t){
            try{
                //Fallback to the packed sprite only when runtime texture
                //creation fails, and only if it was not rotated by the packer.
                TextureRegion packed = Core.atlas == null ? null : Core.atlas.find("dsh-research-stripes");
                boolean packedRotated = packed instanceof arc.graphics.g2d.TextureAtlas.AtlasRegion ar && ar.rotate;
                if(packed != null && packed.found() && !packedRotated){
                    TiledDrawable tiled = new TiledDrawable(packed);
                    tiled.setTileSize(64f, 64f);
                    researchStripeDrawable = tiled;
                }else{
                    researchStripeDrawable = Styles.black;
                }
            }catch(Throwable ignored){
                researchStripeDrawable = Styles.black;
            }
        }
        return researchStripeDrawable;
    }

    private boolean isResearchLocked(String key){
        //All custom subcategories are now implemented and selectable:
        //status / weather / item / liquid / mechanics / tech tree.
        return false;
    }

    private void showResearchLocked(){
        ui.showInfoFade("研究中，未完成");
    }

    private void buildCategorySelectPage(){
        Table root = card();
        root.top().left();
        boolean compactH = shortScreen();
        root.margin(compactH ? 6f : 12f);
        float inner = Math.max(220f, uiWidth() - safeLeft - safeRight - 52f);

        Label title = new Label(categorySelectTitle());
        title.setColor(Pal.accent);
        try{
            title.setFontScale(compactH ? 1f : 1.16f);
        }catch(Throwable ignored){
        }
        root.add(title).left().padBottom(compactH ? 1f : 2f).row();
        String tip = MODE_BLOCK.equals(mode)
            ? "点击类别选中，再按「自定义列表」进入；原版 / MOD 自带的类别不可删除。"
            : "点击类别选中，再按「自定义列表」进入。";
        if(compactH) tip = "点击类别选中，再按「自定义列表」进入。";
        root.add(hint(tip)).width(inner).left().padBottom(compactH ? 2f : 6f).row();

        String[] keys = selectableCategoryKeys();
        String[] names = selectableCategoryNames();
        Table list = new Table();
        list.top().left();
        for(int i = 0; i < keys.length; i++){
            String key = keys[i];
            String name = names[i];
            boolean locked = isResearchLocked(key);
            Button row;
            if(locked) row = new Button(researchStripes());
            else row = new Button(Styles.flatTogglet);
            row.left();
            row.margin(compactH ? 4f : 8f, compactH ? 10f : 12f, compactH ? 4f : 8f, compactH ? 10f : 12f);
            Drawable icon = categoryIcon(key);
            if(icon != null) row.add(new Image(icon)).size(compactH ? 24f : 30f).padRight(compactH ? 6f : 10f);
            Label label = locked ? new Label(name, Styles.outlineLabel) : new Label(name);
            label.setColor(locked ? Color.white : (key.equals(categoryChoice) ? Pal.accent : Color.white));
            row.add(label).left().growX();
            String count = (MODE_OTHER.equals(mode) && ("techtree".equals(key) || "mechanics".equals(key)))
                ? "" : selectableCategoryCount(key) + " 项";
            if(locked){
                Label lockLabel = new Label("研究中", Styles.outlineLabel);
                lockLabel.setColor(Color.white);
                row.add(lockLabel).right().width(64f).padLeft(6f);
            }else if(!count.isEmpty()){
                //Do not use the wrapping hint() label here: a wrap-enabled
                //label in a shrink-to-fit button can oscillate between two
                //vertical layouts on Android, making the count appear to jump
                //draw twice. A fixed-width, non-wrapping label stays stable.
                Label countLabel = new Label(count);
                countLabel.setColor(Color.lightGray);
                countLabel.setWrap(false);
                try{
                    countLabel.setFontScale(0.88f);
                }catch(Throwable ignored){
                }
                row.add(countLabel).right().width(64f).padLeft(6f);
            }
            row.setChecked(!locked && key.equals(categoryChoice));
            if(locked){
                row.clicked(this::showResearchLocked);
            }else{
                row.clicked(() -> {
                    categoryChoice = key;
                    rebuild();
                });
            }
            list.add(row).growX().height(64f).padBottom(compactH ? 1f : 2f).row();
        }

        ScrollPane pane = new ScrollPane(list);
        pane.setFadeScrollBars(true);
        pane.setScrollingDisabled(true, false);
        pane.setForceScroll(false, false);
        root.add(pane).growX().grow().minHeight(0f).row();

        if(MODE_BLOCK.equals(mode)){
            //All building categories are now implemented; the research lock
            //(yellow/black stripes + "研究中，未完成") is no longer applied.
            Button add = new Button(Styles.flatTogglet);
            add.margin(6f, 12f, 6f, 12f);
            add.add(new Image(Icon.add)).size(26f).padRight(6f);
            Label addLabel = new Label("添加建造分类");
            add.add(addLabel);
            add.clicked(this::showAddBuildCategoryDialog);
            root.add(add).height(64f).growX().padTop(compactH ? 3f : 6f).row();
        }

        if(categoryChoice != null){
            Table actions = new Table();
            actions.left();
            float actionH = compactH ? 40f : 46f;
            actions.button("自定义列表", Icon.edit, this::enterChosenCategory).height(actionH).growX().padRight(4f);
            boolean custom = MODE_BLOCK.equals(mode) && BuildCategories.isCustom(categoryChoice);
            if(MODE_BLOCK.equals(mode)){
                TextButton del = actions.button("删除类别", Icon.trash, this::deleteChosenCategory)
                    .height(actionH).growX().get();
                del.setDisabled(!custom);
                if(!custom) del.getLabel().setColor(Color.gray);
            }
            root.add(actions).growX().padTop(4f).row();
            if(MODE_BLOCK.equals(mode) && !custom){
                root.add(hint("原版 / MOD 已有的类别不可删除。")).left().row();
            }
        }
        cont.add(root).grow().row();
    }

    private void enterChosenCategory(){
        if(categoryChoice == null) return;
        if(isResearchLocked(categoryChoice)){
            showResearchLocked();
            return;
        }
        if(MODE_BLOCK.equals(mode)){
            category = categoryChoice;
            selected = null;
            selectedName = null;
            visualDraft = null;
            visualDraftFor = null;
            editorTab = "basic";
            page = PAGE_ITEMS;
            rebuild();
        }else if(MODE_UNIT.equals(mode)){
            selected = null;
            selectedName = null;
            page = PAGE_ITEMS;
            rebuild();
        }else{
            if("techtree".equals(categoryChoice)){
                new TechTreePickerDialog().show();
                return;
            }
            if("mechanics".equals(categoryChoice)){
                page = PAGE_MECHANICS;
                rebuild();
                return;
            }
            otherKind = categoryChoice;
            selected = null;
            selectedName = null;
            page = PAGE_ITEMS;
            rebuild();
        }
    }

    private void deleteChosenCategory(){
        if(categoryChoice == null || isResearchLocked(categoryChoice) || !BuildCategories.isCustom(categoryChoice)) return;
        String id = categoryChoice;
        String name = WorkshopContent.blockCategoryName(id);
        ui.showConfirm("删除建造分类", "确定删除建造分类「" + name + "」吗？\n其中的自定义建筑会移到「功能」分类。", () -> {
            WorkshopContent.deleteBuildCategory(id);
            categoryChoice = null;
            rebuild();
        });
    }

    private static final String[][] BUILD_CATEGORY_ICONS = {
        {"effect", "效果"}, {"box", "箱子"}, {"star", "星形"}, {"logic", "逻辑"},
        {"book", "书"}, {"list", "列表"}, {"settings", "设置"}, {"image", "图像"},
        {"home", "主页"}, {"units", "单位"}, {"turret", "炮塔"}, {"power", "电力"}
    };

    private void showAddBuildCategoryDialog(){
        showBuildCategoryDialog(null);
    }

    private void showBuildCategoryDialog(@Nullable String editId){
        BuildCategories.Def editing = editId == null ? null : BuildCategories.get(editId);
        BaseDialog d = new BaseDialog(editing == null ? "添加建造分类" : "编辑建造分类");
        pickerDepth++;
        d.hidden(() -> {
            pickerDepth = Math.max(0, pickerDepth - 1);
            if(pendingRebuild){
                pendingRebuild = false;
                rebuild();
            }
        });

        Table box = new Table();
        box.top().left();
        float boxW = Math.min(600f, Math.max(280f, uiWidth() - 80f));
        Label nameLabel = new Label("类别名称");
        nameLabel.setColor(Color.lightGray);
        box.add(nameLabel).left().padBottom(2f).row();
        TextField nameField = new TextField(editing == null
            ? "新分类 " + (BuildCategories.all().size + 1) : editing.name);
        nameField.setMaxLength(40);
        box.add(nameField).width(Math.min(420f, boxW)).left().padBottom(8f).row();
        Label iconLabel = new Label("建造栏图标");
        iconLabel.setColor(Color.lightGray);
        box.add(iconLabel).left().padBottom(2f).row();

        final String[] picked = {editing == null ? "effect" : editing.icon};
        ButtonGroup<TextButton> group = new ButtonGroup<>();
        group.setMinCheckCount(1);
        group.setMaxCheckCount(1);
        Table icons = new Table();
        icons.left();
        int col = 0;
        for(String[] entry : BUILD_CATEGORY_ICONS){
            if(Icon.icons.get(entry[0]) == null) continue;
            TextButton b = icons.button(entry[1], Icon.icons.get(entry[0]), () -> picked[0] = entry[0])
                .size(112f, 44f).pad(2f).get();
            group.add(b);
            b.setChecked(entry[0].equals(picked[0]));
            if(++col % 4 == 0) icons.row();
        }
        box.add(icons).left().row();
        d.cont.add(box).width(boxW).left().pad(12f).row();

        d.buttons.button("@cancel", d::hide).size(160f, 48f);
        d.buttons.button("@ok", () -> {
            String name = nameField.getText() == null ? "" : nameField.getText().trim();
            if(name.isEmpty()){
                ui.showInfoFade("请输入类别名称");
                return;
            }
            String id;
            if(editing == null){
                id = WorkshopContent.addBuildCategory(name, picked[0]);
                categoryChoice = id;
            }else{
                id = editing.id;
                WorkshopContent.updateBuildCategory(id, name, picked[0]);
            }
            d.hide();
            rebuild();
        }).size(160f, 48f);
        d.closeOnBack();
        d.show();
    }

    private void buildMechanicsPage(){
        Table card = card();
        buildMechanics(card);
        cont.add(card).grow().row();
    }

    private void buildEditorPage(){
        Table editor = editorCard();
        cont.add(editor).grow().row();
    }

    private void buildItemsPage(){
        boolean compactH = shortScreen();
        Seq<? extends Content> items;
        if(MODE_BLOCK.equals(mode)){
            items = WorkshopContent.customBlocksFor(category);
        }else if(MODE_UNIT.equals(mode)){
            items = WorkshopContent.customUnits();
        }else{
            items = WorkshopContent.customList(otherKind);
        }
        if(selected != null && !containsItem(items, selected)){
            selected = null;
            selectedName = null;
        }

        boolean wide = landscapeScreen() && uiWidth() >= 760f;
        float listW = wide
            ? Math.max(240f, uiWidth() - safeLeft - safeRight - 60f - 240f)
            : Math.max(220f, uiWidth() - safeLeft - safeRight - 60f);

        Table listCard = card();
        listCard.top().left();
        Table titleRow = new Table();
        titleRow.left();
        Label title = new Label(itemListTitle());
        title.setColor(Pal.accent);
        try{
            title.setFontScale(compactH ? 1f : 1.08f);
        }catch(Throwable ignored){
        }
        titleRow.add(title).left().growX();
        if(MODE_BLOCK.equals(mode) && BuildCategories.isCustom(category)){
            titleRow.button("类别设置", Icon.settings, () -> showBuildCategoryDialog(category)).height(compactH ? 32f : 36f);
        }
        listCard.add(titleRow).growX().padBottom(2f).row();
        String listHint = (compactH || compact()) ? ("共 " + items.size + " 项")
            : itemListHint(items.size);
        listCard.add(hint(listHint)).width(Math.max(160f, listW - 24f)).left().wrap()
            .padBottom(compactH ? 2f : 4f).row();

        Table list = new Table();
        list.top().left();
        if(items.isEmpty()){
            list.add(hint("这里还没有自定义内容。\n点击右侧「导入原版」或「新建」开始制作。"))
                .width(Math.max(200f, listW - 30f)).left().pad(10f).row();
        }else{
            for(Content c : items){
                list.add(buildItemRow(c, Math.max(160f, listW - 220f))).growX().padBottom(2f).row();
            }
        }
        ScrollPane pane = new ScrollPane(list);
        pane.setFadeScrollBars(true);
        pane.setScrollingDisabled(true, false);
        pane.setForceScroll(false, false);
        listCard.add(pane).growX().grow().minHeight(0f).row();

        Table actions = buildItemActionPanel(wide);
        if(wide){
            Table body = new Table();
            body.add(listCard).grow().padRight(compactH ? 4f : 8f);
            body.add(actions).width(compactH ? 196f : 224f).growY();
            cont.add(body).grow().row();
        }else{
            cont.add(actions).growX().padBottom(compactH ? 3f : 6f).row();
            cont.add(listCard).grow().row();
        }
    }

    private boolean containsItem(Seq<? extends Content> items, Content content){
        for(Content c : items) if(c == content) return true;
        return false;
    }

    private String itemListTitle(){
        if(MODE_BLOCK.equals(mode)) return "自定义建筑 · " + WorkshopContent.blockCategoryName(category);
        if(MODE_UNIT.equals(mode)) return "自定义单位";
        return "自定义" + WorkshopContent.kindName(otherKind);
    }

    private String itemListHint(int count){
        String unit = MODE_BLOCK.equals(mode) ? "个自定义建筑" : MODE_UNIT.equals(mode) ? "个自定义单位" : "项";
        String s = "共 " + count + " " + unit + "；先点选一项，再按右侧「编辑」或「删除该项」。";
        if(MODE_BLOCK.equals(mode) && BuildCategories.isCustom(category)){
            s += " 此类别会出现在游戏内建造栏。";
        }
        return s;
    }

    private Button buildItemRow(Content c, float metaWidth){
        boolean compactH = shortScreen();
        Button b = new Button(Styles.flatTogglet);
        b.left();
        b.margin(compactH ? 3f : 6f, compactH ? 8f : 10f, compactH ? 3f : 6f, compactH ? 8f : 10f);
        try{
            if(c instanceof UnlockableContent u && u.uiIcon != null){
                b.add(new Image(new TextureRegionDrawable(u.uiIcon))).size(compactH ? 26f : 34f).padRight(compactH ? 6f : 10f);
            }
        }catch(Throwable ignored){
        }
        Table info = new Table();
        info.left();
        Label name = new Label(WorkshopContent.locName(c));
        name.setColor(c == selected ? Pal.accent : Color.white);
        info.add(name).left().row();
        Label meta = hint(itemMeta(c));
        info.add(meta).width(Math.max(160f, metaWidth)).left().wrap().row();
        b.add(info).left().growX();
        b.setChecked(c == selected);
        b.clicked(() -> {
            selected = c;
            selectedName = WorkshopContent.nameOf(c);
            visualDraft = null;
            visualDraftFor = null;
            editorTab = "basic";
            rebuild();
        });
        return b;
    }

    private String itemMeta(Content c){
        StringBuilder sb = new StringBuilder();
        if(c instanceof Block){
            WorkshopContent.Def def = WorkshopContent.defOf(c);
            long modified = def == null ? 0L : def.modifiedAt;
            String time = modified > 0L
                ? new java.text.SimpleDateFormat("yyyy.MM.dd HH:mm", java.util.Locale.getDefault())
                    .format(new java.util.Date(modified))
                : "未知";
            sb.append("修改时间：").append(time).append("  ·  ");
        }
        Seq<Planet> planets = CustomTechTrees.planetsContaining(WorkshopContent.nameOf(c));
        if(planets.isEmpty()){
            sb.append("未分配至星球科技树");
        }else{
            sb.append("星球科技树：");
            for(int i = 0; i < planets.size; i++){
                if(i > 0) sb.append("、");
                sb.append(planets.get(i).localizedName);
            }
        }
        return sb.toString();
    }

    private Table buildItemActionPanel(boolean wide){
        boolean compactH = shortScreen();
        float buttonH = compactH ? 40f : 48f;
        Table actions = card();
        actions.top().left();
        actions.margin(compactH ? 4f : 8f);
        boolean customBlockCategory = MODE_BLOCK.equals(mode) && BuildCategories.isCustom(category);
        boolean turretList = MODE_BLOCK.equals(mode) && "turret".equals(category);

        if(wide){
            actions.button("导入原版", Icon.book, this::importForCategory)
                .growX().height(buttonH).padBottom(compactH ? 2f : 4f).row();
            if(selected != null){
                actions.button("删除该项", Icon.trash, () -> confirmDelete(selected))
                    .growX().height(buttonH).padBottom(compactH ? 2f : 4f).row();
            }
            actions.button("新建", Icon.add, this::createBlankForCategory)
                .growX().height(buttonH).padBottom(compactH ? 2f : 4f).row();
            if(turretList && selected instanceof Turret){
                actions.button("导出该炮塔", Icon.upload, this::showSingleTurretExportDialog)
                    .growX().height(buttonH).padBottom(compactH ? 2f : 4f).row();
                actions.button("导出补丁", Icon.fileText, this::exportTurretPatch)
                    .growX().height(buttonH).padBottom(compactH ? 2f : 4f).row();
            }
            if(turretList){
                actions.button("导入炮塔", Icon.download, this::importSingleTurret)
                    .growX().height(buttonH).padBottom(compactH ? 2f : 4f).row();
            }
            if(selected != null){
                actions.button("编辑", Icon.edit, this::editSelected)
                    .growX().height(buttonH).padBottom(compactH ? 2f : 4f).row();
            }
            actions.add().grow().row();
            if(customBlockCategory && !compactH){
                actions.add(hint("自定义类别会出现在游戏内建造栏；未解锁时由星球科技树控制。"))
                    .growX().left().wrap().row();
            }
        }else{
            float smallH = compactH ? 40f : 46f;
            int col = 0;
            actions.button("导入原版", Icon.book, this::importForCategory).growX().height(smallH).pad(compactH ? 1f : 2f);
            col++;
            if(selected != null){
                actions.button("删除该项", Icon.trash, () -> confirmDelete(selected)).growX().height(smallH).pad(compactH ? 1f : 2f);
                if(++col % 2 == 0) actions.row();
            }
            actions.button("新建", Icon.add, this::createBlankForCategory).growX().height(smallH).pad(compactH ? 1f : 2f);
            if(++col % 2 == 0) actions.row();
            if(turretList && selected instanceof Turret){
                actions.button("导出该炮塔", Icon.upload, this::showSingleTurretExportDialog)
                    .growX().height(smallH).pad(compactH ? 1f : 2f);
                if(++col % 2 == 0) actions.row();
                actions.button("导出补丁", Icon.fileText, this::exportTurretPatch)
                    .growX().height(smallH).pad(compactH ? 1f : 2f);
                if(++col % 2 == 0) actions.row();
            }
            if(turretList){
                actions.button("导入炮塔", Icon.download, this::importSingleTurret)
                    .growX().height(smallH).pad(compactH ? 1f : 2f);
                if(++col % 2 == 0) actions.row();
            }
            if(selected != null){
                actions.button("编辑", Icon.edit, this::editSelected).growX().height(smallH).pad(compactH ? 1f : 2f);
                actions.row();
            }
        }
        return actions;
    }

    private void importForCategory(){
        if(MODE_BLOCK.equals(mode)) openOriginalBlockBrowser();
        else if(MODE_UNIT.equals(mode)) openOriginalUnitBrowser();
        else openOriginalOtherBrowser();
    }

    private void createBlankForCategory(){
        if(MODE_BLOCK.equals(mode)){
            if("conveyor".equals(category)) showConveyorBlankTypePicker();
            else if("liquid".equals(category)) showLiquidBlankTypePicker();
            else if("power".equals(category)) showPowerBlankTypePicker();
            else createBlankBlock();
        }
        else if(MODE_UNIT.equals(mode)) createBlankUnit();
        else createBlankOther();
    }

    private void showConveyorBlankTypePicker(){
        BaseDialog d = new BaseDialog("选择传送带类型");
        String[][] types = {
            {"物品带", "conveyor", "标准物品传送带（Conveyor）"},
            {"单物品块", "itemblock", "类似溢流门 / 装卸器，逐件处理物品"},
            {"物品桥", "itembridge", "物品桥 / 桥接传送"},
            {"交叉器", "itemjunction", "物流交叉 / 穿越节点（Junction）"}
        };
        for(String[] type : types){
            d.cont.button(type[0], Icon.list, () -> {
                d.hide();
                String dn = "新" + type[0] + " " + (WorkshopContent.defs.size + 1);
                Content created = WorkshopContent.createNewBlank(WorkshopContent.KIND_BLOCK,
                    "conveyor", dn, type[1]);
                finishCreated(created, dn);
            }).growX().height(46f).padTop(4f).row();
            d.cont.add(hint(type[2])).left().growX().wrap().padBottom(4f).row();
        }
        d.buttons.button("@cancel", Icon.cancel, d::hide).size(200f, 50f);
        d.closeOnBack();
        d.show();
    }

    private void showLiquidBlankTypePicker(){
        BaseDialog d = new BaseDialog("选择流体管道类型");
        String[][] types = {
            {"液体管道", "liquid", "标准流体管道（Conduit）"},
            {"液体块", "liquidblock", "类似液体路由器，可储存并分配少量液体"},
            {"液体交叉器", "liquidjunction", "液体交叉 / 穿越节点"},
            {"液体桥", "liquidbridge", "桥接流体管道"}
        };
        for(String[] type : types){
            d.cont.button(type[0], Icon.list, () -> {
                d.hide();
                String dn = "新" + type[0] + " " + (WorkshopContent.defs.size + 1);
                Content created = WorkshopContent.createNewBlank(WorkshopContent.KIND_BLOCK,
                    "liquid", dn, type[1]);
                finishCreated(created, dn);
            }).growX().height(46f).padTop(4f).row();
            d.cont.add(hint(type[2])).left().growX().wrap().padBottom(4f).row();
        }
        d.buttons.button("@cancel", Icon.cancel, d::hide).size(200f, 50f);
        d.closeOnBack();
        d.show();
    }

    private void showPowerBlankTypePicker(){
        BaseDialog d = new BaseDialog("选择电力建筑类型");
        String[][] types = {
            {"发电建筑", "powergenerator", "消耗物品 / 液体发电，或太阳能昼夜发电"},
            {"电池与连接", "powerjoint", "电力节点，可选择范围 / 直线连接、是否储电和容量"}
        };
        for(String[] type : types){
            d.cont.button(type[0], Icon.list, () -> {
                d.hide();
                String dn = "新" + type[0] + " " + (WorkshopContent.defs.size + 1);
                Content created = WorkshopContent.createNewBlank(WorkshopContent.KIND_BLOCK,
                    "power", dn, type[1]);
                finishCreated(created, dn);
            }).growX().height(46f).padTop(4f).row();
            d.cont.add(hint(type[2])).left().growX().wrap().padBottom(4f).row();
        }
        d.buttons.button("@cancel", Icon.cancel, d::hide).size(200f, 50f);
        d.closeOnBack();
        d.show();
    }

    private void editSelected(){
        if(selected == null) return;
        page = PAGE_EDITOR;
        editorTab = "basic";
        visualDraft = null;
        visualDraftFor = null;
        rebuild();
    }

    private void exportTurretPatch(){
        if(!(selected instanceof Turret)){
            ui.showInfoFade("请先选择一个炮塔。");
            return;
        }
        Content target = selected;
        if(!TurretPatchExport.canExport(target)){
            ui.showErrorMessage("无法导出地图补丁：" +
                (TurretPatchExport.lastError == null || TurretPatchExport.lastError.isEmpty()
                    ? "该炮塔没有原版模板" : TurretPatchExport.lastError));
            return;
        }
        String name = TurretPatchExport.suggestedFileName(target);
        FileChooser.save("zip").title("导出炮塔地图补丁").name(name).submit(file -> Core.app.post(() -> {
            if(TurretPatchExport.export(target, file)){
                ui.showInfoFade("已导出地图补丁：" + name + "（地图编辑器 → 地图资源 → 导入 ZIP）", 8f);
            }else{
                ui.showErrorMessage("导出地图补丁失败：" +
                    (TurretPatchExport.lastError == null || TurretPatchExport.lastError.isEmpty()
                        ? "未知错误" : TurretPatchExport.lastError));
            }
        }));
    }

    private void showSingleTurretExportDialog(){
        if(!(selected instanceof Turret)){
            ui.showInfoFade("请先选择一个炮塔。");
            return;
        }
        Content target = selected;
        BaseDialog d = new BaseDialog("导出单个炮塔");
        d.cont.background(Styles.black8);
        d.cont.add("选择导出格式").color(Color.lightGray).pad(10f).row();
        d.cont.button("JSON 框架文件夹（tech/ + turrets/）", Icon.folder, () -> {
            d.hide();
            showSingleTurretFolderLocation(target);
        }).growX().height(48f).pad(4f).row();
        d.cont.button("DSH 单文件（.json）", Icon.save, () -> {
            d.hide();
            String json = TurretTechIO.singleTurretJson(target);
            if(json == null){
                ui.showErrorMessage("导出失败：" +
                    (TurretTechIO.lastError == null || TurretTechIO.lastError.isEmpty() ? "未知错误" : TurretTechIO.lastError));
                return;
            }
            String name = WorkshopContent.nameOf(target) + "-dsh-turret";
            FileChooser.export(name, "json", file -> {
                try{
                    file.writeString(json);
                    Core.app.post(() -> ui.showInfoFade("已导出炮塔 DSH 文件：" + file.name(), 8f));
                }catch(Throwable t){
                    Log.err("[dsh-planet] single turret DSH export failed", t);
                    Core.app.post(() -> ui.showErrorMessage("导出失败：" + Strings.getFinalMessage(t)));
                }
            });
            ui.showInfoFade("请选择保存位置…", 5f);
        }).growX().height(48f).pad(4f).row();
        d.cont.add(hint("JSON 框架文件夹默认保存到 saves/exports/<炮塔标识>-turret-tech/；DSH 单文件可选保存位置，内容相同（含炮塔与它在各星球科技树中的节点）。"))
            .color(Color.lightGray).wrap().width(Math.min(760f, uiWidth() - 80f)).pad(8f).row();
        d.cont.button("取消", Icon.left, d::hide).width(160f).height(42f).padTop(8f);
        d.show();
    }

    private void showSingleTurretFolderLocation(Content target){
        BaseDialog dialog = new BaseDialog("选择 JSON 框架导出位置");
        dialog.cont.background(Styles.black8);
        dialog.cont.add("选择导出位置").color(Color.lightGray).pad(10f).row();
        dialog.cont.button("保存到应用目录（saves/exports）", Icon.save, () -> {
            dialog.hide();
            Fi folder = TurretTechIO.exportSingleTurretFolder(target);
            if(folder == null){
                ui.showErrorMessage("导出失败：" +
                    (TurretTechIO.lastError == null || TurretTechIO.lastError.isEmpty() ? "未知错误" : TurretTechIO.lastError));
            }else{
                ui.showInfoFade("已导出炮塔框架：" + folder.absolutePath(), 8f);
            }
        }).growX().height(46f).pad(4f).row();
        if(Core.app.isDesktop()){
            dialog.cont.add("将在所选文件夹内创建 <炮塔标识>-turret-tech 文件夹。").color(Color.lightGray)
                .wrap().width(Math.min(760f, uiWidth() - 60f)).padTop(4f).row();
            dialog.cont.button("选择其他文件夹…", Icon.folder, () -> {
                dialog.hide();
                chooseDesktopTurretExportFolder(target);
            }).growX().height(46f).pad(4f).row();
        }else{
            dialog.cont.add("Android 无 root 时无法访问应用数据目录；文件夹会保存到应用目录。如需保存到其他位置，请使用「DSH 单文件」导出。")
                .color(Color.lightGray).wrap().width(Math.min(760f, uiWidth() - 60f)).padTop(4f).row();
        }
        dialog.cont.button("取消", Icon.left, dialog::hide).width(160f).height(42f).padTop(8f);
        dialog.show();
    }

    private void chooseDesktopTurretExportFolder(Content target){
        Fi initial = null;
        try{
            String home = System.getProperty("user.home");
            if(home != null && !home.isEmpty()) initial = Core.files.absolute(home);
        }catch(Throwable ignored){
        }
        if(initial == null || !initial.exists() || !initial.isDirectory()){
            initial = Core.files.absolute(".");
        }
        final Fi[] current = {initial};
        BaseDialog dialog = new BaseDialog("选择炮塔框架导出文件夹");
        dialog.cont.background(Styles.black8);
        float w = Math.min(760f, uiWidth() - 70f);

        Label currentPath = new Label(current[0].absolutePath());
        currentPath.setWrap(true);
        currentPath.setColor(Pal.accent);
        dialog.cont.add(currentPath).width(w).pad(6f).row();

        Table pathRow = new Table();
        TextField pathField = new TextField("");
        pathField.setMessageText("输入文件夹路径");
        pathRow.add(pathField).growX().height(38f).padRight(6f);

        Table list = new Table();
        ScrollPane pane = new ScrollPane(list);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);

        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            Fi dir = current[0];
            currentPath.setText(dir.absolutePath());
            pathField.setText(dir.absolutePath());
            list.clear();

            Fi parent = dir.parent();
            if(parent != null && !parent.absolutePath().equals(dir.absolutePath())){
                list.button("上一级", Icon.upOpen, () -> {
                    current[0] = parent;
                    refresh[0].run();
                }).growX().left().height(36f).padBottom(2f).row();
            }
            Fi[] children = null;
            try{
                children = dir.list();
            }catch(Throwable ignored){
            }
            int directories = 0;
            if(children != null){
                for(Fi child : children){
                    if(!child.isDirectory()) continue;
                    directories++;
                    list.button(child.name(), Icon.folder, () -> {
                        current[0] = child;
                        refresh[0].run();
                    }).growX().left().height(36f).padBottom(2f).row();
                }
            }
            if(directories == 0){
                list.add("没有子文件夹，可直接选择当前文件夹。").color(Color.lightGray).left().pad(8f).row();
            }
        };

        Runnable go = () -> {
            String path = pathField.getText() == null ? "" : pathField.getText().trim();
            if(path.isEmpty()) return;
            Fi dir;
            try{
                dir = Core.files.absolute(path);
            }catch(Throwable t){
                ui.showInfoFade("路径无效");
                return;
            }
            if(!dir.exists() || !dir.isDirectory()){
                ui.showInfoFade("找不到文件夹：" + path);
                return;
            }
            current[0] = dir;
            refresh[0].run();
        };

        pathRow.button("前往", Icon.right, go).height(38f);
        dialog.cont.add(pathRow).width(w).pad(4f).row();
        dialog.cont.add(pane).size(w, Math.max(160f, Math.min(420f, uiHeight() - 300f))).pad(6f).row();
        dialog.cont.add("将在所选文件夹内创建 <炮塔标识>-turret-tech 文件夹。").color(Color.lightGray)
            .wrap().width(w).padTop(2f).row();

        Table actions = new Table();
        actions.button("选择当前文件夹", Icon.ok, () -> {
            dialog.hide();
            Core.app.post(() -> {
                Fi folder = TurretTechIO.exportSingleTurretFolderTo(target, current[0]);
                if(folder == null){
                    ui.showErrorMessage("导出失败：" +
                        (TurretTechIO.lastError == null || TurretTechIO.lastError.isEmpty() ? "未知错误" : TurretTechIO.lastError));
                }else{
                    ui.showInfoFade("已导出炮塔框架：" + folder.absolutePath(), 8f);
                }
            });
        }).size(220f, 44f).padRight(6f);
        actions.button("取消", Icon.left, dialog::hide).size(120f, 44f);
        dialog.cont.add(actions).padTop(8f).row();

        refresh[0].run();
        dialog.show();
    }

    private void importSingleTurret(){
        FileChooser.open("json", "zip").title("导入单个炮塔（DSH 文件或 JSON 框架）").submit(file -> Core.app.post(() -> {
            TurretTechIO.Pack pack = TurretTechIO.readFile(file);
            if(pack == null){
                ui.showErrorMessage("无法读取炮塔：" +
                    (TurretTechIO.lastError == null || TurretTechIO.lastError.isEmpty()
                        ? "不是有效的 DSH 导出或 JSON 框架" : TurretTechIO.lastError));
                return;
            }
            ObjectMap<String, String> remap;
            try{
                remap = TurretTechIO.importTurrets(pack);
                TurretTechIO.applyTechToExistingPlanets(pack, remap);
            }catch(Throwable t){
                Log.err("[dsh-planet] single turret import failed", t);
                ui.showErrorMessage("导入失败：" + Strings.getFinalMessage(t));
                return;
            }
            Content imported = null;
            if(pack.turrets != null){
                for(TurretTechIO.TurretData td : pack.turrets){
                    if(td == null) continue;
                    Content c = content.byName(remap.get(td.id, td.id));
                    if(c != null){
                        imported = c;
                        break;
                    }
                }
            }
            if(imported instanceof Block b){
                selected = imported;
                selectedName = WorkshopContent.nameOf(imported);
                category = WorkshopContent.blockCategory(b);
                page = PAGE_ITEMS;
                rebuild();
                ui.showInfoFade("已导入炮塔：" + WorkshopContent.locName(imported), 8f);
            }else{
                rebuild();
                ui.showInfoFade("导入包中没有可用的炮塔。");
            }
        }));
    }

    private void closeSubDialogs(){
        pickerDepth = 0;
        bulletSetter = null;
    }

    private void buildBlockPage(){
        Seq<Block> items = WorkshopContent.customBlocksFor(category);
        ensureSelected(items);
        Table listCard = card();
        Table tabs = new Table();
        tabs.left();
        addTabGrid(tabs, WorkshopContent.BLOCK_CATEGORY_NAMES, WorkshopContent.BLOCK_CATEGORIES, category, cat -> {
            category = cat;
            selected = null;
            editorTab = "basic";
            rebuild();
        }, sideBySide() ? (LanguageManager.isChinese() ? 264f : 304f) : Math.max(220f, uiWidth() - 40f));
        listCard.add(tabs).growX().padBottom(4f).row();
        listCard.add(hint("自定义建筑：" + items.size + " 个（「原版内容」可从原版与 MOD 建筑复制）")).left().growX().wrap().padBottom(4f).row();
        listCard.add().height(2f).row();
        listCard.add(buildContentList(items, "新建" + categoryName(category), this::createBlankForCategory, "原版内容", this::openOriginalBlockBrowser)).grow().row();
        addBody(listCard, this::editorCard);
    }

    private String categoryName(String cat){
        return WorkshopContent.blockCategoryName(cat);
    }

    private void buildUnitPage(){
        Seq<UnitType> items = WorkshopContent.customUnits();
        ensureSelected(items);
        Table listCard = card();
        listCard.add(hint("自定义单位：" + items.size + " 个（「原版内容」可从原版与 MOD 单位复制）")).left().growX().wrap().padBottom(4f).row();
        listCard.add(buildContentList(items, "新建单位", this::createBlankUnit, "原版内容", this::openOriginalUnitBrowser)).grow().row();
        addBody(listCard, this::editorCard);
    }

    private void buildOtherPage(){
        String[] tabs = {WorkshopContent.KIND_STATUS, WorkshopContent.KIND_WEATHER, WorkshopContent.KIND_ITEM,
            WorkshopContent.KIND_LIQUID, "mechanics", "techtree"};
        String[] names = {"状态", "天气", "物资", "液体", "游戏机制", "自定义科技树"};
        Table tabTable = new Table();
        tabTable.left();
        addTabGrid(tabTable, names, tabs, otherKind, kind -> {
            if("techtree".equals(kind)){
                new TechTreePickerDialog().show();
                return;
            }
            otherKind = kind;
            selected = null;
            editorTab = "basic";
            rebuild();
        }, Math.max(220f, uiWidth() - 40f));
        cont.add(tabTable).growX().pad(0f, 8f, 4f, 8f).row();

        if("mechanics".equals(otherKind)){
            Table editor = card();
            buildMechanics(editor);
            cont.add(editor).grow().row();
            return;
        }

        Seq<Content> items = WorkshopContent.customList(otherKind);
        ensureSelected(items);
        Table listCard = card();
        listCard.add(hint("自定义" + WorkshopContent.kindName(otherKind) + "：" + items.size + " 项（「原版内容」可复制原版与 MOD 内容）")).left().growX().wrap().padBottom(4f).row();
        listCard.add(buildContentList(items, "新建" + WorkshopContent.kindName(otherKind), this::createBlankOther, "原版内容", this::openOriginalOtherBrowser)).grow().row();
        addBody(listCard, this::editorCard);
    }

    private void addBody(Table listCard, Prov<Table> editorSupplier){
        if(sideBySide()){
            Table body = new Table();
            body.add(listCard).width(LanguageManager.isChinese() ? 280f : 320f).growY().padRight(8f);
            body.add(editorSupplier.get()).grow();
            cont.add(body).grow();
        }else{
            listCard.add().height(2f).row();
            cont.add(listCard).growX().maxHeight(210f).padBottom(6f).row();
            cont.add(editorSupplier.get()).growX().grow();
        }
    }

    private void ensureSelected(Seq<? extends Content> items){
        if(selected != null){
            boolean found = false;
            for(Content c : items){
                if(c == selected){
                    found = true;
                    break;
                }
            }
            if(found){
                selectedName = WorkshopContent.nameOf(selected);
                return;
            }
        }
        selected = null;
        if(selectedName != null){
            for(Content c : items){
                if(WorkshopContent.nameOf(c).equals(selectedName)){
                    selected = c;
                    return;
                }
            }
        }
        if(items.size > 0) selected = items.first();
    }

    private Table buildContentList(Seq<? extends Content> items, String createLabel, Runnable onCreate, String browseLabel, Runnable onBrowse){
        Table wrap = new Table();
        wrap.top().left();
        Table buttons = new Table();
        buttons.button(createLabel, Icon.add, onCreate).growX().height(42f).padRight(3f);
        buttons.button(browseLabel, Icon.book, onBrowse).growX().height(42f);
        wrap.add(buttons).growX().padBottom(5f).row();

        Table list = new Table();
        list.top().left();
        float listWidth = sideBySide() ? (LanguageManager.isChinese() ? 264f : 304f) : Math.max(220f, uiWidth() - 40f);
        int cols = listWidth >= 520f ? 4 : listWidth >= 360f ? 3 : 2;
        float cellW = Math.max(96f, (listWidth - cols * 4f) / cols);
        int col = 0;
        for(Content c : items){
            String label = WorkshopContent.locName(c);
            if(WorkshopContent.isCustom(c)) label = "★ " + label;
            Drawable icon = null;
            if(c instanceof UnlockableContent u && u.uiIcon != null){
                try{
                    icon = new TextureRegionDrawable(u.uiIcon);
                }catch(Throwable ignored){
                }
            }
            String finalLabel = label;
            list.add(contentButton(icon, finalLabel, c == selected, () -> selectContent(c)))
                .width(cellW).height(38f).pad(2f);
            if(++col >= cols){
                col = 0;
                list.row();
            }
        }
        if(items.size == 0) list.add(hint("没有自定义内容。\n点「新建」创建空白内容，或点「原版内容」从原版 / MOD 复制。")).left().growX().wrap().pad(8f).row();

        ScrollPane pane = new ScrollPane(list);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        wrap.add(pane).grow().minHeight(0f).row();
        return wrap;
    }

    private void selectContent(Content c){
        if(WorkshopContent.dirty) WorkshopContent.save();
        selected = c;
        selectedName = c != null ? WorkshopContent.nameOf(c) : null;
        editorTab = "basic";
        visualDraft = null;
        visualDraftFor = null;
        rebuild();
    }

    /* ------------------------------------------------------------------ */
    /* Editor shell                                                       */
    /* ------------------------------------------------------------------ */

    private Table editorCard(){
        Table card = card();
        if(selected == null){
            card.add(hint("请选择左侧的内容，或点击「新建」创建自定义内容。")).left().pad(10f).row();
            return card;
        }
        //header
        Table head = new Table();
        head.left();
        if(selected instanceof UnlockableContent u && u.uiIcon != null){
            head.image(u.uiIcon).size(46f).padRight(8f);
        }
        Table names = new Table();
        names.left();
        Label title = new Label(WorkshopContent.locName(selected));
        title.setColor(Color.white);
        names.add(title).left().row();
        String info = "标识 " + WorkshopContent.nameOf(selected) + "  ·  " + WorkshopContent.kindName(WorkshopContent.kindOf(selected)) + "  ·  " + sourceName(selected);
        if(WorkshopContent.isCustom(selected)) info += "  ·  自定义";
        names.add(hint(info)).left().growX().row();
        head.add(names).left().growX();
        if(WorkshopContent.isCustom(selected)){
            head.button("删除", Icon.trash, () -> confirmDelete(selected)).height(40f).padLeft(6f);
        }
        card.add(head).growX().padBottom(5f).row();

        //editor tabs
        Seq<String> tabs = new Seq<>();
        Seq<String> tabNames = new Seq<>();
        if(MODE_UNIT.equals(mode)){
            tabs.add("basic"); tabNames.add("基本属性");
            tabs.add("ammo"); tabNames.add("武器");
            tabs.add("props"); tabNames.add("其他属性");
        }else if(MODE_BLOCK.equals(mode)){
            tabs.add("basic"); tabNames.add("基本属性");
            tabs.add("function"); tabNames.add("功能");
            tabs.add("props"); tabNames.add("其他属性");
            if(selected instanceof Turret){
                tabs.add("visual"); tabNames.add("贴图动画");
            }else if(WorkshopContent.isDrillBlock(selected)){
                tabs.add("drillvisual"); tabNames.add("贴图动画");
            }else if((selected instanceof Conveyor || selected instanceof StackConveyor)
                && WorkshopContent.isCustom(selected)){
                tabs.add("conveyorvisual"); tabNames.add("贴图动画");
            }else if(selected instanceof Conduit && WorkshopContent.isCustom(selected)){
                tabs.add("conduitvisual"); tabNames.add("贴图编辑");
            }else if(selected instanceof PowerGenerator && WorkshopContent.isCustom(selected)){
                tabs.add("generatorvisual"); tabNames.add("贴图动画");
            }else if(selected instanceof Block && WorkshopContent.isCustom(selected)
                && WorkshopContent.hasEditableBlockTextures(selected)){
                tabs.add("blockvisual"); tabNames.add("贴图编辑");
            }
        }else{
            tabs.add("basic"); tabNames.add("基本属性");
            String kind = WorkshopContent.kindOf(selected);
            if(selected instanceof StatusEffect){
                tabs.add("relations"); tabNames.add("关联属性");
            }
            if(WorkshopContent.KIND_STATUS.equals(kind) || WorkshopContent.KIND_ITEM.equals(kind)
                || WorkshopContent.KIND_LIQUID.equals(kind) || WorkshopContent.KIND_WEATHER.equals(kind)){
                tabs.add("appearance"); tabNames.add("外观");
            }
            tabs.add("props"); tabNames.add("其他属性");
        }
        Table tabTable = new Table();
        tabTable.left();
        float tabWidth = Math.max(220f, uiWidth() - 40f);
        addTabGrid(tabTable, tabNames.toArray(String.class), tabs.toArray(String.class), editorTab, tab -> {
            editorTab = tab;
            rebuild();
        }, tabWidth);
        card.add(tabTable).growX().padBottom(4f).row();

        Table content = new Table();
        content.top().left();
        content.margin(2f);

        switch(editorTab){
            case "ammo":
                buildUnitWeapons(content);
                break;
            case "function":
                buildBlockFunctionTab(content);
                break;
            case "props":
                buildAllProps(content);
                break;
            case "visual":
                buildTurretVisualEditor(content);
                break;
            case "drillvisual":
                buildDrillVisualEditor(content);
                break;
            case "conveyorvisual":
                buildConveyorVisualEditor(content);
                break;
            case "blockvisual":
                buildBlockTextureEditor(content);
                break;
            case "conduitvisual":
                buildConduitVisualEditor(content);
                break;
            case "generatorvisual":
                buildGeneratorVisualEditor(content);
                break;
            case "relations":
                buildStatusRelations(content);
                break;
            case "appearance":
                buildOtherAppearance(content);
                break;
            default:
                if(MODE_UNIT.equals(mode)) buildUnitBasic(content);
                else if(MODE_BLOCK.equals(mode)) buildBlockBasic(content);
                else buildOtherBasic(content);
                break;
        }

        ScrollPane pane = new ScrollPane(content);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        editorScroll = pane;
        editorScrollKey = editorScrollKey();
        card.add(pane).grow().minHeight(0f).row();
        return card;
    }

    private String sourceName(Content c){
        try{
            if(c.minfo == null || c.minfo.mod == null) return "原版";
            if(c.minfo.mod.meta != null && c.minfo.mod.meta.displayName != null){
                return String.valueOf(c.minfo.mod.meta.displayName);
            }
            return c.minfo.mod.name;
        }catch(Throwable t){
            return "未知来源";
        }
    }

    private void confirmDelete(Content c){
        WorkshopContent.Def def = WorkshopContent.defOf(c);
        if(def == null) return;
        ui.showConfirm("删除自定义内容", "确定删除「" + WorkshopContent.locName(c) + "」吗？\n已放置在存档中的该内容会变为隐藏，重启游戏后彻底移除。", () -> {
            WorkshopContent.deleteCustom(def);
            selected = null;
            selectedName = null;
            visualDraft = null;
            rebuild();
        });
    }

    private SetFn contentSetter(){
        return (path, value) -> {
            boolean ok = WorkshopContent.setProperty(selected, path, value);
            if(!ok){
                WorkshopContent.lastError = "无法设置属性：" + path + " = " + value;
            }
            return ok;
        };
    }

    /* ------------------------------------------------------------------ */
    /* Basic editors                                                      */
    /* ------------------------------------------------------------------ */

    private void addBlockCategoryAssignment(Table t){
        addBlockCategoryAssignment(t, "建造分类");
    }

    private void addBlockCategoryAssignment(Table t, String labelOverride){
        if(!(selected instanceof Block b)) return;
        Table row = new Table();
        row.left();
        row.add(new Label(labelOverride)).color(Pal.accent).width(150f).left();
        String key = WorkshopContent.blockCategory(b);
        String label = BuildCategories.isCustom(key)
            ? WorkshopContent.blockCategoryName(key) + "（自定义）" : WorkshopContent.blockCategoryName(key) + "（自动）";
        row.add(new Label(label)).left().growX();
        row.button("选择分类", Icon.edit, this::showBlockCategoryPicker).height(38f);
        t.add(row).growX().padBottom(6f).row();
    }

    private void showBlockCategoryPicker(){
        if(!(selected instanceof Block b)) return;
        boolean turret = b instanceof Turret;
        BaseDialog d = new BaseDialog(turret ? "炮塔分类" : "建造分类");
        pickerDepth++;
        d.hidden(() -> {
            pickerDepth = Math.max(0, pickerDepth - 1);
            if(pendingRebuild){
                pendingRebuild = false;
                rebuild();
            }
        });
        Table list = new Table();
        list.top().left();
        String current = BuildCategories.isCustom(WorkshopContent.blockCategory(b)) ? WorkshopContent.blockCategory(b) : "";
        if(turret){
            for(int i = 0; i < WorkshopContent.BLOCK_CATEGORIES.length; i++){
                String nativeKey = WorkshopContent.BLOCK_CATEGORIES[i];
                Button row = new Button(Styles.flatTogglet);
                row.left();
                row.margin(8f, 14f, 8f, 14f);
                Drawable icon = WorkshopContent.blockCategoryIcon(nativeKey);
                if(icon != null) row.add(new Image(icon)).size(26f).padRight(8f);
                row.add(new Label(WorkshopContent.BLOCK_CATEGORY_NAMES[i])).left().growX();
                row.setChecked(nativeKey.equals(WorkshopContent.blockCategory(b)));
                row.clicked(() -> {
                    WorkshopContent.setBlockCategory(selected, nativeKey);
                    category = nativeKey;
                    d.hide();
                    rebuild();
                });
                list.add(row).growX().height(50f).padBottom(3f).row();
            }
        }else{
            Button auto = new Button(Styles.flatTogglet);
            auto.left();
            auto.margin(8f, 14f, 8f, 14f);
            auto.add(new Label("自动（按原版 / MOD 类型）")).left().growX();
            auto.setChecked(current.isEmpty());
            auto.clicked(() -> {
                WorkshopContent.setBlockCategory(selected, "");
                category = WorkshopContent.blockCategory((Block)selected);
                d.hide();
                rebuild();
            });
            list.add(auto).growX().height(50f).padBottom(3f).row();
        }

        for(BuildCategories.Def def : BuildCategories.all()){
            Button row = new Button(Styles.flatTogglet);
            row.left();
            row.margin(8f, 14f, 8f, 14f);
            Drawable icon = BuildCategories.iconFor(def.id);
            if(icon != null) row.add(new Image(icon)).size(26f).padRight(8f);
            row.add(new Label(def.name)).left().growX();
            row.setChecked(def.id.equals(current));
            row.clicked(() -> {
                WorkshopContent.setBlockCategory(selected, def.id);
                category = def.id;
                d.hide();
                rebuild();
            });
            list.add(row).growX().height(50f).padBottom(3f).row();
        }
        if(BuildCategories.all().isEmpty()){
            list.add(hint("尚未添加自定义建造分类。可在「自定义建筑类别选择」页面底部添加。"))
                .width(Math.max(240f, Math.min(520f, uiWidth() - 120f))).left().pad(8f).row();
        }
        ScrollPane pane = new ScrollPane(list);
        pane.setFadeScrollBars(true);
        pane.setScrollingDisabled(true, false);
        pane.setForceScroll(false, false);
        d.cont.add(pane).width(Math.min(560f, uiWidth() - 80f)).height(Math.min(460f, uiHeight() - 180f)).pad(10f).row();
        d.buttons.button("@back", Icon.left, d::hide).size(200f, 50f);
        d.closeOnBack();
        d.show();
    }

    private void addDrillModeRow(Table t){
        if(!WorkshopContent.isDrillBlock(selected)) return;
        sectionTitle(t, "钻探模式");
        String current = WorkshopContent.drillMode(selected);
        Table row = new Table();
        row.left();
        addDrillModeButton(row, "对地", WorkshopContent.DRILL_MODE_GROUND, current);
        addDrillModeButton(row, "对墙", WorkshopContent.DRILL_MODE_WALL, current);
        addDrillModeButton(row, "抽水模式", WorkshopContent.DRILL_MODE_PUMP, current);
        t.add(row).left().growX().row();
        String tip;
        if(WorkshopContent.DRILL_MODE_WALL.equals(current)){
            tip = "对墙：面向建筑旋转方向的墙面开采；贴图动画默认朝右（发射激光 / 钻头的一侧在右），激光 / 等离子钻机与墙壁粉碎机不旋转钻头。Drill 类模板切换对墙后也会开采前方墙体掉落的矿物。";
        }else if(WorkshopContent.DRILL_MODE_PUMP.equals(current)){
            tip = "抽水模式：使用抽水逻辑；抽取液体在「功能」页的“抽取液体”中设置。原生 Pump / SolidPump / Fracker 模板会自动使用该模式。";
        }else{
            tip = "对地：检测钻机下方及周围地面的矿物并开采，适用于气动 / 冲击 / 爆破钻头等；贴图动画可给钻头设置旋转速度。";
        }
        t.add(hint(tip)).left().growX().wrap().padBottom(3f).row();
        t.add(hint("实际生产逻辑取决于模板类型（Drill / BeamDrill / WallCrafter / Pump）；切换模式同时影响贴图动画的默认朝向和「功能」页。"))
            .left().growX().wrap().padBottom(3f).row();
    }

    private void addDrillModeButton(Table row, String label, String mode, String current){
        boolean checked = mode.equals(current);
        TextButton b = row.button((checked ? "✓ " : "") + label, Styles.flatTogglet, () -> {
            WorkshopContent.setDrillMode(selected, mode);
            rebuild();
        }).height(38f).padRight(4f).get();
        b.setChecked(checked);
    }

    private void buildBlockBasic(Table t){
        SetFn set = contentSetter();
        if(selected instanceof Turret){
            buildTurretBasic(t);
            return;
        }
        addTextFieldRow(t, selected, "localizedName", "显示名称", set);
        addBlockIconRow(t);
        addTextFieldRow(t, selected, "description", "描述", set);
        addBlockCategoryAssignment(t);
        if(WorkshopContent.isDefenseMechanism(selected)){
            buildDefenseBasic(t);
            return;
        }
        if(selected instanceof ThermalGenerator){
            sectionTitle(t, "地形要求（原版 ThermalGenerator Attribute）");
            addFieldByName(t, selected, "attribute", set);
            addSliderField(t, selected, "minEfficiency", "最低地形属性总和", 0f, 20f, 0.1f, 2, set);
            addBoolField(t, selected, "floating", "可悬浮（不接触地面）", set);
            t.add(hint("原版规则：tile.getLinkedTilesAs(this).sumf(other -> other.floor().attributes.get(attribute)) > minEfficiency 才能放置；例如涡轮冷凝器要求 Attribute.steam。"))
                .left().growX().wrap().row();
        }
        addDrillModeRow(t);
        sectionTitle(t, "基础数值");
        addSliderField(t, selected, "health", "生命值", 1f, 20000f, 1f, 0, set);
        addSliderField(t, selected, "armor", "护甲", 0f, 30f, 0.5f, 1, set);
        addSliderField(t, selected, "size", "尺寸（放置后需重启）", 1f, 8f, 1f, 0, set);
        addSliderField(t, selected, "buildTime", "建造时间", 0f, 1200f, 1f, 0, set);
        addRequirementsRow(t);
        addTextFieldRow(t, selected, "category", "分类（枚举名）", set);
        addFieldByName(t, selected, "buildVisibility", set);
        sectionTitle(t, "常用开关");
        if(WorkshopContent.isNonRotatingItemTransport(selected)){
            t.add(hint("单物品块 / 物品桥固定方向，放置时不会随滚轮旋转。"))
                .left().growX().wrap().row();
        }else{
            addBoolField(t, selected, "rotate", "可旋转", set);
        }
        addBoolField(t, selected, "solid", "实体", set);
        addBoolField(t, selected, "update", "需要更新", set);
        addBoolField(t, selected, "destructible", "可摧毁", set);
        addBoolField(t, selected, "hasItems", "可存物品", set);
        addBoolField(t, selected, "configurable", "可配置", set);
        addBoolField(t, selected, "saveConfig", "保存配置", set);
        addSliderField(t, selected, "itemCapacity", "物品容量", 0f, 2000f, 1f, 0, set);
        addSliderField(t, selected, "liquidCapacity", "液体容量", 0f, 2000f, 1f, 0, set);

        if(selected instanceof mindustry.world.blocks.production.Drill){
            sectionTitle(t, "钻机属性");
            addSliderField(t, selected, "drillTime", "挖掘时间", 10f, 3600f, 5f, 0, set);
            addSliderField(t, selected, "tier", "挖掘等级", 0f, 10f, 1f, 0, set);
            addSliderField(t, selected, "hardnessDrillMultiplier", "硬度倍率", 0f, 100f, 1f, 0, set);
            addSliderField(t, selected, "range", "范围", 1f, 20f, 1f, 0, set);
            addSliderField(t, selected, "liquidBoostIntensity", "液体加速", 0f, 5f, 0.05f, 2, set);
            addBoolField(t, selected, "drawMineItem", "绘制矿物", set);
        }else if(selected instanceof mindustry.world.blocks.production.BeamDrill){
            sectionTitle(t, "光束钻机属性");
            addSliderField(t, selected, "drillTime", "钻探时间", 10f, 3600f, 5f, 0, set);
            addSliderField(t, selected, "tier", "挖掘等级", 0f, 10f, 1f, 0, set);
            if(WorkshopContent.DRILL_MODE_WALL.equals(WorkshopContent.drillMode(selected))){
                addSliderField(t, selected, "range", "钻探范围（格）", 1f, 20f, 1f, 0, set);
                addSliderField(t, selected, "laserWidth", "激光宽度", 0.01f, 1f, 0.01f, 2, set);
            }else if(WorkshopContent.DRILL_MODE_GROUND.equals(WorkshopContent.drillMode(selected))){
                t.add(hint("对地模式：开采建筑下方及周围地面矿物，不显示对墙模式专用的钻探范围与激光宽度。"))
                    .left().growX().wrap().row();
            }
            addSliderField(t, selected, "optionalBoostIntensity", "液体加速强度", 0f, 5f, 0.05f, 2, set);
        }else{
            sectionTitle(t, "分类常用属性");
            //The generic list below covers all remaining fields; here the most used
            //numbers are exposed as sliders for quick adjustment.
            addSliderFieldIfExists(t, selected, "speed", "速度", 0f, 100f, 0.1f, 2, set);
            addSliderFieldIfExists(t, selected, "range", "范围", 0f, 2000f, 5f, 0, set);
            addSliderFieldIfExists(t, selected, "reload", "装填 / 间隔", 0f, 600f, 0.5f, 1, set);
            addSliderFieldIfExists(t, selected, "craftTime", "制作时间", 0f, 1200f, 1f, 0, set);
            addSliderFieldIfExists(t, selected, "powerProduction", "发电量", 0f, 10000f, 1f, 0, set);
            addSliderFieldIfExists(t, selected, "liquidCapacity", "液体容量", 0f, 5000f, 1f, 0, set);
            addSliderFieldIfExists(t, selected, "itemCapacity", "物品容量", 0f, 5000f, 1f, 0, set);
        }
        if(selected instanceof Conveyor && WorkshopContent.isCustom(selected)){
            sectionTitle(t, "传送带");
            addToggleRow(t, "堆叠传送带", WorkshopContent.stackConveyor(selected), on -> {
                WorkshopContent.setStackConveyor(selected, on);
                ui.showInfoFade(on ? "已启用堆叠传送带，新放置 / 重新进入世界后生效"
                    : "已切换回普通传送带，新放置 / 重新进入世界后生效");
            });
            t.button("复制原版堆叠贴图到贴图目录", Icon.download, () -> {
                int n = WorkshopContent.copyVanillaStackTextures(selected);
                ui.showInfoFade("已复制 " + n + " 张原版堆叠贴图到 workshop-textures");
            }).height(36f).left().padTop(3f).row();
            t.add(hint("开启后使用原版 StackConveyor 的堆叠运输逻辑；导入的普通传送带模板仍保留，新放置或重新进入世界后生效。")).left().growX().wrap().row();
            Field junction = WorkshopProps.findField(selected.getClass(), "junctionReplacement");
            if(junction != null){
                addFieldRow(t, selected, "junctionReplacement", junction, set, "交叉段（Junction 替换）");
            }
            Field bridge = WorkshopProps.findField(selected.getClass(), "bridgeReplacement");
            if(bridge != null){
                addFieldRow(t, selected, "bridgeReplacement", bridge, set, "桥接段（Bridge 替换）");
            }
        }
        if(selected instanceof Conduit && WorkshopContent.isCustom(selected)){
            sectionTitle(t, "流体管道");
            Field junction = WorkshopProps.findField(selected.getClass(), "junctionReplacement");
            if(junction != null){
                addFieldRow(t, selected, "junctionReplacement", junction, set, "交叉段（Junction 替换）");
            }
            Field bridge = WorkshopProps.findField(selected.getClass(), "bridgeReplacement");
            if(bridge != null){
                addFieldRow(t, selected, "bridgeReplacement", bridge, set, "桥接段（Bridge 替换）");
            }
            Field rotBridge = WorkshopProps.findField(selected.getClass(), "rotBridgeReplacement");
            if(rotBridge != null){
                addFieldRow(t, selected, "rotBridgeReplacement", rotBridge, set, "旋转桥接段（Rot Bridge）");
            }
        }
        if(selected instanceof WorkshopPowerJoint){
            sectionTitle(t, "电力连接与储存");
            addBoolField(t, selected, "autolink", "范围自动连接（关闭=手动直线连接）", set);
            addSliderField(t, selected, "laserRange", "连接范围", 1f, 30f, 1f, 0, set);
            addSliderField(t, selected, "maxNodes", "最大连接数", 1f, 20f, 1f, 0, set);
            addBoolField(t, selected, "storePower", "储存电力（电池）", set);
            addSliderField(t, selected, "storageCapacity", "储存电量", 0f, 100000f, 100f, 0, set);
        }
        if(WorkshopContent.isCustom(selected)
            && !(selected instanceof PowerGenerator && !(selected instanceof WorkshopGenerator))){
            t.button("地形放置…", Icon.map, this::showTerrainRulesDialog)
                .height(38f).left().padTop(3f).row();
        }
        buildBlockEffectSection(t, set);
        t.add().height(12f).row();
        t.add(hint("「其他属性」中可编辑该类其余所有 public 字段，包括 MOD 新增字段。")).left().growX().wrap().row();
    }

    /** Basic-properties effect section shared by drills and any other block exposing these fields. */
    private void buildBlockEffectSection(Table t, SetFn set){
        if(!(selected instanceof Block)) return;
        String[] names = {"updateEffect", "updateEffectChance", "drillEffect", "drillEffectChance", "drillEffectRnd"};
        boolean any = false;
        for(String name : names){
            if(WorkshopProps.findField(selected.getClass(), name) != null){
                any = true;
                break;
            }
        }
        if(!any) return;
        sectionTitle(t, "特效");
        t.add(hint("运行特效在钻探过程中按概率播放，产出特效在挖出物品时按概率播放。效果列表中还加入了自制的「dshMiningSpark（星尘钻探）」与「dshMiningRing（矿脉脉冲）」。"))
            .left().growX().wrap().padBottom(3f).row();
        String[][] fields = {
            {"updateEffect", "运行特效"},
            {"updateEffectChance", "运行特效概率"},
            {"drillEffect", "产出特效"},
            {"drillEffectChance", "产出特效概率"},
            {"drillEffectRnd", "产出特效随机范围"}
        };
        for(String[] entry : fields){
            Field f = WorkshopProps.findField(selected.getClass(), entry[0]);
            if(f != null) addFieldRow(t, selected, entry[0], f, set, entry[1]);
        }
        t.button("套用「星尘钻探」特效预设", Icon.effect, () -> {
            if(WorkshopProps.findField(selected.getClass(), "updateEffect") != null) set.set("updateEffect", "dshMiningSpark");
            if(WorkshopProps.findField(selected.getClass(), "updateEffectChance") != null) set.set("updateEffectChance", "0.18");
            if(WorkshopProps.findField(selected.getClass(), "drillEffect") != null) set.set("drillEffect", "dshMiningRing");
            if(WorkshopProps.findField(selected.getClass(), "drillEffectChance") != null) set.set("drillEffectChance", "0.25");
            rebuild();
        }).height(40f).left().padTop(4f).row();
    }

    /** New, focused basic editor for custom turrets. */
    private void buildTurretBasic(Table t){
        if(!(selected instanceof Turret turret)) return;
        SetFn set = contentSetter();

        addTextFieldRow(t, selected, "localizedName", "名称", set);
        addBlockIconRow(t);
        addDescriptionArea(t, "description", set);
        addBlockCategoryAssignment(t, "炮塔分类");

        sectionTitle(t, "基础数值");
        addSliderField(t, selected, "health", "生命", 1f, 200000f, 1f, 0, set);
        addSliderField(t, selected, "armor", "护甲", 0f, 100f, 0.5f, 1, set);
        addNumberWithSuffix(t, "尺寸", String.valueOf(Math.round(turret.size)), "²", text -> {
            try{
                float v = Mathf.clamp(Float.parseFloat(text.trim()), 1f, 20f);
                set.set("size", String.valueOf(Math.round(v)));
            }catch(Throwable ignored){
            }
        });
        addRequirementsRow(t);
        addSliderField(t, selected, "buildTime", "建造时间", 0f, 1200f, 1f, 0, set);

        sectionTitle(t, "弹药与射击");
        int shotsStored = Math.max(1, Math.round((float)turret.maxAmmo / Math.max(1, turret.ammoPerShot)));
        addNumberWithSuffix(t, "弹药容量（发）", String.valueOf(shotsStored), "发", text -> {
            try{
                int shots = Math.max(1, Integer.parseInt(text.trim()));
                set.set("maxAmmo", String.valueOf(Math.max(1, shots * Math.max(1, turret.ammoPerShot))));
            }catch(Throwable ignored){
            }
        });
        addNumberWithSuffix(t, "每发弹药", String.valueOf(turret.ammoPerShot), "物资", text -> {
            try{
                int perShot = Math.max(1, Integer.parseInt(text.trim()));
                int shotsKept = Math.max(1, Math.round((float)turret.maxAmmo / Math.max(1, turret.ammoPerShot)));
                set.set("ammoPerShot", String.valueOf(perShot));
                set.set("maxAmmo", String.valueOf(Math.max(1, shotsKept * perShot)));
            }catch(Throwable ignored){
            }
        });
        addSliderField(t, selected, "maxAmmo", "最大弹药（物资）", 1f, 5000f, 1f, 0, set);
        addSliderField(t, selected, "liquidCapacity", "液体容量", 0f, 5000f, 1f, 0, set);
        addSliderField(t, selected, "range", "索敌范围（攻击范围）", 0f, 4000f, 5f, 0, set);
        addScaledField(t, selected, "reload", "开火速率（秒）", 1f / 60f, 2, 0f, set);
        addBoolField(t, selected, "consumeAmmoOnce", "每轮射击只消耗一次弹药", set);
        addSliderField(t, selected, "shoot.shots", "齐射弹药量（每轮射击弹药）", 1f, 80f, 1f, 0, set);
        addScaledField(t, selected, "shoot.shotDelay", "齐射间隔（秒）", 1f / 60f, 2, 0f, set);
        addScaledField(t, selected, "shoot.firstShotDelay", "首发延迟（秒）", 1f / 60f, 2, 0f, set);
        addSliderField(t, selected, "inaccuracy", "射击误差（散布角）", 0f, 180f, 1f, 0, set);
        addSliderField(t, selected, "shootCone", "射击误差（炮口偏转）", 0f, 180f, 1f, 0, set);

        t.add(new Label("电力消耗")).color(Pal.accent).left().padTop(5f).row();
        addNumberWithSuffix(t, "电力消耗（每秒）",
            arc.util.Strings.autoFixed(WorkshopContent.turretPowerConsumption(turret), 2),
            "电力/秒", text -> {
                try{
                    float value = Math.max(0f, Float.parseFloat(text.trim()));
                    if(WorkshopContent.setTurretPowerConsumption(selected, value)){
                        WorkshopContent.save();
                    }
                }catch(Throwable ignored){
                }
            });
        t.add(hint("大于 0 时炮塔需要接入电力才能正常装填 / 开火；设为 0 表示不消耗电力。"))
            .left().growX().wrap().padBottom(3f).row();

        sectionTitle(t, "热量与目标");
        addToggleRow(t, "热量是否需求", turret.heatRequirement > 0f, on -> {
            set.set("heatRequirement", on ? "1" : "-1");
            rebuild();
        });
        if(turret.heatRequirement > 0f){
            addSliderField(t, selected, "heatRequirement", "热量需求值", 0.1f, 500f, 1f, 0, set);
        }
        addSliderField(t, selected, "maxHeatEfficiency", "最大热量效率", 0f, 20f, 0.1f, 1, set);
        addBoolField(t, selected, "targetAir", "对空", set);
        addBoolField(t, selected, "targetGround", "对地", set);
        addBoolField(t, selected, "targetBlocks", "对建筑", set);
        addBoolField(t, selected, "playerControllable", "玩家可操控", set);

        t.add().height(8f).row();
        t.add(hint("「其他属性」中不再重复显示以上基础属性；弹药 / 冷却液 / 燃料等建筑功能在「功能」页配置。"))
            .left().growX().wrap().row();
    }

    /** Imported turret mini-icon shown in the turret list, editor header and database. */
    private void addBlockIconRow(Table t){
        if(!(selected instanceof UnlockableContent u)) return;
        boolean itemIcon = selected instanceof mindustry.type.Item;
        boolean weatherIcon = selected instanceof mindustry.type.Weather;
        String what = itemIcon ? "物资" : weatherIcon ? "天气" : "建筑";
        WorkshopContent.Def def = WorkshopContent.defOf(selected);
        boolean hasCustom = def != null && def.icon != null && !def.icon.isEmpty();
        float w = Core.graphics == null ? 1280f : Core.graphics.getWidth() / Scl.scl(1f);
        boolean tight = w < 430f;
        Runnable remove = () -> {
            if(WorkshopContent.setCustomIcon(selected, "")){
                ui.showInfoFade("已移除" + what + "小图标");
            }
            rebuild();
        };
        Table row = new Table();
        row.left();
        if(u.uiIcon != null){
            try{
                row.image(new TextureRegionDrawable(u.uiIcon)).size(46f).padRight(8f);
            }catch(Throwable ignored){
            }
        }
        row.button("导入" + what + "小图标", Icon.file, this::importBlockIcon).height(38f);
        if(hasCustom && !tight){
            row.button("移除", Icon.cancel, remove).height(38f).padLeft(4f);
        }
        t.add(row).left().growX().row();
        if(hasCustom && tight){
            t.button("移除小图标", Icon.cancel, remove).height(36f).left().row();
        }
        t.add(hint(itemIcon
            ? "物资小图标会显示在物品列表、库存、需求与科技树等位置；建议导入透明背景的方形 PNG（如 32×32 或 64×64）。"
            : weatherIcon
                ? "天气小图标会显示在天气列表、数据库与天气详情等位置；建议导入透明背景的方形 PNG（如 64×64）。"
                : "小图标显示在建筑列表、详情标题、预放置和修复模式等位置；建议导入透明背景的方形 PNG（如 64×64），fullIcon 会按建筑尺寸自动缩放。"))
            .left().growX().wrap().padBottom(4f).row();
    }

    private void importBlockIcon(){
        if(selected == null) return;
        boolean itemIcon = selected instanceof mindustry.type.Item;
        boolean weatherIcon = selected instanceof mindustry.type.Weather;
        String what = itemIcon ? "物资" : weatherIcon ? "天气" : "建筑";
        FileChooser.open("png").title("选择" + what + "小图标").submit(file -> Core.app.post(() -> {
            if(selected == null) return;
            String saved = WorkshopVisual.importTexture(file, WorkshopContent.nameOf(selected) + "-icon");
            if(saved == null){
                ui.showInfoFade("导入失败：" + (WorkshopContent.lastError == null ? "" : WorkshopContent.lastError));
                return;
            }
            if(WorkshopContent.setCustomIcon(selected, saved)){
                ui.showInfoFade(what + "小图标已更新");
                rebuild();
            }else{
                ui.showInfoFade("小图标已保存，但未能立即应用");
            }
        }));
    }

    private void buildUnitBasic(Table t){
        SetFn set = contentSetter();
        addTextFieldRow(t, selected, "localizedName", "显示名称", set);
        addTextFieldRow(t, selected, "description", "描述", set);
        sectionTitle(t, "基础数值");
        addSliderField(t, selected, "health", "生命值", 1f, 200000f, 1f, 0, set);
        addSliderField(t, selected, "armor", "护甲", 0f, 50f, 0.5f, 1, set);
        addSliderField(t, selected, "speed", "移动速度", 0f, 20f, 0.05f, 2, set);
        addSliderField(t, selected, "hitSize", "碰撞尺寸", 1f, 60f, 0.5f, 1, set);
        addSliderField(t, selected, "drag", "阻力", 0f, 1f, 0.01f, 2, set);
        addSliderField(t, selected, "accel", "加速度", 0f, 2f, 0.01f, 2, set);
        addSliderField(t, selected, "rotateSpeed", "旋转速度", 0f, 30f, 0.1f, 2, set);
        addSliderField(t, selected, "range", "攻击范围", 0f, 2000f, 5f, 0, set);
        addSliderField(t, selected, "itemCapacity", "物品容量", 0f, 500f, 1f, 0, set);
        addSliderField(t, selected, "mineTier", "采矿等级", 0f, 10f, 1f, 0, set);
        addSliderField(t, selected, "mineSpeed", "采矿速度", 0f, 50f, 0.1f, 2, set);
        addSliderField(t, selected, "buildSpeed", "建造速度", 0f, 50f, 0.1f, 2, set);
        addSliderField(t, selected, "payloadCapacity", "载荷容量", 0f, 1000f, 1f, 0, set);
        sectionTitle(t, "常用开关");
        addBoolField(t, selected, "flying", "飞行", set);
        addBoolField(t, selected, "lowAltitude", "低空", set);
        addBoolField(t, selected, "targetAir", "攻击空军", set);
        addBoolField(t, selected, "targetGround", "攻击地面", set);
        addBoolField(t, selected, "targetBlocks", "攻击建筑", set);
        addBoolField(t, selected, "useUnitCap", "占用单位上限", set);
        addBoolField(t, selected, "canBoost", "可加速", set);
        addBoolField(t, selected, "playerControllable", "玩家可控", set);
        addBoolField(t, selected, "logicControllable", "逻辑可控", set);
        addBoolField(t, selected, "allowedInPayloads", "允许载荷", set);
        t.add().height(12f).row();
    }

    /** Appearance tab for status / item / liquid / weather (moved out of Basic). */
    private void buildOtherAppearance(Table t){
        SetFn set = contentSetter();
        t.add(hint("外观页集中管理颜色、特效、音效与展示相关字段；玩法数值仍在基本属性。"))
            .left().growX().wrap().padBottom(4f).row();
        switch(WorkshopContent.kindOf(selected)){
            case WorkshopContent.KIND_STATUS:
                sectionTitle(t, "状态外观");
                addFieldByName(t, selected, "color", set);
                addFieldByName(t, selected, "effect", set);
                addFieldByName(t, selected, "applyEffect", set);
                addFieldByName(t, selected, "applyColor", set);
                addSliderField(t, selected, "effectChance", "特效概率", 0f, 1f, 0.01f, 2, set);
                addBoolField(t, selected, "parentizeEffect", "特效随单位父级", set);
                addBoolField(t, selected, "parentizeApplyEffect", "施加特效随单位父级", set);
                addBoolField(t, selected, "applyExtend", "重复施加也显示特效", set);
                addBoolField(t, selected, "outline", "描边", set);
                break;
            case WorkshopContent.KIND_ITEM:
                sectionTitle(t, "物资外观");
                addFieldByName(t, selected, "color", set);
                addSliderField(t, selected, "frames", "动画帧数", 0f, 32f, 1f, 0, set);
                addSliderField(t, selected, "transitionFrames", "过渡帧数", 0f, 16f, 1f, 0, set);
                addSliderField(t, selected, "frameTime", "帧间隔", 1f, 120f, 1f, 0, set);
                break;
            case WorkshopContent.KIND_LIQUID:
                sectionTitle(t, "液体外观");
                addFieldByName(t, selected, "color", set);
                addFieldByName(t, selected, "gasColor", set);
                addFieldByName(t, selected, "barColor", set);
                addFieldByName(t, selected, "lightColor", set);
                addFieldByName(t, selected, "particleEffect", set);
                addSliderField(t, selected, "particleSpacing", "粒子间距", 0f, 100f, 0.5f, 1, set);
                addFieldByName(t, selected, "vaporEffect", set);
                addFieldByName(t, selected, "effect", set);
                break;
            case WorkshopContent.KIND_WEATHER:
                sectionTitle(t, "天气外观");
                addWeatherTextureRow(t);
                addFieldByName(t, selected, "sound", set);
                addSliderField(t, selected, "soundVol", "音量", 0f, 1f, 0.01f, 2, set);
                addSliderField(t, selected, "soundVolMin", "最小音量", 0f, 1f, 0.01f, 2, set);
                addSliderField(t, selected, "soundVolOscMag", "音量波动幅度", 0f, 1f, 0.01f, 2, set);
                addSliderField(t, selected, "soundVolOscScl", "音量波动缩放", 0f, 200f, 0.5f, 1, set);
                addSliderField(t, selected, "opacityMultiplier", "不透明度", 0f, 3f, 0.05f, 2, set);
                if(selected instanceof ParticleWeather){
                    sectionTitle(t, "粒子天气参数（原版粒子算法）");
                    addFieldByName(t, selected, "color", set);
                    addSliderField(t, selected, "sizeMin", "最小粒子尺寸", 0f, 300f, 0.5f, 1, set);
                    addSliderField(t, selected, "sizeMax", "最大粒子尺寸", 0f, 300f, 0.5f, 1, set);
                    addSliderField(t, selected, "density", "密度（越小越密）", 1f, 100000f, 10f, 0, set);
                    addSliderField(t, selected, "yspeed", "纵向速度", -50f, 50f, 0.05f, 2, set);
                    addSliderField(t, selected, "xspeed", "横向速度", -50f, 50f, 0.05f, 2, set);
                    addSliderField(t, selected, "minAlpha", "最小透明度", 0f, 1f, 0.01f, 2, set);
                    addSliderField(t, selected, "maxAlpha", "最大透明度", 0f, 1f, 0.01f, 2, set);
                    addSliderField(t, selected, "baseSpeed", "风速速度", 0f, 100f, 0.1f, 2, set);
                    addBoolField(t, selected, "useWindVector", "使用风向向量", set);
                    addBoolField(t, selected, "randomParticleRotation", "随机粒子旋转", set);
                    addBoolField(t, selected, "drawParticles", "绘制粒子", set);
                    addBoolField(t, selected, "drawNoise", "绘制噪声层", set);
                    addFieldByName(t, selected, "noiseColor", set);
                }
                break;
            default:
                break;
        }
    }

    /** Particle-weather texture import (uses vanilla ParticleWeather rendering). */
    private void addWeatherTextureRow(Table t){
        if(!(selected instanceof ParticleWeather weather)){
            t.add(hint("当前天气模板不是 ParticleWeather（粒子型天气），没有可替换的粒子纹理；可导入雪 / 沙尘 / 孢子等粒子型天气模板，或使用「新建 → 天气」创建的粒子天气。"))
                .left().growX().wrap().row();
            return;
        }
        sectionTitle(t, "天气纹理（原版粒子算法）");
        String file = WorkshopContent.weatherTexture(selected);
        boolean hasTexture = file != null && !file.isEmpty();
        Table row = new Table();
        row.left();
        TextureRegion region = weather.region;
        if(region != null && region.found()){
            arc.scene.ui.Image image = new Image(new TextureRegionDrawable(region));
            image.setScaling(Scaling.fit);
            row.add(image).size(56f).padRight(8f);
        }
        row.button(hasTexture ? "替换天气纹理" : "导入天气纹理", Icon.file, this::importWeatherTexture).height(38f);
        if(hasTexture){
            row.button("清除", Icon.cancel, () -> {
                WorkshopContent.setWeatherTexture(selected, "");
                rebuild();
            }).height(38f).padLeft(4f);
        }
        t.add(row).left().growX().row();
        t.add(hint("天气纹理会作为 ParticleWeather.region 使用，绘制完全走原版 drawParticles：种子 0、按相机视野面积 / density × intensity 计算数量，每粒子随机 size/alpha/位置，按 wind 时间平移、sin 横向摆动并取模回绕，再以方形 Draw.rect 旋转绘制。"))
            .left().growX().wrap().padBottom(4f).row();
    }

    private void importWeatherTexture(){
        if(!(selected instanceof ParticleWeather)) return;
        FileChooser.open("png").title("选择天气纹理").submit(file -> Core.app.post(() -> {
            if(selected == null) return;
            String saved = WorkshopVisual.importTexture(file, WorkshopContent.nameOf(selected) + "-weather");
            if(saved == null){
                ui.showInfoFade("天气纹理导入失败：" + (WorkshopContent.lastError == null ? "" : WorkshopContent.lastError));
                return;
            }
            WorkshopContent.setWeatherTexture(selected, saved);
            ui.showInfoFade("天气纹理已更新");
            rebuild();
        }));
    }

    /** StatusEffect affinity / opposite relation editor. */
    private void buildStatusRelations(Table t){
        if(!(selected instanceof StatusEffect status)) return;
        SetFn set = contentSetter();
        sectionTitle(t, "状态关联 / 互斥");
        addSliderField(t, selected, "transitionDamage", "默认关联转化伤害（新关联初始值）", 0f, 10000f, 1f, 0, set);
        t.add(hint("关联状态（affinities）是反应，例如原版 burning（燃烧）与 tarred（焦油 / 石油）是关联而非互斥：burning 的关联反应造成 8 点穿甲伤害并刷新燃烧，tarred→burning 会延长燃烧。每条关联状态可以单独编辑伤害、特效、结果状态与持续时间。互斥状态（opposites）会互相抵消。"))
            .left().growX().wrap().padBottom(4f).row();
        buildStatusRelationList(t, status, true, "关联状态（affinities）", "添加关联状态…");
        buildStatusRelationList(t, status, false, "互斥状态（opposites）", "添加互斥状态…");
    }

    private void buildStatusRelationList(Table t, StatusEffect status, boolean affinity,
                                         String title, String addText){
        sectionTitle(t, title);
        if(affinity){
            Seq<StatusReaction> reactions = WorkshopContent.statusReactions(status);
            if(reactions.isEmpty()){
                t.add(hint("当前没有关联状态。")).left().pad(4f).row();
            }
            for(StatusReaction reaction : reactions){
                StatusEffect related = content.statusEffects().find(s -> s != null && s.name.equals(reaction.target));
                if(related == null) continue;
                Table row = new Table();
                row.left();
                if(related.uiIcon != null){
                    arc.scene.ui.Image icon = new Image(new TextureRegionDrawable(related.uiIcon));
                    icon.setScaling(Scaling.fit);
                    row.add(icon).size(24f).padRight(6f);
                }
                row.add(new Label(WorkshopContent.locName(related))).left().width(130f);
                String summary = "伤害 " + formatNumber(reaction.damage, 1) + (reaction.pierce ? " 穿甲" : "")
                    + " · 特效 " + (reaction.effect == null || reaction.effect.isEmpty() ? "无" : reaction.effect)
                    + " · 结果 " + (reaction.resultStatus == null || reaction.resultStatus.isEmpty() ? "不变"
                    : content.statusEffects().find(s -> s != null && s.name.equals(reaction.resultStatus)) == null
                        ? reaction.resultStatus
                        : WorkshopContent.locName(content.statusEffects().find(s -> s != null && s.name.equals(reaction.resultStatus)))
                    + ("none".equals(reaction.timing) ? "" : "add".equals(reaction.timing)
                    ? "（累加" + (reaction.cap > 0 ? "，上限 " + formatNumber(reaction.cap, 0) : "") + "）"
                    : "（固定 " + formatNumber(reaction.duration, 0) + "）"));
                row.add(hint(summary)).left().growX().wrap();
                row.button("编辑效果…", Icon.edit, () -> showStatusReactionDialog(status, reaction)).height(36f).padLeft(4f);
                if(WorkshopContent.isCustom(related)){
                    row.button("编辑状态", Icon.edit, () -> {
                        selected = related;
                        selectedName = WorkshopContent.nameOf(related);
                        editorTab = "basic";
                        rebuild();
                    }).height(36f).padLeft(4f);
                }
                row.button("移除", Icon.cancel, () -> {
                    Seq<StatusReaction> next = WorkshopContent.statusReactions(status);
                    next.remove(r -> r != null && reaction.target.equals(r.target));
                    WorkshopContent.setStatusReactions(status, next);
                    rebuild();
                }).height(36f).padLeft(4f);
                t.add(row).left().growX().padBottom(3f).row();
            }
            t.button(addText, Icon.add, () -> showContentPicker("选择关联状态",
                contentCandidates(StatusEffect.class), picked -> {
                    if(picked instanceof StatusEffect related && related != status){
                        Seq<String> next = WorkshopContent.statusRelations(status, true);
                        if(!next.contains(related.name)){
                            next.add(related.name);
                            WorkshopContent.setStatusRelations(status, true, next);
                        }
                    }
                    rebuild();
                })).height(38f).left().padTop(3f).padBottom(5f).row();
            return;
        }
        Seq<String> names = WorkshopContent.statusRelations(status, affinity);
        if(names.isEmpty()){
            t.add(hint("当前没有" + (affinity ? "关联" : "互斥") + "状态。")).left().pad(4f).row();
        }
        for(String name : names){
            StatusEffect related = content.statusEffects().find(s -> s != null && s.name.equals(name));
            if(related == null) continue;
            Table row = new Table();
            row.left();
            if(related.uiIcon != null){
                arc.scene.ui.Image icon = new Image(new TextureRegionDrawable(related.uiIcon));
                icon.setScaling(Scaling.fit);
                row.add(icon).size(24f).padRight(6f);
            }
            row.add(new Label(WorkshopContent.locName(related))).left().width(150f);
            if(WorkshopContent.isCustom(related)){
                row.button("编辑状态", Icon.edit, () -> {
                    selected = related;
                    selectedName = WorkshopContent.nameOf(related);
                    editorTab = "basic";
                    rebuild();
                }).height(36f).padLeft(4f);
            }
            row.button("移除", Icon.cancel, () -> {
                Seq<String> next = names.copy();
                next.remove(name);
                WorkshopContent.setStatusRelations(selected, affinity, next);
                rebuild();
            }).height(36f).padLeft(4f);
            t.add(row).left().growX().padBottom(3f).row();
        }
        t.button(addText, Icon.add, () -> {
            showContentPicker("选择" + (affinity ? "关联" : "互斥") + "状态",
                contentCandidates(StatusEffect.class), picked -> {
                    if(picked instanceof StatusEffect related && related != status){
                        Seq<String> next = WorkshopContent.statusRelations(status, affinity);
                        if(!next.contains(related.name)){
                            next.add(related.name);
                            WorkshopContent.setStatusRelations(status, affinity, next);
                        }
                    }
                    rebuild();
                });
        }).height(38f).left().padTop(3f).padBottom(5f).row();
    }

    private void showStatusReactionDialog(StatusEffect status, StatusReaction source){
        BaseDialog d = new BaseDialog("编辑关联反应");
        pickerDepth++;
        d.hidden(() -> {
            pickerDepth = Math.max(0, pickerDepth - 1);
            if(pendingRebuild){
                pendingRebuild = false;
                rebuild();
            }
        });
        StatusReaction reaction = source.copy();
        Table box = new Table();
        box.top().left();
        box.add(hint("当单位同时带有当前状态与「" + WorkshopContent.locName(
            content.statusEffects().find(s -> s != null && s.name.equals(reaction.target))) + "」并重新施加当前状态时触发。")).left().growX().wrap().padBottom(4f).row();

        Table damageRow = new Table();
        damageRow.left();
        damageRow.add(new Label("关联伤害")).left().width(150f);
        TextField damageField = new TextField(String.valueOf(reaction.damage));
        damageField.setMaxLength(12);
        damageField.changed(() -> {
            try{
                reaction.damage = Math.max(0f, Float.parseFloat(damageField.getText().trim()));
                WorkshopContent.updateStatusReaction(status, reaction);
            }catch(Throwable ignored){
            }
        });
        damageRow.add(damageField).width(120f).padRight(10f);
        CheckBox pierceBox = new CheckBox("穿甲伤害");
        pierceBox.setChecked(reaction.pierce);
        pierceBox.changed(() -> {
            reaction.pierce = pierceBox.isChecked();
            WorkshopContent.updateStatusReaction(status, reaction);
        });
        damageRow.add(pierceBox).left();
        box.add(damageRow).growX().padBottom(3f).row();

        Table effectRow = new Table();
        effectRow.left();
        effectRow.add(new Label("反应特效")).left().width(150f);
        TextButton effectButton = effectRow.button(reaction.effect == null || reaction.effect.isEmpty()
            ? "无" : reaction.effect, () -> {}).height(36f).get();
        effectButton.clicked(() -> showSpecialPicker("选择反应特效", WorkshopProps.effectNames(),
            Icon.effect, picked -> {
                reaction.effect = picked;
                effectButton.setText(picked);
                WorkshopContent.updateStatusReaction(status, reaction);
            }, 1));
        effectRow.button("清除", Icon.cancel, () -> {
            reaction.effect = "";
            effectButton.setText("无");
            WorkshopContent.updateStatusReaction(status, reaction);
        }).height(36f).padLeft(4f);
        box.add(effectRow).growX().padBottom(3f).row();

        Table resultRow = new Table();
        resultRow.left();
        resultRow.add(new Label("结果状态")).left().width(150f);
        StatusEffect currentResult = content.statusEffects().find(s -> s != null && s.name.equals(reaction.resultStatus));
        TextButton resultButton = resultRow.button(reaction.resultStatus == null || reaction.resultStatus.isEmpty()
            ? "不改变结果" : currentResult == null ? reaction.resultStatus : WorkshopContent.locName(currentResult), () -> {}).height(36f).get();
        resultButton.clicked(() -> showContentPicker("选择结果状态", contentCandidates(StatusEffect.class), picked -> {
            reaction.resultStatus = WorkshopContent.nameOf(picked);
            resultButton.setText(WorkshopContent.locName(picked));
            WorkshopContent.updateStatusReaction(status, reaction);
        }));
        resultRow.button("不改变", Icon.cancel, () -> {
            reaction.resultStatus = "";
            resultButton.setText("不改变结果");
            WorkshopContent.updateStatusReaction(status, reaction);
        }).height(36f).padLeft(4f);
        box.add(resultRow).growX().padBottom(3f).row();

        Table timingRow = new Table();
        timingRow.left();
        timingRow.add(new Label("关联后状态时长")).left().width(150f);
        String[] timingKeys = {"none", "add", "set"};
        String[] timingNames = {"不改变", "累加当前时间", "固定为"};
        TextButton[] timingButtons = new TextButton[3];
        for(int i = 0; i < timingKeys.length; i++){
            final String key = timingKeys[i];
            timingButtons[i] = timingRow.button(timingNames[i], Styles.flatTogglet, () -> {
                reaction.timing = key;
                for(int j = 0; j < timingKeys.length; j++) timingButtons[j].setChecked(timingKeys[j].equals(key));
                WorkshopContent.updateStatusReaction(status, reaction);
            }).height(36f).padRight(4f).get();
            timingButtons[i].setChecked(timingKeys[i].equals(reaction.timing));
        }
        box.add(timingRow).growX().padBottom(3f).row();

        Table numRow = new Table();
        numRow.left();
        numRow.add(new Label("固定时长（刻）")).left().width(150f);
        TextField durationField = new TextField(String.valueOf(reaction.duration));
        durationField.setMaxLength(12);
        durationField.changed(() -> {
            try{
                reaction.duration = Math.max(0f, Float.parseFloat(durationField.getText().trim()));
                WorkshopContent.updateStatusReaction(status, reaction);
            }catch(Throwable ignored){
            }
        });
        numRow.add(durationField).width(100f).padRight(10f);
        numRow.add(new Label("累加上限（0=无上限）")).left().padRight(4f);
        TextField capField = new TextField(String.valueOf(reaction.cap));
        capField.setMaxLength(12);
        capField.changed(() -> {
            try{
                reaction.cap = Math.max(0f, Float.parseFloat(capField.getText().trim()));
                WorkshopContent.updateStatusReaction(status, reaction);
            }catch(Throwable ignored){
            }
        });
        numRow.add(capField).width(100f);
        box.add(numRow).growX().padBottom(4f).row();

        box.add(hint("伤害/穿甲、特效、结果状态和时长都会立即保存并写入自定义状态的 affinity transition。")).left().growX().wrap().row();
        d.cont.add(box).width(Math.min(720f, uiWidth() - 80f)).growX().pad(8f).row();
        d.buttons.button("@back", Icon.left, d::hide).size(220f, 50f);
        d.closeOnBack();
        d.show();
    }

    /* ------------------------------------------------------------------ */
    /* Bullets / ammo / weapons                                           */

    private void buildOtherBasic(Table t){
        SetFn set = contentSetter();
        addTextFieldRow(t, selected, "localizedName", "显示名称", set);
        addTextFieldRow(t, selected, "description", "描述", set);
        switch(WorkshopContent.kindOf(selected)){
            case WorkshopContent.KIND_STATUS:
                sectionTitle(t, "状态属性");
                addSliderField(t, selected, "damage", "持续伤害", 0f, 1000f, 0.5f, 1, set);
                addSliderField(t, selected, "intervalDamage", "间隔伤害", 0f, 1000f, 0.5f, 1, set);
                addSliderField(t, selected, "intervalDamageTime", "间隔时间", 1f, 600f, 1f, 0, set);
                addSliderField(t, selected, "damageMultiplier", "伤害倍率", 0f, 10f, 0.05f, 2, set);
                addSliderField(t, selected, "healthMultiplier", "生命倍率", 0f, 10f, 0.05f, 2, set);
                addSliderField(t, selected, "speedMultiplier", "速度倍率", 0f, 10f, 0.05f, 2, set);
                addSliderField(t, selected, "reloadMultiplier", "装填倍率", 0f, 10f, 0.05f, 2, set);
                addSliderField(t, selected, "buildSpeedMultiplier", "建造速度倍率", 0f, 10f, 0.05f, 2, set);
                addSliderField(t, selected, "dragMultiplier", "阻力倍率", 0f, 10f, 0.05f, 2, set);
                addBoolField(t, selected, "disarm", "缴械", set);
                addBoolField(t, selected, "permanent", "永久", set);
                addBoolField(t, selected, "show", "显示", set);
                break;
            case WorkshopContent.KIND_WEATHER:
                sectionTitle(t, "天气属性");
                addBlockIconRow(t);
                addSliderField(t, selected, "duration", "持续时间（刻，60 刻 = 1 秒）", 0f, 36000f, 60f, 0, set);
                addFieldByName(t, selected, "status", set);
                addSliderField(t, selected, "statusDuration", "状态时长", 0f, 3600f, 10f, 0, set);
                addBoolField(t, selected, "statusAir", "影响空军", set);
                addBoolField(t, selected, "statusGround", "影响地面", set);
                addBoolField(t, selected, "hidden", "隐藏", set);
                break;
            case WorkshopContent.KIND_ITEM:
                sectionTitle(t, "物资属性");
                addBlockIconRow(t);
                addSliderField(t, selected, "explosiveness", "爆炸性", 0f, 2f, 0.01f, 2, set);
                addSliderField(t, selected, "flammability", "可燃性", 0f, 2f, 0.01f, 2, set);
                addSliderField(t, selected, "radioactivity", "放射性", 0f, 2f, 0.01f, 2, set);
                addSliderField(t, selected, "charge", "电荷", 0f, 2f, 0.01f, 2, set);
                addSliderField(t, selected, "hardness", "硬度", 0f, 10f, 1f, 0, set);
                addSliderField(t, selected, "cost", "成本", 0f, 10f, 0.05f, 2, set);
                addSliderField(t, selected, "healthScaling", "生命缩放", 0f, 5f, 0.05f, 2, set);
                addBoolField(t, selected, "lowPriority", "低优先级", set);
                addBoolField(t, selected, "buildable", "可建造", set);
                addBoolField(t, selected, "hidden", "隐藏", set);
                break;
            case WorkshopContent.KIND_LIQUID:
                sectionTitle(t, "液体属性");
                addSliderField(t, selected, "flammability", "可燃性", 0f, 2f, 0.01f, 2, set);
                addSliderField(t, selected, "temperature", "温度", 0f, 2f, 0.01f, 2, set);
                addSliderField(t, selected, "heatCapacity", "热容", 0f, 5f, 0.01f, 2, set);
                addSliderField(t, selected, "viscosity", "粘度", 0f, 5f, 0.01f, 2, set);
                addSliderField(t, selected, "explosiveness", "爆炸性", 0f, 2f, 0.01f, 2, set);
                addSliderField(t, selected, "boilPoint", "沸点", 0f, 5f, 0.01f, 2, set);
                addBoolField(t, selected, "gas", "气体", set);
                addBoolField(t, selected, "coolant", "冷却液", set);
                addBoolField(t, selected, "moveThroughBlocks", "穿墙", set);
                addBoolField(t, selected, "incinerable", "可焚烧", set);
                addBoolField(t, selected, "hidden", "隐藏", set);
                break;
        }
        t.add().height(12f).row();
    }

    /* ------------------------------------------------------------------ */
    /* Bullets / ammo / weapons                                           */
    /* ------------------------------------------------------------------ */

    /** Unified block "功能" tab dispatcher: each block type gets a focused, clean section. */
    private void buildBlockFunctionTab(Table t){
        if(!(selected instanceof Block block)) return;
        if(WorkshopContent.isDrillBlock(block)){
            buildDrillInputs(t);
            return;
        }
        if(block instanceof WorkshopGenerator){
            buildGeneratorFuel(t);
            return;
        }
        if(block instanceof PowerGenerator){
            buildGenericGeneratorInfo(t);
            return;
        }
        if(block instanceof UnitFactory){
            buildFactoryPlans(t);
            return;
        }
        if(block instanceof GenericCrafter){
            buildFactoryIoEditor(t, block);
            return;
        }
        if(WorkshopContent.isDefenseMechanism(block)){
            buildDefenseMechanismEditor(t, block);
            return;
        }

        Field ammoField = WorkshopProps.findField(block.getClass(), "ammoTypes");
        Field shootTypeField = WorkshopProps.findField(block.getClass(), "shootType");
        boolean hasAmmo = ammoField != null;
        boolean hasShootType = shootTypeField != null;
        boolean hasCoolant = block instanceof Turret;
        if(!hasAmmo && !hasShootType && !hasCoolant){
            buildGenericBlockFunction(t, block);
            return;
        }
        if(hasAmmo) buildBlockAmmoList(t);
        if(hasShootType) buildBlockShootTypeSection(t, shootTypeField);
        if(hasCoolant) buildTurretCoolantSection(t);
        if(hasAmmo || hasShootType){
            t.add().height(10f).row();
            t.add(hint("「编辑子弹」中可调节伤害、溅射、状态、分裂、穿透、命中与特效等全部子弹字段。修改现有弹药时会自动复制子弹，不会影响其他炮塔。"))
                .left().growX().wrap().row();
        }
    }

    private void buildBlockAmmoList(Table t){
        sectionTitle(t, "弹药列表（物品/液体 -> 子弹）");
        Seq<String> keys = WorkshopContent.ammoKeys(selected);
        for(String key : keys){
            MappableContent ammo = content.byName(key);
            Table row = new Table();
            row.left();
            if(ammo instanceof UnlockableContent u && u.uiIcon != null){
                row.image(u.uiIcon).size(28f).padRight(6f);
            }
            row.add(new Label(ammo == null ? key : WorkshopContent.locName(ammo))).left().width(120f);
            row.button("编辑子弹", () -> openAmmoBullet(key)).height(38f).padLeft(4f);
            row.button("移除", Icon.cancel, () -> {
                WorkshopContent.removeAmmo(selected, key);
                WorkshopContent.save();
                rebuild();
            }).height(38f).padLeft(4f);
            t.add(row).left().growX().padBottom(4f).row();
        }
        BulletType powerAmmo = WorkshopContent.powerAmmo(selected);
        if(powerAmmo != null){
            Table row = new Table();
            row.left();
            row.image(Icon.power).size(28f).padRight(6f);
            row.add(new Label("电力装填（不消耗物资，仅需电力）")).left().width(190f);
            row.button("编辑子弹", Icon.edit, () -> showBulletEditor(powerAmmo, "powerAmmo"))
                .height(38f).padLeft(4f);
            row.button("移除", Icon.cancel, () -> {
                WorkshopContent.removePowerAmmo(selected);
                WorkshopContent.save();
                rebuild();
            }).height(38f).padLeft(4f);
            t.add(row).left().growX().padBottom(4f).row();
        }
        t.button("添加弹药…", Icon.add, this::openAddAmmoPicker).height(40f).left().padTop(4f).row();
    }

    private void buildBlockShootTypeSection(Table t, Field shootTypeField){
        sectionTitle(t, "射出子弹");
        Object st = WorkshopProps.get(shootTypeField, selected);
        if(st instanceof BulletType bullet){
            t.button("编辑子弹属性", Icon.edit, () -> showBulletEditor(bullet, "shootType")).height(40f).padBottom(4f).row();
            t.add(hint("子弹类型：" + LanguageManager.typeLabel(bullet.getClass()))).left().row();
        }else{
            t.add(hint("当前没有子弹对象。")).left().row();
        }
    }

    /** Category-aware function editor for every remaining building type. */
    private void buildGenericBlockFunction(Table t, Block block){
        SetFn set = contentSetter();
        boolean capability = buildBlockCapabilitySections(t, block);
        sectionTitle(t, "功能参数");
        boolean added = capability;

        if(block instanceof Conveyor conveyor){
            added |= addFunctionSlider(t, block, "speed", "移动速度", 0f, 10f, 0.01f, 3, set);
            added |= addFunctionSlider(t, block, "displayedSpeed", "显示速度（物品/秒）", 0f, 100f, 0.5f, 1, set);
            added |= addFunctionBool(t, block, "pushUnits", "推动单位", set);
            added |= addFunctionSlider(t, block, "itemCapacity", "物品容量", 0f, 2000f, 1f, 0, set);
        }else if(block instanceof StackConveyor stack){
            added |= addFunctionSlider(t, block, "speed", "堆叠移动速度", 0f, 10f, 0.01f, 3, set);
            added |= addFunctionSlider(t, block, "itemCapacity", "堆叠物品容量", 0f, 2000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "recharge", "充能时间", 0f, 60f, 0.1f, 2, set);
            added |= addFunctionSlider(t, block, "baseEfficiency", "基础效率", 0f, 10f, 0.01f, 2, set);
            added |= addFunctionBool(t, block, "outputRouter", "输出路由模式", set);
        }else if(block instanceof ItemBridge bridge){
            added |= addFunctionSlider(t, block, "range", "桥接范围", 1f, 60f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "transportTime", "运输时间", 0f, 60f, 0.1f, 2, set);
            added |= addFunctionSlider(t, block, "speed", "运输速度", 0f, 500f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "itemCapacity", "物品容量", 0f, 2000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "bufferCapacity", "缓冲区容量", 1f, 500f, 1f, 0, set);
            added |= addFunctionBool(t, block, "linkSameType", "仅连接同类桥", set);
            added |= addFunctionBool(t, block, "noAcceptDisabled", "禁用时不接收", set);
        }else if(block instanceof Junction junction){
            added |= addFunctionSlider(t, block, "speed", "通过时间", 1f, 200f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "capacity", "每方向容量", 1f, 100f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "displayedSpeed", "显示速度", 0f, 100f, 0.5f, 1, set);
        }else if(block instanceof OverflowGate gate){
            added |= addFunctionSlider(t, block, "speed", "处理速度", 0f, 10f, 0.01f, 2, set);
            added |= addFunctionBool(t, block, "invert", "反向分流", set);
        }else if(block instanceof Conduit conduit){
            added |= addFunctionBool(t, block, "leaks", "允许泄漏", set);
            added |= addFunctionBool(t, block, "padCorners", "角落留白", set);
            added |= addFunctionSlider(t, block, "liquidCapacity", "液体容量", 0f, 5000f, 1f, 0, set);
        }else if(block instanceof LiquidRouter router){
            added |= addFunctionSlider(t, block, "liquidCapacity", "液体容量", 0f, 5000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "liquidPadding", "液体边缘留白", 0f, 20f, 0.1f, 1, set);
        }else if(block instanceof LiquidJunction){
            added |= addFunctionSlider(t, block, "liquidCapacity", "液体容量", 0f, 5000f, 1f, 0, set);
        }else if(block instanceof Battery){
            Field powerField = WorkshopProps.findField(block.getClass(), "consPower");
            Object cp = powerField == null ? null : WorkshopProps.get(powerField, block);
            if(cp instanceof mindustry.world.consumers.ConsumePower consume && consume.buffered){
                t.add(new Label("电池储能容量（修改后需要重新配置 / 重进世界）")).left().padTop(2f).row();
                addSliderField(t, block, "consPower.capacity", "储电容量", 0f, 1000000f, 100f, 0, set);
                added = true;
            }
        }else if(block instanceof BeamNode beam){
            added |= addFunctionSlider(t, block, "range", "直线桥接范围", 1f, 60f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "laserWidth", "光束宽度", 0.05f, 5f, 0.05f, 2, set);
            added |= addFunctionSlider(t, block, "pulseScl", "脉冲缩放", 0f, 50f, 0.1f, 2, set);
        }else if(block instanceof PowerNode node){
            added |= addFunctionSlider(t, block, "laserRange", "连接范围", 1f, 60f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "maxNodes", "最大连接数", 1f, 50f, 1f, 0, set);
            added |= addFunctionBool(t, block, "autolink", "范围自动连接", set);
            added |= addFunctionBool(t, block, "drawRange", "显示范围", set);
            added |= addFunctionBool(t, block, "sameBlockConnection", "仅连接同类节点", set);
        }

        //Common production/processing parameters only when no dedicated branch matched.
        if(!added){
            added |= addFunctionSlider(t, block, "craftTime", "制作时间", 0f, 1200f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "itemCapacity", "物品容量", 0f, 5000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "liquidCapacity", "液体容量", 0f, 5000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "speed", "速度", 0f, 100f, 0.01f, 2, set);
            added |= addFunctionSlider(t, block, "range", "范围", 0f, 2000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "reload", "装填时间", 0f, 600f, 0.1f, 2, set);
            added |= addFunctionSlider(t, block, "updateEffectChance", "更新特效概率", 0f, 1f, 0.01f, 2, set);
        }

        if(!added){
            addBoolField(t, selected, "update", "需要更新逻辑", set);
        }
        t.add(hint("此处显示该建筑当前可编辑的功能 / 行为参数；未出现的字段可在「其他属性」中查找。"))
            .left().growX().wrap().padTop(4f).row();
    }

    /** Simplified defense basic tab; avoids turret/generic item-config clutter. */
    private void buildDefenseBasic(Table t){
        SetFn set = contentSetter();
        sectionTitle(t, "防御基础");
        addSliderField(t, selected, "health", "生命值", 1f, 20000f, 1f, 0, set);
        addSliderField(t, selected, "armor", "护甲", 0f, 30f, 0.5f, 1, set);
        addSliderField(t, selected, "size", "尺寸（放置后需重启）", 1f, 8f, 1f, 0, set);
        addSliderField(t, selected, "buildTime", "建造时间", 0f, 1200f, 1f, 0, set);
        addRequirementsRow(t);
        addTextFieldRow(t, selected, "category", "分类（枚举名）", set);
        addFieldByName(t, selected, "buildVisibility", set);
        addBoolField(t, selected, "solid", "实体阻挡", set);
        addBoolField(t, selected, "destructible", "可摧毁", set);
        addBoolField(t, selected, "update", "需要更新", set);
        if(selected instanceof Wall){
            sectionTitle(t, "墙体防御");
            addSliderField(t, selected, "lightningChance", "闪电概率（-1 关闭）", -1f, 1f, 0.01f, 2, set);
            addSliderField(t, selected, "lightningDamage", "闪电伤害", 0f, 1000f, 1f, 0, set);
            addSliderField(t, selected, "lightningLength", "闪电长度", 0f, 100f, 1f, 0, set);
            addSliderField(t, selected, "chanceDeflect", "子弹弹开概率（-1 关闭）", -1f, 1f, 0.01f, 2, set);
            addBoolField(t, selected, "flashHit", "受击闪光", set);
            addBoolField(t, selected, "autotile", "自动贴图拼接", set);
        }
        if(selected instanceof Block block) buildBlockCapabilitySections(t, block);
        t.add(hint("防御项使用独立的 Basic / 功能编辑；炮塔仍使用炮塔编辑模式。"))
            .left().growX().wrap().padTop(4f).row();
    }

    /** Focused defense editor based on the game's BlockGroup.walls / BlockGroup.projectors classification. */
    private void buildDefenseMechanismEditor(Table t, Block block){
        SetFn set = contentSetter();
        sectionTitle(t, "防御机制");
        t.add(hint("按游戏内 BlockGroup.walls / BlockGroup.projectors 识别为防御项；不再套用炮塔的弹药 / 冷却液编辑。"))
            .left().growX().wrap().padBottom(4f).row();
        addSliderField(t, selected, "health", "生命值", 1f, 20000f, 1f, 0, set);
        addSliderField(t, selected, "armor", "护甲", 0f, 30f, 0.5f, 1, set);
        addSliderField(t, selected, "buildTime", "建造时间", 0f, 1200f, 1f, 0, set);
        addBoolField(t, selected, "destructible", "可摧毁", set);
        addBoolField(t, selected, "solid", "实体阻挡", set);
        if(block instanceof Wall){
            sectionTitle(t, "墙体防御");
            addSliderField(t, selected, "lightningChance", "闪电概率（-1 关闭）", -1f, 1f, 0.01f, 2, set);
            addSliderField(t, selected, "lightningDamage", "闪电伤害", 0f, 1000f, 1f, 0, set);
            addSliderField(t, selected, "lightningLength", "闪电长度", 0f, 100f, 1f, 0, set);
            addSliderField(t, selected, "chanceDeflect", "子弹弹开概率（-1 关闭）", -1f, 1f, 0.01f, 2, set);
            addBoolField(t, selected, "flashHit", "受击闪光", set);
            addBoolField(t, selected, "autotile", "自动贴图拼接", set);
        }
        buildBlockCapabilitySections(t, block);
    }

    /** Vanilla functional/construct capability sections (core, overdrive, mend, shields, repair, radar, logic). */
    private boolean buildBlockCapabilitySections(Table t, Block block){
        SetFn set = contentSetter();
        boolean added = false;
        if(block instanceof CoreBlock core){
            sectionTitle(t, "核心功能");
            added |= addFunctionBool(t, block, "isFirstTier", "首级核心", set);
            added |= addFunctionBool(t, block, "allowSpawn", "允许生成单位", set);
            added |= addFunctionBool(t, block, "requiresCoreZone", "需要核心区域", set);
            added |= addFunctionBool(t, block, "incinerateNonBuildable", "焚烧不可建造物", set);
            added |= addFunctionSlider(t, block, "itemCapacity", "核心物品容量", 0f, 50000f, 100f, 0, set);
            added |= addFunctionSlider(t, block, "unitCap", "核心单位上限", 0f, 1000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "thrusterLength", "推进器长度", 0f, 100f, 0.1f, 2, set);
            added |= addFunctionSlider(t, block, "thrusterOffset", "推进器偏移", -100f, 100f, 0.1f, 2, set);
            added |= addFunctionSlider(t, block, "landDuration", "降临时间", 0f, 1000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "landZoomFrom", "降临缩放起点", 0f, 10f, 0.01f, 2, set);
            added |= addFunctionSlider(t, block, "landZoomTo", "降临缩放终点", 0f, 10f, 0.01f, 2, set);
            added |= addFunctionSlider(t, block, "captureInvicibility", "占领无敌时间", 0f, 10000f, 1f, 0, set);
            Field unitField = WorkshopProps.findField(block.getClass(), "unitType");
            if(unitField != null){
                addFieldRow(t, block, "unitType", unitField, set, "核心单位类型");
                added = true;
            }
        }else if(block instanceof OverdriveProjector overdrive){
            sectionTitle(t, "超速功能");
            added |= addFunctionSlider(t, block, "reload", "触发间隔", 0f, 600f, 0.1f, 2, set);
            added |= addFunctionSlider(t, block, "range", "超速范围", 0f, 1000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "speedBoost", "超速倍率", 0f, 10f, 0.01f, 3, set);
            added |= addFunctionSlider(t, block, "speedBoostPhase", "超相位超速", 0f, 10f, 0.01f, 3, set);
            added |= addFunctionSlider(t, block, "useTime", "持续时间", 0f, 2000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "phaseRangeBoost", "超相位范围加成", 0f, 1000f, 1f, 0, set);
            added |= addFunctionBool(t, block, "hasBoost", "启用超速", set);
        }else if(block instanceof MendProjector mend){
            sectionTitle(t, "修复 / 修复场功能");
            added |= addFunctionSlider(t, block, "reload", "触发间隔", 0f, 600f, 0.1f, 2, set);
            added |= addFunctionSlider(t, block, "range", "修复范围", 0f, 1000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "healPercent", "修复百分比", 0f, 100f, 0.1f, 2, set);
            added |= addFunctionSlider(t, block, "phaseBoost", "超相位治疗加成", 0f, 100f, 0.1f, 2, set);
            added |= addFunctionSlider(t, block, "phaseRangeBoost", "超相位范围加成", 0f, 1000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "useTime", "持续时间", 0f, 2000f, 1f, 0, set);
        }else if(block instanceof ForceProjector force){
            sectionTitle(t, "力场功能");
            added |= addFunctionSlider(t, block, "radius", "力场半径", 0f, 1000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "sides", "力场边数", 3f, 64f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "shieldHealth", "力场生命值", 0f, 100000f, 10f, 0, set);
            added |= addFunctionSlider(t, block, "shieldRotation", "力场旋转", -360f, 360f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "cooldownNormal", "常规冷却", 0f, 20f, 0.01f, 2, set);
            added |= addFunctionSlider(t, block, "cooldownLiquid", "冷却液冷却", 0f, 20f, 0.01f, 2, set);
            added |= addFunctionSlider(t, block, "cooldownBrokenBase", "破损冷却", 0f, 20f, 0.01f, 2, set);
            added |= addFunctionSlider(t, block, "phaseUseTime", "超相位持续时间", 0f, 2000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "phaseRadiusBoost", "超相位范围加成", 0f, 1000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "phaseShieldBoost", "超相位生命加成", 0f, 100000f, 10f, 0, set);
            added |= addFunctionSlider(t, block, "coolantConsumption", "冷却液消耗", 0f, 20f, 0.01f, 2, set);
            added |= addFunctionBool(t, block, "consumeCoolant", "消耗冷却液", set);
        }else if(block instanceof BaseShield shield){
            sectionTitle(t, "护盾 / 力场功能");
            added |= addFunctionSlider(t, block, "radius", "护盾半径", 0f, 1000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "sides", "护盾边数", 3f, 128f, 1f, 0, set);
        }else if(block instanceof ShieldWall shieldWall){
            sectionTitle(t, "护盾墙功能");
            added |= addFunctionSlider(t, block, "shieldHealth", "护盾生命值", 0f, 100000f, 10f, 0, set);
            added |= addFunctionSlider(t, block, "breakCooldown", "破盾冷却", 0f, 1000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "regenSpeed", "恢复速度", 0f, 100f, 0.01f, 2, set);
        }else if(block instanceof RepairTurret repair){
            sectionTitle(t, "修复炮塔功能");
            added |= addFunctionSlider(t, block, "repairRadius", "修复半径", 0f, 500f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "repairSpeed", "修复速度", 0f, 100f, 0.01f, 2, set);
            added |= addFunctionSlider(t, block, "length", "修复光束长度", 0f, 100f, 0.1f, 2, set);
            added |= addFunctionSlider(t, block, "beamWidth", "修复光束宽度", 0f, 20f, 0.1f, 2, set);
            added |= addFunctionBool(t, block, "acceptCoolant", "接受冷却液", set);
            added |= addFunctionSlider(t, block, "coolantUse", "冷却液消耗", 0f, 100f, 0.01f, 2, set);
        }else if(block instanceof RepairTower tower){
            sectionTitle(t, "修复塔功能");
            added |= addFunctionSlider(t, block, "range", "修复范围", 0f, 1000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "healAmount", "治疗量", 0f, 1000f, 0.1f, 2, set);
            added |= addFunctionSlider(t, block, "circleSpeed", "圆环速度", 0f, 1000f, 1f, 0, set);
        }else if(block instanceof BuildTurret build){
            sectionTitle(t, "建造 / 修复建造功能");
            added |= addFunctionSlider(t, block, "buildSpeed", "建造速度", 0f, 100f, 0.01f, 2, set);
            added |= addFunctionSlider(t, block, "range", "建造范围", 0f, 1000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "rotateSpeed", "旋转速度", 0f, 100f, 0.1f, 2, set);
            added |= addFunctionSlider(t, block, "targetInterval", "目标刷新间隔", 1f, 120f, 1f, 0, set);
        }else if(block instanceof Radar radar){
            sectionTitle(t, "雷达功能");
            added |= addFunctionSlider(t, block, "discoveryTime", "发现时间", 0f, 10000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "rotateSpeed", "旋转速度", 0f, 100f, 0.1f, 2, set);
        }else if(block instanceof LogicBlock logic){
            sectionTitle(t, "逻辑功能");
            added |= addFunctionSlider(t, block, "instructionsPerTick", "每帧指令数", 1f, 1000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "maxInstructionsPerTick", "最大每帧指令数", 1f, 10000f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "maxInstructionScale", "最大指令倍率", 1f, 100f, 1f, 0, set);
            added |= addFunctionSlider(t, block, "range", "逻辑范围", 0f, 1000f, 1f, 0, set);
        }else if(block instanceof StorageBlock){
            sectionTitle(t, "储存功能");
            added |= addFunctionSlider(t, block, "itemCapacity", "物品容量", 0f, 50000f, 1f, 0, set);
        }
        return added;
    }

    private boolean addFunctionSlider(Table t, Block block, String field, String label,
                                      float min, float max, float step, int decimals, SetFn set){
        if(WorkshopProps.findField(block.getClass(), field) == null) return false;
        addSliderField(t, selected, field, label, min, max, step, decimals, set);
        return true;
    }

    /** GenericCrafter input/output item and liquid stack editor. */
    private void buildFactoryIoEditor(Table t, Block block){
        if(!WorkshopContent.isCustom(selected)) return;
        WorkshopContent.ensureFactoryIoDefaults(selected);
        FactoryIoData data = WorkshopContent.factoryIo(selected);
        SetFn set = contentSetter();
        sectionTitle(t, "制作效率");
        addSliderField(t, selected, "craftTime", "制作时间（越小效率越高）", 0f, 1200f, 1f, 0, set);
        t.add(hint("输入物品按每次制作消耗，输入液体按每帧消耗；输出物品/液体按每次制作或每帧产生。"))
            .left().growX().wrap().padTop(2f).row();
        buildFactoryIoList(t, data, data.inputItems, "物品输入", false, true);
        buildFactoryIoList(t, data, data.inputLiquids, "液体输入（每帧）", true, true);
        buildFactoryIoList(t, data, data.outputItems, "物品输出（每次制作）", false, false);
        buildFactoryIoList(t, data, data.outputLiquids, "液体输出（每帧）", true, false);
    }

    private void buildFactoryIoList(Table t, FactoryIoData data, Seq<FactoryStack> list,
                                    String title, boolean liquid, boolean input){
        sectionTitle(t, title);
        if(list == null){
            t.add(hint("列表为空")).left().row();
            return;
        }
        for(FactoryStack stack : list){
            if(stack == null) continue;
            Table row = new Table();
            row.left();
            Content contentRef = content.byName(stack.name);
            if(contentRef instanceof UnlockableContent u && u.uiIcon != null){
                row.image(u.uiIcon).size(24f).padRight(5f);
            }
            row.add(new Label(contentRef == null ? stack.name : WorkshopContent.locName(contentRef)))
                .left().width(140f);
            TextField amount = new TextField(String.valueOf(stack.amount));
            amount.setMaxLength(12);
            amount.changed(() -> {
                try{
                    stack.amount = Math.max(liquid ? 0.001f : 1f, Float.parseFloat(amount.getText().trim()));
                    WorkshopContent.setFactoryIo(selected, data);
                }catch(Throwable ignored){
                }
            });
            row.add(amount).width(80f).padLeft(4f);
            row.button("移除", Icon.cancel, () -> {
                list.remove(stack);
                WorkshopContent.setFactoryIo(selected, data);
                rebuild();
            }).height(36f).padLeft(4f);
            t.add(row).left().growX().padBottom(3f).row();
        }
        t.button("添加" + (liquid ? "液体" : "物品") + (input ? "输入" : "输出") + "…", Icon.add, () -> {
            showContentPicker("添加" + title, contentCandidates(liquid ? Liquid.class : Item.class), picked -> {
                FactoryStack stack = new FactoryStack();
                stack.kind = liquid ? "liquid" : "item";
                stack.name = WorkshopContent.nameOf(picked);
                stack.amount = liquid ? 0.1f : 1f;
                list.add(stack);
                WorkshopContent.setFactoryIo(selected, data);
                rebuild();
            });
        }).height(38f).left().padTop(3f).padBottom(5f).row();
    }

    private boolean addFunctionBool(Table t, Block block, String field, String label, SetFn set){
        if(WorkshopProps.findField(block.getClass(), field) == null) return false;
        addBoolField(t, selected, field, label, set);
        return true;
    }

    private void buildGeneratorFuel(Table t){
        if(!(selected instanceof WorkshopGenerator g)) return;
        SetFn set = contentSetter();
        sectionTitle(t, "发电机效率与启动");
        addBoolField(t, selected, "itemFullEfficiency", "物品是否单算（物品填满才能发出全部的电）", set);
        addBoolField(t, selected, "multiFuelTogether", "容器内物品不同种类一起发电", set);
        addBoolField(t, selected, "itemFullPower", "物品全发电（容器内每个物品独立计时消耗）", set);
        addSliderField(t, selected, "startTime", "启动时间（秒）", 0f, 60f, 0.1f, 1, set);
        addSliderField(t, selected, "startPower", "启动电力需求", 0f, 1000f, 1f, 0, set);
        sectionTitle(t, "发电方式");
        addBoolField(t, selected, "solarMode", "太阳能模式（不消耗物资，随昼夜变化）", set);
        if(g.solarMode){
            sectionTitle(t, "太阳能发电");
            addSliderField(t, selected, "solarMinPower", "最小发电量（夜晚）", 0f, 10000f, 1f, 0, set);
            addSliderField(t, selected, "powerProduction", "最大发电量（白天）", 0f, 10000f, 1f, 0, set);
            t.add(hint("太阳能输出 = 最小值 + (最大值 - 最小值) × 原版昼夜光照系数。 "))
                .left().growX().wrap().row();
            return;
        }

        Seq<GeneratorFuel> fuels = WorkshopContent.generatorFuels(selected);
        Table head = new Table();
        head.left();
        head.add(new Label("物品燃料 / 液体燃料")).color(Pal.accent).left().growX();
        head.button("新建燃料", Icon.add, () -> {
            GeneratorFuel f = new GeneratorFuel();
            f.kind = "item";
            f.fuel = "";
            f.amount = 1f;
            f.duration = 120f;
            f.power = g.powerProduction;
            fuels.add(f);
            WorkshopContent.setGeneratorFuels(selected, fuels);
            rebuild();
        }).height(36f).padLeft(6f);
        t.add(head).growX().padBottom(4f).row();
        if(fuels.size == 0){
            t.add(hint("当前没有燃料。点击「新建燃料」并选择物品或液体。"))
                .left().growX().wrap().padBottom(3f).row();
        }
        for(int i = 0; i < fuels.size; i++){
            final GeneratorFuel f = fuels.get(i);
            Table row = new Table();
            row.left();
            row.add(new Label("liquid".equals(f.kind) ? "液体" : "物品")).width(46f);
            row.add(new Label(f.fuel == null || f.fuel.isEmpty() ? "未选择" : f.fuel)).left().growX();
            row.button("物品…", Icon.edit, () -> showContentPicker("选择燃料物品",
                contentCandidates(Item.class), picked -> {
                    f.kind = "item";
                    f.fuel = WorkshopContent.nameOf(picked);
                    WorkshopContent.setGeneratorFuels(selected, fuels);
                    rebuild();
                })).height(36f).padLeft(4f);
            row.button("液体…", Icon.edit, () -> showContentPicker("选择燃料液体",
                contentCandidates(Liquid.class), picked -> {
                    f.kind = "liquid";
                    f.fuel = WorkshopContent.nameOf(picked);
                    WorkshopContent.setGeneratorFuels(selected, fuels);
                    rebuild();
                })).height(36f).padLeft(4f);
            row.button("移除", Icon.cancel, () -> {
                fuels.remove(f);
                WorkshopContent.setGeneratorFuels(selected, fuels);
                rebuild();
            }).height(36f).padLeft(4f);
            t.add(row).growX().padTop(3f).row();
            addGeneratorFuelFloat(t, "每次消耗（物品） / 每帧消耗（液体）", f.amount, v -> {
                f.amount = Math.max(0.001f, v);
                WorkshopContent.setGeneratorFuels(selected, fuels);
            });
            addGeneratorFuelFloat(t, "持续时间（帧，物品用）", f.duration, v -> {
                f.duration = Math.max(1f, v);
                WorkshopContent.setGeneratorFuels(selected, fuels);
            });
            addGeneratorFuelFloat(t, "该燃料发电量（每帧）", f.power, v -> {
                f.power = Math.max(0f, v);
                WorkshopContent.setGeneratorFuels(selected, fuels);
            });
            t.add(hint("液体燃料按每帧消耗；物品燃料按持续时间消耗一批。不同燃料可分别设置发电量。"))
                .left().growX().wrap().padBottom(4f).row();
        }
        t.add(hint("基本属性可开启「容器内物品不同种类一起发电」和「物品全发电」。"))
            .left().growX().wrap().row();
        sectionTitle(t, "发电输出");
        addSliderField(t, selected, "powerProduction", "发电量（每帧）", 0f, 10000f, 1f, 0, set);
        t.add(hint("发电系统已全部移至功能页；输入燃料按列表消耗，输出发电量可在此编辑。"))
            .left().growX().wrap().row();
    }

    private void buildGenericGeneratorInfo(Table t){
        if(!(selected instanceof PowerGenerator generator)) return;
        SetFn set = contentSetter();
        sectionTitle(t, "发电机参数");
        t.add(hint("当前发电建筑使用原版 / 模板发电机类，可直接编辑基础发电参数；完整多燃料列表编辑请使用「新建 → 发电建筑」创建的 WorkshopGenerator。"))
            .left().growX().wrap().padBottom(4f).row();
        addSliderField(t, selected, "powerProduction", "发电量（每帧）", 0f, 10000f, 1f, 0, set);
        if(WorkshopProps.findField(selected.getClass(), "itemDuration") != null){
            addSliderField(t, selected, "itemDuration", "每份燃料持续时间（帧）", 1f, 1200f, 1f, 0, set);
        }
        if(WorkshopProps.findField(selected.getClass(), "warmupSpeed") != null){
            addSliderField(t, selected, "warmupSpeed", "启动暖机速度", 0f, 1f, 0.001f, 4, set);
        }
        if(WorkshopProps.findField(selected.getClass(), "minEfficiency") != null){
            addSliderField(t, selected, "minEfficiency", "最低效率阈值", 0f, 10f, 0.05f, 2, set);
        }
        if(WorkshopProps.findField(selected.getClass(), "displayEfficiencyScale") != null){
            addSliderField(t, selected, "displayEfficiencyScale", "效率显示倍率", 0.01f, 10f, 0.01f, 2, set);
        }
        if(selected instanceof mindustry.world.blocks.power.SolarGenerator){
            t.add(hint("太阳能发电不使用物品 / 液体；输出会跟随原版昼夜光照系数变化。"))
                .left().growX().wrap().padTop(4f).row();
        }
        buildFactoryIoEditor(t, generator);
        t.add(hint("可从「原版内容」导入生成器模板，或使用「新建 → 发电建筑」获得可编辑燃料列表。"))
            .left().growX().wrap().padTop(4f).row();
    }

    private void addGeneratorFuelFloat(Table t, String label, float value, Floatc setter){
        Table row = new Table();
        row.left();
        row.add(new Label(label)).left().growX();
        TextField tf = new TextField(String.valueOf(value));
        tf.setMaxLength(16);
        tf.changed(() -> {
            try{
                setter.get(Float.parseFloat(tf.getText().trim()));
            }catch(Throwable ignored){
            }
        });
        row.add(tf).width(100f).right();
        t.add(row).growX().padTop(2f).padBottom(2f).row();
    }

    private void showTerrainRulesDialog(){
        if(selected == null || !WorkshopContent.isCustom(selected)) return;
        BaseDialog d = new BaseDialog("地形放置");
        pickerDepth++;
        d.hidden(() -> {
            pickerDepth = Math.max(0, pickerDepth - 1);
            if(pendingRebuild){
                pendingRebuild = false;
                rebuild();
            }
        });
        Seq<TerrainRule> rules = WorkshopContent.terrainRules(selected);
        Table list = new Table();
        list.top().left();
        list.add(hint("选择地形后设置效率倍率；勾选「必须在此地形上」后，建筑只能放在匹配的地形上。发电建筑会使用该地形效率。"))
            .left().growX().wrap().padBottom(4f).row();
        for(int i = 0; i < rules.size; i++){
            final TerrainRule rule = rules.get(i);
            Table row = new Table();
            row.left();
            String floorName = rule.floor == null || rule.floor.isEmpty() ? "未选择地形" : rule.floor;
            Label floorLabel = new Label(floorName);
            floorLabel.setColor(Color.white);
            row.add(floorLabel).left().width(150f);
            row.button("选择地形…", Icon.edit, () -> showContentPicker("选择地形",
                contentCandidates(Floor.class), picked -> {
                    rule.floor = WorkshopContent.nameOf(picked);
                    floorLabel.setText(rule.floor);
                    WorkshopContent.setTerrainRules(selected, rules);
                })).height(36f).padLeft(4f);
            row.add(new Label("效率")).padLeft(6f);
            TextField eff = new TextField(String.valueOf(rule.efficiency));
            eff.setMaxLength(10);
            eff.changed(() -> {
                try{
                    rule.efficiency = Math.max(0f, Float.parseFloat(eff.getText().trim()));
                    WorkshopContent.setTerrainRules(selected, rules);
                }catch(Throwable ignored){
                }
            });
            row.add(eff).width(70f).padLeft(4f);
            CheckBox required = new CheckBox("必须在此地形上");
            required.setChecked(rule.required);
            required.changed(() -> {
                rule.required = required.isChecked();
                WorkshopContent.setTerrainRules(selected, rules);
            });
            row.add(required).padLeft(6f);
            row.button("移除", Icon.cancel, () -> {
                rules.remove(rule);
                WorkshopContent.setTerrainRules(selected, rules);
                d.hide();
                showTerrainRulesDialog();
            }).height(36f).padLeft(6f);
            list.add(row).growX().padBottom(4f).row();
        }
        if(rules.size == 0){
            list.add(hint("当前没有地形规则；默认可在任意地形放置。"))
                .left().growX().wrap().padBottom(4f).row();
        }
        ScrollPane pane = new ScrollPane(list);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        d.cont.add(pane).width(Math.min(780f, uiWidth() - 80f))
            .height(Math.min(460f, uiHeight() - 200f)).pad(8f).row();
        d.buttons.button("新建地形规则", Icon.add, () -> {
            rules.add(new TerrainRule());
            WorkshopContent.setTerrainRules(selected, rules);
            d.hide();
            showTerrainRulesDialog();
        }).size(220f, 50f);
        d.buttons.button("@back", Icon.left, d::hide).size(220f, 50f);
        d.closeOnBack();
        d.show();
    }

    /**
     * Drill "ammo" tab: a typed liquid-input list.  Names are internal liquid
     * names, so vanilla, MOD and workshop-created liquids can all be entered.
     */
    private void buildDrillInputs(Table t){
        if(!(selected instanceof Block drill) || !WorkshopContent.isDrillBlock(drill)) return;
        sectionTitle(t, "强化液体类型");
        t.add(hint("钻机的输入 / 强化液体。消耗速率单位为“液体/秒”，强化挖掘速率是该液体生效时的挖掘速度倍率。原版、MOD、工坊自定义液体都直接填写内部名；模板自带液体已自动列入并可直接编辑。"))
            .left().growX().wrap().padBottom(4f).row();
        Seq<WorkshopContent.DrillLiquidRate> rates = WorkshopContent.drillLiquidRates(selected);
        if(rates.size == 0){
            t.add(hint("当前没有强化液体。点击下方「添加液体」输入液体内部名。")).left().growX().wrap().padBottom(3f).row();
        }
        for(WorkshopContent.DrillLiquidRate rate : rates){
            Content lc = content.byName(rate.liquid);
            Liquid liquid = lc instanceof Liquid l ? l : null;
            Table head = new Table();
            head.left();
            if(liquid != null && liquid.uiIcon != null) head.image(liquid.uiIcon).size(26f).padRight(5f);
            head.add(new Label(liquid == null ? rate.liquid : WorkshopContent.locName(liquid) + "（" + liquid.name + "）")).left().growX();
            head.button("移除", Icon.cancel, () -> {
                Seq<WorkshopContent.DrillLiquidRate> list = new Seq<>();
                for(WorkshopContent.DrillLiquidRate r : rates) if(!r.liquid.equals(rate.liquid)) list.add(r.copy());
                WorkshopContent.setDrillLiquidRates(selected, list);
                rebuild();
            }).height(34f);
            t.add(head).left().growX().row();
            Table fields = new Table();
            fields.left();
            fields.add(new Label("消耗速率 /秒")).color(Color.lightGray).padRight(3f);
            TextField consume = new TextField(arc.util.Strings.autoFixed(rate.consume, 3));
            consume.setMaxLength(12);
            fields.add(consume).width(64f).height(34f).padRight(8f);
            fields.add(new Label("强化挖掘速率 ×")).color(Color.lightGray).padRight(3f);
            TextField boost = new TextField(arc.util.Strings.autoFixed(rate.boost, 2));
            boost.setMaxLength(12);
            fields.add(boost).width(64f).height(34f).padRight(6f);
            Runnable applyRate = () -> {
                try{
                    float c = Math.max(0f, Float.parseFloat(consume.getText().trim()));
                    float b = Math.max(1f, Float.parseFloat(boost.getText().trim()));
                    Seq<WorkshopContent.DrillLiquidRate> edited = new Seq<>();
                    for(WorkshopContent.DrillLiquidRate r : rates){
                        WorkshopContent.DrillLiquidRate copy = r.copy();
                        if(copy.liquid.equals(rate.liquid)){
                            copy.consume = c;
                            copy.boost = b;
                        }
                        edited.add(copy);
                    }
                    WorkshopContent.setDrillLiquidRates(selected, edited);
                }catch(Throwable ignored){
                }
            };
            consume.changed(applyRate);
            boost.changed(applyRate);
            t.add(fields).left().padLeft(31f).padBottom(4f).row();
        }
        addDrillLiquidInput(t);

        if(selected instanceof mindustry.world.blocks.production.Pump){
            sectionTitle(t, "抽水液体目标");
            t.add(hint("抽水机可抽取的液体及各自的抽水速率（基础 pumpAmount 的倍率）。普通 Pump 优先匹配地形中的目标液体，未匹配时使用第一个；SolidPump / Fracker 使用第一个目标并按倍率输出。模板自带抽取液体已自动列入并可编辑。"))
                .left().growX().wrap().padBottom(4f).row();
            Seq<WorkshopContent.PumpLiquidRate> targets = WorkshopContent.pumpLiquidRates(selected);
            if(targets.size == 0){
                t.add(hint("当前没有抽水目标。点击下方「添加液体」输入液体内部名。")).left().growX().wrap().padBottom(3f).row();
            }
            for(WorkshopContent.PumpLiquidRate target : targets){
                Content lc = content.byName(target.liquid);
                Liquid liquid = lc instanceof Liquid l ? l : null;
                Table head = new Table();
                head.left();
                if(liquid != null && liquid.uiIcon != null) head.image(liquid.uiIcon).size(26f).padRight(5f);
                head.add(new Label(liquid == null ? target.liquid : WorkshopContent.locName(liquid) + "（" + liquid.name + "）")).left().growX();
                head.button("移除", Icon.cancel, () -> {
                    Seq<WorkshopContent.PumpLiquidRate> list = new Seq<>();
                    for(WorkshopContent.PumpLiquidRate r : targets) if(!r.liquid.equals(target.liquid)) list.add(r.copy());
                    WorkshopContent.setPumpLiquidRates(selected, list);
                    rebuild();
                }).height(34f);
                t.add(head).left().growX().row();
                Table fields = new Table();
                fields.left();
                fields.add(new Label("抽水速率 ×")).color(Color.lightGray).padRight(3f);
                TextField rateField = new TextField(arc.util.Strings.autoFixed(target.rate, 2));
                rateField.setMaxLength(12);
                fields.add(rateField).width(68f).height(34f).padRight(6f);
                rateField.changed(() -> {
                    try{
                        float rv = Math.max(0f, Float.parseFloat(rateField.getText().trim()));
                        Seq<WorkshopContent.PumpLiquidRate> edited = new Seq<>();
                        for(WorkshopContent.PumpLiquidRate r : targets){
                            WorkshopContent.PumpLiquidRate copy = r.copy();
                            if(copy.liquid.equals(target.liquid)) copy.rate = rv;
                            edited.add(copy);
                        }
                        WorkshopContent.setPumpLiquidRates(selected, edited);
                    }catch(Throwable ignored){
                    }
                });
                t.add(fields).left().padLeft(31f).padBottom(4f).row();
            }
            addPumpLiquidInput(t);
        }else{
            t.add(hint("抽水液体目标：仅 Pump / SolidPump / Fracker 类模板可用；当前模板不是抽水机，因此只显示强化液体类型。"))
                .left().growX().wrap().padTop(6f).row();
        }
    }

    private void addDrillLiquidInput(Table t){
        Table row = new Table();
        row.left();
        row.button("从液体列表选择…", Icon.add, () -> showLiquidPicker(liquid -> {
            Seq<WorkshopContent.DrillLiquidRate> list = WorkshopContent.drillLiquidRates(selected);
            for(WorkshopContent.DrillLiquidRate r : list){
                if(liquid.name.equals(r.liquid)){
                    ui.showInfoFade("该液体已在列表中");
                    return;
                }
            }
            WorkshopContent.DrillLiquidRate r = new WorkshopContent.DrillLiquidRate();
            r.liquid = liquid.name;
            r.consume = 0.36f;
            r.boost = defaultDrillBoost(selected);
            list.add(r);
            if(WorkshopContent.setDrillLiquidRates(selected, list)){
                ui.showInfoFade("已添加液体：" + WorkshopContent.locName(liquid));
                rebuild();
            }else{
                ui.showInfoFade("添加失败");
            }
        })).height(40f).growX();
        t.add(row).left().growX().padTop(3f).row();
        t.add(hint("新液体的默认消耗速率为 0.36 液体/秒，默认强化挖掘速率取当前钻机的液体加速倍率；添加后可在对应条目中修改并保存。"))
            .left().growX().wrap().padTop(2f).row();
    }

    private float defaultDrillBoost(Content c){
        if(c instanceof mindustry.world.blocks.production.Drill d) return Math.max(1f, d.liquidBoostIntensity);
        if(c instanceof mindustry.world.blocks.production.BeamDrill b) return Math.max(1f, b.optionalBoostIntensity);
        return 1f;
    }

    private void addPumpLiquidInput(Table t){
        Table row = new Table();
        row.left();
        row.button("从液体列表选择…", Icon.add, () -> showLiquidPicker(liquid -> {
            Seq<WorkshopContent.PumpLiquidRate> list = WorkshopContent.pumpLiquidRates(selected);
            for(WorkshopContent.PumpLiquidRate r : list){
                if(liquid.name.equals(r.liquid)){
                    ui.showInfoFade("该液体已在列表中");
                    return;
                }
            }
            WorkshopContent.PumpLiquidRate r = new WorkshopContent.PumpLiquidRate();
            r.liquid = liquid.name;
            r.rate = 1f;
            list.add(r);
            if(WorkshopContent.setPumpLiquidRates(selected, list)){
                ui.showInfoFade("已添加抽水液体：" + WorkshopContent.locName(liquid));
                rebuild();
            }else{
                ui.showInfoFade("添加失败");
            }
        })).height(40f).growX();
        t.add(row).left().growX().padTop(3f).row();
        t.add(hint("新抽水目标的默认抽水速率为 1 倍（模板 pumpAmount），添加后可在对应条目中修改并保存。"))
            .left().growX().wrap().padTop(2f).row();
    }

    /** Popup containing every loaded liquid (vanilla, MOD and workshop-created). */
    private void showLiquidPicker(Cons<Liquid> onPick){
        Seq<MappableContent> liquids = new Seq<>();
        for(Liquid liquid : content.liquids()){
            if(liquid != null && !liquid.removed) liquids.add(liquid);
        }
        showContentPicker("选择液体", liquids, picked -> {
            if(picked instanceof Liquid liquid) onPick.get(liquid);
        });
    }

    private void buildFactoryPlans(Table t){
        if(!(selected instanceof UnitFactory factory)) return;
        sectionTitle(t, "单位生产计划 (plans)");
        t.add(hint("计划中的单位可以是原版单位，也可以是「自定义单位」中创建的单位。")).left().growX().wrap().padBottom(4f).row();
        t.add(hint(factory.plans.size > 1
            ? "当前有多个生产计划，已自动开启游戏内单位选择菜单（configurable=true）。"
            : "添加多个生产计划后，会自动开启游戏内单位选择菜单（configurable=true）。"))
            .left().growX().wrap().padBottom(4f).row();
        for(int i = 0; i < factory.plans.size; i++){
            UnitFactory.UnitPlan plan = factory.plans.get(i);
            if(plan == null) continue;
            final int idx = i;
            Table row = new Table();
            row.left();
            if(plan.unit != null && plan.unit.uiIcon != null){
                row.image(plan.unit.uiIcon).size(28f).padRight(6f);
            }
            if(plan.unit != null){
                row.add(new Label(WorkshopContent.locName(plan.unit))).left().width(110f);
            }
            row.button("更换单位", () -> showContentPicker("选择生产单位", contentCandidates(UnitType.class), picked -> {
                if(picked instanceof UnitType u){
                    plan.unit = u;
                    recordFactoryPlans(factory);
                    rebuild();
                }
            })).height(36f).padLeft(4f);
            row.button("移除", Icon.cancel, () -> {
                factory.plans.remove(idx);
                recordFactoryPlans(factory);
                rebuild();
            }).height(36f).padLeft(4f);
            t.add(row).left().growX().padBottom(4f).row();

            Table details = new Table();
            details.left();
            details.add(new Label("时间")).left().padRight(4f);
            TextField tfTime = new TextField(plan.time == Math.round(plan.time) ? String.valueOf(Math.round(plan.time)) : String.valueOf(plan.time));
            tfTime.setMaxLength(10);
            tfTime.changed(() -> {
                try{
                    plan.time = Math.max(0.1f, Float.parseFloat(tfTime.getText().trim()));
                    recordFactoryPlans(factory);
                }catch(Throwable ignored){
                }
            });
            details.add(tfTime).width(80f).padRight(8f);
            details.row();
            details.add(new Label("制作需要资源")).left().padBottom(2f).row();
            addStackListEditor(details, plan.requirements, "添加材料", arr -> {
                plan.requirements = arr;
                recordFactoryPlans(factory);
            });
            t.add(details).growX().padLeft(8f).padBottom(6f).row();
        }
        if(factory.plans.size == 0){
            t.add(hint("当前没有生产计划。")).left().pad(4f).row();
        }
        t.button("添加单位计划…", Icon.add, () -> showContentPicker("选择生产单位", contentCandidates(UnitType.class), picked -> {
            if(picked instanceof UnitType u){
                factory.plans.add(new UnitFactory.UnitPlan(u, 60f, new ItemStack[]{new ItemStack(Items.copper, 10)}));
                recordFactoryPlans(factory);
                rebuild();
            }
        })).height(40f).left().padTop(4f).row();
        t.add().height(6f).row();
    }

    private void recordFactoryPlans(UnitFactory factory){
        WorkshopContent.recordOverride(WorkshopContent.KIND_BLOCK, WorkshopContent.nameOf(selected), "plans", WorkshopContent.serializePlans(factory));
        WorkshopContent.rebindUnitFactory(factory);
        WorkshopContent.dirty = true;
        WorkshopContent.save();
    }

    private void openAmmoBullet(String itemKey){
        BulletType bullet = WorkshopContent.privatizeAmmoBullet(selected, itemKey);
        if(bullet == null){
            ui.showInfoFade("无法读取该弹药");
            return;
        }
        showBulletEditor(bullet, "ammoTypes." + itemKey);
    }

    private void openAddAmmoPicker(){
        if(selected == null) return;
        BaseDialog dialog = new BaseDialog("添加弹药");
        dialog.cont.background(Styles.black8);

        ObjectSet<String> existing = new ObjectSet<>();
        existing.addAll(WorkshopContent.ammoKeys(selected));

        Table tabs = new Table();
        tabs.top().left();
        Table list = new Table();
        list.top().left();
        ScrollPane pane = new ScrollPane(list, Styles.smallPane);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);

        String[] active = {selected.getClass().getSimpleName().contains("Liquid") ? "liquid" : "item"};
        boolean itemTurretAmmo = selected instanceof ItemTurret;
        boolean liquidTurretAmmo = selected.getClass().getSimpleName().contains("Liquid");
        Runnable fill = () -> {
            list.clearChildren();
            list.top().left();
            if("item".equals(active[0])){
                if(liquidTurretAmmo){
                    list.add(hint("该炮塔使用液体弹药，不能装填物品弹药。")).left().pad(8f).row();
                }else{
                    for(Item item : content.items()){
                        if(item == null || item.removed || existing.contains(item.name)) continue;
                        list.button(item.localizedName, new TextureRegionDrawable(item.uiIcon),
                            () -> pickAddAmmo(dialog, item)).growX().height(42f).pad(2f).left().row();
                    }
                }
            }else if("liquid".equals(active[0])){
                if(itemTurretAmmo){
                    list.add(hint("该炮塔使用物品弹药，不能装填液体弹药。")).left().pad(8f).row();
                }else{
                    for(Liquid liquid : content.liquids()){
                        if(liquid == null || liquid.removed || existing.contains(liquid.name)) continue;
                        list.button(liquid.localizedName, new TextureRegionDrawable(liquid.uiIcon),
                            () -> pickAddAmmo(dialog, liquid)).growX().height(42f).pad(2f).left().row();
                    }
                }
            }else{
                //Other loading types: power-only ammo and MOD-specific
                //UnlockableContent that is neither an item nor a liquid.
                boolean itemTurret = selected instanceof ItemTurret;
                boolean hasPowerAmmo = WorkshopContent.hasPowerAmmo(selected)
                    || (!itemTurret && selected instanceof Turret t && t.consPower != null);
                list.button(hasPowerAmmo ? "电力装填（已添加）" : "电力装填（不消耗物资，仅需电力）",
                    Icon.power, () -> {
                        if(itemTurret){
                            if(!WorkshopContent.hasPowerAmmo(selected) && !WorkshopContent.addPowerAmmo(selected)){
                                ui.showInfoFade("当前炮塔不支持电力装填");
                                return;
                            }
                        }else if(!hasPowerAmmo && selected instanceof Turret t){
                            if(WorkshopContent.turretPowerConsumption(selected) <= 0f){
                                WorkshopContent.setTurretPowerConsumption(selected, 60f);
                            }
                        }
                        WorkshopContent.save();
                        dialog.hide();
                        rebuild();
                        ui.showInfoFade(hasPowerAmmo ? "该炮塔已有电力装填，可在弹药列表中编辑其子弹。"
                            : "已添加电力装填：不消耗物资，仅需电力；可在弹药列表编辑子弹");
                    }).growX().height(42f).pad(2f).left().row();

                Seq<UnlockableContent> others = new Seq<>();
                if(!itemTurretAmmo && !liquidTurretAmmo){
                    content.each(c -> {
                        if(c instanceof UnlockableContent u && c instanceof MappableContent
                            && !(c instanceof Item) && !(c instanceof Liquid) && !(c instanceof Block)
                            && !(c instanceof UnitType) && !(c instanceof SectorPreset) && !(c instanceof Planet)
                            && !(c instanceof StatusEffect) && !(c instanceof mindustry.type.Weather)
                            && !u.removed && !existing.contains(u.name)){
                            others.add(u);
                        }
                    });
                }
                for(UnlockableContent u : others){
                    TextureRegion region = u.uiIcon != null ? u.uiIcon : Core.atlas.find("error");
                    list.button(u.localizedName, new TextureRegionDrawable(region),
                        () -> pickAddAmmo(dialog, (MappableContent)u)).growX().height(42f).pad(2f).left().row();
                }
                if(others.isEmpty()){
                    list.add(hint("没有其他可装填的 MOD 特有内容。")).left().pad(8f).row();
                }
            }
            if(list.getChildren().size == 0){
                list.add(hint("该类别没有可添加的项目。")).left().pad(8f).row();
            }
        };

        ButtonGroup<TextButton> group = new ButtonGroup<>();
        group.setMinCheckCount(1);
        group.setMaxCheckCount(1);
        String[][] defs = {{"item", "物资装填"}, {"liquid", "液体装填"}, {"other", "其他装填"}};
        for(String[] def : defs){
            TextButton tab = new TextButton(def[1], Styles.flatTogglet);
            tab.clicked(() -> {
                active[0] = def[0];
                fill.run();
            });
            group.add(tab);
            tabs.add(tab).width(112f).height(42f).pad(2f).row();
            if(def[0].equals(active[0])) tab.setChecked(true);
        }

        Table body = new Table();
        body.top().left();
        body.add(tabs).top().width(120f).padRight(6f);
        body.add(pane).grow().width(Math.min(420f, uiWidth() - 260f))
            .height(Math.min(460f, uiHeight() * 0.55f));
        dialog.cont.add(body).pad(8f).row();
        dialog.buttons.button("@close", Icon.cancel, dialog::hide).size(150f, 46f);
        fill.run();
        dialog.show();
    }

    private void pickAddAmmo(BaseDialog dialog, MappableContent picked){
        if(WorkshopContent.addAmmo(selected, picked.name)){
            WorkshopContent.save();
            dialog.hide();
            rebuild();
        }else{
            ui.showInfoFade("添加失败（可能已存在）");
        }
    }

    private void buildTurretCoolantSection(Table t){
        if(!(selected instanceof Turret)) return;
        SetFn set = contentSetter();
        sectionTitle(t, "冷却液");
        if(!WorkshopContent.coolantEnabled(selected)){
            t.add(hint("当前炮塔没有冷却液。点击「添加冷却液」后可按原版机制提供装填 / 开火加速，并可修改冷却效果。"))
                .left().growX().wrap().padBottom(4f).row();
            t.button("添加冷却液", Icon.add, () -> {
                if(WorkshopContent.setCoolantEnabled(selected, true)){
                    WorkshopContent.save();
                    rebuild();
                }
            }).height(40f).left().row();
            return;
        }
        t.button("添加冷却液", Icon.add, () -> {
            if(WorkshopContent.setCoolantEnabled(selected, true)){
                WorkshopContent.save();
                showAddCoolantLiquidDialog();
                rebuild();
            }
        }).height(40f).left().row();
        if(selected instanceof Turret turret && turret.coolant != null){
            Seq<Liquid> liquids = WorkshopContent.coolantLiquids(turret);
            for(Liquid liquid : liquids){
                Table row = new Table();
                row.left();
                row.image(liquid.uiIcon).size(30f).padRight(5f);
                row.add(liquid.localizedName).left().width(90f);
                TextField rateField = new TextField(arc.util.Strings.autoFixed(
                    WorkshopContent.coolantFireRate(turret, liquid), 2));
                rateField.setMaxLength(16);
                rateField.changed(() -> {
                    try{
                        float value = Float.parseFloat(rateField.getText().trim());
                        WorkshopContent.setCoolantFireRate(selected, liquid.name, value);
                    }catch(Throwable ignored){
                    }
                });
                row.add(rateField).width(compact() ? 64f : 78f).padRight(3f);
                row.add("% 开火速率").color(Color.lightGray).left().padRight(5f);
                row.button(Icon.trash, () -> {
                    if(WorkshopContent.removeCoolantLiquid(selected, liquid.name)){
                        rebuild();
                    }
                }).size(36f).pad(2f);
                t.add(row).growX().left().padBottom(2f).row();
            }
            if(liquids.isEmpty()){
                t.add(hint("冷却液列表为空，点击「添加冷却液」选择液体。")).left().row();
            }
        }
        addSliderField(t, selected, "coolantMultiplier", "冷却速度倍率", 0f, 20f, 0.05f, 2, set);
        addSliderField(t, selected, "coolant.amount", "冷却液消耗量（原版每帧）", 0f, 50f, 0.1f, 2, set);
        t.add(hint("实际冷却加速 = 液体热容量 × 消耗量 × 冷却速度倍率；原版每种冷却液有各自的热容量，每个炮塔也有自己的冷却速度倍率。"))
            .left().growX().wrap().padBottom(4f).row();
        addNestedBoolField(t, selected, "coolant.allowLiquid", "允许液体冷却液", set);
        addNestedBoolField(t, selected, "coolant.allowGas", "允许气体冷却液", set);
        addSliderField(t, selected, "coolant.maxTemp", "冷却液最高温度", 0f, 2f, 0.05f, 2, set);
        addSliderField(t, selected, "coolant.maxFlammability", "冷却液最大可燃性", 0f, 1f, 0.01f, 2, set);
        addToggleRow(t, "是否依赖冷却液", WorkshopContent.coolantRequired(selected), on -> {
            if(WorkshopContent.setCoolantRequired(selected, on)){
                WorkshopContent.save();
            }
        });
        if(WorkshopContent.coolantRequired(selected)){
            t.add(hint("已开启：没有冷却液时炮塔无法开火（消耗氧气/气体由原版 ConsumeCoolant 规则决定）。"))
                .left().growX().wrap().row();
        }
    }

    private void showAddCoolantLiquidDialog(){
        if(!(selected instanceof Turret turret) || turret.coolant == null) return;
        BaseDialog d = new BaseDialog("添加冷却液");
        Table list = new Table();
        list.top().left();
        int count = 0;
        for(Liquid liquid : content.liquids()){
            if(liquid == null || liquid.removed || turret.coolant.consumes(liquid)) continue;
            list.button(liquid.localizedName, new arc.scene.style.TextureRegionDrawable(liquid.uiIcon), () -> {
                if(WorkshopContent.addCoolantLiquid(selected, liquid.name)){
                    WorkshopContent.save();
                    d.hide();
                    rebuild();
                }
            }).growX().height(42f).pad(2f).left().row();
            count++;
        }
        if(count == 0){
            list.add("所有可用液体都已在该炮塔的冷却液列表中。").pad(8f).row();
        }
        ScrollPane pane = new ScrollPane(list, Styles.smallPane);
        pane.setFadeScrollBars(false);
        d.cont.background(Styles.black8);
        d.cont.add(pane).size(Math.min(520f, uiWidth() - 80f),
            Math.min(480f, uiHeight() * 0.55f)).pad(8f).row();
        d.buttons.button("@ok", Icon.ok, d::hide).size(150f, 46f);
        d.show();
    }

    private void buildUnitWeapons(Table t){
        if(!(selected instanceof UnitType unit)){
            t.add(hint("该内容不是单位。")).left().row();
            return;
        }
        sectionTitle(t, "武器列表");
        for(int i = 0; i < unit.weapons.size; i++){
            Weapon w = unit.weapons.get(i);
            final int idx = i;
            Table card = new Table(Styles.grayPanel);
            card.left();
            card.margin(6f);
            card.add(new Label("武器 " + (i + 1) + (w.name == null || w.name.isEmpty() ? "" : " · " + w.name)))
                .left().color(Pal.accent).growX().row();
            Table fields = new Table();
            fields.left();
            //weapon fields
            Field wr = WorkshopProps.findField(w.getClass(), "reload");
            if(wr != null) addFieldRow(fields, w, "weapons." + idx + ".reload", wr, contentSetter());
            Field wa = WorkshopProps.findField(w.getClass(), "x");
            if(wa != null) addFieldRow(fields, w, "weapons." + idx + ".x", wa, contentSetter());
            Field wy = WorkshopProps.findField(w.getClass(), "y");
            if(wy != null) addFieldRow(fields, w, "weapons." + idx + ".y", wy, contentSetter());
            Field wi = WorkshopProps.findField(w.getClass(), "inaccuracy");
            if(wi != null) addFieldRow(fields, w, "weapons." + idx + ".inaccuracy", wi, contentSetter());
            Field wb = WorkshopProps.findField(w.getClass(), "rotate");
            if(wb != null) addFieldRow(fields, w, "weapons." + idx + ".rotate", wb, contentSetter());
            Field wm = WorkshopProps.findField(w.getClass(), "mirror");
            if(wm != null) addFieldRow(fields, w, "weapons." + idx + ".mirror", wm, contentSetter());
            card.add(fields).growX().row();
            card.button("编辑子弹", Icon.edit, () -> {
                if(w.bullet == null){
                    ui.showInfoFade("该武器没有子弹");
                    return;
                }
                showBulletEditor(w.bullet, "weapons." + idx + ".bullet");
            }).height(38f).padTop(4f);
            t.add(card).growX().padBottom(6f).row();
        }
        if(unit.weapons.size == 0){
            t.add(hint("该单位没有武器。")).left().pad(8f).row();
        }
        t.add().height(8f).row();
        t.add(hint("每个武器的子弹都可单独编辑；命中、状态、分裂等效果与建筑子弹相同。")).left().growX().wrap().row();
    }

    private void showBulletEditor(BulletType bullet, String prefix){
        showBulletEditor(bullet, prefix, new Seq<>());
    }

    private void showBulletEditor(BulletType bullet, String prefix, Seq<BulletType> parents){
        if(bullet == null) return;
        if(parents.size >= 8){
            ui.showInfoFade("分裂弹药层数过深");
            return;
        }
        BaseDialog d = new BaseDialog("编辑子弹");
        pickerDepth++;
        Cons<ResizeEvent>[] resizeRef = new Cons[1];
        d.hidden(() -> {
            if(resizeRef[0] != null){
                Events.remove(ResizeEvent.class, resizeRef[0]);
                resizeRef[0] = null;
            }
            pickerDepth = Math.max(0, pickerDepth - 1);
            if(pendingRebuild){
                pendingRebuild = false;
                rebuild();
            }
        });
        d.setFillParent(false);
        Table content = new Table();
        content.top().left();
        content.margin(8f);
        SetFn set = (path, value) -> {
            boolean ok = WorkshopContent.setProperty(selected, prefix + "." + path, value);
            if(ok && (path.equals("sprite") || path.endsWith("Sprite"))){
                try{
                    BulletType current = WorkshopContent.bulletAt(selected, prefix);
                    if(current != null) current.load();
                }catch(Throwable ignored){
                }
            }
            if(!ok) ui.showInfoFade("无法设置：" + path);
            return ok;
        };

        String[] active = {"basic"};
        String[] lastTab = {"basic"};
        ScrollPane[] paneRef = new ScrollPane[1];
        Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            boolean sameTab = lastTab[0].equals(active[0]);
            float keep = sameTab && paneRef[0] != null ? paneRef[0].getScrollY() : 0f;
            lastTab[0] = active[0];
            buildBulletTab(content, bullet, prefix, set, active[0], parents, refresh[0]);
            if(keep > 0.5f && paneRef[0] != null){
                ScrollPane restore = paneRef[0];
                Core.app.post(() -> {
                    restore.layout();
                    restore.setScrollY(keep);
                    Core.app.post(() -> restore.setScrollY(keep));
                });
            }
        };

        Table nav = new Table();
        nav.top().left();
        String[][] tabs = {
            {"basic", "基础属性"}, {"visual", "炮塔外观"}, {"unit", "单位属性"}, {"other", "其他属性"}
        };
        ButtonGroup<TextButton> group = new ButtonGroup<>();
        group.setMinCheckCount(1);
        group.setMaxCheckCount(1);
        for(String[] tab : tabs){
            TextButton b = new TextButton(tab[1], Styles.flatTogglet);
            b.clicked(() -> {
                active[0] = tab[0];
                refresh[0].run();
            });
            group.add(b);
            nav.add(b).width(132f).height(46f).padBottom(4f).row();
            if("basic".equals(tab[0])) b.setChecked(true);
        }

        ScrollPane pane = new ScrollPane(content);
        paneRef[0] = pane;
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        float reserved = 170f + (parents.size > 0 ? 34f : 0f);
        float w = Math.max(180f, Math.min(uiWidth() - reserved, 760f));
        float h = Math.max(200f, Math.min(uiHeight() - 200f, 600f));

        Table body = new Table();
        body.top();
        body.add(nav).width(146f).top().padRight(8f);
        Cell<ScrollPane> paneCell = body.add(pane).width(w).height(h);

        Table dots = new Table();
        dots.top();
        for(BulletType parent : parents){
            Image dot = new Image(Tex.whiteui);
            Color color = Color.white;
            Field cf = WorkshopProps.findField(parent.getClass(), "frontColor");
            if(cf != null && WorkshopProps.get(cf, parent) instanceof Color c) color = c;
            dot.setColor(color);
            dots.add(dot).size(14f).padBottom(6f).padLeft(4f).row();
        }
        if(parents.size > 0) body.add(dots).width(28f).top().padLeft(4f);

        Cons<ResizeEvent> resize = event -> {
            if(getScene() == null) return;
            float nw = Math.max(180f, Math.min(uiWidth() - reserved, 760f));
            float nh = Math.max(200f, Math.min(uiHeight() - 200f, 600f));
            paneCell.width(nw).height(nh);
            d.invalidateHierarchy();
            d.pack();
            d.centerWindow();
        };
        resizeRef[0] = resize;
        Events.on(ResizeEvent.class, resize);

        refresh[0].run();
        d.cont.add(body).pad(6f).row();
        d.buttons.button("@back", Icon.left, d::hide).size(220f, 54f);
        d.closeOnBack();
        d.show();
    }

    private void buildBulletTab(Table content, BulletType bullet, String prefix, SetFn set,
                                String tab, Seq<BulletType> parents, Runnable refresh){
        content.clearChildren();
        content.top().left();
        switch(tab){
            case "visual" -> buildBulletVisualTab(content, bullet, set);
            case "unit" -> buildBulletUnitTab(content, bullet, set, refresh);
            case "other" -> buildBulletOtherTab(content, bullet, set);
            default -> buildBulletBasicTab(content, bullet, prefix, set, parents, refresh);
        }
    }

    private void addBulletField(Table t, BulletType bullet, SetFn set, String name, String label){
        Field f = WorkshopProps.findField(bullet.getClass(), name);
        if(f == null) return;
        addFieldRow(t, bullet, name, f, set, label);
    }

    private void addBulletPercentField(Table t, BulletType bullet, SetFn set, String name, String label){
        Field f = WorkshopProps.findField(bullet.getClass(), name);
        if(f == null) return;
        Object v = WorkshopProps.get(f, bullet);
        if(!(v instanceof Number n)) return;
        Table row = new Table();
        row.left();
        row.add(new Label(label)).left().growX();
        TextField tf = new TextField(fmt(n.floatValue() * 100f, 2));
        tf.setMaxLength(18);
        tf.changed(() -> {
            try{
                float pct = Float.parseFloat(tf.getText().trim());
                set.set(name, String.valueOf(pct / 100f));
            }catch(Throwable ignored){
            }
        });
        row.add(tf).width(compact() ? 90f : 120f).right();
        t.add(row).growX().padTop(3f).padBottom(3f).row();
    }

    private void buildBulletBasicTab(Table t, BulletType bullet, String prefix, SetFn set,
                                     Seq<BulletType> parents, Runnable refresh){
        sectionTitle(t, "基础属性");
        addBulletField(t, bullet, set, "damage", "伤害");
        addBulletField(t, bullet, set, "splashDamage", "范围伤害");
        addBulletField(t, bullet, set, "splashDamageRadius", "范围伤害半径");
        addBulletField(t, bullet, set, "splashDamagePierce", "范围伤害穿透");
        addBulletField(t, bullet, set, "speed", "子弹速度");
        addBulletField(t, bullet, set, "lifetime", "子弹寿命");
        addBulletField(t, bullet, set, "accel", "加速度");
        addBulletField(t, bullet, set, "pierce", "穿透");
        Field capField = WorkshopProps.findField(bullet.getClass(), "pierceCap");
        if(capField != null){
            boolean infinite = bullet.pierce && bullet.pierceCap < 0;
            addToggleRow(t, "无限穿透（需先开启穿透；开启会同时开启穿透）", infinite, on -> {
                set.set("pierceCap", on ? "-1" : "1");
                if(on) set.set("pierce", "true");
                if(refresh != null) Core.app.post(refresh);
            });
            addBulletField(t, bullet, set, "pierceCap", "穿透上限（-1 表示无限）");
        }
        addBulletField(t, bullet, set, "pierceBuilding", "穿透建筑");
        addBulletField(t, bullet, set, "collidesAir", "对空（碰撞空军）");
        addBulletField(t, bullet, set, "collidesGround", "对地（碰撞地面）");
        addBulletField(t, bullet, set, "collidesTiles", "对建筑（建筑碰撞）");
        addBulletField(t, bullet, set, "ammoMultiplier", "装填倍率（原弹药倍率）");
        addBulletField(t, bullet, set, "reloadMultiplier", "速率加成（原装填倍率）");
        addBulletField(t, bullet, set, "rangeChange", "索敌射程加成");
        addBulletField(t, bullet, set, "status", "状态效果");
        addBulletField(t, bullet, set, "statusDuration", "状态维持时长");
        addBulletPercentField(t, bullet, set, "statusChance", "状态概率（%）");
        addBulletField(t, bullet, set, "lightning", "闪电数量");
        addBulletField(t, bullet, set, "lightningDamage", "闪电伤害");
        addBulletField(t, bullet, set, "lightningLength", "闪电长度");

        Field fragField = WorkshopProps.findField(bullet.getClass(), "fragBullet");
        if(fragField != null){
            sectionTitle(t, "分裂弹药");
            boolean hasFrag = WorkshopProps.get(fragField, bullet) instanceof BulletType;
            addToggleRow(t, "弹药是否分裂", hasFrag, on -> {
                if(on){
                    BulletType frag = WorkshopContent.ensureFragBullet(selected, prefix);
                    if(frag == null){
                        ui.showInfoFade("该子弹不支持分裂弹药");
                        return;
                    }
                }else{
                    WorkshopContent.removeFragBullet(selected, prefix);
                }
                WorkshopContent.save();
                if(refresh != null) Core.app.post(refresh);
            });
            if(hasFrag){
                addBulletField(t, bullet, set, "fragBullets", "分裂数量");
                addBulletField(t, bullet, set, "fragSpread", "分裂散布角");
                addBulletField(t, bullet, set, "fragRandomSpread", "分裂随机散布角");
                for(String name : new String[]{"fragAngle", "fragDelay", "fragVelocityMin", "fragVelocityMax",
                    "fragLifeMin", "fragLifeMax", "fragOnHit", "fragOnDespawn", "fragOnAbsorb", "pierceFragCap"}){
                    Field f = WorkshopProps.findField(bullet.getClass(), name);
                    if(f != null) addFieldRow(t, bullet, name, f, set);
                }
                BulletType frag = (BulletType)WorkshopProps.get(fragField, bullet);
                Table row = new Table();
                row.left();
                row.add(new Label("分裂弹药编辑")).left().growX();
                row.button("编辑分裂弹（需开启分裂且数量 ≥ 1）", Icon.edit, () -> {
                    if(frag == null || bullet.fragBullets < 1){
                        ui.showInfoFade("请先开启「弹药是否分裂」并把「分裂数量」设为 1 或以上");
                        return;
                    }
                    Seq<BulletType> childParents = new Seq<>();
                    childParents.addAll(parents);
                    childParents.add(bullet);
                    showBulletEditor(frag, prefix + ".fragBullet", childParents);
                }).height(40f).padLeft(4f);
                t.add(row).growX().padTop(4f).padBottom(4f).row();
                t.add(hint("分裂弹药拥有完整的基础 / 外观 / 单位 / 其他属性页面；右侧圆点显示当前所处的分裂层级与前部颜色。"))
                    .left().growX().wrap().row();
            }else{
                t.add(hint("未开启分裂弹药；开启后分裂数量默认为 0，需要设为 1 或以上才能进入分裂弹药编辑。"))
                    .left().growX().wrap().row();
            }
        }
    }

    private boolean bulletVisualType(Class<?> type){
        return type == Color.class || type == Effect.class || Effect.class.isAssignableFrom(type)
            || type == Sound.class || Sound.class.isAssignableFrom(type);
    }

    private boolean bulletUnitField(String name){
        return "spawnUnit".equals(name) || "despawnUnit".equals(name) || "despawnUnitChance".equals(name)
            || "despawnUnitCount".equals(name) || "despawnUnitRadius".equals(name)
            || "spawnBulletRandomSpread".equals(name) || "createChance".equals(name);
    }

    private boolean bulletBasicField(String name){
        switch(name){
            case "damage": case "splashDamage": case "splashDamageRadius": case "splashDamagePierce":
            case "speed": case "lifetime": case "accel": case "pierce": case "pierceCap":
            case "pierceBuilding": case "collidesAir": case "collidesGround": case "collidesTiles":
            case "ammoMultiplier": case "reloadMultiplier": case "rangeChange": case "status":
            case "statusDuration": case "statusChance": case "lightning": case "lightningDamage":
            case "lightningLength":
                return true;
            default:
                return false;
        }
    }

    private void buildBulletVisualTab(Table t, BulletType bullet, SetFn set){
        sectionTitle(t, "炮塔外观（音效、颜色、特效）");
        t.add(hint("这里集中显示该子弹的所有 Sound / Color / Effect 字段；点击字段选择，点击列表左侧 ▶ 可预览。"))
            .left().growX().wrap().row();
        for(Field f : WorkshopProps.editableFields(bullet.getClass())){
            if(bulletVisualType(f.getType())){
                addFieldRow(t, bullet, f.getName(), f, set);
            }
        }
    }

    private void buildBulletUnitTab(Table t, BulletType bullet, SetFn set, Runnable refresh){
        sectionTitle(t, "单位属性（其炮塔生成的导弹单位）");
        for(String name : new String[]{"spawnUnit", "despawnUnit", "despawnUnitChance", "despawnUnitCount",
            "despawnUnitRadius", "spawnBulletRandomSpread", "createChance"}){
            Field f = WorkshopProps.findField(bullet.getClass(), name);
            if(f != null) addFieldRow(t, bullet, name, f, set, null);
        }
        ObjectSet<UnitType> units = new ObjectSet<>();
        for(String fieldName : new String[]{"spawnUnit", "despawnUnit"}){
            Field uf = WorkshopProps.findField(bullet.getClass(), fieldName);
            if(uf != null && WorkshopProps.get(uf, bullet) instanceof UnitType u && units.add(u)){
                t.add().height(6f).row();
                sectionTitle(t, "生成单位属性：" + WorkshopContent.locName(u));
                if(WorkshopContent.isCustom(u)){
                    addGenericFields(t, u, "", 0, (path, value) -> WorkshopContent.setProperty(u, path, value), 2);
                }else{
                    t.add(hint("「" + WorkshopContent.locName(u) + "」不是自定义单位，直接编辑会修改原版单位。可以复制为自定义单位后再修改其属性（含专属特效 / 音效）。"))
                        .left().growX().wrap().row();
                    t.button("复制为自定义单位并编辑", Icon.copy, () -> {
                        Content created = WorkshopContent.createNew(WorkshopContent.KIND_UNIT, u.name,
                            WorkshopContent.locName(u) + "（工坊副本）");
                        if(created instanceof UnitType cu && set.set(fieldName, WorkshopContent.nameOf(cu))){
                            WorkshopContent.save();
                            if(refresh != null) Core.app.post(refresh);
                        }else if(created == null){
                            ui.showInfoFade("复制单位失败：" + WorkshopContent.lastError);
                        }
                    }).height(40f).left().padTop(3f).row();
                }
            }
        }
        if(units.isEmpty()){
            t.add(hint("当前未选择生成单位（spawnUnit / despawnUnit）。选择自定义单位后，可在此编辑该单位的属性（含其专属特效 / 音效）。"))
                .left().growX().wrap().row();
            return;
        }
    }

    private void buildBulletOtherTab(Table t, BulletType bullet, SetFn set){
        sectionTitle(t, "其他属性");
        ObjectSet<String> skip = new ObjectSet<>();
        for(Field f : WorkshopProps.editableFields(bullet.getClass())){
            String name = f.getName();
            if(bulletBasicField(name) || bulletUnitField(name) || name.startsWith("frag")
                || "pierceFragCap".equals(name) || bulletVisualType(f.getType())){
                skip.add(name);
            }
        }
        addGenericFields(t, bullet, "", 0, set, 2, skip);
    }

    private void showContentPicker(String title, Seq<? extends MappableContent> all, Cons<MappableContent> onPick){
        BaseDialog d = new BaseDialog(title);
        pickerDepth++;
        d.hidden(() -> {
            pickerDepth = Math.max(0, pickerDepth - 1);
            if(pendingRebuild){
                pendingRebuild = false;
                rebuild();
            }
        });
        Table list = new Table();
        list.top().left();
        ScrollPane pane = new ScrollPane(list);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        TextField search = new TextField();
        search.setMessageText("搜索名称…");
        d.cont.add(search).growX().pad(6f).row();
        d.cont.add(pane).width(Math.min(uiWidth() - 70f, 460f)).height(Math.min(uiHeight() - 200f, 460f)).pad(6f).row();
        Runnable fill = () -> {
            list.clear();
            String q = search.getText() == null ? "" : search.getText().trim().toLowerCase(Locale.ROOT);
            int shown = 0;
            for(MappableContent c : all){
                String ln = WorkshopContent.locName(c);
                if(!q.isEmpty() && !ln.toLowerCase(Locale.ROOT).contains(q) && !c.name.toLowerCase(Locale.ROOT).contains(q)) continue;
                Drawable icon = null;
                if(c instanceof UnlockableContent u && u.uiIcon != null){
                    try{
                        icon = new TextureRegionDrawable(u.uiIcon);
                    }catch(Throwable ignored){
                    }
                }
                String label = ln;
                list.add(contentButton(icon, label, false, () -> {
                    onPick.get(c);
                    d.hide();
                })).growX().height(40f).padBottom(2f).row();
                if(++shown > 600) break;
            }
            if(shown == 0) list.add(hint("没有匹配项")).left().pad(8f).row();
        };
        search.changed(fill);
        fill.run();
        d.buttons.button("@back", Icon.left, d::hide).size(220f, 54f);
        d.closeOnBack();
        d.show();
    }

    private void showSpecialPicker(String title, Seq<String> names, @Nullable Drawable icon, Cons<String> onPick){
        showSpecialPicker(title, names, icon, onPick, 0);
    }

    /** previewKind: 0 none, 1 effect, 2 sound. */
    private void showSpecialPicker(String title, Seq<String> names, @Nullable Drawable icon, Cons<String> onPick, int previewKind){
        BaseDialog d = new BaseDialog(title);
        pickerDepth++;
        d.hidden(() -> {
            if(previewKind != 0 && lastPreviewSound != null){
                lastPreviewSound.stop();
            }
            pickerDepth = Math.max(0, pickerDepth - 1);
            if(pendingRebuild){
                pendingRebuild = false;
                rebuild();
            }
        });
        Table list = new Table();
        list.top().left();
        ScrollPane pane = new ScrollPane(list);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        TextField search = new TextField();
        search.setMessageText("搜索…");
        d.cont.add(search).growX().pad(6f).row();
        d.cont.add(pane).width(Math.min(uiWidth() - 70f, 460f)).height(Math.min(uiHeight() - 200f, 460f)).pad(6f).row();
        Runnable fill = () -> {
            list.clear();
            String q = search.getText() == null ? "" : search.getText().trim().toLowerCase(Locale.ROOT);
            int shown = 0;
            for(String n : names){
                if(!q.isEmpty() && !n.toLowerCase(Locale.ROOT).contains(q)) continue;
                Runnable pick = () -> {
                    onPick.get(n);
                    d.hide();
                };
                if(previewKind == 0){
                    list.add(contentButton(icon, n, false, pick)).growX().height(38f).padBottom(1f).row();
                }else{
                    Table row = new Table();
                    row.left();
                    row.button(Icon.play, () -> {
                        if(previewKind == 1) previewEffect(WorkshopProps.effectByName(n));
                        else previewSound(WorkshopProps.soundByName(n));
                    }).size(36f).padRight(2f);
                    row.add(contentButton(icon, n, false, pick)).growX().height(38f);
                    list.add(row).growX().padBottom(1f).row();
                }
                if(++shown > 800) break;
            }
            if(shown == 0) list.add(hint("没有匹配项")).left().pad(8f).row();
        };
        search.changed(fill);
        fill.run();
        d.buttons.button("@back", Icon.left, d::hide).size(220f, 54f);
        d.closeOnBack();
        d.show();
    }

    /* ------------------------------------------------------------------ */
    /* Property rows                                                      */
    /* ------------------------------------------------------------------ */

    private void addGenericFields(Table t, Object owner, String prefix, int depth, SetFn setter, int maxDepth){
        addGenericFields(t, owner, prefix, depth, setter, maxDepth, null);
    }

    private void addGenericFields(Table t, Object owner, String prefix, int depth, SetFn setter, int maxDepth,
                                   @Nullable ObjectSet<String> skipRoot){
        if(owner == null) return;
        for(Field f : WorkshopProps.editableFields(owner.getClass())){
            if(depth == 0 && skipRoot != null && skipRoot.contains(f.getName())) continue;
            String path = prefix.isEmpty() ? f.getName() : prefix + "." + f.getName();
            if(turretBasicPath(path)) continue;
            if(selected instanceof Block sb && WorkshopContent.isDrillBlock(sb)
                && WorkshopContent.DRILL_MODE_GROUND.equals(WorkshopContent.drillMode(sb))
                && ("range".equals(f.getName()) || "laserWidth".equals(f.getName()))){
                continue;
            }
            Class<?> type = f.getType();
            if(WorkshopProps.editableType(type)){
                addFieldRow(t, owner, path, f, setter);
            }else if(depth < maxDepth && WorkshopProps.nestedType(type, f.getName())){
                Object nested = WorkshopProps.get(f, owner);
                if(nested == null) continue;
                Table sub = new Table();
                sub.left();
                Label h = new Label(WorkshopProps.label(f.getName()));
                h.setColor(Pal.accent);
                sub.add(h).left().padTop(5f).row();
                addGenericFields(sub, nested, path, depth + 1, setter, maxDepth, null);
                t.add(sub).growX().padLeft(8f).row();
            }
        }
    }

    private void buildAllProps(Table t){
        sectionTitle(t, "其他可编辑属性");
        t.add(hint("「其他属性」只列出基础属性之外的可编辑 public 字段（包括其他 MOD 新增字段）；基础属性已有的字段不再重复显示。"))
            .left().growX().wrap().padBottom(4f).row();
        addGenericFields(t, selected, "", 0, contentSetter(), 2);
        t.add().height(12f).row();
    }

    private boolean turretBasicPath(String path){
        if(!(selected instanceof Turret)) return false;
        if("shoot".equals(path) || path.startsWith("shoot.")) return true;
        switch(path){
            case "localizedName":
            case "description":
            case "health":
            case "armor":
            case "size":
            case "buildTime":
            case "category":
            case "range":
            case "reload":
            case "maxAmmo":
            case "ammoPerShot":
            case "liquidCapacity":
            case "shootCone":
            case "inaccuracy":
            case "heatRequirement":
            case "maxHeatEfficiency":
            case "targetAir":
            case "targetGround":
            case "targetBlocks":
            case "playerControllable":
            case "consumeAmmoOnce":
            case "minRange":
                return true;
            default:
                return false;
        }
    }

    private void addFieldByName(Table t, Object owner, String fieldName, SetFn setter){
        Field f = WorkshopProps.findField(owner.getClass(), fieldName);
        if(f == null) return;
        addFieldRow(t, owner, fieldName, f, setter);
    }

    private void addBoolField(Table t, Object owner, String fieldName, String label, SetFn setter){
        Field f = WorkshopProps.findField(owner.getClass(), fieldName);
        if(f == null) return;
        addBoolRow(t, owner, fieldName, label == null ? WorkshopProps.label(fieldName) : label, f, setter);
    }

    private void addNestedBoolField(Table t, Object owner, String path, String label, SetFn setter){
        Object value = WorkshopProps.getPath(owner, path);
        if(!(value instanceof Boolean b)) return;
        addToggleRow(t, label, b, on -> setter.set(path, String.valueOf(on)));
    }

    private void addBoolRow(Table t, Object owner, String path, String label, Field f, SetFn setter){
        Object v = WorkshopProps.get(f, owner);
        if(!(v instanceof Boolean b)) return;
        Table row = new Table();
        row.left();
        Label l = new Label(label);
        l.setColor(Color.white);
        row.add(l).left().growX();
        CheckBox cb = new CheckBox("");
        cb.setChecked(b);
        cb.changed(() -> {
            boolean nv = cb.isChecked();
            setter.set(path, String.valueOf(nv));
        });
        row.add(cb).right();
        t.add(row).growX().padTop(3f).padBottom(3f).row();
    }

    private void addTextFieldRow(Table t, Object owner, String path, String label, SetFn setter){
        Field f = WorkshopProps.findField(owner.getClass(), path.contains(".") ? path.substring(path.lastIndexOf('.') + 1) : path);
        if(f == null) return;
        //the path may be dotted; resolve the real owner object
        Object realOwner = owner;
        String fieldName = path;
        if(path.contains(".")){
            int idx = path.lastIndexOf('.');
            Object parent = WorkshopProps.getPath(owner, path.substring(0, idx));
            if(parent == null) return;
            realOwner = parent;
            fieldName = path.substring(idx + 1);
            f = WorkshopProps.findField(realOwner.getClass(), fieldName);
            if(f == null) return;
        }
        Object v = WorkshopProps.get(f, realOwner);
        Table row = new Table();
        row.left();
        row.add(new Label(label)).left().growX();
        TextField tf = new TextField(v == null ? "" : String.valueOf(v));
        tf.setMaxLength(400);
        tf.changed(() -> setter.set(path, tf.getText()));
        row.add(tf).width(compact() ? 120f : 220f).right();
        t.add(row).growX().padTop(3f).padBottom(3f).row();
    }

    private String formatNumber(float value, int decimals){
        if(Math.abs(value) < 0.00001f) value = 0f;
        return String.format(Locale.ROOT, "%." + decimals + "f", value);
    }

    /** A full-width, auto-growing multiline description field. */
    private void addDescriptionArea(Table t, String path, SetFn setter){
        Object v = WorkshopProps.getPath(selected, path);
        t.add(new Label("描述")).left().padTop(4f).row();
        TextArea area = new TextArea(v == null ? "" : String.valueOf(v));
        area.setMaxLength(1000);
        area.setPrefRows(1f);
        area.changed(() -> {
            setter.set(path, area.getText());
            int lines = Math.max(1, area.getLines());
            area.setPrefRows(lines);
            area.invalidateHierarchy();
        });
        t.add(area).growX().minHeight(44f).padBottom(4f).row();
    }

    private void addNumberWithSuffix(Table t, String label, String initial, String suffix, Cons<String> onChange){
        Table row = new Table();
        row.left();
        row.add(new Label(label)).left().growX();
        TextField tf = new TextField(initial == null ? "" : initial);
        tf.setMaxLength(32);
        tf.changed(() -> onChange.get(tf.getText()));
        row.add(tf).width(compact() ? 80f : 110f).right();
        if(suffix != null && !suffix.isEmpty()){
            row.add(new Label(suffix)).padLeft(3f).right();
        }
        t.add(row).growX().padTop(3f).padBottom(3f).row();
    }

    private void addScaledField(Table t, Object owner, String path, String label, float factor, int decimals,
                                float fallbackRaw, SetFn setter){
        Object v = WorkshopProps.getPath(owner, path);
        float raw = v instanceof Number n ? n.floatValue() : fallbackRaw;
        Table row = new Table();
        row.left();
        row.add(new Label(label)).left().growX();
        TextField tf = new TextField(formatNumber(raw * factor, decimals));
        tf.setMaxLength(32);
        tf.changed(() -> {
            try{
                float shown = Float.parseFloat(tf.getText().trim());
                setter.set(path, String.valueOf(shown / factor));
            }catch(Throwable ignored){
            }
        });
        row.add(tf).width(compact() ? 80f : 110f).right();
        row.add(new Label("秒")).padLeft(3f).right();
        t.add(row).growX().padTop(3f).padBottom(3f).row();
    }

    private void addToggleRow(Table t, String label, boolean checked, Boolc onChange){
        Table row = new Table();
        row.left();
        row.add(new Label(label)).left().growX();
        CheckBox cb = new CheckBox("");
        cb.setChecked(checked);
        cb.changed(() -> onChange.get(cb.isChecked()));
        row.add(cb).right();
        t.add(row).growX().padTop(3f).padBottom(3f).row();
    }

    private void previewSound(@Nullable Sound sound){
        if(sound == null || sound == Sounds.none) return;
        if(lastPreviewSound != null && lastPreviewSound.countPlaying() > 0 && lastPreviewSound != Sounds.uiButton){
            lastPreviewSound.stop();
            if(lastPreviewSound == sound) return;
        }
        lastPreviewSound = sound;
        if(sound != Sounds.uiButton) Sounds.uiButton.stop();
        sound.play(1f, 1f, 0f, false, true, control.sound.uiBus);
    }

    private void previewEffect(@Nullable Effect effect){
        if(effect == null || effect == Fx.none) return;
        BaseDialog dialog = new BaseDialog("特效预览");
        float width = Math.min(uiWidth() - 80f, 480f);
        float height = Math.min(uiHeight() - 160f, 420f);
        Element cell = new Element(){
            int id = 1;
            float time = 0f;
            float life = Math.max(0.01f, effect.lifetime);
            {
                touchable = Touchable.disabled;
            }

            @Override
            public void draw(){
                if(clipBegin(x, y, width, height)){
                    Draw.colorl(0.25f);
                    Draw.alpha(parentAlpha);
                    Tex.alphaBg.draw(x, y, width, height);
                    Draw.reset();
                    Draw.flush();

                    float scale = Math.min(width, height) / 180f;
                    Tmp.m1.set(Draw.trans());
                    Draw.trans().translate(x + width / 2f, y + height / 2f).scale(scale, scale);
                    Draw.flush();
                    try{
                        life = effect.render(id, Color.white, time, life, 1f, 0f, 0f, null);
                    }catch(Throwable ignored){
                    }
                    Draw.flush();
                    Draw.trans().set(Tmp.m1);
                    clipEnd();
                }
                Lines.stroke(Scl.scl(2f), Color.black);
                Lines.rect(x, y, width, height);
                Draw.reset();
            }

            @Override
            public void act(float delta){
                super.act(delta);
                time += Time.delta;
                if(time >= life){
                    id++;
                    time %= life;
                }
            }
        };
        dialog.cont.add(cell).size(width, height).pad(8f).row();
        dialog.buttons.button("@ok", Icon.ok, dialog::hide).size(160f, 48f);
        dialog.show();
    }

    private void addFieldRow(Table t, Object owner, String path, Field f, SetFn setter){
        addFieldRow(t, owner, path, f, setter, null);
    }

    private void addFieldRow(Table t, Object owner, String path, Field f, SetFn setter, @Nullable String labelOverride){
        Class<?> type = f.getType();
        Object value = WorkshopProps.get(f, owner);
        String label = labelOverride == null ? WorkshopProps.label(f.getName()) : labelOverride;

        if(type == boolean.class || type == Boolean.class){
            addBoolRow(t, owner, path, label, f, setter);
            return;
        }
        if(type.isEnum()){
            Table row = new Table();
            row.left();
            Object[] vals = type.getEnumConstants();
            if(vals == null || vals.length == 0) return;
            if(vals.length == 2){
                //Only two choices: use a switch instead of a picker.
                row.add(new Label(label + "  [" + vals[0] + " / " + vals[1] + "]")).left().growX();
                CheckBox cb = new CheckBox("");
                cb.setChecked(value == vals[1]);
                cb.changed(() -> setter.set(path, cb.isChecked() ? ((Enum<?>)vals[1]).name() : ((Enum<?>)vals[0]).name()));
                row.add(cb).right();
            }else{
                row.add(new Label(label)).left().growX();
                final Object[] current = {value};
                TextButton pick = row.button(String.valueOf(value), () -> {}).height(36f).padLeft(4f).get();
                pick.clicked(() -> {
                    Seq<String> names = new Seq<>();
                    for(Object v : vals) names.add(((Enum<?>)v).name());
                    showSpecialPicker("选择 " + WorkshopProps.label(f.getName()), names, Icon.list, picked -> {
                        for(Object v : vals){
                            if(((Enum<?>)v).name().equals(picked)){
                                current[0] = v;
                                setter.set(path, picked);
                                pick.setText(picked);
                                return;
                            }
                        }
                    });
                });
            }
            t.add(row).growX().padTop(3f).padBottom(3f).row();
            return;
        }
        if(type == Color.class){
            Table row = new Table();
            row.left();
            row.add(new Label(label)).left().growX();
            Color col = value instanceof Color c ? c : Color.white;
            Image sw = new Image(Tex.whiteui);
            sw.setColor(col);
            row.add(sw).size(28f).padRight(4f);
            Label hexLabel = new Label(WorkshopProps.colorHex(col, true));
            row.add(hexLabel).right().width(100f).padRight(4f);
            row.button("编辑颜色", () -> {
                new ColorPickerDialog(WorkshopProps.label(f.getName()), WorkshopProps.colorHex(col, false)).show(hex -> {
                    if(setter.set(path, hex + "ff")){
                        Color chosen = Color.valueOf(hex + "ff");
                        sw.setColor(chosen);
                        hexLabel.setText(WorkshopProps.colorHex(chosen, true));
                    }
                });
            }).height(36f);
            t.add(row).growX().padTop(3f).padBottom(3f).row();
            return;
        }
        if(type == Effect.class || Effect.class.isAssignableFrom(type)){
            Table row = new Table();
            row.left();
            row.add(new Label(label)).left().growX();
            String name = WorkshopProps.serialize(value);
            TextButton pick = row.button(name == null || name.isEmpty() ? "未知" : name, () -> {}).height(36f).get();
            pick.clicked(() -> {
                Seq<String> names = WorkshopProps.effectNames();
                showSpecialPicker("选择特效", names, Icon.effect, picked -> {
                    if(setter.set(path, picked)){
                        pick.setText(picked);
                    }
                }, 1);
            });
            t.add(row).growX().padTop(3f).padBottom(3f).row();
            return;
        }
        if(Sound.class.isAssignableFrom(type)){
            Table row = new Table();
            row.left();
            row.add(new Label(label)).left().growX();
            String name = WorkshopProps.serialize(value);
            TextButton pick = row.button(name == null || name.isEmpty() ? "未知" : name, () -> {}).height(36f).get();
            pick.clicked(() -> {
                Seq<String> names = WorkshopProps.soundNames();
                showSpecialPicker("选择音效", names, Icon.music, picked -> {
                    if(setter.set(path, picked)){
                        pick.setText(picked);
                    }
                }, 2);
            });
            t.add(row).growX().padTop(3f).padBottom(3f).row();
            return;
        }
        if(MappableContent.class.isAssignableFrom(type)){
            Table row = new Table();
            row.left();
            row.add(new Label(label)).left().growX();
            String name = value instanceof MappableContent mc ? WorkshopContent.locName(mc) : "无";
            TextButton pick = row.button(name, () -> {}).height(36f).get();
            pick.clicked(() -> {
                Seq<MappableContent> candidates = contentCandidates(type);
                showContentPicker("选择 " + label, candidates, picked -> {
                    if(setter.set(path, WorkshopContent.nameOf(picked))){
                        pick.setText(WorkshopContent.locName(picked));
                    }
                });
            });
            t.add(row).growX().padTop(3f).padBottom(3f).row();
            return;
        }
        if(type == float.class || type == Float.class || type == double.class || type == Double.class
            || type == int.class || type == Integer.class || type == long.class || type == Long.class
            || type == short.class || type == Short.class || type == byte.class || type == Byte.class){
            addSliderFieldInternal(t, owner, path, label, f, 0f, 0f, 0f, 2, setter);
            return;
        }
        if(type == String.class){
            if(owner instanceof BulletType && isBulletSpriteField(f.getName())){
                addBulletSpritePickerRow(t, owner, path, label, f, setter);
                return;
            }
            Table row = new Table();
            row.left();
            row.add(new Label(label)).left().growX();
            TextField tf = new TextField(value == null ? "" : String.valueOf(value));
            tf.setMaxLength(400);
            tf.changed(() -> setter.set(path, tf.getText()));
            row.add(tf).width(compact() ? 130f : 230f).right();
            t.add(row).growX().padTop(3f).padBottom(3f).row();
        }
    }

    private static boolean isBulletSpriteField(String name){
        return name != null && ("sprite".equals(name) || name.endsWith("Sprite"));
    }

    private void addBulletSpritePickerRow(Table t, Object owner, String path, String label, Field f, SetFn setter){
        Object value = WorkshopProps.get(f, owner);
        Table row = new Table();
        row.left();
        row.add(new Label(label)).left().growX();
        String current = value == null ? "" : String.valueOf(value);
        TextButton pick = row.button(current.isEmpty() ? "（无贴图）" : current, () -> {}).height(36f).padLeft(4f).get();
        pick.clicked(() -> showGameTexturePicker("选择弹药贴图", picked -> {
            if(setter.set(path, picked)){
                pick.setText(picked);
            }
        }));
        t.add(row).growX().padTop(3f).padBottom(3f).row();
    }

    private void showGameTexturePicker(String title, Cons<String> onPick){
        BaseDialog d = new BaseDialog(title);
        pickerDepth++;
        d.hidden(() -> {
            pickerDepth = Math.max(0, pickerDepth - 1);
            if(pendingRebuild){
                pendingRebuild = false;
                rebuild();
            }
        });
        TextField search = new TextField();
        search.setMessageText("搜索贴图名称…");
        d.cont.add(search).growX().pad(6f).row();

        Seq<TextureAtlas.AtlasRegion> ammo = WorkshopTextureCatalog.ammoRegions();
        ObjectSet<String> ammoNames = new ObjectSet<>();
        for(TextureAtlas.AtlasRegion region : ammo) ammoNames.add(region.name);
        Seq<TextureAtlas.AtlasRegion> others = WorkshopTextureCatalog.otherRegions(ammoNames);

        Table list = new Table();
        list.top().left();
        ScrollPane pane = new ScrollPane(list);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        d.cont.add(pane).width(Math.min(uiWidth() - 70f, 560f))
            .height(Math.min(uiHeight() - 220f, 520f)).pad(6f).row();

        Runnable fill = () -> {
            list.clear();
            String q = search.getText() == null ? "" : search.getText().trim().toLowerCase(Locale.ROOT);
            boolean any = false;
            any |= addTextureSection(list, "弹药贴图", ammo, q, d, onPick);
            any |= addTextureSection(list, "其他贴图", others, q, d, onPick);
            if(!any) list.add(hint("没有匹配的贴图")).left().pad(8f).row();
        };
        search.changed(fill);
        fill.run();
        d.buttons.button("@back", Icon.left, d::hide).size(220f, 54f);
        d.closeOnBack();
        d.show();
    }

    private boolean addTextureSection(Table list, String title, Seq<TextureAtlas.AtlasRegion> regions,
                                      String query, BaseDialog dialog, Cons<String> onPick){
        boolean header = false;
        for(TextureAtlas.AtlasRegion region : regions){
            if(!query.isEmpty() && !region.name.toLowerCase(Locale.ROOT).contains(query)) continue;
            if(!header){
                list.add(new Label(title)).color(Pal.accent).left().padTop(4f).padBottom(2f).row();
                header = true;
            }
            final TextureAtlas.AtlasRegion picked = region;
            list.button(region.name, new TextureRegionDrawable(region), () -> {
                dialog.hide();
                onPick.get(picked.name);
            }).growX().height(42f).pad(2f).left().row();
        }
        return header;
    }

    private Seq<MappableContent> contentCandidates(Class<?> type){
        Seq<MappableContent> out = new Seq<>();
        if(Block.class.isAssignableFrom(type)){
            for(Block b : content.blocks()) out.add(b);
        }else if(UnitType.class.isAssignableFrom(type)){
            for(UnitType u : content.units()) out.add(u);
        }else if(Item.class.isAssignableFrom(type)){
            for(Item i : content.items()) out.add(i);
        }else if(Liquid.class.isAssignableFrom(type)){
            for(Liquid l : content.liquids()) out.add(l);
        }else if(StatusEffect.class.isAssignableFrom(type)){
            for(StatusEffect s : content.statusEffects()) out.add(s);
        }else if(Weather.class.isAssignableFrom(type)){
            for(Weather w : content.weathers()) out.add(w);
        }else if(Planet.class.isAssignableFrom(type)){
            for(Planet p : content.planets()) out.add(p);
        }else{
            for(Block b : content.blocks()) if(type.isInstance(b)) out.add(b);
            for(UnitType u : content.units()) if(type.isInstance(u)) out.add(u);
            for(Item i : content.items()) if(type.isInstance(i)) out.add(i);
            for(Liquid l : content.liquids()) if(type.isInstance(l)) out.add(l);
            for(StatusEffect s : content.statusEffects()) if(type.isInstance(s)) out.add(s);
            for(Weather w : content.weathers()) if(type.isInstance(w)) out.add(w);
            for(Planet p : content.planets()) if(type.isInstance(p)) out.add(p);
        }
        out.sort((a, b) -> {
            String an = WorkshopContent.locName(a);
            String bn = WorkshopContent.locName(b);
            return an.compareToIgnoreCase(bn);
        });
        return out;
    }

    private void addSliderField(Table t, Object owner, String path, String label, float min, float max, float step, int decimals, SetFn setter){
        Object realOwner = owner;
        String fieldName = path;
        Field f;
        if(path.contains(".")){
            int idx = path.lastIndexOf('.');
            Object parent = WorkshopProps.getPath(owner, path.substring(0, idx));
            if(parent == null) return;
            realOwner = parent;
            fieldName = path.substring(idx + 1);
        }
        f = WorkshopProps.findField(realOwner.getClass(), fieldName);
        if(f == null) return;
        addSliderFieldInternal(t, realOwner, path, label, f, min, max, step, decimals, setter);
    }

    private void addSliderFieldIfExists(Table t, Object owner, String fieldName, String label, float min, float max, float step, int decimals, SetFn setter){
        Field f = WorkshopProps.findField(owner.getClass(), fieldName);
        if(f == null) return;
        addSliderFieldInternal(t, owner, fieldName, label, f, min, max, step, decimals, setter);
    }

    private void addSliderFieldInternal(Table t, Object owner, String path, String label, Field f, float min, float max, float step, int decimals, SetFn setter){
        String fieldName = f.getName();
        Object value = WorkshopProps.get(f, owner);

        Table row = new Table();
        row.left();
        row.add(new Label(label)).left().growX();
        TextField tf = new TextField(WorkshopProps.serialize(value));
        tf.setMaxLength(32);
        tf.changed(() -> setter.set(path, tf.getText().trim()));
        row.add(tf).width(compact() ? 90f : 120f).right();
        t.add(row).growX().padTop(3f).padBottom(3f).row();
    }

    private void addRequirementsRow(Table t){
        if(!(selected instanceof Block block)) return;
        Table row = new Table();
        row.left();
        row.add(new Label("建造成本")).left().growX();
        t.add(row).growX().padTop(3f).padBottom(2f).row();
        addStackListEditor(t, block.requirements, "添加资源", arr -> {
            if(selected instanceof Block b){
                b.requirements = arr;
                WorkshopContent.setProperty(selected, "requirements", WorkshopProps.requirementsText(arr));
            }
        });
        t.add().height(4f).row();
    }

    /** Item stack editor: small icon + name + amount input, with add/remove. */
    private void addStackListEditor(Table t, ItemStack[] stacks, String addLabel, Cons<ItemStack[]> onChange){
        Table list = new Table();
        list.left();
        if(stacks != null){
            for(ItemStack stack : stacks){
                if(stack == null || stack.item == null) continue;
                Table row = new Table();
                row.left();
                if(stack.item.uiIcon != null) row.image(stack.item.uiIcon).size(24f).padRight(6f);
                row.add(new Label(WorkshopContent.locName(stack.item))).left().width(110f);
                TextField tf = new TextField(String.valueOf(stack.amount));
                tf.setMaxLength(9);
                tf.changed(() -> {
                    try{
                        stack.amount = Math.max(0, Integer.parseInt(tf.getText().trim()));
                        onChange.get(stacks);
                    }catch(Throwable ignored){
                    }
                });
                row.add(tf).width(80f).padLeft(4f);
                row.button(Icon.cancel, () -> {
                    Seq<ItemStack> keep = new Seq<>();
                    for(ItemStack s : stacks){
                        if(s != stack) keep.add(s);
                    }
                    onChange.get(keep.toArray(ItemStack.class));
                    rebuild();
                }).size(36f).padLeft(4f);
                list.add(row).growX().padBottom(3f).row();
            }
        }
        if(stacks == null || stacks.length == 0) list.add(hint("（空）")).left().pad(2f).row();
        t.add(list).growX().padLeft(4f).row();
        t.button(addLabel, Icon.add, () -> showContentPicker("选择物资", contentCandidates(Item.class), picked -> {
            if(!(picked instanceof Item item)) return;
            Seq<ItemStack> keep = new Seq<>();
            if(stacks != null) for(ItemStack s : stacks) keep.add(s);
            keep.add(new ItemStack(item, 10));
            onChange.get(keep.toArray(ItemStack.class));
            rebuild();
        })).height(38f).left().padTop(3f).row();
    }

    private float[] numericRange(String name, Class<?> type){
        switch(name){
            case "health": return new float[]{1f, 20000f, 1f, 0};
            case "armor": return new float[]{0f, 30f, 0.5f, 1};
            case "range": return new float[]{0f, 2000f, 5f, 0};
            case "reload": return new float[]{0.1f, 600f, 0.5f, 1};
            case "speed": return new float[]{0f, 100f, 0.1f, 2};
            case "rotateSpeed": return new float[]{0f, 40f, 0.5f, 1};
            case "inaccuracy": return new float[]{0f, 180f, 1f, 0};
            case "shootCone": return new float[]{0f, 180f, 1f, 0};
            case "maxAmmo": return new float[]{1f, 500f, 1f, 0};
            case "ammoPerShot": return new float[]{1f, 100f, 1f, 0};
            case "recoil": return new float[]{0f, 10f, 0.1f, 1};
            case "cooldownTime": return new float[]{0f, 240f, 0.5f, 1};
            case "itemCapacity": return new float[]{0f, 5000f, 1f, 0};
            case "liquidCapacity": return new float[]{0f, 5000f, 1f, 0};
            case "buildTime": return new float[]{0f, 1200f, 1f, 0};
            case "craftTime": return new float[]{0f, 1200f, 1f, 0};
            case "drillTime": return new float[]{10f, 3600f, 5f, 0};
            case "tier": return new float[]{0f, 10f, 1f, 0};
            case "powerProduction": return new float[]{0f, 10000f, 1f, 0};
            case "damage": return new float[]{0f, 10000f, 0.5f, 1};
            case "splashDamage": return new float[]{0f, 10000f, 0.5f, 1};
            case "splashDamageRadius": return new float[]{0f, 500f, 1f, 0};
            case "statusDuration": return new float[]{0f, 3600f, 10f, 0};
            case "statusChance": return new float[]{0f, 1f, 0.01f, 2};
            case "lifetime": return new float[]{0f, 1000f, 1f, 0};
            case "fragBullets": return new float[]{0f, 100f, 1f, 0};
            case "x": return new float[]{-100f, 100f, 0.5f, 1};
            case "y": return new float[]{-100f, 100f, 0.5f, 1};
            case "shots": return new float[]{1f, 40f, 1f, 0};
            case "shotDelay": return new float[]{0f, 120f, 0.5f, 1};
            case "firstShotDelay": return new float[]{0f, 180f, 0.5f, 1};
            case "shake": return new float[]{0f, 30f, 0.5f, 1};
            case "volume": return new float[]{0f, 1f, 0.01f, 2};
            case "cost": return new float[]{0f, 10f, 0.05f, 2};
            case "hardness": return new float[]{0f, 10f, 1f, 0};
            case "explosiveness": return new float[]{0f, 2f, 0.01f, 2};
            case "flammability": return new float[]{0f, 2f, 0.01f, 2};
            case "radioactivity": return new float[]{0f, 2f, 0.01f, 2};
            case "viscosity": return new float[]{0f, 5f, 0.01f, 2};
            case "heatCapacity": return new float[]{0f, 5f, 0.01f, 2};
        }
        return null;
    }

    private static String fmt(float v, int decimals){
        if(decimals <= 0) return String.valueOf(Math.round(v));
        return String.format(Locale.ROOT, "%." + decimals + "f", v);
    }

    private static String numText(float v, Class<?> type, int decimals){
        if(type == int.class || type == Integer.class || type == long.class || type == Long.class
            || type == short.class || type == Short.class || type == byte.class || type == Byte.class){
            return String.valueOf(Math.round(v));
        }
        return fmt(v, Math.max(0, decimals));
    }

    /* ------------------------------------------------------------------ */
    /* Visual editor                                                      */
    /* ------------------------------------------------------------------ */

    private void ensureVisualDraft(){
        if(selected == null) return;
        if(visualDraft != null && visualDraftFor == selected) return;
        String kind = WorkshopContent.kindOf(selected);
        WorkshopContent.Visual stored = WorkshopContent.visualOf(kind, WorkshopContent.nameOf(selected), false);
        WorkshopContent.Visual v = new WorkshopContent.Visual();
        if(stored != null){
            v.kind = stored.kind;
            v.target = stored.target;
            v.baseTexture = stored.baseTexture;
            v.barrelTexture = stored.barrelTexture;
            v.baseOffsetX = stored.baseOffsetX;
            v.baseOffsetY = stored.baseOffsetY;
            v.barrelOffsetX = stored.barrelOffsetX;
            v.barrelOffsetY = stored.barrelOffsetY;
            v.baseScale = stored.baseScale;
            v.barrelScale = stored.barrelScale;
            v.baseFrames = stored.baseFrames;
            v.baseColumns = stored.baseColumns;
            v.baseAnimSpeed = stored.baseAnimSpeed;
            v.baseLoop = stored.baseLoop;
            v.baseFireSync = stored.baseFireSync;
            v.partTextures = clonePartTextures(stored.partTextures);
            v.scale = stored.scale;
            v.animSpeed = stored.animSpeed;
            v.frames = stored.frames;
            v.columns = stored.columns;
            v.loop = stored.loop;
            v.fireSync = stored.fireSync;
            v.layers = cloneLayers(stored.layers);
        }else{
            v.kind = kind;
            v.target = WorkshopContent.nameOf(selected);
        }
        visualDraft = v;
        visualDraftFor = selected;
    }

    private static WorkshopContent.Visual.TextureLayer[] cloneLayers(WorkshopContent.Visual.TextureLayer[] src){
        if(src == null) return new WorkshopContent.Visual.TextureLayer[0];
        WorkshopContent.Visual.TextureLayer[] out = new WorkshopContent.Visual.TextureLayer[src.length];
        for(int i = 0; i < src.length; i++){
            WorkshopContent.Visual.TextureLayer s = src[i];
            if(s == null) continue;
            WorkshopContent.Visual.TextureLayer d = new WorkshopContent.Visual.TextureLayer();
            d.target = s.target;
            d.texture = s.texture;
            d.frames = s.frames;
            d.columns = s.columns;
            d.offsetX = s.offsetX;
            d.offsetY = s.offsetY;
            d.scale = s.scale;
            d.animSpeed = s.animSpeed;
            d.loop = s.loop;
            d.fireSync = s.fireSync;
            d.recoilIndex = s.recoilIndex;
            out[i] = d;
        }
        return out;
    }

    private static WorkshopContent.Visual.PartTexture[] clonePartTextures(WorkshopContent.Visual.PartTexture[] src){
        if(src == null) return new WorkshopContent.Visual.PartTexture[0];
        WorkshopContent.Visual.PartTexture[] out = new WorkshopContent.Visual.PartTexture[src.length];
        for(int i = 0; i < src.length; i++){
            WorkshopContent.Visual.PartTexture s = src[i];
            if(s == null) continue;
            WorkshopContent.Visual.PartTexture d = new WorkshopContent.Visual.PartTexture();
            d.key = s.key;
            d.texture = s.texture;
            out[i] = d;
        }
        return out;
    }

    private void buildVisualEditor(Table t){
        ensureVisualDraft();
        WorkshopContent.Visual v = visualDraft;
        if(v == null) return;
        boolean turret = selected instanceof Turret;
        sectionTitle(t, "模拟运行");
        if(selected instanceof Block || selected instanceof UnitType){
            try{
                WorkshopVisual.applyTo(selected, v);
            }catch(Throwable ignored){
            }
            if(selected instanceof Block b){
                t.add(new WorkshopBlockSim(b, simAvailableWidth())).growX().row();
            }else{
                t.add(new WorkshopTurretSim(selected, v, simAvailableWidth())).growX().row();
            }
        }else{
            t.add(hint("只有自定义建筑和单位可以模拟运行。")).left().growX().wrap().row();
        }
        if(turret){
            sectionTitle(t, "炮塔运动 / 动画参数");
            SetFn baseSet = contentSetter();
            SetFn set = (path, value) -> {
                boolean ok = baseSet.set(path, value);
                if(ok) refreshVisualPreview();
                return ok;
            };
            addSliderField(t, selected, "recoil", "后坐力", 0f, 10f, 0.1f, 1, set);
            addSliderField(t, selected, "recoilTime", "后坐时间（-1 跟随装填）", -1f, 240f, 0.5f, 1, set);
            addSliderField(t, selected, "recoils", "后坐力槽数（多炮管）", -1f, 10f, 1f, 0, set);
            addSliderField(t, selected, "rotateSpeed", "旋转速度", 0f, 40f, 0.5f, 1, set);
            addSliderField(t, selected, "shootWarmupSpeed", "预热速度", 0f, 1f, 0.005f, 3, set);
            addSliderField(t, selected, "cooldownTime", "冷却时间", 0f, 240f, 0.5f, 1, set);
            addSliderField(t, selected, "elevation", "阴影高度（-1 自动）", -1f, 20f, 0.5f, 1, set);
            addSliderField(t, selected, "shake", "开火震动", 0f, 30f, 0.5f, 1, set);
            t.add(hint("这些参数影响炮塔旋转 / 后坐 / 预热 / 热区动画，会同步反映到上方模拟与游戏内显示。")).left().growX().wrap().row();
        }
        sectionTitle(t, "贴图关系");
        WorkshopVisual.PreviewData pdata = WorkshopVisual.previewData(selected, v);
        addTextureGroupRow(t, v, "base", turret, pdata.base, pdata.baseSource);
        if(turret){
            addTextureGroupRow(t, v, "barrel", true, pdata.frames != null && pdata.frames.length > 0 ? pdata.frames[0] : null, pdata.barrelSource);
            if(pdata.frames != null && pdata.frames.length > 1){
                Table framesRow = new Table();
                framesRow.left();
                for(int i = 0; i < pdata.frames.length; i++){
                    try{
                        framesRow.add(new Image(new TextureRegionDrawable(pdata.frames[i]))).size(34f).pad(2f);
                    }catch(Throwable ignored){
                    }
                    if((i + 1) % 8 == 0) framesRow.row();
                }
                t.add(new Label("炮管帧序列（共 " + pdata.frames.length + " 帧）")).left().padTop(2f).row();
                t.add(framesRow).left().row();
            }
        }
        Seq<WorkshopVisual.RelationGroup> relationGroups = WorkshopVisual.templateRelationGroups(selected);
        if(relationGroups.size > 0){
            t.add(new Label("模板贴图关系（原版 / MOD 模板实际使用的其余贴图）")).left().padTop(6f).row();
            for(WorkshopVisual.RelationGroup group : relationGroups){
                Label gl = new Label(group.label);
                gl.setColor(Pal.accent);
                try{
                    gl.setFontScale(0.92f);
                }catch(Throwable ignored){
                }
                t.add(gl).left().padTop(4f).row();
                for(WorkshopVisual.Relation rel : group.items){
                    addRelationRow(t, rel);
                }
            }
        }
        if(turret){
            Table extraHeader = new Table();
            extraHeader.left();
            extraHeader.add(new Label("额外贴图（从上到下，越靠上越后绘制；按住空白处或 ≡ 拖动调整顺序）")).left();
            Label dragStatus = new Label("");
            dragStatus.setColor(Pal.accent);
            try{
                dragStatus.setFontScale(0.88f);
            }catch(Throwable ignored){
            }
            extraHeader.add(dragStatus).left().padLeft(8f);
            t.add(extraHeader).left().padTop(4f).row();
            if(v.layers == null) v.layers = new WorkshopContent.Visual.TextureLayer[0];
            Seq<Table> layerRows = new Seq<>();
            for(int i = 0; i < v.layers.length; i++){
                addLayerRow(t, v, i, layerRows, dragStatus);
            }
            t.button("新建贴图", Icon.add, () -> {
                if(v.layers == null) v.layers = new WorkshopContent.Visual.TextureLayer[0];
                WorkshopContent.Visual.TextureLayer[] arr = new WorkshopContent.Visual.TextureLayer[v.layers.length + 1];
                System.arraycopy(v.layers, 0, arr, 0, v.layers.length);
                WorkshopContent.Visual.TextureLayer created = new WorkshopContent.Visual.TextureLayer();
                arr[v.layers.length] = created;
                v.layers = arr;
                visualExpanded.add(visualKey("layer@" + System.identityHashCode(created)));
                rebuild();
            }).height(40f).left().padTop(2f).row();
        }
        t.add(hint("关系：底座固定；炮管随炮塔朝向旋转；炮管部件按后坐力槽轮流后坐（多管炮塔与原版一致）；装饰部件按预热 / 开火进度变化；液体 / 顶层 / 热区 / 轮廓贴图按模板规则绘制；额外贴图按列表顺序叠加在最上层。点击每个贴图的「设置」可单独展开位置与动画；自定义贴图目标选「炮管」并填写后坐力槽（0、1…）即可加入对应炮管的轮流后坐。导入的 PNG 保存在模组配置目录的 workshop-textures 中，导出 MOD 时可一并携带。")).left().growX().wrap().padBottom(4f).row();
        t.add().height(8f).row();
        Table buttons = new Table();
        buttons.button("应用并保存外观", Icon.ok, () -> {
            String kind = WorkshopContent.kindOf(selected);
            WorkshopContent.Visual stored = WorkshopContent.visualOf(kind, WorkshopContent.nameOf(selected), true);
            stored.kind = kind;
            stored.target = WorkshopContent.nameOf(selected);
            stored.baseTexture = v.baseTexture;
            stored.barrelTexture = v.barrelTexture;
            stored.baseOffsetX = v.baseOffsetX;
            stored.baseOffsetY = v.baseOffsetY;
            stored.barrelOffsetX = v.barrelOffsetX;
            stored.barrelOffsetY = v.barrelOffsetY;
            stored.baseScale = v.baseScale;
            stored.barrelScale = v.barrelScale;
            stored.baseFrames = v.baseFrames;
            stored.baseColumns = v.baseColumns;
            stored.baseAnimSpeed = v.baseAnimSpeed;
            stored.baseLoop = v.baseLoop;
            stored.baseFireSync = v.baseFireSync;
            stored.partTextures = clonePartTextures(v.partTextures);
            stored.scale = v.scale;
            stored.animSpeed = v.animSpeed;
            stored.frames = v.frames;
            stored.columns = v.columns;
            stored.loop = v.loop;
            stored.fireSync = v.fireSync;
            stored.layers = cloneLayers(v.layers);
            WorkshopContent.saveVisual(stored);
            ui.showInfoFade("外观已应用并保存");
            rebuild();
        }).height(44f).padRight(6f);
        buttons.button("移除自定义外观", Icon.cancel, () -> {
            WorkshopContent.removeVisual(WorkshopContent.kindOf(selected), WorkshopContent.nameOf(selected));
            visualDraft = null;
            visualDraftFor = null;
            ui.showInfoFade("已移除自定义外观");
            rebuild();
        }).height(44f);
        t.add(buttons).left().row();
    }

    private String visualKey(String key){
        return (selected == null ? "" : WorkshopContent.nameOf(selected)) + ":" + key;
    }

    private boolean visualOpen(String key){
        return visualExpanded.contains(visualKey(key));
    }

    private void toggleVisual(String key){
        String k = visualKey(key);
        if(!visualExpanded.remove(k)) visualExpanded.add(k);
        rebuild();
    }

    private static String layerVisualKey(WorkshopContent.Visual.TextureLayer layer){
        return "layer@" + System.identityHashCode(layer);
    }

    /** Base / barrel row with its own expandable position and animation settings. */
    private void addTextureGroupRow(Table t, WorkshopContent.Visual v, String kind, boolean turret,
                                    @Nullable TextureRegion thumb, String source){
        boolean base = "base".equals(kind);
        String label = base ? (turret ? "底座贴图" : "主贴图") : "炮管贴图";
        String key = "tex:" + kind;
        boolean open = visualOpen(key);
        Table row = new Table();
        row.left();
        row.add(new Label(label)).left().width(compact() ? 76f : 90f);
        if(thumb != null){
            try{
                row.add(new Image(new TextureRegionDrawable(thumb))).size(34f).padRight(6f);
            }catch(Throwable ignored){
            }
        }
        Label src = new Label(source == null ? "" : source);
        src.setColor(Color.lightGray);
        src.setWrap(true);
        try{
            src.setFontScale(0.86f);
        }catch(Throwable ignored){
        }
        row.add(src).left().growX();
        row.button(open ? "收起 ▾" : "设置 ▸", () -> toggleVisual(key)).height(36f).padLeft(4f);
        t.add(row).growX().padTop(2f).padBottom(2f).row();
        if(!open) return;
        Table s = new Table();
        s.left();
        addVisualTextureActions(s, v, base);
        if(!turret){
            if(base){
                s.add(hint("其它类型当前只替换主贴图。")).left().growX().wrap().row();
            }
            t.add(s).growX().padLeft(14f).row();
            return;
        }
        if(base){
            addDraftSlider(s, v, "baseOffsetX", "X偏移", -100f, 100f, 1f, 0);
            addDraftSlider(s, v, "baseOffsetY", "Y偏移", -100f, 100f, 1f, 0);
            addDraftSlider(s, v, "baseScale", "底座缩放", 0.1f, 5f, 0.05f, 2);
            addDraftIntRow(s, v, "baseFrames", "帧数（横向 / 网格）");
            addDraftIntRow(s, v, "baseColumns", "每行列数");
            addDraftSlider(s, v, "baseAnimSpeed", "动画速度（帧/秒）", 0f, 60f, 1f, 1);
            addDraftBool(s, v, "baseLoop", "循环播放");
            addDraftBool(s, v, "baseFireSync", "开火同步动画");
            s.add(hint("底座帧数 / 动画参数在导入自定义底座贴图后生效。")).left().growX().wrap().row();
        }else{
            addDraftSlider(s, v, "barrelOffsetX", "X偏移", -100f, 100f, 1f, 0);
            addDraftSlider(s, v, "barrelOffsetY", "Y偏移", -100f, 100f, 1f, 0);
            addDraftSlider(s, v, "barrelScale", "炮管缩放", 0.1f, 5f, 0.05f, 2);
            addDraftIntRow(s, v, "frames", "帧数（横向 / 网格）");
            addDraftIntRow(s, v, "columns", "每行列数");
            addDraftSlider(s, v, "animSpeed", "动画速度（帧/秒）", 0f, 60f, 1f, 1);
            addDraftBool(s, v, "loop", "循环播放");
            addDraftBool(s, v, "fireSync", "开火同步动画");
            s.add(hint("炮管帧数 / 动画参数在导入自定义炮管贴图后生效。")).left().growX().wrap().row();
        }
        t.add(s).growX().padLeft(14f).row();
    }

    private void addVisualTextureActions(Table s, WorkshopContent.Visual v, boolean base){
        String label = base ? (selected instanceof Turret ? "底座贴图" : "主贴图") : "炮管贴图";
        boolean has = base ? (v.baseTexture != null && !v.baseTexture.isEmpty())
            : (v.barrelTexture != null && !v.barrelTexture.isEmpty());
        Table actions = new Table();
        actions.left();
        actions.button(has ? "更换贴图…" : "导入贴图…", Icon.file, () -> {
            FileChooser.open("png").title("选择" + label).submit(file -> Core.app.post(() -> {
                String saved = WorkshopVisual.importTexture(file, WorkshopContent.nameOf(selected) + (base ? "-base" : "-barrel"));
                if(saved != null){
                    if(base) v.baseTexture = saved;
                    else v.barrelTexture = saved;
                    rebuild();
                }else{
                    ui.showErrorMessage(WorkshopContent.lastError == null ? "导入失败" : WorkshopContent.lastError);
                }
            }));
        }).height(36f).padRight(4f);
        if(has){
            actions.button("清除", Icon.cancel, () -> {
                if(base) v.baseTexture = "";
                else v.barrelTexture = "";
                rebuild();
            }).height(36f);
        }
        s.add(actions).left().padBottom(2f).row();
    }

    private void addRelationRow(Table t, WorkshopVisual.Relation rel){
        String role = rel.label == null ? "" : rel.label;
        TextureRegion[] frames = rel.frames;
        float labelWidth = compact() ? 92f : 118f;
        boolean replaceable = visualDraft != null && WorkshopVisual.supportsPartOverride(rel.key);
        String relExpandKey = "rel:" + rel.key;
        boolean open = replaceable && visualOpen(relExpandKey);
        Table row = new Table();
        row.left();
        row.add(new Label(role)).left().width(labelWidth);
        if(frames != null && frames.length > 0){
            int show = Math.min(frames.length, 4);
            for(int i = 0; i < show; i++){
                try{
                    row.add(new Image(new TextureRegionDrawable(frames[i]))).size(28f).pad(1f);
                }catch(Throwable ignored){
                }
            }
            if(frames.length > show){
                Label more = new Label("+" + (frames.length - show) + " 帧");
                more.setColor(Color.lightGray);
                row.add(more).padLeft(2f);
            }
        }else{
            Label none = new Label("（无贴图）");
            none.setColor(Color.lightGray);
            row.add(none);
        }
        if(rel.detail != null && !rel.detail.isEmpty()){
            Label d = new Label(rel.detail);
            d.setColor(Color.lightGray);
            d.setWrap(true);
            try{
                d.setFontScale(0.86f);
            }catch(Throwable ignored){
            }
            row.add(d).left().growX().padLeft(6f);
        }
        if(replaceable){
            row.button(open ? "贴图 ▾" : "贴图 ▸", () -> toggleVisual(relExpandKey)).height(30f).padLeft(4f);
        }
        t.add(row).growX().padTop(2f).row();
        if(rel.extras != null && rel.extras.size > 0){
            //Similar secondary textures of the same part share one compact line.
            Table extraRow = new Table();
            extraRow.left();
            extraRow.add().width(labelWidth);
            Label lead = new Label("同组：");
            lead.setColor(Color.lightGray);
            lead.setFontScale(0.86f);
            extraRow.add(lead).left().padRight(2f);
            for(WorkshopVisual.SubTexture sub : rel.extras){
                Label sl = new Label(sub.label);
                sl.setColor(Color.lightGray);
                sl.setFontScale(0.86f);
                extraRow.add(sl).left().padLeft(4f).padRight(1f);
                int show = Math.min(sub.frames.length, 3);
                for(int i = 0; i < show; i++){
                    try{
                        extraRow.add(new Image(new TextureRegionDrawable(sub.frames[i]))).size(22f).pad(1f);
                    }catch(Throwable ignored){
                    }
                }
                if(sub.frames.length > show){
                    Label more = new Label("+" + (sub.frames.length - show));
                    more.setColor(Color.lightGray);
                    extraRow.add(more).padLeft(1f);
                }
            }
            t.add(extraRow).growX().padBottom(2f).row();
        }else{
            t.add().height(2f).row();
        }
        if(open){
            WorkshopContent.Visual.PartTexture existing = findPartTexture(visualDraft, rel.key, false);
            Table replaceRow = new Table();
            replaceRow.left();
            replaceRow.add().width(labelWidth);
            Label current = new Label(existing == null || existing.texture == null || existing.texture.isEmpty()
                ? "（使用模板原贴图）" : existing.texture);
            current.setColor(Color.lightGray);
            current.setFontScale(0.86f);
            replaceRow.add(current).left().growX();
            replaceRow.button(existing == null ? "导入替换贴图…" : "更换替换贴图…", Icon.file, () -> {
                FileChooser.open("png").title("选择" + role + "替换贴图").submit(file -> Core.app.post(() -> {
                    String saved = WorkshopVisual.importTexture(file,
                        WorkshopContent.nameOf(selected) + "-" + rel.key.replaceAll("[^a-zA-Z0-9._-]", "-"));
                    if(saved != null){
                        WorkshopContent.Visual.PartTexture target = findPartTexture(visualDraft, rel.key, true);
                        if(target != null) target.texture = saved;
                        rebuild();
                    }else{
                        ui.showErrorMessage(WorkshopContent.lastError == null ? "导入失败" : WorkshopContent.lastError);
                    }
                }));
            }).height(34f).padLeft(4f);
            if(existing != null){
                replaceRow.button("清除", Icon.cancel, () -> {
                    removePartTexture(visualDraft, rel.key);
                    rebuild();
                }).height(34f).padLeft(4f);
            }
            t.add(replaceRow).growX().padLeft(14f).padBottom(2f).row();
        }
    }

    private static WorkshopContent.Visual.PartTexture findPartTexture(WorkshopContent.Visual v, String key, boolean create){
        if(v == null) return null;
        if(v.partTextures == null) v.partTextures = new WorkshopContent.Visual.PartTexture[0];
        for(WorkshopContent.Visual.PartTexture part : v.partTextures){
            if(part != null && key.equals(part.key)) return part;
        }
        if(!create) return null;
        WorkshopContent.Visual.PartTexture[] next = new WorkshopContent.Visual.PartTexture[v.partTextures.length + 1];
        System.arraycopy(v.partTextures, 0, next, 0, v.partTextures.length);
        WorkshopContent.Visual.PartTexture created = new WorkshopContent.Visual.PartTexture();
        created.key = key;
        next[v.partTextures.length] = created;
        v.partTextures = next;
        return created;
    }

    private static void removePartTexture(WorkshopContent.Visual v, String key){
        if(v == null || v.partTextures == null) return;
        for(int i = 0; i < v.partTextures.length; i++){
            WorkshopContent.Visual.PartTexture part = v.partTextures[i];
            if(part != null && key.equals(part.key)){
                WorkshopContent.Visual.PartTexture[] next = new WorkshopContent.Visual.PartTexture[v.partTextures.length - 1];
                System.arraycopy(v.partTextures, 0, next, 0, i);
                System.arraycopy(v.partTextures, i + 1, next, i, v.partTextures.length - i - 1);
                v.partTextures = next;
                return;
            }
        }
    }

    private void buildSimulateTab(Table t){
        sectionTitle(t, "开火 / 待机模拟");
        if(!(selected instanceof Block) && !(selected instanceof UnitType)){
            t.add(hint("只有自定义建筑和单位支持模拟。")).left().padTop(4f).row();
            return;
        }
        WorkshopContent.Visual stored = WorkshopContent.visualOf(WorkshopContent.kindOf(selected), WorkshopContent.nameOf(selected), false);
        WorkshopContent.Visual v = visualDraft != null && visualDraftFor == selected ? visualDraft : stored;
        if(selected instanceof UnitType){
            t.add(new WorkshopTurretSim(selected, v, simAvailableWidth())).growX().row();
        }else if(selected instanceof Block b){
            t.add(new WorkshopBlockSim(b, simAvailableWidth())).growX().row();
        }
    }

    /** Applies the current visual draft, saves, then enters the real game simulation. */
    private void enterSimulation(){
        if(!(selected instanceof Block)){
            ui.showInfoFade("只有自定义建筑可以打开模拟页");
            return;
        }
        editorTab = selected instanceof Turret ? "visual"
            : WorkshopContent.isDrillBlock(selected) ? "drillvisual" : "simulate";
        rebuild();
    }

    /** New texture / animation editor for drills (idle -> run -> release). */
    private void buildDrillVisualEditor(Table content){
        if(!(selected instanceof Block drill) || !WorkshopContent.isDrillBlock(drill)){
            content.add(hint("贴图动画页仅支持自定义钻机。")).left().row();
            return;
        }
        if(drillVisualDraft == null || drillVisualDraftFor != selected){
            DrillVisualData stored = WorkshopContent.drillVisualData(selected, false);
            drillVisualDraft = stored == null ? new DrillVisualData() : stored.copy();
            drillVisualDraftFor = selected;
        }
        DrillVisualData draft = drillVisualDraft;
        DrillVisualEditor editor = new DrillVisualEditor(drill, draft, () -> {
            WorkshopContent.saveDrillVisualData(selected, draft);
            drillVisualDraft = null;
            drillVisualDraftFor = null;
            ui.showInfoFade("钻机贴图动画已保存");
            rebuild();
        }, () -> {
            drillVisualDraft = null;
            drillVisualDraftFor = null;
            rebuild();
        });
        content.add(editor).growX().row();
    }

    /** Texture animation editor for custom conveyors. */
    private void buildConveyorVisualEditor(Table content){
        if(!(selected instanceof Conveyor || selected instanceof StackConveyor)
            || !WorkshopContent.isCustom(selected)){
            content.add(hint("贴图动画仅支持 Conveyor 模板的自定义传送带。")).left().row();
            return;
        }
        if(selected instanceof StackConveyor || WorkshopContent.stackConveyor(selected)){
            WorkshopContent.ensureStackVisualDefaults(selected);
        }
        if(conveyorVisualDraft == null || conveyorVisualDraftFor != selected){
            ConveyorVisualData stored = WorkshopContent.conveyorVisualData(selected, false);
            conveyorVisualDraft = stored == null ? new ConveyorVisualData() : stored.copy();
            conveyorVisualDraftFor = selected;
        }
        content.add(new ConveyorVisualEditor((Block)selected, conveyorVisualDraft)).growX().row();
    }

    /** Static per-region texture editor for item blocks / item bridges and other generic blocks. */
    private void buildBlockTextureEditor(Table content){
        if(!(selected instanceof Block block) || !WorkshopContent.hasEditableBlockTextures(selected)
            || !WorkshopContent.isCustom(selected)){
            content.add(hint("贴图编辑仅支持带有直接 TextureRegion 字段的自定义建筑。")).left().row();
            return;
        }
        if(blockTextureDraft == null || blockTextureDraftFor != selected){
            WorkshopContent.ensureBlockTextureDefaults(selected);
            BlockTextureData stored = WorkshopContent.blockTextureData(selected, false);
            blockTextureDraft = stored == null ? new BlockTextureData() : stored.copy();
            blockTextureDraftFor = selected;
        }
        content.add(new BlockTextureEditor(block, blockTextureDraft)).growX().row();
    }

    private void buildConduitVisualEditor(Table content){
        if(!(selected instanceof Conduit conduit) || !WorkshopContent.isCustom(selected)){
            content.add(hint("贴图编辑仅支持自定义流体管道。")).left().row();
            return;
        }
        if(conduitVisualDraft == null || conduitVisualDraftFor != selected){
            WorkshopContent.ensureConduitVisualDefaults(selected);
            ConduitVisualData stored = WorkshopContent.conduitVisualData(selected, false);
            conduitVisualDraft = stored == null ? new ConduitVisualData() : stored.copy();
            conduitVisualDraftFor = selected;
        }
        content.add(new ConduitVisualEditor(conduit, conduitVisualDraft)).growX().row();
    }

    private void buildGeneratorVisualEditor(Table content){
        if(!(selected instanceof PowerGenerator) || !(selected instanceof Block block)
            || !WorkshopContent.isCustom(selected)){
            content.add(hint("贴图动画仅支持自定义发电建筑。")).left().row();
            return;
        }
        if(generatorVisualDraft == null || generatorVisualDraftFor != selected){
            DrillVisualData stored = WorkshopContent.generatorVisualData(selected, false);
            generatorVisualDraft = stored == null ? new DrillVisualData() : stored.copy();
            generatorVisualDraftFor = selected;
        }
        content.add(new GeneratorVisualEditor(block, generatorVisualDraft)).growX().row();
    }

    /** New hierarchical turret texture/animation editor. */
    private void buildTurretVisualEditor(Table content){
        if(!(selected instanceof Turret)){
            content.add(hint("旧版贴图 / 动画已舍弃；新的贴图 / 动画编辑器仅支持自定义炮塔。"))
                .left().growX().wrap().row();
            return;
        }
        if(turretVisualDraft == null || turretVisualDraftFor != selected){
            TurretVisualData stored = WorkshopContent.turretVisualData(selected, false);
            turretVisualDraft = stored == null ? new TurretVisualData() : stored.copy();
            turretVisualDraftFor = selected;
        }
        TurretVisualData draft = turretVisualDraft;
        TurretVisualEditor editor = new TurretVisualEditor(selected, draft, () -> {
            WorkshopContent.saveTurretVisualData(selected, draft);
            WorkshopVisual.installCustomTurret(selected, null);
            turretVisualDraft = null;
            turretVisualDraftFor = null;
            rebuild();
        }, () -> {
            turretVisualDraft = null;
            turretVisualDraftFor = null;
            rebuild();
        });
        content.add(editor).growX().row();
    }

    /** Turret simulation page; the legacy texture/animation controls are intentionally omitted. */
    private void buildTurretSimulation(Table t){
        if(!(selected instanceof Block b)) return;
        sectionTitle(t, "模拟运行");
        //Keep the embedded simulation readable: its control column needs room
        //beside the canvas; an unbounded saved width made the canvas fill the
        //whole editor and hid the controls on wide screens.
        t.add(new WorkshopBlockSim(b, Math.min(simAvailableWidth(), 640f))).growX().row();
        t.add().height(8f).row();
        t.add(hint("旧版炮塔贴图 / 动画编辑已暂时隐藏；炮塔属性、弹药与冷却液请在对应页面配置，后续会用新的视觉系统重新制作。"))
            .left().growX().wrap().row();
    }

    /** Generic running simulation for drills, conveyors, power, factories, etc. */
    private void buildBlockSimulation(Table t){
        if(!(selected instanceof Block b)){
            t.add(hint("只有自定义建筑支持模拟。")).left().row();
            return;
        }
        sectionTitle(t, "运行模拟");
        t.add(hint("模拟窗口会按真实游戏逻辑运行该建筑；可通过窗口内的按钮切换状态、输入与资源。"))
            .left().growX().wrap().padBottom(4f).row();
        t.add(new WorkshopBlockSim(b, simAvailableWidth())).growX().row();
    }

    private static String layerTargetName(String target){
        if("barrel".equals(target)) return "炮管";
        if("liquid".equals(target)) return "液体显示贴图";
        return "装饰贴图";
    }

    private void addLayerRow(Table t, WorkshopContent.Visual v, int index, Seq<Table> rows, Label dragStatus){
        if(v.layers[index] == null){
            v.layers[index] = new WorkshopContent.Visual.TextureLayer();
        }
        final WorkshopContent.Visual.TextureLayer layer = v.layers[index];
        final int from = index;
        Table row = new Table();
        row.left();
        row.touchable = Touchable.enabled;
        Label handle = new Label("≡");
        handle.setColor(Pal.accent);
        try{
            handle.setFontScale(1.25f);
        }catch(Throwable ignored){
        }
        attachLayerDrag(row, v, from, rows, dragStatus);
        row.add(handle).width(22f).padRight(4f);
        row.add(new Label((index + 1) + ". " + layerTargetName(layer.target))).left().width(compact() ? 98f : 122f);
        boolean has = layer.texture != null && !layer.texture.isEmpty();
        if(has){
            WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(layer.texture,
                Math.max(1, layer.frames), Math.max(1, layer.columns));
            if(loaded != null && loaded.frames.length > 0){
                try{
                    row.add(new Image(new TextureRegionDrawable(loaded.frames[0]))).size(28f).pad(1f);
                }catch(Throwable ignored){
                }
            }
        }
        Label file = new Label(has ? layer.texture : "（未设置）");
        file.setColor(Color.lightGray);
        row.add(file).left().growX();
        boolean open = visualOpen(layerVisualKey(layer));
        row.button(open ? "收起 ▾" : "设置 ▸", () -> toggleVisual(layerVisualKey(layer))).height(34f).padLeft(2f);
        row.button("删除", Icon.cancel, () -> {
            WorkshopContent.Visual.TextureLayer[] arr = new WorkshopContent.Visual.TextureLayer[v.layers.length - 1];
            int k = 0;
            for(int i = 0; i < v.layers.length; i++){
                if(i != from) arr[k++] = v.layers[i];
            }
            v.layers = arr;
            rebuild();
        }).height(34f).padLeft(2f);
        t.add(row).growX().padTop(2f).row();
        rows.add(row);
        if(!open) return;

        Table s = new Table();
        s.left();
        Table targetRow = new Table();
        targetRow.left();
        targetRow.add(new Label("类型 / 目标")).left().growX();
        targetRow.button(layerTargetName(layer.target), () -> showLayerTargetPicker(v, from)).height(34f).minWidth(140f);
        s.add(targetRow).growX().padTop(2f).padBottom(2f).row();

        Table actions = new Table();
        actions.left();
        actions.button(has ? "更换贴图…" : "导入贴图…", Icon.file, () -> {
            FileChooser.open("png").title("选择" + layerTargetName(layer.target)).submit(file2 -> Core.app.post(() -> {
                String saved = WorkshopVisual.importTexture(file2, WorkshopContent.nameOf(selected) + "-" + layer.target + "-" + (from + 1));
                if(saved != null){
                    layer.texture = saved;
                    rebuild();
                }else{
                    ui.showErrorMessage(WorkshopContent.lastError == null ? "导入失败" : WorkshopContent.lastError);
                }
            }));
        }).height(36f).padRight(4f);
        if(has){
            actions.button("清除", Icon.cancel, () -> {
                layer.texture = "";
                rebuild();
            }).height(36f);
        }
        s.add(actions).left().padBottom(2f).row();

        addDraftSlider(s, layer, "offsetX", "X偏移", -100f, 100f, 1f, 0);
        addDraftSlider(s, layer, "offsetY", "Y偏移", -100f, 100f, 1f, 0);
        addDraftSlider(s, layer, "scale", "缩放", 0.1f, 5f, 0.05f, 2);
        if("barrel".equals(layer.target)){
            addDraftSlider(s, layer, "recoilIndex", "后坐力槽（-1 跟随整体）", -1f, 10f, 1f, 0);
        }
        addDraftIntRow(s, layer, "frames", "帧数（横向 / 网格）");
        addDraftIntRow(s, layer, "columns", "每行列数");
        addDraftSlider(s, layer, "animSpeed", "动画速度（帧/秒）", 0f, 60f, 1f, 1);
        addDraftBool(s, layer, "loop", "循环播放");
        addDraftBool(s, layer, "fireSync", "开火同步动画");
        s.add(hint(layerTargetHint(layer.target))).left().growX().wrap().row();
        t.add(s).growX().padLeft(28f).row();
    }

    private static String layerTargetHint(String target){
        if("barrel".equals(target)) return "炮管图层：随炮塔旋转；后坐力槽填 0、1… 对应轮流开火的炮管（Duo：0=左管、1=右管），-1 跟随整体后坐。";
        if("liquid".equals(target)) return "液体显示图层：按内含液体量与颜色绘制。";
        return "装饰图层：固定在底座位置，不随炮管旋转。";
    }

    private void attachLayerDrag(Element handle, WorkshopContent.Visual v, int from, Seq<Table> rows, Label dragStatus){
        handle.addListener(new InputListener(){
            boolean dragging;

            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                //Only the blank / label area of the row starts a drag; buttons keep their own clicks.
                if(event.targetActor != handle) return false;
                dragging = true;
                dragStatus.setText("拖动排序中…");
                event.stop();
                return true;
            }

            @Override
            public void touchDragged(InputEvent event, float x, float y, int pointer){
                if(!dragging) return;
                int target = layerDropIndex(rows, event.stageY);
                if(target >= 0) dragStatus.setText("拖动排序中… 目标：第 " + (target + 1) + " 层");
                event.stop();
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                if(!dragging) return;
                dragging = false;
                int target = layerDropIndex(rows, event.stageY);
                dragStatus.setText("");
                if(!event.isTouchFocusCancel() && target >= 0 && target != from
                    && from >= 0 && from < v.layers.length && target < v.layers.length){
                    WorkshopContent.Visual.TextureLayer moved = v.layers[from];
                    if(from < target){
                        for(int i = from; i < target; i++) v.layers[i] = v.layers[i + 1];
                    }else{
                        for(int i = from; i > target; i--) v.layers[i] = v.layers[i - 1];
                    }
                    v.layers[target] = moved;
                    rebuild();
                }
                event.stop();
            }
        });
    }

    private static int layerDropIndex(Seq<Table> rows, float stageY){
        if(rows == null || rows.isEmpty()) return -1;
        int best = -1;
        float bestDist = Float.MAX_VALUE;
        Vec2 p = new Vec2();
        for(int i = 0; i < rows.size; i++){
            Table r = rows.get(i);
            if(r == null || r.getScene() == null) continue;
            r.localToStageCoordinates(p.set(r.getWidth() / 2f, r.getHeight() / 2f));
            float d = Math.abs(p.y - stageY);
            if(d < bestDist){
                bestDist = d;
                best = i;
            }
        }
        return best;
    }

    private void showLayerTargetPicker(WorkshopContent.Visual v, int index){
        BaseDialog d = new BaseDialog("选择贴图目标");
        String[] targets = {"barrel", "decor", "liquid"};
        for(String target : targets){
            d.cont.button(layerTargetName(target), () -> {
                if(v.layers != null && index >= 0 && index < v.layers.length){
                    v.layers[index].target = target;
                }
                d.hide();
                rebuild();
            }).width(260f).height(46f).pad(3f).row();
        }
        d.buttons.button("@back", Icon.left, d::hide).size(200f, 48f);
        d.closeOnBack();
        d.show();
    }

    private void addDraftSlider(Table t, Object target, String field, String label, float min, float max, float step, int decimals){
        Field f = WorkshopProps.findField(target.getClass(), field);
        if(f == null) return;
        Object raw = WorkshopProps.get(f, target);
        Table row = new Table();
        row.left();
        row.add(new Label(label)).left().growX();
        TextField tf = new TextField(WorkshopProps.serialize(raw));
        tf.setMaxLength(20);
        tf.changed(() -> {
            try{
                float nv = Float.parseFloat(tf.getText().trim());
                if(f.getType() == int.class) WorkshopProps.set(f, target, Math.round(nv));
                else WorkshopProps.set(f, target, nv);
                refreshVisualPreview();
            }catch(Throwable ignored){
            }
        });
        row.add(tf).width(110f).right();
        t.add(row).growX().padTop(3f).padBottom(3f).row();
    }

    private void addDraftIntRow(Table t, Object target, String field, String label){
        Field f = WorkshopProps.findField(target.getClass(), field);
        if(f == null) return;
        Object raw = WorkshopProps.get(f, target);
        Table row = new Table();
        row.left();
        row.add(new Label(label)).left().growX();
        TextField tf = new TextField(String.valueOf(raw == null ? 1 : raw));
        tf.setMaxLength(6);
        tf.changed(() -> {
            try{
                int n = Integer.parseInt(tf.getText().trim());
                n = Mathf.clamp(n, 1, 256);
                WorkshopProps.set(f, target, n);
                refreshVisualPreview();
            }catch(Throwable ignored){
            }
        });
        row.add(tf).width(80f).right();
        t.add(row).growX().padTop(3f).padBottom(3f).row();
    }

    private void addDraftBool(Table t, Object target, String field, String label){
        Field f = WorkshopProps.findField(target.getClass(), field);
        if(f == null) return;
        Object raw = WorkshopProps.get(f, target);
        Table row = new Table();
        row.left();
        row.add(new Label(label)).left().growX();
        CheckBox cb = new CheckBox("");
        cb.setChecked(Boolean.TRUE.equals(raw));
        cb.changed(() -> {
            WorkshopProps.set(f, target, cb.isChecked());
            refreshVisualPreview();
        });
        row.add(cb).right();
        t.add(row).growX().padTop(3f).padBottom(3f).row();
    }

    /** Applies the current draft to the live content so the simulation refreshes without rebuilding the UI. */
    private void refreshVisualPreview(){
        if(selected == null || visualDraft == null) return;
        try{
            WorkshopVisual.applyTo(selected, visualDraft);
        }catch(Throwable ignored){
        }
    }

    /* ------------------------------------------------------------------ */
    /* Create dialogs                                                     */
    /* ------------------------------------------------------------------ */

    private void createBlankBlock(){
        String dn = "新" + categoryName(category) + " " + (WorkshopContent.defs.size + 1);
        Content created = WorkshopContent.createNewBlank(WorkshopContent.KIND_BLOCK, category, dn);
        finishCreated(created, dn);
    }

    private void createBlankUnit(){
        String dn = "新单位 " + (WorkshopContent.defs.size + 1);
        Content created = WorkshopContent.createNewBlank(WorkshopContent.KIND_UNIT, "", dn);
        finishCreated(created, dn);
    }

    private void createBlankOther(){
        if("mechanics".equals(otherKind)) return;
        String dn = "新" + WorkshopContent.kindName(otherKind) + " " + (WorkshopContent.defs.size + 1);
        Content created = WorkshopContent.createNewBlank(otherKind, "", dn);
        finishCreated(created, dn);
    }

    private void openOriginalBlockBrowser(){
        openTemplateBrowser(WorkshopContent.KIND_BLOCK, category, "原版内容 · " + categoryName(category),
            WorkshopContent.originalBlocksFor(category), "新" + categoryName(category));
    }

    private void openOriginalUnitBrowser(){
        openTemplateBrowser(WorkshopContent.KIND_UNIT, "", "原版内容 · 单位",
            WorkshopContent.originalUnits(), "新单位");
    }

    private void openOriginalOtherBrowser(){
        if("mechanics".equals(otherKind)) return;
        openTemplateBrowser(otherKind, "", "原版内容 · " + WorkshopContent.kindName(otherKind),
            WorkshopContent.originalOtherList(otherKind), "新" + WorkshopContent.kindName(otherKind));
    }

    private Button tileButton(@Nullable Drawable icon, String label, Runnable action){
        Button b = new Button(Styles.flatTogglet);
        b.margin(4f);
        Table content = new Table();
        content.top();
        if(icon != null){
            content.image(icon).size(34f).padBottom(3f).row();
        }
        Label l = new Label(label);
        l.setColor(Color.white);
        l.setAlignment(Align.center);
        try{
            l.setEllipsis(true);
        }catch(Throwable ignored){
        }
        content.add(l).width(96f).row();
        b.add(content).grow();
        b.clicked(action);
        return b;
    }

    private void openTemplateBrowser(String kind, String category, String title, Seq<? extends Content> templates, String defaultPrefix){
        if(templates.isEmpty()){
            ui.showInfoFade("没有可用内容");
            return;
        }
        BaseDialog d = new BaseDialog(title);
        pickerDepth++;
        d.hidden(() -> {
            pickerDepth = Math.max(0, pickerDepth - 1);
            if(pendingRebuild){
                pendingRebuild = false;
                rebuild();
            }
        });
        TextField search = new TextField();
        search.setMessageText("搜索名称…");
        d.cont.add(search).growX().pad(6f).row();
        Table grid = new Table();
        grid.top().left();
        ScrollPane pane = new ScrollPane(grid);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        float paneW = Math.min(uiWidth() - 70f, 760f);
        float paneH = Math.min(uiHeight() - 210f, 520f);
        d.cont.add(pane).width(paneW).height(paneH).pad(6f).row();
        Runnable fill = () -> {
            grid.clear();
            String q = search.getText() == null ? "" : search.getText().trim().toLowerCase(Locale.ROOT);
            int cols = paneW >= 520f ? 4 : paneW >= 360f ? 3 : 2;
            int col = 0;
            float cellW = (paneW - 30f) / cols;
            int shown = 0;
            for(Content c : templates){
                String label = WorkshopContent.locName(c);
                if(!q.isEmpty() && !label.toLowerCase(Locale.ROOT).contains(q) && !WorkshopContent.nameOf(c).toLowerCase(Locale.ROOT).contains(q)) continue;
                Drawable icon = null;
                if(c instanceof UnlockableContent u && u.uiIcon != null){
                    try{
                        icon = new TextureRegionDrawable(u.uiIcon);
                    }catch(Throwable ignored){
                    }
                }
                final Content template = c;
                Button tile = tileButton(icon, label, () -> {
                    String dn = defaultPrefix + " " + (WorkshopContent.defs.size + 1);
                    Content created = WorkshopContent.createNew(kind, WorkshopContent.nameOf(template), dn);
                    if(MODE_BLOCK.equals(mode) && BuildCategories.isCustom(this.category)){
                        WorkshopContent.setBlockCategory(created, this.category);
                    }
                    d.hide();
                    finishCreated(created, dn);
                });
                grid.add(tile).width(cellW).height(88f).pad(3f);
                if(++col >= cols){
                    col = 0;
                    grid.row();
                }
                if(++shown > 1000) break;
            }
            if(shown == 0) grid.add(hint("没有匹配项")).left().colspan(cols).pad(8f).row();
        };
        search.changed(fill);
        fill.run();
        d.buttons.button("@back", Icon.left, d::hide).size(220f, 54f);
        d.closeOnBack();
        d.show();
    }

    private void finishCreated(Content created, String displayName){
        if(created == null){
            ui.showErrorMessage(WorkshopContent.lastError == null ? "创建失败" : WorkshopContent.lastError);
            return;
        }
        selected = created;
        selectedName = WorkshopContent.nameOf(created);
        editorTab = "basic";
        visualDraft = null;
        visualDraftFor = null;
        page = PAGE_EDITOR;
        rebuild();
        if(WorkshopContent.lastError != null && !WorkshopContent.lastError.isEmpty()){
            ui.showErrorMessage(WorkshopContent.lastError);
        }else{
            ui.showInfoFade("已创建：" + displayName);
        }
    }

    /* ------------------------------------------------------------------ */
    /* Game mechanics                                                     */
    /* ------------------------------------------------------------------ */

    private void buildMechanics(Table t){
        Rules rules = WorkshopContent.currentRules();
        if(rules == null || !state.isGame()){
            t.add(hint("请先进入一个对局，再回到这里调整当前对局规则。")).left().pad(12f).growX().wrap().row();
            return;
        }
        t.add(hint("以下修改会立即作用于当前对局；重新进入对局后恢复该对局的原始规则。")).left().growX().wrap().padBottom(6f).row();
        sectionTitle(t, "常用开关");
        String[][] bools = {
            {"infiniteResources", "无限资源"},
            {"waves", "启用波次"},
            {"waveTimer", "波次计时"},
            {"waveSending", "波次发送"},
            {"attackMode", "进攻模式"},
            {"fog", "战争迷雾"},
            {"lighting", "光照"},
            {"schematicsAllowed", "允许蓝图"},
            {"coreIncinerates", "核心焚烧物品"},
            {"reactorExplosions", "反应堆爆炸"},
            {"disableUnitCap", "禁用单位上限"},
            {"placeRangeCheck", "检查放置范围"},
            {"unitPayloadsExplode", "载荷爆炸"},
            {"allowEnvironmentDeconstruct", "允许拆除环境"}
        };
        for(String[] pair : bools){
            Field f = WorkshopProps.findField(Rules.class, pair[0]);
            if(f == null) continue;
            Object v = WorkshopProps.get(f, rules);
            if(!(v instanceof Boolean)) continue;
            Table row = new Table();
            row.left();
            row.add(new Label(pair[1] + "  (" + pair[0] + ")")).left().growX();
            CheckBox cb = new CheckBox("");
            cb.setChecked((Boolean)v);
            cb.changed(() -> WorkshopProps.set(f, rules, cb.isChecked()));
            row.add(cb).right();
            t.add(row).growX().padTop(3f).padBottom(3f).row();
        }
        sectionTitle(t, "数值调节");
        String[][] nums = {
            {"unitCap", "单位上限", "0", "1000", "1", "0"},
            {"waveSpacing", "波次间隔", "30", "1200", "5", "0"},
            {"unitDamageMultiplier", "单位伤害倍率", "0", "10", "0.05", "2"},
            {"unitHealthMultiplier", "单位生命倍率", "0", "10", "0.05", "2"},
            {"unitBuildSpeedMultiplier", "单位建造速度", "0", "10", "0.05", "2"},
            {"unitCostMultiplier", "单位成本倍率", "0", "10", "0.05", "2"},
            {"blockHealthMultiplier", "建筑生命倍率", "0", "10", "0.05", "2"},
            {"blockDamageMultiplier", "建筑伤害倍率", "0", "10", "0.05", "2"},
            {"buildSpeedMultiplier", "建造速度倍率", "0", "20", "0.05", "2"},
            {"buildCostMultiplier", "建造花费倍率", "0", "10", "0.05", "2"},
            {"deconstructRefundMultiplier", "拆除返还倍率", "0", "2", "0.01", "2"},
            {"enemyCoreBuildRadius", "敌方核心建造半径", "0", "2000", "10", "0"},
            {"dropZoneRadius", "掉落区半径", "0", "500", "5", "0"}
        };
        for(String[] n : nums){
            Field f = WorkshopProps.findField(Rules.class, n[0]);
            if(f == null) continue;
            Object v = WorkshopProps.get(f, rules);
            if(!(v instanceof Number num)) continue;
            float min = parseFloat(n[2], 0f), max = parseFloat(n[3], 100f), step = parseFloat(n[4], 1f);
            int decimals = parseInt(n[5], 0);
            addRulesSlider(t, rules, f, n[1], num.floatValue(), min, max, step, decimals, Number.class.isAssignableFrom(Integer.class) && f.getType() == int.class);
        }
    }

    private void addRulesSlider(Table t, Rules rules, Field f, String label, float initial, float min, float max, float step, int decimals, boolean integer){
        Table row = new Table();
        row.left();
        row.add(new Label(label + "  (" + f.getName() + ")")).left().growX();
        TextField tf = new TextField(decimals <= 0 ? String.valueOf(Math.round(initial)) : fmt(initial, decimals));
        tf.setMaxLength(20);
        tf.changed(() -> {
            try{
                float nv = Float.parseFloat(tf.getText().trim());
                if(f.getType() == int.class) WorkshopProps.set(f, rules, Math.round(nv));
                else WorkshopProps.set(f, rules, nv);
            }catch(Throwable ignored){
            }
        });
        row.add(tf).width(110f).right();
        t.add(row).growX().padTop(3f).padBottom(3f).row();
    }

    private static float parseFloat(String s, float def){
        try{
            return Float.parseFloat(s);
        }catch(Throwable t){
            return def;
        }
    }

    private static int parseInt(String s, int def){
        try{
            return Integer.parseInt(s);
        }catch(Throwable t){
            return def;
        }
    }

    /** Small animated turret preview used by the visual editor. */
    private static class TurretPreview extends Table{
        private final Image baseImg = new Image();
        private final Image barrelImg = new Image();
        private final TextureRegion[] frames;
        private final TextureRegionDrawable[] drawables;
        private final @Nullable WorkshopContent.Visual visual;
        private final int state;
        private float time;

        TurretPreview(WorkshopVisual.PreviewData pd, @Nullable WorkshopContent.Visual visual, int state, String stateName){
            this.visual = visual;
            this.state = state;
            TextureRegion[] fs = pd == null || pd.frames == null || pd.frames.length == 0
                ? new TextureRegion[]{Core.atlas.find("error")} : pd.frames;
            this.frames = fs;
            this.drawables = new TextureRegionDrawable[fs.length];
            for(int i = 0; i < fs.length; i++){
                drawables[i] = new TextureRegionDrawable(fs[i] == null ? Core.atlas.find("error") : fs[i]);
            }
            background(Styles.grayPanel);
            margin(4f);
            baseImg.setScaling(Scaling.fit);
            barrelImg.setScaling(Scaling.fit);
            TextureRegion base = pd != null && pd.base != null ? pd.base : Core.atlas.find("error");
            baseImg.setDrawable(new TextureRegionDrawable(base));
            Stack stack = new Stack(baseImg, barrelImg);
            add(stack).size(160f).row();
            Label l = new Label(stateName == null ? "" : stateName);
            l.setColor(Pal.accent);
            add(l).padTop(2f).row();
            update();
        }

        @Override
        public void layout(){
            super.layout();
            baseImg.setOrigin(Align.center);
            barrelImg.setOrigin(Align.center);
        }

        @Override
        public void act(float delta){
            super.act(delta);
            time += delta;
            update();
        }

        private void update(){
            float warmup;
            float speedFactor;
            switch(state){
                case 1:
                    warmup = (time % 2f) / 2f;
                    speedFactor = 1f;
                    break;
                case 2:
                    warmup = 1f;
                    speedFactor = 1.5f;
                    break;
                case 3:
                    warmup = Mathf.clamp(0.35f + 0.25f * Mathf.sin(time * 9f), 0f, 1f);
                    speedFactor = 0.45f;
                    break;
                case 4:
                    warmup = 1f - (time % 2f) / 2f;
                    speedFactor = 0.35f;
                    break;
                default:
                    warmup = 0f;
                    speedFactor = 0.6f;
                    break;
            }
            int n = frames.length;
            int idx = 0;
            if(n > 1){
                float animSpeed = visual == null || visual.animSpeed <= 0f ? 4f : visual.animSpeed;
                if(visual != null && visual.fireSync){
                    if(state == 2 || state == 3){
                        idx = ((int)(time * animSpeed * (state == 2 ? 1f : 0.35f))) % n;
                    }else{
                        idx = Mathf.clamp(Math.round(warmup * (n - 1)), 0, n - 1);
                    }
                }else{
                    idx = ((int)(time * animSpeed * speedFactor)) % n;
                }
            }
            if(visual != null && !visual.loop && state != 2) idx = Math.min(idx, n - 1);
            barrelImg.setDrawable(drawables[Mathf.clamp(idx, 0, n - 1)]);
            float rot = (state == 2 || state == 3) ? Mathf.sin(time * 2.5f) * 18f : Mathf.sin(time * 0.8f) * 8f;
            barrelImg.setRotation(rot);
        }
    }

    /* ------------------------------------------------------------------ */
    /* Debug entry points                                                 */
    /* ------------------------------------------------------------------ */

    public static void open(String mode){
        new ContentWorkshopDialog(mode).show();
    }

    /** Development-only entry used by -Ddshplanet.dev=visual:<block-id>. */
    public static void openVisualDev(String id){
        Content c = WorkshopContent.findContent(WorkshopContent.KIND_BLOCK, id);
        if(!(c instanceof Turret)) return;
        ContentWorkshopDialog d = new ContentWorkshopDialog(MODE_BLOCK);
        d.selected = c;
        d.selectedName = id;
        d.page = PAGE_EDITOR;
        d.editorTab = "visual";
        d.rebuild();
        d.show();
    }
}
