package dsh.planetforge;

import arc.*;
import arc.audio.Sound;
import arc.files.Fi;
import arc.func.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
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
import mindustry.content.*;
import mindustry.ctype.*;
import mindustry.entities.Effect;
import mindustry.entities.bullet.BulletType;
import mindustry.entities.part.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.BaseDialog;
import mindustry.world.*;
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.draw.*;

import static mindustry.Vars.*;
import java.lang.reflect.Field;
import java.util.Locale;

/**
 * New turret texture / emission-point hierarchy editor.
 *
 * This is intentionally self-contained: the old visual texture/animation editor
 * is retired and this editor owns its own draft data, preview renderer, joystick,
 * hierarchy drag/drop and keyframe speed-curve widget.
 */
public class TurretVisualEditor extends Table{
    private interface FltSet{
        void set(float value);
    }

    private static final float LONG_PRESS_SECONDS = 1f;
    private static final float ROW_HEIGHT = 42f;
    private static final float TREE_INDENT = 20f;
    private static final float GHOST_HEIGHT = 50f;
    /** Preview-only zoom amplification so small recoil values remain readable. */
    private static final float PREVIEW_RECOIL_GAIN = 2.6f;
    /** RegionPart / PartMove offsets are world units; 1 world unit = 4 sprite pixels. */
    private static final float PART_WORLD_TO_PIXEL = 4f;
    private static final Color GHOST_BG = Color.valueOf("171c24");
    private static final Color GHOST_SLOT = Color.valueOf("0d1117");
    private static final Color ROW_LINE = Color.valueOf("3b4a5d");
    private Drawable rowNormalBg, rowAltBg, rowSelectedBg;

    private final Content owner;
    private final Turret turret;
    private final @Nullable Content template;
    private final TurretVisualData data;
    private final Runnable onConfirm;
    private final Runnable onCancel;

    private int selectedId = -1;
    private int selectedKey = -1;
    private float simTime;
    /** Turret rotation in game coordinates: 0=east, 90=north. */
    private float aimAngle = 90f;
    private float shotTimer;
    private boolean joyActive;

    private final Preview preview = new Preview();
    private final Joystick joystick = new Joystick();
    private final Table hierarchy = new Table();
    private final Table details = new Table();
    private final Table animation = new Table();
    private final Seq<RowRef> rowRefs = new Seq<>();
    private Label dragHint;
    private Label effectHint;
    private float lastDropStageX, lastDropStageY;
    private DragGhost dragGhost;
    private DropIndicator dropIndicator;
    private String dragDropHint = "拖动图层 · 松手放置";
    private float dragGrabX, dragGrabY;
    private int dragGeneration;
    private ScrollPane lockedScrollPane;
    private boolean lockedScrollX, lockedScrollY;
    private Object scrollLockOwner;
    private float rightColumnWidth = 300f;
    private ScrollPane hierarchyPinPane;
    private boolean hierarchyPinX, hierarchyPinY;
    private float hierarchyPinScrollY;
    private boolean hierarchyPinActive;

    /** Current drop preview slot. dropBefore == -1 means as the last child/root. */
    private boolean dropActive;
    private int dropMovingId = -1;
    private int dropParent = -1;
    private int dropBefore = -1;

    private static class RowRef{
        int nodeId;
        NodeRow row;
    }

    public TurretVisualEditor(Content owner, TurretVisualData data, Runnable onConfirm, Runnable onCancel){
        this.owner = owner;
        this.turret = owner instanceof Turret t ? t : null;
        this.template = WorkshopContent.templateOf(owner);
        this.data = data == null ? new TurretVisualData() : data;
        this.onConfirm = onConfirm;
        this.onCancel = onCancel;
        if(this.data.nodes == null) this.data.nodes = new TurretVisualData.Node[0];
        rowNormalBg = solidDrawable(Color.valueOf("1a212b"));
        rowAltBg = solidDrawable(Color.valueOf("202a37"));
        rowSelectedBg = solidDrawable(Color.valueOf("50371a"));
        background(Styles.black6);
        margin(8f);
        top().left();
        buildLayout();
        if(!this.data.originalImported && this.data.nodes.length == 0){
            ensureOriginalTextures(false);
        }
        ensureLiquidLayer();
        if(selectedId < 0 && this.data.nodes.length > 0){
            selectedId = this.data.nodes[0].id;
        }
        refreshAll();
    }

    /** Backfill a liquid display layer for old imported turret visuals. */
    private void ensureLiquidLayer(){
        if(turret == null || data.nodes == null) return;
        for(TurretVisualData.Node n : data.nodes){
            if(n != null && n.liquid) return;
        }
        Turret templateTurret = template instanceof Turret t ? t : null;
        if(templateTurret == null || !(templateTurret.drawer instanceof DrawTurret dt)
            || !validRegion(dt.liquid)) return;
        String file = WorkshopVisual.importAtlasRegion(dt.liquid,
            WorkshopContent.nameOf(owner) + "-orig-liquid-" + System.nanoTime());
        if(file == null) return;
        TurretVisualData.Node node = data.addNode(false, -1, "液体显示贴图");
        node.texture = file;
        node.followAim = true;
        node.liquid = true;
        node.liquidName = dt.liquidDraw == null ? "" : dt.liquidDraw.name;
        //Place the backfilled liquid layer before the template top layer.
        int nodeIndex = data.indexOf(node.id);
        for(int i = 0; i < nodeIndex; i++){
            TurretVisualData.Node other = data.nodes[i];
            if(other != null && other.name != null
                && (other.name.contains("顶层") || other.name.toLowerCase().contains("top"))){
                TurretVisualData.Node moved = data.nodes[nodeIndex];
                System.arraycopy(data.nodes, i, data.nodes, i + 1, nodeIndex - i);
                data.nodes[i] = moved;
                break;
            }
        }
    }

    private static Drawable solidDrawable(Color color){
        return new TextureRegionDrawable(new TextureRegion(Core.atlas.white())).tint(color);
    }

    private void buildLayout(){
        float width = uiWidth(), height = uiHeight();
        float avail = Math.min(width - 40f, 1200f);
        boolean narrow = width < 760f;
        boolean shortScreen = height < 600f;
        float previewHeight = shortScreen ? 188f : 246f;

        Table left = new Table();
        left.top().left();
        left.add(joystick).size(shortScreen ? 102f : 118f).padTop(shortScreen ? 2f : 6f).padBottom(4f).row();
        Label joyHint = new Label("摇杆：按住拖动转向并开火");
        joyHint.setColor(Color.lightGray);
        joyHint.setWrap(true);
        left.add(joyHint).width(102f).left().row();

        Table previewWrap = new Table();
        previewWrap.background(Styles.black);
        previewWrap.add(preview).grow();

        Table hierarchyBox = new Table();
        hierarchyBox.top().left();
        hierarchyBox.add(new Label("贴图编辑区")).color(Pal.accent).left().row();
        //Two compact action rows keep every button usable on narrow phones;
        //a single four-button row overflowed on portrait / small screens.
        Table addRow1 = new Table();
        addRow1.left();
        addRow1.button("新建贴图", Icon.add, () -> {
            TurretVisualData.Node n = data.addNode(false, -1, "贴图 " + (data.nextId - 1));
            selectedId = n.id;
            selectedKey = -1;
            refreshAll();
        }).height(36f).padRight(5f);
        addRow1.button("新建弹药发射点", Icon.add, () -> {
            TurretVisualData.Node n = data.addNode(true, -1, "发射点 " + (data.nextId - 1));
            selectedId = n.id;
            selectedKey = -1;
            refreshAll();
        }).height(36f);
        hierarchyBox.add(addRow1).left().row();
        Table addRow2 = new Table();
        addRow2.left();
        addRow2.button("导入原版炮塔贴图", Icon.download, () -> {
            ensureOriginalTextures(true);
            refreshAll();
        }).height(36f).padRight(5f);
        addRow2.button("天谴风格试作", Icon.play, () -> ui.showConfirm("生成天谴风格草稿",
            "使用原创程序贴图与分层生成一套可编辑的“天谴风格”草稿，替换当前贴图编辑区内容。\n"
                + "不会读取或复制原版天谴贴图。点击「取消」可放弃这次替换。",
            () -> {
                if(TurretVisualPreset.apply(owner, data)){
                    resetDragState();
                    selectedId = data.nodes.length > 0 ? data.nodes[0].id : -1;
                    selectedKey = -1;
                    refreshAll();
                }else{
                    ui.showInfoFade("天谴风格草稿生成失败，请查看日志");
                }
            })).height(36f);
        addRow2.button("液体显示层", Icon.liquid, () -> {
            TurretVisualData.Node n = data.addNode(false, -1, "液体显示贴图");
            n.liquid = true;
            n.followAim = true;
            selectedId = n.id;
            selectedKey = -1;
            refreshAll();
            openTexturePicker(n);
        }).height(36f).padLeft(5f);
        hierarchyBox.add(addRow2).left().padTop(3f).row();
        dragHint = new Label("");
        dragHint.setColor(Pal.accent);
        hierarchyBox.add(dragHint).left().padTop(2f).row();
        effectHint = new Label("");
        effectHint.setColor(Color.valueOf("ffb347"));
        effectHint.setWrap(true);
        effectHint.visible = false;
        hierarchyBox.add(effectHint).left().growX().row();
        hierarchyBox.add(hierarchy).growX().row();
        hierarchyBox.add(new Label("长按积木空白处 1 秒后拖动：积木上半区=同层，下半区=子项；积木间空隙=与下方积木同层并让出位置；拖到空白=根图层。"))
            .left().growX().wrap().padTop(3f).row();

        Table animBox = new Table();
        animBox.top().left();
        animBox.add(new Label("动画列表 / 运动模式")).color(Pal.accent).left().row();
        animBox.add(animation).growX().row();

        Table leftCol = new Table();
        leftCol.top().left();
        Table leftTop = new Table();
        leftTop.top();
        leftTop.add(left).width(108f).top().padRight(6f);
        leftTop.add(previewWrap).growX().height(previewHeight);
        leftCol.add(leftTop).growX().row();
        leftCol.add(hierarchyBox).growX().padTop(6f).row();

        Table rightCol = new Table();
        rightCol.top().left();
        rightCol.add(details).growX().row();
        rightCol.add(animBox).growX().padTop(8f).row();
        float rcW = narrow
            ? Math.max(200f, Math.min(400f, avail))
            : Math.max(240f, Math.min(400f, avail * 0.36f));
        rightColumnWidth = rcW;

        if(narrow){
            add(leftCol).growX().row();
            add(rightCol).growX().padTop(8f).row();
        }else{
            Table columns = new Table();
            columns.top();
            columns.add(leftCol).growX().top().padRight(8f);
            columns.add(rightCol).width(rcW).top();
            add(columns).growX().row();
        }
    }

    /** Exports the template turret's own atlas regions as editable hierarchy layers. */
    private void ensureOriginalTextures(){ ensureOriginalTextures(false); }

