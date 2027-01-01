package dsh.planetforge;

import arc.files.Fi;
import arc.graphics.Color;
import arc.graphics.Pixmap;
import arc.graphics.PixmapIO;
import arc.util.Log;
import mindustry.ctype.Content;

/**
 * Optional, fully original "Smite-style" rig generator for the new turret
 * visual editor.  It does NOT read or copy vanilla Smite sprites or data: every
 * texture is generated procedurally from simple geometry in our own palette, and
 * the layer poses / drivers are a fresh design meant to be tweaked by hand.
 *
 * The rig uses the new node drivers to reproduce the three runtime phases:
 *   idle -> warmup deployment (warmup) -> shot kick and recovery (recoil).
 */
public class TurretVisualPreset{
    //Original palette (blue-grey armour + cyan energy + warm amber accents).
    private static final int DARK = rgba("0d131b");
    private static final int ARMOR = rgba("263444");
    private static final int STEEL = rgba("4d6178");
    private static final int LIGHT = rgba("a8c9e2");
    private static final int CYAN = rgba("4fe3ff");
    private static final int CYAN_DIM = rgba("257b96");
    private static final int AMBER = rgba("ffb347");
    private static final int AMBER_DIM = rgba("9a5d20");

    private static int rgba(String hex){
        Color c = Color.valueOf(hex);
        return Color.rgba8888(c.r, c.g, c.b, c.a);
    }

    public static boolean apply(Content owner, TurretVisualData data){
        if(owner == null || data == null) return false;
        try{
            String prefix = WorkshopContent.nameOf(owner) + "-smite-style";
            String base = texture(prefix, "base", 136, p -> drawBase(p));
            String core = texture(prefix, "core", 64, p -> drawCore(p));
            String mid = texture(prefix, "mid", 72, p -> drawMid(p));
            String blade = texture(prefix, "blade", 30, p -> drawBlade(p));
            String front = texture(prefix, "front", 32, p -> drawFront(p));
            String back = texture(prefix, "back", 44, p -> drawBack(p));
            String bar = texture(prefix, "bar", 44, p -> drawBar(p));
            String spine = texture(prefix, "spine", 22, p -> drawSpine(p));

            data.nodes = new TurretVisualData.Node[0];
            data.nextId = 1;
            data.originalImported = true;
            data.replaceTemplate = true;
            data.omittedEffectParts = 0;

            TurretVisualData.Node baseNode = add(data, false, -1, "底座（固定）", base);
            baseNode.followAim = false;

            TurretVisualData.Node body = add(data, false, -1, "主体 · 天谴试作", core);
            body.followAim = true;
            body.expanded = true;

            //Five muzzle markers: centre, two inner and two outer barrels.
            int[][] muzzles = {{0, 44}, {-16, 36}, {16, 36}, {-31, 24}, {31, 24}};
            for(int i = 0; i < muzzles.length; i++){
                TurretVisualData.Node e = add(data, true, body.id, "发射点 " + (i + 1), "");
                e.bodyX = muzzles[i][0];
                e.bodyY = muzzles[i][1];
            }

            //Mid plate sits in front of the core.
            TurretVisualData.Node midNode = add(data, false, body.id, "中段装甲", mid);
            midNode.bodyY = 2f;

            for(int side : new int[]{-1, 1}){
                String tag = side < 0 ? "左" : "右";
                boolean mirror = side < 0;

                //Under-wing: warmup pushes it outward.
                TurretVisualData.Node backG = add(data, false, body.id, "后翼·伸缩 " + tag, "");
                backG.bodyX = 24f * side;
                backG.bodyY = -14f;
                warmupKeys(backG, 24f * side, -14f, 24f * side + 9f * side, -14f);
                TurretVisualData.Node backN = add(data, false, backG.id, "后翼贴图 " + tag, back);
                backN.flipX = mirror;

                //Three energy bars per side: small outward slide when warm.
                float[] barY = {14f, 2f, -10f};
                for(int i = 0; i < barY.length; i++){
                    TurretVisualData.Node barG = add(data, false, body.id, "炮管条" + (i + 1) + "·伸缩 " + tag, "");
                    barG.bodyX = 31f * side;
                    barG.bodyY = barY[i];
                    warmupKeys(barG, 31f * side, barY[i], 31f * side + 4f * side, barY[i]);
                    TurretVisualData.Node barN = add(data, false, barG.id, "炮管条" + (i + 1) + " " + tag, bar);
                    barN.flipX = mirror;
                }

                //Main blades: warmup slides outward, child layer kicks back on recoil.
                TurretVisualData.Node bladeG = add(data, false, body.id, "主刃·伸缩 " + tag, "");
                bladeG.bodyX = 23f * side;
                bladeG.bodyY = -2f;
                warmupKeys(bladeG, 23f * side, -2f, 23f * side + 10f * side, -2f);
                TurretVisualData.Node bladeN = add(data, false, bladeG.id, "主刃·后坐 " + tag, blade);
                bladeN.flipX = mirror;
                recoilKeys(bladeN, 0f, -5f);

                //Front wings: forward + outward expansion, stronger recoil kick.
                TurretVisualData.Node frontG = add(data, false, body.id, "前翼·伸缩 " + tag, "");
                frontG.bodyX = 21f * side;
                frontG.bodyY = 20f;
                warmupKeys(frontG, 21f * side, 20f, 21f * side + 11f * side, 28f);
                TurretVisualData.Node frontN = add(data, false, frontG.id, "前翼·后坐 " + tag, front);
                frontN.flipX = mirror;
                recoilKeys(frontN, 0f, -9f);

                //Four spine fins per side: fan out and tilt when warm, kick on shot.
                for(int i = 0; i < 4; i++){
                    TurretVisualData.Node spG = add(data, false, body.id,
                        "脊刺" + (i + 1) + "·展开 " + tag, "");
                    float ex = (26f - i * 2f) * side;
                    float ey = -(10f + i * 5f);
                    warmupKeys(spG, 0f, 0f, ex, ey, -30f * i * side);
                    TurretVisualData.Node spN = add(data, false, spG.id,
                        "脊刺" + (i + 1) + "·后坐 " + tag, spine);
                    spN.flipX = mirror;
                    recoilKeys(spN, 0f, -3f, 30f * side);
                }
            }
            return true;
        }catch(Throwable t){
            Log.err("[dsh-planet] workshop: smite-style preset generation failed", t);
            return false;
        }
    }

