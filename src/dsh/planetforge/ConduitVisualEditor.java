package dsh.planetforge;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.TextureRegion;
import arc.math.Mathf;
import arc.scene.Element;
import arc.scene.event.Touchable;
import arc.scene.style.Drawable;
import arc.scene.style.TextureRegionDrawable;
import arc.scene.ui.Label;
import arc.scene.ui.ScrollPane;
import arc.scene.ui.TextButton;
import arc.scene.ui.layout.Table;
import arc.struct.Seq;
import arc.util.Align;
import mindustry.gen.Icon;
import mindustry.ui.FileChooser;
import mindustry.ui.Fonts;
import mindustry.ui.Styles;
import mindustry.world.blocks.liquid.Conduit;

import static mindustry.Vars.*;

/** Texture editor for custom Conduit blocks (per connection pattern, top/bottom shell + cap). */
public class ConduitVisualEditor extends Table{
    private static final String[] ROW_LABELS = {
        "0 直行 / 默认", "1 弯道", "2 直行·下", "3 全连接", "4 直行·上"
    };

    private final Conduit owner;
    private final ConduitVisualData data;
    private final Preview preview = new Preview();
    private int previewRow = 0;
    private final Seq<TextButton> rowButtons = new Seq<>();
    private TextButton capButton;

    public ConduitVisualEditor(Conduit owner, ConduitVisualData data){
        this.owner = owner;
        this.data = data == null ? new ConduitVisualData() : data;
        ensure(data);
        build();
    }

    private static void ensure(ConduitVisualData data){
        if(data.topTextures == null || data.topTextures.length < ConduitVisualData.ROWS){
            data.topTextures = new String[ConduitVisualData.ROWS];
        }
        if(data.bottomTextures == null || data.bottomTextures.length < ConduitVisualData.ROWS){
            data.bottomTextures = new String[ConduitVisualData.ROWS];
        }
    }

    private void build(){
        clearChildren();
        top().left();
        add(new Label("流体管道贴图编辑")).color(Color.valueOf("ffd37a")).left().row();
        add(new Label("每行对应一种连接图案，可分别替换上壳 / 下壳；液体动画仍使用原版流动贴图。"))
            .color(Color.lightGray).left().wrap().padBottom(3f).row();

        Table previewWrap = new Table();
        previewWrap.background(Styles.black);
        previewWrap.add(preview).grow();
        add(previewWrap).growX().height(140f).padBottom(3f).row();

        Table grid = new Table();
        grid.top().left();
        grid.add(new Label("连接图案")).color(Color.lightGray).width(108f).left();
        grid.add(new Label("上壳 top")).color(Color.lightGray).width(170f).center();
        grid.add(new Label("下壳 bottom")).color(Color.lightGray).width(170f).center();
        grid.row();
        rowButtons.clear();
        capButton = null;
        for(int r = 0; r < ConduitVisualData.ROWS; r++){
            final int row = r;
            TextButton rowButton = grid.button((r == previewRow ? "▶ " : "") + ROW_LABELS[r], () -> {
                previewRow = row;
                refreshPreviewSelection();
            }).width(108f).height(38f).left().padRight(2f).get();
            rowButtons.add(rowButton);
            addTextureCell(grid, row, true);
            addTextureCell(grid, row, false);
            grid.button("清空本行", Icon.cancel, () -> {
                data.topTextures[row] = "";
                data.bottomTextures[row] = "";
                rebuildSelf();
            }).height(38f).padLeft(3f);
            grid.row();
        }
        ScrollPane pane = new ScrollPane(grid);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(false, false);
        add(pane).growX().height(230f).padTop(2f).row();

        Table capRow = new Table();
        capRow.left();
        Drawable capIcon = Icon.add;
        String cap = data.capTexture == null ? "" : data.capTexture;
        if(!cap.isEmpty()){
            WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(cap, 1, 1);
            if(loaded != null && loaded.frames.length > 0) capIcon = thumbnail(loaded.frames[0]);
        }
        capButton = capRow.button((previewRow == 5 ? "▶ " : "") + "封口 / 连接端盖 cap", () -> {
            previewRow = 5;
            refreshPreviewSelection();
        }).width(278f).height(38f).padRight(2f).get();
        capRow.button(cap.isEmpty() ? "导入" : "替换", this::importCap).width(170f).height(38f).padRight(2f);
        capRow.button("清除", Icon.cancel, () -> {
            data.capTexture = "";
            rebuildSelf();
        }).height(38f);
        add(capRow).growX().padTop(4f).row();

        add(new Label("点击格子导入 PNG；未设置时使用原版 / 模板贴图。修改后切换标签 / 返回自动保存。"))
            .color(Color.lightGray).left().wrap().padTop(3f).row();
    }

