package dsh.planetforge;

import arc.graphics.g2d.Draw;
import arc.graphics.g2d.TextureRegion;
import arc.math.Mathf;
import arc.math.geom.Geometry;
import arc.util.Time;
import arc.util.Tmp;
import arc.util.io.Reads;
import mindustry.content.Blocks;
import mindustry.gen.Building;
import mindustry.graphics.Layer;
import mindustry.type.Item;
import mindustry.world.Block;
import mindustry.world.blocks.Autotiler.SliceMode;
import mindustry.world.blocks.distribution.Conveyor;
import mindustry.world.blocks.distribution.StackConveyor;

import static mindustry.Vars.*;

/** Installs optional custom conveyor animation and the stacked-conveyor mode. */
public class WorkshopConveyorRenderer{
    private WorkshopConveyorRenderer(){
    }

    public static void install(Block block){
        if(block instanceof StackConveyor stack && !(block instanceof Conveyor)){
            stack.drawCached = false;
            stack.buildType = () -> new WorkshopStackConveyorBuild(stack);
            return;
        }
        if(!(block instanceof Conveyor conveyor)) return;
        if(WorkshopContent.stackConveyor(block)){
            WorkshopContent.Def def = WorkshopContent.defOf(block);
            if(def != null){
                if(def.preStackItemCapacity < 0) def.preStackItemCapacity = conveyor.itemCapacity;
                conveyor.itemCapacity = Math.max(10, conveyor.itemCapacity);
            }
            conveyor.drawCached = false;
            conveyor.buildType = () -> new WorkshopStackConveyorBuild((StackConveyor)Blocks.plastaniumConveyor);
        }else{
            conveyor.drawCached = false;
            conveyor.buildType = () -> new WorkshopConveyorBuild(conveyor);
        }
    }

    public static class WorkshopConveyorBuild extends Conveyor.ConveyorBuild{
        public WorkshopConveyorBuild(Conveyor conveyor){
            conveyor.super();
        }

        @Override
        public void draw(){
            ConveyorVisualData data = WorkshopContent.conveyorVisualData(block, false);
            if(data == null || !data.hasAnyTexture()){
                super.draw();
                return;
            }
            Draw.z(Layer.block - 0.2f);
            int frames = Mathf.clamp(data.frames, 1, ConveyorVisualData.MAX_FRAMES);
            int row = Mathf.clamp(blendbits, 0, ConveyorVisualData.ROWS - 1);
            int frame = enabled && clogHeat <= 0.5f && !state.rules.editor
                ? (int)Mathf.mod((Time.time / 60f) * Math.max(0.01f, data.fps), frames) : 0;
            String tileFile = data.tile(row, frame);
            if(tileFile == null || tileFile.isEmpty()) tileFile = data.tile(row, 0);
            if(tileFile == null || tileFile.isEmpty()) tileFile = data.tile(0, frame);
            if(tileFile == null || tileFile.isEmpty()) tileFile = data.tile(0, 0);
            boolean drew = false;
            if(tileFile != null && !tileFile.isEmpty()){
                drawVisualFrame(tileFile, 1, 1, 0,
                    data.tileOffsetX, data.tileOffsetY, data.tileScale, 0f);
                drew = true;
            }
            if(!drew && data.baseTexture != null && !data.baseTexture.isEmpty()){
                drawVisualFrame(data.baseTexture, 1, 1, 0,
                    data.baseOffsetX, data.baseOffsetY, data.baseScale, 0f);
                drew = true;
            }
            if(data.moveTexture != null && !data.moveTexture.isEmpty()){
                int moveFrames = Math.max(1, data.moveFrames);
                int columns = Math.max(1, data.moveColumns);
                int moveFrame = enabled && clogHeat <= 0.5f && !state.rules.editor
                    ? (int)Mathf.mod((Time.time / 60f) * Math.max(0.01f, data.moveFps), moveFrames) : 0;
                drawVisualFrame(data.moveTexture, moveFrames, columns, moveFrame,
                    data.moveOffsetX, data.moveOffsetY, data.moveScale, 0f);
                drew = true;
            }
            if(!drew){
                super.draw();
                return;
            }
            drawItems();
        }

