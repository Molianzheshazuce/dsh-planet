package dsh.planetforge;

import arc.*;
import arc.func.*;
import arc.files.Fi;
import arc.graphics.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.content.*;
import mindustry.content.TechTree.TechNode;
import mindustry.ctype.*;
import mindustry.gen.*;
import mindustry.game.*;
import mindustry.game.EventType.ResizeEvent;
import mindustry.graphics.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import mindustry.world.Block;
import mindustry.world.blocks.storage.CoreBlock;
import mindustry.world.meta.BuildVisibility;

import static mindustry.Vars.*;
import static dsh.planetforge.PlanetForgeMod.*;

/**
 * Main planet customization dialog.
 *
 * The left side is a real geometric projection of the planet's sector grid; the right
 * side manages one sector at a time.  The same dialog is opened from the map-selection
 * screen, so it can bind existing maps without requiring the editor to be open.
 */
public class PlanetMapDialog extends BaseDialog{
    private int selected;
    private PlanetGlobe globe;
    private Table info;
    /** 0 = sectors, 1 = appearance, 2 = planet list, 3 = add planet, 4 = tech. */
    private int mode;
    private TechConfig techDraft;
    private boolean numericView = Core.settings.getBool("dsh-planet-numeric-view", false);
    private int safeLeft, safeTop, safeRight, safeBottom;
    private float lastDialogW = -1f, lastDialogH = -1f;
    private boolean lastPortrait;
    /** Settings-page scroll area; used to find free screen space for the floating picker. */
    private @Nullable ScrollPane settingsScroll;
    /** Surface-editor references used to place the picker in empty space. */
    private @Nullable Element surfaceCanvasHost;
    private @Nullable Element surfaceCanvasFrame;
    private @Nullable Element surfaceToolsCard;
    private @Nullable Element surfaceToolsHost;
    private @Nullable ColorPickerPanel floatingPicker;
    private @Nullable Table floatingPickerFrame;
    private @Nullable SurfaceCanvas surfaceCanvas;
    private boolean surfacePreviewed;
    private @Nullable PlanetForgeMod.PlanetConfig surfaceOriginal;
    /** Unsaved pixels of the surface editor, kept across rebuilds/rotations. */
    private @Nullable byte[] surfaceDraft;
    private int surfaceDraftW = 512, surfaceDraftH = 256;
    private boolean surfaceSessionActive;
    private int surfaceTool = SurfaceCanvas.BRUSH;
    private float surfaceRadius = 8f;
    private @Nullable PlanetForgeMod.SectorRule sectorRuleDraft;
    /** >0 while a color picker is open; window resizes are deferred until it closes. */
    private int pickerDepth;
    private boolean pendingRebuild;
    private final Runnable languageListener = this::onLanguageChanged;

    public PlanetMapDialog(){
        super("星球自定义");
        setFillParent(true);
        background(Styles.black8);

        //Display cutout / notch safe area (pixels -> UI units).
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
        if(Core.app.isAndroid()){
            //Even without a reported cutout, keep the title below the status bar.
            safeTop = Math.max(safeTop, 24);
        }
        applySafeInsets();
        cont.background(Styles.black8);
        Events.on(ResizeEvent.class, e -> {
            if(getScene() == null || isTextInputActive()) return;
            if(pickerDepth > 0 || floatingPicker != null){
                pendingRebuild = true;
                return;
            }
            updateSafeInsets();
            float w = uiWidth();
            float h = uiHeight();
            boolean portrait = w < h;
            //The soft keyboard changes only the height. Rebuilding for that
            //clears every TextField, which makes typing jump back/reset.
            boolean orientationChanged = portrait != lastPortrait;
            //Only rebuild on width or orientation changes. Height-only changes come
            //from the soft keyboard / in-game keypad / file picker and must not reset
            //the form or throw away an in-progress drawing.
            boolean sizeChanged = lastDialogW < 0f || Math.abs(w - lastDialogW) > 24f;
            if(orientationChanged || sizeChanged){
                lastDialogW = w;
                lastDialogH = h;
                lastPortrait = portrait;
                applySafeInsets();
                Core.app.post(() -> {
                    if(getScene() != null) rebuild();
                });
            }
        });
        lastDialogW = uiWidth();
        lastDialogH = uiHeight();
        lastPortrait = lastDialogW < lastDialogH;
        selected = PlanetForgeMod.planet.startSector;
        rebuild();
        LanguageManager.addChangeListener(languageListener);

        addListener(new InputListener(){
            @Override
            public boolean keyDown(InputEvent event, KeyCode key){
                //PC ESC and Android system back both behave like the on-screen
                //"返回" button: leave the current sub-page, then close the dialog.
                if(key == KeyCode.escape || key == KeyCode.back){
                    if(floatingPicker != null){
                        closeFloatingPicker();
                        return true;
                    }
                    if(mode != 0){
                        if(mode == 6) restoreSurfacePreview();
                        mode = mode == 6 ? 1 : 0;
                        rebuild();
                    }else{
                        hide();
                    }
                    return true;
                }

                if(mode != 0 || globe == null) return false;

                int dx = 0, dy = 0;
                if(key == KeyCode.left || key == KeyCode.numpad4) dx = -1;
                else if(key == KeyCode.right || key == KeyCode.numpad6) dx = 1;
                else if(key == KeyCode.up || key == KeyCode.numpad8) dy = 1;
                else if(key == KeyCode.down || key == KeyCode.numpad2) dy = -1;
                else return false;

                globe.moveSelection(dx, dy);
                selected = globe.selected;
                rebuildInfo();
                return true;
            }
        });
    }

    @Override
    public void hide(){
        LanguageManager.removeChangeListener(languageListener);
        sectorRuleDraft = null;
        closeFloatingPicker();
        disposeSurfaceCanvas();
        if(globe != null){
            globe.dispose();
            globe = null;
        }
        restoreSurfacePreview();
        super.hide();
    }

    private void onLanguageChanged(){
        if(getScene() == null) return;
        if(pickerDepth > 0 || floatingPicker != null){
            pendingRebuild = true;
            return;
        }
        rebuild();
    }

    /* ------------------------------------------------------------------ */
    /* Responsive helpers                                                 */
    /* ------------------------------------------------------------------ */

    /** Narrow phones / small windows: shrink labels and stack page actions. */
    private boolean compact(){
        return uiWidth() < 640f;
    }

    /** Landscape layout without depending on a large absolute height (phones often
     *  report a small scene height because of Scl scaling). */
    private boolean landscapeScreen(){
        return uiWidth() >= uiHeight() * 1.12f;
    }

    /** Side-by-side layouts need landscape shape plus a usable minimum size. */
    private boolean sideBySide(){
        return landscapeScreen() && uiWidth() >= 720f && uiHeight() >= 320f;
    }

    private float actionWidth(float base){
        return compact() ? Math.min(base, 92f) : base;
    }

