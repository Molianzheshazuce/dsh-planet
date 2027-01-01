package dsh.planetforge;

import arc.*;
import arc.func.*;
import arc.scene.actions.*;
import arc.scene.event.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import arc.math.*;
import mindustry.core.*;
import mindustry.gen.*;
import mindustry.entities.*;
import mindustry.ui.*;
import mindustry.type.*;

import static mindustry.Vars.*;

/**
 * Client-side rendering budget and an emergency "freeze protection" ladder.
 *
 * The bullet limit is implemented without touching BulletType.update(): the
 * client's Groups.draw group is wrapped so extra bullets are simply skipped.
 * Freeze protection then disables progressively more expensive visuals in
 * 10-second real-time steps and finally returns to the main menu.
 */
public final class WorkshopPerformance{
    public static final String K_BULLET_LIMIT = "dsh-planet-bullet-limit";
    public static final String K_FREEZE_ENABLED = "dsh-planet-freeze-protect";
    public static final String K_FREEZE_MIN = "dsh-planet-freeze-min";
    public static final String K_FPS_MIN = "dsh-planet-freeze-fps-min";
    public static final String K_UNIT_LIMIT = "dsh-planet-unit-limit";
    public static final String K_UNIT_FPS = "dsh-planet-unit-fps";
    public static final String K_UNIT_TPS = "dsh-planet-unit-tps";
    private static final String K_ATM_SAVED = "dsh-planet-perf-atm-saved";
    private static final String K_ATM_ORIG = "dsh-planet-perf-atm-orig";
    private static final long CHECK_MILLIS = 10_000L;

    private static boolean installed, listenerAdded;
    private static boolean hideBullets, hideUnits, hideBuildings, hideEffects, hideDecals;
    private static long lastCheckMillis;
    private static int frames;
    private static boolean tracking;
    private static int stage;
    private static boolean exited;

    private static boolean originalsSaved;
    private static boolean originalDrawLight, originalEnableEffects, originalAnimateWater;

    private WorkshopPerformance(){
    }

    public static void init(){
        if(Core.settings != null){
            Core.settings.defaults(K_BULLET_LIMIT, 5000);
            Core.settings.defaults(K_FREEZE_ENABLED, true);
            Core.settings.defaults(K_FREEZE_MIN, 1f);
            Core.settings.defaults(K_FPS_MIN, 5f);
            Core.settings.defaults(K_UNIT_LIMIT, 25000);
            Core.settings.defaults(K_UNIT_FPS, 5f);
            Core.settings.defaults(K_UNIT_TPS, 1f);
            try{
                if(Core.settings.getBool(K_ATM_SAVED, false)){
                    Core.settings.put("atmosphere", Core.settings.getBool(K_ATM_ORIG, true));
                    Core.settings.put(K_ATM_SAVED, false);
                }
            }catch(Throwable ignored){
            }
        }
        install();
        if(!listenerAdded){
            listenerAdded = true;
            Core.app.addListener(new ApplicationListener(){
                @Override
                public void init(){
                }

                @Override
                public void resize(int width, int height){
                }

                @Override
                public void pause(){
                }

                @Override
                public void resume(){
                }

                @Override
                public void dispose(){
                    restoreAll();
                }

                @Override
                public void exit(){
                    restoreAll();
                }

                @Override
                public void fileDropped(arc.files.Fi file){
                }

                @Override
                public void update(){
                    tick();
                }
            });
        }
    }

    public static void install(){
        if(installed) return;
        try{
            if(Groups.draw == null) return;
            if(!(Groups.draw instanceof RenderGroup)){
                Groups.draw = new RenderGroup();
            }
            installed = true;
        }catch(Throwable t){
            Log.err("[dsh-planet] performance: cannot install render group", t);
        }
    }

    public static int bulletLimit(){
        if(Core.settings == null) return 5000;
        return Core.settings.getInt(K_BULLET_LIMIT, 5000);
    }