    private void ensureOriginalTextures(boolean force){
        if(data.originalImported && !force) return;
        int imported = 0;
        int barrelId = -1;
        boolean templateHasParts = false;
        int[] origSeq = {0};
        Turret templateTurret = template instanceof Turret t ? t : null;
        if(templateTurret != null && templateTurret.drawer instanceof DrawTurret dt){
            //Import the actual regions DrawTurret renders in the world, not just
            //its generated UI icon.  The UI "preview" icon often has the outline
            //and parts baked in; using it as the body duplicated/missed layers.
            if(validRegion(dt.base)){
                if(addOriginalLayer(dt.base, "原版底座", -1, false, origSeq) >= 0) imported++;
            }
            TextureRegion main = validRegion(templateTurret.region) ? templateTurret.region : null;
            boolean hasParts = dt.parts != null && dt.parts.size > 0;
            templateHasParts = hasParts;
            if(main == null && !hasParts && validRegion(dt.preview)){
                main = dt.preview;
            }
            if(main != null){
                barrelId = addOriginalLayer(main, "原版炮管", -1, true, origSeq);
                if(barrelId >= 0) imported++;
            }
            if(validRegion(dt.liquid)){
                int liquidId = addOriginalLayer(dt.liquid, "液体显示贴图", -1, true, origSeq);
                if(liquidId >= 0){
                    TurretVisualData.Node liquidNode = data.find(liquidId);
                    if(liquidNode != null){
                        liquidNode.liquid = true;
                        liquidNode.liquidName = dt.liquidDraw == null ? "" : dt.liquidDraw.name;
                    }
                    imported++;
                }
            }
            if(validRegion(dt.top)){
                if(addOriginalLayer(dt.top, "原版顶层", -1, true, origSeq) >= 0) imported++;
            }
        }else if(templateTurret != null){
            TextureRegion region = validRegion(templateTurret.region) ? templateTurret.region
                : (validRegion(templateTurret.uiIcon) ? templateTurret.uiIcon : null);
            if(region != null){
                barrelId = addOriginalLayer(region, "原版底座", -1, false, origSeq);
                if(barrelId >= 0) imported++;
            }
        }else if(turret != null){
            TextureRegion region = validRegion(turret.region) ? turret.region
                : (validRegion(turret.uiIcon) ? turret.uiIcon : null);
            if(region != null){
                barrelId = addOriginalLayer(region, "原版贴图", -1, false, origSeq);
                if(barrelId >= 0) imported++;
            }
        }
        if(imported == 0) return;
        //Some turrets (Salvo) have no single body region; their rotating part is
        //composed entirely of RegionParts.  Add an empty transform-group block so
        //those parts are still child blocks of one turret layer and can be moved
        //together.
        if(templateHasParts && barrelId < 0){
            TurretVisualData.Node group = data.addNode(false, -1, "原版炮塔");
            group.followAim = true;
            barrelId = group.id;
            if(selectedId < 0) selectedId = group.id;
        }
        //Template turrets such as Salvo also draw RegionParts (salvo-side-r/l,
        //salvo-barrel, ...).  Export those as editable child layers of the main
        //turret layer; otherwise switching off the template drawer makes all of
        //the turret's child-part textures disappear.
        if(templateTurret != null && templateTurret.drawer instanceof DrawTurret dt && dt.parts != null){
            int[] seq = {0};
            //Draw under-parts first so they sit behind the over-parts, matching
            //RegionPart.under in the vanilla renderer.  Count procedural halo /
            //shape parts: they have no texture region and cannot be represented
            //as PNG layers yet, so surface that limitation in the hierarchy.
            Seq<DrawPart> underParts = new Seq<>(), overParts = new Seq<>();
            int omitted = 0;
            for(DrawPart part : dt.parts){
                if(part == null) continue;
                if(!(part instanceof RegionPart)){
                    omitted++;
                    continue;
                }
                if(part.under) underParts.add(part);
                else overParts.add(part);
            }
            for(DrawPart part : underParts) importTemplatePart(part, barrelId, seq);
            for(DrawPart part : overParts) importTemplatePart(part, barrelId, seq);
            data.omittedEffectParts = omitted;
            if(barrelId >= 0 && hasChildren(barrelId)){
                TurretVisualData.Node root = data.find(barrelId);
                if(root != null) root.expanded = true;
            }
        }
        data.originalImported = true;
        data.replaceTemplate = true;
    }

    private static boolean validRegion(TextureRegion region){
        if(region == null || region.texture == null) return false;
        try{
            return region.found();
        }catch(Throwable ignored){
            return true;
        }
    }

    private int addOriginalLayer(TextureRegion region, String label, int parent, boolean followAim, int[] seq){
        String file = WorkshopVisual.importAtlasRegion(region,
            WorkshopContent.nameOf(owner) + "-orig-" + (++seq[0]));
        if(file == null) return -1;
        TurretVisualData.Node n = data.addNode(false, parent, label);
        n.texture = file;
        n.followAim = followAim;
        if(selectedId < 0) selectedId = n.id;
        return n.id;
    }

    private void importTemplatePart(DrawPart part, int barrelId, int[] seq){
        if(!(part instanceof RegionPart rp)) return;
        //Carry over simple RegionPart motion as editable keyframes.  Cyclone's
        //three barrels are "progress = recoil, moveY = -2"; without this the
        //imported parts stayed rigid and the simulation appeared to have no
        //recoil even though the turret fired.
        var warmupP = mindustry.entities.part.DrawPart.PartProgress.warmup;
        var recoilP = mindustry.entities.part.DrawPart.PartProgress.recoil;
        float warmDX = 0f, warmDY = 0f, warmRot = 0f;
        float recDX = 0f, recDY = 0f, recRot = 0f;
        if(rp.progress == recoilP){
            recDX += rp.moveX;
            recDY += rp.moveY;
            recRot += rp.moveRot;
        }else if(rp.progress == warmupP
            || Math.abs(rp.moveX) + Math.abs(rp.moveY) + Math.abs(rp.moveRot) > 0.0001f){
            //Delayed / wrapped warmup progress (e.g. Smite's spines use
            //warmup.delay(fi/5)) is not identity-equal to PartProgress.warmup;
            //fall back to treating non-recoil move fields as a warmup move.
            warmDX += rp.moveX;
            warmDY += rp.moveY;
            warmRot += rp.moveRot;
        }
        if(rp.moves != null){
            for(var pm : rp.moves){
                if(pm.progress == warmupP){
                    warmDX += pm.x;
                    warmDY += pm.y;
                    warmRot += pm.rot;
                }else{
                    //Most PartMove entries are recoil or recoil.delay(...).  A
                    //delayed progress wrapper is not identity-equal to the static
                    //recoil instance, so treat all non-warmup moves as recoil.
                    recDX += pm.x;
                    recDY += pm.y;
                    recRot += pm.rot;
                }
            }
        }
        if(rp.drawRegion && rp.regions != null){
            for(int i = 0; i < rp.regions.length; i++){
                TextureRegion region = rp.regions[i];
                if(region == null || region.texture == null) continue;
                int index = ++seq[0];
                String baseName = rp.name != null && !rp.name.isEmpty() ? rp.name : rp.suffix;
                baseName = baseName == null ? "部件" : baseName.replaceFirst("^[-_]+", "");
                if(baseName.isEmpty()) baseName = "部件";
                String label = "原版部件 " + baseName;
                if(rp.regions.length > 1){
                    label += i == 0 ? " 右" : (i == 1 ? " 左" : " " + (i + 1));
                }
                String file = WorkshopVisual.importAtlasRegion(region,
                    WorkshopContent.nameOf(owner) + "-part-" + index);
                if(file == null) continue;
                //Some template parts (e.g. Smite's accent-coloured spine / blade
                //bars) are white or grey source images that RegionPart.draw
                //tints with its `color` field.  Bake that constant tint into the
                //exported copy, never into the atlas source itself.
                if(rp.color != null) tintImportedTexture(file, rp.color);
                float sign = i == 0 ? 1f : -1f;
                float restX = rp.x * sign * PART_WORLD_TO_PIXEL, restY = rp.y * PART_WORLD_TO_PIXEL;
                float restAngle = rp.rotation * sign;
                float wdx = warmDX * sign * PART_WORLD_TO_PIXEL, wdy = warmDY * PART_WORLD_TO_PIXEL;
                float rdx = recDX * sign * PART_WORLD_TO_PIXEL, rdy = recDY * PART_WORLD_TO_PIXEL;
                float wr = warmRot * sign, rr = recRot * sign;
                boolean hasWarm = Math.abs(wdx) + Math.abs(wdy) + Math.abs(wr) > 0.001f;
                boolean hasRec = Math.abs(rdx) + Math.abs(rdy) + Math.abs(rr) > 0.001f;
                int parent = barrelId;
                if(hasWarm && hasRec){
                    //Warmup and recoil need different drivers, so split them
                    //into a warmup group (parent) and a recoil texture (child).
                    TurretVisualData.Node grp = data.addNode(false, barrelId, label + "·伸缩");
                    grp.followAim = true;
                    grp.animMode = TurretVisualData.ANIM_WARMUP;
                    grp.keys = new TurretVisualData.Keyframe[]{
                        keyframe(0f, restX, restY, 0f),
                        keyframe(1f, restX + wdx, restY + wdy, wr)
                    };
                    parent = grp.id;
                }
                TurretVisualData.Node n = data.addNode(false, parent, label);
                n.texture = file;
                n.followAim = true;
                n.bodyAngle = restAngle;
                //RegionPart mirrors the second region (index 1) for the left
                //side by drawing it with a negative X scale.  Raw -l sprites are
                //authored on the right side, so the imported left layer must set
                //flipX too; otherwise left and right parts pile up on one side.
                n.flipX = rp.regions.length > 1 && i > 0;
                n.recoilIndex = Math.max(-1, rp.recoilIndex);
                if(hasWarm && hasRec){
                    n.animMode = TurretVisualData.ANIM_RECOIL;
                    n.keys = new TurretVisualData.Keyframe[]{
                        keyframe(0f, rdx, rdy, rr),
                        keyframe(1f, 0f, 0f, 0f)
                    };
                }else if(hasWarm){
                    n.animMode = TurretVisualData.ANIM_WARMUP;
                    n.keys = new TurretVisualData.Keyframe[]{
                        keyframe(0f, restX, restY, 0f),
                        keyframe(1f, restX + wdx, restY + wdy, wr)
                    };
                }else if(hasRec){
                    n.animMode = TurretVisualData.ANIM_RECOIL;
                    n.keys = new TurretVisualData.Keyframe[]{
                        keyframe(0f, restX + rdx, restY + rdy, rr),
                        keyframe(1f, restX, restY, 0f)
                    };
                }else{
                    n.bodyX = restX;
                    n.bodyY = restY;
                }
            }
        }
        if(rp.children != null){
            for(DrawPart child : rp.children){
                importTemplatePart(child, barrelId, seq);
            }
        }
    }

    private static TurretVisualData.Keyframe keyframe(float time, float x, float y){
        TurretVisualData.Keyframe k = new TurretVisualData.Keyframe();
        k.time = time;
        k.x = x;
        k.y = y;
        return k;
    }

    private static TurretVisualData.Keyframe keyframe(float time, float x, float y, float angle){
        TurretVisualData.Keyframe k = keyframe(time, x, y);
        k.angle = angle;
        return k;
    }

    private void tintImportedTexture(String file, Color tint){
        if(file == null || file.isEmpty() || tint == null) return;
        try{
            Fi target = WorkshopVisual.textureFolder().child(file);
            if(!target.exists()) return;
            Pixmap pix = new Pixmap(target);
            for(int y = 0; y < pix.height; y++){
                for(int x = 0; x < pix.width; x++){
                    int col = pix.get(x, y);
                    int a = col & 0xff;
                    if(a == 0) continue;
                    float r = ((col >>> 24) & 0xff) / 255f * tint.r;
                    float g = ((col >>> 16) & 0xff) / 255f * tint.g;
                    float b = ((col >>> 8) & 0xff) / 255f * tint.b;
                    pix.set(x, y, Color.rgba8888(Mathf.clamp(r), Mathf.clamp(g), Mathf.clamp(b), a / 255f));
                }
            }
            PixmapIO.writePng(target, pix);
            pix.dispose();
        }catch(Throwable t){
            Log.warn("[dsh-planet] workshop: could not bake part tint for @ (@)", file, t.getMessage());
        }
    }

    private float uiWidth(){
        return Core.graphics == null ? 1280f : Core.graphics.getWidth() / Scl.scl(1f);
    }

    private float uiHeight(){
        return Core.graphics == null ? 720f : Core.graphics.getHeight() / Scl.scl(1f);
    }

