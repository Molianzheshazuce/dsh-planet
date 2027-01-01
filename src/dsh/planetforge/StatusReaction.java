package dsh.planetforge;

/** Editable per-affinity reaction (damage / effect / result status timing). */
public class StatusReaction{
    public String target = "";
    public float damage = 0f;
    public boolean pierce = true;
    public String effect = "";
    /** Empty = keep current result entry unchanged. */
    public String resultStatus = "";
    /** none / add / set. */
    public String timing = "add";
    /** For timing=set. */
    public float duration = 0f;
    /** For timing=add, 0 = no cap. */
    public float cap = 0f;

    public StatusReaction copy(){
        StatusReaction r = new StatusReaction();
        r.target = target;
        r.damage = damage;
        r.pierce = pierce;
        r.effect = effect;
        r.resultStatus = resultStatus;
        r.timing = timing;
        r.duration = duration;
        r.cap = cap;
        return r;
    }
}