    private String shortLabel(String full, String shortText){
        return compact() ? shortText : full;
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

    /** Applies display-cutout safe area to the dialog body and title. */
    private void applySafeInsets(){
        cont.margin(10f + safeLeft, 10f, 10f + safeRight, 10f + safeBottom);
        if(safeTop > 0) titleTable.marginTop(safeTop);
    }

    /* ------------------------------------------------------------------ */
    /* Shared UI pieces                                                   */
    /* ------------------------------------------------------------------ */

    /** Standard page header: accent bar, title, optional subtitle and right-side actions. */
    private void addHeader(String title, String subtitle, @Nullable Table actions){
        Table header = new Table();
        header.left();
        header.margin(2f, 0f, 2f, 0f);

        Image bar = new Image(Tex.whiteui);
        bar.setColor(Pal.accent);
        header.add(bar).width(4f).growY().padRight(9f);

        Table titles = new Table();
        titles.left();
        Label titleLabel = new Label(title);
        titleLabel.setColor(Color.white);
        try{
            titleLabel.setFontScale(1.12f);
        }catch(Throwable ignored){
        }
        titles.add(titleLabel).left().row();
        if(subtitle != null && !subtitle.isEmpty()){
            //Never let a long hint push the header actions off screen.
            boolean stacked = uiWidth() < 900f;
            int maxChars = (int)Math.max(12f, (uiWidth() - (stacked ? 120f : 520f)) / 9f);
            String text = subtitle;
            if(text.length() > maxChars) text = text.substring(0, Math.max(1, maxChars - 1)) + "…";
            Label sub = new Label(text);
            sub.setColor(Color.lightGray);
            try{
                sub.setFontScale(0.86f);
            }catch(Throwable ignored){
            }
            titles.add(sub).left().padTop(1f).row();
        }

        header.add(titles).left().growX().expandX();
        if(actions != null){
            //Wide windows keep the actions on the title row; narrow ones get a
            //second row so the title is never pushed off screen.
            if(!compact() && uiWidth() >= 900f){
                header.add(actions).right().padLeft(10f);
            }else{
                header.row();
                header.add().width(4f).padRight(9f);
                Table actionsRow = new Table();
                actionsRow.right();
                if(uiWidth() < 520f){
                    ScrollPane actionPane = new ScrollPane(actions);
                    actionPane.setFadeScrollBars(false);
                    actionPane.setScrollingDisabled(false, true);
                    actionsRow.add(actionPane).height(46f).growX();
                }else{
                    actionsRow.add(actions).right();
                }
                header.add(actionsRow).right().growX().padTop(5f);
            }
        }

        cont.add(header).growX().pad(10f, 10f, 7f, 10f).row();

        Image line = new Image(Tex.whiteui);
        line.setColor(1f, 1f, 1f, 0.14f);
        cont.add(line).growX().height(1f).pad(0f, 10f, 7f, 10f).row();
    }

    /** A dark rounded card used for every settings / tool group. */
    private Table card(){
        Table table = new Table(Styles.grayPanelDark);
        table.top().left();
        table.margin(11f);
        return table;
    }

    private void sectionTitle(Table table, String text){
        Label label = new Label(text);
        label.setColor(Pal.accent);
        table.add(label).left().padBottom(5f).row();
        Image line = new Image(Tex.whiteui);
        line.setColor(1f, 1f, 1f, 0.10f);
        table.add(line).growX().height(1f).padBottom(7f).row();
    }

    private Label hintLabel(String text){
        Label label = new Label(text);
        label.setColor(Color.lightGray);
        try{
            label.setFontScale(0.88f);
        }catch(Throwable ignored){
        }
        return label;
    }

    private void addSliderRow(Table table, String label, float min, float max, float step,
                              float initial, String suffix, int decimals, Floatc onChange){
        Label value = new Label(fmtValue(initial, suffix, decimals));
        value.setColor(Color.white);

        Slider slider = new Slider(min, max, step, false);
        slider.setValue(Mathf.clamp(initial, min, max));
        slider.moved(v -> {
            value.setText(fmtValue(v, suffix, decimals));
            onChange.get(v);
        });

        table.add(label).left().padTop(2f).row();
        Table row = new Table();
        row.add(slider).growX().height(30f).padRight(8f);
        row.add(value).width(58f).right().padRight(2f);
        table.add(row).growX().padBottom(4f).row();
    }

    private static String fmtValue(float value, String suffix, int decimals){
        String text = decimals <= 0 ? String.valueOf(Math.round(value))
            : String.format(java.util.Locale.ROOT, "%." + decimals + "f", value);
        return suffix == null || suffix.isEmpty() ? text : text + suffix;
    }

    public void rebuild(){
        closeFloatingPicker();
        surfaceCanvasHost = null;
        surfaceCanvasFrame = null;
        surfaceToolsCard = null;
        surfaceToolsHost = null;
        if(surfaceCanvas != null){
            surfaceDraft = surfaceCanvas.dataRgb();
            surfaceDraftW = surfaceCanvas.width();
            surfaceDraftH = surfaceCanvas.height();
        }
        disposeSurfaceCanvas();
        if(globe != null){
            globe.dispose();
            globe = null;
        }
        settingsScroll = null;

        cont.clear();
        buttons.clear();

        if(mode == 1){
            buildSettings();
            return;
        }
        if(mode == 2){
            buildPlanetList();
            return;
        }
        if(mode == 3){
            buildAddPlanet();
            return;
        }
        if(mode == 4){
            buildTech();
            return;
        }
        if(mode == 5){
            buildCopyPlanet();
            return;
        }
        if(mode == 6){
            buildSurfaceEditor();
            return;
        }
        if(mode == 7){
            buildSectorRules();
            return;
        }

        cont.top().left();

        float availW = uiWidth();
        float availH = uiHeight();
        //Follow the actual window aspect and Mindustry's Scl scaling; do not force
        //an orientation on Android or any other platform.
        boolean portrait = availW < availH;

        Table headerActions = new Table();
        if(!portrait){
            headerActions.button(shortLabel(numericView ? "数字视图" : "星球视图", "视图"), Icon.map, () -> {
                numericView = !numericView;
                Core.settings.put("dsh-planet-numeric-view", numericView);
                rebuild();
            }).size(actionWidth(150f), 40f).padRight(6f);
        }
        headerActions.button(shortLabel("星球列表", "列表"), Icon.planet, () -> {
            mode = 2;
            rebuild();
        }).size(actionWidth(150f), 40f).padRight(6f);
        headerActions.button("返回", Icon.left, this::hide).size(actionWidth(130f), 40f);

        String hint = (numericView || portrait) ? "数字视图 · 点击编号选择区块" : "拖动旋转 · 点击区块";
        hint += " · " + PlanetForgeMod.planet.sectors.size + " 格 · 已添加 " + PlanetForgeMod.bindings.size;
        addHeader(PlanetForgeMod.planet.localizedName, hint, headerActions);

        info = new Table();
        info.top().left();
        ScrollPane infoPane = new ScrollPane(info);
        infoPane.setFadeScrollBars(false);
        infoPane.setScrollingDisabled(true, false);

        Table globeHost = new Table();
        globeHost.top().left();
        //Portrait windows use the number grid: it stays usable at any size and
        //avoids squeezing the planet next to the sector card.
        boolean useGrid = numericView || portrait;
        if(useGrid){
            globe = null;
            globeHost.add(buildNumericGrid()).grow();
        }else{
            globe = new PlanetGlobe(selected, () -> {
                selected = globe.selected;
                rebuildInfo();
            });
            globeHost.add(globe).grow();
        }

        Table body = new Table();
        body.top().left();
        if(portrait){
            //Portrait phones/windows: planet on top, scrollable sector card below.
            float globeH = Mathf.clamp(availH * 0.42f, 150f, 420f);
            body.add(globeHost).growX().height(globeH).row();
            Table infoCard = card();
            infoCard.add(infoPane).grow();
            body.add(infoCard).growX().growY().padTop(6f);
        }else{
            //Landscape: keep both panes side by side, but never let the info card
            //take more than 42% of a narrow window.
            float infoW = Mathf.clamp(availW * 0.31f, 250f, 380f);
            if(availW < 1000f) infoW = Mathf.clamp(availW * 0.42f, 230f, 340f);
            body.add(globeHost).grow().minWidth(240f);
            Table infoCard = card();
            infoCard.add(infoPane).grow();
            body.add(infoCard).width(infoW).growY().padLeft(8f);
        }

        cont.add(body).grow().pad(0f, 10f, 8f, 10f).row();

        rebuildInfo();
    }

    private void rebuildInfo(){
        info.clear();
        info.top().left();
        info.defaults().left();

        if(selected < 0 || selected >= PlanetForgeMod.planet.sectors.size){
            info.add("点击左侧星球上的区块。").wrap().left();
            return;
        }

        Sector sector = PlanetForgeMod.planet.sectors.get(selected);
        PlanetForgeMod.SectorBinding binding = PlanetForgeMod.bindings.get(selected);

        Table head = new Table();
        head.left();
        Label index = new Label("区块 #" + selected);
        index.setColor(Color.white);
        try{
            index.setFontScale(1.05f);
        }catch(Throwable ignored){
        }
        head.add(index).left().padRight(10f);

        Label state = new Label(binding == null ? "未添加" : "已添加");
        state.setColor(binding == null ? Color.gray : Color.valueOf("5fd18f"));
        head.add(state).left();
        if(PlanetForgeMod.planet.startSector == selected){
            Label start = new Label("★ 出生区块");
            start.setColor(Pal.accent);
            head.add(start).left().padLeft(10f);
        }
        info.add(head).growX().padBottom(8f).row();

        if(binding != null){
            info.add("地图：" + binding.name).wrap().left().row();
            info.add("文件：" + binding.mapFile).color(Color.lightGray).wrap().left().row();
            info.add("尺寸：" + binding.size + " x " + binding.size).color(Color.lightGray).left().row();
            if(sector.save != null){
                info.add("已有存档，重新绑定前请备份。").color(Pal.remove).wrap().left().row();
            }
        }else{
            info.add("从地图列表选择一张地图绑定到此区块。").color(Color.lightGray).wrap().left().row();
            info.add("地图应为正方形，并包含默认队伍的核心。").color(Color.gray).wrap().left().row();
        }

        info.add().height(8f).row();
        sectionTitle(info, "区块名称");

        TextField name = new TextField(binding == null ? ("区块 " + selected) : binding.name);
        name.setMaxLength(32);
        info.add(name).growX().height(38f).row();

        info.add().height(8f).row();
        sectionTitle(info, "地图操作");

        if(ui.editor.isShown()){
            info.button("写入当前地图", Icon.save, () -> PlanetForgeMod.bindCurrentMap(selected, name.getText(), this))
                .growX().height(42f).padTop(5f).row();
        }

        info.button("选择地图绑定", Icon.map, () -> PlanetForgeMod.showMapPicker(selected, name.getText(), this))
            .growX().height(42f).padTop(ui.editor.isShown() ? 4f : 5f).row();

        Table mapRow = new Table();
        mapRow.button("打开地图", Icon.right, () -> {
            hide();
            PlanetForgeMod.openSectorMap(selected);
        }).growX().height(42f).disabled(binding == null).padRight(4f);
        mapRow.button("解除绑定", Icon.trash, () -> PlanetForgeMod.unbindSector(selected, this))
            .growX().height(42f).disabled(binding == null);
        info.add(mapRow).growX().padTop(4f).row();

        info.button("设为出生区块", Icon.planet, () -> {
            PlanetForgeMod.setStartSector(selected);
            rebuildInfo();
            ui.showInfoFade("出生区块已设为 #" + selected);
        }).growX().height(42f).padTop(4f).disabled(binding == null).row();

        info.button("区块规则设置", Icon.settings, () -> {
            sectorRuleDraft = PlanetForgeMod.currentSectorRule(selected);
            mode = 7;
            rebuild();
        }).growX().height(42f).padTop(4f).row();

        info.add().height(8f).row();
        sectionTitle(info, "星球配置");

        Table configRow = new Table();
        configRow.button("科技选择", Icon.tree, () -> {
            techDraft = activeData == null ? new TechConfig() : activeData.tech.copy();
            mode = 4;
            rebuild();
        }).growX().height(42f).padRight(4f);
        configRow.button("星球设置", Icon.settings, () -> {
            mode = 1;
            rebuild();
        }).growX().height(42f);
        info.add(configRow).growX().row();

        info.button("地表绘制", Icon.edit, () -> {
            mode = 6;
            rebuild();
        }).growX().height(42f).padTop(4f).row();

        Table ioRow = new Table();
        ioRow.button("导出星球", Icon.export, this::exportPlanetFile)
            .growX().height(42f).padRight(4f).disabled(activeData == null);
        ioRow.button("导入星球", Icon.upload, this::importPlanetFile)
            .growX().height(42f);
        info.add(ioRow).growX().padTop(4f).row();
    }

    private void exportPlanetFile(){
        PlanetForgeMod.syncActiveData();
        final PlanetForgeMod.PlanetData data = PlanetForgeMod.activeData;
        if(data == null){
            ui.showInfoFade("没有可导出的星球。");
            return;
        }

        BaseDialog dialog = new BaseDialog("导出星球");
        dialog.cont.background(Styles.black8);
        dialog.cont.add("选择导出格式").color(Color.lightGray).pad(10f).row();
        dialog.cont.button("DSH 单文件（.json，含区块规则与地图）", Icon.save, () -> {
            dialog.hide();
            exportSingleFile(data);
        }).growX().height(48f).pad(4f).row();
        dialog.cont.button("JSON 框架文件夹（planet.json + maps + 纹理）", Icon.folder, () -> {
            dialog.hide();
            exportModFolder(data);
        }).growX().height(48f).pad(4f).row();
        dialog.cont.button("取消", Icon.left, dialog::hide).width(160f).height(42f).padTop(8f);
        dialog.show();
    }

    private void exportSingleFile(PlanetForgeMod.PlanetData data){
        final String json;
        try{
            json = PlanetIO.exportJson(data);
        }catch(Throwable t){
            Log.err("[dsh-planet] export failed", t);
            ui.showErrorMessage("导出失败：" + Strings.getFinalMessage(t));
            return;
        }
        if(json == null){
            ui.showErrorMessage("导出失败：无法读取星球数据。");
            return;
        }

        String name = PlanetIO.exportFileName(data);
        FileChooser.export(name, "json", file -> {
            try{
                file.writeString(json);
                Core.app.post(() -> ui.showInfoFade("已导出星球：" + data.config.name, 8f));
            }catch(Throwable t){
                Log.err("[dsh-planet] export write failed", t);
                Core.app.post(() -> ui.showErrorMessage("导出失败：" + Strings.getFinalMessage(t)));
            }
        });
        ui.showInfoFade("请选择保存位置…", 5f);
    }

    private void exportModFolder(PlanetForgeMod.PlanetData data){
        BaseDialog dialog = new BaseDialog("导出 JSON 框架文件夹");
        dialog.cont.background(Styles.black8);
        dialog.cont.add("选择导出位置").color(Color.lightGray).pad(10f).row();
        dialog.cont.button("保存到应用目录（saves/exports）", Icon.save, () -> {
            dialog.hide();
            exportModFolderToApp(data);
        }).growX().height(46f).pad(4f).row();
        if(Core.app.isDesktop()){
            dialog.cont.add("将在所选文件夹内创建 <星球id>-json 文件夹（仅 JSON / 纹理 / 地图数据，不生成 MOD）。").color(Color.lightGray)
                .wrap().width(Math.min(760f, uiWidth() - 60f)).padTop(4f).row();
            dialog.cont.button("选择其他文件夹…", Icon.folder, () -> {
                dialog.hide();
                chooseDesktopFolder(data);
            }).growX().height(46f).pad(4f).row();
        }else{
            dialog.cont.add("Android 无 root 时无法访问应用数据目录；如需保存到其他位置，请使用「DSH 单文件」导出。")
                .color(Color.lightGray).wrap().width(Math.min(760f, uiWidth() - 60f)).padTop(4f).row();
        }
        dialog.cont.button("取消", Icon.left, dialog::hide).width(160f).height(42f).padTop(8f);
        dialog.show();
    }

    private void exportModFolderToApp(PlanetForgeMod.PlanetData data){
        PlanetModExport.Result result;
        try{
            result = PlanetModExport.export(data);
        }catch(Throwable t){
            Log.err("[dsh-planet] mod folder export failed", t);
            ui.showErrorMessage("导出失败：" + Strings.getFinalMessage(t));
            return;
        }
        if(!result.ok){
            ui.showErrorMessage("导出失败：" + (result.error == null ? "未知错误" : result.error));
            return;
        }
        for(String warning : result.warnings){
            Log.warn("[dsh-planet] @", warning);
        }
        showModExportResult(result);
    }

    private void exportModFolderTo(PlanetForgeMod.PlanetData data, Fi parent){
        PlanetModExport.Result result;
        try{
            result = PlanetModExport.exportTo(data, parent);
        }catch(Throwable t){
            Log.err("[dsh-planet] mod folder export failed", t);
            ui.showErrorMessage("导出失败：" + Strings.getFinalMessage(t));
            return;
        }
        if(!result.ok){
            ui.showErrorMessage("导出失败：" + (result.error == null ? "未知错误" : result.error));
            return;
        }
        for(String warning : result.warnings){
            Log.warn("[dsh-planet] @", warning);
        }
        showModExportResult(result);
    }

    private void chooseDesktopFolder(PlanetForgeMod.PlanetData data){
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
        BaseDialog dialog = new BaseDialog("选择导出文件夹");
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
            Fi target;
            try{
                target = Core.files.absolute(path);
            }catch(Throwable t){
                ui.showInfoFade("路径无效");
                return;
            }
            if(!target.exists() || !target.isDirectory()){
                ui.showInfoFade("找不到文件夹：" + path);
                return;
            }
            current[0] = target;
            refresh[0].run();
        };

        pathRow.button("前往", Icon.right, go).height(38f);
        dialog.cont.add(pathRow).width(w).pad(4f).row();
        dialog.cont.add(pane).size(w, Math.max(160f, Math.min(420f, uiHeight() - 300f))).pad(6f).row();
        dialog.cont.add("将在所选文件夹内创建 <星球id>-json 文件夹（仅 JSON / 纹理 / 地图数据，不生成 MOD）。").color(Color.lightGray)
            .wrap().width(w).padTop(2f).row();

        Table actions = new Table();
        actions.button("选择当前文件夹", Icon.ok, () -> {
            dialog.hide();
            Core.app.post(() -> exportModFolderTo(data, current[0]));
        }).size(220f, 44f).padRight(6f);
        actions.button("取消", Icon.left, dialog::hide).size(120f, 44f);
        dialog.cont.add(actions).padTop(8f).row();

        refresh[0].run();
        dialog.show();
    }