        private void drawVisualFrame(String file, int frames, int columns, int frame,
                                     float offsetX, float offsetY, float scale, float rotation){
            WorkshopVisual.Loaded loaded = WorkshopVisual.loadTexture(file, frames, columns);
            if(loaded == null || loaded.frames.length == 0) return;
            TextureRegion region = loaded.frames[Mathf.clamp(frame, 0, loaded.frames.length - 1)];
            Draw.rect(region, x + offsetX, y + offsetY,
                region.width * Draw.scl * scale, region.height * Draw.scl * scale,
                rotation + this.rotation * 90f);
        }

        private void drawItems(){
            Draw.z(Layer.block - 0.1f);
            float layer = Layer.block - 0.1f, wwidth = world.unitWidth(), wheight = world.unitHeight(), scaling = 0.01f;
            for(int i = 0; i < len; i++){
                var item = ids[i];
                if(item == null) continue;
                Tmp.v1.trns(rotation * 90, tilesize, 0);
                Tmp.v2.trns(rotation * 90, -tilesize / 2f, xs[i] * tilesize / 2f);
                float ix = (x + Tmp.v1.x * ys[i] + Tmp.v2.x);
                float iy = (y + Tmp.v1.y * ys[i] + Tmp.v2.y);
                Draw.z(layer + (ix / wwidth + iy / wheight) * scaling);
                Draw.rect(item.fullIcon, ix, iy, itemSize, itemSize);
            }
        }

        /** When a sector was saved in stacked mode, skip its two extra floats. */
        @Override
        public void read(Reads read, byte revision){
            if(revision >= 2){
                read.i();
                read.f();
                len = 0;
                return;
            }
            super.read(read, revision);
        }
    }

    public static class WorkshopStackConveyorBuild extends StackConveyor.StackConveyorBuild{
        private static final int STATE_MOVE = 0, STATE_LOAD = 1, STATE_UNLOAD = 2;
        private final StackConveyor stack;
        private final boolean vanillaStackSave;

        public WorkshopStackConveyorBuild(StackConveyor conveyor){
            conveyor.super();
            this.stack = conveyor;
            //The old ConveyorBuild save format (revision 1) only applies to
            //custom Conveyor blocks running in stacked mode. Imported
            //StackConveyor templates already used link/cooldown on revision 0.
            this.vanillaStackSave = conveyor != Blocks.plastaniumConveyor;
        }

