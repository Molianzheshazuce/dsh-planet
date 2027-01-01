package dsh.planetforge;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.TextureRegion;
import arc.math.Mathf;
import arc.scene.Element;
import arc.scene.event.Touchable;
import arc.scene.style.TextureRegionDrawable;
import arc.scene.ui.Button;
import arc.scene.ui.Label;
import arc.scene.ui.ScrollPane;
import arc.scene.ui.TextButton;
import arc.scene.ui.TextField;
import arc.scene.ui.layout.Table;
import arc.struct.Seq;
import arc.util.Align;
import arc.util.Time;
import mindustry.gen.Icon;
import mindustry.ui.FileChooser;
import mindustry.ui.Fonts;
import mindustry.ui.Styles;
import mindustry.world.Block;
import mindustry.world.blocks.distribution.StackConveyor;

import static mindustry.Vars.*;

/** Per-connection / per-frame texture animation editor for custom Conveyor blocks. */
public class ConveyorVisualEditor extends Table{
    private static final String[] ROW_LABELS = {
        "1 直行/右输出", "2 弯道", "3 直行·下", "4 全连接", "5 直行·上", "6 备用 6", "7 备用 7"
    };

    private final Block owner;
    private final ConveyorVisualData data;
    private final Preview preview = new Preview();
    private final boolean stacked;
    private int previewRow = 0;
    private int previewState = 0;
    private final Seq<TextButton> rowButtons = new Seq<>();
    private final Seq<TextButton> stateButtons = new Seq<>();
    private final Seq<String> stateLabels = new Seq<>();
    private final Seq<Integer> stateValues = new Seq<>();

    public ConveyorVisualEditor(Block owner, ConveyorVisualData data){
        this.owner = owner;
        this.data = data == null ? new ConveyorVisualData() : data;
        this.stacked = WorkshopContent.stackConveyor(owner) || owner instanceof StackConveyor;
        ensure(data);
        build();
    }

    private static void ensure(ConveyorVisualData data){
        if(data.tiles == null) data.tiles = new String[ConveyorVisualData.ROWS][ConveyorVisualData.MAX_FRAMES];
        data.frames = Mathf.clamp(data.frames, 1, ConveyorVisualData.MAX_FRAMES);
    }

