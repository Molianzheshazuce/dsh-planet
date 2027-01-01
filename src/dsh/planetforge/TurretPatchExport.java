package dsh.planetforge;

import arc.files.Fi;
import arc.graphics.Color;
import arc.struct.ObjectMap;
import arc.struct.OrderedMap;
import arc.struct.Seq;
import arc.util.Nullable;
import arc.util.Strings;
import arc.util.serialization.JsonValue;
import arc.util.serialization.JsonWriter;
import mindustry.Vars;
import mindustry.ctype.Content;
import mindustry.ctype.MappableContent;
import mindustry.entities.bullet.BulletType;
import mindustry.entities.bullet.BasicBulletType;
import mindustry.type.Item;
import mindustry.world.Block;
import mindustry.world.blocks.defense.turrets.ItemTurret;
import mindustry.world.blocks.defense.turrets.Turret;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Exports a custom turret as a vanilla Data Patch ZIP for the map editor.
 * The patch targets the turret's original vanilla template block, so the map
 * can keep working without the workshop mod.
 */
public class TurretPatchExport{
    public static String lastError = "";

    private static final Object SKIP = new Object();

    public static boolean canExport(Content target){
        if(!(target instanceof Turret)){
            lastError = "请选择一个自定义炮塔。";
            return false;
        }
        Content template = WorkshopContent.templateOf(target);
        if(!(template instanceof Block) || WorkshopContent.isCustom(template)){
            lastError = "该炮塔没有原版模板，无法生成无 MOD 地图补丁。";
            return false;
        }
        return true;
    }

    public static String suggestedFileName(Content target){
        return WorkshopContent.nameOf(target) + "-map-patch.zip";
    }

    public static @Nullable String patchJson(Content target){
        lastError = "";
        if(!canExport(target)) return null;
        Turret turret = (Turret)target;
        Block templateBlock = (Block)WorkshopContent.templateOf(target);

        OrderedMap<String, Object> fields = new OrderedMap<>();
        ObjectMap<String, String> ov = WorkshopContent.overridesOf(target);

        if(ov != null){
            for(var entry : ov.entries()){
                String key = entry.key;
                if(skipKey(key)) continue;
                putNested(fields, key.split("\\."), convertOverrideValue(key, entry.value));
            }
        }

        //Ammo map differences: removed template ammo and newly added ammo.
        if(turret instanceof ItemTurret customTurret && templateBlock instanceof ItemTurret templateTurret){
            for(Item key : templateTurret.ammoTypes.keys()){
                if(!customTurret.ammoTypes.containsKey(key)){
                    putNested(fields, new String[]{"ammoTypes", key.name}, "-");
                }
            }
            for(var entry : customTurret.ammoTypes.entries()){
                if(templateTurret.ammoTypes.containsKey(entry.key)) continue;
                Object patchBullet = bulletToPatch(entry.value);
                if(patchBullet != null){
                    putNested(fields, new String[]{"ammoTypes", entry.key.name}, patchBullet);
                }
            }
        }

        if(fields.size == 0){
            lastError = "该炮塔没有可转换为原版 Data Patch 的字段。";
            return null;
        }

        OrderedMap<String, Object> root = new OrderedMap<>();
        root.put("name", WorkshopContent.locName(target) + " 补丁");
        OrderedMap<String, Object> blocks = new OrderedMap<>();
        blocks.put(templateBlock.name, fields);
        root.put("block", blocks);

        JsonValue json = toJson(root);
        return json == null ? null : json.prettyPrint(JsonWriter.OutputType.json, 2);
    }

