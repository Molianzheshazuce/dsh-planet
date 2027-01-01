package dsh.planetforge;

import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Lines;
import arc.math.Mathf;
import mindustry.entities.Effect;

/**
 * Workshop-created effect presets.  They are plain runtime Effect instances
 * (not content), so they can be picked from the effect field editor without
 * registering new Content IDs.
 */
public final class WorkshopEffects{
    public static final Color SPARK_COLOR = Color.valueOf("7fd8ff");
    public static final Color RING_COLOR = Color.valueOf("ffd37a");

    /** "星尘钻探": eight radial sparks around a cyan pulse. */
    public static final Effect MINING_SPARK = new Effect(36f, 28f, e -> {
        float fin = Mathf.clamp(e.time / Math.max(1f, e.lifetime));
        float fade = 1f - fin;
        for(int i = 0; i < 8; i++){
            float ang = i * 45f + fin * 30f;
            float r = 3f + fin * 15f;
            float x1 = e.x + Mathf.cosDeg(ang) * r;
            float y1 = e.y + Mathf.sinDeg(ang) * r;
            float x2 = e.x + Mathf.cosDeg(ang) * (r + 4f + fin * 3f);
            float y2 = e.y + Mathf.sinDeg(ang) * (r + 4f + fin * 3f);
            Draw.color(SPARK_COLOR);
            Draw.alpha(fade * 0.9f);
            Lines.stroke(1.8f * fade + 0.3f);
            Lines.line(x1, y1, x2, y2);
        }
        Draw.color(Color.white);
        Draw.alpha(fade * 0.55f);
        Lines.stroke(1.2f);
        Lines.circle(e.x, e.y, 2.5f + fin * 7f);
        Draw.reset();
    });

    /** "矿脉脉冲": an expanding amber pulse with small orbiting dots. */
    public static final Effect MINING_RING = new Effect(48f, 38f, e -> {
        float fin = Mathf.clamp(e.time / Math.max(1f, e.lifetime));
        float fade = 1f - fin;
        float r = 5f + fin * 19f;
        Draw.color(RING_COLOR);
        Draw.alpha(fade * 0.85f);
        Lines.stroke(2.2f * fade + 0.4f);
        Lines.circle(e.x, e.y, r);
        Lines.stroke(1.1f);
        Lines.circle(e.x, e.y, r * 0.55f);
        for(int i = 0; i < 12; i++){
            float ang = i * 30f - fin * 45f;
            float rr = r * (0.75f + 0.12f * (i % 3));
            float dx = e.x + Mathf.cosDeg(ang) * rr;
            float dy = e.y + Mathf.sinDeg(ang) * rr;
            Draw.color(SPARK_COLOR);
            Draw.alpha(fade * 0.8f);
            Lines.circle(dx, dy, 1.2f + fade * 1.8f);
        }
        Draw.reset();
    });

    private WorkshopEffects(){
    }
}
