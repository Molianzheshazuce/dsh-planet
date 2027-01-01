package dsh.planetforge;

import arc.graphics.*;
import arc.math.*;
import arc.math.geom.*;
import arc.util.noise.*;
import mindustry.Vars;
import mindustry.game.*;
import mindustry.graphics.g3d.*;
import mindustry.maps.generators.*;
import mindustry.type.*;

import java.io.*;
import arc.util.serialization.Base64Coder;
import java.util.zip.*;

/**
 * The planet generator is mostly a size lookup and a colour source: every playable
 * sector uses a SectorPreset backed by a user-authored FileMapGenerator.
 *
 * The visible surface now comes from an RGB paint map (3 bytes per pixel).  An
 * empty map means a plain white surface; the editor can paint it, import an
 * image, or auto-generate it from two colours.
 */
public class ForgePlanetGenerator extends PlanetGenerator{
    public Color color1 = Color.valueOf("275a86");
    public Color color2 = Color.valueOf("79c8b7");

    public float mountainHeight = 0f;
    public float mountainScale = 1.5f;
    public boolean ring = false;
    public float ringInner = 1.35f;
    public float ringOuter = 1.95f;
    public Color ringColor = Color.valueOf("b8d8ff");
    public float ringAlpha = 0.4f;
    /** Vanilla-style team-coloured night lights, scaled by sector base light coverage. */
    public boolean teamGlow = true;
    public Team glowTeam = Team.sharded;
    public Team glowEnemyTeam = Team.crux;
    public Planet planet;
    /** Restrict launches to non-mainline sectors like vanilla Serpulo. */
    public boolean launchRestrictions = false;

    /** RGB888 equirectangular surface, row 0 = north. */
    private byte[] surface;
    private int surfaceW = 256, surfaceH = 128;

    public void setColors(Color color1, Color color2){
        this.color1.set(color1);
        this.color2.set(color2);
    }

    public void setAppearance(PlanetForgeMod.PlanetConfig cfg){
        mountainHeight = Mathf.clamp(cfg.mountainHeight, 0f, 1.5f);
        mountainScale = Mathf.clamp(cfg.mountainScale, 0.2f, 8f);
        ring = cfg.ring;
        ringInner = Mathf.clamp(cfg.ringInner, 1.01f, 4f);
        ringOuter = Mathf.clamp(cfg.ringOuter, 1.02f, 5f);
        if(ringOuter <= ringInner) ringOuter = ringInner + 0.25f;
        ringColor = Color.valueOf(cfg.ringColor == null ? "b8d8ff" : cfg.ringColor);
        ringAlpha = Mathf.clamp(cfg.ringAlpha, 0f, 1f);
        teamGlow = cfg.teamGlow;
        glowTeam = PlanetForgeMod.resolveTeam(cfg.team, Team.sharded);
        glowEnemyTeam = PlanetForgeMod.resolveTeam(cfg.enemyTeam, Team.crux);
        launchRestrictions = cfg.launchRestrictions;
    }

    public void setSurface(PlanetForgeMod.PlanetConfig cfg){
        surfaceW = Mathf.clamp(cfg.surfaceW, 32, 1024);
        surfaceH = Mathf.clamp(cfg.surfaceH, 16, 512);

        byte[] data = decodeSurface(cfg.surface);
        if(data == null){
            surface = null;
            return;
        }

        if(data.length == surfaceW * surfaceH * 3){
            surface = data;
        }else if(data.length == surfaceW * surfaceH){
            //Old blend-map format: convert once using the auto-generate colours.
            surface = toRgbSurface(data, surfaceW, surfaceH, color1, color2);
        }else{
            surface = null;
        }
    }

    public boolean hasSurface(){
        return surface != null;
    }

    /** Raw RGB888 equirectangular map (row 0 = north), or null for the plain white planet. */
    public byte[] surfaceRgb(){
        return surface;
    }

    public int surfaceWidth(){
        return surfaceW;
    }

    public int surfaceHeight(){
        return surfaceH;
    }

    /** Builds an RGB surface from the two auto-generate colours and the same noise seed. */
    public static byte[] buildAutoSurface(int w, int h, Color a, Color b){
        byte[] data = new byte[w * h * 3];
        Color tmp = new Color();
        for(int y = 0; y < h; y++){
            float v = 1f - (y + 0.5f) / h;      // row 0 = north
            float lat = (v - 0.5f) * Mathf.PI;
            float cosLat = Mathf.cos(lat);
            float sinLat = Mathf.sin(lat);
            for(int x = 0; x < w; x++){
                float u = (x + 0.5f) / w;
                float lon = (u - 0.5f) * Mathf.PI2;
                float n = Simplex.noise3d(1837, 4, 0.55, 1.35,
                    cosLat * Mathf.sin(lon), sinLat, cosLat * Mathf.cos(lon));
                float f = Mathf.clamp((n + 1f) * 0.5f);
                tmp.set(a).lerp(b, f);
                int index = (y * w + x) * 3;
                data[index] = (byte)Mathf.clamp(Math.round(tmp.r * 255f), 0, 255);
                data[index + 1] = (byte)Mathf.clamp(Math.round(tmp.g * 255f), 0, 255);
                data[index + 2] = (byte)Mathf.clamp(Math.round(tmp.b * 255f), 0, 255);
            }
        }
        return data;
    }

