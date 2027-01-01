import dsh.planetforge.TurretVisualData;

/**
 * Plain-Java regression tests for the turret visual hierarchy and motion curve.
 * Run after compiling src:
 *   javac -cp desktop.jar;build/checkclasses -d build/test tools/TurretVisualDataTest.java
 *   java  -cp desktop.jar;build/checkclasses;build/test TurretVisualDataTest
 */
public class TurretVisualDataTest{
    private static int checks;

    private static void check(boolean ok, String what){
        checks++;
        if(!ok) throw new AssertionError("FAILED: " + what);
    }

    private static void near(float actual, float expected, float eps, String what){
        check(Math.abs(actual - expected) <= eps, what + " (expected " + expected + ", got " + actual + ")");
    }

    public static void main(String[] args){
        hierarchyAndCopy();
        transforms();
        keyframes();
        curves();
        flipRegions();
        animationModes();

        System.out.println("TurretVisualDataTest OK (" + checks + " checks)");
    }

    private static void hierarchyAndCopy(){
        TurretVisualData d = new TurretVisualData();
        TurretVisualData.Node a = d.addNode(false, -1, "base");
        TurretVisualData.Node b = d.addNode(false, -1, "barrel");
        TurretVisualData.Node c = d.addNode(true, b.id, "muzzle");
        TurretVisualData.Node e = d.addNode(false, a.id, "extra");
        check(d.nodes.length == 4, "four nodes added");
        check(d.depth(c) == 1, "muzzle is one level below barrel");
        check(d.isDescendant(b.id, c.id), "muzzle is descendant of barrel");
        check(!d.isDescendant(c.id, b.id), "barrel is not descendant of muzzle");
        check(d.indexOf(b.id) == 1, "barrel order index");

        b.bodyX = 12f;
        b.bodyScale = 1.5f;
        b.keys = new TurretVisualData.Keyframe[]{new TurretVisualData.Keyframe()};
        b.keys[0].time = 2f;
        b.keys[0].x = 8f;
        b.keys[0].y = -4f;
        b.keys[0].curveStart = -0.4f;
        b.keys[0].curve = 0.6f;
        b.keys[0].curveEnd = 0.25f;
        b.flipX = true;
        b.flipY = false;
        b.recoilIndex = 1;
        TurretVisualData copy = d.copy();
        check(copy != d && copy.nodes != d.nodes, "copy is independent");
        TurretVisualData.Node cb = copy.find(b.id);
        check(cb != b && cb.name.equals("barrel"), "node copied");
        check(cb.parent == -1 && copy.find(c.id).parent == b.id, "parents copied");
        check(cb.keys != b.keys && cb.keys[0] != b.keys[0], "keyframes deep copied");
        near(cb.keys[0].curveStart, -0.4f, 0.0001f, "curveStart copied");
        near(cb.keys[0].curveEnd, 0.25f, 0.0001f, "curveEnd copied");
        check(cb.flipX && !cb.flipY, "flip flags copied");
        check(cb.recoilIndex == 1, "per-barrel recoil index copied");
        cb.bodyX = 999f;
        near(b.bodyX, 12f, 0.0001f, "changing copy does not change original");

        //Dropping a block back onto its own row must not append it to the
        //bottom of the root list.
        d.move(b.id, -1, b.id);
        check(d.indexOf(b.id) == 1, "self-drop before self is a no-op (no jump to root bottom)");
        check(d.indexOf(a.id) == 0 && d.indexOf(c.id) == 2, "self-drop does not reorder other nodes");

        //Move 'extra' before barrel as a same-level sibling of barrel.
        d.move(e.id, -1, b.id);
        check(d.indexOf(e.id) < d.indexOf(b.id), "move inserts before target");
        check(d.find(e.id).parent == -1, "move reparents to root");
        check(d.depth(c) == 1, "other child links survive move");

        //A node can never become a child of itself or of its own descendant.
        d.move(b.id, b.id, -1);
        check(d.find(b.id).parent == -1, "self-parent is rejected");
        d.move(b.id, c.id, -1);
        check(d.find(b.id).parent == -1, "descendant-parent is rejected");

        d.move(c.id, a.id, -1);
        check(d.find(c.id).parent == a.id, "child can be reparented");
        d.removeNode(a.id);
        check(d.find(a.id) == null && d.find(c.id) == null,
            "removeNode removes the whole subtree");
        check(d.find(e.id) != null, "a previously moved-out node survives subtree removal");
        check(d.find(b.id) != null, "unrelated root survives subtree removal");

        //Repeated moves: drag a child out to root, drag a sibling out, then
        //move both back into the original parent again.
        TurretVisualData m = new TurretVisualData();
        TurretVisualData.Node base = m.addNode(false, -1, "base");
        TurretVisualData.Node group = m.addNode(false, -1, "group");
        TurretVisualData.Node sideR = m.addNode(false, group.id, "side-r");
        TurretVisualData.Node sideL = m.addNode(false, group.id, "side-l");
        TurretVisualData.Node barrel = m.addNode(false, group.id, "barrel");
        m.move(sideR.id, -1, -1);
        m.move(barrel.id, -1, -1);
        check(m.find(sideR.id).parent == -1 && m.find(barrel.id).parent == -1,
            "children can be dragged out to root one after another");
        check(m.find(sideL.id).parent == group.id, "remaining child stays with its parent");
        m.move(barrel.id, group.id, sideL.id);
        check(m.find(barrel.id).parent == group.id, "a previously moved-out block can re-enter its parent");
        check(m.indexOf(barrel.id) < m.indexOf(sideL.id), "re-entered block is inserted at the requested slot");
        m.move(sideR.id, group.id, m.find(barrel.id).id);
        check(m.find(sideR.id).parent == group.id && m.find(sideL.id).parent == group.id
            && m.find(barrel.id).parent == group.id, "all children can be moved back again");
        check(m.find(base.id).parent == -1 && m.find(group.id).parent == -1, "root order remains intact");
    }