    public static boolean export(Content target, Fi destination){
        lastError = "";
        String json = patchJson(target);
        if(json == null) return false;
        if(destination == null){
            lastError = "没有选择导出文件。";
            return false;
        }
        try(ZipOutputStream out = new ZipOutputStream(destination.write(false))){
            String entryName = "patches/patch-" + UUID.randomUUID() + ".json";
            out.putNextEntry(new ZipEntry(entryName));
            out.write(json.getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
            out.finish();
            return true;
        }catch(Throwable t){
            lastError = Strings.getFinalMessage(t);
            return false;
        }
    }

    private static boolean skipKey(String key){
        if(key == null || key.isEmpty() || key.startsWith("@")) return true;
        if(key.equals("ammoTypes.add") || key.equals("coolant.include") || key.equals("coolant.exclude")) return true;
        if(key.startsWith("coolant.rates.") || key.startsWith("powerAmmo.")) return true;
        return key.endsWith(".@type") || key.contains(".@type.");
    }

    private static Object convertOverrideValue(String key, String raw){
        String value = raw == null ? "" : raw;
        if("requirements".equals(key)){
            Seq<String> out = new Seq<>();
            for(String token : value.split(",")){
                String t = token.trim();
                if(t.isEmpty()) continue;
                int colon = t.indexOf(':');
                out.add(colon > 0 ? t.substring(0, colon).trim() + "/" + t.substring(colon + 1).trim() : t);
            }
            return out;
        }
        if(key.startsWith("ammoTypes.") && "remove".equals(value)) return "-";
        if("true".equalsIgnoreCase(value)) return true;
        if("false".equalsIgnoreCase(value)) return false;
        try{
            if(value.matches("[-+]?\\d+")) return Long.parseLong(value);
            if(value.matches("[-+]?(\\d*\\.\\d+|\\d+\\.?)([eE][-+]?\\d+)?")) return Double.parseDouble(value);
        }catch(Throwable ignored){
        }
        return value;
    }

    private static @Nullable Object bulletToPatch(@Nullable BulletType bullet){
        if(bullet == null) return null;
        OrderedMap<String, Object> out = new OrderedMap<>();
        Class<?> bulletClass = bullet.getClass();
        while(bulletClass != null && (bulletClass.isAnonymousClass() || bulletClass.getSimpleName().isEmpty())){
            bulletClass = bulletClass.getSuperclass();
        }
        if(bulletClass == null || bulletClass == BulletType.class) bulletClass = BasicBulletType.class;
        out.put("type", bulletClass.getSimpleName());
        String[] names = {
            "damage", "splashDamage", "splashDamageRadius", "splashDamagePierce", "scaledSplashDamage",
            "speed", "lifetime", "hitSize", "drag", "accel", "width", "height",
            "pierce", "pierceCap", "pierceBuilding", "collidesAir", "collidesGround", "collidesTiles",
            "knockback", "ammoMultiplier", "reloadMultiplier", "rangeChange",
            "status", "statusDuration", "statusChance",
            "lightning", "lightningDamage", "lightningLength", "lightningAngle", "lightningCone",
            "healAmount", "healPercent", "incendChance", "incendAmount", "incendSpread", "incendDuration",
            "fragBullets", "fragSpread", "fragRandomSpread", "fragAngle", "fragDelay",
            "fragVelocityMin", "fragVelocityMax", "fragLifeMin", "fragLifeMax", "fragWrap",
            "frontColor", "backColor", "fragBullet"
        };
        for(String name : names){
            Field f = WorkshopProps.findField(bullet.getClass(), name);
            if(f == null) continue;
            Object v = WorkshopProps.get(f, bullet);
            if(v == null) continue;
            Object converted = convertFieldValue(v, 0);
            if(converted == SKIP) continue;
            out.put(name, converted);
        }
        return out;
    }

    private static Object convertFieldValue(Object value, int depth){
        if(value == null) return SKIP;
        if(value instanceof Boolean || value instanceof Number || value instanceof String) return value;
        if(value instanceof Character c) return String.valueOf(c);
        if(value instanceof Enum<?> e) return e.name();
        if(value instanceof Color c) return String.format("%08x", c.rgba8888());
        if(value instanceof MappableContent c) return c.name;
        if(value instanceof BulletType b) return depth < 3 ? bulletToPatch(b) : SKIP;
        if(value instanceof Boolean[] arr){
            Seq<Object> out = new Seq<>();
            for(Object o : arr) out.add(o);
            return out;
        }
        if(value instanceof float[] arr){
            Seq<Object> out = new Seq<>();
            for(float d : arr) out.add((double)d);
            return out;
        }
        if(value instanceof Seq<?> seq){
            Seq<Object> out = new Seq<>();
            for(Object o : seq){
                Object c = convertFieldValue(o, depth + 1);
                if(c != SKIP) out.add(c);
            }
            return out;
        }
        return SKIP;
    }

    @SuppressWarnings("unchecked")
    private static void putNested(OrderedMap<String, Object> root, String[] parts, Object value){
        OrderedMap<String, Object> cur = root;
        for(int i = 0; i < parts.length - 1; i++){
            Object existing = cur.get(parts[i]);
            if(!(existing instanceof OrderedMap)){
                existing = new OrderedMap<String, Object>();
                cur.put(parts[i], existing);
            }
            cur = (OrderedMap<String, Object>)existing;
        }
        cur.put(parts[parts.length - 1], value);
    }

    private static JsonValue toJson(Object value){
        if(value == null) return new JsonValue((String)null);
        if(value instanceof Boolean b) return new JsonValue(b);
        if(value instanceof Integer i) return new JsonValue((long)i);
        if(value instanceof Long l) return new JsonValue(l);
        if(value instanceof Float f) return new JsonValue((double)f);
        if(value instanceof Double d) return new JsonValue(d);
        if(value instanceof String s) return new JsonValue(s);
        if(value instanceof OrderedMap<?, ?> map){
            JsonValue obj = new JsonValue(JsonValue.ValueType.object);
            for(var entry : map.entries()){
                obj.addChild(String.valueOf(entry.key), toJson(entry.value));
            }
            return obj;
        }
        if(value instanceof Seq<?> seq){
            JsonValue arr = new JsonValue(JsonValue.ValueType.array);
            for(Object item : seq){
                arr.addChild(toJson(item));
            }
            return arr;
        }
        return new JsonValue(String.valueOf(value));
    }
}
