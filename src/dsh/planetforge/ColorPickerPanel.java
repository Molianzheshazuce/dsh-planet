package dsh.planetforge;

import arc.*;
import arc.func.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.math.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.*;

/**
 * A self-contained HSV color picker.
 *
 * Layout follows the four requested directions:
 *   top    - color preview (and the RRGGBB value)
 *   bottom - brightness bar
 *   left   - saturation bar
 *   right  - hue palette wheel
 *
 * All four are linked: dragging any one of them rewrites the others and the
 * preview immediately.  The chosen RRGGBB value is only returned to the caller
 * when "确认" is pressed, so ESC / Android back can always cancel safely.
 */
public class ColorPickerPanel extends Table{
    private static final int WHEEL_SEGMENTS = 180;
    private static final int BAR_SEGMENTS = 48;

    private final Color current = new Color(Color.white);
    private float hue = 0f;          // 0..360
    private float saturation = 1f;   // 0..1
    private float value = 1f;        // 0..1

    private final Cons<String> onConfirm;
    private final Runnable onCancel;

    private final Image preview = new Image(Tex.whiteui);
    private final HueWheel wheel;
    private final ValueBar saturationBar;
    private final ValueBar brightnessBar;

    private final Label titleLabel;
    private final Label previewLabel = new Label("颜色预览");
    private final TextField hexField = new TextField("");
    private final Label hashLabel = new Label("#");
    private final Table hexRow = new Table();
    private boolean syncingHex;
    private final Label saturationLabel = new Label("饱和");
    private final Label saturationPct = new Label("100%");
    private final Label wheelLabel = new Label("调色盘");
    private final Label brightnessLabel = new Label("亮度");
    private final Label brightnessPct = new Label("100%");
    private final TextButton cancelButton = new TextButton("取消", Styles.flatt);
    private final TextButton confirmButton = new TextButton("确认", Styles.flatt);

    public ColorPickerPanel(String title, String initialHex, Cons<String> onConfirm, Runnable onCancel){
        this.onConfirm = onConfirm;
        this.onCancel = onCancel;
        this.wheel = new HueWheel(this);
        this.saturationBar = new ValueBar(this, true, 0f, 26f);
        this.brightnessBar = new ValueBar(this, false, 0f, 26f);
        this.titleLabel = new Label("调色盘" + (title == null || title.isEmpty() ? "" : " · " + title));
        this.titleLabel.setColor(Pal.accent);

        background(Styles.grayPanelDark);

        previewLabel.setColor(Color.lightGray);
        hashLabel.setColor(Pal.accent);
        saturationLabel.setColor(Color.lightGray);
        wheelLabel.setColor(Color.lightGray);
        brightnessLabel.setColor(Color.lightGray);
        saturationPct.setColor(Color.white);
        brightnessPct.setColor(Color.white);

        titleLabel.setAlignment(Align.left);
        previewLabel.setAlignment(Align.left);
        hashLabel.setAlignment(Align.right);
        saturationLabel.setAlignment(Align.left);
        wheelLabel.setAlignment(Align.left);
        brightnessLabel.setAlignment(Align.left);
        saturationPct.setAlignment(Align.left);
        brightnessPct.setAlignment(Align.left);

        cancelButton.clicked(this::cancel);
        confirmButton.clicked(this::confirm);

        //Absolute layout: the panel can be embedded in a dialog or placed in an
        //empty screen area without depending on nested Table cell sizing.
        addChild(titleLabel);
        addChild(previewLabel);
        addChild(preview);
        addChild(saturationLabel);
        addChild(saturationPct);
        addChild(saturationBar);
        addChild(wheelLabel);
        addChild(wheel);
        addChild(hexRow);
        addChild(brightnessLabel);
        addChild(brightnessBar);
        addChild(brightnessPct);
        addChild(cancelButton);
        addChild(confirmButton);

        //The hex value sits next to the wheel; '#' is a fixed prefix, the field
        //itself only holds RRGGBB and applies as soon as a valid value is typed.
        hexRow.add(hashLabel).padRight(3f);
        hexRow.add(hexField).growX();
        hexField.setMaxLength(8);
        hexField.setMessageText("RRGGBB");
        hexField.setTextFieldListener((field, c) -> applyHexText(field.getText()));

        setHex(initialHex);
    }

    @Override
    public float getPrefWidth(){
        return 380f;
    }

    @Override
    public float getPrefHeight(){
        return 400f;
    }

