package dsh.planetforge;

import arc.*;
import arc.files.Fi;
import arc.graphics.g2d.TextureRegion;
import arc.scene.style.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.gen.Icon;
import mindustry.type.Category;

import java.lang.reflect.*;
import java.util.Arrays;

import static mindustry.Vars.*;

/**
 * Persistent custom build-bar categories for the workshop.
 *
 * The game represents build-bar categories with the Category enum.  This class
 * appends user-defined constants to that enum at runtime through Unsafe,
 * registers matching Icon entries, and keeps the few category-indexed arrays
 * in the HUD/AI in sync.  Everything is guarded: if the runtime cannot extend
 * the enum (for example a restricted runtime), the workshop still keeps its
 * category definitions functional even though they will not get a game tab.
 */
public final class BuildCategories{
    public static class Def{
        public String id = "";
        public String name = "";
        public String icon = "effect";

        public Def copy(){
            Def d = new Def();
            d.id = id;
            d.name = name;
            d.icon = icon;
            return d;
        }
    }

    private static final Seq<Def> defs = new Seq<>();
    private static final ObjectMap<String, Category> byId = new ObjectMap<>();
    private static final ObjectMap<Category, String> idByCategory = new ObjectMap<>();

    private static boolean unsafeTried, unsafeOk;
    private static Object unsafe;
    private static Method allocateInstance, putObject, putInt, staticBase, staticOffset, objectOffset;
    private static long enumNameOffset, enumOrdinalOffset;

    private BuildCategories(){
    }

    /* ------------------------------------------------------------------ */
    /* Persistence / API                                                  */
    /* ------------------------------------------------------------------ */

    public static void load(Def[] saved){
        defs.clear();
        byId.clear();
        idByCategory.clear();
        ensureUnsafe();
        if(saved != null){
            for(Def d : saved){
                if(d == null || d.id == null || d.id.isEmpty()) continue;
                Def copy = d.copy();
                if(copy.name == null || copy.name.isEmpty()) copy.name = copy.id;
                if(copy.icon == null || copy.icon.isEmpty()) copy.icon = "effect";
                defs.add(copy);
            }
        }
        for(Def d : defs) register(d);
        extendGameUiArrays();
    }

    public static Def[] toArray(){
        return defs.toArray(Def.class);
    }

    public static Def get(String id){
        if(id == null) return null;
        for(Def d : defs){
            if(id.equals(d.id)) return d;
        }
        return null;
    }

    public static boolean isCustom(String id){
        return get(id) != null;
    }

    public static Category category(String id){
        return id == null ? null : byId.get(id);
    }

    public static @Nullable String idFor(Category cat){
        return cat == null ? null : idByCategory.get(cat);
    }

    public static Seq<Def> all(){
        return defs;
    }

    public static @Nullable Drawable iconFor(String id){
        Def d = get(id);
        if(d == null) return null;
        TextureRegionDrawable icon = Icon.icons.get(d.icon);
        return icon != null ? icon : Icon.effect;
    }

    public static String add(String name, String iconKey){
        String id;
        int n = defs.size + 1;
        do{
            id = "cat-" + n++;
        }while(get(id) != null);
        Def d = new Def();
        d.id = id;
        d.name = name == null || name.trim().isEmpty() ? "新分类" : name.trim();
        d.icon = iconKey == null || iconKey.isEmpty() ? "effect" : iconKey;
        defs.add(d);
        register(d);
        return id;
    }

    public static void update(String id, String name, String iconKey){
        Def d = get(id);
        if(d == null) return;
        if(name != null && !name.trim().isEmpty()) d.name = name.trim();
        if(iconKey != null && !iconKey.isEmpty()) d.icon = iconKey;
        String enumName = enumName(d.id);
        TextureRegionDrawable icon = Icon.icons.get(d.icon);
        Icon.icons.put(enumName, icon != null ? icon : Icon.effect);
    }

    public static void remove(String id){
        Def d = get(id);
        if(d == null) return;
        defs.remove(d, true);
        Category c = byId.remove(id);
        if(c != null){
            idByCategory.remove(c);
            try{
                removeEnumCategory(c);
            }catch(Throwable t){
                Log.warn("[dsh-planet] custom build categories: could not remove enum entry (@)", t.getMessage());
            }
        }
    }

    /** Called after all defs have been loaded and the HUD is ready. */
    public static void refreshGameUi(boolean rebuild){
        extendGameUiArrays();
        if(rebuild) scheduleGameBarRebuild();
    }

    public static boolean runtimeAvailable(){
        ensureUnsafe();
        return unsafeOk;
    }

    /* ------------------------------------------------------------------ */
    /* Runtime Category enum extension                                    */
    /* ------------------------------------------------------------------ */

    private static void ensureUnsafe(){
        if(unsafeTried) return;
        unsafeTried = true;
        try{
            //Art's hidden-API rules make sun.misc.Unsafe + Enum internals an
            //unreliable combination on Android. The custom build-category
            //feature is intentionally research-locked for now; skip the
            //runtime enum extension instead of risking an Android startup
            //failure. Workshop category data still loads safely without it.
            if(Core.app != null && Core.app.isAndroid()){
                unsafeOk = false;
                return;
            }
            Class<?> uc = Class.forName("sun.misc.Unsafe");
            Field f = uc.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            unsafe = f.get(null);
            allocateInstance = uc.getMethod("allocateInstance", Class.class);
            putObject = uc.getMethod("putObject", Object.class, long.class, Object.class);
            putInt = uc.getMethod("putInt", Object.class, long.class, int.class);
            staticBase = uc.getMethod("staticFieldBase", Field.class);
            staticOffset = uc.getMethod("staticFieldOffset", Field.class);
            objectOffset = uc.getMethod("objectFieldOffset", Field.class);
            enumNameOffset = (Long)objectOffset.invoke(unsafe, Enum.class.getDeclaredField("name"));
            enumOrdinalOffset = (Long)objectOffset.invoke(unsafe, Enum.class.getDeclaredField("ordinal"));
            unsafeOk = true;
        }catch(Throwable t){
            unsafeOk = false;
            Log.warn("[dsh-planet] custom build categories: runtime enum extension unavailable (@)", t.getMessage());
        }
    }

