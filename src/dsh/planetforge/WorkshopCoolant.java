package dsh.planetforge;

import arc.struct.ObjectMap;
import arc.struct.ObjectSet;
import arc.math.Mathf;
import mindustry.gen.Building;
import mindustry.type.Liquid;
import mindustry.world.blocks.production.BeamDrill;
import mindustry.world.blocks.production.Drill;
import mindustry.world.blocks.defense.turrets.LaserTurret;
import mindustry.world.blocks.defense.turrets.Turret;
import mindustry.world.consumers.ConsumeCoolant;

/**
 * A vanilla ConsumeCoolant with a per-turret editable list of coolant liquids
 * and optional per-liquid fire-rate overrides. Vanilla coolants are just
 * entries in the same list as user-added liquids.
 */
public class WorkshopCoolant extends ConsumeCoolant{
    public ObjectSet<String> included = new ObjectSet<>();
    public ObjectSet<String> excluded = new ObjectSet<>();
    public ObjectMap<String, Float> fireRates = new ObjectMap<>();
    /** Per-liquid consumption override in liquid units per tick (drill liquid editor). */
    public ObjectMap<String, Float> consumeAmounts = new ObjectMap<>();
    /** Per-liquid mining speed multiplier (drill liquid editor). */
    public ObjectMap<String, Float> drillBoostRates = new ObjectMap<>();
    public boolean baseFilterEnabled = true;

    public WorkshopCoolant(float amount, boolean allowLiquid, boolean allowGas){
        super(amount, allowLiquid, allowGas);
        rebuildFilter();
    }

    public void rebuildFilter(){
        filter = liquid -> {
            boolean base = baseFilterEnabled && liquid.coolant
                && ((allowLiquid && !liquid.gas) || (allowGas && liquid.gas))
                && liquid.temperature <= maxTemp && liquid.flammability < maxFlammability;
            return included.contains(liquid.name) || (base && !excluded.contains(liquid.name));
        };
    }

    public static float defaultRate(Turret turret, Liquid liquid, float amount, float multiplier){
        if(turret instanceof LaserTurret){
            return (liquid.heatCapacity / 0.4f) * 100f;
        }
        return (1f + amount * multiplier * liquid.heatCapacity) * 100f;
    }

    public float amountFor(Liquid liquid){
        if(liquid == null) return amount;
        return consumeAmounts.get(liquid.name, amount);
    }

    @Override
    public void update(Building build){
        Liquid liquid = getConsumed(build);
        if(liquid != null){
            float amt = amountFor(liquid) * build.edelta() * (multiplier == null ? 1f : multiplier.get(build));
            build.liquids.remove(liquid, amt);
        }
    }

    @Override
    public float efficiency(Building build){
        if(build.block instanceof Drill || build.block instanceof BeamDrill){
            Liquid consumed = getConsumed(build);
            if(consumed == null) return 0f;
            float dt = build.edelta();
            if(dt <= 1e-8f) return 0f;
            float need = amountFor(consumed) * dt * (multiplier == null ? 1f : multiplier.get(build));
            float avail = need <= 0f ? 1f : Math.min(1f, build.liquids.get(consumed) / need);
            if(!booster) return avail;
            float maxBoost = 1f;
            if(build.block instanceof Drill d) maxBoost = Math.max(1f, d.liquidBoostIntensity);
            else if(build.block instanceof BeamDrill b) maxBoost = Math.max(1f, b.optionalBoostIntensity);
            float target = drillBoostRates.get(consumed.name, maxBoost);
            float ratio = maxBoost > 1.0001f ? Mathf.clamp((target - 1f) / (maxBoost - 1f), 0f, 1f) : 1f;
            return Math.min(avail, ratio);
        }
        float base = super.efficiency(build);
        if(base <= 0f) return base;
        Liquid liquid = getConsumed(build);
        if(liquid == null || !(build.block instanceof Turret turret)) return base;
        Float desired = fireRates.get(liquid.name);
        if(desired == null) return base;

        float current = defaultRate(turret, liquid, amount, turret.coolantMultiplier);
        float target = Math.max(0f, desired);
        if(current <= 1f + 1e-5f){
            return base;
        }
        float currentBoost = current / 100f - 1f;
        float targetBoost = target / 100f - 1f;
        if(targetBoost <= 0f) return 0f;
        return base * (targetBoost / currentBoost);
    }
}
