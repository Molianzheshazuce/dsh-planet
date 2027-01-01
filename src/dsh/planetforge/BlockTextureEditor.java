package dsh.planetforge;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.TextureRegion;
import arc.scene.Element;
import arc.scene.event.Touchable;
import arc.scene.style.Drawable;
import arc.scene.style.TextureRegionDrawable;
import arc.scene.ui.Image;
import arc.scene.ui.Label;
import arc.scene.ui.ScrollPane;
import arc.scene.ui.TextButton;
import arc.scene.ui.layout.Table;
import arc.struct.ObjectMap;
import arc.util.Align;
import arc.util.Scaling;
import mindustry.gen.Icon;
import mindustry.ui.FileChooser;
import mindustry.ui.Fonts;
import mindustry.ui.Styles;
import mindustry.world.Block;

import static mindustry.Vars.*;

/** Static per-region texture editor, including regions inside generator drawers. */
public class BlockTextureEditor extends Table{
    private final Block owner;
    private final BlockTextureData data;
    private final arc.struct.Seq<WorkshopContent.TextureSlot> slots;
    private final Preview preview = new Preview();
    private String selectedKey = "";
    private final ObjectMap<String, TextButton> slotButtons = new ObjectMap<>();

    public BlockTextureEditor(Block owner, BlockTextureData data){
        this.owner = owner;
        this.data = data == null ? new BlockTextureData() : data;
        this.slots = WorkshopContent.textureSlots(owner);
        for(WorkshopContent.TextureSlot slot : slots){
            if("region".equals(slot.key)){
                selectedKey = slot.key;
                break;
            }
        }
        if(selectedKey.isEmpty() && slots.size > 0) selectedKey = slots.get(0).key;
        build();
    }

    private void build(){
        clearChildren();
        top().left();
        add(new Label("建筑贴图编辑")).color(Color.valueOf("ffd37a")).left().growX().row();
        add(new Label("点击行选择预览；导入 PNG 后保存，空项回退原版 / 模板贴图。drawer.* 为发电机内部动画贴图。"))
            .color(Color.lightGray).left().growX().wrap().padBottom(3f).row();

        Table previewWrap = new Table();
        previewWrap.background(Styles.black);
        previewWrap.add(preview).grow();
        add(previewWrap).growX().height(130f).padBottom(3f).row();

        if(slots.size == 0){
            add(new Label("该建筑没有可编辑的直接 TextureRegion 字段。"))
                .color(Color.lightGray).left().growX().pad(8f).row();
            return;
        }

        Table list = new Table();
        list.top().left();
        slotButtons.clear();
        for(WorkshopContent.TextureSlot slot : slots){
            String key = slot.key;
            String file = data.get(key);
            TextureRegion region = currentOrCustom(slot);
            Table row = new Table();
            row.left();
            TextButton keyButton = row.button((key.equals(selectedKey) ? "▶ " : "") + key, () -> {
                selectedKey = key;
                for(ObjectMap.Entry<String, TextButton> entry : slotButtons){
                    entry.value.setText((entry.key.equals(selectedKey) ? "▶ " : "") + entry.key);
                }
            }).width(195f).height(38f).padRight(3f).get();
            slotButtons.put(key, keyButton);
            Table thumb = new Table();
            if(region != null && region.found()){
                Image image = new Image(new TextureRegionDrawable(region));
                image.setScaling(Scaling.fit);
                thumb.add(image).size(30f);
            }
            row.add(thumb).size(32f, 32f).padRight(3f);
            row.button(file == null || file.isEmpty() ? "导入" : "替换",
                () -> importTexture(slot)).width(80f).height(38f).padRight(3f);
            row.button("清除", Icon.cancel, () -> {
                data.set(key, "");
                rebuildSelf();
            }).height(38f);
            list.add(row).left().padTop(2f).padBottom(2f).row();
        }
        ScrollPane pane = new ScrollPane(list);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(false, false);
        add(pane).growX().height(230f).row();
    }

    private static Drawable thumbnail(TextureRegion region){
        TextureRegionDrawable drawable = new TextureRegionDrawable(region);
        drawable.setMinWidth(24f);
        drawable.setMinHeight(24f);
        return drawable;
    }

    private void rebuildSelf(){
        build();
    }

    private WorkshopContent.TextureSlot selectedSlot(){
        for(WorkshopContent.TextureSlot slot : slots){
            if(slot.key.equals(selectedKey)) return slot;
        }
        return null;
    }

    private TextureRegion currentOrCustom(WorkshopContent.TextureSlot slot){
        String file = data.get(slot.key);
        if(file != null && !file.isEmpty()){
            WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(file, 1, 1);
            if(loaded != null && loaded.frames.length > 0) return loaded.frames[0];
        }
        return slot.get();
    }

    private void importTexture(WorkshopContent.TextureSlot slot){
        FileChooser.open("png").title("选择 " + slot.key + " 贴图").submit(file -> Core.app.post(() -> {
            String safe = slot.key.replaceAll("[^a-zA-Z0-9._-]", "_");
            String saved = WorkshopVisual.importTexture(file,
                WorkshopContent.nameOf(owner) + "-tex-" + safe + "-" + System.nanoTime());
            if(saved != null){
                data.set(slot.key, saved);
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
            WorkshopContent.TextureSlot slot = selectedSlot();
            TextureRegion region = slot == null ? null : currentOrCustom(slot);
            if(region != null && region.found()){
                float fit = Math.min(width * 0.62f, height * 0.72f) / Math.max(1, Math.max(region.width, region.height));
                Draw.rect(region, x + width * 0.5f, y + height * 0.5f,
                    region.width * fit, region.height * fit, 0f);
            }
            Draw.reset();
            String text = region == null || !region.found()
                ? "尚未导入贴图" : "预览  ·  " + selectedKey;
            Fonts.outline.draw(text, x + width * 0.5f, y + 14f, Color.lightGray, 0.72f, false, Align.center);
        }
    }
}