    private static String enumName(String id){
        String s = id == null ? "" : id.toLowerCase().replaceAll("[^a-z0-9]+", "-");
        return "workshop-" + s;
    }

    private static void register(Def d){
        if(d == null || d.id == null || d.id.isEmpty() || byId.containsKey(d.id)) return;
        ensureUnsafe();
        if(!unsafeOk) return;
        try{
            String enumName = enumName(d.id);
            Category c = createCategory(enumName, Category.all.length);
            if(c == null) return;
            appendEnum(c);
            TextureRegionDrawable icon = Icon.icons.get(d.icon);
            Icon.icons.put(enumName, icon != null ? icon : Icon.effect);
            byId.put(d.id, c);
            idByCategory.put(c, d.id);
        }catch(Throwable t){
            Log.err("[dsh-planet] custom build categories: failed to register " + d.id, t);
        }
    }

    private static Category createCategory(String name, int ordinal) throws Exception{
        Object obj = allocateInstance.invoke(unsafe, Category.class);
        putObject.invoke(unsafe, obj, enumNameOffset, name);
        putInt.invoke(unsafe, obj, enumOrdinalOffset, ordinal);
        return (Category)obj;
    }

    private static void setStatic(Field field, Object value) throws Exception{
        field.setAccessible(true);
        putObject.invoke(unsafe, staticBase.invoke(unsafe, field), staticOffset.invoke(unsafe, field), value);
    }

    private static void appendEnum(Category c) throws Exception{
        Field valuesField = Category.class.getDeclaredField("$VALUES");
        Field allField = Category.class.getDeclaredField("all");
        valuesField.setAccessible(true);
        allField.setAccessible(true);
        Category[] values = (Category[])valuesField.get(null);
        Category[] all = (Category[])allField.get(null);
        Category[] newValues = Arrays.copyOf(values, values.length + 1);
        newValues[values.length] = c;
        Category[] newAll = Arrays.copyOf(all, all.length + 1);
        newAll[all.length] = c;
        setStatic(valuesField, newValues);
        setStatic(allField, newAll);
    }

    private static void removeEnumCategory(Category target) throws Exception{
        Field valuesField = Category.class.getDeclaredField("$VALUES");
        Field allField = Category.class.getDeclaredField("all");
        valuesField.setAccessible(true);
        allField.setAccessible(true);
        Category[] values = (Category[])valuesField.get(null);
        Seq<Category> keep = new Seq<>();
        for(Category c : values) if(c != target) keep.add(c);
        Category[] newValues = keep.toArray(Category.class);
        for(int i = 0; i < newValues.length; i++){
            putInt.invoke(unsafe, newValues[i], enumOrdinalOffset, i);
        }
        setStatic(valuesField, newValues);
        setStatic(allField, Arrays.copyOf(newValues, newValues.length));
    }

    /* ------------------------------------------------------------------ */
    /* Game HUD integration                                               */
    /* ------------------------------------------------------------------ */

    private static void extendGameUiArrays(){
        if(ui == null || ui.hudfrag == null || ui.hudfrag.blockfrag == null) return;
        try{
            Object frag = ui.hudfrag.blockfrag;
            Class<?> fc = frag.getClass();

            Field emptyField = fc.getDeclaredField("categoryEmpty");
            emptyField.setAccessible(true);
            boolean[] empty = (boolean[])emptyField.get(frag);
            if(empty.length < Category.all.length){
                emptyField.set(frag, new boolean[Category.all.length]);
            }

            Field selectField = fc.getDeclaredField("blockSelect");
            selectField.setAccessible(true);
            Object select = selectField.get(frag);
            int oldLen = Array.getLength(select);
            if(oldLen < Category.all.length && oldLen > 0){
                Object grown = Array.newInstance(select.getClass().getComponentType(), Category.all.length);
                for(int i = 0; i < oldLen; i++) Array.set(grown, i, Array.get(select, i));
                for(int i = oldLen; i < Category.all.length; i++){
                    int src = oldLen > 13 ? 10 + ((i - 10) % 4) : 0;
                    Array.set(grown, i, Array.get(select, Math.min(src, oldLen - 1)));
                }
                selectField.set(frag, grown);
            }
        }catch(Throwable t){
            Log.warn("[dsh-planet] custom build categories: HUD arrays not patched (@)", t.getMessage());
        }
        try{
            Class<?> pre = Class.forName("mindustry.ai.types.PrebuildAI");
            Field pf = pre.getDeclaredField("priorities");
            pf.setAccessible(true);
            float[] priorities = (float[])pf.get(null);
            if(priorities.length < Category.all.length){
                pf.set(null, new float[Category.all.length]);
            }
        }catch(Throwable ignored){
        }
    }

    private static void scheduleGameBarRebuild(){
        Core.app.post(() -> {
            if(ui == null || ui.hudfrag == null || ui.hudfrag.blockfrag == null) return;
            try{
                Object frag = ui.hudfrag.blockfrag;
                Field toggler = frag.getClass().getDeclaredField("toggler");
                toggler.setAccessible(true);
                if(toggler.get(frag) == null) return;
                ui.hudfrag.blockfrag.rebuild();
            }catch(Throwable t){
                Log.warn("[dsh-planet] custom build categories: build-bar refresh failed (@)", t.getMessage());
            }
        });
    }
}
