package dsh.planetforge;

import mindustry.world.blocks.power.PowerNode;
import mindustry.world.consumers.ConsumePower;

/** Power node / battery hybrid with configurable storage and auto-range vs manual line links. */
public class WorkshopPowerJoint extends PowerNode{
    public boolean storePower = false;
    public float storageCapacity = 4000f;

    public WorkshopPowerJoint(String name){
        super(name);
        autolink = true;
        drawRange = true;
    }
}
