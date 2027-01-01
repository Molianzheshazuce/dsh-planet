package dsh.planetforge;

import arc.math.Mathf;

/**
 * New turret visual hierarchy data.  Each node is both a drawable layer and an
 * optional parent of child nodes.  body* is the subject transform (ring/body),
 * tex* is the texture transform relative to that subject.  Editing a subject
 * moves its texture and all child subjects; editing a texture moves only that
 * texture.  Keyframes record subject position over time.
 */
public class TurretVisualData{
    public static final String ANIM_LOOP = "loop";
    public static final String ANIM_WARMUP = "warmup";
    public static final String ANIM_RECOIL = "recoil";

    public static class Node{
        public int id;
        public int parent = -1;
        public String name = "";
        public String texture = "";
        public boolean emitter;
        /** True for barrel/aim-following layers; false for the static base layer. */
        public boolean followAim = true;
        /** Mirror the node's texture left/right (X) or up/down (Y). */
        public boolean flipX, flipY;
        /** Keyframe driver: global loop, turret warmup, or shot recoil. */
        public String animMode = ANIM_LOOP;
        /** -1 uses the whole-turret recoil; >=0 selects a per-barrel recoil slot. */
        public int recoilIndex = -1;
        /** UI-only expanded state, persisted so the tree keeps its shape. */
        public boolean expanded;
        /** Dynamic liquid display layer (uses current liquid color and amount). */
        public boolean liquid;
        /** Empty = current build liquid; otherwise fixed liquid content name. */
        public String liquidName = "";
        public float liquidAlpha = 1f;
        /** Idle-state subject transform (ring / body). */
        public float bodyAngle, bodyX, bodyY, bodyScale = 1f;
        /** Texture transform relative to the subject. */
        public float texAngle, texX, texY, texScale = 1f;
        public Keyframe[] keys = {};
    }

    public static class Keyframe{
        public float time;
        public float x, y;
        /** Body-angle offset for this keyframe (added to Node.bodyAngle). */
        public float angle;
        /** Speed-curve handles: start / middle / end. 0 is normal speed, -0.6 slowest, +1 fastest. */
        public float curveStart;
        public float curve;
        public float curveEnd;
    }

    public Node[] nodes = {};
    public int nextId = 1;
    /** True once the template turret's own textures were imported as nodes. */
    public boolean originalImported;
    /** True when nodes replace the template base/barrel drawing instead of overlaying it. */
    public boolean replaceTemplate;
    /** Number of procedural template parts (halo/shape) that have no texture layer. */
    public int omittedEffectParts;

    public TurretVisualData copy(){
        TurretVisualData out = new TurretVisualData();
        out.nextId = nextId;
        out.originalImported = originalImported;
        out.replaceTemplate = replaceTemplate;
        out.omittedEffectParts = omittedEffectParts;
        out.nodes = new Node[nodes == null ? 0 : nodes.length];
        for(int i = 0; i < out.nodes.length; i++){
            Node s = nodes[i];
            if(s == null) continue;
            Node d = new Node();
            d.id = s.id;
            d.parent = s.parent;
            d.name = s.name;
            d.texture = s.texture;
            d.emitter = s.emitter;
            d.followAim = s.followAim;
            d.flipX = s.flipX;
            d.flipY = s.flipY;
            d.animMode = s.animMode == null ? ANIM_LOOP : s.animMode;
            d.recoilIndex = s.recoilIndex;
            d.expanded = s.expanded;
            d.liquid = s.liquid;
            d.liquidName = s.liquidName;
            d.liquidAlpha = s.liquidAlpha;
            d.bodyAngle = s.bodyAngle;
            d.bodyX = s.bodyX;
            d.bodyY = s.bodyY;
            d.bodyScale = s.bodyScale;
            d.texAngle = s.texAngle;
            d.texX = s.texX;
            d.texY = s.texY;
            d.texScale = s.texScale;
            d.keys = new Keyframe[s.keys == null ? 0 : s.keys.length];
            for(int k = 0; k < d.keys.length; k++){
                Keyframe sk = s.keys[k];
                if(sk == null) continue;
                Keyframe dk = new Keyframe();
                dk.time = sk.time;
                dk.x = sk.x;
                dk.y = sk.y;
                dk.angle = sk.angle;
                dk.curveStart = sk.curveStart;
                dk.curve = sk.curve;
                dk.curveEnd = sk.curveEnd;
                d.keys[k] = dk;
            }
            out.nodes[i] = d;
        }
        return out;
    }

