package dsh.planetforge;

import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.gl.*;
import arc.input.*;
import arc.math.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;

/**
 * Editable RGB888 equirectangular planet surface.
 *
 * The planet starts plain white; painting, importing an image or auto-generating
 * writes colours directly into this map.  The map is saved compressed into the
 * planet config and sampled by the planet generator.
 */
public class SurfaceCanvas extends WidgetGroup{
    public static final int BRUSH = 0, ERASER = 1, BUCKET = 2;

    private final int mapW, mapH;
    private final Pixmap pixmap;
    private final Texture texture;
    private final Image image;
    private final Color brush = new Color(Color.white);
    private final Color bucket = new Color(Color.white);

    private int tool = BRUSH;
    private float brushRadius = 8f;
    private float brushEdge = 0.85f;

    private int lastCol = -1, lastRow = -1;

    public SurfaceCanvas(int width, int height, byte[] rgb, Color brushColor, Color bucketColor){
        mapW = width;
        mapH = height;
        brush.set(brushColor);
        bucket.set(bucketColor);

        pixmap = new Pixmap(mapW, mapH);
        if(rgb != null && rgb.length == mapW * mapH * 3){
            for(int y = 0; y < mapH; y++){
                for(int x = 0; x < mapW; x++){
                    int i = (y * mapW + x) * 3;
                    pixmap.set(x, y, Color.rgba8888((rgb[i] & 0xff) / 255f,
                        (rgb[i + 1] & 0xff) / 255f, (rgb[i + 2] & 0xff) / 255f, 1f));
                }
            }
        }else{
            pixmap.fill(Color.white);
        }

        texture = new Texture(pixmap);
        //Painted maps are displayed smoothly now that the planet itself is textured.
        texture.setFilter(Texture.TextureFilter.linear);
        image = new Image(new TextureRegionDrawable(new TextureRegion(texture)));
        addChild(image);

        touchable = Touchable.enabled;
        addListener(new InputListener(){
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                int col = (int)(x / getWidth() * mapW);
                int row = (int)((1f - y / getHeight()) * mapH);
                if(col < 0 || col >= mapW || row < 0 || row >= mapH) return false;
                lastCol = col;
                lastRow = row;
                applyAt(col, row);
                return true;
            }

            @Override
            public void touchDragged(InputEvent event, float x, float y, int pointer){
                int col = Mathf.clamp((int)(x / getWidth() * mapW), 0, mapW - 1);
                int row = Mathf.clamp((int)((1f - y / getHeight()) * mapH), 0, mapH - 1);
                if(lastCol < 0){
                    lastCol = col;
                    lastRow = row;
                }
                int steps = Math.max(1, (int)Math.max(Math.abs(col - lastCol), Math.abs(row - lastRow)));
                for(int i = 0; i <= steps; i++){
                    float f = i / (float)steps;
                    applyAt(Math.round(Mathf.lerp(lastCol, col, f)), Math.round(Mathf.lerp(lastRow, row, f)));
                }
                lastCol = col;
                lastRow = row;
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                lastCol = lastRow = -1;
            }
        });
    }

    public byte[] dataRgb(){
        byte[] data = new byte[mapW * mapH * 3];
        Color tmp = Tmp.c1;
        for(int y = 0; y < mapH; y++){
            for(int x = 0; x < mapW; x++){
                tmp.rgba8888(pixmap.get(x, y));
                int i = (y * mapW + x) * 3;
                data[i] = (byte)Mathf.clamp(Math.round(tmp.r * 255f), 0, 255);
                data[i + 1] = (byte)Mathf.clamp(Math.round(tmp.g * 255f), 0, 255);
                data[i + 2] = (byte)Mathf.clamp(Math.round(tmp.b * 255f), 0, 255);
            }
        }
        return data;
    }

    public int width(){
        return mapW;
    }

    public int height(){
        return mapH;
    }

    public void setBrushColor(Color color){
        brush.set(color);
    }

    public void setBucketColor(Color color){
        bucket.set(color);
    }

    public void setTool(int tool){
        this.tool = tool;
    }

    public void setBrushRadius(float radius){
        this.brushRadius = Mathf.clamp(radius, 1f, Math.min(mapW, mapH) / 2f);
    }

    public void setBrushEdge(float edge){
        this.brushEdge = Mathf.clamp(edge, 0f, 1f);
    }

    /** Fills the whole map with a two-colour generated terrain. */
    public void autoGenerate(Color a, Color b){
        byte[] rgb = ForgePlanetGenerator.buildAutoSurface(mapW, mapH, a, b);
        for(int y = 0; y < mapH; y++){
            for(int x = 0; x < mapW; x++){
                int i = (y * mapW + x) * 3;
                pixmap.set(x, y, Color.rgba8888((rgb[i] & 0xff) / 255f,
                    (rgb[i + 1] & 0xff) / 255f, (rgb[i + 2] & 0xff) / 255f, 1f));
            }
        }
        texture.draw(pixmap, 0, 0);
    }

    /** Stretches the image to fill the whole surface. */
    public void importImage(Pixmap source){
        if(source == null) return;
        int sw = source.getWidth(), sh = source.getHeight();
        if(sw <= 0 || sh <= 0) return;

        for(int y = 0; y < mapH; y++){
            int sy = Mathf.clamp((int)((y + 0.5f) / mapH * sh), 0, sh - 1);
            for(int x = 0; x < mapW; x++){
                int sx = Mathf.clamp((int)((x + 0.5f) / mapW * sw), 0, sw - 1);
                pixmap.set(x, y, source.get(sx, sy));
            }
        }
        texture.draw(pixmap, 0, 0);
        source.dispose();
    }

    @Override
    public void layout(){
        image.setBounds(0f, 0f, getWidth(), getHeight());
    }

    private void applyAt(int col, int row){
        if(tool == BUCKET){
            bucket(col, row);
        }else{
            paintBrush(col, row);
        }
        texture.draw(pixmap, 0, 0);
    }

    private void paintBrush(int col, int row){
        int r = Math.max(1, Math.round(brushRadius));
        Color target = tool == ERASER ? Color.white : brush;
        Color current = Tmp.c1;
        Color result = Tmp.c2;

        for(int y = row - r; y <= row + r; y++){
            if(y < 0 || y >= mapH) continue;
            for(int x = col - r; x <= col + r; x++){
                int wx = (x % mapW + mapW) % mapW;
                float dist = Mathf.dst(x - col, y - row);
                if(dist > r) continue;

                float falloff = Mathf.clamp(1f - dist / (r + 1f));
                float alpha = Mathf.lerp(falloff, 1f, brushEdge) * 0.92f;
                current.rgba8888(pixmap.get(wx, y));
                result.set(current).lerp(target, alpha);
                pixmap.set(wx, y, result.rgba8888());
            }
        }
    }

    private void bucket(int col, int row){
        int target = bucket.rgba8888();
        int start = pixmap.get(col, row);
        if(start == target) return;

        boolean[] seen = new boolean[mapW * mapH];
        IntSeq stack = new IntSeq();
        stack.add(row * mapW + col);
        seen[row * mapW + col] = true;

        while(stack.size > 0){
            int index = stack.pop();
            int y = index / mapW, x = index % mapW;
            int value = pixmap.get(x, y);
            if(!similar(value, start)) continue;
            pixmap.set(x, y, target);

            push(stack, seen, x - 1, y);
            push(stack, seen, x + 1, y);
            push(stack, seen, x, y - 1);
            push(stack, seen, x, y + 1);
        }
    }

    private boolean similar(int a, int b){
        int ar = (a >>> 24) & 0xff, ag = (a >>> 16) & 0xff, ab = (a >>> 8) & 0xff;
        int br = (b >>> 24) & 0xff, bg = (b >>> 16) & 0xff, bb = (b >>> 8) & 0xff;
        return Math.abs(ar - br) + Math.abs(ag - bg) + Math.abs(ab - bb) <= 30;
    }

    private void push(IntSeq stack, boolean[] seen, int x, int y){
        if(y < 0 || y >= mapH) return;
        x = (x % mapW + mapW) % mapW;
        int index = y * mapW + x;
        if(!seen[index]){
            seen[index] = true;
            stack.add(index);
        }
    }

    public void dispose(){
        texture.dispose();
        pixmap.dispose();
    }
}
