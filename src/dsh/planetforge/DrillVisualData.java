package dsh.planetforge;

/**
 * Editable phase-based drill animation.
 *
 * The visual is drawn in sprite-pixel units (same convention as turret visual
 * data): 1 world unit = Draw.scl = 0.25 -> 4 sprite pixels.  A drill has an
 * optional static base texture plus three independently editable phases:
 * idle, running and release.  Each phase is a horizontally packed sprite sheet
 * (frames / columns / fps) and can also spin around its own center.
 */
public class DrillVisualData{
    public static class Phase{
        public String texture = "";
        public int frames = 1;
        public int columns = 1;
        public float fps = 8f;
        public float offsetX = 0f, offsetY = 0f;
        public float scale = 1f;
        /** Extra continuous rotation in degrees per second (useful for drill heads). */
        public float spinSpeed = 0f;
        /** Optional ARGB hex tint captured from the template drawer (empty = white). */
        public String color = "";

        public Phase copy(){
            Phase p = new Phase();
            p.texture = texture;
            p.frames = frames;
            p.columns = columns;
            p.fps = fps;
            p.offsetX = offsetX;
            p.offsetY = offsetY;
            p.scale = scale;
            p.spinSpeed = spinSpeed;
            p.color = color;
            return p;
        }
    }

    /** Additional always-on texture layer (used by the new "添加贴图" flow). */
    public static class Layer extends Phase{
        public String name = "";
        /** Draw with additive blending (glow / arrow blur overlays). */
        public boolean additive;
        /** Dynamic liquid mask (DrawLiquidRegion semantics). */
        public boolean liquid;
        /** Empty = current build liquid; otherwise fixed liquid content name. */
        public String liquidName = "";
        public float liquidAlpha = 1f;
        public float warmupSinMag = 0.6f;
        public float warmupSinScl = 8f;
        public float alpha = 1f;
        public float pulseMag = 0f;
        public float pulseScl = 8f;
        public boolean warmupAlpha;

        @Override
        public Layer copy(){
            Layer l = new Layer();
            l.texture = texture;
            l.frames = frames;
            l.columns = columns;
            l.fps = fps;
            l.offsetX = offsetX;
            l.offsetY = offsetY;
            l.scale = scale;
            l.spinSpeed = spinSpeed;
            l.color = color;
            l.name = name;
            l.additive = additive;
            l.liquid = liquid;
            l.liquidName = liquidName;
            l.liquidAlpha = liquidAlpha;
            l.warmupSinMag = warmupSinMag;
            l.warmupSinScl = warmupSinScl;
            l.alpha = alpha;
            l.pulseMag = pulseMag;
            l.pulseScl = pulseScl;
            l.warmupAlpha = warmupAlpha;
            return l;
        }
    }

    public String baseTexture = "";
    public float baseOffsetX = 0f, baseOffsetY = 0f;
    public float baseScale = 1f;
    /** Some templates (impact-reactor) draw DrawDefault after plasma; keep base on top. */
    public boolean baseTop;
    public Phase idle = new Phase();
    public Phase run = new Phase();
    public Phase release = new Phase();
    /** Extra always-on texture layers, drawn after base and the current phase. */
    public Layer[] layers = {};

    public DrillVisualData copy(){
        DrillVisualData d = new DrillVisualData();
        d.baseTexture = baseTexture;
        d.baseOffsetX = baseOffsetX;
        d.baseOffsetY = baseOffsetY;
        d.baseScale = baseScale;
        d.baseTop = baseTop;
        d.idle = idle == null ? new Phase() : idle.copy();
        d.run = run == null ? new Phase() : run.copy();
        d.release = release == null ? new Phase() : release.copy();
        d.layers = new Layer[layers == null ? 0 : layers.length];
        for(int i = 0; i < d.layers.length; i++){
            d.layers[i] = layers[i] == null ? new Layer() : layers[i].copy();
        }
        return d;
    }

    public boolean hasAnyTexture(){
        boolean result = (baseTexture != null && !baseTexture.isEmpty())
            || (idle != null && idle.texture != null && !idle.texture.isEmpty())
            || (run != null && run.texture != null && !run.texture.isEmpty())
            || (release != null && release.texture != null && !release.texture.isEmpty());
        if(!result && layers != null){
            for(Layer l : layers) if(l != null && l.texture != null && !l.texture.isEmpty()) return true;
        }
        return result;
    }

    public float releaseDuration(){
        if(release == null || release.texture == null || release.texture.isEmpty()) return 0f;
        return Math.max(0.05f, Math.max(1, release.frames) / Math.max(0.1f, release.fps));
    }
}
