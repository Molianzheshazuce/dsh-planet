package dsh.planetforge;

import arc.math.Mathf;
import arc.struct.Seq;
import arc.util.Time;
import mindustry.ctype.Content;
import mindustry.game.Team;
import mindustry.type.Item;
import mindustry.type.Liquid;
import mindustry.world.Tile;
import mindustry.world.blocks.power.ConsumeGenerator;
import mindustry.world.meta.Attribute;

import java.util.Arrays;

import static mindustry.Vars.*;

/** Custom generator with multiple fuel entries, solar mode, full-item mode and startup controls. */
public class WorkshopGenerator extends ConsumeGenerator{
    /** true: day/night solar output, no item/liquid fuel. */
    public boolean solarMode = false;
    /** true: production efficiency scales with item inventory fullness. */
    public boolean itemFullEfficiency = false;
    /** true: all different available fuel types burn together. */
    public boolean multiFuelTogether = false;
    /** true: every item in the container burns independently and in parallel. */
    public boolean itemFullPower = false;
    /** seconds to reach full output after enabling. */
    public float startTime = 0f;
    /** power per tick required to start / run (implemented as a power consumer). */
    public float startPower = 0f;
    /** minimum solar output at night. */
    public float solarMinPower = 0f;

    /** Legacy single-fuel fields, kept for compatibility with older saves. */
    public String fuelItem = "";
    public int fuelItemAmount = 1;
    public String fuelLiquid = "";
    public float fuelLiquidAmount = 0.1f;

    /** Runtime copy of Def.generatorFuels, populated by applyGeneratorConfig(). */
    public Seq<GeneratorFuel> fuels = new Seq<>();
    /** Runtime copy of Def.terrainRules. */
    public Seq<TerrainRule> terrainRules = new Seq<>();

    public WorkshopGenerator(String name){
        super(name);
    }

    @Override
    public boolean canPlaceOn(Tile tile, Team team, int rotation){
        if(terrainRules != null && terrainRules.size > 0){
            boolean anyRequired = false;
            boolean matched = false;
            Seq<Tile> tiles = tile.getLinkedTilesAs(this, tempTiles);
            for(TerrainRule rule : terrainRules){
                if(rule == null || !rule.required) continue;
                anyRequired = true;
                for(Tile t : tiles){
                    if(t.floor() != null && rule.floor != null && rule.floor.equals(t.floor().name)){
                        matched = true;
                        break;
                    }
                }
            }
            if(anyRequired) return matched;
        }
        return super.canPlaceOn(tile, team, rotation);
    }

    static float terrainEfficiency(WorkshopGenerator g, Tile center){
        if(g.terrainRules == null || g.terrainRules.size == 0) return 1f;
        float eff = 1f;
        boolean matched = false;
        Seq<Tile> tiles = center.getLinkedTilesAs(g, tempTiles);
        for(TerrainRule rule : g.terrainRules){
            if(rule == null || rule.floor == null || rule.floor.isEmpty()) continue;
            for(Tile t : tiles){
                if(t.floor() != null && rule.floor.equals(t.floor().name)){
                    matched = true;
                    eff = Math.max(eff, rule.efficiency);
                }
            }
        }
        return matched ? eff : 1f;
    }

    public class WorkshopGeneratorBuild extends ConsumeGeneratorBuild{
        public float startupProgress = 1f;
        public float customPower = 0f;
        public float[] fuelTimers = new float[0];
        public float[] fuelAccum = new float[0];
        public int activeFuel = -1;