    @Override
    public void layout(){
        float w = getWidth(), h = getHeight();
        if(w < 10f || h < 10f) return;

        //Short panels (phones in landscape) use tighter spacing, but the bars stay
        //thick enough to touch comfortably.
        boolean small = h < 430f;
        float pad = Math.max(8f, Math.min(w, h) * 0.025f);
        float gap = small ? 5f : 8f;
        float labelH = Math.max(14f, h * 0.033f);
        float titleH = Math.max(16f, h * 0.042f);
        float fullW = w - pad * 2f;

        titleLabel.setBounds(pad, h - pad - titleH, fullW, titleH);

        float previewH = Mathf.clamp(h * 0.07f, 24f, 42f);
        float barH = Mathf.clamp(h * 0.085f, 34f, 52f);
        float pctW = Math.max(50f, w * 0.15f);
        float barW = Math.min(fullW - pctW - gap, Math.max(120f, w * 0.62f));
        float wheelD = Math.min(w * 0.50f, h * (small ? 0.26f : 0.32f));
        float minHexW = 92f;
        if(wheelD + gap + minHexW > fullW){
            wheelD = Math.max(64f, fullW - gap - minHexW);
        }

        float btnH = Math.max(38f, h * 0.062f);
        float btnY = pad;

        float brightLabelY = btnY + btnH + gap;
        float brightY = brightLabelY + labelH + 2f;

        float wheelLabelY = brightY + barH + gap;
        float wheelY = wheelLabelY + labelH + 2f;

        float satLabelY = wheelY + wheelD + gap;
        float satY = satLabelY + labelH + 2f;

        float previewY = satY + barH + gap;
        float previewLabelY = previewY + previewH + 2f;

        previewLabel.setBounds(pad, previewLabelY, fullW, labelH);
        preview.setBounds(pad, previewY, fullW, previewH);

        //Saturation is a horizontal bar, the same shape as brightness.
        saturationLabel.setBounds(pad, satLabelY, fullW - pctW, labelH);
        saturationBar.setBounds(pad, satY, barW, barH);
        saturationPct.setBounds(w - pad - pctW, satY, pctW, barH);

        wheelLabel.setBounds(pad, wheelLabelY, fullW, labelH);
        wheel.setBounds(pad, wheelY, wheelD, wheelD);

        float hexX = pad + wheelD + gap;
        float hexW = w - pad - hexX;
        hexRow.setBounds(hexX, wheelY + (wheelD - 34f) / 2f, hexW, 34f);

        brightnessLabel.setBounds(pad, brightLabelY, fullW - pctW, labelH);
        brightnessBar.setBounds(pad, brightY, barW, barH);
        brightnessPct.setBounds(w - pad - pctW, brightY, pctW, barH);

        float confirmW = Math.min(fullW * 0.32f, 190f);
        float cancelW = Math.min(fullW * 0.32f, 180f);
        confirmButton.setBounds(w - pad - confirmW, btnY, confirmW, btnH);
        cancelButton.setBounds(w - pad - confirmW - gap - cancelW, btnY, cancelW, btnH);
    }

    /** Applies a value typed into the hex field. Invalid text leaves the color untouched. */
    private void applyHexText(String text){
        if(syncingHex) return;
        Color parsed = parseHex(text);
        if(parsed == null) return;

        float[] hsv = parsed.toHsv(new float[3]);
        hue = hsv[0];
        saturation = Mathf.clamp(hsv[1]);
        value = Mathf.clamp(hsv[2]);
        refresh(false);

        String raw = text == null ? "" : text.trim();
        String normalized = hex(current);
        //The leading '#' is a fixed decoration, so the field only stores RRGGBB.
        if(raw.startsWith("#") || !normalized.equalsIgnoreCase(raw)){
            int cursor = hexField.getCursorPosition();
            syncingHex = true;
            hexField.setText(normalized);
            hexField.setCursorPosition(Math.min(cursor, normalized.length()));
            syncingHex = false;
        }
    }

    /** Starts from an existing field value. Invalid values fall back to white. */
    public void setHex(String hex){
        Color parsed = parseHex(hex);
        if(parsed == null) parsed = new Color(Color.white);

        float[] hsv = parsed.toHsv(new float[3]);
        hue = hsv[0];
        saturation = Mathf.clamp(hsv[1]);
        value = Mathf.clamp(hsv[2]);
        refresh();
    }

    public String getHex(){
        return hex(current);
    }

    private void refresh(){
        refresh(true);
    }