    public Node addNode(boolean emitter, int parent, String name){
        Node n = new Node();
        n.id = nextId++;
        n.parent = parent;
        n.name = name == null ? "" : name;
        n.emitter = emitter;
        Node[] next = new Node[nodes.length + 1];
        System.arraycopy(nodes, 0, next, 0, nodes.length);
        next[nodes.length] = n;
        nodes = next;
        return n;
    }

    public Node find(int id){
        if(nodes == null) return null;
        for(Node n : nodes) if(n != null && n.id == id) return n;
        return null;
    }

    public int indexOf(int id){
        if(nodes == null) return -1;
        for(int i = 0; i < nodes.length; i++) if(nodes[i] != null && nodes[i].id == id) return i;
        return -1;
    }

    public void removeNode(int id){
        //Remove the whole subtree, keeping the roots array contiguous.
        boolean[] remove = new boolean[nodes.length];
        boolean changed = true;
        remove = new boolean[nodes.length];
        int idx = indexOf(id);
        if(idx >= 0) remove[idx] = true;
        while(changed){
            changed = false;
            for(int i = 0; i < nodes.length; i++){
                if(remove[i] || nodes[i] == null) continue;
                int p = nodes[i].parent;
                if(p >= 0){
                    int pi = indexOf(p);
                    if(pi >= 0 && remove[pi]){
                        remove[i] = true;
                        changed = true;
                    }
                }
            }
        }
        int keep = 0;
        for(boolean b : remove) if(!b) keep++;
        Node[] next = new Node[keep];
        int w = 0;
        for(int i = 0; i < nodes.length; i++) if(!remove[i]) next[w++] = nodes[i];
        nodes = next;
    }

    public int depth(Node node){
        int d = 0;
        int guard = 0;
        Node cur = node;
        while(cur != null && cur.parent >= 0 && guard++ < 64){
            cur = find(cur.parent);
            if(cur != null) d++;
        }
        return d;
    }

    public boolean isDescendant(int ancestorId, int nodeId){
        int guard = 0;
        Node cur = find(nodeId);
        while(cur != null && guard++ < 64){
            if(cur.parent == ancestorId) return true;
            cur = cur.parent >= 0 ? find(cur.parent) : null;
        }
        return false;
    }

    /** Moves a node to a new parent/position; used by drag & drop. */
    public void move(int id, int newParent, int insertBeforeId){
        Node moving = find(id);
        if(moving == null) return;
        //Dropping a block back onto its own slot must be a true no-op.  Without
        //this guard the scan skips the moving node before finding
        //insertBeforeId == id, appends it at the end of the array and sends a
        //root block to the bottom root layer on a simple long-press + release.
        if(insertBeforeId == id) return;
        //Never move a node under itself/its descendant (would create a cycle).
        if(newParent == id || (newParent >= 0 && isDescendant(id, newParent))) return;
        moving.parent = newParent;
        Node[] old = nodes;
        Node[] next = new Node[old.length];
        int w = 0;
        boolean inserted = false;
        for(Node n : old){
            if(n == moving) continue;
            if(!inserted && insertBeforeId >= 0 && n != null && n.id == insertBeforeId){
                next[w++] = moving;
                inserted = true;
            }
            next[w++] = n;
        }
        if(!inserted) next[w++] = moving;
        nodes = next;
    }

    public float maxTime(){
        float max = 0f;
        if(nodes != null){
            for(Node n : nodes){
                if(n == null || n.keys == null) continue;
                for(Keyframe k : n.keys) if(k != null) max = Math.max(max, k.time);
            }
        }
        return max;
    }

