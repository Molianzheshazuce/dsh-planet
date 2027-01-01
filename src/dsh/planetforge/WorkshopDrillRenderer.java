package dsh.planetforge;

import arc.graphics.Color;
import arc.graphics.Blending;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.TextureRegion;
import arc.math.Mathf;
import arc.math.Interp;
import arc.struct.ObjectIntMap;
import arc.struct.Seq;
import arc.util.Nullable;
import arc.util.Time;
import arc.util.Tmp;
import mindustry.ctype.Content;
import mindustry.type.Item;
import mindustry.type.Liquid;
import mindustry.world.Tile;
import mindustry.gen.Building;
import mindustry.graphics.Drawf;
import mindustry.graphics.Layer;
import mindustry.world.Block;
import mindustry.world.blocks.production.BeamDrill;
import mindustry.world.blocks.production.BurstDrill;
import mindustry.world.blocks.production.Drill;
import mindustry.world.blocks.production.Drill.DrillBuild;
import mindustry.world.blocks.production.Fracker;
import mindustry.world.blocks.production.Pump;
import mindustry.world.blocks.production.SolidPump;
import mindustry.world.blocks.production.WallCrafter;

import static mindustry.Vars.*;

/**
 * Renders custom drills that have a {@link DrillVisualData}.  Supports both
 * Drill (pneumatic / blast / laser drill) and BeamDrill (plasma / laser bore)
 * based blocks.  Drills without custom visuals keep the vanilla renderer.
 *
 * State machine: idle -> running (warmup > 0 and actual lastDrillSpeed > 0)
 * -> release (one-shot after drilling stops) -> idle.
 */
public class WorkshopDrillRenderer{
    public static void install(Block block){
        if(block instanceof BurstDrill burst){
            burst.buildType = () -> new WorkshopBurstDrillBuild(burst);
        }else if(block instanceof Drill drill){
            drill.buildType = () -> new WorkshopDrillBuild(drill);
        }else if(block instanceof BeamDrill beam){
            beam.buildType = () -> new WorkshopBeamDrillBuild(beam);
        }else if(block instanceof WallCrafter wall && block.getClass() == WallCrafter.class){
            wall.buildType = () -> new WorkshopWallCrafterBuild(wall);
        }else if(block instanceof Fracker fracker && block.getClass() == Fracker.class){
            fracker.buildType = () -> new WorkshopFrackerBuild(fracker);
        }else if(block instanceof SolidPump pump && block.getClass() == SolidPump.class){
            pump.buildType = () -> new WorkshopSolidPumpBuild(pump);
        }else if(block instanceof Pump pump && block.getClass() == Pump.class){
            pump.buildType = () -> new WorkshopPumpBuild(pump);
        }
    }

    private static float facingRotation(Building build){
        if(build == null || build.block == null || !build.block.rotate) return 0f;
        return WorkshopContent.DRILL_MODE_WALL.equals(WorkshopContent.drillMode(build.block))
            ? build.rotation * 90f : 0f;
    }

    private static boolean hasTexture(DrillVisualData.Phase phase){
        return phase != null && phase.texture != null && !phase.texture.isEmpty();
    }

    private static float releaseTimeFor(DrillVisualData data){
        if(data == null) return 0f;
        if(hasTexture(data.release)) return Math.max(0.05f, data.releaseDuration());
        //With only a spinning run texture, still play a visible spin-down.
        if(hasTexture(data.run) && data.run.spinSpeed != 0f) return 0.45f;
        return 0f;
    }

    private static boolean active(float warmup, float lastDrillSpeed){
        return warmup > 0.01f && lastDrillSpeed > 0.000001f;
    }