    private void showModExportResult(PlanetModExport.Result result){
        BaseDialog dialog = new BaseDialog("已导出 JSON 框架文件夹");
        dialog.cont.background(Styles.black8);
        dialog.cont.add("已生成可编辑的 JSON / 纹理 / 地图数据文件夹：").color(Color.lightGray).pad(10f).row();
        Label path = new Label(result.folder.absolutePath());
        path.setWrap(true);
        path.setAlignment(Align.center);
        path.setColor(Pal.accent);
        dialog.cont.add(path).width(Math.min(760f, uiWidth() - 60f)).pad(6f).row();
        String note = "这是作者编辑/编译用的 JSON 框架，不会自动生成 mod.hjson 或压缩成 MOD。";
        if(result.warnings.size > 0) note += "\n" + result.warnings.toString("\n");
        dialog.cont.add(note).color(Color.lightGray).wrap().width(Math.min(760f, uiWidth() - 60f)).pad(6f).row();

        Table actions = new Table();
        if(!Core.app.isAndroid()){
            actions.button("打开文件夹", Icon.folder, () -> {
                if(!Core.app.openFolder(result.folder.absolutePath())){
                    ui.showInfoFade("无法打开文件夹，请手动复制路径。");
                }
            }).size(160f, 44f).padRight(6f);
        }
        actions.button("复制路径", Icon.copy, () -> {
            Core.app.setClipboardText(result.folder.absolutePath());
            ui.showInfoFade("路径已复制");
        }).size(150f, 44f).padRight(6f);
        actions.button("关闭", Icon.ok, dialog::hide).size(120f, 44f);
        dialog.cont.add(actions).padTop(10f).row();
        dialog.show();
    }

    private void importPlanetFile(){
        FileChooser.open("json").title("导入自定义星球").submit(file -> Core.app.post(() -> {
            final String text;
            try{
                text = file.readString();
            }catch(Throwable t){
                ui.showErrorMessage("读取失败：" + Strings.getFinalMessage(t));
                return;
            }

            PlanetIO.ImportResult result;
            try{
                result = PlanetIO.importJson(text);
            }catch(Throwable t){
                Log.err("[dsh-planet] import failed", t);
                ui.showErrorMessage("导入失败：" + Strings.getFinalMessage(t));
                return;
            }
            if(!result.ok){
                ui.showErrorMessage("导入失败：" + (result.error == null ? "未知错误" : result.error));
                return;
            }

            selected = result.planet.startSector;
            mode = 0;
            rebuild();

            String message = "已导入星球：" + result.planet.localizedName;
            if(result.warnings.size > 0){
                ui.showInfo(message + "\n\n" + result.warnings.toString("\n"));
            }else{
                ui.showInfoFade(message, 8f);
            }
        }));
    }

    private void buildSectorRules(){
        final PlanetForgeMod.SectorRule draft = sectorRuleDraft == null
            ? PlanetForgeMod.currentSectorRule(selected) : sectorRuleDraft;
        sectorRuleDraft = draft;
        final int cell = selected;
        PlanetForgeMod.SectorBinding binding = PlanetForgeMod.bindings.get(cell);

        //Attack mode needs a real enemy core in the bound map (same as vanilla
        //enemy-base sectors); otherwise the button is disabled and greyed out.
        final boolean canAttack = PlanetForgeMod.sectorHasCore(cell, true);
        if(!canAttack && draft.mode == 2) draft.mode = 0;

        final int[] modeSel = {draft.mode};
        final int[] diffSel = {draft.difficulty};
        final boolean[] fill = {draft.fillEnemyCore};

        cont.top().left();

        Table headerActions = new Table();
        headerActions.button("返回", Icon.left, () -> {
            sectorRuleDraft = null;
            mode = 0;
            rebuild();
        }).size(actionWidth(118f), 40f).padRight(6f);
        headerActions.button("保存", Icon.ok, () -> {
            draft.mode = canAttack ? modeSel[0] : (modeSel[0] == 2 ? 0 : modeSel[0]);
            draft.difficulty = diffSel[0];
            draft.fillEnemyCore = fill[0];
            PlanetForgeMod.setSectorRule(draft);
            sectorRuleDraft = null;
            mode = 0;
            rebuild();
            ui.showInfoFade("区块 #" + cell + " 的规则已保存");
        }).size(actionWidth(108f), 40f);

        String mapName = binding == null ? "未绑定地图" : binding.name;
        addHeader("区块规则设置", "区块 #" + cell + " · " + mapName + " · 规则只作用于当前区块", headerActions);

        Table body = new Table();
        body.top().left();
        body.marginRight(12f);

        Table modeCard = card();
        sectionTitle(modeCard, "模式");
        Table modeRow = new Table();
        String[] modeNames = {"生存", "沙盒", "进攻"};
        TextButton[] modeButtons = new TextButton[3];
        for(int i = 0; i < 3; i++){
            final int index = i;
            TextButton button = new TextButton(modeNames[i], Styles.flatTogglet);
            modeButtons[i] = button;
            boolean disabled = index == 2 && !canAttack;
            if(disabled){
                button.setDisabled(true);
                button.getLabel().setColor(Color.gray);
            }else{
                button.clicked(() -> modeSel[0] = index);
            }
            button.update(() -> button.setChecked(modeSel[0] == index));
            Cell<TextButton> modeCell = modeRow.add(button).growX().height(46f).padRight(i == 2 ? 0f : 5f);
            if(disabled) modeCell.tooltip("当前区块没有敌方核心，无法选择进攻模式");
        }
        modeCard.add(modeRow).growX().row();
        modeCard.add(hintLabel("生存：正常波次，防守并发展。\n沙盒：无限资源并暂停波次，适合建造测试。\n进攻：暂停防守波次，以主动摧毁敌方核心为目标。"))
            .left().wrap().growX().padTop(6f).row();
        if(!canAttack){
            modeCard.add(hintLabel("当前区块没有敌方队伍的核心，进攻模式不可用。")).color(Pal.remove)
                .left().wrap().growX().padTop(4f).row();
        }
        body.add(modeCard).growX().row();

        Table ruleCard = card();
        sectionTitle(ruleCard, "区块规则");

        TextButton fillButton = ruleCard.button("", Styles.flatBordert, () -> fill[0] = !fill[0])
            .growX().height(44f).get();
        ruleCard.row();
        fillButton.update(() -> {
            String text = (fill[0] ? "● " : "○ ") + "敌方核心填满";
            if(!text.equals(fillButton.getText().toString())) fillButton.setText(text);
            fillButton.setChecked(fill[0]);
        });
        ruleCard.add(hintLabel("「敌方核心填满」会持续给敌方核心补充物品。"))
            .left().wrap().growX().padTop(6f).row();
        body.add(ruleCard).growX().padTop(8f).row();

        Table diffCard = card();
        sectionTitle(diffCard, "难度展示");
        Table diffRow = new Table();
        Label preview = new Label("");
        preview.setColor(Pal.accent);
        for(int i = 0; i <= 6; i++){
            final int index = i;
            TextButton button = new TextButton(PlanetForgeMod.difficultyName(index), Styles.flatTogglet);
            button.clicked(() -> diffSel[0] = index);
            button.update(() -> button.setChecked(diffSel[0] == index));
            diffRow.add(button).growX().height(42f).pad(2f);
            if(i % 4 == 3) diffRow.row();
        }
        diffCard.add(diffRow).growX().row();
        diffCard.add(hintLabel("游戏内星球区块列表里显示的威胁等级。")).left().wrap().growX().padTop(6f).row();
        diffCard.add(preview).left().padTop(2f).row();
        diffCard.update(() -> {
            String text = "威胁：" + PlanetForgeMod.difficultyName(diffSel[0]);
            if(!text.equals(preview.getText().toString())) preview.setText(text);
        });
        body.add(diffCard).growX().padTop(8f).row();

        ScrollPane pane = new ScrollPane(body);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        float paneW = Math.min(uiWidth() - 20f - safeLeft - safeRight, 980f);
        cont.add(pane).width(paneW).growY().center().pad(0f, 10f, 8f, 10f).row();
    }

    private ScrollPane buildNumericGrid(){
        Table grid = new Table();
        grid.top().left();

        //Fit the number grid to the window width instead of always using 16 columns:
        //on phones the old fixed 16-column grid was clipped horizontally.
        float available = Math.max(160f, uiWidth() - 50f - safeLeft - safeRight);
        int columns = Mathf.clamp((int)(available / 46f), 4, 16);
        float cellW = Mathf.clamp(available / columns - 4f, 22f, 44f);
        grid.defaults().size(cellW, 26f).pad(2f);

        int index = 0;

        for(Sector sector : PlanetForgeMod.planet.sectors){
            int id = sector.id;
            boolean assigned = PlanetForgeMod.bindings.containsKey(id);

            TextButton button = new TextButton(String.valueOf(id), Styles.flatTogglet);
            button.getLabel().setColor(assigned ? Pal.accent : Color.gray);
            button.setChecked(id == selected);
            button.clicked(() -> {
                selected = id;
                rebuild();
            });

            SectorBinding binding = PlanetForgeMod.bindings.get(id);
            grid.add(button).size(cellW, 26f).tooltip("区块 #" + id + (binding == null ? " · 未添加" : " · " + binding.name));
            if(++index % columns == 0) grid.row();
        }

        ScrollPane pane = new ScrollPane(grid);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        return pane;
    }

