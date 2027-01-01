package dsh.planetforge;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.event.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import arc.util.noise.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.type.*;
import mindustry.ui.Fonts;

/**
 * A small, self-contained 3D-looking globe for picking a sector.
 *
 * The planet surface is ray-cast into a texture (painted map + soft lighting)
 * and the sector grid is projected on top of it, so the editor preview shows the
 * same colours the planet will have in game. Drag to rotate, click to select.
 */
public class PlanetGlobe extends WidgetGroup{
    private static final Color SELECTED = Color.valueOf("ffd84a");
    private static final Color ASSIGNED = Color.valueOf("5fd18f");
    private static final Color EDGE = Color.valueOf("a9d7e8");
    private static final Color BASE = Color.valueOf("0b2033");

    /** Size of the ray-cast globe texture. Higher = smoother, but slower to redraw. */
    private static final int TEX_SIZE = 320;

    public int selected;
    public @Nullable Sector hovered;

    private final Runnable onChange;
    private final Sector[] sectors;
    private final Color[] cellColors;
    private final float[] sx, sy, depth;
    private final float[] cornerX = new float[6], cornerY = new float[6], cornerZ = new float[6];
    private final float[] projected = new float[3];
    private final float[] starX = new float[48], starY = new float[48], starA = new float[48];

    private float yaw, pitch;
    private float lastX, lastY;
    private boolean dragged;

    private @Nullable Texture globeTexture;
    private @Nullable Pixmap globePixmap;
    private @Nullable TextureRegion globeRegion;
    private float paintedYaw = 999f, paintedPitch = 999f;
    private final Color scratch = new Color();
    private final Vec3 dir = new Vec3();