    private void addTextureCell(Table grid, int row, boolean top){
        String[] arr = top ? data.topTextures : data.bottomTextures;
        String file = arr[row] == null ? "" : arr[row];
        Drawable icon = Icon.add;
        if(!file.isEmpty()){
            WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(file, 1, 1);
            if(loaded != null && loaded.frames.length > 0) icon = thumbnail(loaded.frames[0]);
        }
        grid.button(file.isEmpty() ? "导入" : "替换",
            () -> importTexture(row, top)).width(170f).height(38f).pad(1f);
    }

    private void rebuildSelf(){
        build();
    }

    private void refreshPreviewSelection(){
        for(int i = 0; i < rowButtons.size && i < ROW_LABELS.length; i++){
            rowButtons.get(i).setText((i == previewRow ? "▶ " : "") + ROW_LABELS[i]);
        }
        if(capButton != null){
            capButton.setText((previewRow == 5 ? "▶ " : "") + "封口 / 连接端盖 cap");
        }
    }

    private static Drawable thumbnail(TextureRegion region){
        TextureRegionDrawable drawable = new TextureRegionDrawable(region);
        drawable.setMinWidth(24f);
        drawable.setMinHeight(24f);
        return drawable;
    }

    private void importTexture(int row, boolean top){
        String[] arr = top ? data.topTextures : data.bottomTextures;
        FileChooser.open("png").title("选择 " + ROW_LABELS[Mathf.clamp(row, 0, 4)] + (top ? " 上壳" : " 下壳"))
            .submit(file -> Core.app.post(() -> {
                String saved = WorkshopVisual.importTexture(file,
                    WorkshopContent.nameOf(owner) + "-conduit-" + (top ? "top" : "bottom") + "-" + (row + 1));
                if(saved != null){
                    arr[row] = saved;
                    rebuildSelf();
                }else{
                    ui.showInfoFade("导入失败：" + (WorkshopContent.lastError == null ? "" : WorkshopContent.lastError));
                }
            }));
    }

    private void importCap(){
        FileChooser.open("png").title("选择管道封口贴图").submit(file -> Core.app.post(() -> {
            String saved = WorkshopVisual.importTexture(file,
                WorkshopContent.nameOf(owner) + "-conduit-cap");
            if(saved != null){
                data.capTexture = saved;
                rebuildSelf();
            }else{
                ui.showInfoFade("导入失败：" + (WorkshopContent.lastError == null ? "" : WorkshopContent.lastError));
            }
        }));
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
            WorkshopVisual.Loaded bottom = null, top = null, cap = null;
            if(previewRow == 5){
                if(data.capTexture != null && !data.capTexture.isEmpty()){
                    cap = WorkshopVisual.loadTexture(data.capTexture, 1, 1);
                }
            }else{
                int row = Mathf.clamp(previewRow, 0, ConduitVisualData.ROWS - 1);
                String bf = data.bottomTextures[row];
                String tf = data.topTextures[row];
                if(bf != null && !bf.isEmpty()) bottom = WorkshopVisual.loadTexture(bf, 1, 1);
                if(tf != null && !tf.isEmpty()) top = WorkshopVisual.loadTexture(tf, 1, 1);
            }
            TextureRegion br = bottom != null && bottom.frames.length > 0 ? bottom.frames[0] : null;
            TextureRegion tr = top != null && top.frames.length > 0 ? top.frames[0] : null;
            TextureRegion cr = cap != null && cap.frames.length > 0 ? cap.frames[0] : null;
            TextureRegion any = br != null ? br : tr != null ? tr : cr;
            if(any != null){
                float fit = Math.min(width * 0.62f, height * 0.72f) / Math.max(1, Math.max(any.width, any.height));
                if(br != null) Draw.rect(br, x + width * 0.5f, y + height * 0.5f, br.width * fit, br.height * fit, 0f);
                if(tr != null) Draw.rect(tr, x + width * 0.5f, y + height * 0.5f, tr.width * fit, tr.height * fit, 0f);
                if(cr != null) Draw.rect(cr, x + width * 0.5f, y + height * 0.5f, cr.width * fit, cr.height * fit, 0f);
            }
            Draw.reset();
            String text = any == null ? "尚未导入管道贴图"
                : previewRow == 5 ? "预览  ·  封口 / cap" : "预览  ·  " + ROW_LABELS[previewRow];
            Fonts.outline.draw(text, x + width * 0.5f, y + 14f, Color.lightGray, 0.72f, false, Align.center);
        }
    }
}
