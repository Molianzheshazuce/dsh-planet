package dsh.planetforge;

import arc.struct.ObjectMap;

/** Per-texture-region overrides for non-turret/non-conveyor custom blocks. */
public class BlockTextureData{
    public ObjectMap<String, String> textures = new ObjectMap<>();

    public String get(String field){
        String value = textures == null ? null : textures.get(field);
        return value == null ? "" : value;
    }

    public void set(String field, String file){
        if(textures == null) textures = new ObjectMap<>();
        if(file == null || file.isEmpty()){
            textures.remove(field);
        }else{
            textures.put(field, file);
        }
    }

    public BlockTextureData copy(){
        BlockTextureData out = new BlockTextureData();
        if(textures != null){
            for(ObjectMap.Entry<String, String> e : textures.entries()){
                out.textures.put(e.key, e.value);
            }
        }
        return out;
    }
}