    /** Converts an old 1-byte blend map into an RGB map. */
    public static byte[] toRgbSurface(byte[] blend, int w, int h, Color a, Color b){
        if(blend == null || blend.length != w * h) return null;
        byte[] data = new byte[w * h * 3];
        Color tmp = new Color();
        for(int i = 0; i < blend.length; i++){
            float f = (blend[i] & 0xff) / 255f;
            tmp.set(a).lerp(b, f);
            data[i * 3] = (byte)Mathf.clamp(Math.round(tmp.r * 255f), 0, 255);
            data[i * 3 + 1] = (byte)Mathf.clamp(Math.round(tmp.g * 255f), 0, 255);
            data[i * 3 + 2] = (byte)Mathf.clamp(Math.round(tmp.b * 255f), 0, 255);
        }
        return data;
    }

    public static String encodeSurface(byte[] data){
        if(data == null || data.length == 0) return "";
        try{
            Deflater deflater = new Deflater(Deflater.BEST_SPEED);
            deflater.setInput(data);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            while(!deflater.finished()){
                int count = deflater.deflate(buffer);
                out.write(buffer, 0, count);
            }
            deflater.end();
            return new String(Base64Coder.encode(out.toByteArray()));
        }catch(Throwable t){
            return "";
        }
    }

    public static byte[] decodeSurface(String encoded){
        if(encoded == null || encoded.isEmpty()) return null;
        try{
            byte[] compressed = Base64Coder.decode(encoded);
            Inflater inflater = new Inflater();
            inflater.setInput(compressed);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            while(!inflater.finished()){
                int count = inflater.inflate(buffer);
                if(count == 0) break;
                out.write(buffer, 0, count);
            }
            inflater.end();
            return out.toByteArray();
        }catch(Throwable t){
            return null;
        }
    }

    @Override
    public float getHeight(Vec3 position){
        if(mountainHeight <= 0.0001f) return 0f;
        float n = Simplex.noise3d(1847, 4, 0.52, mountainScale, position.x, position.y, position.z);
        return Mathf.clamp((n + 1f) * 0.5f) * mountainHeight;
    }

    @Override
    public int getSectorSize(Sector sector){
        int size = PlanetForgeMod.sectorSizes.get(sector.id, PlanetForgeMod.DEFAULT_MAP_SIZE);
        return size % 2 == 0 ? size : size + 1;
    }

    @Override
    public void addWeather(Sector sector, Rules rules){
        //Keep the weather defined by the user's map.
        rules.weather.clear();
    }

    @Override
    public boolean allowLanding(Sector sector){
        if(sector == null) return false;
        if(sector.preset == null){
            //Unbound numbered sectors are only available if the planet enables them.
            if(planet == null || !planet.allowLaunchToNumbered) return false;
            if(!launchRestrictions) return true;
            return sector.hasBase() || sector.near().contains(this::allowNumberedLaunch);
        }
        if(sector.preset.sector != sector) return false;
        if(!launchRestrictions || isMainlineSector(sector)) return true;
        return sector.hasBase() || sector.near().contains(this::allowNumberedLaunch);
    }

    @Override
    public boolean allowAcceleratorLanding(Sector sector){
        if(sector == null) return false;
        if(sector.preset == null){
            return planet != null && planet.allowLaunchToNumbered;
        }
        //The Interplanetary Accelerator bypasses the core/adjacency restriction.
        return sector.preset.sector == sector;
    }

    /**
     * True for sectors that are part of the main tech tree. Custom sectors created
     * by this mod are always-unlocked presets without a tech node, so they count
     * as non-mainline sectors for launch-restriction purposes.
     */
    private boolean isMainlineSector(Sector sector){
        return sector.preset != null && sector.preset.techNode != null;
    }

    /** Vanilla Serpulo's launch-source requirement: a base with a Foundation+ core. */
    public boolean allowNumberedLaunch(Sector source){
        if(source == null || !source.hasBase()) return false;
        if(source.info != null && source.info.bestCoreType != null && source.info.bestCoreType.size >= 4) return true;
        return source.isBeingPlayed() && Vars.state != null && Vars.state.rules != null
            && Vars.state.rules.defaultTeam.cores().contains(b -> b.block.size >= 4);
    }