    private static void drawVisual(Building build, DrillVisualData data, boolean active,
                                   float releaseTimer, float spinAngle){
        float scl = Draw.scl;
        Color prevColor = Draw.getColor();
        Draw.color();
        drawLayer(build.x, build.y, data.baseTexture, 1, 1, data.baseOffsetX, data.baseOffsetY,
            data.baseScale, 0, 0f, scl);

        DrillVisualData.Phase phase;
        boolean looping;
        float progress;
        float rotation = 0f;
        if(active){
            phase = data.run;
            looping = true;
            progress = -1f;
            rotation = spinAngle + facingRotation(build);
        }else if(releaseTimer > 0f && releaseTimeFor(data) > 0f){
            phase = hasTexture(data.release) ? data.release : data.run;
            looping = false;
            float duration = releaseTimeFor(data);
            progress = Mathf.clamp(1f - releaseTimer / Math.max(0.05f, duration));
            rotation = spinAngle + facingRotation(build);
        }else{
            phase = data.idle;
            looping = true;
            progress = -1f;
            rotation = facingRotation(build);
        }
        if(hasTexture(phase)){
            float fps = Math.max(0.1f, phase.fps);
            int frames = Math.max(1, phase.frames);
            float t = looping ? ((Time.time / 60f) * fps) : (progress * frames);
            int frame = (int)(looping ? Mathf.mod(t, frames) : Mathf.clamp(t, 0f, frames - 1f));
            drawLayer(build.x, build.y, phase.texture, frames, Math.max(1, phase.columns),
                phase.offsetX, phase.offsetY, phase.scale, frame, rotation, scl);
        }
        if(data.layers != null){
            for(DrillVisualData.Layer layer : data.layers){
                if(layer == null || !hasTexture(layer)) continue;
                if(build.block instanceof BurstDrill && layer.name != null && layer.name.startsWith("冲击")) continue;
                int frames = Math.max(1, layer.frames);
                float t = (Time.time / 60f) * Math.max(0.1f, layer.fps);
                int frame = (int)Mathf.mod(t, frames);
                float layerRotation = (Time.time / 60f) * layer.spinSpeed;
                drawLayer(build.x, build.y, layer.texture, frames, Math.max(1, layer.columns),
                    layer.offsetX, layer.offsetY, layer.scale, frame, layerRotation, scl, layer.additive);
            }
        }
        Draw.color(prevColor);
        Draw.reset();
    }

    private static void drawLayer(float x, float y, String file, int frames, int columns,
                                  float offsetX, float offsetY, float scale, int frame,
                                  float rotation, float scl){
        drawLayer(x, y, file, frames, columns, offsetX, offsetY, scale, frame, rotation, scl, false);
    }

    private static void drawLayer(float x, float y, String file, int frames, int columns,
                                  float offsetX, float offsetY, float scale, int frame,
                                  float rotation, float scl, boolean additive){
        if(file == null || file.isEmpty()) return;
        WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(file, frames, columns);
        if(loaded == null || loaded.frames.length == 0) return;
        TextureRegion region = loaded.frames[Mathf.clamp(frame, 0, loaded.frames.length - 1)];
        Draw.blend(additive ? Blending.additive : Blending.normal);
        Draw.rect(region, x + offsetX * scl, y + offsetY * scl,
            region.width * scale * scl, region.height * scale * scl, rotation);
        Draw.blend(Blending.normal);
    }

    /** State fields shared by the two Building subclasses (Java single inheritance). */
    private static final class ReleaseState{
        float releaseTimer;
        boolean wasRunning;
        float spinAngle;

        void update(DrillVisualData data, boolean running, float delta){
            if(data == null || !data.hasAnyTexture()) return;
            if(running){
                wasRunning = true;
                releaseTimer = 0f;
                if(data.run != null) spinAngle += data.run.spinSpeed * delta;
            }else if(wasRunning){
                wasRunning = false;
                releaseTimer = releaseTimeFor(data);
                if(releaseTimer <= 0f) spinAngle = 0f;
            }else if(releaseTimer > 0f){
                float duration = releaseTimeFor(data);
                float factor = duration > 0f ? Math.min(1f, releaseTimer / duration) : 0f;
                DrillVisualData.Phase phase = hasTexture(data.release) ? data.release : data.run;
                if(phase != null) spinAngle += phase.spinSpeed * factor * delta;
                releaseTimer = Math.max(0f, releaseTimer - Time.delta);
                if(releaseTimer <= 0f) spinAngle = 0f;
            }else{
                spinAngle = Mathf.mod(spinAngle, 360f);
            }
        }
    }