    private void build(){
        clearChildren();
        top().left();
        rowButtons.clear();
        stateButtons.clear();
        stateLabels.clear();
        stateValues.clear();
        if(stacked){
            buildStacked();
            return;
        }

        add(new Label("传送带贴图动画")).color(Color.valueOf("ffd37a")).left().row();
        add(new Label("每一行对应一种连接图案；每行按帧数显示可导入格子，连接时逐帧播放。"))
            .color(Color.lightGray).left().wrap().padBottom(3f).row();

        Table previewWrap = new Table();
        previewWrap.background(Styles.black);
        previewWrap.add(preview).grow();
        add(previewWrap).growX().height(145f).padBottom(3f).row();

        Table controls = new Table();
        controls.left();

        Table frameRow = new Table();
        frameRow.left();
        frameRow.add(new Label("帧数")).color(Color.lightGray).padRight(4f);
        TextField framesField = new TextField(String.valueOf(Math.max(1, data.frames)));
        framesField.setMaxLength(3);
        frameRow.add(framesField).width(48f).height(34f).padRight(4f);
        frameRow.button("应用帧数", Icon.ok, () -> {
            try{
                data.frames = Mathf.clamp(Integer.parseInt(framesField.getText().trim()),
                    1, ConveyorVisualData.MAX_FRAMES);
            }catch(Throwable ignored){
                data.frames = Mathf.clamp(data.frames, 1, ConveyorVisualData.MAX_FRAMES);
            }
            rebuildSelf();
        }).height(34f).padRight(10f);
        controls.add(frameRow).left().row();

        Table fpsRow = new Table();
        fpsRow.left();
        addLabeledField(fpsRow, "帧率 FPS", data.fps, v -> data.fps = Math.max(0.1f, v));
        addLabeledField(fpsRow, "缩放", data.tileScale, v -> data.tileScale = Math.max(0.01f, v));
        controls.add(fpsRow).left().row();
        Table offRow = new Table();
        offRow.left();
        addLabeledField(offRow, "偏移 X", data.tileOffsetX, v -> data.tileOffsetX = v);
        addLabeledField(offRow, "偏移 Y", data.tileOffsetY, v -> data.tileOffsetY = v);
        controls.add(offRow).left().row();

        add(controls).growX().padBottom(4f).row();

        Table grid = new Table();
        grid.top().left();
        grid.add(new Label("连接情况")).color(Color.lightGray).width(112f).left();
        for(int f = 0; f < data.frames; f++){
            grid.add(new Label("帧 " + (f + 1))).color(Color.lightGray).width(78f).center();
        }
        grid.row();
        for(int r = 0; r < ConveyorVisualData.ROWS; r++){
            final int rowIndex = r;
            TextButton rowButton = grid.button((r == previewRow ? "▶ " : "") + ROW_LABELS[r], () -> {
                previewRow = rowIndex;
                refreshPreviewSelection();
            }).width(112f).height(38f).left().padRight(2f).get();
            rowButtons.add(rowButton);
            for(int f = 0; f < data.frames; f++){
                final int frameIndex = f;
                String file = data.tile(r, f);
                arc.scene.style.Drawable icon = Icon.add;
                if(file != null && !file.isEmpty()){
                    WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(file, 1, 1);
                    if(loaded != null && loaded.frames.length > 0){
                    icon = thumbnail(loaded.frames[0]);
                    }
                }
                grid.button("帧" + (f + 1), () -> importCell(rowIndex, frameIndex))
                    .width(78f).height(38f).pad(1f).get();
            }
            grid.button("清空本行", Icon.cancel, () -> {
                for(int f = 0; f < ConveyorVisualData.MAX_FRAMES; f++) data.setTile(rowIndex, f, "");
                rebuildSelf();
            }).height(38f).padLeft(3f).get();
            grid.row();
        }

        ScrollPane pane = new ScrollPane(grid);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(false, false);
        add(pane).growX().height(230f).padTop(2f).row();

        add(new Label("点击格子导入 PNG；空帧回退到基础/移动贴图。每行帧数由上方「帧数」统一控制。"))
            .color(Color.lightGray).left().wrap().padTop(3f).row();

        //旧版两层贴图仍保留在数据中作为空帧回退，不占编辑器主界面。
        add(new Label("基础贴图：" + (empty(data.baseTexture) ? "（无）" : data.baseTexture)))
            .color(Color.darkGray).left().wrap().row();
    }

    private void buildStacked(){
        add(new Label("堆叠传送带贴图")).color(Color.valueOf("ffd37a")).left().row();
        add(new Label("起始点 / 连接段 / 末尾输出点 / 边缘连接遮罩；开启时已自动导入原版堆叠贴图。"))
            .color(Color.lightGray).left().wrap().padBottom(3f).row();

        Table previewWrap = new Table();
        previewWrap.background(Styles.black);
        previewWrap.add(preview).grow();
        add(previewWrap).growX().height(145f).padBottom(3f).row();

        Table controls = new Table();
        controls.left();
        addLabeledField(controls, "偏移 X", data.tileOffsetX, v -> data.tileOffsetX = v);
        addLabeledField(controls, "偏移 Y", data.tileOffsetY, v -> data.tileOffsetY = v);
        addLabeledField(controls, "缩放", data.tileScale, v -> data.tileScale = Math.max(0.01f, v));
        add(controls).growX().padBottom(4f).row();

        addStackRow("起始点（装入 LOAD）", 1, 1);
        addStackRow("连接段（移动 MOVE）", 0, 0);
        addStackRow("末尾输出点（UNLOAD）", 2, 2);
        addStackRow("边缘 / 连接遮罩", 3, 0);

        add(new Label("点击缩略图/导入按钮替换 PNG；没有自定义堆叠贴图时回退原版 plastaniumConveyor 绘制。"))
            .color(Color.lightGray).left().wrap().padTop(3f).row();
    }