    private static void transforms(){
        TurretVisualData d = new TurretVisualData();
        TurretVisualData.Node parent = d.addNode(false, -1, "parent");
        TurretVisualData.Node child = d.addNode(false, parent.id, "child");
        parent.bodyAngle = 90f;
        parent.bodyX = 10f;
        parent.bodyY = 5f;
        parent.bodyScale = 2f;
        child.bodyX = 3f;
        child.bodyY = 4f;
        child.bodyAngle = 30f;
        child.bodyScale = 0.5f;
        child.texX = 6f;
        child.texY = -2f;
        child.texAngle = 15f;
        child.texScale = 3f;

        TurretVisualData.Transform subject = d.subjectOf(child, 0f, 0f, 0f, 0f);
        //Parent rotation 90 degrees maps child local (6,8) to (-8,6), then parent offset (10,5).
        near(subject.x, 2f, 0.001f, "subject world x follows parents");
        near(subject.y, 11f, 0.001f, "subject world y follows parents");
        near(subject.angle, 120f, 0.001f, "subject angle accumulates");
        near(subject.scale, 1f, 0.001f, "subject scale accumulates");

        TurretVisualData.Transform tex = TurretVisualData.textureOf(subject, child);
        //Texture offset (6,-2) is scaled by subject scale 1 and rotated by 120 degrees.
        float cos = (float)Math.cos(Math.toRadians(120f));
        float sin = (float)Math.sin(Math.toRadians(120f));
        near(tex.x, subject.x + 6f * cos + 2f * sin, 0.001f, "texture x only moves the texture");
        near(tex.y, subject.y + 6f * sin - 2f * cos, 0.001f, "texture y only moves the texture");
        near(tex.angle, 135f, 0.001f, "texture angle is relative");
        near(tex.scale, 3f, 0.001f, "texture scale is relative");
        near(subject.x, 2f, 0.001f, "textureOf does not mutate the subject");
    }

    private static void keyframes(){
        TurretVisualData.Node n = new TurretVisualData.Node();
        n.bodyX = 50f;
        n.bodyY = -50f;
        float[] idle = TurretVisualData.positionAt(n, 99f);
        near(idle[0], 50f, 0.001f, "idle x without keyframes");
        near(idle[1], -50f, 0.001f, "idle y without keyframes");

        TurretVisualData.Keyframe k0 = new TurretVisualData.Keyframe();
        k0.time = 0f;
        k0.x = 89f;
        k0.y = -37f;
        k0.angle = 10f;
        TurretVisualData.Keyframe k1 = new TurretVisualData.Keyframe();
        k1.time = 2f;
        k1.x = 189f;
        k1.y = 63f;
        k1.angle = 90f;
        //Deliberately unsorted input.
        n.keys = new TurretVisualData.Keyframe[]{k1, k0};

        float[] at0 = TurretVisualData.positionAt(n, 0f);
        float[] at1 = TurretVisualData.positionAt(n, 1f);
        float[] at2 = TurretVisualData.positionAt(n, 2f);
        float[] atEnd = TurretVisualData.positionAt(n, 7f);
        near(at0[0], 89f, 0.001f, "first key x");
        near(at0[1], -37f, 0.001f, "first key y");
        near(at1[0], 139f, 0.001f, "linear mid x");
        near(at1[1], 13f, 0.001f, "linear mid y");
        near(at2[0], 189f, 0.001f, "last key x");
        near(at2[1], 63f, 0.001f, "last key y");
        near(atEnd[0], 189f, 0.001f, "clamps after last key");
        check(n.keys[0] == k1 && n.keys[1] == k0, "positionAt does not reorder the stored keyframe array");
        near(TurretVisualData.angleAt(n, 0f), 10f, 0.001f, "angle at first key");
        near(TurretVisualData.angleAt(n, 1f), 50f, 0.001f, "angle interpolates with the same timing");
        near(TurretVisualData.angleAt(n, 7f), 90f, 0.001f, "angle clamps after last key");
        n.bodyAngle = 5f;
        n.keys = new TurretVisualData.Keyframe[]{k1, k0};
        near(new TurretVisualData().subjectOf(n, 0f, 0f, 0f, 1f).angle, 55f, 0.001f,
            "subject angle adds bodyAngle and angle key");
    }