    public PlanetGlobe(int selected, Runnable onChange){
        this.selected = selected;
        this.onChange = onChange;
        this.sectors = PlanetForgeMod.planet.sectors.toArray(Sector.class);
        this.cellColors = new Color[sectors.length];
        this.sx = new float[sectors.length];
        this.sy = new float[sectors.length];
        this.depth = new float[sectors.length];

        Rand rand = new Rand(918273L);
        for(int i = 0; i < starX.length; i++){
            starX[i] = rand.random(1f);
            starY[i] = rand.random(1f);
            starA[i] = rand.random(0.10f, 0.55f);
        }

        rebuildColors();
        lookAt(selected);
        touchable = Touchable.enabled;

        addListener(new InputListener(){
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                if(button != KeyCode.mouseLeft) return false;
                lastX = x;
                lastY = y;
                dragged = false;
                return true;
            }

            @Override
            public void touchDragged(InputEvent event, float x, float y, int pointer){
                float dx = x - lastX, dy = y - lastY;
                if(Math.abs(dx) + Math.abs(dy) > 0.8f) dragged = true;
                //Dragging the planet must follow the pointer, not move away from it.
                yaw += dx * 0.006f;
                pitch = Mathf.clamp(pitch - dy * 0.006f, -1.3f, 1.3f);
                hovered = null;
                lastX = x;
                lastY = y;
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                if(!dragged) selectAt(x, y);
            }

            @Override
            public boolean mouseMoved(InputEvent event, float x, float y){
                hovered = findAt(x, y);
                return false;
            }
        });
    }

    public void lookAt(int id){
        if(id < 0 || id >= sectors.length) return;

        Vec3 v = sectors[id].tile.v;
        yaw = (float)Math.atan2(-v.x, v.z);
        pitch = (float)Math.atan2(v.y, Math.sqrt(v.x * v.x + v.z * v.z));
    }

    public void moveSelection(int dx, int dy){
        if(selected < 0 || selected >= sectors.length) return;

        Sector current = sectors[selected];
        float cx = sx[selected], cy = sy[selected];
        Sector best = null;
        float bestDot = -2f;

        for(Sector other : current.near()){
            if(other == null || other == current || depth[other.id] <= 0.02f) continue;

            float vx = sx[other.id] - cx;
            float vy = sy[other.id] - cy;
            float len = (float)Math.sqrt(vx * vx + vy * vy);
            if(len < 0.001f) continue;

            float dot = (vx * dx + vy * dy) / len;
            if(dot > bestDot){
                bestDot = dot;
                best = other;
            }
        }

        if(best != null){
            selected = best.id;
            if(onChange != null) onChange.run();
        }
    }

    public void setSelected(int id, boolean focus){
        if(id < 0 || id >= sectors.length) return;
        selected = id;
        if(onChange != null) onChange.run();
    }

    /** Called whenever the planet's painted map or colours change. */
    public void rebuildColors(){
        paintedYaw = 999f;
        for(int i = 0; i < sectors.length; i++){
            Vec3 v = sectors[i].tile.v;
            sampleSurface(v, scratch);
            cellColors[i] = new Color(scratch);
        }
    }

    private void sampleSurface(Vec3 v, Color out){
        if(PlanetForgeMod.planet.generator instanceof ForgePlanetGenerator gen){
            gen.getColor(v, out);
            return;
        }

        float n = Simplex.noise3d(771, 3, 0.58, 1.2, v.x, v.y, v.z);
        float f = Mathf.clamp((n + 1f) * 0.5f * 1.45f - 0.2f);
        out.set(PlanetForgeMod.terrainColor1).lerp(PlanetForgeMod.terrainColor2, f);
    }

    public void dispose(){
        if(globeTexture != null){
            globeTexture.dispose();
            globeTexture = null;
        }
        if(globePixmap != null){
            globePixmap.dispose();
            globePixmap = null;
        }
        globeRegion = null;
    }

    @Override
    public void draw(){
        float w = getWidth(), h = getHeight();
        if(w <= 4f || h <= 4f) return;

        float cx = w / 2f, cy = h / 2f;
        float R = Math.min(w, h) * 0.47f * Mathf.clamp(PlanetForgeMod.planet.radius, 0.55f, 1.45f);

        //Deep-space background.
        Draw.color(0.012f, 0.024f, 0.055f, 0.85f);
        Fill.rect(w / 2f, h / 2f, w, h);

        for(int i = 0; i < starX.length; i++){
            Draw.color(0.78f, 0.9f, 1f, starA[i]);
            Fill.circle(starX[i] * w, starY[i] * h, 0.8f);
        }

        //Soft atmosphere halo.
        for(int i = 12; i >= 1; i--){
            float f = i / 12f;
            Draw.color(0.25f, 0.66f, 1f, 0.018f * (1f - f * 0.35f));
            Fill.circle(cx, cy, R * (1f + f * 0.16f));
        }

        Draw.color(BASE);
        Fill.circle(cx, cy, R);

        //Ray-cast surface texture (only redraw when the view actually changed).
        updateGlobeTexture();
        if(globeRegion != null){
            Draw.color();
            Draw.rect(globeRegion, cx, cy, R * 2f, R * 2f);
        }

        //Project the centre of every sector once for picking and sorting.
        for(int i = 0; i < sectors.length; i++){
            project(sectors[i].tile.v, cx, cy, R, projected);
            sx[i] = projected[0];
            sy[i] = projected[1];
            depth[i] = projected[2];
        }

        //Outlines on top of the textured body.
        for(int i = 0; i < sectors.length; i++){
            if(depth[i] < -0.05f) continue;
            drawSectorOutline(i, cx, cy, R);
        }

        //Rim light.
        Draw.color(0.42f, 0.82f, 1f, 0.7f);
        Lines.stroke(1.7f);
        Lines.circle(cx, cy, R + 0.5f);

        //Selection ring.
        if(selected >= 0 && selected < sectors.length && depth[selected] > 0f){
            Draw.color(SELECTED, 0.16f);
            Fill.circle(sx[selected], sy[selected], R * 0.11f);
            Draw.color(SELECTED, 0.9f);
            Lines.stroke(2.2f);
            Lines.circle(sx[selected], sy[selected], R * 0.085f);

            Fonts.def.setColor(Color.white);
            Fonts.def.draw(String.valueOf(selected), sx[selected], sy[selected], Align.center);
        }

        Draw.color();
        Lines.stroke(1f);
    }

    private void updateGlobeTexture(){
        if(globeTexture == null || globePixmap == null){
            globePixmap = new Pixmap(TEX_SIZE, TEX_SIZE);
            globeTexture = new Texture(globePixmap);
            globeTexture.setFilter(Texture.TextureFilter.linear);
            globeRegion = new TextureRegion(globeTexture);
            paintedYaw = 999f;
        }

        if(Math.abs(yaw - paintedYaw) < 0.004f && Math.abs(pitch - paintedPitch) < 0.004f) return;
        paintedYaw = yaw;
        paintedPitch = pitch;

        float cyaw = Mathf.cos(yaw), syaw = Mathf.sin(yaw);
        float cp = Mathf.cos(pitch), sp = Mathf.sin(pitch);

        //Light from the upper left, fixed in view space so the globe keeps depth
        //while the surface rotates underneath it.
        float lx = -0.48f, ly = 0.38f, lz = 0.79f;
        float ll = (float)Math.sqrt(lx * lx + ly * ly + lz * lz);
        lx /= ll; ly /= ll; lz /= ll;

        for(int py = 0; py < TEX_SIZE; py++){
            float vx0 = (py + 0.5f) / TEX_SIZE * 2f - 1f;
            float vy0 = -vx0;
            for(int px = 0; px < TEX_SIZE; px++){
                float ux = (px + 0.5f) / TEX_SIZE * 2f - 1f;
                float r2 = ux * ux + vy0 * vy0;
                if(r2 > 1f){
                    globePixmap.set(px, py, 0);
                    continue;
                }

                float uz = (float)Math.sqrt(Math.max(0f, 1f - r2));

                //Inverse of project(): view-space direction back to planet-local space.
                float z1 = -vy0 * sp + uz * cp;
                float vy = vy0 * cp + uz * sp;
                float vx = ux * cyaw - z1 * syaw;
                float vz = ux * syaw + z1 * cyaw;

                dir.set(vx, vy, vz).nor();
                sampleSurface(dir, scratch);

                float shade = 0.34f + 0.78f * Math.max(0f, ux * lx + vy0 * ly + uz * lz);
                shade = Mathf.clamp(shade, 0.26f, 1.12f);
                //Darken the very edge slightly for a rounder silhouette.
                shade *= 1f - Mathf.clamp((r2 - 0.86f) * 2.2f, 0f, 0.35f);

                scratch.mul(shade, shade, shade, 1f);
                globePixmap.set(px, py, scratch.rgba8888());
            }
        }

        globeTexture.draw(globePixmap, 0, 0);
    }

    private void drawSectorOutline(int i, float cx, float cy, float R){
        Sector sector = sectors[i];
        float d = depth[i];
        boolean isSelected = i == selected;
        boolean isAssigned = PlanetForgeMod.bindings.containsKey(i);
        boolean isHovered = hovered == sector;

        if(isHovered && !isSelected){
            Tmp.c1.set(cellColors[i]);
            Draw.color(Tmp.c1, 0.55f * Mathf.clamp(d + 0.2f));
            int n = sector.tile.corners.length;
            projectCorners(sector, cx, cy, R, n);
            for(int k = 0; k < n; k++){
                Fill.tri(sx[i], sy[i], cornerX[k], cornerY[k], cornerX[(k + 1) % n], cornerY[(k + 1) % n]);
            }
        }

        if(isSelected){
            Draw.color(SELECTED, 0.92f);
            Lines.stroke(2.8f);
        }else if(isAssigned){
            Draw.color(ASSIGNED, 0.55f);
            Lines.stroke(1.15f);
        }else{
            Draw.color(EDGE, 0.22f + Math.max(0f, d) * 0.16f);
            Lines.stroke(1f);
        }

        int n = sector.tile.corners.length;
        projectCorners(sector, cx, cy, R, n);
        for(int k = 0; k < n; k++){
            Lines.line(cornerX[k], cornerY[k], cornerX[(k + 1) % n], cornerY[(k + 1) % n]);
        }
    }

    private void projectCorners(Sector sector, float cx, float cy, float R, int n){
        for(int k = 0; k < n; k++){
            project(sector.tile.corners[k].v, cx, cy, R, projected);
            cornerX[k] = projected[0];
            cornerY[k] = projected[1];
            cornerZ[k] = projected[2];
        }
    }

    private void project(Vec3 v, float cx, float cy, float R, float[] out){
        float cyaw = Mathf.cos(yaw), syaw = Mathf.sin(yaw);
        float cp = Mathf.cos(pitch), sp = Mathf.sin(pitch);

        float x1 = v.x * cyaw + v.z * syaw;
        float z1 = -v.x * syaw + v.z * cyaw;
        float y2 = v.y * cp - z1 * sp;
        float z2 = v.y * sp + z1 * cp;

        out[0] = cx + x1 * R;
        //The map editor preview must use the same vertical orientation as the
        //actual in-game planet.
        out[1] = cy + y2 * R;
        out[2] = z2;
    }

    private void selectAt(float x, float y){
        Sector found = findAt(x, y);
        if(found != null){
            selected = found.id;
            if(onChange != null) onChange.run();
        }
    }

    private @Nullable Sector findAt(float x, float y){
        float w = getWidth(), h = getHeight();
        if(w <= 4f || h <= 4f) return null;

        float cx = w / 2f, cy = h / 2f;
        float R = Math.min(w, h) * 0.47f * Mathf.clamp(PlanetForgeMod.planet.radius, 0.55f, 1.45f);

        //Precise point-in-cell test first. This keeps the selected hexagon under the pointer
        //even when the nearest projected centre is slightly skewed near the silhouette.
        Sector result = null;
        float bestDepth = -2f;

        for(int i = 0; i < sectors.length; i++){
            if(depth[i] < 0.02f) continue;

            int n = sectors[i].tile.corners.length;
            projectCorners(sectors[i], cx, cy, R, n);
            if(pointInPoly(x, y, n) && depth[i] > bestDepth){
                bestDepth = depth[i];
                result = sectors[i];
            }
        }

        if(result != null) return result;

        //Fallback: nearest centre for clicks very close to an edge.
        float best = R * 0.24f;
        for(int i = 0; i < sectors.length; i++){
            if(depth[i] < 0.02f) continue;
            float dx = x - sx[i], dy = y - sy[i];
            float dst = (float)Math.sqrt(dx * dx + dy * dy);
            if(dst < best){
                best = dst;
                result = sectors[i];
            }
        }

        return result;
    }

    private boolean pointInPoly(float x, float y, int n){
        int sign = 0;
        for(int i = 0; i < n; i++){
            int j = (i + 1) % n;
            float cross = (cornerX[j] - cornerX[i]) * (y - cornerY[i])
                - (cornerY[j] - cornerY[i]) * (x - cornerX[i]);
            if(Math.abs(cross) < 0.0001f) continue;
            int s = cross > 0f ? 1 : -1;
            if(sign == 0) sign = s;
            else if(sign != s) return false;
        }
        return true;
    }
}
