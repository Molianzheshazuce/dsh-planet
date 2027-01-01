package dsh.planetforge;

/** One generator fuel type and its per-type power/consumption settings. */
public class GeneratorFuel{
    /** "item" or "liquid". */
    public String kind = "item";
    public String fuel = "";
    /** Item: batch consumed per cycle; liquid: amount per tick. */
    public float amount = 1f;
    /** Item: duration in ticks for one batch. */
    public float duration = 120f;
    /** Power per tick while this fuel is burning. */
    public float power = 60f;

    public GeneratorFuel copy(){
        GeneratorFuel f = new GeneratorFuel();
        f.kind = kind;
        f.fuel = fuel;
        f.amount = amount;
        f.duration = duration;
        f.power = power;
        return f;
    }
}