    public static class WorkshopDrillBuild extends DrillBuild{
        private final ReleaseState state = new ReleaseState();
        private String lastMode;

        public WorkshopDrillBuild(Drill drill){
            drill.super();
        }

        private boolean active(){
            return WorkshopDrillRenderer.active(warmup, lastDrillSpeed);
        }

        @Override
        public void onProximityUpdate(){
            super.onProximityUpdate();
            //Wall mode: mine wall drops in front of the drill instead of floor
            //ore.  The emitter faces the block rotation (right at rotation 0).
            if(!WorkshopContent.DRILL_MODE_WALL.equals(WorkshopContent.drillMode(block)) || tile == null) return;
            Drill drill = (Drill)block;
            int s = drill.size;
            int cornerX = tile.x - (s - 1) / 2, cornerY = tile.y - (s - 1) / 2;
            ObjectIntMap<Item> counts = new ObjectIntMap<>();
            for(int i = 0; i < s; i++){
                int rx = 0, ry = 0;
                switch(rotation){
                    case 0 -> { rx = cornerX + s; ry = cornerY + i; }
                    case 1 -> { rx = cornerX + i; ry = cornerY + s; }
                    case 2 -> { rx = cornerX - 1; ry = cornerY + i; }
                    default -> { rx = cornerX + i; ry = cornerY - 1; }
                }
                Tile wall = world.tile(rx, ry);
                Item drop = wall == null || wall.block() == null ? null : wall.block().itemDrop;
                if(drop != null && drop.hardness <= drill.tier){
                    counts.increment(drop, 1);
                }
            }
            dominantItem = null;
            dominantItems = 0;
            for(Item item : counts.keys()){
                int count = counts.get(item);
                if(count > dominantItems || (count == dominantItems && dominantItem != null && item.id < dominantItem.id)){
                    dominantItem = item;
                    dominantItems = count;
                }
            }
        }

        @Override
        public void updateTile(){
            String mode = WorkshopContent.drillMode(block);
            if(!java.util.Objects.equals(mode, lastMode)){
                lastMode = mode;
                onProximityUpdate();
            }
            super.updateTile();
            DrillVisualData data = WorkshopContent.drillVisualData(block, false);
            float delta = Math.min(Time.delta / 60f, 0.1f);
            state.update(data, active(), delta);
        }

        @Override
        public void draw(){
            DrillVisualData data = WorkshopContent.drillVisualData(block, false);
            if(data == null || !data.hasAnyTexture()){
                super.draw();
                return;
            }
            drawVisual(this, data, active(), state.releaseTimer, state.spinAngle);
        }
    }

    /** Impact drill (BurstDrill): keep its real burst progress + vanilla arrows/glow. */
    public static class WorkshopBurstDrillBuild extends BurstDrill.BurstDrillBuild{
        private final ReleaseState state = new ReleaseState();

        public WorkshopBurstDrillBuild(BurstDrill burst){
            burst.super();
        }

        private boolean active(){
            return warmup > 0.01f && lastDrillSpeed > 0.000001f;
        }

        @Override
        public void updateTile(){
            super.updateTile();
            DrillVisualData data = WorkshopContent.drillVisualData(block, false);
            float delta = Math.min(Time.delta / 60f, 0.1f);
            state.update(data, active(), delta);
        }

        @Override
        public void draw(){
            DrillVisualData data = WorkshopContent.drillVisualData(block, false);
            if(data == null || !data.hasAnyTexture()){
                super.draw();
                return;
            }
            drawVisual(this, data, active(), state.releaseTimer, state.spinAngle);
            BurstDrill burst = (BurstDrill)block;
            if(invertTime > 0f && burst.topInvertRegion != null && burst.topInvertRegion.found()){
                Draw.color();
                Draw.alpha(Interp.pow3Out.apply(invertTime));
                Draw.rect(burst.topInvertRegion, x, y);
                Draw.color();
            }
            drawBurstOverlay(burst, this);
        }
    }