    /* ------------------------------------------------------------------ */
    /* Rig helpers                                                         */
    /* ------------------------------------------------------------------ */

    private static TurretVisualData.Node add(TurretVisualData data, boolean emitter, int parent, String name, String texture){
        TurretVisualData.Node n = data.addNode(emitter, parent, name);
        n.texture = texture == null ? "" : texture;
        n.followAim = true;
        return n;
    }

    private static void warmupKeys(TurretVisualData.Node n, float sx, float sy, float ex, float ey){
        warmupKeys(n, sx, sy, ex, ey, 0f);
    }

    private static void warmupKeys(TurretVisualData.Node n, float sx, float sy, float ex, float ey, float angle){
        n.animMode = TurretVisualData.ANIM_WARMUP;
        TurretVisualData.Keyframe a = key(0f, sx, sy, 0f);
        TurretVisualData.Keyframe b = key(1f, ex, ey, angle);
        n.keys = new TurretVisualData.Keyframe[]{a, b};
    }

    private static void recoilKeys(TurretVisualData.Node n, float kickX, float kickY){
        recoilKeys(n, kickX, kickY, 0f);
    }

    private static void recoilKeys(TurretVisualData.Node n, float kickX, float kickY, float angle){
        n.animMode = TurretVisualData.ANIM_RECOIL;
        //t=0 is the instant after firing (recoil=1); t=1 is the recovered pose.
        TurretVisualData.Keyframe a = key(0f, kickX, kickY, angle);
        TurretVisualData.Keyframe b = key(1f, 0f, 0f, 0f);
        n.keys = new TurretVisualData.Keyframe[]{a, b};
    }

    private static TurretVisualData.Keyframe key(float time, float x, float y){
        TurretVisualData.Keyframe k = new TurretVisualData.Keyframe();
        k.time = time;
        k.x = x;
        k.y = y;
        return k;
    }