    private void addStackRow(String label, int kind, int state){
        String file = stackField(kind);
        arc.scene.style.Drawable icon = Icon.add;
        if(file != null && !file.isEmpty()){
            WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(file, 1, 1);
            if(loaded != null && loaded.frames.length > 0){
                icon = thumbnail(loaded.frames[0]);
            }
        }
        Table row = new Table();
        row.left();
        String baseLabel = label;
        TextButton stateButton = row.button((previewState == state ? "▶ " : "") + label, () -> {
            previewState = state;
            refreshPreviewSelection();
        }).width(178f).height(38f).padRight(3f).get();
        stateButtons.add(stateButton);
        stateLabels.add(baseLabel);
        stateValues.add(state);
        row.button(file == null || file.isEmpty() ? "导入" : "替换",
            () -> importStackTexture(kind)).width(110f).height(38f).padRight(3f);
        row.button("清除", Icon.cancel, () -> {
            setStackField(kind, "");
            rebuildSelf();
        }).height(38f);
        add(row).growX().padTop(2f).padBottom(2f).row();
    }

    private String stackField(int kind){
        return switch(kind){
            case 0 -> data.stackMoveTexture;
            case 1 -> data.stackLoadTexture;
            case 2 -> data.stackUnloadTexture;
            default -> data.stackEdgeTexture;
        };
    }

    private void setStackField(int kind, String value){
        switch(kind){
            case 0 -> data.stackMoveTexture = value;
            case 1 -> data.stackLoadTexture = value;
            case 2 -> data.stackUnloadTexture = value;
            default -> data.stackEdgeTexture = value;
        }
    }

    private void importStackTexture(int kind){
        String[] names = {"move", "load", "unload", "edge"};
        FileChooser.open("png").title("选择堆叠传送带贴图：" + names[kind]).submit(file -> Core.app.post(() -> {
            String saved = WorkshopVisual.importTexture(file,
                WorkshopContent.nameOf(owner) + "-stack-" + names[kind] + "-" + System.nanoTime());
            if(saved != null){
                setStackField(kind, saved);
                rebuildSelf();
            }else{
                ui.showInfoFade("导入失败：" + (WorkshopContent.lastError == null ? "" : WorkshopContent.lastError));
            }
        }));
    }

    private static boolean empty(String s){
        return s == null || s.isEmpty();
    }

    private void addLabeledField(Table row, String label, float value, FltSetter setter){
        row.add(new Label(label)).color(Color.lightGray).padRight(4f);
        TextField field = new TextField(String.valueOf(value));
        field.setMaxLength(16);
        field.changed(() -> {
            try{
                setter.set(Float.parseFloat(field.getText().trim()));
            }catch(Throwable ignored){
            }
        });
        row.add(field).width(72f).height(34f).padRight(8f);
    }

    private void rebuildSelf(){
        build();
    }

    private void refreshPreviewSelection(){
        for(int i = 0; i < rowButtons.size && i < ROW_LABELS.length; i++){
            rowButtons.get(i).setText((i == previewRow ? "▶ " : "") + ROW_LABELS[i]);
        }
        for(int i = 0; i < stateButtons.size; i++){
            stateButtons.get(i).setText((stateValues.get(i) == previewState ? "▶ " : "") + stateLabels.get(i));
        }
    }

    private static arc.scene.style.Drawable thumbnail(TextureRegion region){
        TextureRegionDrawable drawable = new TextureRegionDrawable(region);
        drawable.setMinWidth(24f);
        drawable.setMinHeight(24f);
        return drawable;
    }

    private void importCell(int row, int frame){
        FileChooser.open("png").title("选择连接 " + (row + 1) + " 的帧 " + (frame + 1)).submit(file -> Core.app.post(() -> {
            String saved = WorkshopVisual.importTexture(file,
                WorkshopContent.nameOf(owner) + "-conv-r" + (row + 1) + "-f" + (frame + 1));
            if(saved != null){
                data.setTile(row, frame, saved);
                rebuildSelf();
            }else{
                ui.showInfoFade("导入失败：" + (WorkshopContent.lastError == null ? "" : WorkshopContent.lastError));
            }
        }));
    }

    private interface FltSetter{
        void set(float value);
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
            if(stacked){
                drawStackedPreview();
                return;
            }