    /** Vanilla BurstDrill arrow/glow animation, drawn after custom base/phase layers. */
    private static void drawBurstOverlay(BurstDrill burst, BurstDrill.BurstDrillBuild build){
        if(burst == null) return;
        float fract = build.smoothProgress;
        if(burst.arrowRegion != null && burst.arrowRegion.found()){
            for(int i = 0; i < 4; i++){
                for(int j = 0; j < burst.arrows; j++){
                    float arrowFract = burst.arrows - 1 - j;
                    float a = Mathf.clamp(fract * burst.arrows - arrowFract);
                    Tmp.v1.trns(i * 90 + 45, j * burst.arrowSpacing + burst.arrowOffset);
                    Draw.z(Layer.block);
                    Draw.color(burst.baseArrowColor, burst.arrowColor, a);
                    Draw.rect(burst.arrowRegion, build.x + Tmp.v1.x, build.y + Tmp.v1.y, i * 90);
                    Draw.color(burst.arrowColor);
                    if(burst.arrowBlurRegion != null && burst.arrowBlurRegion.found()){
                        Draw.z(Layer.blockAdditive);
                        Draw.blend(Blending.additive);
                        Draw.alpha(Mathf.pow(a, 10f));
                        Draw.rect(burst.arrowBlurRegion, build.x + Tmp.v1.x, build.y + Tmp.v1.y, i * 90);
                        Draw.blend();
                    }
                }
            }
        }
        Draw.color();
        if(burst.glowRegion != null && burst.glowRegion.found()){
            Drawf.additive(burst.glowRegion,
                Tmp.c2.set(burst.glowColor).a(Mathf.pow(fract, 3f) * burst.glowColor.a), build.x, build.y);
        }
        Draw.reset();
    }

    public static class WorkshopBeamDrillBuild extends BeamDrill.BeamDrillBuild{
        private final ReleaseState state = new ReleaseState();
        private @Nullable Item groundItem;
        private int groundCount;
        private float groundDumpTimer;
        private String lastMode;

        public WorkshopBeamDrillBuild(BeamDrill beam){
            beam.super();
        }

        private boolean groundMode(){
            return WorkshopContent.DRILL_MODE_GROUND.equals(WorkshopContent.drillMode(block));
        }

        private void updateGroundOre(){
            ObjectIntMap<Item> counts = new ObjectIntMap<>();
            if(tile != null && block != null){
                Seq<Tile> linked = new Seq<>();
                tile.getLinkedTilesAs(block, linked);
                for(Tile other : linked){
                    if(other == null || other.block() == null) continue;
                    Item drop = other.drop();
                    if(drop == null) continue;
                    BeamDrill beam = (BeamDrill)block;
                    if(drop.hardness > beam.tier) continue;
                    if(beam.blockedItems != null && beam.blockedItems.contains(drop)) continue;
                    counts.increment(drop, 1);
                }
            }
            groundItem = null;
            groundCount = 0;
            for(Item item : counts.keys()){
                int count = counts.get(item);
                if(groundItem == null
                    || (!item.lowPriority && groundItem.lowPriority)
                    || (item.lowPriority == groundItem.lowPriority && count > groundCount)
                    || (item.lowPriority == groundItem.lowPriority && count == groundCount && item.id < groundItem.id)){
                    groundItem = item;
                    groundCount = count;
                }
            }
            lastItem = groundItem;
        }