    private static TurretVisualData.Keyframe key(float time, float x, float y, float angle){
        TurretVisualData.Keyframe k = key(time, x, y);
        k.angle = angle;
        return k;
    }

    /* ------------------------------------------------------------------ */
    /* Original procedural PNG layer textures                              */
    /* ------------------------------------------------------------------ */

    private interface Painter{
        void draw(Pixmap p);
    }

    private static String texture(String prefix, String key, int size, Painter painter){
        String fileName = prefix + "-" + key + ".png";
        Fi target = WorkshopVisual.textureFolder().child(fileName);
        if(!target.exists()){
            Pixmap p = new Pixmap(size, size);
            p.fill(0x00000000);
            painter.draw(p);
            PixmapIO.writePng(target, p);
            p.dispose();
        }
        return fileName;
    }

    private static void drawBase(Pixmap p){
        int c = 68, r = 58;
        fillPoly(p, DARK, octagon(c, c, r));
        outlinePoly(p, rgba("0a0f15"), 2, octagon(c, c, r));
        fillPoly(p, ARMOR, octagon(c, c, r - 4));
        fillPoly(p, rgba("1c2733"), octagon(c, c, r - 10));
        fillPoly(p, STEEL, octagon(c, c, 34));
        fillPoly(p, rgba("141e28"), octagon(c, c, 28));
        //Corner bolts and machined edge highlights.
        int[][] bolts = {{30, 30}, {106, 30}, {30, 106}, {106, 106}, {68, 22}, {68, 114}, {22, 68}, {114, 68}};
        for(int[] b : bolts){
            fillCircle(p, b[0], b[1], 4, DARK);
            fillCircle(p, b[0] - 1, b[1] - 1, 2, LIGHT);
        }
        outlinePoly(p, rgba("6f8aa4"), 1, octagon(c, c, r - 4));
        for(int i = 0; i < 4; i++){
            int a = i * 90 + 45;
            int x = c + (int)Math.round(Math.cos(Math.toRadians(a)) * 46);
            int y = c + (int)Math.round(Math.sin(Math.toRadians(a)) * 46);
            drawLine(p, 68, 68, x, y, CYAN_DIM);
        }
        ring(p, c, c, 18, 2, CYAN_DIM);
    }

    private static void drawCore(Pixmap p){
        int c = 32;
        fillPoly(p, DARK, polygon(c, c, 27, 6, 30));
        outlinePoly(p, rgba("0a0f15"), 2, polygon(c, c, 27, 6, 30));
        fillPoly(p, ARMOR, polygon(c, c, 23, 6, 30));
        fillPoly(p, STEEL, polygon(c, c, 15, 8, 22.5f));
        fillPoly(p, rgba("131d27"), polygon(c, c, 11, 6, 30));
        fillCircle(p, c, c, 5, AMBER);
        fillCircle(p, c, c, 2, LIGHT);
        fillRect(p, c - 3, 8, 6, 10, CYAN);
        fillRect(p, c - 3, 46, 6, 10, CYAN);
        drawLine(p, 10, c, 24, c, CYAN_DIM);
        drawLine(p, 40, c, 54, c, CYAN_DIM);
    }

    private static void drawMid(Pixmap p){
        int[] pts = {8, 18, 20, 8, 52, 8, 64, 18, 64, 46, 52, 56, 20, 56, 8, 46};
        fillPoly(p, DARK, pts);
        outlinePoly(p, rgba("0a0f15"), 2, pts);
        fillPoly(p, ARMOR, inset(pts, 4));
        fillPoly(p, STEEL, inset(pts, 9));
        fillRect(p, 18, 30, 36, 4, rgba("101923"));
        fillRect(p, 20, 31, 32, 2, AMBER);
        fillRect(p, 26, 14, 5, 8, CYAN_DIM);
        fillRect(p, 41, 14, 5, 8, CYAN_DIM);
        fillRect(p, 26, 42, 5, 8, CYAN_DIM);
        fillRect(p, 41, 42, 5, 8, CYAN_DIM);
    }

