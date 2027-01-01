package dsh.planetforge;

/** Terrain placement / efficiency rule for a custom building. */
public class TerrainRule{
    /** Floor content name (internal, e.g. "hotrock"). */
    public String floor = "";
    /** Power / production efficiency multiplier on this floor. */
    public float efficiency = 1f;
    /** If true, the building may only be placed on matching floors. */
    public boolean required = false;

    public TerrainRule copy(){
        TerrainRule r = new TerrainRule();
        r.floor = floor;
        r.efficiency = efficiency;
        r.required = required;
        return r;
    }
}