    public static float maxTimeFor(Node n){
        float max = 0f;
        if(n != null && n.keys != null){
            for(Keyframe k : n.keys) if(k != null) max = Math.max(max, k.time);
        }
        return max;
    }

    /** Runtime state used when evaluating keyframes of every node. */
    public static class AnimState{
        public float loopTime, warmup, recoil;
        /** Optional per-barrel recoil values; null / missing slot falls back to recoil. */
        public float[] recoilSlots;

        public float recoilFor(Node n){
            if(n != null && n.recoilIndex >= 0 && recoilSlots != null && n.recoilIndex < recoilSlots.length){
                return Mathf.clamp(recoilSlots[n.recoilIndex], 0f, 1f);
            }
            return Mathf.clamp(recoil, 0f, 1f);
        }
    }

    /**
     * Maps a node's keyframe timeline to its driver.  In warmup/recoil mode the
     * node's last keyframe is reached when the driver reaches 1, so the recorded
     * times act as a normalised pose curve for that state.
     */
    public static float nodeTime(Node n, AnimState state){
        String mode = n == null || n.animMode == null ? ANIM_LOOP : n.animMode;
        if(state == null) return 0f;
        if(ANIM_WARMUP.equals(mode)){
            return Mathf.clamp(state.warmup, 0f, 1f) * maxTimeFor(n);
        }else if(ANIM_RECOIL.equals(mode)){
            //Recoil starts at 1 right after a shot; keyframe t=0 is the recoil
            //pose and the last keyframe is the rested pose it returns to.
            return (1f - state.recoilFor(n)) * maxTimeFor(n);
        }
        return state.loopTime;
    }

    //The quadratic through three handles can undershoot their endpoints; -0.6
    //is the lowest bound that keeps the combined speed non-negative everywhere.
    public static final float CURVE_MIN = -0.6f;
    public static final float CURVE_MAX = 1f;

    public static float clampCurve(float value){
        return Mathf.clamp(value, CURVE_MIN, CURVE_MAX);
    }

    /** Backwards-compatible single-centre-handle easing. */
    public static float ease(float t, float curve){
        return ease(t, 0f, curve, 0f);
    }

    /**
     * Speed-graph easing for a keyframe segment.  The three handles describe
     * relative speed at the left edge, middle and right edge of the segment
     * (0 = normal speed, positive = faster, negative = slower).  The speed
     * profile is integrated and normalised so the segment still starts at 0%
     * and reaches 100% exactly at its recorded time.
     */
    public static float ease(float t, float start, float middle, float end){
        t = Mathf.clamp(t, 0f, 1f);
        if(t <= 0f || t >= 1f) return t;
        float s = clampCurve(start), m = clampCurve(middle), e = clampCurve(end);
        //Quadratic through (0,s), (0.5,m), (1,e): P(t) = a*t^2 + b*t + s.
        float a = 2f * s - 4f * m + 2f * e;
        float b = 4f * m - 3f * s - e;
        float total = 1f + s / 6f + (2f / 3f) * m + e / 6f;
        float integral = a * t * t * t / 3f + b * t * t * 0.5f + s * t;
        return Mathf.clamp((t + integral) / total, 0f, 1f);
    }

    /** Interpolated subject position at the given animation time. */
    public static float[] positionAt(Node n, float time){
        if(n == null || n.keys == null || n.keys.length == 0) {
            return new float[]{n == null ? 0f : n.bodyX, n == null ? 0f : n.bodyY};
        }
        //Sort a snapshot by time for deterministic evaluation.  Never reorder
        //the stored array from inside a draw call: the editor's selected-key
        //index must stay attached to the same keyframe while it is being edited.
        Keyframe[] keys = n.keys.clone();
        java.util.Arrays.sort(keys, (a, b) -> Float.compare(a.time, b.time));
        if(time <= keys[0].time) return new float[]{keys[0].x, keys[0].y};
        for(int i = 1; i < keys.length; i++){
            if(time <= keys[i].time){
                Keyframe a = keys[i - 1], b = keys[i];
                float span = Math.max(0.0001f, b.time - a.time);
                float t = ease((time - a.time) / span, b.curveStart, b.curve, b.curveEnd);
                return new float[]{Mathf.lerp(a.x, b.x, t), Mathf.lerp(a.y, b.y, t)};
            }
        }
        return new float[]{keys[keys.length - 1].x, keys[keys.length - 1].y};
    }

