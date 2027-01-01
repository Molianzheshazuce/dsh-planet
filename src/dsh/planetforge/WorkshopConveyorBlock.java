package dsh.planetforge;

import arc.graphics.g2d.Draw;
import arc.util.Eachable;
import mindustry.entities.units.BuildPlan;
import mindustry.world.blocks.distribution.Conveyor;
import mindustry.world.blocks.distribution.StackConveyor;

/**
 * Custom conveyor block: when the user has imported a building icon, use the
 * same icon for the placement ghost / destroyed repair ghost so the preview,
 * small icon and repair display agree in size and orientation.
 */
public class WorkshopConveyorBlock extends Conveyor{
    public WorkshopConveyorBlock(String name){
        super(name);
    }

    @Override
    public boolean rotatedOutput(int x, int y){
        //When running in stacked mode, behave like StackConveyor.rotatedOutput()
        //so StackConveyor geometry checks treat unloading neighbours the same.
        if(mindustry.Vars.world != null
            && mindustry.Vars.world.build(x, y) instanceof StackConveyor.StackConveyorBuild s){
            return s.state != 2;
        }
        return super.rotatedOutput(x, y);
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