    public static void setBulletLimit(int limit){
        Core.settings.put(K_BULLET_LIMIT, limit);
    }

    public static boolean freezeEnabled(){
        if(Core.settings == null) return true;
        return Core.settings.getBool(K_FREEZE_ENABLED, true);
    }

    public static void setFreezeEnabled(boolean enabled){
        Core.settings.put(K_FREEZE_ENABLED, enabled);
        if(!enabled){
            restoreAll();
            stage = 0;
            exited = false;
            tracking = false;
        }
    }

    public static float freezeTpsMin(){
        if(Core.settings == null) return 1f;
        return Core.settings.getFloat(K_FREEZE_MIN, 1f);
    }

    public static void setFreezeTpsMin(float value){
        Core.settings.put(K_FREEZE_MIN, value);
    }

    public static float freezeFpsMin(){
        if(Core.settings == null) return 5f;
        return Core.settings.getFloat(K_FPS_MIN, 5f);
    }

    public static void setFreezeFpsMin(float value){
        Core.settings.put(K_FPS_MIN, value);
    }

    /** Backward-compatible alias for the TPS threshold. */
    public static float freezeMin(){
        return freezeTpsMin();
    }

    public static void setFreezeMin(float value){
        setFreezeTpsMin(value);
    }

    public static int unitLimit(){
        if(Core.settings == null) return 25000;
        return Core.settings.getInt(K_UNIT_LIMIT, 25000);
    }

    public static void setUnitLimit(int value){
        Core.settings.put(K_UNIT_LIMIT, value);
    }

    public static float unitFpsMin(){
        if(Core.settings == null) return 5f;
        return Core.settings.getFloat(K_UNIT_FPS, 5f);
    }

    public static void setUnitFpsMin(float value){
        Core.settings.put(K_UNIT_FPS, value);
    }

    public static float unitTpsMin(){
        if(Core.settings == null) return 1f;
        return Core.settings.getFloat(K_UNIT_TPS, 1f);
    }

    public static void setUnitTpsMin(float value){
        Core.settings.put(K_UNIT_TPS, value);
    }

    private static class RenderGroup extends EntityGroup<Drawc>{
        RenderGroup(){
            //The generated entity remove() methods rely on index__draw; without
            //this indexer removeIndex() would delete the wrong drawable and
            //leave pooled EffectStates with a null effect in Groups.draw.
            super(Drawc.class, false, false, (e, i) -> setDrawIndex(e, i));
        }

        @Override
        public void draw(Cons<Drawc> cons){
            final int limit = bulletLimit();
            Cons<Drawc> filter = new Cons<>(){
                int bullets;

                @Override
                public void get(Drawc d){
                    if(hideBuildings && d instanceof Building) return;
                    if(hideUnits && d instanceof Unit) return;
                    if(hideEffects && d instanceof EffectState) return;
                    if(hideDecals && d instanceof Decal) return;
                    if(d instanceof Bullet){
                        if(hideBullets) return;
                        if(limit >= 0){
                            if(bullets >= limit) return;
                            bullets++;
                        }
                    }
                    cons.get(d);
                }
            };
            super.draw(filter);
        }
    }

    private static void setDrawIndex(Entityc entity, int index){
        try{
            java.lang.reflect.Method m = entity.getClass().getMethod("setIndex__draw", int.class);
            m.invoke(entity, index);
            return;
        }catch(Throwable ignored){
        }
        try{
            for(Class<?> c = entity.getClass(); c != null; c = c.getSuperclass()){
                try{
                    java.lang.reflect.Field f = c.getDeclaredField("index__draw");
                    f.setAccessible(true);
                    f.setInt(entity, index);
                    return;
                }catch(NoSuchFieldException ignored){
                }
            }
        }catch(Throwable ignored){
        }
    }