    /** Interpolated body-angle keyframe offset at the given time. */
    public static float angleAt(Node n, float time){
        if(n == null || n.keys == null || n.keys.length == 0) return 0f;
        Keyframe[] keys = n.keys.clone();
        java.util.Arrays.sort(keys, (a, b) -> Float.compare(a.time, b.time));
        if(time <= keys[0].time) return keys[0].angle;
        for(int i = 1; i < keys.length; i++){
            if(time <= keys[i].time){
                Keyframe a = keys[i - 1], b = keys[i];
                float span = Math.max(0.0001f, b.time - a.time);
                float t = ease((time - a.time) / span, b.curveStart, b.curve, b.curveEnd);
                return Mathf.lerp(a.angle, b.angle, t);
            }
        }
        return keys[keys.length - 1].angle;
    }

    public static class Transform{
        public float x, y, angle, scale = 1f;
    }

    /** Returns a flipped copy of the region for draw calls; the shared texture stays untouched. */
    public static arc.graphics.g2d.TextureRegion orientedRegion(Node n, arc.graphics.g2d.TextureRegion region){
        if(n == null || region == null || (!n.flipX && !n.flipY)) return region;
        arc.graphics.g2d.TextureRegion copy = new arc.graphics.g2d.TextureRegion(region);
        copy.flip(n.flipX, n.flipY);
        return copy;
    }

    public Transform subjectOf(Node n, float rootX, float rootY, float rootAngle){
        return subjectOf(n, rootX, rootY, rootAngle, 0f);
    }

    public Transform subjectOf(Node n, float rootX, float rootY, float rootAngle, float time){
        AnimState state = new AnimState();
        state.loopTime = time;
        return subjectOf(n, rootX, rootY, rootAngle, state);
    }

    public Transform subjectOf(Node n, float rootX, float rootY, float rootAngle, AnimState state){
        Transform out = new Transform();
        out.x = rootX;
        out.y = rootY;
        out.angle = rootAngle;
        out.scale = 1f;
        if(n == null) return out;
        //Build parent chain first.
        java.util.ArrayList<Node> chain = new java.util.ArrayList<>();
        Node cur = n;
        int guard = 0;
        while(cur != null && guard++ < 64){
            chain.add(cur);
            cur = cur.parent >= 0 ? find(cur.parent) : null;
        }
        for(int i = chain.size() - 1; i >= 0; i--){
            Node c = chain.get(i);
            float rad = out.angle * Mathf.degRad;
            float t = nodeTime(c, state);
            float[] pos = positionAt(c, t);
            float lx = pos[0] * out.scale, ly = pos[1] * out.scale;
            out.x += lx * Mathf.cos(rad) - ly * Mathf.sin(rad);
            out.y += lx * Mathf.sin(rad) + ly * Mathf.cos(rad);
            out.angle += c.bodyAngle + angleAt(c, t);
            out.scale *= c.bodyScale;
        }
        return out;
    }

    public static Transform textureOf(Transform subject, Node n){
        Transform out = new Transform();
        out.x = subject.x;
        out.y = subject.y;
        out.angle = subject.angle;
        out.scale = subject.scale;
        if(n == null) return out;
        float rad = subject.angle * Mathf.degRad;
        float lx = n.texX * subject.scale, ly = n.texY * subject.scale;
        out.x += lx * Mathf.cos(rad) - ly * Mathf.sin(rad);
        out.y += lx * Mathf.sin(rad) + ly * Mathf.cos(rad);
        out.angle += n.texAngle;
        out.scale *= n.texScale;
        return out;
    }
}