        private void updateGroundTile(){
            groundDumpTimer += delta();
            if(groundDumpTimer >= Math.max(0.05f, block.dumpTime / 60f / Math.max(0.01f, timeScale))){
                groundDumpTimer = 0f;
                dump(groundItem != null && items.has(groundItem) ? groundItem : null);
            }
            BeamDrill beam = (BeamDrill)block;
            int capacity = beam.itemCapacity;
            if(groundItem == null || groundCount <= 0){
                lastDrillSpeed = 0f;
                warmup = Mathf.approachDelta(warmup, 0f, 1f / 60f);
                return;
            }
            float delay = Math.max(0.01f, beam.getDrillTime(groundItem));
            float speed = Mathf.lerp(1f, beam.optionalBoostIntensity, optionalEfficiency) * efficiency;
            if(items.total() < capacity && efficiency > 0f){
                warmup = Mathf.approachDelta(warmup, 1f, 1f / 60f);
                lastDrillSpeed = (speed * groundCount * warmup) / delay;
                time += delta() * groundCount * speed * warmup;
                if(time >= delay){
                    int amount = (int)(time / delay);
                    for(int i = 0; i < amount && items.total() < capacity; i++){
                        offload(groundItem);
                    }
                    time %= delay;
                }
            }else{
                lastDrillSpeed = 0f;
                warmup = Mathf.approachDelta(warmup, 0f, 1f / 60f);
            }
        }

        @Override
        public void onProximityUpdate(){
            if(groundMode()){
                updateGroundOre();
            }else{
                super.onProximityUpdate();
            }
        }

        @Override
        public boolean shouldConsume(){
            if(groundMode()){
                return items.total() < block.itemCapacity && groundCount > 0 && enabled;
            }
            return super.shouldConsume();
        }

        private boolean active(){
            return WorkshopDrillRenderer.active(warmup, lastDrillSpeed);
        }

        @Override
        public void updateTile(){
            String mode = WorkshopContent.drillMode(block);
            if(!java.util.Objects.equals(mode, lastMode)){
                lastMode = mode;
                onProximityUpdate();
            }
            if(groundMode()){
                updateGroundTile();
            }else{
                super.updateTile();
            }
            DrillVisualData data = WorkshopContent.drillVisualData(block, false);
            float delta = Math.min(Time.delta / 60f, 0.1f);
            state.update(data, active(), delta);
        }

        @Override
        public void draw(){
            DrillVisualData data = WorkshopContent.drillVisualData(block, false);
            if(data == null || !data.hasAnyTexture()){
                if(groundMode()){
                    Draw.rect(block.region, x, y);
                    if(((BeamDrill)block).topRegion != null && ((BeamDrill)block).topRegion.found()){
                        Draw.rect(((BeamDrill)block).topRegion, x, y, rotdeg());
                    }
                    Draw.reset();
                }else{
                    super.draw();
                }
                return;
            }
            drawVisual(this, data, active(), state.releaseTimer, state.spinAngle);
        }
    }

    public static class WorkshopWallCrafterBuild extends WallCrafter.WallCrafterBuild{
        private final ReleaseState state = new ReleaseState();

        public WorkshopWallCrafterBuild(WallCrafter wall){
            wall.super();
        }

        private boolean active(){
            return warmup > 0.01f && lastEfficiency > 0.0001f;
        }

        @Override
        public void updateTile(){
            super.updateTile();
            DrillVisualData data = WorkshopContent.drillVisualData(block, false);
            float delta = Math.min(Time.delta / 60f, 0.1f);
            state.update(data, active(), delta);
        }

        @Override
        public void draw(){
            DrillVisualData data = WorkshopContent.drillVisualData(block, false);
            if(data == null || !data.hasAnyTexture()){
                super.draw();
                return;
            }
            drawVisual(this, data, active(), state.releaseTimer, state.spinAngle);
        }
    }

    public static class WorkshopPumpBuild extends Pump.PumpBuild{
        private final ReleaseState state = new ReleaseState();

        public WorkshopPumpBuild(Pump pump){
            pump.super();
        }