    private void refreshAll(){
        if(effectHint != null){
            boolean omitted = data.omittedEffectParts > 0;
            effectHint.visible = omitted;
            effectHint.setText(omitted ? ("提示：原版另有 " + data.omittedEffectParts
                + " 个光环/形状程序部件，贴图层无法保存为 PNG，已跳过（不影响其余贴图部件）。") : "");
        }
        refreshHierarchy();
        refreshDetails();
        refreshAnimation();
    }

    private TurretVisualData.Node selectedNode(){
        return selectedId < 0 ? null : data.find(selectedId);
    }

    private void select(int id){
        if(selectedId == id) return;
        selectedId = id;
        selectedKey = -1;
        //Do not rebuild the hierarchy here: selection can happen during a long
        //press, and replacing the pressed row would cancel its drag listener.
        refreshDetails();
        refreshAnimation();
        updateRowBackgrounds();
    }

    private boolean hasChildren(int id){
        for(TurretVisualData.Node n : data.nodes) if(n != null && n.parent == id) return true;
        return false;
    }

    private int firstChildId(int id, int excludeId){
        for(TurretVisualData.Node n : data.nodes){
            if(n != null && n.parent == id && n.id != excludeId) return n.id;
        }
        return -1;
    }

    private void updateRowBackgrounds(){
        for(RowRef ref : rowRefs){
            NodeRow row = ref.row;
            if(row == null) continue;
            row.selected = ref.nodeId == selectedId && !(dropActive && ref.nodeId == dropMovingId);
            row.color.a = 1f;
            row.setBackground(row.selected ? rowSelectedBg : (row.depth % 2 == 0 ? rowNormalBg : rowAltBg));
        }
    }

    private void refreshHierarchy(){
        hierarchy.clearChildren();
        rowRefs.clear();
        hierarchy.top().left();
        if(data.nodes == null || data.nodes.length == 0){
            hierarchy.add(hint("还没有贴图或弹药发射点，请先点击上方新建按钮。")).left().row();
            return;
        }
        int drawn = 0;
        for(TurretVisualData.Node n : data.nodes){
            if(n != null && n.parent < 0){
                drawn += addTreeNode(n, 0);
            }
        }
        if(drawn == 0) hierarchy.add(hint("图层树为空")).left().row();
    }

    private int addTreeNode(TurretVisualData.Node n, int depth){
        if(n == null) return 0;
        int count = 0;
        boolean hasChild = hasChildren(n.id);
        boolean expanded = n.expanded;
        NodeRow row = new NodeRow(n, depth, hasChild);
        row.left();
        row.add().width(4f);
        Table arrowBox = new Table();
        arrowBox.touchable = Touchable.disabled;
        if(hasChild){
            arrowBox.background(new TextureRegionDrawable(new TextureRegion(Core.atlas.white()))
                .tint(Pal.accent.cpy().a(0.20f)));
        }
        Label arrow = new Label(hasChild ? (expanded ? "▼" : "▶") : " ");
        arrow.setAlignment(Align.center);
        arrow.setColor(hasChild ? Color.valueOf("ffe082") : Color.clear);
        try{
            arrow.setFontScale(1.45f);
        }catch(Throwable ignored){
        }
        //Arrow / thumbnail taps and long-press drags are all handled by the
        //row itself.  This keeps the whole card draggable (not just the name
        //label), so a block stays easy to re-drag after it was moved out.
        arrow.touchable = Touchable.disabled;
        arrowBox.add(arrow).center();
        row.add(arrowBox).size(28f).padRight(5f);

        Drawable thumbDrawable = null;
        if(!n.emitter && n.texture != null && !n.texture.isEmpty()){
            WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(n.texture, 1, 1);
            if(loaded != null && loaded.frames.length > 0){
                thumbDrawable = new TextureRegionDrawable(TurretVisualData.orientedRegion(n, loaded.frames[0]));
            }
        }
        Image thumb;
        if(thumbDrawable != null){
            thumb = new Image(thumbDrawable);
        }else{
            thumb = new Image(Tex.whiteui);
            boolean emptyGroup = !n.emitter && (n.texture == null || n.texture.isEmpty());
            thumb.setColor(n.emitter ? Pal.accent : (emptyGroup ? Color.valueOf("3b4d66") : Color.darkGray));
        }
        thumb.touchable = Touchable.disabled;
        row.add(thumb).size(32f).padRight(6f).padLeft(2f);

        boolean emptyGroup = !n.emitter && (n.texture == null || n.texture.isEmpty());
        Label name = new Label(n.emitter ? ("◎ " + (n.name.isEmpty() ? "发射点" : n.name))
            : ((emptyGroup ? "◇ " : "") + (n.name.isEmpty() ? (emptyGroup ? "主体分组" : "贴图") : n.name)));
        //Labels do not consume input, so short taps select and long presses
        //drag from anywhere on the card except the import button.
        name.touchable = Touchable.disabled;
        try{
            name.setFontScale(1.02f);
        }catch(Throwable ignored){
        }
        row.add(name).left().growX().padLeft(2f).minWidth(48f);
        if(n.emitter){
            row.add(new Label("弹药发射点")).color(Pal.accent).padLeft(4f);
        }else{
            row.button("贴图", Icon.list, () -> openTexturePicker(n)).height(32f).padLeft(4f).padRight(4f);
        }
        boolean dragSource = dropActive && n.id == dropMovingId;
        row.selected = selectedId == n.id && !dragSource;
        row.setBackground(dragSource ? null : (row.selected ? rowSelectedBg : (depth % 2 == 0 ? rowNormalBg : rowAltBg)));
        if(dragSource){
            //The real row stays in the list as a dimmed reference slot; the
            //bright floating card (DragGhost) is what follows the pointer.
            row.color.a = 0.32f;
            row.touchable = Touchable.disabled;
        }
        //The whole block - background, arrow and content - starts further right
        //for every child level, so a child's front edge is visibly shorter than
        //its parent's instead of only adding an invisible inner spacer.
        hierarchy.add(row).growX().height(ROW_HEIGHT).padTop(3f).padBottom(3f).padLeft(depth * TREE_INDENT).row();
        RowRef ref = new RowRef();
        ref.nodeId = n.id;
        ref.row = row;
        rowRefs.add(ref);
        count++;

        if(hasChild && expanded){
            for(TurretVisualData.Node child : data.nodes){
                if(child != null && child.parent == n.id){
                    count += addTreeNode(child, depth + 1);
                }
            }
        }
        return count;
    }

    private String dropLabel(){
        return "松手：" + dropPhrase();
    }

    private String dropPhrase(){
        if(dropBefore >= 0) return "与下方积木同层";
        if(dropParent >= 0) return "作为此积木的子项";
        return "放到根图层末尾";
    }

    private void importTexture(TurretVisualData.Node node){
        FileChooser.open("png").title("选择贴图").submit(file -> Core.app.post(() -> {
            String saved = WorkshopVisual.importTexture(file, WorkshopContent.nameOf(owner) + "-tv-" + node.id);
            if(saved != null){
                node.texture = saved;
                refreshAll();
            }else{
                ui.showInfoFade("导入失败：" + (WorkshopContent.lastError == null ? "" : WorkshopContent.lastError));
            }
        }));
    }

    private void selectAtlasTexture(TurretVisualData.Node node, TextureAtlas.AtlasRegion region){
        String saved = WorkshopVisual.importAtlasRegion(region,
            WorkshopContent.nameOf(owner) + "-pick-" + region.name + "-" + node.id);
        if(saved != null){
            node.texture = saved;
            refreshAll();
        }else{
            ui.showInfoFade("贴图导入失败：" + (WorkshopContent.lastError == null ? "" : WorkshopContent.lastError));
        }
    }

    private void openTexturePicker(TurretVisualData.Node node){
        BaseDialog dialog = new BaseDialog("选择游戏贴图");
        TextField search = new TextField();
        search.setMessageText("搜索贴图名称…");
        dialog.cont.add(search).growX().pad(6f).row();

        Seq<TextureAtlas.AtlasRegion> all = WorkshopTextureCatalog.ammoFirst();

        Table list = new Table();
        list.top().left();
        ScrollPane pane = new ScrollPane(list);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        float paneW = Math.min(uiWidth() - 70f, 760f);
        float paneH = Math.min(uiHeight() - 230f, 520f);
        dialog.cont.add(pane).width(paneW).height(paneH).pad(6f).row();

        Runnable fill = () -> {
            list.clear();
            String query = search.getText() == null ? "" : search.getText().trim().toLowerCase(Locale.ROOT);
            int shown = 0;
            for(TextureAtlas.AtlasRegion region : all){
                String name = region.name;
                if(!query.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(query)) continue;
                final TextureAtlas.AtlasRegion picked = region;
                list.button(name, new TextureRegionDrawable(region), () -> {
                    selectAtlasTexture(node, picked);
                    dialog.hide();
                }).growX().height(44f).pad(2f).left().row();
                if(++shown >= 600) break;
            }
            if(shown == 0) list.add(new Label("没有匹配的贴图")).color(Color.lightGray).pad(8f).left().row();
        };
        search.changed(fill);
        fill.run();

        dialog.cont.button("导入本地 PNG…", Icon.file, () -> {
            dialog.hide();
            importTexture(node);
        }).growX().height(42f).padTop(4f).row();
        dialog.buttons.button("@back", Icon.left, dialog::hide).size(220f, 54f);
        dialog.closeOnBack();
        dialog.show();
    }

    private void refreshDetails(){
        details.clearChildren();
        details.top().left();
        TurretVisualData.Node n = selectedNode();
        if(n == null){
            details.add(hint("点击左侧贴图/发射点积木后，在这里编辑主体与贴图。")).left().growX().wrap().row();
            return;
        }
        details.add(new Label(n.emitter ? "弹药发射点" : "贴图积木")).color(Pal.accent).left().row();
        Table nameRow = new Table();
        nameRow.left();
        nameRow.add(new Label("名称")).left().growX();
        TextField nameField = new TextField(n.name == null ? "" : n.name);
        nameField.setMaxLength(40);
        nameField.changed(() -> n.name = nameField.getText());
        nameRow.add(nameField).width(150f).right();
        details.add(nameRow).growX().padBottom(4f).row();
        CheckBox follow = new CheckBox("跟随炮塔朝向（关闭 = 固定底座/静态层）");
        follow.setChecked(n.followAim);
        follow.changed(() -> n.followAim = follow.isChecked());
        details.add(follow).left().padBottom(3f).row();
        if(!n.emitter){
            CheckBox liquidBox = new CheckBox("液体显示层（按液量 / 液体颜色动态绘制）");
            liquidBox.setChecked(n.liquid);
            liquidBox.changed(() -> n.liquid = liquidBox.isChecked());
            details.add(liquidBox).left().padBottom(3f).row();
        }
        if(!n.emitter){
            Table texRow = new Table();
            texRow.left();
            texRow.add(new Label("贴图")).left().width(62f);
            String currentTexture = n.texture == null || n.texture.isEmpty() ? "（未选择）" : n.texture;
            texRow.button(currentTexture, Icon.list, () -> openTexturePicker(n)).growX().height(34f).left();
            details.add(texRow).growX().padBottom(2f).row();
            details.add(hint("点击贴图打开游戏内贴图选择：弹药贴图排在前面，其他贴图排在后面，可输入名称搜索。"))
                .left().growX().wrap().padBottom(3f).row();
            Table flipRow = new Table();
            flipRow.left();
            CheckBox flipX = new CheckBox("X轴翻转");
            flipX.setChecked(n.flipX);
            flipX.changed(() -> n.flipX = flipX.isChecked());
            CheckBox flipY = new CheckBox("Y轴翻转");
            flipY.setChecked(n.flipY);
            flipY.changed(() -> n.flipY = flipY.isChecked());
            flipRow.add(flipX).padRight(10f);
            flipRow.add(flipY);
            details.add(flipRow).left().padBottom(2f).row();
            details.add(hint("X轴翻转 = 左右镜像；Y轴翻转 = 上下镜像。只翻转当前贴图，不影响主体和其他积木。"))
                .left().growX().wrap().padBottom(3f).row();
        }
        if(!n.emitter){
            intRow(details, "后坐槽位", n.recoilIndex, v -> n.recoilIndex = Math.max(-1, Math.min(31, v)));
            details.add(hint("多管后坐槽位：-1 = 整座炮塔共用后坐；0、1、2… = 对应槽位开火时单独后坐。"
                + "使用槽位前需在基本属性中设置「后坐力槽数」，原版多管炮塔导入时会自动填好。"))
                .left().growX().wrap().padBottom(3f).row();
        }

        details.add(new Label("主体（圆环/本体，贴图与子项会跟随）")).color(Pal.accent).left().padTop(2f).row();
        numRow(details, "主体角度", n.bodyAngle, v -> n.bodyAngle = v);
        numRow(details, "主体X", n.bodyX, v -> n.bodyX = v);
        numRow(details, "主体Y", n.bodyY, v -> n.bodyY = v);
        numRow(details, "主体大小", n.bodyScale, v -> n.bodyScale = v);

        if(!n.emitter){
            details.add(new Label("贴图（相对主体；只改贴图时主体不动）")).color(Pal.accent).left().padTop(5f).row();
            numRow(details, "贴图角度", n.texAngle, v -> n.texAngle = v);
            numRow(details, "贴图X", n.texX, v -> n.texX = v);
            numRow(details, "贴图Y", n.texY, v -> n.texY = v);
            numRow(details, "贴图大小", n.texScale, v -> n.texScale = v);
        }else{
            details.add(hint("弹药发射点没有贴图；它的主体位置决定发射点位置，子项会跟随。")).left().growX().wrap().row();
        }
        if(n.keys != null && n.keys.length > 0){
            details.add(hint("这个积木已有关键帧：播放时主体X/Y会按关键帧位置移动。")).left().growX().wrap().padTop(3f).row();
        }
        details.button("删除此积木", Icon.trash, () -> {
            int id = n.id;
            data.removeNode(id);
            selectedId = -1;
            selectedKey = -1;
            refreshAll();
        }).height(36f).left().padTop(5f).row();
    }

