package dsh.planetforge;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.struct.ObjectIntMap;
import arc.struct.Seq;
import mindustry.game.Team;
import mindustry.type.Item;
import mindustry.world.Tile;
import mindustry.world.blocks.production.BeamDrill;

import static mindustry.Vars.*;

/**
 * Custom BeamDrill subclass.  In ground mode it must not show the vanilla
 * wall-laser placement preview (dashed beam range / target wall lasers).
 */
public class WorkshopBeamDrill extends BeamDrill{
    public WorkshopBeamDrill(String name){
        super(name);
    }

    private boolean groundMode(){
        return WorkshopContent.DRILL_MODE_GROUND.equals(WorkshopContent.drillMode(this));
    }

    private boolean canMineGround(Tile tile){
        if(tile == null || tile.block() == null || tile.block().isStatic()) return false;
        Item drop = tile.drop();
        return drop != null && drop.hardness <= tier
            && (blockedItems == null || !blockedItems.contains(drop));
    }

    @Override
    public boolean canPlaceOn(Tile tile, Team team, int rotation){
        if(groundMode()){
            if(tile == null) return false;
            Seq<Tile> linked = new Seq<>();
            tile.getLinkedTilesAs(this, linked);
            for(Tile other : linked){
                if(canMineGround(other)) return true;
            }
            return false;
        }
        return super.canPlaceOn(tile, team, rotation);
    }

    @Override
    public void drawPlace(int x, int y, int rotation, boolean valid){
        if(!groundMode()){
            super.drawPlace(x, y, rotation, valid);
            return;
        }
        //Ground mode: validate / preview ground ore exactly like vanilla Drill,
        //without importing BeamDrill's wall-facing laser preview.
        Tile tile = world.tile(x, y);
        if(tile != null){
            ObjectIntMap<Item> counts = new ObjectIntMap<>();
            int blocked = 0;
            Seq<Tile> linked = new Seq<>();
            tile.getLinkedTilesAs(this, linked);
            for(Tile other : linked){
                if(other == null) continue;
                Item drop = other.drop();
                if(drop == null) continue;
                if(drop.hardness <= tier && (blockedItems == null || !blockedItems.contains(drop))){
                    counts.increment(drop, 1);
                }else{
                    blocked++;
                }
            }
            Item best = null;
            int count = 0;
            for(Item item : counts.keys()){
                int c = counts.get(item);
                if(best == null
                    || (!item.lowPriority && best.lowPriority)
                    || (item.lowPriority == best.lowPriority
                        && (c > count || (c == count && item.id < best.id)))){
                    best = item;
                    count = c;
                }
            }
            if(best != null){
                float width = drawPlaceText(Core.bundle.formatFloat(
                    "bar.drillspeed", 60f / getDrillTime(best) * count, 2), x, y, valid);
                float dx = x * tilesize + offset - width / 2f - 4f;
                float dy = y * tilesize + offset + size * tilesize / 2f + 5f;
                float s = iconSmall / 4f;
                Draw.mixcol(Color.darkGray, 1f);
                Draw.rect(best.fullIcon, dx, dy - 1f, s, s);
                Draw.reset();
                Draw.rect(best.fullIcon, dx, dy, s, s);
            }else if(blocked > 0){
                drawPlaceText(Core.bundle.get("bar.drilltierreq"), x, y, valid);
            }
        }
    }
}