    private void buildSettings(){
        PlanetForgeMod.PlanetConfig cfg = PlanetForgeMod.planetConfig;
        boolean lockedName = PlanetForgeMod.activeData != null && PlanetForgeMod.activeData.lockedName;

        TextField name = new TextField(cfg.name == null ? "阿斯特拉" : cfg.name);
        name.setMaxLength(24);
        name.setDisabled(lockedName);
        TextField icon = new TextField(cfg.icon == null ? "6ec6ff" : cfg.icon);
        TextField ringColorField = new TextField(cfg.ringColor == null ? "b8d8ff" : cfg.ringColor);

        float[] mountainHeight = {Mathf.clamp(cfg.mountainHeight, 0f, 1.5f)};
        float[] mountainScale = {Mathf.clamp(cfg.mountainScale, 0.2f, 8f)};
        float[] atmosphereInner = {Mathf.clamp(cfg.atmosphereInner, 0f, 1f)};
        float[] atmosphereOuter = {Mathf.clamp(cfg.atmosphereOuter, 0.02f, 1.5f)};
        float[] ringInner = {Mathf.clamp(cfg.ringInner, 1.01f, 4f)};
        float[] ringOuter = {Mathf.clamp(cfg.ringOuter, 1.02f, 5f)};
        float[] ringAlpha = {Mathf.clamp(cfg.ringAlpha, 0f, 1f)};
        boolean[] ringEnabled = {cfg.ring};
        boolean[] teamGlow = {cfg.teamGlow};
        boolean[] launchRestrictions = {cfg.launchRestrictions};
        CoreBlock[] coreChoice = {(CoreBlock)PlanetForgeMod.resolveCore(cfg.core)};
        Team[] playerTeam = {PlanetForgeMod.resolveTeam(cfg.team, Team.sharded)};
        Team[] enemyTeam = {PlanetForgeMod.resolveTeam(cfg.enemyTeam, Team.crux)};

        Runnable save = () -> {
            String n;
            if(lockedName && PlanetForgeMod.activeData != null){
                n = PlanetForgeMod.activeData.config.name;
            }else{
                n = name.getText() == null ? "" : name.getText().trim();
                if(n.isEmpty()) n = "阿斯特拉";
            }

            String ci = checkedColor(icon.getText(), "图标颜色");
            String cr = checkedColor(ringColorField.getText(), "星环颜色");
            if(ci == null || cr == null) return;

            PlanetForgeMod.PlanetConfig next = PlanetForgeMod.planetConfig.copy();
            next.name = n;
            next.icon = ci;
            next.core = coreChoice[0].name;
            next.team = playerTeam[0].name;
            next.enemyTeam = enemyTeam[0].name;
            next.mountainHeight = Mathf.clamp(mountainHeight[0], 0f, 1.5f);
            next.mountainScale = Mathf.clamp(mountainScale[0], 0.2f, 8f);
            next.atmosphereInner = Mathf.clamp(atmosphereInner[0], 0f, 1f);
            next.atmosphereOuter = Mathf.clamp(atmosphereOuter[0], 0.02f, 1.5f);
            next.ring = ringEnabled[0];
            next.ringInner = Mathf.clamp(ringInner[0], 1.01f, 4f);
            next.ringOuter = Mathf.clamp(ringOuter[0], 1.02f, 5f);
            if(next.ringOuter <= next.ringInner) next.ringOuter = next.ringInner + 0.25f;
            next.ringColor = cr;
            next.ringAlpha = Mathf.clamp(ringAlpha[0], 0f, 1f);
            next.teamGlow = teamGlow[0];
            next.launchRestrictions = launchRestrictions[0];

            PlanetForgeMod.planetConfig = next;
            PlanetForgeMod.applyPlanetConfig();
            PlanetForgeMod.savePlanetConfig();

            mode = 0;
            rebuild();
            ui.showInfoFade("星球设置已保存");
        };

        cont.top().left();

        Table headerActions = new Table();
        headerActions.button("返回", Icon.left, () -> {
            mode = 0;
            rebuild();
        }).size(actionWidth(118f), 40f).padRight(6f);
        headerActions.button(shortLabel("地表绘制", "绘制"), Icon.edit, () -> {
            mode = 6;
            rebuild();
        }).size(actionWidth(150f), 40f).padRight(6f);
        headerActions.button("保存", Icon.ok, save).size(actionWidth(108f), 40f);
        addHeader("星球设置", "颜色用色块打开调色盘 · 保存后立即刷新外观", headerActions);

        Table left = card();
        Table right = card();

        sectionTitle(left, "身份");
        left.add(lockedName ? "星球名称（复制星球，名称固定）" : "星球名称").left().row();
        left.add(name).growX().height(38f).padTop(3f).row();

        left.add().height(8f).row();
        sectionTitle(left, "降落核心");
        Table cores = new Table();
        int coreIndex = 0;
        for(Block block : content.blocks()){
            if(!(block instanceof CoreBlock core)) continue;

            ImageButton button = new ImageButton(new TextureRegionDrawable(block.uiIcon), Styles.squareTogglei);
            button.resizeImage(30f);
            button.getImage().setScaling(Scaling.fit);
            button.setChecked(core == coreChoice[0]);
            button.clicked(() -> coreChoice[0] = core);
            button.update(() -> button.setChecked(core == coreChoice[0]));
            cores.add(button).size(42f).pad(2f).tooltip(core.localizedName);
            if(++coreIndex % (uiWidth() < 520f ? 6 : 8) == 0) cores.row();
        }
        left.add(cores).left().row();

        Label coreLabel = new Label("当前核心：" + coreChoice[0].localizedName);
        coreLabel.setColor(Color.lightGray);
        left.add(coreLabel).left().padTop(3f).row();
        left.update(() -> {
            String text = "当前核心：" + coreChoice[0].localizedName;
            if(!text.equals(coreLabel.getText().toString())) coreLabel.setText(text);
        });

        left.add().height(10f).row();
        sectionTitle(left, "队伍");

        Table teams = new Table();
        TextButton playerButton = teams.button("", Styles.flatBordert, () -> playerTeam[0] = nextTeam(playerTeam[0]))
            .growX().height(38f).padRight(6f).get();
        TextButton enemyButton = teams.button("", Styles.flatBordert, () -> enemyTeam[0] = nextTeam(enemyTeam[0]))
            .growX().height(38f).get();
        playerButton.update(() -> {
            String text = "我方：" + playerTeam[0].localized();
            if(!text.equals(playerButton.getText().toString())) playerButton.setText(text);
        });
        enemyButton.update(() -> {
            String text = "敌方：" + enemyTeam[0].localized();
            if(!text.equals(enemyButton.getText().toString())) enemyButton.setText(text);
        });
        left.add(teams).left().row();

        left.add(hintLabel("队伍会同步到本星球所有区块。\n区块规则（生存/沙盒/进攻、难度、核心填满）请在星图页「区块规则设置」中调整。"))
            .left().width(Math.min(640f, uiWidth() - 80f)).wrap().padTop(6f).row();

        left.add().height(10f).row();
        sectionTitle(left, "星球特性");

        TextButton glowToggle = left.button("", Styles.flatBordert, () -> teamGlow[0] = !teamGlow[0])
            .growX().height(40f).padTop(6f).get();
        left.row();
        glowToggle.update(() -> {
            String text = (teamGlow[0] ? "● " : "○ ") + "星球建筑规模渲染";
            if(!text.equals(glowToggle.getText().toString())) glowToggle.setText(text);
            glowToggle.setChecked(teamGlow[0]);
        });
        left.add(hintLabel("开启后，星球表面按区块内队伍建筑/单位规模渲染队伍色光斑；白天也可见，夜半球更亮。"))
            .left().width(Math.min(640f, uiWidth() - 80f)).wrap().padTop(4f).row();

        TextButton launchToggle = left.button("", Styles.flatBordert, () -> launchRestrictions[0] = !launchRestrictions[0])
            .growX().height(40f).padTop(6f).get();
        left.row();
        launchToggle.update(() -> {
            String text = (launchRestrictions[0] ? "● " : "○ ") + "发射限制";
            if(!text.equals(launchToggle.getText().toString())) launchToggle.setText(text);
            launchToggle.setChecked(launchRestrictions[0]);
        });
        left.add(hintLabel("开启后，非主线科技树区块需要次代/终代核心且目标与已占领基地相邻才能直接发射；行星际加速器可绕过限制。\n本模组的绑定区块不在科技树中，会按非主线区块处理；未绑定的空白区块仍不开放。"))
            .left().width(Math.min(640f, uiWidth() - 80f)).wrap().padTop(4f).row();

        sectionTitle(right, "色彩");
        addColor(right, "图标颜色", icon);

        right.add().height(10f).row();
        sectionTitle(right, "山峰");
        addSliderRow(right, "山峰高度（0 = 平地）", 0f, 1.5f, 0.01f, mountainHeight[0], "", 2, v -> mountainHeight[0] = v);
        addSliderRow(right, "山峰密度", 0.2f, 8f, 0.1f, mountainScale[0], "", 1, v -> mountainScale[0] = v);

        right.add().height(10f).row();
        sectionTitle(right, "大气层");
        addSliderRow(right, "内半径", 0f, 1f, 0.01f, atmosphereInner[0], "", 2, v -> atmosphereInner[0] = v);
        addSliderRow(right, "外半径（光晕厚度）", 0.02f, 1.5f, 0.01f, atmosphereOuter[0], "", 2, v -> atmosphereOuter[0] = v);
        right.add(hintLabel("大气层颜色在「地表绘制 → 云层」里调整。")).left().padTop(2f).row();

        right.add().height(10f).row();
        sectionTitle(right, "星环");
        TextButton ringToggle = right.button("", Styles.flatBordert, () -> ringEnabled[0] = !ringEnabled[0])
            .growX().height(40f).padBottom(6f).get();
        right.row();
        ringToggle.update(() -> {
            String text = (ringEnabled[0] ? "● " : "○ ") + "星环";
            if(!text.equals(ringToggle.getText().toString())) ringToggle.setText(text);
            ringToggle.setChecked(ringEnabled[0]);
        });
        addSliderRow(right, "内半径", 1.01f, 4f, 0.01f, ringInner[0], "", 2, v -> ringInner[0] = v);
        addSliderRow(right, "外半径", 1.02f, 5f, 0.01f, ringOuter[0], "", 2, v -> ringOuter[0] = v);
        addSliderRow(right, "透明度", 0f, 1f, 0.01f, ringAlpha[0], "", 2, v -> ringAlpha[0] = v);
        addColor(right, "星环颜色", ringColorField);

        Table body = new Table();
        body.top().left();
        boolean wide = landscapeScreen() && uiWidth() >= 900f && uiHeight() >= 360f;
        float usable = Math.max(260f, Math.min(uiWidth() - 20f - safeLeft - safeRight, 1700f));
        float columnW = Mathf.clamp((usable - 30f) / 2f, 260f, 740f);
        if(wide){
            body.add(left).width(columnW).top().growY().padRight(10f);
            body.add(right).width(columnW).top().growY();
        }else{
            body.add(left).width(usable).top().row();
            body.add(right).width(usable).top().padTop(8f);
        }

        ScrollPane pane = new ScrollPane(body);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        settingsScroll = pane;
        float paneW = Math.min(usable + 10f, wide ? columnW * 2f + 40f : usable);
        cont.add(pane).width(paneW).growY().center().pad(0f, 10f, 8f, 10f).row();
    }


    private void addColor(Table table, String label, TextField field){
        //The hex input now lives inside the picker; outside we only keep the
        //swatch + label + edit button, the same row style as the surface editor.
        Color initial = ColorPickerPanel.parseHex(field.getText());

        ImageButton swatch = new ImageButton(Tex.whiteui, Styles.squarei);
        swatch.resizeImage(24f);
        swatch.getImage().setScaling(Scaling.fit);
        if(initial != null) swatch.getImage().setColor(initial);
        swatch.update(() -> {
            Color current = ColorPickerPanel.parseHex(field.getText());
            if(current != null) swatch.getImage().setColor(current);
        });

        ImageButton edit = new ImageButton(Icon.edit, Styles.clearNonei);
        Runnable pick = () -> openColorPicker(label, field);
        swatch.clicked(pick::run);
        edit.clicked(pick::run);

        Table row = new Table();
        row.add(swatch).size(32f).padRight(6f);
        row.add(label == null ? "" : label).color(Color.lightGray).growX().left();
        row.add(edit).size(32f);
        table.add(row).growX().left().padTop(4f).row();
    }

    private void openColorPicker(String label, TextField field){
        closeFloatingPicker();

        //Phones / narrow windows always use the larger standalone dialog.
        if(!Core.app.isAndroid() && uiWidth() >= 900f && tryOpenFloatingPicker(label, field)){
            return;
        }

        new ColorPickerDialog(label, field.getText()).show(hex -> {
            field.setText(hex);
            field.setCursorPosition(0);
        });
    }

    /**
     * On wide screens the planet-settings page is centered with empty space on
     * both sides. Put the picker in that free space as a floating card, so it
     * never covers the settings window. Small screens fall back to the dialog.
     */
    private boolean tryOpenFloatingPicker(String label, TextField field){
        if(settingsScroll == null || getScene() == null) return false;

        float stageW = getWidth(), stageH = getHeight();
        if(stageW < 900f || stageH < 500f) return false;

        Vec2 p = settingsScroll.localToStageCoordinates(new Vec2(0f, 0f));
        float paneW = settingsScroll.getWidth(), paneH = settingsScroll.getHeight();
        float panelW = 380f, panelH = 400f;
        float frameW = panelW + 4f, frameH = panelH + 4f;
        float gap = 14f, margin = 10f;

        float paneRight = p.x + paneW;
        float rightSpace = stageW - paneRight - margin;
        float leftSpace = p.x - margin;

        float x;
        if(rightSpace >= frameW + gap){
            x = paneRight + gap;
        }else if(leftSpace >= frameW + gap){
            x = p.x - frameW - gap;
        }else{
            return false;
        }

        float y = Mathf.clamp(p.y + (paneH - frameH) / 2f, margin, stageH - frameH - margin);

        return showFloatingPicker(label, field.getText(), hex -> {
            field.setText(hex);
            field.setCursorPosition(0);
        }, x, y, 360f, 380f);
    }

    /**
     * In the planet drawing page the canvas and tools leave empty bands on wide
     * screens. Put the picker there instead of covering the canvas; small screens
     * still use the standalone dialog.
     */
    private boolean tryOpenSurfaceFloatingPicker(String title, String initialHex, Cons<String> onConfirm){
        if(getScene() == null || surfaceToolsCard == null || surfaceToolsHost == null) return false;
        if(Core.app.isAndroid() || uiWidth() < 760f || uiHeight() < 480f) return false;

        float stageW = getWidth(), stageH = getHeight();
        float panelW = 360f, panelH = 380f;
        float frameW = panelW + 4f, frameH = panelH + 4f;
        float margin = 10f;

        //1) The empty lower part of the tools card.
        Vec2 host = surfaceToolsHost.localToStageCoordinates(new Vec2(0f, 0f));
        Vec2 card = surfaceToolsCard.localToStageCoordinates(new Vec2(0f, 0f));
        //The scroll content table is stretched to the viewport height, so use the
        //content's preferred height to find the actually empty lower band.
        float contentTop = host.y + surfaceToolsHost.getHeight();
        float contentBottom = Math.max(card.y, contentTop - surfaceToolsHost.getPrefHeight());
        float blankH = contentBottom - card.y;
        if(blankH >= frameH + margin){
            float x = Mathf.clamp(card.x + (surfaceToolsCard.getWidth() - frameW) / 2f, margin, stageW - frameW - margin);
            float y = Mathf.clamp(card.y + (blankH - frameH) / 2f, margin, stageH - frameH - margin);
            return showFloatingPicker(title, initialHex, onConfirm, x, y, panelW, panelH);
        }

        //2) The empty band above/below the canvas inside the canvas card.
        if(surfaceCanvasHost != null && surfaceCanvasFrame != null){
            Vec2 cHost = surfaceCanvasHost.localToStageCoordinates(new Vec2(0f, 0f));
            Vec2 cFrame = surfaceCanvasFrame.localToStageCoordinates(new Vec2(0f, 0f));
            float bottom = cFrame.y - cHost.y;
            if(bottom >= frameH + margin){
                float x = Mathf.clamp(cFrame.x + (surfaceCanvasFrame.getWidth() - frameW) / 2f, margin, stageW - frameW - margin);
                float y = Mathf.clamp(cHost.y + (bottom - frameH) / 2f, margin, stageH - frameH - margin);
                return showFloatingPicker(title, initialHex, onConfirm, x, y, panelW, panelH);
            }
            float top = (cHost.y + surfaceCanvasHost.getHeight()) - (cFrame.y + surfaceCanvasFrame.getHeight());
            if(top >= frameH + margin){
                float x = Mathf.clamp(cFrame.x + (surfaceCanvasFrame.getWidth() - frameW) / 2f, margin, stageW - frameW - margin);
                float y = Mathf.clamp(cFrame.y + surfaceCanvasFrame.getHeight() + (top - frameH) / 2f, margin, stageH - frameH - margin);
                return showFloatingPicker(title, initialHex, onConfirm, x, y, panelW, panelH);
            }
        }
        return false;
    }