    private static void curves(){
        near(TurretVisualData.ease(0f, 0f, 0f, 0f), 0f, 0.0001f, "ease start");
        near(TurretVisualData.ease(1f, 0f, 0f, 0f), 1f, 0.0001f, "ease end");
        near(TurretVisualData.ease(0.25f, 0f, 0f, 0f), 0.25f, 0.0001f, "linear ease");
        near(TurretVisualData.ease(0.5f, 1f, 1f, 1f), 0.5f, 0.0001f, "uniform speed-up normalises to linear");
        near(TurretVisualData.ease(0.25f, -0.6f, 0f, 0f), 1f / 6f, 0.0001f,
            "negative start curve matches backwards-compatible center-only formula");
        near(TurretVisualData.ease(0.25f, 0f, 1f, 0f), 0.2125f, 0.0001f,
            "middle-up curve starts slower");
        near(TurretVisualData.ease(0.75f, 0f, 1f, 0f), 0.7875f, 0.0001f,
            "middle-up curve finishes faster");

        //Monotonic and inside [0,1] for every handle combination on a coarse grid.
        float[] vals = {-0.6f, -0.3f, 0f, 0.5f, 1f};
        for(float s : vals){
            for(float m : vals){
                for(float e : vals){
                    float prev = 0f;
                    for(int i = 1; i <= 20; i++){
                        float p = TurretVisualData.ease(i / 20f, s, m, e);
                        check(p >= prev - 0.00001f, "ease must be monotonic");
                        check(p >= 0f && p <= 1f, "ease must stay in [0,1]");
                        prev = p;
                    }
                    near(prev, 1f, 0.0001f, "ease must reach 1 at t=1");
                }
            }
        }

        //Extreme values are clamped.
        check(TurretVisualData.ease(0.25f, -5f, -5f, -5f) > 0.2f, "curve values are clamped");
        check(TurretVisualData.ease(0.25f, 5f, 5f, 5f) < 0.26f, "curve values are clamped high");
    }

    private static void flipRegions(){
        arc.graphics.g2d.TextureRegion region = new arc.graphics.g2d.TextureRegion();
        region.u = 0.125f; region.u2 = 0.375f;
        region.v = 0.25f; region.v2 = 0.75f;
        region.width = 32; region.height = 16;
        TurretVisualData.Node n = new TurretVisualData.Node();

        check(TurretVisualData.orientedRegion(n, region) == region, "no flip returns the shared region");
        n.flipX = true;
        arc.graphics.g2d.TextureRegion fx = TurretVisualData.orientedRegion(n, region);
        check(fx != region, "X flip creates an independent region");
        near(fx.u, 0.375f, 0.0001f, "X flip swaps left U");
        near(fx.u2, 0.125f, 0.0001f, "X flip swaps right U");
        near(fx.v, 0.25f, 0.0001f, "X flip leaves V alone");
        near(fx.v2, 0.75f, 0.0001f, "X flip leaves V alone");
        near(region.u, 0.125f, 0.0001f, "shared region U is not mutated");

        n.flipX = false;
        n.flipY = true;
        arc.graphics.g2d.TextureRegion fy = TurretVisualData.orientedRegion(n, region);
        near(fy.v, 0.75f, 0.0001f, "Y flip swaps top V");
        near(fy.v2, 0.25f, 0.0001f, "Y flip swaps bottom V");
        near(fy.u, 0.125f, 0.0001f, "Y flip leaves U alone");

        n.flipX = true;
        arc.graphics.g2d.TextureRegion both = TurretVisualData.orientedRegion(n, region);
        near(both.u, 0.375f, 0.0001f, "combined flip swaps U");
        near(both.v, 0.75f, 0.0001f, "combined flip swaps V");
    }