    private static void drawBlade(Pixmap p){
        int[] pts = {15, 2, 24, 16, 23, 46, 29, 60, 22, 57, 18, 75, 15, 65,
            12, 75, 8, 57, 1, 60, 7, 46, 6, 16};
        fillPoly(p, DARK, pts);
        outlinePoly(p, rgba("080d13"), 2, pts);
        fillPoly(p, ARMOR, inset(pts, 3));
        fillPoly(p, STEEL, 15, 22, 19, 36, 16, 48, 12, 36);
        fillRect(p, 14, 16, 2, 34, LIGHT);
        fillRect(p, 13, 20, 4, 5, CYAN);
        fillRect(p, 13, 42, 4, 4, AMBER);
        drawLine(p, 15, 4, 15, 24, LIGHT);
    }

    private static void drawFront(Pixmap p){
        int[] pts = {16, 2, 29, 15, 26, 34, 16, 42, 6, 34, 3, 15};
        fillPoly(p, DARK, pts);
        outlinePoly(p, rgba("080d13"), 2, pts);
        fillPoly(p, ARMOR, inset(pts, 3));
        fillPoly(p, STEEL, inset(pts, 7));
        fillRect(p, 9, 25, 14, 3, AMBER_DIM);
        fillRect(p, 11, 26, 10, 1, AMBER);
        drawLine(p, 16, 7, 16, 18, CYAN);
        fillCircle(p, 16, 33, 3, CYAN_DIM);
    }

    private static void drawBack(Pixmap p){
        int[] pts = {2, 24, 11, 10, 39, 2, 42, 9, 29, 17, 35, 30, 21, 25, 8, 29};
        fillPoly(p, DARK, pts);
        outlinePoly(p, rgba("080d13"), 2, pts);
        fillPoly(p, ARMOR, inset(pts, 3));
        fillPoly(p, STEEL, inset(pts, 7));
        drawLine(p, 10, 20, 34, 8, CYAN_DIM);
        fillRect(p, 16, 17, 9, 2, AMBER);
    }

    private static void drawBar(Pixmap p){
        int w = p.width, h = p.height;
        fillRoundRect(p, 2, 1, w - 4, h - 2, 4, DARK);
        fillRoundRect(p, 4, 3, w - 8, h - 6, 3, ARMOR);
        fillRoundRect(p, 7, 4, w - 14, 3, 1, STEEL);
        fillRect(p, 9, 6, w - 18, 2, AMBER);
        fillRect(p, 12, 6, 6, 2, LIGHT);
        fillCircle(p, 6, h / 2, 2, CYAN_DIM);
        fillCircle(p, w - 7, h / 2, 2, CYAN_DIM);
    }

    private static void drawSpine(Pixmap p){
        int[] pts = {11, 2, 17, 19, 15, 48, 20, 66, 12, 59, 2, 66, 7, 48, 5, 19};
        fillPoly(p, DARK, pts);
        outlinePoly(p, rgba("080d13"), 2, pts);
        fillPoly(p, ARMOR, inset(pts, 3));
        fillPoly(p, STEEL, 11, 18, 14, 34, 11, 50, 8, 34);
        drawLine(p, 11, 5, 11, 30, CYAN);
        fillRect(p, 10, 36, 2, 10, AMBER);
        fillCircle(p, 11, 57, 2, CYAN);
    }

    /* ------------------------------------------------------------------ */
    /* Tiny pixel-art primitives                                           */
    /* ------------------------------------------------------------------ */

    private static int[] octagon(int cx, int cy, int r){
        int c = (int)Math.round(r * 0.4142f);
        return new int[]{
            cx - c, cy - r, cx + c, cy - r,
            cx + r, cy - c, cx + r, cy + c,
            cx + c, cy + r, cx - c, cy + r,
            cx - r, cy + c, cx - r, cy - c
        };
    }

    private static int[] polygon(int cx, int cy, float radius, int sides, float rotationDeg){
        int[] pts = new int[sides * 2];
        for(int i = 0; i < sides; i++){
            double a = Math.toRadians(rotationDeg + i * 360.0 / sides);
            pts[i * 2] = cx + (int)Math.round(Math.cos(a) * radius);
            pts[i * 2 + 1] = cy + (int)Math.round(Math.sin(a) * radius);
        }
        return pts;
    }