    private void refresh(boolean updateHexField){
        current.fromHsv(hue, saturation, value).a(1f);
        preview.setColor(current);
        if(updateHexField){
            syncingHex = true;
            hexField.setText(hex(current));
            hexField.setCursorPosition(0);
            syncingHex = false;
        }
        wheel.hue = hue;
        saturationBar.setValue(saturation);
        brightnessBar.setValue(value);
        saturationPct.setText(Math.round(saturation * 100f) + "%");
        brightnessPct.setText(Math.round(value * 100f) + "%");
    }

    private void setHue(float degrees){
        float next = degrees % 360f;
        if(next < 0f) next += 360f;
        hue = next;
        refresh();
    }

    private void setSaturation(float amount){
        saturation = Mathf.clamp(amount);
        refresh();
    }

    private void setValue(float amount){
        value = Mathf.clamp(amount);
        refresh();
    }

    private void confirm(){
        if(onConfirm != null) onConfirm.get(getHex());
    }

    private void cancel(){
        if(onCancel != null) onCancel.run();
    }

    /** Parses RRGGBB / #RRGGBB / RRGGBBAA and returns null when invalid. */
    public static Color parseHex(String value){
        if(value == null) return null;

        String text = value.trim();
        if(text.startsWith("#")) text = text.substring(1);
        if(!text.matches("[0-9a-fA-F]{6,8}")) return null;

        try{
            return Color.valueOf(text);
        }catch(Throwable ignored){
            return null;
        }
    }

    public static String hex(Color color){
        int r = Mathf.clamp((int)(color.r * 255f + 0.5f), 0, 255);
        int g = Mathf.clamp((int)(color.g * 255f + 0.5f), 0, 255);
        int b = Mathf.clamp((int)(color.b * 255f + 0.5f), 0, 255);
        return byteHex(r) + byteHex(g) + byteHex(b);
    }

    private static String byteHex(int value){
        String out = Integer.toHexString(value & 0xff);
        return out.length() == 1 ? "0" + out : out;
    }

    /* --------------------------------------------------------------------- */
    /* Preview                                                               */
    /* --------------------------------------------------------------------- */

    private static class ColorSwatch extends Element{
        final Color color = new Color(Color.white);

        ColorSwatch(){
            touchable = Touchable.disabled;
        }

        @Override
        public float getPrefWidth(){
            return 0f;
        }

        @Override
        public float getPrefHeight(){
            return 34f;
        }

        @Override
        public void draw(){
            float w = getWidth(), h = getHeight();
            if(w <= 1f || h <= 1f) return;

            //Fill.rect takes the CENTER, not the bottom-left corner.
            Draw.color(0f, 0f, 0f, 0.85f);
            Fill.rect(x + w / 2f, y + h / 2f, w + 2f, h + 2f);
            Draw.color(color);
            Fill.rect(x + w / 2f, y + h / 2f, w, h);
            Draw.color();
        }
    }

    /* --------------------------------------------------------------------- */
    /* Saturation / brightness bars                                          */
    /* --------------------------------------------------------------------- */

    private static class ValueBar extends Element{
        final ColorPickerPanel panel;
        final boolean saturationMode;
        float value = 1f;
        int pointer = -1;
        float prefWidth, prefHeight;