    private static void tick(){
        if(Core.settings == null || state == null) return;
        boolean active = state.isGame() && !state.isPaused() && !state.isEditor();
        if(!active){
            if(stage > 0 || originalsSaved) restoreAll();
            tracking = false;
            exited = false;
            stage = 0;
            frames = 0;
            return;
        }
        if(exited) return;
        if(!freezeEnabled()){
            if(stage > 0 || originalsSaved) restoreAll();
            stage = 0;
        }
        long now = System.currentTimeMillis();
        if(!tracking){
            tracking = true;
            lastCheckMillis = now;
            frames = 0;
            return;
        }
        frames++;
        long elapsed = now - lastCheckMillis;
        if(elapsed < CHECK_MILLIS) return;
        float fps = frames * 1000f / Math.max(1L, elapsed);
        float tps = Time.delta > 0.0001f ? 1f / Time.delta : fps;
        frames = 0;
        lastCheckMillis = now;
        tryCullUnits(fps, tps);
        if(stage >= 3){
            removeAllDecals();
        }
        float minTps = freezeTpsMin();
        float minFps = freezeFpsMin();
        //A protection step is only taken when BOTH values are below their
        //separate configured thresholds. The final exit is stricter and fixed.
        boolean low = fps < minFps && tps < minTps;
        if(freezeEnabled() && low){
            if(stage < 4){
                stage++;
                applyStage(stage, fps, tps, minTps, minFps);
            }else if(stage == 4 && fps < 1f && tps < 1f){
                stage = 5;
                applyStage(5, fps, tps, minTps, minFps);
            }
        }else if(freezeEnabled() && stage > 0){
            restoreAll();
            stage = 0;
            toast("性能已恢复 (FPS " + Math.round(fps) + " / TPS " + Math.round(tps) + ")，已恢复画面设置");
        }
    }

    private static void tryCullUnits(float fps, float tps){
        //Culling is authoritative and works only in single-player or on the
        //hosting side; a client connected to another server must never do it.
        if(net.client()) return;
        Seq<Unit> snapshot = Groups.unit.copy();
        int total = snapshot.size;
        if(total <= unitLimit()) return;
        if(!(fps < unitFpsMin() && tps < unitTpsMin())) return;

        ObjectMap<UnitType, Seq<Unit>> byType = new ObjectMap<>();
        for(Unit u : snapshot){
            if(u == null || !u.isAdded() || u.isPlayer()) continue;
            Seq<Unit> list = byType.get(u.type());
            if(list == null){
                list = new Seq<>();
                byType.put(u.type(), list);
            }
            list.add(u);
        }

        int removed = 0;
        for(ObjectMap.Entry<UnitType, Seq<Unit>> entry : byType.entries()){
            Seq<Unit> list = entry.value;
            int count = (int)(list.size * 0.2f);
            for(int i = 0; i < count && list.size > 0; i++){
                Unit u = list.remove(Mathf.random(list.size - 1));
                if(u != null && u.isAdded()){
                    u.remove();
                    removed++;
                }
            }
        }
        if(removed == 0 && total > 0){
            int target = (int)(total * 0.2f);
            Seq<Unit> candidates = new Seq<>();
            for(Unit u : snapshot) if(u != null && u.isAdded() && !u.isPlayer()) candidates.add(u);
            for(int i = 0; i < target && candidates.size > 0; i++){
                Unit u = candidates.remove(Mathf.random(candidates.size - 1));
                if(u != null && u.isAdded()){
                    u.remove();
                    removed++;
                }
            }
        }
        if(removed > 0){
            toast("兵种抹除：兵种检测 " + total + " > " + unitLimit()
                + "，已对所有兵种类型抹除 " + removed + " 个单位（约20%）");
        }
    }

    private static void saveOriginals(){
        if(originalsSaved) return;
        originalsSaved = true;
        try{
            originalDrawLight = renderer.drawLight;
            originalEnableEffects = renderer.enableEffects;
            originalAnimateWater = renderer.animateWater;
            Core.settings.put(K_ATM_ORIG, Core.settings.getBool("atmosphere", true));
            Core.settings.put(K_ATM_SAVED, true);
        }catch(Throwable ignored){
        }
    }