    private boolean showFloatingPicker(String label, String initialHex, Cons<String> onConfirm, float x, float y, float panelW, float panelH){
        if(Core.scene == null || getScene() == null) return false;

        ColorPickerPanel panel = new ColorPickerPanel(label, initialHex, hex -> {
            onConfirm.get(hex);
            closeFloatingPicker();
        }, this::closeFloatingPicker);

        //White 2px window border around the grey picker card.
        Table frame = new Table();
        frame.background(Tex.whiteui);
        frame.add(panel).size(panelW, panelH).pad(2f);
        frame.setSize(panelW + 4f, panelH + 4f);

        pickerDepth++;
        //Add as a child of this dialog, not the raw stage: clicking other UI can
        //raise the dialog above stage-level overlays, which used to make the
        //picker look closed while it was still there.
        Vec2 local = stageToLocalCoordinates(new Vec2(x, y));
        addChild(frame);
        frame.validate();
        frame.setPosition(local.x, local.y);
        frame.toFront();
        floatingPicker = panel;
        floatingPickerFrame = frame;

        panel.addListener(new InputListener(){
            @Override
            public boolean keyDown(InputEvent event, KeyCode key){
                if(key == KeyCode.escape || key == KeyCode.back){
                    closeFloatingPicker();
                    return true;
                }
                return false;
            }
        });

        Core.scene.setKeyboardFocus(panel);
        return true;
    }

    private void closeFloatingPicker(){
        boolean had = floatingPicker != null;
        if(floatingPickerFrame != null){
            floatingPickerFrame.remove();
            floatingPickerFrame = null;
        }
        if(floatingPicker != null){
            floatingPicker = null;
            if(Core.scene != null) Core.scene.setKeyboardFocus(this);
        }
        if(had){
            pickerDepth = Math.max(0, pickerDepth - 1);
            if(pendingRebuild){
                pendingRebuild = false;
                Core.app.post(this::rebuild);
            }
        }
    }

    private void disposeSurfaceCanvas(){
        if(surfaceCanvas != null){
            surfaceCanvas.dispose();
            surfaceCanvas = null;
        }
    }

    private void restoreSurfacePreview(){
        surfaceDraft = null;
        surfaceSessionActive = false;
        if(surfacePreviewed){
            surfacePreviewed = false;
            if(surfaceOriginal != null){
                PlanetForgeMod.planetConfig = surfaceOriginal;
                surfaceOriginal = null;
            }
            PlanetForgeMod.applyPlanetConfig();
        }
        surfaceOriginal = null;
    }

    private void pickColor(String title, Color initial, Cons<Color> result){
        closeFloatingPicker();

        String initialHex = ColorPickerPanel.hex(initial);
        Cons<String> onConfirm = hex -> {
            Color parsed = ColorPickerPanel.parseHex(hex);
            if(parsed != null) result.get(parsed);
        };

        if(tryOpenSurfaceFloatingPicker(title, initialHex, onConfirm)) return;

        pickerDepth++;
        ColorPickerDialog dialog = new ColorPickerDialog(title, initialHex);
        dialog.closed = () -> {
            pickerDepth = Math.max(0, pickerDepth - 1);
            if(pendingRebuild){
                pendingRebuild = false;
                Core.app.post(this::rebuild);
            }
        };
        dialog.show(onConfirm);
    }

