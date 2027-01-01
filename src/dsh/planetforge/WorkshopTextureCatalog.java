package dsh.planetforge;

import arc.Core;
import arc.graphics.g2d.TextureAtlas;
import arc.graphics.g2d.TextureRegion;
import arc.struct.ObjectSet;
import arc.struct.Seq;
import mindustry.content.Blocks;
import mindustry.entities.bullet.BulletType;
import mindustry.type.Item;
import mindustry.world.Block;
import mindustry.world.blocks.defense.turrets.ItemTurret;

import java.lang.reflect.Field;

import static mindustry.Vars.*;

/** Catalog of vanilla/mod game textures; bullet/ammo textures are sorted first. */
public final class WorkshopTextureCatalog{
    private WorkshopTextureCatalog(){
    }

    private static boolean usefulName(String name){
        return name != null && !name.isEmpty()
            && !"error".equals(name) && !"white".equals(name)
            && !"black".equals(name) && !"pixel".equals(name);
    }

    /** Textures referenced by any turret's ammo bullets. */
    public static Seq<TextureAtlas.AtlasRegion> ammoRegions(){
        ObjectSet<String> names = new ObjectSet<>();
        try{
            for(Block block : content.blocks()){
                if(!(block instanceof ItemTurret turret) || turret.ammoTypes == null) continue;
                for(BulletType bullet : turret.ammoTypes.values()){
                    if(bullet == null) continue;
                    for(Field field : WorkshopProps.allPublicFields(bullet.getClass())){
                        try{
                            if(TextureRegion.class.isAssignableFrom(field.getType())){
                                Object value = field.get(bullet);
                                if(value instanceof TextureRegion region
                                    && region instanceof TextureAtlas.AtlasRegion ar
                                    && usefulName(ar.name)){
                                    names.add(ar.name);
                                }
                            }else if(field.getType() == String.class){
                                String fieldName = field.getName();
                                if("sprite".equals(fieldName) || fieldName.endsWith("Sprite")){
                                    Object value = field.get(bullet);
                                    if(value instanceof String s && usefulName(s)){
                                        names.add(s);
                                    }
                                }
                            }
                        }catch(Throwable ignored){
                        }
                    }
                }
            }
        }catch(Throwable ignored){
        }
        Seq<TextureAtlas.AtlasRegion> out = new Seq<>();
        for(String name : names){
            TextureAtlas.AtlasRegion region = Core.atlas.find(name);
            if(region != null && region.found()) out.add(region);
        }
        out.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return out;
    }

    /** All other real atlas regions (excluding utility textures), sorted by name. */
    public static Seq<TextureAtlas.AtlasRegion> otherRegions(ObjectSet<String> exclude){
        Seq<TextureAtlas.AtlasRegion> out = new Seq<>();
        try{
            for(TextureAtlas.AtlasRegion region : Core.atlas.getRegions()){
                if(region == null || !region.found() || !usefulName(region.name)) continue;
                if(exclude != null && exclude.contains(region.name)) continue;
                out.add(region);
            }
        }catch(Throwable ignored){
        }
        out.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return out;
    }

    /** Ammo bullet textures first, then the rest of the game atlas. */
    public static Seq<TextureAtlas.AtlasRegion> ammoFirst(){
        Seq<TextureAtlas.AtlasRegion> ammo = ammoRegions();
        ObjectSet<String> names = new ObjectSet<>();
        for(TextureAtlas.AtlasRegion region : ammo) names.add(region.name);
        Seq<TextureAtlas.AtlasRegion> out = new Seq<>();
        out.addAll(ammo);
        out.addAll(otherRegions(names));
        return out;
    }
}
