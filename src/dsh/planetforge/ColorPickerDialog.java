package dsh.planetforge;

import arc.*;
import arc.func.*;
import arc.math.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import mindustry.gen.Tex;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;

/**
 * A standalone color picker dialog.
 *
 * On small screens (phones, narrow windows) this is the primary picker: it is
 * deliberately sized larger than the desktop side card, and the card has a
 * white 2px window border.  It only pops up while a color is being adjusted,
 * and it disappears on confirm, cancel, ESC or the Android system back key.
 * ESC/back never write a color back, so an accidental back press is safe.
 */
public class ColorPickerDialog extends BaseDialog{
    private final ColorPickerPanel panel;
    private @Nullable Cons<String> onConfirm;
    /** Called once when the dialog closes (confirm, cancel, ESC or back). */
    public @Nullable Runnable closed;

    public ColorPickerDialog(String label, String initialHex){
        super(label == null || label.isEmpty() ? "调色盘" : label);

        boolean smallScreen = Core.app.isAndroid() || uiWidth() < 900f || uiHeight() < 520f;

        background(Styles.black8);
        cont.background(Styles.black8);
        cont.margin(6f);

        panel = new ColorPickerPanel(null, initialHex, hex -> {
            if(onConfirm != null) onConfirm.get(hex);
            hide();
        }, this::hide);

        float width = smallScreen
            ? Mathf.clamp(uiWidth() - 48f, 250f, 760f)
            : Mathf.clamp(uiWidth() - 100f, 300f, 400f);
        float height = smallScreen
            ? Mathf.clamp(uiHeight() - 140f, 320f, 1100f)
            : 400f;

        //White 2px window border around the grey picker card.
        Table frame = new Table();
        frame.background(Tex.whiteui);
        frame.add(panel).size(width - 4f, height - 4f).pad(2f);

        Table wrapper = new Table();
        wrapper.add(frame).width(width).height(height);

        ScrollPane pane = new ScrollPane(wrapper);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);

        cont.add(pane).width(Math.min(width + 16f, uiWidth() - 16f))
            .maxHeight(Math.max(240f, uiHeight() - 90f)).pad(6f);

        //ESC / Android back closes this dialog without writing the color.
        closeOnBack();
        //On small screens the dialog can still cover the drawing area; let the
        //player drag it by its title instead of closing it.
        setMovable(true);
    }

    /** Shows the picker; {@code onConfirm} receives a 6-digit RRGGBB string. */
    public void show(Cons<String> onConfirm){
        this.onConfirm = onConfirm;
        show();
    }

    @Override
    public void hide(){
        super.hide();
        Runnable callback = closed;
        closed = null;
        if(callback != null) callback.run();
    }

    private float uiWidth(){
        float w = Core.graphics == null ? 1280f : Core.graphics.getWidth() / Scl.scl(1f);
        if(Core.scene != null && Core.scene.getWidth() > 4f){
            w = Math.min(w, Core.scene.getWidth());
        }
        return Math.max(240f, w);
    }

    private float uiHeight(){
        float h = Core.graphics == null ? 720f : Core.graphics.getHeight() / Scl.scl(1f);
        if(Core.scene != null && Core.scene.getHeight() > 4f){
            h = Math.min(h, Core.scene.getHeight());
        }
        return Math.max(240f, h);
    }
}