    private void buildSurfaceEditor(){
        PlanetForgeMod.PlanetConfig cfg = PlanetForgeMod.planetConfig;
        surfacePreviewed = false;
        if(!surfaceSessionActive){
            surfaceOriginal = cfg.copy();
            surfaceSessionActive = true;
            surfaceDraft = null;
            surfaceDraftW = 512;
            surfaceDraftH = 256;
            surfaceTool = SurfaceCanvas.BRUSH;
            surfaceRadius = 8f;
        }

        Color autoA = ColorPickerPanel.parseHex(cfg.terrain1);
        Color autoB = ColorPickerPanel.parseHex(cfg.terrain2);
        Color brushColor = ColorPickerPanel.parseHex(cfg.brushColor);
        Color bucketColor = ColorPickerPanel.parseHex(cfg.bucketColor);
        if(autoA == null) autoA = Color.valueOf("275a86");
        if(autoB == null) autoB = Color.valueOf("79c8b7");
        if(brushColor == null) brushColor = Color.valueOf("3d8fd1");
        if(bucketColor == null) bucketColor = Color.valueOf("79c8b7");
        Color cloudInner = ColorPickerPanel.parseHex(cfg.cloudInner);
        Color cloudOuter = ColorPickerPanel.parseHex(cfg.cloudOuter);
        Color atmosphereColor = ColorPickerPanel.parseHex(cfg.atmosphere);
        if(cloudInner == null) cloudInner = ColorPickerPanel.parseHex(cfg.cloud);
        if(cloudOuter == null) cloudOuter = ColorPickerPanel.parseHex(cfg.cloud);
        if(cloudInner == null) cloudInner = Color.valueOf("eba768");
        if(cloudOuter == null) cloudOuter = Color.valueOf("eea293");
        if(atmosphereColor == null) atmosphereColor = Color.valueOf("3d8fd1");

        //Paint at 512x256: smooth on the textured planet, still cheap to compress.
        int mapW = 512, mapH = 256;
        byte[] data;
        if(surfaceDraft != null){
            //Rebuild / rotation / keyboard: keep the pixels that were not saved yet.
            mapW = surfaceDraftW;
            mapH = surfaceDraftH;
            data = surfaceDraft;
        }else{
            int srcW = Mathf.clamp(cfg.surfaceW, 32, 1024);
            int srcH = Mathf.clamp(cfg.surfaceH, 16, 512);
            data = ForgePlanetGenerator.decodeSurface(cfg.surface);
            if(data != null && data.length == srcW * srcH){
                //Migrate the old 1-byte blend map once.
                data = ForgePlanetGenerator.toRgbSurface(data, srcW, srcH, autoA, autoB);
            }
            if(data != null && data.length == srcW * srcH * 3){
                data = resampleSurface(data, srcW, srcH, mapW, mapH);
            }else{
                data = null;
            }
        }

        SurfaceCanvas canvas = new SurfaceCanvas(mapW, mapH, data, brushColor, bucketColor);
        surfaceCanvas = canvas;

        Color[] colors = {brushColor, bucketColor};
        Color[] autoColors = {autoA, autoB};
        Color[] cloud = {cloudInner, cloudOuter};
        Color[] atmosphere = {atmosphereColor};
        float[] alpha = {Mathf.clamp(cfg.cloudAlpha < 0f ? 0.55f : cfg.cloudAlpha, 0f, 1f)};
        float[] edge = {Mathf.clamp(cfg.brushEdge, 0f, 1f)};
        int[] tool = {surfaceTool};
        canvas.setBrushColor(colors[0]);
        canvas.setBucketColor(colors[1]);
        canvas.setTool(tool[0]);
        canvas.setBrushRadius(surfaceRadius);
        canvas.setBrushEdge(edge[0]);

        Runnable applyCloudPreview = () -> {
            cfg.cloudInner = ColorPickerPanel.hex(cloud[0]);
            cfg.cloudOuter = ColorPickerPanel.hex(cloud[1]);
            cfg.atmosphere = ColorPickerPanel.hex(atmosphere[0]);
            cfg.cloudAlpha = Mathf.clamp(alpha[0], 0f, 1f);
            //Same render path as the saved configuration, but without touching any file.
            PlanetForgeMod.previewClouds(cfg);
            surfacePreviewed = true;
        };

        boolean wide = sideBySide();
        cont.top().left();

        float toolsW = Mathf.clamp(uiWidth() * 0.34f, 300f, 430f);
        float maxW = Math.min(1500f, uiWidth() - (wide ? toolsW + 70f : 44f) - safeLeft - safeRight);
        float maxH = Math.max(120f, uiHeight() - 190f);
        float baseDrawW = Math.min(Math.min(maxW, 1500f), maxH * 2f);
        if(!wide){
            //Stacked: keep the canvas under half the window so tools stay reachable.
            baseDrawW = Math.min(baseDrawW, Math.max(200f, (uiHeight() * 0.5f - 34f) * 2f));
        }
        final float drawW = Math.max(160f, baseDrawW);
        final float drawH = drawW / 2f;

        Table canvasFrame = new Table();
        canvasFrame.background(Tex.whiteui);
        canvasFrame.add(canvas).size(drawW, drawH).pad(2f);

        Table canvasHost = new Table();
        canvasHost.add(canvasFrame).size(drawW + 4f, drawH + 4f).center();

        Table surfaceTools = new Table();
        surfaceTools.top().left();
        Table cloudTools = new Table();
        cloudTools.top().left();

        /* ---------------- surface tools ---------------- */

        sectionTitle(surfaceTools, "绘制工具");
        Table tools = new Table();
        String[] toolNames = {"画笔", "橡皮", "油漆桶"};
        TextButton[] toolButtons = new TextButton[3];
        for(int i = 0; i < 3; i++){
            final int index = i;
            final TextButton toolButton = new TextButton(toolNames[i], Styles.flatTogglet);
            toolButtons[i] = toolButton;
            toolButton.clicked(() -> {
                tool[0] = index;
                surfaceTool = index;
                canvas.setTool(index);
            });
            toolButton.update(() -> toolButton.setChecked(tool[0] == index));
            tools.add(toolButton).growX().height(40f).padRight(i == 2 ? 0f : 4f);
        }
        surfaceTools.add(tools).growX().row();

        addSliderRow(surfaceTools, "笔刷半径", 1f, 40f, 1f, surfaceRadius, "", 0, v -> {
            surfaceRadius = v;
            canvas.setBrushRadius(v);
        });
        addSliderRow(surfaceTools, "笔刷边缘不透明度", 0f, 1f, 0.01f, edge[0], "%", 0, v -> {
            edge[0] = v;
            canvas.setBrushEdge(v);
            cfg.brushEdge = v;
        });

        surfaceTools.add().height(8f).row();
        sectionTitle(surfaceTools, "绘制颜色");

        Table brushRow = new Table();
        ImageButton brushSwatch = new ImageButton(Tex.whiteui, Styles.squarei);
        brushSwatch.resizeImage(24f);
        brushSwatch.getImage().setColor(colors[0]);
        ImageButton brushEdit = new ImageButton(Icon.edit, Styles.clearNonei);
        Runnable pickBrush = () -> pickColor("画笔颜色", colors[0], c -> {
            colors[0].set(c);
            brushSwatch.getImage().setColor(colors[0]);
            canvas.setBrushColor(colors[0]);
            cfg.brushColor = ColorPickerPanel.hex(c);
        });
        brushSwatch.clicked(pickBrush::run);
        brushEdit.clicked(pickBrush::run);
        brushRow.add(brushSwatch).size(32f).padRight(6f);
        brushRow.add("画笔颜色").color(Color.lightGray).growX().left();
        brushRow.add(brushEdit).size(32f);
        surfaceTools.add(brushRow).growX().padTop(2f).row();

        Table bucketRow = new Table();
        ImageButton bucketSwatch = new ImageButton(Tex.whiteui, Styles.squarei);
        bucketSwatch.resizeImage(24f);
        bucketSwatch.getImage().setColor(colors[1]);
        ImageButton bucketEdit = new ImageButton(Icon.edit, Styles.clearNonei);
        Runnable pickBucket = () -> pickColor("油漆桶颜色", colors[1], c -> {
            colors[1].set(c);
            bucketSwatch.getImage().setColor(colors[1]);
            canvas.setBucketColor(colors[1]);
            cfg.bucketColor = ColorPickerPanel.hex(c);
        });
        bucketSwatch.clicked(pickBucket::run);
        bucketEdit.clicked(pickBucket::run);
        bucketRow.add(bucketSwatch).size(32f).padRight(6f);
        bucketRow.add("油漆桶颜色").color(Color.lightGray).growX().left();
        bucketRow.add(bucketEdit).size(32f);
        surfaceTools.add(bucketRow).growX().padTop(4f).row();

        surfaceTools.add().height(8f).row();
        sectionTitle(surfaceTools, "生成 / 导入");

        Table autoRow = new Table();
        ImageButton autoSwatchA = new ImageButton(Tex.whiteui, Styles.squarei);
        autoSwatchA.resizeImage(24f);
        autoSwatchA.getImage().setColor(autoColors[0]);
        ImageButton autoEditA = new ImageButton(Icon.edit, Styles.clearNonei);
        autoEditA.clicked(() -> pickColor("生成颜色 1", autoColors[0], c -> {
            autoColors[0].set(c);
            autoSwatchA.getImage().setColor(autoColors[0]);
            cfg.terrain1 = ColorPickerPanel.hex(c);
        }));
        ImageButton autoSwatchB = new ImageButton(Tex.whiteui, Styles.squarei);
        autoSwatchB.resizeImage(24f);
        autoSwatchB.getImage().setColor(autoColors[1]);
        ImageButton autoEditB = new ImageButton(Icon.edit, Styles.clearNonei);
        autoEditB.clicked(() -> pickColor("生成颜色 2", autoColors[1], c -> {
            autoColors[1].set(c);
            autoSwatchB.getImage().setColor(autoColors[1]);
            cfg.terrain2 = ColorPickerPanel.hex(c);
        }));

        autoRow.add(autoSwatchA).size(32f).padRight(4f);
        autoRow.add("生成颜色 1").color(Color.lightGray).left().padRight(4f);
        autoRow.add(autoEditA).size(30f).padRight(10f);
        autoRow.add(autoSwatchB).size(32f).padRight(4f);
        autoRow.add("生成颜色 2").color(Color.lightGray).left().padRight(4f);
        autoRow.add(autoEditB).size(30f);
        surfaceTools.add(autoRow).growX().row();

        Table autoActions = new Table();
        autoActions.button("自动生成", Icon.refresh, () -> {
            BaseDialog confirm = new BaseDialog("自动生成");
            confirm.cont.add("将用「生成颜色 1 / 2」重新生成整张地表，覆盖当前绘制图。确定继续？")
                .color(Color.lightGray).wrap().width(Math.min(420f, uiWidth() - 80f)).center().pad(12f);
            confirm.buttons.button("取消", confirm::hide).size(140f, 46f).padRight(8f);
            confirm.buttons.button("生成", () -> {
                SurfaceCanvas target = surfaceCanvas;
                if(target != null) target.autoGenerate(autoColors[0], autoColors[1]);
                confirm.hide();
            }).size(140f, 46f);
            confirm.closeOnBack();
            confirm.show();
        }).growX().height(40f).padRight(4f);

        autoActions.button("导入图片", Icon.image, () -> {
            FileChooser.open("png", "jpg", "jpeg").title("导入地表图片（铺满）").submit(file -> {
                try{
                    Pixmap image = new Pixmap(file);
                    SurfaceCanvas target = surfaceCanvas;
                    if(target != null) target.importImage(image);
                }catch(Throwable t){
                    ui.showErrorMessage("图片读取失败：" + t.getMessage());
                }
            });
        }).growX().height(40f);
        surfaceTools.add(autoActions).growX().padTop(6f).row();

        /* ---------------- cloud tools ---------------- */

        sectionTitle(cloudTools, "云层");
        cloudTools.add(hintLabel("颜色改变会立即预览；保存后才写入星球配置。")).left().wrap().growX().row();

        Table innerRow = new Table();
        ImageButton innerSwatch = new ImageButton(Tex.whiteui, Styles.squarei);
        innerSwatch.resizeImage(24f);
        innerSwatch.getImage().setColor(cloud[0]);
        ImageButton innerEdit = new ImageButton(Icon.edit, Styles.clearNonei);
        Runnable pickInner = () -> pickColor("内云层颜色", cloud[0], c -> {
            cloud[0].set(c);
            innerSwatch.getImage().setColor(cloud[0]);
            applyCloudPreview.run();
        });
        innerSwatch.clicked(pickInner::run);
        innerEdit.clicked(pickInner::run);
        innerRow.add(innerSwatch).size(32f).padRight(6f);
        innerRow.add("内云层").color(Color.lightGray).growX().left();
        innerRow.add(innerEdit).size(32f);
        cloudTools.add(innerRow).growX().padTop(8f).row();

        Table outerRow = new Table();
        ImageButton outerSwatch = new ImageButton(Tex.whiteui, Styles.squarei);
        outerSwatch.resizeImage(24f);
        outerSwatch.getImage().setColor(cloud[1]);
        ImageButton outerEdit = new ImageButton(Icon.edit, Styles.clearNonei);
        Runnable pickOuter = () -> pickColor("外云层颜色", cloud[1], c -> {
            cloud[1].set(c);
            outerSwatch.getImage().setColor(cloud[1]);
            applyCloudPreview.run();
        });
        outerSwatch.clicked(pickOuter::run);
        outerEdit.clicked(pickOuter::run);
        outerRow.add(outerSwatch).size(32f).padRight(6f);
        outerRow.add("外云层").color(Color.lightGray).growX().left();
        outerRow.add(outerEdit).size(32f);
        cloudTools.add(outerRow).growX().padTop(5f).row();

        Table atmosphereRow = new Table();
        ImageButton atmosphereSwatch = new ImageButton(Tex.whiteui, Styles.squarei);
        atmosphereSwatch.resizeImage(24f);
        atmosphereSwatch.getImage().setColor(atmosphere[0]);
        ImageButton atmosphereEdit = new ImageButton(Icon.edit, Styles.clearNonei);
        Runnable pickAtmosphere = () -> pickColor("大气层颜色", atmosphere[0], c -> {
            atmosphere[0].set(c);
            atmosphereSwatch.getImage().setColor(atmosphere[0]);
            applyCloudPreview.run();
        });
        atmosphereSwatch.clicked(pickAtmosphere::run);
        atmosphereEdit.clicked(pickAtmosphere::run);
        atmosphereRow.add(atmosphereSwatch).size(32f).padRight(6f);
        atmosphereRow.add("大气层").color(Color.lightGray).growX().left();
        atmosphereRow.add(atmosphereEdit).size(32f);
        cloudTools.add(atmosphereRow).growX().padTop(5f).row();

        Label cloudPct = new Label(Math.round(alpha[0] * 100f) + "%");
        cloudPct.setColor(Color.white);
        Slider cloudSlider = new Slider(0f, 1f, 0.01f, false);
        cloudSlider.setValue(alpha[0]);
        float[] lastCloudPreview = {0f};
        cloudSlider.moved(v -> {
            alpha[0] = v;
            cloudPct.setText(Math.round(v * 100f) + "%");
            if(Time.time - lastCloudPreview[0] > 0.12f){
                lastCloudPreview[0] = Time.time;
                applyCloudPreview.run();
            }
        });
        cloudTools.add("云层浓度").left().padTop(10f).row();
        Table cloudAlphaRow = new Table();
        cloudAlphaRow.add(cloudSlider).growX().height(30f).padRight(8f);
        cloudAlphaRow.add(cloudPct).width(64f).right();
        cloudTools.add(cloudAlphaRow).growX().row();

        cloudTools.add().height(10f).row();
        Table cloudInfo = card();
        cloudInfo.add(hintLabel("提示：云层网格会随山峰高度自动抬高，不会插进地表。")).left().wrap().growX();
        cloudTools.add(cloudInfo).growX().row();

        /* ---------------- layout ---------------- */

        Table toolsHost = new Table();
        toolsHost.top().left();
        toolsHost.marginRight(12f);
        toolsHost.add(surfaceTools).growX();

        Table canvasCard = card();
        canvasCard.add(canvasHost).grow();

        Table toolsCard = card();
        ScrollPane toolsPane = new ScrollPane(toolsHost);
        toolsPane.setFadeScrollBars(false);
        toolsPane.setScrollingDisabled(true, false);
        toolsCard.add(toolsPane).grow();
        surfaceCanvasHost = canvasHost;
        surfaceCanvasFrame = canvasFrame;
        surfaceToolsCard = toolsCard;
        surfaceToolsHost = toolsHost;

        Table body = new Table();
        body.top().left();
        if(wide){
            body.add(canvasCard).grow().minWidth(240f);
            body.add(toolsCard).width(toolsW).top().growY().padLeft(8f);
        }else{
            body.add(canvasCard).growX().height(Math.min(drawH + 34f, Math.max(120f, uiHeight() * 0.5f))).row();
            body.add(toolsCard).growX().growY().padTop(8f);
        }

        /* ---------------- header ---------------- */

        boolean[] cloudMode = {false};
        Runnable[] applyTab = new Runnable[1];

        TextButton earthTab = new TextButton("地表", Styles.flatTogglet);
        TextButton cloudTab = new TextButton("云层", Styles.flatTogglet);
        earthTab.clicked(() -> {
            cloudMode[0] = false;
            if(applyTab[0] != null) applyTab[0].run();
        });
        cloudTab.clicked(() -> {
            cloudMode[0] = true;
            if(applyTab[0] != null) applyTab[0].run();
        });
        earthTab.update(() -> earthTab.setChecked(!cloudMode[0]));
        cloudTab.update(() -> cloudTab.setChecked(cloudMode[0]));

        applyTab[0] = () -> {
            boolean cloudActive = cloudMode[0];
            toolsHost.clearChildren();
            toolsHost.add(cloudActive ? cloudTools : surfaceTools).growX();
            canvasHost.clearChildren();
            if(cloudActive){
                Table note = new Table();
                note.margin(24f);
                note.add("[accent]云层即时预览").center().row();
                note.add(hintLabel("调整颜色或浓度后，星球上的云层会立即变色。\n点击「保存」写入星球配置；「返回」放弃本次修改。"))
                    .color(Color.lightGray).wrap().width(Math.min(420f, drawW - 40f)).center().padTop(10f).row();
                canvasHost.add(note).grow();
            }else{
                canvasHost.add(canvasFrame).size(drawW + 4f, drawH + 4f).center();
            }
            canvas.touchable = cloudActive ? Touchable.disabled : Touchable.enabled;
        };

        Table headerActions = new Table();
        headerActions.add(earthTab).size(actionWidth(92f), 38f).padRight(4f);
        headerActions.add(cloudTab).size(actionWidth(92f), 38f).padRight(12f);
        headerActions.button("返回", Icon.left, () -> {
            restoreSurfacePreview();
            mode = 1;
            rebuild();
        }).size(actionWidth(112f), 40f).padRight(6f);
        headerActions.button("保存", Icon.ok, () -> {
            cfg.brushColor = ColorPickerPanel.hex(colors[0]);
            cfg.bucketColor = ColorPickerPanel.hex(colors[1]);
            cfg.terrain1 = ColorPickerPanel.hex(autoColors[0]);
            cfg.terrain2 = ColorPickerPanel.hex(autoColors[1]);
            cfg.cloudInner = ColorPickerPanel.hex(cloud[0]);
            cfg.cloudOuter = ColorPickerPanel.hex(cloud[1]);
            cfg.cloud = cfg.cloudInner;
            cfg.atmosphere = ColorPickerPanel.hex(atmosphere[0]);
            cfg.cloudAlpha = Mathf.clamp(alpha[0], 0f, 1f);
            cfg.surfaceW = canvas.width();
            cfg.surfaceH = canvas.height();
            cfg.surfaceBlend = true;
            cfg.brushEdge = Mathf.clamp(edge[0], 0f, 1f);
            cfg.surface = ForgePlanetGenerator.encodeSurface(canvas.dataRgb());

            PlanetForgeMod.applyPlanetConfig();
            PlanetForgeMod.savePlanetConfig();
            surfacePreviewed = false;
            surfaceOriginal = null;
            surfaceSessionActive = false;
            surfaceDraft = null;

            mode = 1;
            rebuild();
            ui.showInfoFade("星球表面已保存");
        }).size(actionWidth(108f), 40f);

        cont.top().left();
        addHeader("星球表面 · " + PlanetForgeMod.planet.localizedName, "画笔、橡皮、油漆桶直接绘制 · 云层 / 大气层颜色可调", headerActions);
        cont.add(body).grow().pad(0f, 10f, 8f, 10f).row();
        applyTab[0].run();
    }


    private String checkedColor(String value, String label){
        String text = value == null ? "" : value.trim();
        if(text.startsWith("#")) text = text.substring(1);

        if(!text.matches("[0-9a-fA-F]{6,8}")){
            ui.showInfoFade(label + " 格式不正确，请填写 6/8 位十六进制颜色。");
            return null;
        }

        try{
            Color.valueOf(text);
            return text;
        }catch(Throwable t){
            ui.showInfoFade(label + " 的颜色值无效。");
            return null;
        }
    }

    /* --------------------------------------------------------------------- */
    /* Planet list / add planet                                              */
    /* --------------------------------------------------------------------- */

    private void buildPlanetList(){
        cont.top().left();

        Table headerActions = new Table();
        headerActions.button(shortLabel("添加星球", "添加"), Icon.add, () -> {
            mode = 3;
            rebuild();
        }).size(actionWidth(148f), 40f).padRight(6f);
        headerActions.button(shortLabel("复制星球", "复制"), Icon.copy, () -> {
            mode = 5;
            rebuild();
        }).size(actionWidth(148f), 40f).padRight(6f);
        headerActions.button("返回", Icon.left, () -> {
            mode = 0;
            rebuild();
        }).size(actionWidth(118f), 40f);
        addHeader("星球列表", "选择要编辑的星球，或创建新的行星 / 卫星", headerActions);

        Table list = new Table();
        list.top().left();

        for(PlanetData data : PlanetForgeMod.planetsData){
            Planet p = content.planet(data.id);
            if(p == null) continue;

            boolean active = data == PlanetForgeMod.activeData;
            String parent = data.config.parent == null || "sun".equals(data.config.parent) ? "恒星" : data.config.parent;
            TextButton button = new TextButton(data.config.name + (active ? "  [accent](当前)" : "")
                + "\n[gray]" + (("sun".equals(data.config.parent) || data.config.parent == null) ? "行星" : "卫星")
                + " · 母星 " + parent + " · 半径 " + Strings.fixed(data.config.radius, 2),
                Styles.flatTogglet);
            button.getLabel().setAlignment(Align.left);
            button.clicked(() -> {
                PlanetForgeMod.switchPlanet(p, true);
                selected = p.startSector;
                mode = 0;
                rebuild();
            });
            list.add(button).growX().height(58f).padBottom(3f).row();
        }

        ScrollPane listPane = new ScrollPane(list);
        listPane.setFadeScrollBars(false);
        listPane.setScrollingDisabled(true, false);

        Table listCard = card();
        listCard.add(listPane).grow();

        Table actions = new Table();
        actions.button("删除当前星球", Icon.trash, () -> {
            if(activeData == null || planetsData.size <= 1) return;
            PlanetForgeMod.removePlanet(activeData);
            selected = planet.startSector;
            mode = 0;
            rebuild();
            ui.showInfoFade("已删除星球");
        }).size(220f, 44f)
            .disabled(activeData == null || planetsData.size <= 1 || "dsh-planet-astra".equals(activeData.id));

        Table body = new Table();
        body.add(listCard).grow().row();
        body.add(actions).center().padTop(8f);
        cont.add(body).grow().pad(0f, 10f, 8f, 10f).row();
    }

