package dsh.planetforge;

import arc.graphics.g2d.Draw;
import arc.util.Eachable;
import mindustry.entities.units.BuildPlan;
import mindustry.world.blocks.distribution.StackConveyor;

/**
 * Custom stacked conveyor block imported from a StackConveyor template.
 * Uses the imported building icon for placement/repair display when present.
 */
public class WorkshopStackConveyorBlock extends StackConveyor{
    public WorkshopStackConveyorBlock(String name){
        super(name);
    }

    @Override
    public void drawPlanRegion(BuildPlan plan, Eachable<BuildPlan> list){
        if(WorkshopContent.hasCustomIcon(this)){
            Draw.rect(fullIcon, plan.drawx(), plan.drawy(),
                rotate ? plan.rotation * 90f + visualRotationOffset : 0f);
            return;
        }
        super.drawPlanRegion(plan, list);
    }
}