    private static void animationModes(){
        TurretVisualData d = new TurretVisualData();
        TurretVisualData.Node n = d.addNode(false, -1, "blade");
        TurretVisualData.Keyframe k0 = new TurretVisualData.Keyframe();
        k0.time = 0f; k0.x = 10f; k0.y = 0f;
        TurretVisualData.Keyframe k1 = new TurretVisualData.Keyframe();
        k1.time = 2f; k1.x = 110f; k1.y = 40f;
        k1.angle = 60f;
        n.keys = new TurretVisualData.Keyframe[]{k0, k1};
        TurretVisualData.AnimState state = new TurretVisualData.AnimState();
        state.loopTime = 1f; state.warmup = 0.5f; state.recoil = 0.25f;

        n.animMode = TurretVisualData.ANIM_LOOP;
        near(d.subjectOf(n, 0f, 0f, 0f, state).x, 60f, 0.001f, "loop mode uses loopTime");
        n.animMode = TurretVisualData.ANIM_WARMUP;
        near(d.subjectOf(n, 0f, 0f, 0f, state).x, 60f, 0.001f, "warmup mode maps warmup 0..1 to last key time");
        near(d.subjectOf(n, 0f, 0f, 0f, state).y, 20f, 0.001f, "warmup mode maps Y too");
        state.warmup = 1f;
        near(d.subjectOf(n, 0f, 0f, 0f, state).x, 110f, 0.001f, "warmup 1 reaches final pose");
        near(d.subjectOf(n, 0f, 0f, 0f, state).angle, 60f, 0.001f, "warmup mode also rotates");
        state.warmup = 0f;
        near(d.subjectOf(n, 0f, 0f, 0f, state).x, 10f, 0.001f, "warmup 0 returns to first pose");
        near(d.subjectOf(n, 0f, 0f, 0f, state).angle, 0f, 0.001f, "warmup 0 returns to first angle");
        n.animMode = TurretVisualData.ANIM_RECOIL;
        near(d.subjectOf(n, 0f, 0f, 0f, state).x, 85f, 0.001f, "recoil mode starts at shot pose and moves toward the rest pose");
        state.recoil = 1f;
        near(d.subjectOf(n, 0f, 0f, 0f, state).x, 10f, 0.001f, "recoil 1 (just fired) shows the first keyframe");
        near(TurretVisualData.nodeTime(n, state), 0f, 0.001f, "recoil 1 maps to time zero");
        state.recoil = 0f;
        near(d.subjectOf(n, 0f, 0f, 0f, state).x, 110f, 0.001f, "recoil 0 (fully recovered) reaches the final keyframe");
        near(TurretVisualData.nodeTime(n, state), 2f, 0.001f, "recoil 0 maps to the last keyframe time");

        //Per-barrel recoil slots: only the selected slot overrides whole-turret recoil.
        n.recoilIndex = 1;
        n.animMode = TurretVisualData.ANIM_RECOIL;
        state.recoil = 0f;
        state.recoilSlots = new float[]{0f, 1f, 0f};
        near(d.subjectOf(n, 0f, 0f, 0f, state).x, 10f, 0.001f, "slot 1 at full recoil shows shot pose");
        state.recoilSlots = new float[]{1f, 0f, 0f};
        near(d.subjectOf(n, 0f, 0f, 0f, state).x, 110f, 0.001f, "other slots firing do not kick this barrel");
        n.recoilIndex = 2;
        state.recoilSlots = new float[]{1f, 0.5f};
        near(d.subjectOf(n, 0f, 0f, 0f, state).x, 110f, 0.001f, "out-of-range slot falls back to overall recoil");
        near(TurretVisualData.nodeTime(n, new TurretVisualData.AnimState()), 2f, 0.001f, "null state fields are safe");

        n.animMode = TurretVisualData.ANIM_WARMUP;
        TurretVisualData copy = d.copy();
        check(TurretVisualData.ANIM_WARMUP.equals(copy.find(n.id).animMode), "animMode copied");
        near(copy.find(n.id).keys[1].angle, 60f, 0.001f, "keyframe angle deep copied");
        //Old time-only overload must still work with loop semantics.
        n.animMode = TurretVisualData.ANIM_LOOP;
        near(d.subjectOf(n, 0f, 0f, 0f, 1f).x, 60f, 0.001f, "time-only subjectOf remains compatible");
    }
}