    @Override
    public void getColor(Vec3 position, Color out){
        if(surface == null){
            //No painted / imported surface yet: a plain white planet.
            out.set(Color.white);
            return;
        }

        //Longitude 0 is the left edge of the editor canvas, so the painted map
        //appears on the planet exactly as it was drawn.
        float u = (float)(Math.atan2(position.x, position.z) / (Math.PI * 2.0));
        if(u < 0f) u += 1f;
        float v = (float)(Math.asin(Mathf.clamp(position.y, -1f, 1f)) / Math.PI + 0.5);

        float fx = u * surfaceW - 0.5f;
        float fy = (1f - v) * surfaceH - 0.5f;
        int x0 = (int)Math.floor(fx), y0 = (int)Math.floor(fy);
        float ax = fx - x0, ay = fy - y0;

        float r = Mathf.lerp(
            Mathf.lerp(sample(x0, y0, 0), sample(x0 + 1, y0, 0), ax),
            Mathf.lerp(sample(x0, y0 + 1, 0), sample(x0 + 1, y0 + 1, 0), ax), ay);
        float g = Mathf.lerp(
            Mathf.lerp(sample(x0, y0, 1), sample(x0 + 1, y0, 1), ax),
            Mathf.lerp(sample(x0, y0 + 1, 1), sample(x0 + 1, y0 + 1, 1), ax), ay);
        float b = Mathf.lerp(
            Mathf.lerp(sample(x0, y0, 2), sample(x0 + 1, y0, 2), ax),
            Mathf.lerp(sample(x0, y0 + 1, 2), sample(x0 + 1, y0 + 1, 2), ax), ay);

        out.set(Mathf.clamp(r), Mathf.clamp(g), Mathf.clamp(b), 1f);
    }

    @Override
    public boolean isEmissive(){
        return teamGlow && planet != null;
    }

    /**
     * Vanilla-style night lights. Player bases use their stored light coverage
     * (sum of light-emitting buildings/units), enemy bases use their position and
     * difficulty; colours come from this planet's configured teams.
     */
    @Override
    public void getEmissiveColor(Vec3 position, Color out){
        if(!teamGlow || planet == null || planet.sectors == null) return;

        float enemyDist = 999f, baseDist = 999f, coverage = 0f;
        for(Sector sector : planet.sectors){
            if(sector == null || sector.tile == null || sector.tile.v == null) continue;
            float dist = position.dst(sector.tile.v);
            if(sector.hasEnemyBase() && !sector.isCaptured()){
                if(sector.preset != null) dist -= sector.preset.difficulty / 10f * 0.03f - 0.03f;
                if(dist < enemyDist) enemyDist = dist;
            }else if(sector.hasBase()){
                if(dist < baseDist){
                    baseDist = dist;
                    coverage = sector.info == null ? 0f : sector.info.lightCoverage;
                }
            }
        }
        if(enemyDist >= 998f && baseDist >= 998f) return;

        float light = Math.min(coverage / 50000f, 1.3f);
        if(light < 1f) light = Interp.pow5Out.apply(light);

        float enemyNoise = Simplex.noise3d(seed, 3.0, 0.4, 9.0, position.x, position.y + 370.0, position.z) * 0.06f;
        if(enemyDist < 998f && enemyDist * 0.25f + enemyNoise < 0.045f){
            out.set(glowEnemyTeam.color).mul(0.8f + Simplex.noise3d(seed + 1, 1.0, 1.0, 9.0, position.x, position.y + 99.0, position.z) * 0.4f);
            out.lerp(glowTeam.color, 0.2f * Simplex.noise3d(seed + 1, 1.0, 1.0, 9.0, position.x, position.y + 999.0, position.z));
            return;
        }

        float baseNoise = Simplex.noise3d(seed, 3.0, 0.4, 9.0, position.x, position.y + 600.0, position.z) * 0.07f;
        if(baseDist < 998f && baseDist * 0.25f + baseNoise < 0.05f * light){
            out.set(glowTeam.color).mul(0.7f + Simplex.noise3d(seed + 1, 1.0, 1.0, 9.0, position.x, position.y + 99.0, position.z) * 0.4f);
            out.lerp(glowEnemyTeam.color, 0.3f * Simplex.noise3d(seed + 1, 1.0, 1.0, 9.0, position.x, position.y + 999.0, position.z));
        }
    }

    private void refreshMesh(){
        if(planet != null && teamGlow) planet.reloadMeshAsync();
    }

    @Override
    public void onSectorCaptured(Sector sector){
        refreshMesh();
    }

    @Override
    public void onSectorLost(Sector sector){
        refreshMesh();
    }

    @Override
    public void beforeSaveWrite(Sector sector){
        refreshMesh();
    }

    private float sample(int x, int y, int channel){
        x = (x % surfaceW + surfaceW) % surfaceW;
        y = Mathf.clamp(y, 0, surfaceH - 1);
        return (surface[(y * surfaceW + x) * 3 + channel] & 0xff) / 255f;
    }
}