        ValueBar(ColorPickerPanel panel, boolean saturationMode, float prefWidth, float prefHeight){
            this.panel = panel;
            this.saturationMode = saturationMode;
            this.prefWidth = prefWidth;
            this.prefHeight = prefHeight;
            touchable = Touchable.enabled;
            addListener(new HandCursorListener());

            addListener(new InputListener(){
                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    if(ValueBar.this.pointer != -1) return false;
                    ValueBar.this.pointer = pointer;
                    apply(x, y);
                    return true;
                }

                @Override
                public void touchDragged(InputEvent event, float x, float y, int pointer){
                    apply(x, y);
                }

                @Override
                public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                    if(pointer == ValueBar.this.pointer) ValueBar.this.pointer = -1;
                }
            });
        }

        void setValue(float amount){
            value = Mathf.clamp(amount);
        }

        private void apply(float x, float y){
            float amount = getWidth() <= 0f ? 0f : x / getWidth();

            if(saturationMode){
                panel.setSaturation(amount);
            }else{
                panel.setValue(amount);
            }
        }

        @Override
        public float getPrefWidth(){
            return prefWidth;
        }

        @Override
        public float getPrefHeight(){
            return prefHeight;
        }

        @Override
        public void draw(){
            float w = getWidth(), h = getHeight();
            if(w <= 2f || h <= 2f) return;

            //Fill.rect(x, y, w, h) is centered on (x, y).
            Draw.color(0f, 0f, 0f, 0.8f);
            Fill.rect(x + w / 2f, y + h / 2f, w + 2f, h + 2f);

            for(int i = 0; i < BAR_SEGMENTS; i++){
                float from = i / (float)BAR_SEGMENTS;
                float to = (i + 1) / (float)BAR_SEGMENTS;
                float t = (from + to) * 0.5f;

                if(saturationMode){
                    //Left = grey, right = fully saturated at the current brightness.
                    Tmp.c1.fromHsv(panel.hue, t, panel.value);
                    Draw.color(Tmp.c1);
                    Fill.rect(x + w * (from + to) * 0.5f, y + h / 2f, w * (to - from) + 0.5f, h);
                }else{
                    //Left = black, right = the current hue/saturation at full brightness.
                    Tmp.c1.fromHsv(panel.hue, panel.saturation, t);
                    Draw.color(Tmp.c1);
                    Fill.rect(x + w * (from + to) * 0.5f, y + h / 2f, w * (to - from) + 0.5f, h);
                }
            }

            //Knob: black outline plus a white line so it stays visible on any color.
            float kx = x + w * value;
            Draw.color(0f, 0f, 0f, 0.9f);
            Fill.rect(kx, y + h / 2f, 6f, h + 4f);
            Draw.color(Color.white);
            Fill.rect(kx, y + h / 2f, 3f, h + 4f);

            Draw.color();
        }
    }

    /* --------------------------------------------------------------------- */
    /* Hue wheel                                                             */
    /* --------------------------------------------------------------------- */

    private static class HueWheel extends Element{
        final ColorPickerPanel panel;
        float hue;
        int pointer = -1;

        HueWheel(ColorPickerPanel panel){
            this.panel = panel;
            touchable = Touchable.enabled;
            addListener(new HandCursorListener());

            addListener(new InputListener(){
                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    if(HueWheel.this.pointer != -1) return false;
                    //Only start a drag inside the visible disc, not in the square corners.
                    float cx = getWidth() / 2f, cy = getHeight() / 2f;
                    float dx = x - cx, dy = y - cy;
                    float radius = Math.min(getWidth(), getHeight()) / 2f;
                    if(dx * dx + dy * dy > radius * radius) return false;

                    HueWheel.this.pointer = pointer;
                    panel.setHue(angle(x, y));
                    return true;
                }

                @Override
                public void touchDragged(InputEvent event, float x, float y, int pointer){
                    if(pointer != HueWheel.this.pointer) return;
                    panel.setHue(angle(x, y));
                }

                @Override
                public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                    if(pointer == HueWheel.this.pointer) HueWheel.this.pointer = -1;
                }
            });
        }

        private float angle(float x, float y){
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            double degrees = Math.toDegrees(Math.atan2(y - cy, x - cx));
            return (float)degrees;
        }

        @Override
        public float getPrefWidth(){
            return 116f;
        }

        @Override
        public float getPrefHeight(){
            return 116f;
        }

        @Override
        public void draw(){
            float w = getWidth(), h = getHeight();
            if(w <= 4f || h <= 4f) return;

            float cx = x + w / 2f, cy = y + h / 2f;
            float radius = Math.min(w, h) / 2f - 2f;

            //One wedge per hue step keeps the wheel crisp without any runtime texture.
            float step = 360f / WHEEL_SEGMENTS;
            for(int i = 0; i < WHEEL_SEGMENTS; i++){
                float a1 = (i * step) * Mathf.degRad;
                float a2 = ((i + 1) * step + 0.06f) * Mathf.degRad;

                Tmp.c1.fromHsv(i * step, 1f, 1f);
                Draw.color(Tmp.c1);
                Fill.tri(cx, cy,
                    cx + Mathf.cos(a1) * radius, cy + Mathf.sin(a1) * radius,
                    cx + Mathf.cos(a2) * radius, cy + Mathf.sin(a2) * radius);
            }

            Draw.color(0f, 0f, 0f, 0.65f);
            Lines.stroke(1.6f);
            Lines.circle(cx, cy, radius + 0.8f);

            //Marker at the current hue.
            float markerAngle = hue * Mathf.degRad;
            float mx = cx + Mathf.cos(markerAngle) * radius * 0.82f;
            float my = cy + Mathf.sin(markerAngle) * radius * 0.82f;

            Draw.color(0f, 0f, 0f, 0.9f);
            Fill.circle(mx, my, 5.6f);
            Draw.color(Color.white);
            Fill.circle(mx, my, 3.6f);

            //Small centre dot so the wheel always reads as a palette.
            Draw.color(0f, 0f, 0f, 0.55f);
            Fill.circle(cx, cy, 3.2f);

            Draw.color();
            Lines.stroke(1f);
        }
    }
}