    private static void applyStage(int stage, float fps, float tps, float minTps, float minFps){
        String rate = "FPS " + Math.round(fps) + " < " + trim(minFps)
            + " 且 TPS " + Math.round(tps) + " < " + trim(minTps);
        saveOriginals();
        try{
            if(stage == 1){
                renderer.drawLight = false;
                Core.settings.put("atmosphere", false);
                toast("卡死保护：" + rate + "，已关闭环境光与行星大气层");
            }else if(stage == 2){
                renderer.enableEffects = false;
                renderer.animateWater = false;
                hideEffects = true;
                toast("卡死保护：" + rate + "，已关闭建筑特效与动态液体");
            }else if(stage == 3){
                hideBullets = true;
                hideDecals = true;
                int removed = removeAllDecals();
                toast("卡死保护：" + rate + "，已停止子弹渲染并删除 " + removed + " 个兵种死亡印痕");
            }else if(stage == 4){
                hideUnits = true;
                hideBuildings = true;
                toast("卡死保护：" + rate + "，已停止兵种与建筑渲染");
            }else if(stage >= 5){
                exited = true;
                toast("卡死保护：FPS 与 TPS 均小于 1（FPS " + Math.round(fps)
                    + " / TPS " + Math.round(tps) + "），正在退出至主菜单");
                Core.app.post(() -> {
                    try{
                        if(net.client()){
                            netClient.disconnectQuietly();
                        }
                    }catch(Throwable ignored){
                    }
                    restoreAll();
                    logic.reset();
                });
            }
        }catch(Throwable t){
            Log.err("[dsh-planet] performance: freeze protection stage @ failed", stage, t);
        }
    }

    public static void restoreAll(){
        hideBullets = false;
        hideUnits = false;
        hideBuildings = false;
        hideEffects = false;
        hideDecals = false;
        try{
            if(originalsSaved){
                renderer.drawLight = originalDrawLight;
                renderer.enableEffects = originalEnableEffects;
                renderer.animateWater = originalAnimateWater;
                Core.settings.put("atmosphere", Core.settings.getBool(K_ATM_ORIG, true));
                Core.settings.put(K_ATM_SAVED, false);
            }
        }catch(Throwable ignored){
        }
        originalsSaved = false;
    }

    /** Deletes all decals (unit wreck / scorch marks) from the draw groups. */
    public static int removeAllDecals(){
        int removed = 0;
        try{
            Seq<Drawc> snapshot = Groups.draw.copy();
            for(Drawc d : snapshot){
                if(d instanceof Decal decal){
                    try{
                        decal.remove();
                        removed++;
                    }catch(Throwable ignored){
                    }
                }
            }
        }catch(Throwable ignored){
        }
        return removed;
    }

    private static void toast(String text){
        try{
            if(Core.scene == null){
                ui.showInfoFade(text);
                return;
            }
            Table table = new Table();
            table.touchable = Touchable.disabled;
            table.setFillParent(true);
            table.bottom().left();
            table.table(Styles.black3, t -> {
                t.margin(8f);
                t.add(new Label(text, Styles.outlineLabel)).wrap().maxWidth(Math.min(uiWidth() * 0.65f, 620f));
            }).padLeft(12f).padBottom(12f);
            table.actions(Actions.delay(4f), Actions.fadeOut(1f, Interp.fade), Actions.remove());
            Core.scene.add(table);
        }catch(Throwable ignored){
            try{
                ui.showInfoFade(text);
            }catch(Throwable ignored2){
            }
        }
    }

    private static float uiWidth(){
        return Core.graphics == null ? 1280f : Core.graphics.getWidth() / Scl.scl(1f);
    }

    private static String trim(float v){
        return String.format(java.util.Locale.ROOT, "%.2f", v);
    }
}