    private static int[] inset(int[] pts, int amount){
        int cx = 0, cy = 0, n = pts.length / 2;
        for(int i = 0; i < n; i++){
            cx += pts[i * 2];
            cy += pts[i * 2 + 1];
        }
        cx /= n;
        cy /= n;
        int[] out = new int[pts.length];
        for(int i = 0; i < n; i++){
            float dx = pts[i * 2] - cx, dy = pts[i * 2 + 1] - cy;
            float len = Math.max(1f, (float)Math.sqrt(dx * dx + dy * dy));
            float k = Math.max(0f, (len - amount) / len);
            out[i * 2] = cx + Math.round(dx * k);
            out[i * 2 + 1] = cy + Math.round(dy * k);
        }
        return out;
    }

    private static void fillPoly(Pixmap p, int color, int... pts){
        int n = pts.length / 2;
        if(n < 3) return;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for(int i = 0; i < n; i++){
            minY = Math.min(minY, pts[i * 2 + 1]);
            maxY = Math.max(maxY, pts[i * 2 + 1]);
        }
        minY = Math.max(0, minY);
        maxY = Math.min(p.height - 1, maxY);
        int[] xs = new int[n];
        for(int y = minY; y <= maxY; y++){
            int cnt = 0;
            for(int i = 0; i < n; i++){
                int j = (i + 1) % n;
                int x1 = pts[i * 2], y1 = pts[i * 2 + 1];
                int x2 = pts[j * 2], y2 = pts[j * 2 + 1];
                if((y1 <= y && y2 > y) || (y2 <= y && y1 > y)){
                    xs[cnt++] = x1 + (int)Math.round((double)(y - y1) * (x2 - x1) / (y2 - y1));
                }
            }
            java.util.Arrays.sort(xs, 0, cnt);
            for(int k = 0; k + 1 < cnt; k += 2){
                int x0 = Math.max(0, xs[k]);
                int x1 = Math.min(p.width - 1, xs[k + 1]);
                if(x1 >= x0) p.fillRect(x0, y, x1 - x0 + 1, 1, color);
            }
        }
    }

    private static void outlinePoly(Pixmap p, int color, int thickness, int... pts){
        int n = pts.length / 2;
        for(int i = 0; i < n; i++){
            int j = (i + 1) % n;
            for(int t = 0; t < thickness; t++){
                p.drawLine(pts[i * 2] + t, pts[i * 2 + 1], pts[j * 2] + t, pts[j * 2 + 1], color);
            }
        }
    }

    private static void fillRect(Pixmap p, int x, int y, int w, int h, int color){
        if(w <= 0 || h <= 0) return;
        int x0 = Math.max(0, x), y0 = Math.max(0, y);
        int x1 = Math.min(p.width, x + w), y1 = Math.min(p.height, y + h);
        if(x1 > x0 && y1 > y0) p.fillRect(x0, y0, x1 - x0, y1 - y0, color);
    }

    private static void fillRoundRect(Pixmap p, int x, int y, int w, int h, int r, int color){
        fillRect(p, x + r, y, w - r * 2, h, color);
        fillRect(p, x, y + r, w, h - r * 2, color);
        fillCircle(p, x + r, y + r, r, color);
        fillCircle(p, x + w - r - 1, y + r, r, color);
        fillCircle(p, x + r, y + h - r - 1, r, color);
        fillCircle(p, x + w - r - 1, y + h - r - 1, r, color);
    }

    private static void fillCircle(Pixmap p, int x, int y, int r, int color){
        p.fillCircle(x, y, r, color);
    }

    private static void drawLine(Pixmap p, int x1, int y1, int x2, int y2, int color){
        p.drawLine(x1, y1, x2, y2, color);
    }

    private static void ring(Pixmap p, int cx, int cy, int r, int thickness, int color){
        for(int i = 0; i < thickness; i++) p.drawCircle(cx, cy, r - i, color);
    }
}