    private void buildCopyPlanet(){
        cont.top().left();
        Table headerActions = new Table();
        headerActions.button("返回", Icon.left, () -> {
            mode = 2;
            rebuild();
        }).size(actionWidth(118f), 40f);
        addHeader("复制星球", "复制地形、外貌、大小、区块布局和科技；名称固定为「原名*」", headerActions);

        Table list = new Table();
        list.top().left();

        int count = 0;
        ObjectSet<String> seenSources = new ObjectSet<>();
        for(Planet source : content.planets()){
            if(source == Planets.sun || source.sectors.size < 92) continue;
            if(source.localizedName != null && source.localizedName.endsWith("*")) continue;
            //Legacy/duplicate content entries can share the same localized name even
            //though only one is present in the planet list. Show it only once.
            if(!seenSources.add(source.name)) continue;
            if(source.localizedName != null && !seenSources.add("name:" + source.localizedName)) continue;

            boolean duplicate = false;
            for(PlanetData data : PlanetForgeMod.planetsData){
                if(data.config != null && (source.localizedName + "*").equals(data.config.name)){
                    duplicate = true;
                    break;
                }
            }
            if(duplicate) continue;

            count++;
            String description = source.localizedName + "  [gray]· " + source.sectors.size + " 区块 · 半径 "
                + Strings.fixed(source.radius, 2);

            TextButton button = new TextButton(description, Styles.flatTogglet);
            button.getLabel().setAlignment(Align.left);
            button.clicked(() -> {
                Planet copy = PlanetForgeMod.copyPlanet(source);
                if(copy == null){
                    ui.showInfoFade("无法复制这个星球。");
                    return;
                }
                selected = copy.startSector;
                mode = 0;
                rebuild();
                ui.showInfoFade("已复制星球：" + copy.localizedName);
            });
            list.add(button).growX().height(50f).padBottom(3f).row();
        }

        if(count == 0){
            list.add("没有可复制的星球（已带 * 或已存在副本）。").color(Color.gray).left().pad(12f);
        }

        ScrollPane listPane = new ScrollPane(list);
        listPane.setFadeScrollBars(false);
        listPane.setScrollingDisabled(true, false);

        Table listCard = card();
        listCard.add(listPane).grow();
        cont.add(listCard).grow().pad(0f, 10f, 8f, 10f).row();
    }

    private void buildAddPlanet(){
        boolean[] moon = {false};
        Seq<Planet> parents = content.planets().select(p -> p != Planets.sun);
        Planet[] parent = {parents.isEmpty() ? Planets.serpulo : parents.first()};

        TextField name = new TextField("新星球");
        name.setMaxLength(24);
        TextField orbit = new TextField("-1");
        TextField radius = new TextField("1");
        Label typeLabel = new Label("类型：行星（绕恒星）");
        Label parentLabel = new Label("母星：太阳");
        int[] sectorSize = {3};
        Label areaLabel = new Label("面积：272 区块（标准）");

        cont.top().left();
        Table headerActions = new Table();
        headerActions.button("返回", Icon.left, () -> {
            mode = 2;
            rebuild();
        }).size(actionWidth(118f), 40f);
        addHeader("添加星球", "可设置为绕恒星的行星，或绕其他星球的卫星；轨道半径 -1 表示自动", headerActions);

        Table form = new Table();
        form.top().left();

        float formW = Math.max(180f, Math.min(420f, uiWidth() - 100f));
        form.add("星球名称").left().row();
        form.add(name).width(formW).left().row();

        TextButton[] typeButton = new TextButton[1];
        typeButton[0] = form.button("类型：行星（绕恒星）", Styles.flatt, () -> {
            moon[0] = !moon[0];
            typeButton[0].setText(moon[0] ? "类型：卫星（绕行星）" : "类型：行星（绕恒星）");
            typeLabel.setText(moon[0] ? "类型：卫星（绕行星）" : "类型：行星（绕恒星）");
            parentLabel.setText(moon[0] ? "母星：" + parent[0].localizedName : "母星：太阳");
        }).size(Math.min(300f, uiWidth() - 100f), 40f).left().get();

        form.add(parentLabel).left().padTop(8f).row();
        form.button("切换母星", Icon.refresh, () -> {
            if(parents.isEmpty()) return;
            int index = parents.indexOf(parent[0]);
            parent[0] = parents.get((index + 1) % parents.size);
            parentLabel.setText("母星：" + parent[0].localizedName);
        }).size(220f, 38f).left().row();

        form.add("轨道半径（世界单位，-1 = 自动）").left().padTop(10f).row();
        form.add(orbit).width(Math.min(220f, uiWidth() - 100f)).left().row();

        form.add("星球半径（0.25 ~ 2.5）").left().padTop(8f).row();
        form.add(radius).width(Math.min(220f, uiWidth() - 100f)).left().row();

        form.add(areaLabel).left().padTop(10f).row();
        TextButton[] areaButton = new TextButton[1];
        areaButton[0] = form.button("面积：272 区块（标准）", Styles.flatt, () -> {
            if(sectorSize[0] == 2){
                sectorSize[0] = 3;
                areaButton[0].setText("面积：272 区块（标准）");
                areaLabel.setText("面积：272 区块（标准）");
            }else if(sectorSize[0] == 3){
                sectorSize[0] = 4;
                areaButton[0].setText("面积：812 区块（大型）");
                areaLabel.setText("面积：812 区块（大型）");
            }else{
                sectorSize[0] = 2;
                areaButton[0].setText("面积：92 区块（小型）");
                areaLabel.setText("面积：92 区块（小型）");
            }
        }).size(Math.min(300f, uiWidth() - 100f), 38f).left().get();

        ScrollPane addPane = new ScrollPane(form);
        addPane.setFadeScrollBars(false);
        addPane.setScrollingDisabled(true, false);

        Table formCard = card();
        formCard.add(addPane).grow();

        Table actions = new Table();
        actions.button("创建星球", Icon.ok, () -> {
            String n = name.getText() == null ? "" : name.getText().trim();
            if(n.isEmpty()){
                ui.showInfoFade("请填写星球名称。");
                return;
            }

            float orbitValue = parseFloat(orbit.getText(), -1f);
            float radiusValue = Mathf.clamp(parseFloat(radius.getText(), 1f), 0.25f, 2.5f);
            if(orbitValue < -1f) orbitValue = -1f;

            PlanetData data = new PlanetData(null, n);
            data.config = new PlanetConfig();
            data.config.name = n;
            data.config.parent = moon[0] ? parent[0].name : "sun";
            data.config.orbitRadius = orbitValue;
            data.config.radius = radiusValue;
            data.sectorSize = sectorSize[0];

            Planet p = PlanetForgeMod.addPlanet(data);
            if(p == null){
                ui.showInfoFade("创建星球失败。");
                return;
            }

            selected = p.startSector;
            mode = 0;
            rebuild();
            ui.showInfoFade("已添加星球：" + n);
        }).size(220f, 44f);

        Table body = new Table();
        body.add(formCard).grow().row();
        body.add(actions).center().padTop(8f);
        cont.add(body).grow().pad(0f, 10f, 8f, 10f).row();
    }

    private boolean isTextInputActive(){
        if(Core.scene == null) return false;
        return Core.scene.getKeyboardFocus() instanceof TextField;
    }


    /** Bilinear resample of an RGB888 map (keeps the source aspect when upscaling). */
    private static byte[] resampleSurface(byte[] src, int sw, int sh, int dw, int dh){
        if(src == null || sw <= 0 || sh <= 0 || dw <= 0 || dh <= 0) return null;
        byte[] out = new byte[dw * dh * 3];
        for(int y = 0; y < dh; y++){
            float sy = (y + 0.5f) / dh * sh - 0.5f;
            int y0 = (int)Math.floor(sy);
            float fy = sy - y0;
            int row0 = Mathf.clamp(y0, 0, sh - 1) * sw;
            int row1 = Mathf.clamp(y0 + 1, 0, sh - 1) * sw;
            for(int x = 0; x < dw; x++){
                float sx = (x + 0.5f) / dw * sw - 0.5f;
                int x0 = (int)Math.floor(sx);
                float fx = sx - x0;
                int xa = (x0 % sw + sw) % sw;
                int xb = ((x0 + 1) % sw + sw) % sw;
                int o = (y * dw + x) * 3;
                int i00 = (row0 + xa) * 3, i10 = (row0 + xb) * 3;
                int i01 = (row1 + xa) * 3, i11 = (row1 + xb) * 3;
                for(int ch = 0; ch < 3; ch++){
                    float top = (src[i00 + ch] & 0xff) * (1f - fx) + (src[i10 + ch] & 0xff) * fx;
                    float bottom = (src[i01 + ch] & 0xff) * (1f - fx) + (src[i11 + ch] & 0xff) * fx;
                    out[o + ch] = (byte)Mathf.clamp(Math.round(top * (1f - fy) + bottom * fy), 0, 255);
                }
            }
        }
        return out;
    }

    private float uiWidth(){
        float w = Core.graphics == null ? 1280f : Core.graphics.getWidth() / Scl.scl(1f);
        if(Core.scene != null && Core.scene.getWidth() > 4f){
            //Follow the actual UI stage; Android screenshot widths can be wider
            //than the usable stage when a display cutout/safe area is present.
            w = Math.min(w, Core.scene.getWidth());
        }
        w -= safeLeft + safeRight;
        return Math.max(360f, w);
    }

    private float uiHeight(){
        float h = Core.graphics == null ? 720f : Core.graphics.getHeight() / Scl.scl(1f);
        if(Core.scene != null && Core.scene.getHeight() > 4f){
            h = Math.min(h, Core.scene.getHeight());
        }
        h -= safeTop + safeBottom;
        return Math.max(300f, h);
    }

    private float parseFloat(String text, float def){
        try{
            return Float.parseFloat(text.trim());
        }catch(Throwable t){
            return def;
        }
    }

    /* --------------------------------------------------------------------- */
    /* Tech selection                                                        */
    /* --------------------------------------------------------------------- */

