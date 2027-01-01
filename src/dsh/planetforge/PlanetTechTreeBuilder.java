package dsh.planetforge;

import arc.struct.*;
import mindustry.content.*;
import mindustry.content.TechTree.TechNode;
import mindustry.ctype.*;
import mindustry.type.*;

import static mindustry.Vars.*;

/**
 * Builds a per-planet tech tree from the planet's selected content. The hierarchy and
 * sibling order are copied from the original vanilla/mod tech nodes, so the research
 * dialog uses the familiar layout instead of a flat list.
 */
public class PlanetTechTreeBuilder{
    private static final ObjectMap<Planet, TechNode> customRoots = new ObjectMap<>();

    public static void remove(Planet planet){
        if(planet != null && CustomTechTrees.hasCustom(planet)) return;
        TechNode old = customRoots.remove(planet);
        if(old != null){
            TechTree.roots.remove(old);
            TechTree.all.remove(old);
        }
        if(planet != null && planet.techTree != null){
            planet.techTree = null;
        }
    }

    public static void rebuild(Planet planet, PlanetForgeMod.TechConfig tech){
        if(planet == null || headless) return;
        if(CustomTechTrees.hasCustom(planet)){
            CustomTechTrees.apply(planet);
            return;
        }

        remove(planet);

        //Original nodes, excluding roots that belong to custom planets.
        ObjectMap<String, TechNode> original = new ObjectMap<>();
        for(TechNode root : CustomTechTrees.legacyRoots()){
            if(root.content instanceof Planet) continue;
            root.each(node -> {
                if(node.content != null && !(node.content instanceof Planet)){
                    original.put(node.content.name, node);
                }
            });
        }

        ObjectSet<String> included = new ObjectSet<>();
        if(tech != null && tech.all){
            for(String name : original.keys()) included.add(name);
        }else if(tech != null && tech.selected != null){
            for(String name : tech.selected){
                TechNode node = original.get(name);
                while(node != null && node.content != null){
                    included.add(node.content.name);
                    node = node.parent;
                }
            }
        }

        ObjectMap<UnlockableContent, TechNode> previousNode = new ObjectMap<>();
        for(String name : included){
            TechNode node = original.get(name);
            if(node != null && node.content != null){
                previousNode.put(node.content, node.content.techNode);
            }
        }
        //Planets have no uiIcon; use a real content icon for the root node so the
        //research dialog can build its root button.
        previousNode.put(Blocks.coreShard, Blocks.coreShard.techNode);

        ObjectMap<String, TechNode> clones = new ObjectMap<>();
        Seq<TechNode> created = new Seq<>();

        TechNode root = new TechNode(null, Blocks.coreShard, new ItemStack[0]);
        root.name = planet.localizedName;
        root.planet = planet;
        root.requiresUnlock = false;
        created.add(root);

        for(TechNode originalRoot : CustomTechTrees.legacyRoots()){
            if(originalRoot.content instanceof Planet) continue;
            cloneNode(originalRoot, root, included, original, clones, created, planet);
        }

        //Restore global content pointers; only the clone tree should reference clones.
        for(TechNode clone : created){
            if(clone.content == null) continue;
            clone.content.techNodes.remove(clone);
            TechNode old = previousNode.get(clone.content);
            clone.content.techNode = old;
            TechTree.all.remove(clone);
        }

        //The root temporarily points the planet at its clone; restore that as well.
        //(Planet.techTree is assigned intentionally afterwards.)
        TechTree.roots.add(root);
        customRoots.put(planet, root);
        planet.techTree = root;
    }

    private static void cloneNode(TechNode original, TechNode parent, ObjectSet<String> included,
                                  ObjectMap<String, TechNode> originals, ObjectMap<String, TechNode> clones,
                                  Seq<TechNode> created, Planet planet){
        if(original.content == null || !included.contains(original.content.name)) return;

        TechNode clone = clones.get(original.content.name);
        if(clone == null){
            //Preserve the original node's technology requirements.
            clone = new TechNode(parent, original.content, original.content.researchRequirements());
            clone.planet = planet;
            clone.requiresUnlock = false;
            clones.put(original.content.name, clone);
            created.add(clone);
        }

        for(TechNode child : original.children){
            cloneNode(child, clone, included, originals, clones, created, planet);
        }
    }
}