    private void numRow(Table t, String label, float value, FltSet setter){
        Table row = new Table();
        row.left();
        row.add(new Label(label)).left().growX();
        TextField tf = new TextField(fmt(value));
        tf.setMaxLength(20);
        tf.changed(() -> {
            try{
                setter.set(Float.parseFloat(tf.getText().trim()));
            }catch(Throwable ignored){
            }
        });
        row.add(tf).width(115f).right();
        t.add(row).growX().padTop(2f).padBottom(2f).row();
    }

    private interface IntSet{
        void set(int value);
    }

    private void intRow(Table t, String label, int value, IntSet setter){
        Table row = new Table();
        row.left();
        row.add(new Label(label)).left().growX();
        TextField tf = new TextField(String.valueOf(value));
        tf.setMaxLength(4);
        tf.changed(() -> {
            try{
                setter.set(Integer.parseInt(tf.getText().trim()));
            }catch(Throwable ignored){
            }
        });
        row.add(tf).width(115f).right();
        t.add(row).growX().padTop(2f).padBottom(2f).row();
    }

    private static String fmt(float v){
        if(Math.abs(v - Math.round(v)) < 0.0001f) return String.valueOf(Math.round(v));
        String s = String.format(java.util.Locale.ROOT, "%.3f", v);
        while(s.endsWith("0")) s = s.substring(0, s.length() - 1);
        if(s.endsWith(".")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private void refreshAnimation(){
        animation.clearChildren();
        animation.top().left();
        TurretVisualData.Node n = selectedNode();
        if(n == null){
            animation.add(hint("选中一个积木后，这里显示它的关键帧与运动模式。")).left().growX().wrap().row();
            return;
        }
        Table head = new Table();
        head.left();
        head.add(new Label("关键帧：" + (n.name.isEmpty() ? ("#" + n.id) : n.name))).left().growX();
        head.button("添加关键帧", Icon.add, () -> addKeyframe(n)).height(36f).padLeft(4f);
        animation.add(head).growX().row();
        String animMode = n.animMode == null ? TurretVisualData.ANIM_LOOP : n.animMode;
        Table driveRow = new Table();
        driveRow.left();
        String[][] modes = {
            {TurretVisualData.ANIM_LOOP, "循环"},
            {TurretVisualData.ANIM_WARMUP, "预热"},
            {TurretVisualData.ANIM_RECOIL, "后坐"}
        };
        for(String[] entry : modes){
            TextButton db = new TextButton(entry[1], Styles.flatTogglet);
            db.setChecked(animMode.equals(entry[0]));
            db.clicked(() -> {
                n.animMode = entry[0];
                refreshAnimation();
            });
            driveRow.add(db).height(32f).padRight(7f);
        }
        animation.add(driveRow).left().growX().padTop(2f).row();
        String modeHint = TurretVisualData.ANIM_WARMUP.equals(animMode)
            ? "预热展开：预热 0→1 时播放完整关键帧，适合刀片、脊刺伸出。"
            : (TurretVisualData.ANIM_RECOIL.equals(animMode)
                ? "开火后坐：开火瞬间后坐=1，回弹到 0 时播完，适合炮管/叶片后坐位移。"
                : "关键帧循环：按记录的时间独立循环播放，适合待机动画。");
        animation.add(hint(modeHint)).left().growX().wrap().padBottom(3f).row();

        if(n.keys == null || n.keys.length == 0){
            animation.add(hint("暂无关键帧。关键帧记录这个积木主体的X/Y位置；选中单条关键帧后可编辑位置，并在下方调整运动速度曲线。")).left().growX().wrap().row();
            return;
        }
        Table keyList = new Table();
        keyList.left();
        for(int i = 0; i < n.keys.length; i++){
            TurretVisualData.Keyframe k = n.keys[i];
            if(k == null) continue;
            final int idx = i;
            TextButton kb = new TextButton("#" + (i + 1) + " " + fmt(k.time) + "s (" + fmt(k.x) + ", " + fmt(k.y) + ")",
                Styles.flatTogglet);
            kb.clicked(() -> {
                selectedKey = idx;
                refreshAnimation();
            });
            kb.setChecked(selectedKey == idx);
            keyList.add(kb).height(34f).growX().padBottom(2f).row();
        }
        animation.add(keyList).growX().row();

        if(selectedKey >= 0 && selectedKey < n.keys.length){
            TurretVisualData.Keyframe k = n.keys[selectedKey];
            if(k == null) return;
            Table keyRow = new Table();
            keyRow.left();
            keyRow.button("删除关键帧", Icon.cancel, () -> {
                TurretVisualData.Keyframe[] next = new TurretVisualData.Keyframe[n.keys.length - 1];
                int w = 0;
                for(int i = 0; i < n.keys.length; i++) if(i != selectedKey) next[w++] = n.keys[i];
                n.keys = next;
                selectedKey = -1;
                refreshAnimation();
            }).height(34f).left();
            keyRow.button("恢复匀速", Icon.undo, () -> {
                k.curveStart = 0f;
                k.curve = 0f;
                k.curveEnd = 0f;
                refreshAnimation();
            }).height(34f).padLeft(4f);
            animation.add(keyRow).left().padBottom(3f).row();
            numRow(animation, "时间（秒）", k.time, v -> k.time = Math.max(0f, v));
            numRow(animation, "关键帧X", k.x, v -> k.x = v);
            numRow(animation, "关键帧Y", k.y, v -> k.y = v);
            numRow(animation, "关键帧角度", k.angle, v -> k.angle = v);
            Label mode = new Label("运动模式（中间横线=匀速；越往上越快，越往下越慢；左→右为关键帧时间）");
            mode.setColor(Color.lightGray);
            mode.setWrap(true);
            animation.add(mode).left().growX().padTop(4f).row();
            CurveEditor curve = new CurveEditor(k);
            animation.add(curve).size(Math.max(170f, Math.min(280f, rightColumnWidth - 24f)), 96f)
                .padTop(3f).left().row();
            animation.add(hint("左、中、右三个点都可上下拖动，分别控制这一段开始、中间、结束时的速度。")).left().growX().wrap().row();
        }
    }

    private void addKeyframe(TurretVisualData.Node n){
        TurretVisualData.Keyframe k = new TurretVisualData.Keyframe();
        float max = 0f;
        TurretVisualData.Keyframe last = null;
        if(n.keys != null){
            for(TurretVisualData.Keyframe old : n.keys){
                if(old == null) continue;
                if(old.time >= max){
                    max = old.time;
                    last = old;
                }
            }
        }
        k.time = n.keys == null || n.keys.length == 0 ? 0f : max + 1f;
        //A keyframe records the current/last pose instead of jumping back to
        //the idle bodyX/Y values.
        k.x = last == null ? n.bodyX : last.x;
        k.y = last == null ? n.bodyY : last.y;
        k.curveStart = 0f;
        k.curve = 0f;
        k.curveEnd = 0f;
        TurretVisualData.Keyframe[] next = new TurretVisualData.Keyframe[n.keys == null ? 1 : n.keys.length + 1];
        if(n.keys != null) System.arraycopy(n.keys, 0, next, 0, n.keys.length);
        next[next.length - 1] = k;
        n.keys = next;
        selectedKey = next.length - 1;
        refreshAnimation();
    }

    /* ------------------------------------------------------------------ */
    /* Long-press hierarchy drag & drop                                   */
    /* ------------------------------------------------------------------ */

    private void computeDropTarget(float stageY){
        int parent = -1, before = -1;
        boolean inside = false;
        Vec2 p = new Vec2();
        TurretVisualData.Node moving = data.find(dropMovingId);
        for(int i = 0; i < rowRefs.size; i++){
            RowRef r = rowRefs.get(i);
            if(r.row == null || r.row.getScene() == null) continue;
            r.row.localToStageCoordinates(p.set(0f, 0f));
            float bottom = p.y, top = p.y + r.row.getHeight();
            if(stageY >= bottom && stageY <= top){
                inside = true;
                float mid = (bottom + top) * 0.5f;
                TurretVisualData.Node target = data.find(r.nodeId);
                if(target == null) break;
                if(target.id == dropMovingId){
                    //Hovering the dragged row itself: keep its current slot.
                    parent = target.parent;
                    before = target.id;
                }else if(stageY >= mid){
                    //Upper half: same parent as the target, immediately before it.
                    parent = target.parent;
                    before = target.id;
                }else{
                    //Lower half: become the first child of the target.
                    parent = target.id;
                    before = firstChildId(target.id, dropMovingId);
                }
                break;
            }
        }
        if(!inside){
            //Gap between two visible blocks: reserve a cell for the lower block.
            for(int i = 0; i + 1 < rowRefs.size; i++){
                RowRef upper = rowRefs.get(i), lower = rowRefs.get(i + 1);
                if(upper.row == null || lower.row == null || upper.row.getScene() == null || lower.row.getScene() == null) continue;
                upper.row.localToStageCoordinates(p.set(0f, 0f));
                float upperBottom = p.y;
                lower.row.localToStageCoordinates(p.set(0f, 0f));
                float lowerTop = p.y + lower.row.getHeight();
                if(stageY < upperBottom && stageY > lowerTop){
                    TurretVisualData.Node lowerNode = data.find(lower.nodeId);
                    if(lowerNode != null){
                        parent = lowerNode.parent;
                        before = lowerNode.id;
                        inside = true;
                    }
                    break;
                }
            }
        }
        if(!inside && rowRefs.size > 0){
            //The reserved placeholder above the first block also belongs to the
            //tree, but it is not a RowRef.  Releasing inside that top gap must
            //insert before the first root, not fall through to "outside -> root
            //bottom".  The same check keeps an end-of-tree placeholder stable.
            hierarchy.localToStageCoordinates(p.set(0f, 0f));
            float treeBottom = p.y, treeTop = p.y + hierarchy.getHeight();
            if(stageY >= treeBottom && stageY <= treeTop){
                RowRef first = rowRefs.get(0), last = rowRefs.get(rowRefs.size - 1);
                first.row.localToStageCoordinates(p.set(0f, 0f));
                float firstTop = p.y + first.row.getHeight();
                last.row.localToStageCoordinates(p.set(0f, 0f));
                float lastBottom = p.y;
                if(stageY > firstTop){
                    TurretVisualData.Node f = data.find(first.nodeId);
                    parent = f == null ? -1 : f.parent;
                    before = f == null ? -1 : f.id;
                    inside = true;
                }else if(stageY < lastBottom){
                    parent = -1;
                    before = -1;
                    inside = true;
                }
            }
        }
        if(!inside){
            //Dropping anywhere outside the blocks becomes a root layer at the end.
            parent = -1;
            before = -1;
        }
        //Never create a cycle; a drop on one's own descendant falls back to the
        //dragged row's current position instead.
        if(parent >= 0 && (parent == dropMovingId || data.isDescendant(dropMovingId, parent))){
            parent = moving == null ? -1 : moving.parent;
            before = moving == null ? -1 : moving.id;
        }
        if(parent != dropParent || before != dropBefore){
            dropParent = parent;
            dropBefore = before;
        }
    }

    private void updateDrag(float stageX, float stageY){
        if(dropMovingId < 0 || getScene() == null) return;
        lastDropStageX = stageX;
        lastDropStageY = stageY;
        if(dragGhost == null && dropMovingId >= 0){
            beginGhost(dropMovingId, stageX, stageY);
        }
        dropActive = true;
        computeDropTarget(stageY);
        if(dragGhost != null) moveGhost(stageX, stageY);
        dragDropHint = dropLabel();
        dragHint.setText("拖动中：" + dropPhrase());
        updateDropIndicator();
    }

    private void finishDrop(float stageY){
        if(dropMovingId < 0){
            resetDragState();
            return;
        }
        computeDropTarget(stageY);
        int movingId = dropMovingId;
        int parent = dropParent, before = dropBefore;
        boolean wasActive = dropActive;
        resetDragState();
        if(wasActive && movingId >= 0) data.move(movingId, parent, before);
        if(parent >= 0){
            TurretVisualData.Node p = data.find(parent);
            if(p != null) p.expanded = true;
        }
        selectedId = movingId;
        selectedKey = -1;
        refreshAll();
    }

    /** Atomically clears every piece of drag state and invalidates pending drag posts. */
    private void resetDragState(){
        removeGhost();
        removeDropIndicator();
        endHierarchyPress();
        dropActive = false;
        dropMovingId = -1;
        dropParent = -1;
        dropBefore = -1;
        if(dragHint != null) dragHint.setText("");
        dragDropHint = "拖动图层 · 松手放置";
        dragGeneration++;
    }

    /* ------------------------------------------------------------------ */
    /* Floating drag card that follows the pointer                        */
    /* ------------------------------------------------------------------ */

    private void beginGhost(int nodeId, float stageX, float stageY){
        removeGhost();
        TurretVisualData.Node node = data.find(nodeId);
        if(node == null || Core.scene == null) return;
        float rowLeft = 0f, rowBottom = 0f, rowWidth = 268f;
        for(int i = 0; i < rowRefs.size; i++){
            RowRef ref = rowRefs.get(i);
            if(ref.nodeId == nodeId && ref.row != null && ref.row.getScene() != null){
                Vec2 pos = ref.row.localToStageCoordinates(new Vec2(0f, 0f));
                rowLeft = pos.x;
                rowBottom = pos.y;
                rowWidth = ref.row.getWidth();
                break;
            }
        }
        float cardWidth = Mathf.clamp(rowWidth - 18f, 236f, 380f);
        dragGhost = new DragGhost(node, cardWidth, dragGeneration);
        //Keep the pointer on the same spot of the lifted card so it never
        //teleports to the cursor when the long press completes.
        dragGrabX = Mathf.clamp(stageX - rowLeft, 18f, cardWidth - 18f);
        dragGrabY = Mathf.clamp(stageY - rowBottom, 10f, GHOST_HEIGHT - 10f);
        Core.scene.add(dragGhost);
        moveGhost(stageX, stageY);
    }

    private void moveGhost(float stageX, float stageY){
        if(dragGhost == null || Core.scene == null) return;
        float sw = Core.scene.getWidth(), sh = Core.scene.getHeight();
        float gx = Mathf.clamp(stageX - dragGrabX, 6f, Math.max(6f, sw - dragGhost.getWidth() - 6f));
        float gy = Mathf.clamp(stageY - dragGrabY + 8f, 6f, Math.max(6f, sh - dragGhost.getHeight() - 6f));
        dragGhost.setPosition(gx, gy);
    }

    private void removeGhost(){
        if(dragGhost != null){
            dragGhost.remove();
            dragGhost = null;
        }
        //Any path that removes the floating card also clears the drag prompt;
        //this is the single place that prevents stale "松手后..." text.
        if(dragHint != null) dragHint.setText("");
    }

    private void removeDropIndicator(){
        if(dropIndicator != null){
            dropIndicator.remove();
            dropIndicator = null;
        }
    }

    /**
     * Draw the insertion guide as an overlay instead of inserting a real table
     * row.  Rebuilding the hierarchy during a drag destroyed the pressed row,
     * which made Scene2D cancel its touch focus and left the drag stuck.
     */
    private void updateDropIndicator(){
        if(!dropActive || rowRefs.size == 0 || hierarchy.getScene() == null || Core.scene == null) return;
        float lineY;
        int indentDepth;
        Vec2 p = new Vec2(), hp = new Vec2();
        hierarchy.localToStageCoordinates(hp.set(0f, 0f));
        float baseLeft = hp.x, baseRight = hp.x + hierarchy.getWidth();
        if(dropBefore >= 0){
            RowRef ref = null;
            for(RowRef r : rowRefs) if(r.nodeId == dropBefore){ ref = r; break; }
            TurretVisualData.Node target = data.find(dropBefore);
            if(ref == null || ref.row == null || target == null) return;
            ref.row.localToStageCoordinates(p.set(0f, 0f));
            lineY = p.y + ref.row.getHeight() + 4f;
            indentDepth = data.depth(target);
        }else if(dropParent >= 0){
            TurretVisualData.Node parent = data.find(dropParent);
            if(parent == null) return;
            RowRef last = null;
            for(RowRef r : rowRefs){
                TurretVisualData.Node rn = data.find(r.nodeId);
                if(rn != null && (rn.id == dropParent || data.isDescendant(dropParent, rn.id))) last = r;
            }
            if(last == null || last.row == null) return;
            last.row.localToStageCoordinates(p.set(0f, 0f));
            lineY = p.y - 4f;
            indentDepth = data.depth(parent) + 1;
        }else{
            RowRef last = rowRefs.get(rowRefs.size - 1);
            if(last.row == null) return;
            last.row.localToStageCoordinates(p.set(0f, 0f));
            lineY = p.y - 4f;
            indentDepth = 0;
        }
        float left = baseLeft + indentDepth * TREE_INDENT;
        float right = baseRight;
        if(dropIndicator == null){
            dropIndicator = new DropIndicator();
            Core.scene.add(dropIndicator);
        }
        dropIndicator.setLine(left, right, lineY);
    }

    private class DropIndicator extends Element{
        float lx, rx, ly;

        DropIndicator(){
            touchable = Touchable.disabled;
        }

        void setLine(float left, float right, float y){
            lx = left;
            rx = right;
            ly = y;
            setPosition(left, y - 12f);
            setSize(Math.max(1f, right - left), 24f);
        }

        @Override
        public void act(float delta){
            super.act(delta);
            if(!dropActive || TurretVisualEditor.this.getScene() == null){
                if(dropIndicator == this) dropIndicator = null;
                remove();
            }
        }

        @Override
        public void draw(){
            float mid = (lx + rx) * 0.5f;
            float w = Math.max(1f, rx - lx);
            Draw.color(Pal.accent, 0.22f);
            Draw.rect("white", mid, ly, w, 12f);
            Draw.color(Pal.accent, 0.98f);
            Draw.rect("white", mid, ly, w, 3.6f);
            Fill.circle(lx, ly, 5f);
            Fill.circle(rx, ly, 5f);
            Draw.color(Color.white, 0.9f);
            Fill.circle(lx, ly, 2f);
            Fill.circle(rx, ly, 2f);
            Draw.reset();
        }
    }

    /**
     * Temporarily freeze the page ScrollPane while a joystick / curve handle is
     * being dragged.  Scene2D touch events bubble to ancestors even when a child
     * listener consumes them, so without this the page scrolled under the
     * pointer and turned a curve/joystick gesture into a page scroll.
     */
    private void lockParentScroll(Object owner, Element control){
        if(scrollLockOwner == owner) return;
        unlockParentScroll(scrollLockOwner);
        Element cur = control.parent;
        ScrollPane found = null;
        while(cur != null){
            if(cur instanceof ScrollPane sp){
                found = sp;
                break;
            }
            cur = cur.parent;
        }
        if(found == null) return;
        lockedScrollPane = found;
        lockedScrollX = found.isScrollX();
        lockedScrollY = found.isScrollY();
        scrollLockOwner = owner;
        found.setScrollingDisabled(true, true);
    }

    private void unlockParentScroll(Object owner){
        if(scrollLockOwner == null || scrollLockOwner != owner) return;
        if(lockedScrollPane != null){
            lockedScrollPane.setScrollingDisabled(!lockedScrollX, !lockedScrollY);
        }
        lockedScrollPane = null;
        scrollLockOwner = null;
    }

    /**
     * Freeze the page while a hierarchy block is pressed / dragged.  Selecting
     * a different block changes the height of the right-hand panels; when the
     * page is scrolled near the bottom, that height change makes ScrollPane
     * clamp its scroll and shifts every layer row out from under the pointer.
     * Pinning the scroll to the value at touch-down keeps the grid stationary.
     */
    private void beginHierarchyPress(Element control){
        if(hierarchyPinActive) return;
        Element cur = control.parent;
        ScrollPane found = null;
        while(cur != null){
            if(cur instanceof ScrollPane sp){
                found = sp;
                break;
            }
            cur = cur.parent;
        }
        if(found == null) return;
        hierarchyPinPane = found;
        hierarchyPinX = found.isScrollX();
        hierarchyPinY = found.isScrollY();
        hierarchyPinScrollY = found.getScrollY();
        hierarchyPinActive = true;
        found.setScrollingDisabled(true, true);
        //Disable automatic clamp while pressing: selecting different rows can
        //change the editor content height, and clamp() would otherwise pull the
        //whole page upward when scrolled near the bottom.
        found.setClamp(false);
    }

    private void keepHierarchyPin(){
        if(hierarchyPinActive && hierarchyPinPane != null
            && Math.abs(hierarchyPinPane.getScrollY() - hierarchyPinScrollY) > 0.01f){
            hierarchyPinPane.setScrollYForce(hierarchyPinScrollY);
        }
    }

    private void endHierarchyPress(){
        if(!hierarchyPinActive) return;
        ScrollPane sp = hierarchyPinPane;
        float y = hierarchyPinScrollY;
        boolean sx = hierarchyPinX, sy = hierarchyPinY;
        hierarchyPinPane = null;
        hierarchyPinActive = false;
        if(sp == null) return;
        sp.setClamp(true);
        sp.setScrollingDisabled(!sx, !sy);
        sp.setScrollYForce(y);
        //Clamp against the new content height only after the post-drop layout has
        //run, so the visible page does not jump on release either.
        Core.app.post(() -> {
            sp.setScrollY(y);
            Core.app.post(() -> sp.setScrollY(y));
        });
    }

    private boolean pointerHeld(){
        try{
            return Core.input == null || Core.input.isTouched() || Core.input.keyDown(KeyCode.mouseLeft);
        }catch(Throwable ignored){
            return true;
        }
    }

    /**
     * Fallback cleanup when the pointer is released outside the window (so
     * Scene2D never receives touchUp).  Without it the floating card, the
     * placeholder row and the "拖动中" prompt would stay on screen forever.
     */
    private void abortActiveDrag(){
        if(pointerHeld()) return;
        if(!dropActive && dragGhost == null && dropMovingId < 0){
            if(dragHint != null) dragHint.setText("");
            return;
        }
        resetDragState();
        refreshAll();
    }

    /** Commits the drop at the last pointer position when touchUp was lost outside the window. */
    private void commitLostDrag(int generation){
        if(generation != dragGeneration || !dropActive || pointerHeld()) return;
        finishDrop(lastDropStageY);
    }

    private class DragGhost extends Element{
        final TurretVisualData.Node node;
        final int generation;
        float age;
        float abortWait;
        boolean abortPosted;

        DragGhost(TurretVisualData.Node node, float width, int generation){
            this.node = node;
            this.generation = generation;
            this.touchable = Touchable.disabled;
            setSize(width, GHOST_HEIGHT);
        }

        @Override
        public void act(float delta){
            super.act(delta);
            age += delta;
            if(!dropActive || TurretVisualEditor.this.getScene() == null || !hasParent()){
                if(dragGhost == this){
                    dragGhost = null;
                    if(dragHint != null) dragHint.setText("");
                }
                remove();
                return;
            }
            if(pointerHeld()){
                abortWait = 0f;
            }else{
                abortWait += delta;
                if(abortWait > 0.2f && !abortPosted){
                    abortPosted = true;
                    //The pointer was released but Scene2D never delivered
                    //touchUp (for example, released outside the window).
                    //Commit the drop at the last pointer position so neither the
                    //drag prompt nor the placeholder can remain stuck.
                    Core.app.post(() -> commitLostDrag(generation));
                }
            }
        }

        @Override
        public void draw(){
            float pop = Mathf.clamp(age / 0.12f, 0f, 1f);
            //Pop in from a few pixels lower, then stay locked to the pointer.
            float gx = x, gy = y - (1f - pop) * 6f;
            float cy = gy + height * 0.5f;
            float pulse = 0.78f + 0.22f * Mathf.absin(age * 6f, 1f);

            //Drop shadow under the lifted layer card.
            Draw.color(0f, 0f, 0f, 0.32f * pop);
            Draw.rect("white", gx + width * 0.5f + 3f, cy - 5f, width + 4f, height + 4f);
            Draw.color(0f, 0f, 0f, 0.30f * pop);
            Draw.rect("white", gx + width * 0.5f + 1f, cy - 2.5f, width + 2f, height + 2f);

            //Card body and a bright grip edge.
            Draw.color(GHOST_BG);
            Draw.rect("white", gx + width * 0.5f, cy, width, height);
            Draw.color(Pal.accent, pulse);
            Draw.rect("white", gx + 5f, cy, 3f, height - 16f);

            //Thumbnail slot.
            Draw.color(GHOST_SLOT);
            Draw.rect("white", gx + 36f, cy, 38f, 38f);
            if(node.emitter){
                Draw.color(Pal.accent);
                Lines.stroke(1.8f, Pal.accent);
                Lines.circle(gx + 36f, cy, 8f);
                Lines.line(gx + 27f, cy, gx + 45f, cy);
                Lines.line(gx + 36f, cy - 9f, gx + 36f, cy + 9f);
                Fill.circle(gx + 36f, cy, 2.2f);
                Draw.reset();
            }else if(node.texture != null && !node.texture.isEmpty()){
                WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(node.texture, 1, 1);
                if(loaded != null && loaded.frames.length > 0){
                    TextureRegion r = TurretVisualData.orientedRegion(node, loaded.frames[0]);
                    float fit = Math.min(32f / r.width, 32f / r.height);
                    Draw.color();
                    Draw.rect(r, gx + 36f, cy, r.width * fit, r.height * fit);
                }
            }

            //Accent border.
            Draw.color(Pal.accent, pulse);
            Lines.stroke(1.8f);
            Lines.rect(gx + 1f, gy + 1f, width - 2f, height - 2f);

            //Two compact lines: layer name and drag state.
            String title = node.emitter ? ("◎ " + (node.name.isEmpty() ? "发射点" : node.name))
                : (node.name.isEmpty() ? "贴图" : node.name);
            if(title.length() > 18) title = title.substring(0, 17) + "…";
            Fonts.outline.draw(title, gx + 62f, cy + 8f, Color.white, 0.95f, false, Align.left);
            Fonts.outline.draw(dragDropHint, gx + 62f, cy - 9f, Color.lightGray, 0.74f, false, Align.left);
            Draw.reset();
        }
    }

    private class NodeRow extends Table{
        final int nodeId;
        final int depth;
        final TurretVisualData.Node node;
        final boolean hasChild;
        boolean selected;
        float holdTime;
        boolean holding, dragging, tapArrow;
        float lastStageX, lastStageY;

        NodeRow(TurretVisualData.Node node, int depth, boolean hasChild){
            this.nodeId = node.id;
            this.depth = depth;
            this.node = node;
            this.hasChild = hasChild;
            touchable = Touchable.enabled;
            addListener(new InputListener(){
                boolean targetIsButton(Element target){
                    Element cur = target;
                    while(cur != null && cur != NodeRow.this){
                        if(cur instanceof Button) return true;
                        cur = cur.parent;
                    }
                    return false;
                }

                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    if(button != KeyCode.mouseLeft || targetIsButton(event.targetActor)) return false;
                    holding = true;
                    dragging = false;
                    holdTime = 0f;
                    beginHierarchyPress(NodeRow.this);
                    //A short tap on the left arrow column toggles children;
                    //a long press anywhere on it still drags the block.
                    tapArrow = hasChild && x >= 2f && x <= 40f;
                    lastStageX = event.stageX;
                    lastStageY = event.stageY;
                    select(nodeId);
                    event.stop();
                    return true;
                }

                @Override
                public void touchDragged(InputEvent event, float x, float y, int pointer){
                    if(!holding) return;
                    lastStageX = event.stageX;
                    lastStageY = event.stageY;
                    if(dragging){
                        updateDrag(event.stageX, event.stageY);
                    }
                    event.stop();
                }

                @Override
                public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                    if(!holding) return;
                    holding = false;
                    boolean wasDragging = dragging;
                    if(wasDragging){
                        dragging = false;
                        finishDrop(event.stageY);
                    }else if(tapArrow && hasChild){
                        node.expanded = !node.expanded;
                        refreshHierarchy();
                        endHierarchyPress();
                    }else{
                        select(nodeId);
                        endHierarchyPress();
                    }
                    tapArrow = false;
                    event.stop();
                }
            });
        }

        @Override
        public void draw(){
            boolean card = getBackground() != null;
            //Tree connector: a short elbow from the child card back toward its
            //parent's level makes the shorter child card read as subordinated.
            if(card && depth > 0){
                float bx = x - depth * TREE_INDENT + 9f;
                float cy = y + getHeight() * 0.5f;
                Draw.color(ROW_LINE, 0.9f);
                Lines.stroke(1.3f);
                Lines.line(bx, cy, x - 2f, cy);
                Lines.line(bx, cy, bx, y + getHeight() + 3f);
                Draw.reset();
            }
            super.draw();
            if(card && color.a > 0.5f){
                Draw.color(selected ? Pal.accent : ROW_LINE, selected ? 1f : 0.85f);
                Lines.stroke(selected ? 1.8f : 1.1f);
                Lines.rect(x + 0.8f, y + 0.8f, getWidth() - 1.6f, getHeight() - 1.6f);
                if(selected){
                    Draw.color(Pal.accent);
                    Draw.rect("white", x + 3.2f, y + getHeight() * 0.5f, 3.6f, getHeight() - 14f);
                }
                Draw.reset();
            }
        }

        @Override
        public void act(float delta){
            super.act(delta);
            //If the release event was lost outside the window, stop firing as
            //soon as the pointer is physically up again.
            if(holding && !dragging && !pointerHeld()){
                holding = false;
                tapArrow = false;
                endHierarchyPress();
                return;
            }
            if(holding) keepHierarchyPin();
            if(holding && !dragging){
                holdTime += delta;
                if(holdTime >= LONG_PRESS_SECONDS){
                    dragging = true;
                    dropMovingId = nodeId;
                    select(nodeId);
                    final float sx = lastStageX, sy = lastStageY;
                    //Invalidate any older queued long-press callback from a
                    //previous drag, so it can never re-show the drag prompt.
                    final int generation = ++dragGeneration;
                    //The hierarchy is rebuilt to show the reserved drop cell, so
                    //do that after this action pass has finished.
                    Core.app.post(() -> {
                        if(dragging && generation == dragGeneration && getScene() != null){
                            beginGhost(nodeId, sx, sy);
                            updateDrag(sx, sy);
                        }
                    });
                }
            }
        }
    }

