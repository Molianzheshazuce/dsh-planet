package dsh.planetforge;

import arc.*;
import arc.func.Cons;
import arc.graphics.*;
import arc.input.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.content.TechTree.TechNode;
import mindustry.ctype.*;
import mindustry.game.EventType.ResizeEvent;
import mindustry.gen.Icon;
import mindustry.gen.Tex;
import mindustry.graphics.Pal;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import mindustry.world.Block;
import mindustry.world.blocks.environment.Floor;
import mindustry.world.blocks.environment.Prop;

import java.util.Locale;

import static mindustry.Vars.*;

/**
 * Full-screen custom technology tree editor.
 *
 * Landscape layout: left half = tech list, selection details and the
 * visibility / confirm controls; right top = category chooser; right bottom =
 * prerequisites and research cost editor for the selected tech.
 */
public class CustomTechTreeDialog extends BaseDialog{
    private static final String CAT_ITEM = "item";
    private static final String CAT_BLOCK = "block";
    private static final String CAT_UNIT = "unit";
    private static final String CAT_MAP = "map";
    private static final String CAT_MOD = "mod";

    private final Planet planet;
    private final ObjectMap<String, CustomTechTrees.NodeData> nodes = new ObjectMap<>();
    private @Nullable UnlockableContent selected;
    private @Nullable String selectedName;
    private @Nullable String category;
    private boolean prereqOpen = true;
    private boolean costsOpen = true;
    private String query = "";
    private float lastW = -1f, lastH = -1f;
    private boolean lastPortrait;
    private int safeLeft, safeTop, safeRight, safeBottom;

    public CustomTechTreeDialog(Planet planet){
        super("自定义科技树");
        this.planet = planet;
        setFillParent(true);
        background(Styles.black8);
        titleTable.remove();
        cont.background(Styles.black8);

        CustomTechTrees.Data draft = CustomTechTrees.draftFor(planet);
        if(draft != null && draft.nodes != null){
            for(CustomTechTrees.NodeData n : draft.nodes){
                if(n != null && n.inTree && n.content != null && !n.content.isEmpty()){
                    Content c = content.byName(n.content);
                    if(c == null || c.removed) continue;
                    if(n.category != null && !n.category.isEmpty() && !isKnownBuildCategory(n.category)){
                        n.category = null;
                    }
                    nodes.put(n.content, n);
                }
            }
        }

        readInsets();
        applyInsets();
        lastW = uiWidth();
        lastH = uiHeight();
        lastPortrait = lastW < lastH;
        rebuild();

        Events.on(ResizeEvent.class, e -> {
            if(getScene() == null || isTextInputActive()) return;
            readInsets();
            float w = uiWidth(), h = uiHeight();
            boolean portrait = w < h;
            if(portrait != lastPortrait || lastW < 0f || Math.abs(w - lastW) > 24f){
                lastW = w;
                lastH = h;
                lastPortrait = portrait;
                applyInsets();
                Core.app.post(() -> {
                    if(getScene() != null) rebuild();
                });
            }
        });

        addListener(new InputListener(){
            @Override
            public boolean keyDown(InputEvent event, KeyCode key){
                if(key == KeyCode.escape || key == KeyCode.back){
                    hide();
                    return true;
                }
                return false;
            }
        });
    }

    @Override
    public void hide(){
        super.hide();
    }

    /* ------------------------------------------------------------------ */
    /* Layout helpers                                                     */
    /* ------------------------------------------------------------------ */