            int row = Mathf.clamp(previewRow, 0, ConveyorVisualData.ROWS - 1);
            int frames = Mathf.clamp(data.frames, 1, ConveyorVisualData.MAX_FRAMES);
            int frame = (int)Mathf.mod((Time.time / 60f) * Math.max(0.01f, data.fps), frames);
            String tileFile = data.tile(row, frame);
            WorkshopVisual.Loaded loaded = null;
            float ox = data.tileOffsetX, oy = data.tileOffsetY, scale = data.tileScale;
            if(tileFile != null && !tileFile.isEmpty()){
                loaded = WorkshopVisual.loadTexture(tileFile, 1, 1);
            }else if(data.baseTexture != null && !data.baseTexture.isEmpty()){
                loaded = WorkshopVisual.loadTexture(data.baseTexture, 1, 1);
                ox = data.baseOffsetX; oy = data.baseOffsetY; scale = data.baseScale;
            }else if(data.moveTexture != null && !data.moveTexture.isEmpty()){
                loaded = WorkshopVisual.loadTexture(data.moveTexture,
                    Math.max(1, data.moveFrames), Math.max(1, data.moveColumns));
                ox = data.moveOffsetX; oy = data.moveOffsetY; scale = data.moveScale;
            }
            TextureRegion region = loaded != null && loaded.frames.length > 0 ? loaded.frames[0] : null;
            if(region != null){
                float fit = Math.min(width * 0.62f, height * 0.72f) / Math.max(1, Math.max(region.width, region.height));
                float worldToUi = fit / Math.max(0.0001f, Draw.scl);
                Draw.rect(region, x + width * 0.5f + ox * worldToUi, y + height * 0.5f + oy * worldToUi,
                    region.width * fit * scale, region.height * fit * scale, 0f);
            }
            Draw.reset();
            String text = (region == null ? "尚未导入连接贴图" : "预览  ·  " + ROW_LABELS[row] + "  ·  帧 " + (frame + 1) + "/" + frames);
            Fonts.outline.draw(text, x + width * 0.5f, y + 14f, Color.lightGray, 0.72f, false, Align.center);
        }

        private void drawStackedPreview(){
            String main = previewState == 1 ? data.stackLoadTexture
                : previewState == 2 ? data.stackUnloadTexture : data.stackMoveTexture;
            WorkshopVisual.Loaded loaded = main == null || main.isEmpty() ? null
                : WorkshopVisual.loadTexture(main, 1, 1);
            TextureRegion region = loaded != null && loaded.frames.length > 0 ? loaded.frames[0] : null;
            if(region != null){
                float fit = Math.min(width * 0.62f, height * 0.72f) / Math.max(1, Math.max(region.width, region.height));
                float worldToUi = fit / Math.max(0.0001f, Draw.scl);
                Draw.rect(region, x + width * 0.5f + data.tileOffsetX * worldToUi,
                    y + height * 0.5f + data.tileOffsetY * worldToUi,
                    region.width * fit * data.tileScale, region.height * fit * data.tileScale, 0f);
            }
            if(data.stackEdgeTexture != null && !data.stackEdgeTexture.isEmpty()){
                WorkshopVisual.Loaded edge = WorkshopVisual.loadTexture(data.stackEdgeTexture, 1, 1);
                if(edge != null && edge.frames.length > 0){
                    TextureRegion er = edge.frames[0];
                    float fit = Math.min(width * 0.62f, height * 0.72f) / Math.max(1, Math.max(er.width, er.height));
                    Draw.rect(er, x + width * 0.5f, y + height * 0.5f,
                        er.width * fit * data.tileScale, er.height * fit * data.tileScale, 0f);
                }
            }
            Draw.reset();
            String[] labels = {"连接段 MOVE", "起始点 LOAD", "末尾输出 UNLOAD"};
            String text = region == null ? "尚未导入堆叠传送带贴图" : "预览  ·  " + labels[Mathf.clamp(previewState, 0, 2)];
            Fonts.outline.draw(text, x + width * 0.5f, y + 14f, Color.lightGray, 0.72f, false, Align.center);
        }
    }
}
