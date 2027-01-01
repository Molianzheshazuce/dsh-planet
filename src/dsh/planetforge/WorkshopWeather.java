package dsh.planetforge;

import mindustry.type.weather.ParticleWeather;

/**
 * Custom particle weather. Vanilla Weather.isHidden() is hard-coded to true, so
 * custom weathers need an override to stay visible in weather lists / rules.
 */
public class WorkshopWeather extends ParticleWeather{
    public WorkshopWeather(String name){
        super(name);
    }

    @Override
    public boolean isHidden(){
        return hidden;
    }
}
