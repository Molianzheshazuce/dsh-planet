package dsh.planetforge;

/** Editable factory item/liquid input-output stack. */
public class FactoryStack{
    /** "item" or "liquid". */
    public String kind = "item";
    public String name = "";
    public float amount = 1f;

    public FactoryStack copy(){
        FactoryStack s = new FactoryStack();
        s.kind = kind;
        s.name = name;
        s.amount = amount;
        return s;
    }
}