        @Override
        public void drawCached(){
            ConveyorVisualData data = WorkshopContent.conveyorVisualData(block, false);
            if(data == null || !data.hasStackTextures()){
                super.drawCached();
                return;
            }
            String main = state == STATE_LOAD ? data.stackLoadTexture
                : state == STATE_UNLOAD ? data.stackUnloadTexture : data.stackMoveTexture;
            if(main == null || main.isEmpty()){
                main = data.stackMoveTexture != null && !data.stackMoveTexture.isEmpty()
                    ? data.stackMoveTexture : data.stackLoadTexture;
            }
            WorkshopVisual.Loaded loaded = main == null || main.isEmpty() ? null
                : WorkshopVisual.loadTexture(main, 1, 1);
            if(loaded == null || loaded.frames.length == 0){
                super.drawCached();
                return;
            }
            TextureRegion mainRegion = loaded.frames[0];
            WorkshopVisual.Loaded moveLoaded = data.stackMoveTexture == null || data.stackMoveTexture.isEmpty()
                ? null : WorkshopVisual.loadTexture(data.stackMoveTexture, 1, 1);
            TextureRegion moveRegion = moveLoaded != null && moveLoaded.frames.length > 0
                ? moveLoaded.frames[0]
                : (stack.regions != null && stack.regions.length > 0 ? stack.regions[0] : mainRegion);
            Draw.z(Layer.block - 0.2f);
            Draw.rect(mainRegion, x, y, rotation * 90f);
            if(data.stackEdgeTexture != null && !data.stackEdgeTexture.isEmpty()){
                WorkshopVisual.Loaded edge = WorkshopVisual.loadTexture(data.stackEdgeTexture, 1, 1);
                if(edge != null && edge.frames.length > 0){
                    for(int i = 0; i < 4; i++){
                        if((blendprox & (1 << i)) == 0){
                            Draw.rect(edge.frames[0], x, y, (rotation - i) * 90f);
                        }
                    }
                }
            }
            //Match StackConveyorBuild.drawCached(): draw sliced move regions at
            //load/unload connection fronts.
            if(state == STATE_LOAD){
                for(int i = 0; i < 4; i++){
                    int dir = Mathf.mod(rotation - i, 4);
                    Building near = nearby(dir);
                    if((blendprox & (1 << i)) != 0 && i != 0 && near != null && !near.block.squareSprite){
                        Draw.rect(stack.sliced(moveRegion, SliceMode.bottom),
                            x + Geometry.d4x(dir) * tilesize * 0.75f,
                            y + Geometry.d4y(dir) * tilesize * 0.75f, dir * 90f);
                    }
                }
            }else if(state == STATE_UNLOAD){
                if((blendprox & 1) != 0 && front() != null && !front().block.squareSprite){
                    Draw.rect(stack.sliced(moveRegion, SliceMode.top),
                        x + Geometry.d4x(rotation) * tilesize * 0.75f,
                        y + Geometry.d4y(rotation) * tilesize * 0.75f, rotation * 90f);
                }
            }
        }

        @Override
        public void draw(){
            drawCached();
            super.draw();
        }

        @Override
        public byte version(){
            return 2;
        }

        @Override
        public boolean acceptItem(Building source, Item item){
            if(this == source){
                return items.total() < getMaximumAccepted(item)
                    && (!items.any() || items.has(item));
            }
            if(cooldown > stack.recharge - 1f) return false;
            return !((state != STATE_LOAD)
                || (items.any() && !items.has(item))
                || items.total() >= getMaximumAccepted(item)
                || front() == source);
        }

        @Override
        public void onProximityUpdate(){
            super.onProximityUpdate();
            //Match StackConveyorBuild.onProximityUpdate() using the custom
            //blending check so a perpendicular conveyor behind the start tile
            //does not turn the LOAD texture into MOVE.
            state = STATE_MOVE;
            boolean frontBlends = stackBlendsDirection(0);
            boolean backBlends = stackBlendsDirection(2);
            boolean straight = !stackBlendsDirection(1) && !stackBlendsDirection(3);
            if(straight && frontBlends && (!backBlends
                || (back() instanceof StackConveyor.StackConveyorBuild b && b.state == STATE_UNLOAD))){
                state = STATE_LOAD;
            }
            if(stack.outputRouter && straight && !frontBlends && backBlends){
                state = STATE_UNLOAD;
            }
            if(!stack.outputRouter && !(front() instanceof StackConveyor.StackConveyorBuild)){
                state = STATE_UNLOAD;
            }
            if(state == STATE_LOAD){
                for(Building near : proximity){
                    if(near instanceof StackConveyor.StackConveyorBuild && near.front() == this){
                        state = STATE_MOVE;
                        break;
                    }
                }
            }

            //StackConveyor.blends() checks the neighbour's block class.
            //Custom stacked conveyors based on Conveyor are not stack blocks,
            //so compute the same direction mask while treating adjacent
            //StackConveyorBuild instances as stack conveyors.
            int mask = 0;
            for(int i = 0; i < 4; i++){
                if(stackBlendsDirection(i)
                    && (state != STATE_UNLOAD || stack.outputRouter || i == 0
                        || nearby(Mathf.mod(rotation - i, 4)) instanceof StackConveyor.StackConveyorBuild)){
                    mask |= (1 << i);
                }
            }
            blendprox = mask;
        }

