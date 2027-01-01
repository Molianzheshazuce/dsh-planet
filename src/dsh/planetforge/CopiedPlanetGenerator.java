package dsh.planetforge;

import arc.graphics.*;
import arc.math.*;
import arc.math.geom.*;
import mindustry.maps.generators.*;

/**
 * Renders a copied planet with the source planet's terrain generator while keeping
 * the custom planet's own sectors, rules and weather.
 */
public class CopiedPlanetGenerator extends ForgePlanetGenerator{
    private final PlanetGenerator source;

    public CopiedPlanetGenerator(PlanetGenerator source){
        this.source = source;
    }

    @Override
    public float getHeight(Vec3 position){
        try{
            float height = source == null ? super.getHeight(position) : source.getHeight(position);
            if(Float.isNaN(height) || Float.isInfinite(height)) return super.getHeight(position);
            //Mod planets can use much taller displacement than the custom grid outline;
            //clamp so the terrain remains visible without burying the sector grid.
            return Mathf.clamp(height, -0.5f, 0.5f);
        }catch(Throwable ignored){
            return super.getHeight(position);
        }
    }

    @Override
    public void getColor(Vec3 position, Color out){
        try{
            if(source == null){
                super.getColor(position, out);
            }else{
                source.getColor(position, out);
            }
        }catch(Throwable ignored){
            super.getColor(position, out);
        }
    }

    @Override
    public boolean isEmissive(){
        //Use this planet's own team-glow setting instead of the copied source's
        //hard-coded Sharded/Crux lights.
        return super.isEmissive();
    }
}
