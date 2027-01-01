package dsh.planetforge;

import arc.struct.Seq;

/** Item/liquid input-output configuration for a GenericCrafter. */
public class FactoryIoData{
    public Seq<FactoryStack> inputItems = new Seq<>();
    public Seq<FactoryStack> inputLiquids = new Seq<>();
    public Seq<FactoryStack> outputItems = new Seq<>();
    public Seq<FactoryStack> outputLiquids = new Seq<>();

    public FactoryIoData copy(){
        FactoryIoData d = new FactoryIoData();
        copyList(inputItems, d.inputItems);
        copyList(inputLiquids, d.inputLiquids);
        copyList(outputItems, d.outputItems);
        copyList(outputLiquids, d.outputLiquids);
        return d;
    }

    private static void copyList(Seq<FactoryStack> from, Seq<FactoryStack> to){
        if(from == null) return;
        for(FactoryStack s : from){
            if(s != null) to.add(s.copy());
        }
    }
}