        @Override
        public void updateTile(){
            WorkshopGenerator g = (WorkshopGenerator)block;
            if(g.solarMode){
                float day = state.rules.solarMultiplier * Mathf.maxZero(Attribute.light.env()
                    + (state.rules.lighting ? 1f - state.rules.ambientLight.a : 1f));
                float eff = enabled ? Mathf.clamp(day, 0f, 1f) : 0f;
                eff = applyStartup(g, eff);
                eff *= terrainEfficiency(g, tile);
                productionEfficiency = eff;
                customPower = enabled ? Mathf.lerp(g.solarMinPower, g.powerProduction, eff) : 0f;
                warmup = Mathf.lerpDelta(warmup, eff > 0f ? 1f : 0f, g.warmupSpeed);
                totalTime += warmup * Time.delta;
                return;
            }

            if(g.fuels == null || g.fuels.size == 0){
                productionEfficiency = 0f;
                customPower = 0f;
                warmup = Mathf.lerpDelta(warmup, 0f, g.warmupSpeed);
                return;
            }
            if(fuelTimers == null || fuelTimers.length < g.fuels.size){
                fuelTimers = Arrays.copyOf(fuelTimers == null ? new float[0] : fuelTimers, g.fuels.size);
            }
            if(fuelAccum == null || fuelAccum.length < g.fuels.size){
                fuelAccum = Arrays.copyOf(fuelAccum == null ? new float[0] : fuelAccum, g.fuels.size);
            }

            float total = 0f;
            boolean active = false;
            if(g.itemFullPower){
                for(int i = 0; i < g.fuels.size; i++){
                    GeneratorFuel f = g.fuels.get(i);
                    if("liquid".equals(f.kind)){
                        if(burnLiquid(f)){ total += f.power; active = true; }
                    }else{
                        Item item = fuelItem(f);
                        int count = item == null ? 0 : items.get(item);
                        if(count <= 0) continue;
                        active = true;
                        total += f.power * count;
                        fuelAccum[i] += count * delta() / Math.max(1f, f.duration);
                        int use = (int)fuelAccum[i];
                        if(use > 0){
                            use = Math.min(use, count);
                            items.remove(item, use);
                            fuelAccum[i] -= use;
                        }
                    }
                }
            }else if(g.multiFuelTogether){
                for(int i = 0; i < g.fuels.size; i++){
                    GeneratorFuel f = g.fuels.get(i);
                    if(burnEntry(g, f, i)){ total += f.power; active = true; }
                }
            }else{
                if(activeFuel < 0 || activeFuel >= g.fuels.size
                    || !isAvailable(g, g.fuels.get(activeFuel))){
                    activeFuel = chooseAvailable(g);
                }
                if(activeFuel >= 0){
                    GeneratorFuel f = g.fuels.get(activeFuel);
                    if(burnEntry(g, f, activeFuel)){ total += f.power; active = true; }
                }
            }

            if(g.startPower > 0f) total *= Mathf.clamp(efficiency, 0f, 1f);
            if(g.itemFullEfficiency && hasItems && itemCapacity > 0){
                total *= Mathf.clamp((float)items.total() / itemCapacity, 0f, 1f);
            }
            total *= terrainEfficiency(g, tile);
            total = applyStartupTotal(g, total);
            customPower = total;
            productionEfficiency = Mathf.clamp(total / Math.max(1f, g.powerProduction), 0f, 1f);
            warmup = Mathf.lerpDelta(warmup, active ? 1f : 0f, g.warmupSpeed);
            totalTime += warmup * Time.delta;
            if(total > 0f && Mathf.chanceDelta(g.effectChance)){
                g.generateEffect.at(x + Mathf.range(g.generateEffectRange), y + Mathf.range(g.generateEffectRange));
            }
        }

        private float applyStartup(WorkshopGenerator g, float eff){
            if(g.startTime > 0f){
                startupProgress = Mathf.approachDelta(startupProgress, eff > 0f ? 1f : 0f,
                    1f / Math.max(0.01f, g.startTime * 60f));
                return eff * startupProgress;
            }
            startupProgress = 1f;
            return eff;
        }

        private float applyStartupTotal(WorkshopGenerator g, float total){
            if(g.startTime > 0f){
                startupProgress = Mathf.approachDelta(startupProgress, total > 0f ? 1f : 0f,
                    1f / Math.max(0.01f, g.startTime * 60f));
                return total * startupProgress;
            }
            startupProgress = 1f;
            return total;
        }

        private Item fuelItem(GeneratorFuel f){
            Content c = content.byName(f.fuel);
            return c instanceof Item i && !i.removed ? i : null;
        }

        private boolean isAvailable(WorkshopGenerator g, GeneratorFuel f){
            if("liquid".equals(f.kind)){
                Content c = content.byName(f.fuel);
                return c instanceof Liquid l && !l.removed
                    && liquids.get(l) >= Math.max(0.001f, f.amount) * delta();
            }
            Item item = fuelItem(f);
            int need = g.itemFullPower ? 1 : Math.max(1, Math.round(f.amount));
            return item != null && items.get(item) >= need;
        }

        private int chooseAvailable(WorkshopGenerator g){
            int count = 0;
            for(GeneratorFuel f : g.fuels){
                if(isAvailable(g, f)) count++;
            }
            if(count == 0) return -1;
            int pick = Mathf.random(0, count - 1);
            for(int i = 0; i < g.fuels.size; i++){
                if(isAvailable(g, g.fuels.get(i))){
                    if(pick-- == 0) return i;
                }
            }
            return -1;
        }

        private boolean burnEntry(WorkshopGenerator g, GeneratorFuel f, int index){
            if("liquid".equals(f.kind)){
                return burnLiquid(f);
            }
            Item item = fuelItem(f);
            if(item == null) return false;
            int need = Math.max(1, Math.round(f.amount));
            if(fuelTimers[index] <= 0f){
                if(items.get(item) < need) return false;
                items.remove(item, need);
                fuelTimers[index] = Math.max(1f, f.duration);
            }
            fuelTimers[index] -= delta();
            if(fuelTimers[index] < 0f) fuelTimers[index] = 0f;
            return true;
        }

        private boolean burnLiquid(GeneratorFuel f){
            Content c = content.byName(f.fuel);
            if(!(c instanceof Liquid l) || l.removed) return false;
            float use = Math.max(0.001f, f.amount) * delta();
            if(liquids.get(l) < use) return false;
            liquids.remove(l, use);
            return true;
        }

        @Override
        public float getPowerProduction(){
            WorkshopGenerator g = (WorkshopGenerator)block;
            if(g.solarMode) return enabled ? customPower : 0f;
            if(g.fuels != null && g.fuels.size > 0) return enabled ? customPower : 0f;
            return super.getPowerProduction();
        }
    }
}