        /** StackConveyor.blends() with custom Conveyor blocks treated as stack blocks. */
        private boolean stackBlendsDirection(int direction){
            int dir = Mathf.mod(rotation - direction, 4);
            Building near = nearby(dir);
            if(near == null || near.team != team) return false;
            Block other = near.block;
            boolean otherStack = other instanceof StackConveyor
                || near instanceof StackConveyor.StackConveyorBuild;
            if(state == STATE_LOAD){
                return other.outputsItems()
                    && stack.lookingAtEither(tile, rotation, near.tileX(), near.tileY(),
                        near.rotation, other);
            }else if(state == STATE_UNLOAD && !stack.outputRouter){
                return other.acceptsItems
                    && (!other.noSideBlend || stack.lookingAtEither(tile, rotation, near.tileX(),
                        near.tileY(), near.rotation, other))
                    && (stack.notLookingAt(tile, rotation, near.tileX(), near.tileY(),
                        near.rotation, other)
                        || (otherStack && stack.facing(near.tileX(), near.tileY(), near.rotation,
                            tile.x, tile.y)))
                    && !(world.build(near.tileX(), near.tileY()) instanceof StackConveyor.StackConveyorBuild s && s.state == STATE_UNLOAD)
                    && !(world.build(near.tileX(), near.tileY()) instanceof StackConveyor.StackConveyorBuild s2
                        && s2.state == STATE_MOVE
                        && !stack.facing(near.tileX(), near.tileY(), near.rotation, tile.x, tile.y));
            }
            return other.outputsItems()
                && stack.blendsArmored(tile, rotation, near.tileX(), near.tileY(),
                    near.rotation, other)
                && otherStack;
        }

        @Override
        public void updateTile(){
            float eff = enabled ? (efficiency + stack.baseEfficiency) : 1f;
            if(cooldown > 0f) cooldown = Mathf.clamp(cooldown - stack.speed * eff * delta(), 0f, stack.recharge);
            if(link == -1) return;
            if(cooldown > 0f) return;
            if(lastItem == null || !items.has(lastItem)) lastItem = items.first();
            if(lastItem == null || !enabled) return;

            Building front = front();
            if(state == STATE_UNLOAD){
                while(lastItem != null && dump(lastItem)){
                    items.remove(lastItem, 1);
                    if(!items.has(lastItem)){
                        poofOut();
                        lastItem = null;
                        break;
                    }
                }
            }else if(state != STATE_LOAD
                || items.total() >= getMaximumAccepted(lastItem)){
                if(front instanceof StackConveyor.StackConveyorBuild
                    && front.team == team
                    && ((StackConveyor.StackConveyorBuild)front).link == -1){
                    StackConveyor.StackConveyorBuild receiver = (StackConveyor.StackConveyorBuild)front;
                    receiver.items.add(items);
                    receiver.lastItem = lastItem;
                    receiver.link = tile.pos();
                    link = -1;
                    items.clear();
                    cooldown = stack.recharge;
                    receiver.cooldown = 1f;
                }
            }
        }

        /** Read an old normal-ConveyorBuild save and convert its item positions into a stack. */
        @Override
        public void read(Reads read, byte revision){
            if(revision >= 2){
                super.read(read, revision);
                return;
            }
            if(vanillaStackSave){
                super.read(read, revision);
                return;
            }
            int amount = read.i();
            int[] counts = new int[content.items().size];
            for(int i = 0; i < amount; i++){
                short id;
                if(revision == 0){
                    int val = read.i();
                    id = (short)(((byte)(val >> 24)) & 0xff);
                }else{
                    id = read.s();
                    read.b();
                    read.b();
                }
                if(id >= 0 && id < counts.length) counts[id]++;
            }
            items.clear();
            for(int i = 0; i < counts.length; i++){
                if(counts[i] > 0) items.add(content.item(i), counts[i]);
            }
            lastItem = items.first();
            link = items.any() && tile != null ? tile.pos() : -1;
            cooldown = 0f;
        }
    }
}