    private void buildTech(){
        if(techDraft == null){
            techDraft = PlanetForgeMod.activeData == null ? new TechConfig() : PlanetForgeMod.activeData.tech.copy();
        }

        TechConfig draft = techDraft;

        //The landing core and its core unit are implicit, always selected and hidden.
        CoreBlock fixedCore = (CoreBlock)PlanetForgeMod.resolveCore(PlanetForgeMod.planetConfig.core);
        ObjectSet<UnitType> coreUnits = new ObjectSet<>();
        for(Block block : content.blocks()){
            if(block instanceof CoreBlock core && core.unitType != null){
                coreUnits.add(core.unitType);
            }
        }

        Seq<UnlockableContent> blocks = new Seq<>();
        Seq<UnlockableContent> units = new Seq<>();
        ObjectSet<String> seen = new ObjectSet<>();

        //Include every tech tree: vanilla planets, mod planets and other mod roots.
        for(TechNode root : TechTree.roots){
            root.each(node -> {
                UnlockableContent c = node.content;
                if(c == null || c instanceof SectorPreset || c instanceof Planet) return;
                if(!seen.add(c.name)) return;

                if(c instanceof Block block){
                    if(!(block instanceof CoreBlock)) blocks.add(c);
                }else if(c instanceof UnitType unit && !coreUnits.contains(unit)){
                    units.add(c);
                }
            });
        }

        //Also expose mod blocks/units that are not attached to a vanilla-style tech tree.
        for(Block block : content.blocks()){
            if(block instanceof CoreBlock) continue;
            if(seen.add(block.name) && !block.isHidden() && block.buildVisibility != BuildVisibility.debugOnly){
                blocks.add(block);
            }
        }
        for(UnitType unit : content.units()){
            if(coreUnits.contains(unit)) continue;
            if(seen.add(unit.name) && !unit.isHidden()){
                units.add(unit);
            }
        }

        Seq<UnlockableContent> allItems = new Seq<>();
        allItems.addAll(blocks);
        allItems.addAll(units);

        ObjectSet<String> chosen = new ObjectSet<>();
        if(draft.all){
            for(UnlockableContent c : allItems) chosen.add(c.name);
        }else if(draft.selected != null){
            chosen.addAll(draft.selected);
        }

        //The landing core and its core unit are always selected and hidden.
        chosen.add(fixedCore.name);
        for(UnitType coreUnit : coreUnits) chosen.add(coreUnit.name);

        boolean phone = Core.app.isAndroid();
        boolean phonePortrait = phone && uiWidth() < uiHeight();
        boolean phoneLandscape = phone && !phonePortrait;

        float contentW = Math.max(240f, Math.min(900f, uiWidth() - 30f - safeLeft - safeRight));
        cont.top().left();
        Table headerActions = new Table();
        headerActions.button("返回", Icon.left, () -> {
            mode = 0;
            rebuild();
        }).size(actionWidth(118f), 40f);
        addHeader("科技选择", "自定义星球科技树 · 可任选建筑 / 兵种，也可一键加入整个星球的科技", headerActions);
        Table techBody = new Table();
        techBody.top().left();

        Table quick = new Table();

        TextButton all = quick.button("全部科技", Styles.flatTogglet, () -> {
            draft.all = true;
            draft.selected = new String[0];
            rebuild();
        }).size(150f, 38f).padRight(6f).get();
        all.setChecked(draft.all);

        quick.button("清空", Icon.cancel, () -> {
            draft.all = false;
            draft.selected = new String[0];
            rebuild();
        }).size(130f, 38f).padRight(12f);

        quick.add("一键加入整个星球科技树：").color(Color.lightGray).padRight(6f);

        Seq<TextButton> treeButtons = new Seq<>();
        Seq<Planet> treePlanets = new Seq<>();
        Seq<Image> treeHighlights = new Seq<>();
        ObjectMap<String, ImageButton> techButtons = new ObjectMap<>();
        ObjectMap<String, Image> techHighlights = new ObjectMap<>();

        int quickIndex = 0;
        for(Planet p : content.planets()){
            //Custom planets are not vanilla/mod tech-tree roots.
            if(p.techTree == null || PlanetForgeMod.planetDataById.containsKey(p.name)) continue;

            TextButton treeButton = new TextButton(p.localizedName, Styles.flatt);
            treeButton.clicked(() -> {
                ObjectSet<String> names = treeContent(p);
                boolean selected = treeContains(chosen, p);

                if(draft.all){
                    //Materialize the implicit "all selected" state before toggling.
                    for(UnlockableContent item : allItems) chosen.add(item.name);
                    draft.all = false;
                    selected = true;
                }

                if(selected){
                    for(String name : names){
                        if(name.equals(fixedCore.name)) continue;

                        boolean fixedUnit = false;
                        for(UnitType coreUnit : coreUnits){
                            if(coreUnit.name.equals(name)){
                                fixedUnit = true;
                                break;
                            }
                        }
                        if(fixedUnit) continue;

                        boolean usedByOtherTree = false;
                        for(Planet other : treePlanets){
                            if(other == p) continue;
                            if(treeContains(chosen, other) && treeContent(other).contains(name)){
                                usedByOtherTree = true;
                                break;
                            }
                        }
                        if(!usedByOtherTree) chosen.remove(name);
                    }
                }else{
                    for(String name : names) chosen.add(name);
                }

                String[] namesArray = new String[chosen.size];
                int nameIndex = 0;
                for(String name : chosen) namesArray[nameIndex++] = name;
                draft.selected = namesArray;
                refreshTechButtons(treeButtons, treePlanets, treeHighlights, techButtons, techHighlights, chosen);
            });

            boolean treeSelected = treeContains(chosen, p);
            treeButton.setColor(treeSelected ? Pal.accent : Color.white);

            Image treeHighlight = new Image(Tex.whiteui);
            treeHighlight.setColor(Pal.accent);
            treeHighlight.visible = treeSelected;

            treeButtons.add(treeButton);
            treePlanets.add(p);
            treeHighlights.add(treeHighlight);

            quick.add(new Stack(treeHighlight, treeButton)).size(160f, 38f).padRight(4f);

            if(++quickIndex % 4 == 0) quick.row();
        }

        if(phone || uiWidth() < 900f){
            ScrollPane quickPane = new ScrollPane(quick);
            quickPane.setFadeScrollBars(false);
            quickPane.setScrollingDisabled(false, true);
            cont.add(quickPane).width(Math.min(1500f, uiWidth() - 30f)).height(80f).center().row();
        }else{
            cont.add(quick).width(contentW).center().row();
        }

        Table tech = new Table();
        tech.top().left();

        addTechSection(tech, "建筑", blocks, allItems, chosen, draft, treeButtons, treePlanets, treeHighlights, techButtons, techHighlights);
        addTechSection(tech, "兵种", units, allItems, chosen, draft, treeButtons, treePlanets, treeHighlights, techButtons, techHighlights);

        ScrollPane pane = new ScrollPane(tech);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(false, false);
        float paneW = phoneLandscape ? Math.max(320f, uiWidth() - 280f)
            : phone ? Math.min(1200f, uiWidth() - 40f) : contentW;
        float paneH = Math.min(phone ? (phoneLandscape ? 600f : 380f) : 450f, Math.max(180f, uiHeight() - 210f));
        if(!phoneLandscape){
            if(phone){
                cont.add(pane).size(paneW, paneH).center().padTop(6f).row();
            }else{
                cont.add(pane).size(paneW, paneH).center().padTop(6f).row();
            }
        }

        TextButton[] resetButton = new TextButton[1];

        Table actions = new Table();
        actions.button("返回", Icon.left, () -> {
            mode = 0;
            rebuild();
        }).size(210f, 50f).padRight(8f);
        if(phoneLandscape) actions.row();

        resetButton[0] = actions.button("重置科技解锁", Icon.cancel, () -> {
            //A real popup instead of an invisible placeholder; the dim layer is
            //only ~25% opaque so the game remains visible behind it.
            BaseDialog warning = new BaseDialog("警告");
            warning.background(Styles.black3);
            warning.cont.background(Styles.black3);
            Label label = new Label(
                "[scarlet]⚠ 此处科技与其他星球同步，谨慎清理！\n" +
                "清除解锁记录会影响全局研究进度，其他星球也会跟着回退。");
            label.setWrap(true);
            label.setAlignment(Align.center);
            warning.cont.add(label).width(Math.min(620f, uiWidth() - 40f)).pad(16f).row();
            Table buttons = new Table();
            buttons.button("取消", Icon.cancel, warning::hide).size(150f, 42f).padRight(8f);
            buttons.button("确认重置", Icon.ok, () -> {
                for(UnlockableContent c : allItems){
                    if(draft.all || chosen.contains(c.name)){
                        c.clearUnlock();
                    }
                }
                Core.settings.forceSave();
                warning.hide();
                ui.showInfoFade("已重置解锁记录，可以重新研究。");
                rebuild();
            }).size(170f, 42f);
            warning.cont.add(buttons).padTop(8f).row();
            warning.show();
        }).size(210f, 50f).padRight(8f).get();

        //Landscape phone: one per row. Portrait phone: 2x2. PC: one row.
        if(phoneLandscape || phonePortrait || (!phone && uiWidth() < 920f)) actions.row();

        actions.button("一键解锁本星球", Icon.lockOpen, () -> {
            int count = 0;
            for(UnlockableContent c : allItems){
                if(draft.all || chosen.contains(c.name)){
                    c.quietUnlock();
                    count++;
                }
            }
            Core.settings.forceSave();
            ui.showInfoFade("已解锁本星球科技树 " + count + " 项（与其他星球共享解锁状态）。", 8f);
        }).size(210f, 50f).padRight(8f);
        if(phoneLandscape) actions.row();

        actions.button("保存科技", Icon.ok, () -> {
            String[] selectedNames;
            if(draft.all){
                selectedNames = new String[0];
            }else{
                selectedNames = new String[chosen.size];
                int si = 0;
                for(String name : chosen) selectedNames[si++] = name;
            }
            draft.selected = selectedNames;
            draft.customized = true;

            if(PlanetForgeMod.activeData != null){
                PlanetForgeMod.activeData.tech = draft.copy();
            }
            PlanetTechTreeBuilder.rebuild(PlanetForgeMod.planet, draft);
            PlanetForgeMod.applyTechFilter(PlanetForgeMod.planet, draft);
            PlanetForgeMod.savePlanets();

            //Nudge the HUD's planet watcher so it rebuilds the block palette immediately.
            Planet oldRulesPlanet = state.rules.planet;
            if(state.isGame() && oldRulesPlanet != null){
                state.rules.planet = Planets.sun;
                Core.app.post(() -> state.rules.planet = oldRulesPlanet);
            }

            mode = 0;
            rebuild();
            ui.showInfoFade("科技已保存；如果建造菜单未刷新，请重新进入区块或重启游戏。", 10f);
        }).size(210f, 50f);

        if(phoneLandscape){
            Table body = new Table();
            body.add(pane).size(paneW, paneH).top().left();
            body.add(actions).top().padLeft(12f);
            cont.add(body).center().top().padTop(6f).row();
        }else{
            cont.add(actions).width(contentW).center().padTop(10f).row();
        }
    }

    private static Team nextTeam(Team current){
        Team[] teams = Team.baseTeams;
        int index = 0;
        for(int i = 0; i < teams.length; i++){
            if(teams[i] == current){
                index = i;
                break;
            }
        }
        return teams[(index + 1) % teams.length];
    }

    private ObjectSet<String> treeContent(Planet p){
        ObjectSet<String> names = new ObjectSet<>();
        if(p == null || p.techTree == null) return names;

        p.techTree.each(node -> {
            UnlockableContent c = node.content;
            if(c == null || c instanceof SectorPreset || c instanceof Planet) return;
            if(c instanceof Block || c instanceof UnitType) names.add(c.name);
        });

        return names;
    }

    private boolean treeContains(ObjectSet<String> chosen, Planet p){
        ObjectSet<String> names = treeContent(p);
        if(names.isEmpty()) return false;

        for(String name : names){
            if(!chosen.contains(name)) return false;
        }
        return true;
    }

    private void refreshTechButtons(Seq<TextButton> treeButtons, Seq<Planet> treePlanets,
                                    Seq<Image> treeHighlights, ObjectMap<String, ImageButton> techButtons,
                                    ObjectMap<String, Image> techHighlights, ObjectSet<String> chosen){
        for(int i = 0; i < treeButtons.size; i++){
            boolean selected = treeContains(chosen, treePlanets.get(i));
            treeButtons.get(i).setChecked(selected);
            treeButtons.get(i).setColor(selected ? Pal.accent : Color.white);
            treeHighlights.get(i).visible = selected;
        }
        for(var entry : techButtons.entries()){
            entry.value.setChecked(chosen.contains(entry.key));
        }
        for(var entry : techHighlights.entries()){
            entry.value.visible = chosen.contains(entry.key);
        }
    }

    private void addTechSection(Table table, String title, Seq<UnlockableContent> list,
                                Seq<UnlockableContent> allItems, ObjectSet<String> chosen, TechConfig draft,
                                Seq<TextButton> treeButtons, Seq<Planet> treePlanets,
                                Seq<Image> treeHighlights,
                                ObjectMap<String, ImageButton> techButtons,
                                ObjectMap<String, Image> techHighlights){
        if(list.isEmpty()) return;

        table.add("[accent]" + title).center().colspan(columns).padTop(8f).padBottom(4f).row();
        table.image().color(Pal.accent).height(2f).fillX().colspan(columns).padBottom(4f).row();

        int columns = Core.app.isAndroid() ? Mathf.clamp((int)((uiWidth() - 96f) / 54f), 4, 15) : 15;
        int index = 0;

        for(UnlockableContent c : list){
            ImageButton button = new ImageButton(new TextureRegionDrawable(c.uiIcon), Styles.clearNonei);
            button.resizeImage(32f);
            button.getImage().setScaling(Scaling.fit);
            button.setChecked(chosen.contains(c.name));

            Image highlight = new Image(Tex.whiteui);
            highlight.setColor(Pal.accent);
            highlight.visible = chosen.contains(c.name);

            Stack stack = new Stack(highlight, button);
            techHighlights.put(c.name, highlight);

            button.clicked(() -> {
                if(draft.all){
                    draft.all = false;
                    for(UnlockableContent item : allItems) chosen.add(item.name);
                }

                if(chosen.contains(c.name)){
                    chosen.remove(c.name);
                }else{
                    chosen.add(c.name);
                }

                button.setChecked(chosen.contains(c.name));

                String[] names = new String[chosen.size];
                int ni = 0;
                for(String n : chosen) names[ni++] = n;
                draft.selected = names;
                refreshTechButtons(treeButtons, treePlanets, treeHighlights, techButtons, techHighlights, chosen);
            });

            techButtons.put(c.name, button);
            table.add(stack).size(50f).pad(2f).tooltip(c.localizedName + "\n" + title);
            if(++index % columns == 0) table.row();
        }

        if(index % columns != 0) table.row();
    }
}