    private void readInsets(){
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

    private void applyInsets(){
        cont.margin(6f + safeLeft, 6f + safeTop, 6f + safeRight, 6f + safeBottom);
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

    private boolean isTextInputActive(){
        if(getScene() == null) return false;
        return getScene().getKeyboardFocus() instanceof TextField;
    }

    private static Table panel(){
        Table t = new Table(Styles.grayPanelDark);
        t.top().left();
        t.margin(8f);
        return t;
    }

    private static Label hint(String text){
        Label l = new Label(text);
        l.setColor(Color.lightGray);
        l.setWrap(true);
        try{
            l.setFontScale(0.9f);
        }catch(Throwable ignored){
        }
        return l;
    }

    /* ------------------------------------------------------------------ */
    /* Main rebuild                                                       */
    /* ------------------------------------------------------------------ */

    public void rebuild(){
        if(Core.scene == null) return;
        cont.clearChildren();
        float w = uiWidth(), h = uiHeight();
        float availW = Math.max(260f, w - safeLeft - safeRight - 12f);
        float availH = Math.max(220f, h - safeTop - safeBottom - 12f);
        //Keep the current selection after a layout rebuild.
        if(selectedName != null && selected != null && !selected.name.equals(selectedName)){
            selected = findSelectable(selectedName);
        }

        boolean landscape = availW >= 760f && availW >= availH * 1.12f;
        if(landscape){
            float leftW = availW * 0.5f;
            float rightW = Math.max(280f, availW - leftW - 6f);
            Table right = new Table();
            float topH = Math.max(132f, Math.min(170f, availH * 0.24f));
            right.add(buildCategoryPanel(rightW)).growX().height(topH).padBottom(5f).row();
            right.add(buildLowerPanel(rightW)).growX().grow().row();

            Table body = new Table();
            body.add(buildLeftPanel(leftW)).width(leftW).growY().padRight(6f);
            body.add(right).width(rightW).growY();
            cont.add(body).grow().row();
        }else{
            Table root = new Table();
            root.top().left();
            float catH = categoryPanelHeight(availW);
            float innerW = Math.max(220f, availW - 20f);
            float actionsH = innerW < 540f ? 110f : 74f;
            float nativeMiddle = availH - catH - actionsH - 12f;
            boolean tight = nativeMiddle < 250f;
            float middleH = Math.max(250f, nativeMiddle);
            float selectH = Math.max(130f, middleH * 0.45f);
            float lowerH = Math.max(120f, middleH - selectH);

            root.add(buildCategoryPanel(availW)).growX().height(catH).padBottom(4f).row();
            root.add(buildSelectionPanel(availW)).growX().height(selectH).padBottom(4f).row();
            root.add(buildLowerPanel(availW)).growX().height(lowerH).padBottom(4f).row();
            root.add(buildActionsPanel(availW)).growX().height(actionsH).row();

            if(tight){
                ScrollPane outer = new ScrollPane(root);
                outer.setFadeScrollBars(true);
                outer.setScrollingDisabled(true, false);
                outer.setForceScroll(false, false);
                cont.add(outer).grow().row();
            }else{
                cont.add(root).grow().row();
            }
        }
    }

    /* ------------------------------------------------------------------ */
    /* Left panel: actions and tech picker                                */
    /* ------------------------------------------------------------------ */

    private Table buildLeftPanel(float width){
        Table card = panel();
        card.top().left();
        float innerW = Math.max(220f, width - 20f);
        card.add(buildActionsTable(innerW)).growX().padBottom(3f).row();
        fillSelection(card, innerW);
        return card;
    }

    private Table buildSelectionPanel(float width){
        Table card = panel();
        card.top().left();
        fillSelection(card, Math.max(220f, width - 20f));
        return card;
    }

    private Table buildActionsPanel(float width){
        Table card = panel();
        card.top().left();
        card.add(buildActionsTable(Math.max(220f, width - 20f))).growX().row();
        return card;
    }

    private Table buildActionsTable(float innerW){
        boolean compact = innerW < 540f;
        Table actions = new Table();
        actions.left();
        actions.button("取消", Icon.cancel, this::hide).height(42f).padRight(4f);
        actions.button("确认", Icon.ok, this::saveAndClose).height(42f).padRight(8f);

        CustomTechTrees.NodeData selectedNode = selected == null ? null : nodes.get(selected.name);
        ButtonGroup<TextButton> group = new ButtonGroup<>();
        group.setMinCheckCount(1);
        group.setMaxCheckCount(1);
        TextButton show = new TextButton("科技树中显示", Styles.flatTogglet);
        TextButton ref = new TextButton("科技树中不显示（即引用）", Styles.flatTogglet);
        try{
            show.getLabel().setFontScale(0.9f);
            ref.getLabel().setFontScale(0.9f);
        }catch(Throwable ignored){
        }
        show.clicked(() -> setDisplayed(true));
        ref.clicked(() -> setDisplayed(false));
        group.add(show);
        group.add(ref);
        if(selectedNode == null){
            show.setDisabled(true);
            ref.setDisabled(true);
        }else{
            show.setChecked(selectedNode.displayed);
            ref.setChecked(!selectedNode.displayed);
        }

        if(compact) actions.row();
        if(compact){
            actions.add(show).height(38f).width(125f).padRight(3f);
            actions.add(ref).height(38f).width(Math.max(130f, innerW - 128f));
        }else{
            actions.add(show).height(40f).width(150f).padRight(3f);
            actions.add(ref).height(40f).width(235f);
        }
        return actions;
    }

    private void fillSelection(Table card, float innerW){
        card.add(new Label("星球：" + planet.localizedName + " · 自定义科技树")).color(Pal.accent).left().padBottom(3f).row();

        if(category == null){
            card.add(hint("科技选择与显示\n请先选择科技类别（物品 / 建筑 / 兵种 / 地图）。")).left().pad(8f).row();
            card.add().grow().row();
            return;
        }

        card.add(new Label("科技选择 · " + categoryName(category))).color(Pal.accent).left().padBottom(2f).row();
        TextField search = new TextField(query);
        search.setMessageText("搜索名称…");
        search.setMaxLength(80);
        card.add(search).growX().padTop(2f).padBottom(3f).row();

        Table grid = new Table();
        grid.top().left();
        Runnable fill = () -> fillTechGrid(grid, innerW);
        search.changed(() -> {
            query = search.getText() == null ? "" : search.getText();
            fill.run();
        });

        ScrollPane gridPane = new ScrollPane(grid);
        gridPane.setFadeScrollBars(true);
        gridPane.setScrollingDisabled(true, false);
        gridPane.setForceScroll(false, false);
        fill.run();
        card.add(gridPane).growX().grow().row();
    }

    private int categoryColumns(float innerW, int count){
        if(count >= 5){
            return Math.max(2, Math.min(count, innerW >= 600f ? count : innerW >= 400f ? 3 : 2));
        }
        return Math.max(2, Math.min(count, innerW >= 400f ? count : 2));
    }

    private float categoryPanelHeight(float width){
        float innerW = Math.max(220f, width - 20f);
        int count = 5;
        int per = categoryColumns(innerW, count);
        int rows = (count + per - 1) / per;
        return rows <= 1 ? 86f : rows * 44f + 44f;
    }

    private void fillTechGrid(Table grid, float width){
        grid.clearChildren();
        if(category == null) return;
        Seq<UnlockableContent> all = techCandidates(category);
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        Seq<UnlockableContent> shown = new Seq<>();
        for(UnlockableContent c : all){
            String loc = WorkshopContent.locName(c);
            if(q.isEmpty() || loc.toLowerCase(Locale.ROOT).contains(q)
                || WorkshopContent.nameOf(c).toLowerCase(Locale.ROOT).contains(q)) shown.add(c);
        }

        int cols = Math.max(2, Math.min(9, (int)(width / 124f)));
        float cellW = Math.max(90f, (width - cols * 4f) / cols);
        int col = 0;
        for(UnlockableContent c : shown){
            grid.add(contentTile(c, cellW)).width(cellW).height(46f).pad(2f);
            if(++col >= cols){
                col = 0;
                grid.row();
            }
        }
        if(shown.isEmpty()){
            grid.add(hint("没有匹配的科技")).colspan(cols).pad(8f).row();
        }
    }

    private Button contentTile(UnlockableContent c, float width){
        Button b = new Button(Styles.flatTogglet);
        b.left();
        b.margin(3f, 5f, 3f, 5f);
        b.setChecked(nodes.containsKey(c.name) || (selected != null && selected == c));

        if(hasIcon(c)){
            try{
                Image img = new Image(new TextureRegionDrawable(c.uiIcon));
                img.setScaling(Scaling.fit);
                b.add(img).size(26f).padRight(5f);
            }catch(Throwable ignored){
            }
        }else{
            b.add(new Label("{hono}")).color(Color.lightGray).padRight(5f);
        }

        Label label = new Label(WorkshopContent.locName(c));
        label.setEllipsis(true);
        label.setColor(nodes.containsKey(c.name) ? Pal.accent : Color.white);
        try{
            label.setFontScale(0.92f);
        }catch(Throwable ignored){
        }
        b.add(label).left().growX().minWidth(0f);
        b.clicked(() -> selectTech(c));
        return b;
    }

    private void buildDetail(Table detail, float width){
        if(selected == null) return;

        Table head = new Table();
        head.left();
        addIcon(head, selected, 42f);
        Table names = new Table();
        names.left();
        names.add(new Label(WorkshopContent.locName(selected))).color(Color.white).left().row();
        String origin = CustomTechTrees.isOriginalPlanet(planet) && !CustomTechTrees.isOriginalTech(planet, selected)
            ? "MOD 添加" : sourceName(selected);
        names.add(hint("标识 " + WorkshopContent.nameOf(selected) + " · " + categoryName(category)
            + " · " + origin)).left();
        head.add(names).left().growX();
        detail.add(head).width(width).row();

        String desc = selected.description;
        if(desc == null || desc.trim().isEmpty()) desc = selected.details;
        if(desc == null || desc.trim().isEmpty()) desc = "（无描述）";
        detail.add(hint(desc)).width(width).wrap().left().padTop(4f).row();

        CustomTechTrees.NodeData node = nodes.get(selected.name);
        String status = node == null ? "科技树状态：未加入"
            : node.displayed ? "科技树状态：已加入 · 科技树中显示"
            : "科技树状态：已加入 · 不显示（即引用）";
        detail.add(new Label(status)).color(node == null ? Color.lightGray : Pal.accent).left().padTop(5f).row();
    }

    private void selectTech(UnlockableContent c){
        selected = c;
        selectedName = c == null ? null : c.name;
        prereqOpen = true;
        costsOpen = true;
        rebuild();
    }

    private @Nullable UnlockableContent findSelectable(String name){
        if(category == null || name == null) return null;
        for(UnlockableContent c : techCandidates(category)){
            if(c.name.equals(name)) return c;
        }
        return null;
    }

    private void setDisplayed(boolean displayed){
        if(selected == null) return;
        CustomTechTrees.NodeData node = nodes.get(selected.name);
        if(node == null) return;
        node.displayed = displayed;
        Core.app.post(this::rebuild);
    }

    /* ------------------------------------------------------------------ */
    /* Right top: category                                                */
    /* ------------------------------------------------------------------ */

    private Table buildCategoryPanel(float width){
        Table card = panel();
        card.left();
        float innerW = Math.max(220f, width - 20f);
        card.add(new Label("科技类别")).color(Pal.accent).left().padBottom(2f).row();

        Table row = new Table();
        row.left();
        String[][] cats = new String[][]{{CAT_ITEM, "物品"}, {CAT_BLOCK, "建筑"}, {CAT_UNIT, "兵种"}, {CAT_MAP, "地图"},
            {CAT_MOD, "其他 / MOD特有"}};
        int per = categoryColumns(innerW, cats.length);
        float cellW = Math.max(72f, Math.min(180f, (innerW - per * 4f) / per));
        for(int i = 0; i < cats.length; i++){
            final String key = cats[i][0];
            TextButton b = new TextButton(cats[i][1], Styles.flatTogglet);
            b.setChecked(key.equals(category));
            b.clicked(() -> {
                category = key;
                selected = null;
                selectedName = null;
                query = "";
                rebuild();
            });
            row.add(b).height(40f).width(cellW).padRight(4f);
            if((i + 1) % per == 0 && i + 1 < cats.length) row.row();
        }
        card.add(row).left().growX().row();
        return card;
    }

    /* ------------------------------------------------------------------ */
    /* Right bottom: prerequisites and costs                              */
    /* ------------------------------------------------------------------ */

    private Table buildLowerPanel(float width){
        Table card = panel();
        card.top().left();
        float innerW = Math.max(220f, width - 24f);
        Table content = new Table();
        content.top().left();

        if(selected == null){
            content.add(hint("请先在左侧选择一个科技。")).width(innerW).left().pad(8f).row();
        }else{
            content.add(new Label("科技介绍")).color(Pal.accent).left().padBottom(2f).row();
            buildDetail(content, innerW);
            Image line = new Image(Tex.whiteui);
            line.setColor(1f, 1f, 1f, 0.12f);
            content.add(line).width(innerW).height(1f).padTop(6f).padBottom(4f).row();
            content.add(new Label("科技前置")).color(Pal.accent).left().padBottom(2f).row();
            buildPrereqControls(content, innerW);
        }

        ScrollPane pane = new ScrollPane(content);
        pane.setFadeScrollBars(true);
        pane.setScrollingDisabled(true, false);
        pane.setForceScroll(false, false);
        card.add(pane).growX().grow().row();
        return card;
    }

    private void buildPrereqControls(Table content, float innerW){
        CustomTechTrees.NodeData node = nodes.get(selected.name);
        Table switchRow = new Table();
        switchRow.left();
        CheckBox add = new CheckBox(" 加入科技树");
        add.setChecked(node != null);
        add.changed(() -> setInTree(add.isChecked()));
        switchRow.add(add).left();
        content.add(switchRow).growX().padBottom(2f).row();

        if(selected instanceof Block block){
            String currentCategory = node == null || node.category == null
                ? defaultBlockCategory(block) : node.category;
            if(!currentCategory.isEmpty() && !isKnownBuildCategory(currentCategory)) currentCategory = "";
            Table categoryRow = new Table();
            categoryRow.left();
            categoryRow.button("分类：" + (currentCategory.isEmpty()
                ? "空" : WorkshopContent.blockCategoryName(currentCategory)), Icon.list, this::showTechCategoryPicker)
                .left().height(38f).padTop(2f);
            content.add(categoryRow).growX().padBottom(2f).row();
        }

        if(node == null) return;

        if(selected instanceof Item){
            CheckBox obtain = new CheckBox(" 获得该物品则显示");
            obtain.setChecked(node.obtainToUnlock);
            obtain.changed(() -> node.obtainToUnlock = obtain.isChecked());
            content.add(obtain).left().padTop(4f).row();
            content.add(hint("开启：在战役中获得该物品后，解锁这个科技树科技和战役数据库；关闭：默认已解锁。"))
                .width(innerW).wrap().left().padTop(4f).padBottom(4f).row();
            return;
        }

        expandableHeader(content, "研究前置条件", prereqOpen, () -> {
            prereqOpen = !prereqOpen;
            Core.app.post(this::rebuild);
        });
        if(prereqOpen){
            content.add(hint("每项需求右侧的「显示」勾选后，游戏内此条需求显示为 ???。"))
                .width(innerW).wrap().left().padBottom(3f).row();
            buildRequirementType(content, node, CustomTechTrees.REQ_MAP, "地图前置需求", innerW);
            buildRequirementType(content, node, CustomTechTrees.REQ_TECH, "科技前置需求", innerW);
            buildRequirementType(content, node, CustomTechTrees.REQ_ITEM, "物品前置需求", innerW);
        }

        if(!(selected instanceof SectorPreset)){
            expandableHeader(content, "研究资源需求", costsOpen, () -> {
                costsOpen = !costsOpen;
                Core.app.post(this::rebuild);
            });
            if(costsOpen) buildCosts(content, node, innerW);
        }
    }

    private void expandableHeader(Table target, String title, boolean open, Runnable toggle){
        TextButton b = new TextButton((open ? "▾ " : "▸ ") + title, Styles.flatTogglet);
        b.getLabel().setAlignment(Align.left);
        b.clicked(toggle);
        target.add(b).growX().left().height(38f).padTop(3f).row();
    }

    private void setInTree(boolean on){
        if(selected == null){
            Core.app.post(this::rebuild);
            return;
        }
        CustomTechTrees.NodeData node = nodes.get(selected.name);
        if(on && node == null){
            node = new CustomTechTrees.NodeData();
            node.content = selected.name;
            node.inTree = true;
            node.displayed = true;
            node.category = null;
            node.obtainToUnlock = selected instanceof Item;
            if(selected instanceof SectorPreset) node.costs = new CustomTechTrees.CostData[0];
            nodes.put(selected.name, node);
        }else if(!on && node != null){
            nodes.remove(selected.name);
        }
        Core.app.post(this::rebuild);
    }

    private static boolean isKnownBuildCategory(String key){
        if(key == null || key.isEmpty()) return false;
        for(String nativeKey : WorkshopContent.BLOCK_CATEGORIES){
            if(nativeKey.equals(key)) return true;
        }
        return BuildCategories.get(key) != null;
    }

    private static String defaultBlockCategory(Block block){
        if(block == null) return "";
        String key = WorkshopContent.blockCategory(block);
        return isKnownBuildCategory(key) ? key : "";
    }

    private void showTechCategoryPicker(){
        if(selected == null) return;
        if(!(selected instanceof Block block)){
            ui.showInfoFade("只有建筑类科技可以设置此分类。");
            return;
        }
        CustomTechTrees.NodeData node = nodes.get(selected.name);
        if(node == null){
            ui.showInfoFade("请先勾选「加入科技树」再设置分类。");
            return;
        }
        BaseDialog d = new BaseDialog("建造分类");
        d.cont.background(Styles.black8);
        d.cont.add("选择该科技在玩家建造列表中的分类（默认跟随建筑原有分类）").color(Color.lightGray).pad(8f).row();
        Table list = new Table();
        list.top().left();

        String defaultCat = defaultBlockCategory(block);
        String current = node.category != null ? node.category : defaultCat;
        if(!current.isEmpty() && !isKnownBuildCategory(current)) current = "";

        Button follow = new Button(Styles.flatTogglet);
        follow.left();
        follow.margin(8f, 14f, 8f, 14f);
        follow.add(new Label("跟随原有分类（" + (defaultCat.isEmpty() ? "空" : WorkshopContent.blockCategoryName(defaultCat)) + "）"))
            .left().growX();
        follow.setChecked(node.category == null);
        follow.clicked(() -> {
            node.category = null;
            d.hide();
            rebuild();
        });
        list.add(follow).growX().height(48f).padBottom(3f).row();

        for(int i = 0; i < WorkshopContent.BLOCK_CATEGORIES.length; i++){
            final String key = WorkshopContent.BLOCK_CATEGORIES[i];
            Button b = new Button(Styles.flatTogglet);
            b.left();
            b.margin(8f, 14f, 8f, 14f);
            Drawable icon = WorkshopContent.blockCategoryIcon(key);
            if(icon != null) b.add(new Image(icon)).size(26f).padRight(8f);
            b.add(new Label(WorkshopContent.BLOCK_CATEGORY_NAMES[i])).left().growX();
            b.setChecked(key.equals(current) && node.category != null);
            b.clicked(() -> {
                node.category = key;
                d.hide();
                rebuild();
            });
            list.add(b).growX().height(46f).padBottom(3f).row();
        }
        for(BuildCategories.Def def : BuildCategories.all()){
            final String key = def.id;
            Button b = new Button(Styles.flatTogglet);
            b.left();
            b.margin(8f, 14f, 8f, 14f);
            Drawable icon = BuildCategories.iconFor(def.id);
            if(icon != null) b.add(new Image(icon)).size(26f).padRight(8f);
            b.add(new Label(def.name + "（自定义）")).left().growX();
            b.setChecked(key.equals(current) && node.category != null);
            b.clicked(() -> {
                node.category = key;
                d.hide();
                rebuild();
            });
            list.add(b).growX().height(46f).padBottom(3f).row();
        }
        Button empty = new Button(Styles.flatTogglet);
        empty.left();
        empty.margin(8f, 14f, 8f, 14f);
        empty.add(new Label("空（不分类）")).left().growX();
        empty.setChecked(node.category != null && node.category.isEmpty());
        empty.clicked(() -> {
            node.category = "";
            d.hide();
            rebuild();
        });
        list.add(empty).growX().height(46f).padBottom(3f).row();

        ScrollPane pane = new ScrollPane(list);
        pane.setFadeScrollBars(true);
        pane.setScrollingDisabled(true, false);
        d.cont.add(pane).width(Math.min(460f, uiWidth() - 80f)).height(400f).pad(8f).row();
        d.buttons.button("@back", Icon.left, d::hide).size(200f, 50f);
        d.closeOnBack();
        d.show();
    }

    private void buildRequirementType(Table target, CustomTechTrees.NodeData node, int type, String title, float width){
        target.add(new Label(title)).color(Pal.accent).left().padTop(6f).padBottom(1f).row();
        int count = 0;
        if(node.prereqs != null){
            for(CustomTechTrees.ReqData req : node.prereqs){
                if(req == null || req.type != type) continue;
                count++;
                final CustomTechTrees.ReqData current = req;
                UnlockableContent c = resolveRequirement(type, req.target);
                Table row = new Table();
                row.left();
                if(c != null) addIcon(row, c, 22f);
                else row.add(new Label("{hono}")).color(Color.lightGray).padRight(4f);

                Label name = new Label(c == null ? req.target : WorkshopContent.locName(c));
                name.setEllipsis(true);
                row.add(name).left().growX().minWidth(0f);

                CheckBox show = new CheckBox(" 显示");
                show.setChecked(req.hideText);
                show.changed(() -> current.hideText = show.isChecked());
                row.add(show).right().padLeft(4f);

                row.button("删除", Icon.cancel, () -> {
                    removeRequirement(node, current);
                    Core.app.post(this::rebuild);
                }).height(32f).padLeft(4f);
                target.add(row).growX().padTop(2f).padBottom(2f).row();
            }
        }
        if(count == 0){
            target.add(hint("尚未添加")).width(width).left().padLeft(6f).row();
        }
        target.button("添加需求", Icon.add, () -> showRequirementPicker(type, node))
            .height(36f).left().padTop(2f).padBottom(5f).row();
    }

    private void removeRequirement(CustomTechTrees.NodeData node, CustomTechTrees.ReqData req){
        if(node == null || node.prereqs == null || req == null) return;
        Seq<CustomTechTrees.ReqData> keep = new Seq<>();
        for(CustomTechTrees.ReqData r : node.prereqs){
            if(r != null && r != req) keep.add(r);
        }
        node.prereqs = keep.toArray(CustomTechTrees.ReqData.class);
        if(req.type == CustomTechTrees.REQ_TECH && req.target != null && req.target.equals(node.parent)){
            node.parent = "";
        }
    }

    private void buildCosts(Table target, CustomTechTrees.NodeData node, float width){
        int count = 0;
        if(node.costs != null){
            for(CustomTechTrees.CostData cost : node.costs){
                if(cost == null) continue;
                count++;
                final CustomTechTrees.CostData current = cost;
                Item item = content.item(cost.item);
                Table row = new Table();
                row.left();
                if(item != null) addIcon(row, item, 22f);
                else row.add(new Label("{hono}")).color(Color.lightGray).padRight(4f);

                Label name = new Label(item == null ? cost.item : WorkshopContent.locName(item));
                name.setEllipsis(true);
                row.add(name).left().growX().minWidth(0f);

                TextField amount = new TextField(String.valueOf(cost.amount));
                amount.setMaxLength(9);
                amount.changed(() -> {
                    try{
                        int v = Integer.parseInt(amount.getText().trim());
                        if(v > 0) current.amount = v;
                    }catch(Throwable ignored){
                    }
                });
                row.add(amount).width(84f).right().padLeft(4f);
                row.button("删除", Icon.cancel, () -> {
                    removeCost(node, current);
                    Core.app.post(this::rebuild);
                }).height(32f).padLeft(4f);
                target.add(row).growX().padTop(2f).padBottom(2f).row();
            }
        }
        if(count == 0) target.add(hint("尚未添加研究资源")).width(width).left().padLeft(6f).row();

        target.button("添加资源", Icon.add, () -> {
            Seq<UnlockableContent> candidates = new Seq<>();
            candidates.addAll(content.items());
            candidates.sort((a, b) -> a.localizedName.compareToIgnoreCase(b.localizedName));
            showIconPicker("选择研究资源", candidates, picked -> {
                if(!(picked instanceof Item item)) return;
                addOrUpdateCost(node, item);
                Core.app.post(this::rebuild);
            });
        }).height(36f).left().padTop(2f).padBottom(5f).row();
    }

    private void addOrUpdateCost(CustomTechTrees.NodeData node, Item item){
        if(node.costs == null) node.costs = new CustomTechTrees.CostData[0];
        for(CustomTechTrees.CostData cost : node.costs){
            if(cost != null && item.name.equals(cost.item)){
                cost.amount = Math.max(1, cost.amount);
                return;
            }
        }
        CustomTechTrees.CostData c = new CustomTechTrees.CostData();
        c.item = item.name;
        c.amount = 100;
        Seq<CustomTechTrees.CostData> list = new Seq<>();
        list.addAll(node.costs);
        list.add(c);
        node.costs = list.toArray(CustomTechTrees.CostData.class);
    }

    private void removeCost(CustomTechTrees.NodeData node, CustomTechTrees.CostData cost){
        if(node == null || node.costs == null || cost == null) return;
        Seq<CustomTechTrees.CostData> keep = new Seq<>();
        for(CustomTechTrees.CostData c : node.costs){
            if(c != null && c != cost) keep.add(c);
        }
        node.costs = keep.toArray(CustomTechTrees.CostData.class);
    }

    /* ------------------------------------------------------------------ */
    /* Requirement picker                                                 */
    /* ------------------------------------------------------------------ */

    private void showRequirementPicker(int type, CustomTechTrees.NodeData node){
        Seq<UnlockableContent> all = requirementCandidates(type);
        Seq<UnlockableContent> candidates = new Seq<>();
        for(UnlockableContent c : all){
            if(node != null && c.name.equals(node.content)) continue;
            candidates.add(c);
        }
        if(candidates.isEmpty()){
            ui.showInfoFade("没有可添加的前置需求");
            return;
        }
        String title = type == CustomTechTrees.REQ_MAP ? "选择地图前置需求"
            : type == CustomTechTrees.REQ_TECH ? "选择科技前置需求" : "选择物品前置需求";
        showIconPicker(title, candidates, picked -> {
            if(picked == null || node == null) return;
            if(node.prereqs == null) node.prereqs = new CustomTechTrees.ReqData[0];
            for(CustomTechTrees.ReqData r : node.prereqs){
                if(r != null && r.type == type && picked.name.equals(r.target)) return;
            }
            CustomTechTrees.ReqData r = new CustomTechTrees.ReqData();
            r.type = type;
            r.target = picked.name;
            r.hideText = false;
            Seq<CustomTechTrees.ReqData> list = new Seq<>();
            list.addAll(node.prereqs);
            list.add(r);
            node.prereqs = list.toArray(CustomTechTrees.ReqData.class);
            if(type == CustomTechTrees.REQ_TECH && (node.parent == null || node.parent.isEmpty())) node.parent = picked.name;
            Core.app.post(this::rebuild);
        });
    }

    private Seq<UnlockableContent> requirementCandidates(int type){
        Seq<UnlockableContent> out = new Seq<>();
        ObjectSet<String> seen = new ObjectSet<>();
        for(TechNode root : CustomTechTrees.allKnownRoots()){
            root.each(node -> {
                UnlockableContent c = node.content;
                if(matchesType(type, c) && seen.add(c.name)) out.add(c);
            });
        }
        for(CustomTechTrees.NodeData n : nodes.values()){
            UnlockableContent c = resolveRequirement(type, n.content);
            if(c != null && seen.add(c.name)) out.add(c);
        }
        out.sort((a, b) -> a.localizedName.compareToIgnoreCase(b.localizedName));
        return out;
    }

    private static boolean matchesType(int type, UnlockableContent c){
        if(c == null) return false;
        if(type == CustomTechTrees.REQ_MAP) return c instanceof SectorPreset;
        if(type == CustomTechTrees.REQ_TECH) return c instanceof Block || c instanceof UnitType;
        if(type == CustomTechTrees.REQ_ITEM) return c instanceof Item;
        return false;
    }

    private static @Nullable UnlockableContent resolveRequirement(int type, String name){
        if(name == null || name.isEmpty()) return null;
        if(type == CustomTechTrees.REQ_MAP) return content.sector(name);
        if(type == CustomTechTrees.REQ_TECH){
            Content c = content.byName(name);
            return c instanceof Block || c instanceof UnitType ? (UnlockableContent)c : null;
        }
        if(type == CustomTechTrees.REQ_ITEM) return content.item(name);
        return null;
    }

    /** Icon-grid picker with selected-name label, cancel and confirm buttons. */
    private void showIconPicker(String title, Seq<UnlockableContent> candidates, Cons<UnlockableContent> onPick){
        BaseDialog d = new BaseDialog(title);
        d.setFillParent(true);
        d.background(Styles.black6);
        d.cont.background(Styles.black6);
        float width = Math.min(860f, Math.max(300f, Core.graphics.getWidth() / Scl.scl(1f) - 44f));
        d.cont.add(hint("点击图标选择；没有贴图的项目显示为 {hono}。")).width(width).left().pad(8f, 10f, 4f, 10f).row();

        Object[] picked = {null};
        Label selectedLabel = new Label("未选择");
        selectedLabel.setColor(Pal.accent);

        Table grid = new Table();
        grid.top().left();
        ButtonGroup<Button> group = new ButtonGroup<>();
        group.setMinCheckCount(0);
        group.setMaxCheckCount(1);
        float paneW = Math.max(240f, width - 24f);
        int cols = Math.max(4, Math.min(10, (int)(paneW / 64f)));
        float cellW = Math.max(46f, (paneW - cols * 4f) / cols);
        int col = 0;
        for(UnlockableContent c : candidates){
            Button b = new Button(Styles.flatTogglet);
            if(hasIcon(c)){
                try{
                    Image img = new Image(new TextureRegionDrawable(c.uiIcon));
                    img.setScaling(Scaling.fit);
                    b.add(img).size(36f);
                }catch(Throwable ignored){
                    b.add(new Label("{hono}")).color(Color.lightGray);
                }
            }else{
                b.add(new Label("{hono}")).color(Color.lightGray);
            }
            b.clicked(() -> {
                picked[0] = c;
                selectedLabel.setText(WorkshopContent.locName(c));
            });
            group.add(b);
            grid.add(b).width(cellW).height(54f).pad(2f);
            if(++col >= cols){
                col = 0;
                grid.row();
            }
        }

        ScrollPane pane = new ScrollPane(grid);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        float paneH = Math.min(380f, Math.max(130f, Core.graphics.getHeight() / Scl.scl(1f) - 260f));
        d.cont.add(pane).width(width).height(paneH).pad(4f, 10f, 4f, 10f).row();
        d.cont.add(selectedLabel).width(width).left().pad(4f, 12f, 8f, 12f).row();

        d.buttons.button("取消", Icon.cancel, d::hide).size(160f, 48f).padRight(8f);
        d.buttons.button("确定", Icon.ok, () -> {
            if(picked[0] == null){
                ui.showInfoFade("请先选择一个项目");
                return;
            }
            UnlockableContent c = (UnlockableContent)picked[0];
            d.hide();
            onPick.get(c);
        }).size(160f, 48f);
        d.show();
    }

    /* ------------------------------------------------------------------ */
    /* Content helpers                                                    */
    /* ------------------------------------------------------------------ */

    private Seq<UnlockableContent> techCandidates(String cat){
        Seq<UnlockableContent> out = new Seq<>();
        if(CAT_ITEM.equals(cat)){
            out.addAll(content.items());
        }else if(CAT_BLOCK.equals(cat)){
            for(Block b : content.blocks()){
                //Environment walls/floors/props are not regular player
                //buildings; expose them under the "other / MOD" category.
                if(!isEnvironmentTech(b)) out.add(b);
            }
        }else if(CAT_UNIT.equals(cat)){
            out.addAll(content.units());
        }else if(CAT_MAP.equals(cat)){
            out.addAll(content.sectors());
        }else if(CAT_MOD.equals(cat)){
            //Other uncategorized / MOD-specific content types (liquids,
            //status effects, weathers, ...) that can carry a tech node.
            Seq<UnlockableContent> others = new Seq<>();
            content.each(c -> {
                if(c instanceof UnlockableContent u && !u.removed
                    && (isEnvironmentTech(u) || (!(u instanceof Item) && !(u instanceof Block)
                    && !(u instanceof UnitType) && !(u instanceof SectorPreset) && !(u instanceof Planet)))){
                    others.add(u);
                }
            });
            out.addAll(others);
        }
        Seq<UnlockableContent> alive = new Seq<>();
        for(UnlockableContent c : out){
            if(c != null && !c.removed) alive.add(c);
        }
        out = alive;
        out.sort((a, b) -> a.localizedName.compareToIgnoreCase(b.localizedName));
        return out;
    }

    private static boolean isEnvironmentTech(UnlockableContent c){
        return c instanceof Floor || c instanceof Prop;
    }

    private static String categoryName(@Nullable String cat){
        if(CAT_ITEM.equals(cat)) return "物品";
        if(CAT_BLOCK.equals(cat)) return "建筑";
        if(CAT_UNIT.equals(cat)) return "兵种";
        if(CAT_MAP.equals(cat)) return "地图";
        if(CAT_MOD.equals(cat)) return "其他无标识科技 / MOD 特有类别科技";
        return "未选择";
    }

    private static String sourceName(UnlockableContent c){
        try{
            if(c.minfo == null || c.minfo.mod == null) return "原版";
            if(c.minfo.mod.meta != null && c.minfo.mod.meta.displayName != null) return String.valueOf(c.minfo.mod.meta.displayName);
            return c.minfo.mod.name;
        }catch(Throwable t){
            return "未知来源";
        }
    }

    private static boolean hasIcon(UnlockableContent c){
        return c != null && c.uiIcon != null;
    }

    private static void addIcon(Table row, UnlockableContent c, float size){
        if(hasIcon(c)){
            try{
                Image img = new Image(new TextureRegionDrawable(c.uiIcon));
                img.setScaling(Scaling.fit);
                row.add(img).size(size).padRight(5f);
                return;
            }catch(Throwable ignored){
            }
        }
        row.add(new Label("{hono}")).color(Color.lightGray).padRight(5f);
    }

    /* ------------------------------------------------------------------ */
    /* Save                                                               */
    /* ------------------------------------------------------------------ */

    private void saveAndClose(){
        CustomTechTrees.Data data = new CustomTechTrees.Data();
        data.planet = planet.name;
        data.customized = true;
        Seq<CustomTechTrees.NodeData> list = nodes.values().toSeq();
        list.sort((a, b) -> a.content.compareTo(b.content));
        data.nodes = list.toArray(CustomTechTrees.NodeData.class);
        CustomTechTrees.save(planet, data);
        //Also apply explicitly here: the node may be a reference / not rebuilt
        //immediately, and the category choice must be reflected in the HUD
        //build bar as soon as the dialog is confirmed.
        for(CustomTechTrees.NodeData n : data.nodes){
            if(n == null || n.category == null || n.category.isEmpty()) continue;
            Content c = content.byName(n.content);
            if(c instanceof Block b){
                Category chosen = WorkshopContent.gameCategoryForKey(n.category);
                if(chosen != null) b.category = chosen;
            }
        }

        //Keep the legacy custom-planet build filter in sync with the edited tree.
        PlanetForgeMod.PlanetData pd = PlanetForgeMod.planetDataById.get(planet.name);
        if(pd != null){
            Seq<String> names = new Seq<>();
            for(CustomTechTrees.NodeData n : data.nodes){
                if(n == null || !n.inTree) continue;
                Content c = content.byName(n.content);
                if(c instanceof Block b && !names.contains(b.name)) names.add(b.name);
                if(c instanceof UnitType u2 && !names.contains(u2.name)) names.add(u2.name);
            }
            if(pd.tech == null) pd.tech = new PlanetForgeMod.TechConfig();
            pd.tech.customized = true;
            pd.tech.all = false;
            pd.tech.selected = names.toArray(String.class);
            PlanetForgeMod.applyTechFilter(planet, pd.tech);
            PlanetForgeMod.savePlanets();
        }

        Planet rulesPlanet = state.rules.planet;
        if(state.isGame() && rulesPlanet == planet){
            state.rules.planet = Planets.sun;
            Core.app.post(() -> state.rules.planet = rulesPlanet);
        }

        hide();
        ui.showInfoFade("自定义科技树已保存");
    }
}
