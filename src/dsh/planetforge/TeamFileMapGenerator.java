package dsh.planetforge;

import mindustry.game.*;
import mindustry.maps.*;
import mindustry.maps.generators.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.storage.CoreBlock;
import mindustry.world.blocks.storage.CoreBlock.CoreBuild;

import static mindustry.Vars.*;

/**
 * Loads a campaign/user map while allowing the planet to use a different player team.
 *
 * Vanilla FileMapGenerator requires a core owned by rules.defaultTeam. Maps are authored
 * with their original team, so changing the planet team would otherwise fail validation
 * with "All maps must have a core." before the world could load.
 */
public class TeamFileMapGenerator extends FileMapGenerator{

    public TeamFileMapGenerator(Map map, SectorPreset preset){
        super(map, preset);
    }

    @Override
    public void generate(Tiles tiles, WorldParams params){
        Team desired = state.rules.defaultTeam == null ? Team.sharded : state.rules.defaultTeam;
        Team mapTeam = mapTeam();
        Sector sector = state.rules.sector;
        boolean sectorHasCore = sector != null && sector.info != null && sector.info.hasCore;

        state.rules.defaultTeam = mapTeam;
        try{
            try{
                super.generate(tiles, params);
            }catch(IllegalArgumentException e){
                //Some maps use a team that is not in Map.teams (or have several
                //teams present). Recover by taking an actual core from the loaded
                //world and assigning it to the configured player team.
                if(!"All maps must have a core.".equals(e.getMessage())) throw e;
                state.rules.defaultTeam = desired;
                recoverCore(desired, e);
            }
        }finally{
            state.rules.defaultTeam = desired;
        }

        //The map was validated against its authored team. Move its cores to the
        //configured player team so the sector is actually playable.
        if(mapTeam != desired && !sectorHasCore){
            for(Tile tile : world.tiles){
                if(tile.block() instanceof CoreBlock && tile.team() == mapTeam){
                    tile.setTeam(desired);
                    if(tile.build instanceof CoreBuild core){
                        core.team = desired;
                    }
                }
            }
        }

        //Any launch loadout that was placed on the authored core should remain usable.
        state.rules.defaultTeam = desired;
    }

    private void recoverCore(Team desired, IllegalArgumentException original){
        Sector sector = state.rules.sector;
        Tile fallback = null;

        for(Tile tile : world.tiles){
            if(!tile.isCenter() || !(tile.block() instanceof CoreBlock)) continue;
            if(fallback == null) fallback = tile;
            if(tile.team() != state.rules.waveTeam){
                assignCore(tile, desired, sector);
                return;
            }
        }

        if(fallback != null){
            assignCore(fallback, desired, sector);
            return;
        }

        throw original;
    }

    private void assignCore(Tile tile, Team desired, Sector sector){
        tile.setTeam(desired);
        if(tile.build instanceof CoreBuild core){
            core.team = desired;
        }
        if(sector != null && sector.allowLaunchLoadout()){
            Schematics.placeLaunchLoadout(tile.x, tile.y);
        }
        state.map = map;
    }

    private Team mapTeam(){
        if(map != null && map.teams != null && map.teams.size > 0){
            if(map.teams.contains(Team.sharded.id)) return Team.sharded;
            return Team.get(map.teams.first());
        }
        return Team.sharded;
    }
}