    /* ------------------------------------------------------------------ */
    /* Three-handle speed curve                                            */
    /* ------------------------------------------------------------------ */

    private class CurveEditor extends Element{
        final TurretVisualData.Keyframe key;
        int activeHandle = -1;

        CurveEditor(TurretVisualData.Keyframe key){
            this.key = key;
            touchable = Touchable.enabled;
            addListener(new InputListener(){
                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    activeHandle = pickHandle(x, y);
                    applyHandle(activeHandle, y);
                    lockParentScroll(CurveEditor.this, CurveEditor.this);
                    event.stop();
                    return true;
                }

                @Override
                public void touchDragged(InputEvent event, float x, float y, int pointer){
                    if(activeHandle >= 0) applyHandle(activeHandle, y);
                    event.stop();
                }

                @Override
                public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                    activeHandle = -1;
                    unlockParentScroll(CurveEditor.this);
                    event.stop();
                }
            });
        }

        @Override
        public void act(float delta){
            super.act(delta);
            if(activeHandle >= 0 && !pointerHeld()){
                activeHandle = -1;
                unlockParentScroll(CurveEditor.this);
            }
        }

        float curveAt(int index){
            return index == 0 ? key.curveStart : (index == 1 ? key.curve : key.curveEnd);
        }

        void setCurveAt(int index, float value){
            value = TurretVisualData.clampCurve(value);
            if(index == 0) key.curveStart = value;
            else if(index == 1) key.curve = value;
            else key.curveEnd = value;
        }

        float handleX(int index){
            float left = 12f, right = Math.max(13f, width - 12f);
            return index == 0 ? left : (index == 1 ? (left + right) * 0.5f : right);
        }

        float handleY(int index){
            float mid = height * 0.5f;
            float amp = Math.max(1f, height * 0.34f);
            return mid - curveAt(index) * amp;
        }

        int pickHandle(float x, float y){
            int best = 0;
            float bestD = Float.MAX_VALUE;
            for(int i = 0; i < 3; i++){
                float dx = x - handleX(i), dy = y - handleY(i);
                float d = dx * dx + dy * dy;
                if(d < bestD){
                    bestD = d;
                    best = i;
                }
            }
            if(bestD > 24f * 24f){
                //Far from all dots: choose by horizontal third, like grabbing
                //the curve near that part of the segment.
                if(x < handleX(0) + (handleX(1) - handleX(0)) * 0.5f) return 0;
                if(x > handleX(1) + (handleX(2) - handleX(1)) * 0.5f) return 2;
                return 1;
            }
            return best;
        }

        void applyHandle(int index, float y){
            if(index < 0) return;
            float mid = height * 0.5f;
            float amp = Math.max(1f, height * 0.34f);
            //Scene2D y grows upward; higher on screen means faster.
            setCurveAt(index, (mid - y) / amp);
            if(key.curveStart == 0f && key.curve == 0f && key.curveEnd == 0f){
                //Keep zeros canonical.
            }
        }

        float speedDeltaAt(float t){
            float s = TurretVisualData.clampCurve(key.curveStart);
            float m = TurretVisualData.clampCurve(key.curve);
            float e = TurretVisualData.clampCurve(key.curveEnd);
            //Quadratic interpolation through (0,s), (0.5,m), (1,e).
            return (2f * s - 4f * m + 2f * e) * t * t + (4f * m - 3f * s - e) * t + s;
        }

        @Override
        public void draw(){
            float left = x + handleX(0), right = x + handleX(2), mid = y + height * 0.5f;
            float amp = Math.max(1f, height * 0.34f);

            Draw.color(Color.black, 0.45f);
            Draw.rect("white", x + width * 0.5f, y + height * 0.5f, width, height);
            Draw.reset();

            //Subtle fast/slow guide lines and the neutral (normal speed) line.
            Draw.color(Color.gray, 0.22f);
            Draw.rect("white", x + width * 0.5f, mid + amp, right - left, 1f);
            Draw.rect("white", x + width * 0.5f, mid - amp, right - left, 1f);
            Draw.reset();
            Lines.stroke(1.2f, Color.gray);
            Lines.line(left, mid, right, mid);

            Lines.stroke(2.2f, Pal.accent);
            float px = left, py = mid - speedDeltaAt(0f) * amp;
            for(int i = 1; i <= 40; i++){
                float t = i / 40f;
                float nx = Mathf.lerp(left, right, t);
                float ny = mid - speedDeltaAt(t) * amp;
                Lines.line(px, py, nx, ny);
                px = nx;
                py = ny;
            }

            for(int i = 0; i < 3; i++){
                float hx = x + handleX(i), hy = y + handleY(i);
                Draw.color(Color.black, 0.85f);
                Lines.stroke(1f, Color.black);
                Fill.circle(hx, hy, Scl.scl(activeHandle == i ? 6.2f : 4.8f));
                Lines.stroke(1.6f, activeHandle == i || i == 1 ? Color.white : Pal.accent);
                Lines.circle(hx, hy, Scl.scl(activeHandle == i ? 5.6f : 4.2f));
            }
            Lines.stroke(1.2f, Color.scarlet);
            Lines.rect(x + 1f, y + 1f, width - 2f, height - 2f);
            Draw.color(Color.white, 0.7f);
            Fonts.outline.draw("快", x + 5f, y + height - 14f, Color.lightGray, 0.78f, false, Align.left);
            Fonts.outline.draw("慢", x + 5f, y + 3f, Color.lightGray, 0.78f, false, Align.left);
            Draw.reset();
        }
    }

    /* ------------------------------------------------------------------ */
    /* Joystick and pure-stat simulation preview                           */
    /* ------------------------------------------------------------------ */

    private class Joystick extends Element{
        Joystick(){
            touchable = Touchable.enabled;
            addListener(new InputListener(){
                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    joyActive = true;
                    aim(x, y);
                    lockParentScroll(Joystick.this, Joystick.this);
                    event.stop();
                    return true;
                }

                @Override
                public void touchDragged(InputEvent event, float x, float y, int pointer){
                    aim(x, y);
                    event.stop();
                }

                @Override
                public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                    joyActive = false;
                    unlockParentScroll(Joystick.this);
                    event.stop();
                }
            });
        }

        void aim(float x, float y){
            float dx = x - width * 0.5f, dy = y - height * 0.5f;
            if(Mathf.len(dx, dy) > 3f){
                //Scene2D y grows upward, which matches game rotation: right=0, up=90.
                aimAngle = (float)Math.toDegrees(Math.atan2(dy, dx));
            }
        }

        @Override
        public void act(float delta){
            super.act(delta);
            if(joyActive && !pointerHeld()){
                joyActive = false;
                unlockParentScroll(Joystick.this);
            }
        }

        @Override
        public void draw(){
            float cx = x + width * 0.5f, cy = y + height * 0.5f;
            float r = Math.min(width, height) * 0.42f;
            Lines.stroke(2f, Color.gray);
            Lines.circle(cx, cy, r);
            Draw.color(Color.gray, 0.5f);
            Lines.stroke(1f);
            Lines.line(cx - r, cy, cx + r, cy);
            Lines.line(cx, cy - r, cx, cy + r);
            float rad = aimAngle * Mathf.degRad;
            float kx = cx + Mathf.cos(rad) * r * (joyActive ? 0.65f : 0.35f);
            float ky = cy + Mathf.sin(rad) * r * (joyActive ? 0.65f : 0.35f);
            Lines.stroke(2f, Pal.accent);
            Lines.circle(kx, ky, Scl.scl(6f));
            Draw.color(Pal.accent);
            Lines.stroke(1.5f, Pal.accent);
            Lines.line(cx, cy, kx, ky);
            Fill.circle(kx, ky, Scl.scl(3f));
            Draw.reset();
        }
    }

    private class Preview extends Element{
        float warmup, warmupHold;
        float mainRecoil;
        float[] slotRecoil = {};
        int barrelCounter;
        boolean wasAbleToFire;
        private final Effect shootEffect;
        private final Sound shootSound;
        private final float shootSoundVolume;
        private final float shootSoundPitch;
        private final Seq<ShotFx> shotFx = new Seq<>();

        private class ShotFx{
            Effect effect;
            float time, lifetime, x, y;
            int id = 1;
        }

        Preview(){
            touchable = Touchable.disabled;
            shootEffect = effectField("shootEffect");
            shootSound = soundField("shootSound");
            shootSoundVolume = floatField("shootSoundVolume", 0.5f);
            shootSoundPitch = floatField("shootSoundPitch", 1f);
        }

        private Effect effectField(String name){
            Field f = turret == null ? null : WorkshopProps.findField(turret.getClass(), name);
            Object v = f == null ? null : WorkshopProps.get(f, turret);
            return v instanceof Effect e && e != Fx.none ? e : null;
        }

        private Sound soundField(String name){
            Field f = turret == null ? null : WorkshopProps.findField(turret.getClass(), name);
            Object v = f == null ? null : WorkshopProps.get(f, turret);
            return v instanceof Sound s && s != Sounds.none ? s : null;
        }

        private float floatField(String name, float fallback){
            Field f = turret == null ? null : WorkshopProps.findField(turret.getClass(), name);
            Object v = f == null ? null : WorkshopProps.get(f, turret);
            return v instanceof Number n ? n.floatValue() : fallback;
        }

        private float reloadTicks(){
            return turret == null ? 60f : Math.max(1f, turret.reload);
        }

        private float reloadSeconds(){
            return Math.max(0.1f, reloadTicks() / 60f);
        }

        private float recoilSeconds(){
            float ticks = turret == null ? 30f : (turret.recoilTime > 0f ? turret.recoilTime : reloadTicks());
            return Math.max(0.05f, ticks / 60f);
        }

        private float warmupRate(){
            return turret == null ? 2.4f : Math.max(0.04f, turret.shootWarmupSpeed) * 60f;
        }

        private float minWarmup(){
            return turret == null ? 0f : Mathf.clamp(turret.minWarmup, 0f, 1f);
        }

        private float maintainSeconds(){
            return turret == null ? 0f : Math.max(0f, turret.warmupMaintainTime / 60f);
        }

        private boolean canFireNow(){
            return joyActive && warmup + 0.0001f >= minWarmup();
        }

        private float currentFireRecoil(){
            return turret == null ? 0f : Mathf.clamp(mainRecoil, 0f, 1f);
        }

        private void ensureSlots(){
            int n = turret == null || turret.recoils <= 0 ? 0 : turret.recoils;
            if(slotRecoil == null) slotRecoil = new float[0];
            if(slotRecoil.length != n){
                float[] next = new float[n];
                System.arraycopy(slotRecoil, 0, next, 0, Math.min(n, slotRecoil.length));
                slotRecoil = next;
            }
        }

        /** One shot: reset the whole-turret recoil and advance to the next barrel slot. */
        private void fireOneShot(){
            mainRecoil = 1f;
            ensureSlots();
            if(slotRecoil.length > 0){
                int slot = Math.floorMod(barrelCounter, slotRecoil.length);
                slotRecoil[slot] = 1f;
            }
            barrelCounter++;
        }

        @Override
        public void act(float delta){
            super.act(delta);
            simTime += delta;
            //Simulate the turret's warmup state: holding the joystick raises
            //warmup; releasing keeps it warm for warmupMaintainTime, then cools.
            if(joyActive){
                warmup = Mathf.approach(warmup, 1f, warmupRate() * delta);
                if(turret != null && maintainSeconds() > 0f) warmupHold = maintainSeconds();
            }else if(warmupHold > 0f){
                warmupHold = Math.max(0f, warmupHold - delta);
            }else{
                warmup = Mathf.approach(warmup, 0f, warmupRate() * delta);
            }
            //Firing / recoil only advances while the joystick is held AND the
            //turret has reached its minWarmup.  Releasing stops firing at once
            //but keeps expanded parts out for the maintain window.
            boolean able = canFireNow();
            if(able){
                float period = reloadSeconds();
                if(!wasAbleToFire){
                    //Fire immediately once warmup reaches the minimum.
                    fireOneShot();
                    shotTimer = 0f;
                }else{
                    shotTimer += delta;
                    int guard = 0;
                    while(shotTimer >= period && guard++ < 8){
                        shotTimer -= period;
                        fireOneShot();
                    }
                    if(guard >= 8) shotTimer %= period;
                }
            }else{
                shotTimer = 0f;
            }
            wasAbleToFire = able;
            //Vanilla turrets decay overall and per-barrel recoil linearly over
            //recoilTime; keep the same motion in the preview.
            float decay = delta / recoilSeconds();
            mainRecoil = Mathf.approach(mainRecoil, 0f, decay);
            ensureSlots();
            for(int i = 0; i < slotRecoil.length; i++){
                slotRecoil[i] = Mathf.approach(slotRecoil[i], 0f, decay);
            }
            for(int i = shotFx.size - 1; i >= 0; i--){
                ShotFx fx = shotFx.get(i);
                fx.time += delta;
                if(fx.time >= fx.lifetime) shotFx.remove(i);
            }
        }

        @Override
        public void draw(){
            float cx = x + width * 0.5f, cy = y + height * 0.5f;

            Draw.color(Color.black);
            Draw.rect("white", x + width * 0.5f, y + height * 0.5f, width, height);
            Draw.reset();

            TextureRegion base = baseRegion();
            TextureRegion barrel = barrelRegion();
            float maxDim = 0f;
            if(base != null) maxDim = Math.max(maxDim, Math.max(base.width, base.height));
            if(barrel != null) maxDim = Math.max(maxDim, Math.max(barrel.width, barrel.height));
            if(data.nodes != null){
                for(TurretVisualData.Node n : data.nodes){
                    if(n == null || n.emitter || n.texture == null || n.texture.isEmpty()) continue;
                    WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(n.texture, 1, 1);
                    if(loaded != null && loaded.frames.length > 0){
                        TextureRegion r = loaded.frames[0];
                        maxDim = Math.max(maxDim, Math.max(r.width, r.height));
                    }
                }
            }
            float s = maxDim > 0f ? Math.min(width, height) / (maxDim * 1.2f) : 1f;
            boolean replaceTemplate = data.replaceTemplate;
            if(!replaceTemplate){
                if(base != null){
                    Draw.rect(base, cx, cy, base.width * s, base.height * s);
                }
            }
            //Simulate the configured reload / recoil timing only during joystick control.
            float fireRecoil = currentFireRecoil();
            float rec = turret == null ? 0f : turret.recoil * fireRecoil * PREVIEW_RECOIL_GAIN;
            TurretVisualData.AnimState state = new TurretVisualData.AnimState();
            state.loopTime = simTime;
            state.warmup = warmup;
            state.recoil = fireRecoil;
            state.recoilSlots = slotRecoil;
            float aimRad = aimAngle * Mathf.degRad;
            //Turret sprites are authored pointing up; Draw rotation 0 points
            //north, while game rotation 0 points east.  drawrot therefore equals
            //gameRotation - 90 (not +90).
            float rootAngle = aimAngle - 90f;
            float recoilX = Mathf.cos(aimRad) * rec * s;
            float recoilY = Mathf.sin(aimRad) * rec * s;

            if(!replaceTemplate && barrel != null){
                float bx = cx - recoilX;
                float by = cy - recoilY;
                Draw.rect(barrel, bx, by, barrel.width * s, barrel.height * s, rootAngle);
            }
            drawNodes(data, cx, cy, rootAngle, aimRad, rec * s, s, state);
            if(canFireNow() && turret != null && fireRecoil > 0.77f){
                //Short muzzle pulse so even a very fast reload shows a clear
                //shot beat alongside the barrel / layer recoil.
                float mr = maxDim * 0.38f * s;
                float mx = cx + Mathf.cos(aimRad) * mr;
                float my = cy + Mathf.sin(aimRad) * mr;
                Draw.color(Pal.accent, 0.85f * fireRecoil);
                Fill.circle(mx, my, 6.5f * s * fireRecoil);
                Draw.color(Color.white, 0.8f * fireRecoil);
                Fill.circle(mx, my, 2.8f * s * fireRecoil);
                Draw.reset();
            }
            TurretVisualData.Node sel = selectedNode();
            if(sel != null) drawGuides(sel, cx, cy, rootAngle, aimRad, rec * s, s, state);
            if(data.nodes.length == 0 && base == null && barrel == null){
                Fonts.outline.draw("无模板贴图：请新建贴图并导入 PNG", cx, cy,
                    Color.lightGray, 0.85f, false, Align.center);
            }

            //Window frame and a small status line showing the values driving this simulation.
            Lines.stroke(1.2f, Pal.darkMetal);
            Lines.rect(x + 1f, y + 1f, width - 2f, height - 2f);
            String status = turret == null ? "模拟"
                : "模拟 · 预热 " + Math.round(warmup * 100f) + "%"
                    + (canFireNow() ? " · 开火中" : "")
                    + (turret.recoils > 0 ? " · 后坐槽 " + turret.recoils : "")
                    + " · 装填 " + fmt(reloadSeconds()) + "s · 后坐 " + fmt(turret.recoil);
            Fonts.outline.draw(status, x + 8f, y + height - 18f, Color.lightGray, 0.85f, false, Align.left);
            //Per-barrel recoil indicators: the box that lights up is the barrel
            //fired by the latest shot, making alternating fire obvious even for
            //very small sprites or very fast reload times.
            if(turret != null && slotRecoil.length > 0){
                float pip = 15f, gap = 5f;
                float total = slotRecoil.length * pip + (slotRecoil.length - 1) * gap;
                float px = x + width - 12f - total;
                float py = y + height - 20f;
                Fonts.outline.draw("多管槽位", px - 64f, py, Color.lightGray, 0.78f, false, Align.left);
                for(int i = 0; i < slotRecoil.length; i++){
                    float pcx = px + i * (pip + gap) + pip * 0.5f;
                    float lvl = Mathf.clamp(slotRecoil[i], 0f, 1f);
                    Draw.color(Color.black, 0.7f);
                    Draw.rect("white", pcx, py, pip, pip);
                    Draw.color(lvl > 0.04f ? Pal.accent : Color.gray, 0.22f + 0.78f * lvl);
                    Fill.circle(pcx, py, 2.5f + 4.5f * lvl);
                    Lines.stroke(1.3f, lvl > 0.04f ? Color.white : Color.gray);
                    Lines.rect(pcx - pip * 0.5f + 1f, py - pip * 0.5f + 1f, pip - 2f, pip - 2f);
                    Fonts.outline.draw(String.valueOf(i), pcx - 3f, py, Color.white, 0.72f, false, Align.center);
                }
            }
            Draw.reset();
        }

        private TextureRegion baseRegion(){
            if(template instanceof Turret t){
                if(t.drawer instanceof DrawTurret dt){
                    TextureRegion[] icons = dt.icons(t);
                    if(icons != null && icons.length > 0 && icons[0] != null && icons[0].texture != null)
                        return icons[0];
                }
                if(t.region != null && t.region.texture != null) return t.region;
                if(t.uiIcon != null) return t.uiIcon;
            }
            return turret != null ? turret.region : null;
        }

        private TextureRegion barrelRegion(){
            if(template instanceof Turret t && t.drawer instanceof DrawTurret dt){
                TextureRegion[] icons = dt.icons(t);
                if(icons != null && icons.length > 1 && icons[1] != null && icons[1].texture != null)
                    return icons[1];
            }
            return null;
        }

        private void drawNodes(TurretVisualData d, float cx, float cy, float rootAngle, float aimRad, float recoil, float s,
                               TurretVisualData.AnimState state){
            if(d == null || d.nodes == null) return;
            for(TurretVisualData.Node n : d.nodes){
                if(n != null && n.parent < 0){
                    float ox = n.followAim ? -Mathf.cos(aimRad) * recoil : 0f;
                    float oy = n.followAim ? -Mathf.sin(aimRad) * recoil : 0f;
                    drawNode(n, cx + ox, cy + oy, n.followAim ? rootAngle : 0f, s, state);
                }
            }
        }

        private void drawNode(TurretVisualData.Node n, float cx, float cy, float rootAngle, float s,
                              TurretVisualData.AnimState state){
            TurretVisualData.Transform subj = data.subjectOf(n, 0f, 0f, rootAngle, state);
            float sx = cx + subj.x * s, sy = cy + subj.y * s;
            if(n.emitter){
                Lines.stroke(1.5f, Pal.accent);
                Lines.circle(sx, sy, Scl.scl(4f));
                Lines.stroke(1f, Pal.accent);
                Lines.line(sx - 5f, sy, sx + 5f, sy);
                Lines.line(sx, sy - 5f, sx, sy + 5f);
                Fill.circle(sx, sy, Scl.scl(2f));
                Draw.reset();
            }else if(n.texture != null && !n.texture.isEmpty()){
                WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(n.texture, 1, 1);
                if(loaded != null && loaded.frames.length > 0){
                    TurretVisualData.Transform tex = TurretVisualData.textureOf(subj, n);
                    TextureRegion r = TurretVisualData.orientedRegion(n, loaded.frames[0]);
                    //Preview-only extra kick for per-barrel recoil layers so the
                    //alternating motion stays readable on screen (world rendering
                    //keeps the exact recoil displacement).
                    float extraX = 0f, extraY = 0f;
                    if(n.recoilIndex >= 0 && state.recoilSlots != null
                        && TurretVisualData.ANIM_RECOIL.equals(n.animMode)){
                        float maxT = TurretVisualData.maxTimeFor(n);
                        if(maxT > 0.0001f){
                            float[] cur = TurretVisualData.positionAt(n, TurretVisualData.nodeTime(n, state));
                            float[] rest = TurretVisualData.positionAt(n, maxT);
                            float ex = (cur[0] - rest[0]) * (PREVIEW_RECOIL_GAIN - 1f);
                            float ey = (cur[1] - rest[1]) * (PREVIEW_RECOIL_GAIN - 1f);
                            if(ex != 0f || ey != 0f){
                                float parentAngle = tex.angle - n.texAngle - n.bodyAngle;
                                float parentScale = n.bodyScale == 0f ? subj.scale : subj.scale / n.bodyScale;
                                float pr = parentAngle * Mathf.degRad;
                                extraX = (ex * Mathf.cos(pr) - ey * Mathf.sin(pr)) * parentScale;
                                extraY = (ex * Mathf.sin(pr) + ey * Mathf.cos(pr)) * parentScale;
                            }
                        }
                    }
                    if(n.liquid) Draw.color(mindustry.content.Liquids.water.color, 0.75f);
                    else Draw.color();
                    Draw.rect(r, cx + (tex.x + extraX) * s, cy + (tex.y + extraY) * s,
                        r.width * tex.scale * s, r.height * tex.scale * s, tex.angle);
                    Draw.color();
                }else{
                    Draw.color(Color.darkGray);
                    Draw.rect("white", sx, sy, 24f * subj.scale, 24f * subj.scale, subj.angle);
                    Draw.reset();
                }
            }
            for(TurretVisualData.Node child : data.nodes){
                if(child != null && child.parent == n.id) drawNode(child, cx, cy, rootAngle, s, state);
            }
        }

        private boolean rootFollowsAim(TurretVisualData.Node n){
            TurretVisualData.Node cur = n;
            int guard = 0;
            while(cur != null && cur.parent >= 0 && guard++ < 64){
                cur = data.find(cur.parent);
            }
            return cur == null || cur.followAim;
        }

        private void drawGuides(TurretVisualData.Node n, float cx, float cy, float rootAngle, float aimRad, float recoil, float s,
                                TurretVisualData.AnimState state){
            boolean follows = rootFollowsAim(n);
            float ox = follows ? -Mathf.cos(aimRad) * recoil : 0f;
            float oy = follows ? -Mathf.sin(aimRad) * recoil : 0f;
            float ra = follows ? rootAngle : 0f;
            TurretVisualData.Transform subj = data.subjectOf(n, 0f, 0f, ra, state);
            float sx = cx + ox + subj.x * s, sy = cy + oy + subj.y * s;
            float ring = Math.max(22f, 30f * s * Math.max(0.55f, Math.abs(subj.scale)));
            Lines.stroke(1.8f, Pal.accent);
            Lines.circle(sx, sy, ring);
            float sr = subj.angle * Mathf.degRad;
            //X: short yellow radius; Y: blue radius (standard positive X / Y axes).
            Lines.stroke(2.4f, Color.yellow);
            Lines.line(sx, sy, sx + Mathf.cos(sr) * ring * 0.58f, sy + Mathf.sin(sr) * ring * 0.58f);
            Lines.stroke(2.4f, Color.sky);
            Lines.line(sx, sy, sx - Mathf.sin(sr) * ring, sy + Mathf.cos(sr) * ring);
            Fill.circle(sx, sy, Scl.scl(2.3f));

            if(!n.emitter && n.texture != null && !n.texture.isEmpty()){
                WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(n.texture, 1, 1);
                if(loaded != null && loaded.frames.length > 0){
                    TextureRegion r = loaded.frames[0];
                    TurretVisualData.Transform tex = TurretVisualData.textureOf(subj, n);
                    float hw = r.width * tex.scale * s * 0.5f;
                    float hh = r.height * tex.scale * s * 0.5f;
                    float tr = tex.angle * Mathf.degRad;
                    float cos = Mathf.cos(tr), sin = Mathf.sin(tr);
                    float tx = cx + ox + tex.x * s, ty = cy + oy + tex.y * s;
                    float[] xs = new float[4], ys = new float[4];
                    float[][] corners = {{-hw, -hh}, {hw, -hh}, {hw, hh}, {-hw, hh}};
                    for(int i = 0; i < 4; i++){
                        xs[i] = tx + corners[i][0] * cos - corners[i][1] * sin;
                        ys[i] = ty + corners[i][0] * sin + corners[i][1] * cos;
                    }
                    Lines.stroke(2.2f, Pal.accent);
                    for(int i = 0; i < 4; i++){
                        int j = (i + 1) % 4;
                        Lines.line(xs[i], ys[i], xs[j], ys[j]);
                    }
                }
            }
            Draw.reset();
        }
    }

    private static Label hint(String text){
        Label l = new Label(text);
        l.setColor(Color.lightGray);
        l.setWrap(true);
        return l;
    }
}