        private void applyForcedResult(){
            Seq<WorkshopContent.PumpLiquidRate> targets = WorkshopContent.pumpLiquidRates(block);
            if(targets.size == 0) return;
            WorkshopContent.PumpLiquidRate chosen = targets.first();
            for(WorkshopContent.PumpLiquidRate r : targets){
                if(liquidDrop != null && r.liquid.equals(liquidDrop.name)){ chosen = r; break; }
            }
            Content c = content.byName(chosen.liquid);
            if(c instanceof Liquid forced){
                liquidDrop = forced;
                amount = Math.max(0f, chosen.rate);
            }
        }

        @Override
        public void onProximityUpdate(){
            super.onProximityUpdate();
            applyForcedResult();
        }

        @Override
        public void updateTile(){
            applyForcedResult();
            super.updateTile();
            DrillVisualData data = WorkshopContent.drillVisualData(block, false);
            float delta = Math.min(Time.delta / 60f, 0.1f);
            state.update(data, warmup > 0.01f && liquidDrop != null, delta);
        }

        @Override
        public void draw(){
            DrillVisualData data = WorkshopContent.drillVisualData(block, false);
            if(data == null || !data.hasAnyTexture()){
                super.draw();
                return;
            }
            drawVisual(this, data, warmup > 0.01f && liquidDrop != null, state.releaseTimer, state.spinAngle);
        }
    }

    public static class WorkshopSolidPumpBuild extends SolidPump.SolidPumpBuild{
        private final ReleaseState state = new ReleaseState();

        public WorkshopSolidPumpBuild(SolidPump pump){
            pump.super();
        }

        private void applyForcedResult(){
            Seq<WorkshopContent.PumpLiquidRate> targets = WorkshopContent.pumpLiquidRates(block);
            if(targets.size > 0){
                WorkshopContent.PumpLiquidRate r = targets.first();
                Content c = content.byName(r.liquid);
                if(c instanceof Liquid forced && block instanceof SolidPump pump){
                    pump.result = forced;
                    validTiles = Math.max(0f, r.rate);
                }
            }
        }

        @Override
        public void onProximityUpdate(){
            super.onProximityUpdate();
            applyForcedResult();
        }

        @Override
        public void updateTile(){
            applyForcedResult();
            super.updateTile();
            DrillVisualData data = WorkshopContent.drillVisualData(block, false);
            float delta = Math.min(Time.delta / 60f, 0.1f);
            state.update(data, warmup > 0.01f && lastPump > 0.0001f, delta);
        }

        @Override
        public void draw(){
            DrillVisualData data = WorkshopContent.drillVisualData(block, false);
            if(data == null || !data.hasAnyTexture()){
                super.draw();
                return;
            }
            drawVisual(this, data, warmup > 0.01f && lastPump > 0.0001f, state.releaseTimer, state.spinAngle);
        }
    }

    public static class WorkshopFrackerBuild extends Fracker.FrackerBuild{
        private final ReleaseState state = new ReleaseState();

        public WorkshopFrackerBuild(Fracker fracker){
            fracker.super();
        }

        private void applyForcedResult(){
            Seq<WorkshopContent.PumpLiquidRate> targets = WorkshopContent.pumpLiquidRates(block);
            if(targets.size > 0){
                WorkshopContent.PumpLiquidRate r = targets.first();
                Content c = content.byName(r.liquid);
                if(c instanceof Liquid forced && block instanceof Fracker fracker){
                    fracker.result = forced;
                    validTiles = Math.max(0f, r.rate);
                }
            }
        }

        @Override
        public void updateTile(){
            applyForcedResult();
            super.updateTile();
            DrillVisualData data = WorkshopContent.drillVisualData(block, false);
            float delta = Math.min(Time.delta / 60f, 0.1f);
            state.update(data, warmup > 0.01f && lastPump > 0.0001f, delta);
        }

        @Override
        public void draw(){
            DrillVisualData data = WorkshopContent.drillVisualData(block, false);
            if(data == null || !data.hasAnyTexture()){
                super.draw();
                return;
            }
            drawVisual(this, data, warmup > 0.01f && lastPump > 0.0001f, state.releaseTimer, state.spinAngle);
        }
    }
}
