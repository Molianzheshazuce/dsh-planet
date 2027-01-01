package dsh.planetforge;

import arc.util.Nullable;
import mindustry.entities.bullet.BulletType;
import mindustry.world.blocks.defense.turrets.ItemTurret;

/**
 * ItemTurret build support for a power-only ammo type.  Power ammo does not
 * consume items; if the turret also has normal item ammo, each firing cycle
 * shoots both an item round and a power round together.
 */
public class WorkshopPowerAmmoBuild extends ItemTurret.ItemTurretBuild{
    private final ItemTurret owner;
    private boolean firingPowerAmmo;
    private float powerAmmoCharge;

    public WorkshopPowerAmmoBuild(ItemTurret outer){
        outer.super();
        this.owner = outer;
    }

    private boolean powerReady(){
        return owner.consPower != null && owner.consPower.usage > 0f
            && power != null && power.status > 0f && efficiency > 0f;
    }

    @Override
    public boolean hasAmmo(){
        if(firingPowerAmmo){
            return WorkshopContent.powerAmmo(owner) != null && powerReady();
        }
        //A configured power-ammo type counts as available even while the
        //power graph is still empty.  Otherwise reloadCounter can reach full
        //without power, shouldConsume() becomes false, the power graph never
        //supplies this consumer, and the turret is stuck showing "no input"
        //without ever searching for a target.
        return super.hasAmmo() || (WorkshopContent.powerAmmo(owner) != null
            && owner.consPower != null && owner.consPower.usage > 0f);
    }

    @Override
    public @Nullable BulletType peekAmmo(){
        BulletType item = super.peekAmmo();
        if(item != null) return item;
        return WorkshopContent.powerAmmo(owner);
    }

    @Override
    public BulletType useAmmo(){
        if(firingPowerAmmo){
            BulletType pw = WorkshopContent.powerAmmo(owner);
            return pw != null ? pw : super.useAmmo();
        }
        if(super.hasAmmo()){
            return super.useAmmo();
        }
        BulletType pw = WorkshopContent.powerAmmo(owner);
        return pw != null ? pw : super.useAmmo();
    }

    @Override
    protected void bullet(BulletType type, float xOffset, float yOffset, float angleOffset,
        mindustry.entities.Mover mover){
        boolean old = firingPowerAmmo;
        firingPowerAmmo = type != null && type == WorkshopContent.powerAmmo(owner);
        try{
            super.bullet(type, xOffset, yOffset, angleOffset, mover);
        }finally{
            firingPowerAmmo = old;
        }
    }

    @Override
    protected void updateShooting(){
        if(reloadCounter >= owner.reload && !charging() && shootWarmup >= owner.minWarmup){
            BulletType itemType = super.hasAmmo() ? super.peekAmmo() : null;
            BulletType powerType = WorkshopContent.powerAmmo(owner);
            boolean firePower = false;
            if(powerType != null && powerReady()){
                //Vanilla power turrets reload at efficiency == power.status.
                //Here item ammo must stay at full rate, so accumulate the
                //power-ammo shot separately: 50% supply => one power round
                //every two normal firing cycles.
                powerAmmoCharge += power == null ? 0f : power.status;
                if(powerAmmoCharge >= 1f){
                    powerAmmoCharge -= 1f;
                    firePower = true;
                }
            }
            if(itemType != null){
                shoot(itemType);
            }
            if(firePower){
                boolean old = firingPowerAmmo;
                firingPowerAmmo = true;
                try{
                    shoot(powerType);
                }finally{
                    firingPowerAmmo = old;
                }
            }
            reloadCounter %= owner.reload;
        }
    }

    @Override
    public float getAmmoFraction(){
        if(WorkshopContent.powerAmmo(owner) != null && totalAmmo <= 0){
            return power == null ? 0f : power.status;
        }
        return super.getAmmoFraction();
    }
}
