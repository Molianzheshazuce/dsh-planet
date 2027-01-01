package dsh.planetforge;

import arc.*;
import arc.files.*;
import arc.func.*;
import arc.graphics.*;
import arc.scene.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import arc.util.io.*;
import arc.util.serialization.*;
import mindustry.*;
import mindustry.ctype.*;
import mindustry.gen.Icon;
import mindustry.graphics.Pal;
import mindustry.mod.Mods.LoadedMod;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import mindustry.ui.dialogs.SettingsMenuDialog.SettingsTable;

import static mindustry.Vars.*;

/**
 * Small offline language layer for the workshop.
 *
 * The game already ships complete English and Simplified Chinese bundles, and
 * most content mods do too.  This manager collects the two sides of those
 * bundles (from the game jar and every enabled mod), keeps the active language
 * in sync for both {@link Core#bundle} and {@link UnlockableContent}, and also
 * translates labels that were built from hard-coded or pre-switch text.
 *
 * No network request is involved: everything comes from the localization files
 * already installed on the player's machine.
 */
public final class LanguageManager{
    public static final String SETTING = "dsh-planet-language";
    public static final String ZH_CN = "zh_CN";
    public static final String EN = "en";
    public static final String CATEGORY_NAME = "自定义工坊";

    private static final ObjectMap<String, String> bundleEn = new ObjectMap<>();
    private static final ObjectMap<String, String> bundleZh = new ObjectMap<>();
    private static final ObjectMap<String, String> enToZh = new ObjectMap<>();
    private static final ObjectMap<String, String> zhToEn = new ObjectMap<>();
    private static final ObjectSet<String> ambiguous = new ObjectSet<>();

    private static final ObjectMap<String, String> contentZh = new ObjectMap<>();
    private static final ObjectMap<String, String> contentEn = new ObjectMap<>();
    private static final ObjectMap<String, String> descZh = new ObjectMap<>();
    private static final ObjectMap<String, String> descEn = new ObjectMap<>();
    private static final ObjectMap<String, String> detailsZh = new ObjectMap<>();
    private static final ObjectMap<String, String> detailsEn = new ObjectMap<>();
    private static final ObjectMap<String, String> rawNameZh = new ObjectMap<>();
    private static final ObjectMap<UnlockableContent, String[]> originals = new ObjectMap<>();
    private static final ObjectMap<String, String> uiZhToEn = new ObjectMap<>();
    private static final ObjectMap<String, String> uiEnToZh = new ObjectMap<>();
    private static final Seq<String> uiZhKeys = new Seq<>();
    private static final Seq<String> uiEnKeys = new Seq<>();
    private static final ObjectMap<String, String> zhPhraseCache = new ObjectMap<>();
    private static final ObjectMap<String, String> enPhraseCache = new ObjectMap<>();
    private static final Seq<Runnable> changeListeners = new Seq<>();
    /** Friendly Chinese names for technical classes that are occasionally shown in the UI. */
    private static final ObjectMap<String, String> TYPE_ZH = ObjectMap.of(
        "BasicBulletType", "基础子弹",
        "ArtilleryBulletType", "火炮弹",
        "FlakBulletType", "防空炮弹",
        "LiquidBulletType", "液体子弹",
        "LaserBulletType", "激光子弹",
        "ContinuousLaserBulletType", "持续激光",
        "ShrapnelBulletType", "榴霰弹",
        "ExplosionBulletType", "爆炸子弹",
        "MissileBulletType", "导弹",
        "RailBulletType", "轨道炮弹",
        "PointBulletType", "点状子弹",
        "SapBulletType", "吸血子弹",
        "BombBulletType", "炸弹",
        "FireBulletType", "火焰子弹",
        "LightningBulletType", "闪电子弹",
        "EmpBulletType", "EMP 子弹",
        "ChainLightningBulletType", "连锁闪电",
        "PointLaserBulletType", "点状激光子弹",
        "ContinuousFlameBulletType", "持续火焰子弹",
        "LaserBoltBulletType", "激光束子弹",
        "MultiBulletType", "多重子弹",
        "SpaceLiquidBulletType", "太空液体子弹",
        "InterceptorBulletType", "拦截子弹",
        "EmptyBulletType", "空子弹",
        "RepairTurret", "维修炮塔",
        "MassDriverBolt", "质量驱动器弹",
        "DrawRegion", "区域绘制",
        "DrawTurret", "炮塔绘制",
        "DrawBlock", "方块绘制",
        "DrawWeave", "编织绘制",
        "DrawPulseShape", "脉冲形状",
        "DrawSmelter", "熔炉绘制",
        "DrawArcSmelter", "电弧熔炉绘制",
        "DrawCrafter", "合成绘制",
        "DrawMulti", "多图层绘制",
        "DrawRotator", "旋转绘制",
        "DrawFade", "淡出绘制",
        "DrawSideRegion", "侧边绘制",
        "DrawGlowRegion", "发光区域",
        "DrawLiquidRegion", "液体区域",
        "DrawHeatInput", "热输入绘制",
        "DrawCoolant", "冷却绘制",
        "DrawFlame", "火焰绘制",
        "DrawSoftShadow", "柔和阴影",
        "DrawDefault", "默认绘制",
        "DrawPumpLiquid", "泵液体绘制",
        "DrawBubbles", "气泡绘制",
        "DrawCultivator", "培养器绘制",
        "DrawBlurSpin", "模糊旋转",
        "DrawShape", "形状绘制"
    );

    private static boolean loaded;
    private static boolean listenerInstalled;
    private static boolean settingsInstalled;
    private static @Nullable Table categoryTable;
    private static float scanTimer;

    private LanguageManager(){
    }

    /* ------------------------------------------------------------------ */
    /* Public API                                                         */
    /* ------------------------------------------------------------------ */

    /** Adds the language category to the game's Settings dialog. */
    public static void installSettings(){
        if(settingsInstalled || ui == null || ui.settings == null) return;
        settingsInstalled = true;
        Core.settings.defaults(SETTING, ZH_CN);
        ui.settings.addCategory(CATEGORY_NAME, Icon.settings, table -> {
            categoryTable = table;
            fillSettings(table);
        });
    }

    /** Loads all bundles and applies the saved language. Call after all mods are loaded. */
    public static void init(){
        ensureLoaded();
        applyCurrent();
        Log.info("[dsh-planet] language: mode=@, phrases=@, contentNames=@", getMode(), enToZh.size, contentZh.size);
        if(!listenerInstalled){
            listenerInstalled = true;
            Core.app.addListener(new ApplicationListener(){
                //Android's backend dispatches resize/pause/etc. directly
                //through the ApplicationListener interface. D8 does not
                //always materialize inherited default methods for an
                //anonymous class in a mod dex, which caused
                //AbstractMethodError on rotation. Declare every callback
                //explicitly so the listener works on desktop and Android.
                @Override
                public void init(){}

                @Override
                public void resize(int width, int height){}

                @Override
                public void pause(){}

                @Override
                public void resume(){}

                @Override
                public void dispose(){}

                @Override
                public void exit(){}

                @Override
                public void fileDropped(Fi file){}

                @Override
                public void update(){
                    if(!loaded || Core.scene == null) return;
                    scanTimer += Time.delta;
                    if(scanTimer < 0.35f) return;
                    scanTimer = 0f;
                    translateScene();
                }
            });
        }
    }

    public static void reload(){
        loaded = false;
        bundleEn.clear();
        bundleZh.clear();
        enToZh.clear();
        zhToEn.clear();
        ambiguous.clear();
        contentZh.clear();
        contentEn.clear();
        descZh.clear();
        descEn.clear();
        detailsZh.clear();
        detailsEn.clear();
        rawNameZh.clear();
        uiZhToEn.clear();
        uiEnToZh.clear();
        uiZhKeys.clear();
        uiEnKeys.clear();
        zhPhraseCache.clear();
        enPhraseCache.clear();
        ensureLoaded();
        applyCurrent();
        Log.info("[dsh-planet] language: rescanned, phrases=@, contentNames=@", enToZh.size, contentZh.size);
        Core.app.post(() -> {
            notifyChanged();
            refreshSettings();
            translateScene();
        });
    }

    public static String getMode(){
        if(Core.settings == null) return ZH_CN;
        //Reuse the game's own locale key whenever the player has chosen one,
        //so Settings -> Language and this page stay consistent.
        String locale = Core.settings.getString("locale", "default");
        if(locale != null && !locale.isEmpty() && !"default".equals(locale)){
            return locale.regionMatches(true, 0, "en", 0, 2) ? EN : ZH_CN;
        }
        String mode = Core.settings.getString(SETTING, ZH_CN);
        return EN.equalsIgnoreCase(mode) ? EN : ZH_CN;
    }

    public static boolean isChinese(){
        return !EN.equals(getMode());
    }

    public static void setMode(String mode){
        String normalized = EN.equalsIgnoreCase(mode) ? EN : ZH_CN;
        Core.settings.put(SETTING, normalized);
        Core.settings.put("locale", normalized);
        applyCurrent();
        Core.app.post(() -> {
            notifyChanged();
            refreshSettings();
            translateScene();
        });
    }

    /** Lets an open dialog rebuild itself when the language is switched. */
    public static void addChangeListener(Runnable listener){
        if(listener != null && !changeListeners.contains(listener, true)) changeListeners.add(listener);
    }

    public static void removeChangeListener(Runnable listener){
        if(listener != null) changeListeners.remove(listener, true);
    }

    private static void notifyChanged(){
        for(int i = 0; i < changeListeners.size; i++){
            try{
                changeListeners.get(i).run();
            }catch(Throwable t){
                Log.err("[dsh-planet] language: dialog refresh failed", t);
            }
        }
    }

    /** Number of translated UI strings (for the settings page and diagnostics). */
    public static int phraseCount(){
        ensureLoaded();
        return enToZh.size;
    }

    public static int contentCount(){
        ensureLoaded();
        return contentZh.size;
    }

    public static int uiPhraseCount(){
        ensureLoaded();
        return uiZhToEn.size;
    }

    /** Translates a content/display name in the active language. */
    public static String translateName(Content c){
        if(c == null) return "";
        if(c instanceof UnlockableContent u){
            if(WorkshopContent.isCustom(u)) return u.localizedName == null ? u.name : u.localizedName;
            return u.localizedName == null || u.localizedName.isEmpty() ? u.name : u.localizedName;
        }
        return WorkshopContent.nameOf(c);
    }

    /** Translates a technical class name when it has to be shown to the player. */
    public static String typeLabel(Class<?> type){
        if(type == null) return "";
        String simple = type.getSimpleName();
        if(isChinese()){
            String zh = TYPE_ZH.get(simple);
            if(zh != null) return zh;
        }
        return simple;
    }

    private static boolean containsCjk(String s){
        for(int i = 0; i < s.length(); i++){
            char ch = s.charAt(i);
            if(ch >= 0x4e00 && ch <= 0x9fff) return true;
        }
        return false;
    }

    /* ------------------------------------------------------------------ */
    /* Loading                                                            */
    /* ------------------------------------------------------------------ */

    private static void ensureLoaded(){
        if(loaded) return;
        loaded = true;
        try{
            loadInto(Core.files.internal("bundles/bundle.properties"), bundleEn);
            loadInto(Core.files.internal("bundles/bundle_zh_CN.properties"), bundleZh);
            if(mods != null){
                for(LoadedMod m : mods.getMods()){
                    if(m == null || !m.enabled() || m.root == null) continue;
                    scanBundleFolder(m.root.child("bundles"));
                }
            }
            buildDictionaries();
            loadWorkshopEnglish();
        }catch(Throwable t){
            Log.err("[dsh-planet] language: failed to initialise translation data", t);
        }
    }

    private static void loadInto(Fi file, ObjectMap<String, String> target){
        if(file == null || !file.exists()) return;
        try{
            PropertiesUtils.load(target, file.reader("UTF-8"));
        }catch(Throwable t){
            Log.warn("[dsh-planet] language: cannot read @ (@)", file, t.getMessage());
        }
    }

    private static void scanBundleFolder(Fi folder){
        if(folder == null || !folder.exists()) return;
        try{
            for(Fi file : folder.list()){
                if(file.isDirectory()){
                    //Data mods put content bundles in a sub-folder (for example bundles/blank/).
                    scanBundleFolder(file);
                }else if(file.name().equals("bundle.properties")){
                    loadInto(file, bundleEn);
                }else if(file.name().equals("bundle_zh_CN.properties")){
                    loadInto(file, bundleZh);
                }
            }
        }catch(Throwable t){
            Log.warn("[dsh-planet] language: cannot scan bundle folder @ (@)", folder, t.getMessage());
        }
    }

    private static void buildDictionaries(){
        enToZh.clear();
        zhToEn.clear();
        ambiguous.clear();
        for(String key : bundleEn.keys()){
            addPair(key, bundleEn.get(key), bundleZh.get(key));
        }
        for(String key : ambiguous){
            enToZh.remove(key);
            zhToEn.remove(key);
        }

        contentZh.clear();
        contentEn.clear();
        descZh.clear();
        descEn.clear();
        detailsZh.clear();
        detailsEn.clear();
        rawNameZh.clear();
        if(content == null) return;

        content.each(c -> {
            if(!(c instanceof UnlockableContent u)) return;
            String prefix = u.getContentType().name() + "." + u.name;
            putPair(contentEn, contentZh, prefix, bundleEn.get(prefix + ".name"), bundleZh.get(prefix + ".name"));
            putPair(descEn, descZh, prefix, bundleEn.get(prefix + ".description"), bundleZh.get(prefix + ".description"));
            putPair(detailsEn, detailsZh, prefix, bundleEn.get(prefix + ".details"), bundleZh.get(prefix + ".details"));

            String zhName = bundleZh.get(prefix + ".name");
            String enName = bundleEn.get(prefix + ".name");
            if(zhName != null && !zhName.isEmpty()){
                if(enName != null && !enName.equals(zhName)) rawNameZh.put(enName, zhName);
                if(!u.name.equals(zhName)) rawNameZh.put(u.name, zhName);
            }
            if(!WorkshopContent.isCustom(u) && !originals.containsKey(u)){
                originals.put(u, new String[]{u.localizedName, u.description, u.details});
            }
        });
    }

    private static void loadWorkshopEnglish(){
        uiZhToEn.clear();
        uiEnToZh.clear();
        uiZhKeys.clear();
        uiEnKeys.clear();
        zhPhraseCache.clear();
        enPhraseCache.clear();
        try{
            LoadedMod self = mods == null ? null : mods.getMod(PlanetForgeMod.class);
            if(self == null || self.root == null) return;
            Fi file = self.root.child("assets").child("lang").child("workshop_en.json");
            if(!file.exists()){
                //Folder installs can read from their source tree during development.
                file = Core.files.local("dsh-planet/assets/lang/workshop_en.json");
            }
            if(!file.exists()) return;
            JsonValue root = new JsonReader().parse(file);
            if(root == null || !root.isArray()) return;
            ObjectSet<String> ambiguousReverse = new ObjectSet<>();
            for(JsonValue entry = root.child; entry != null; entry = entry.next){
                String zh = entry.child == null ? "" : entry.child.asString();
                String en = entry.child == null || entry.child.next == null ? "" : entry.child.next.asString();
                if(zh.isEmpty() || en.isEmpty() || zh.equals(en)) continue;
                uiZhToEn.put(zh, en);
                String old = uiEnToZh.get(en);
                if(old != null && !old.equals(zh)){
                    ambiguousReverse.add(en);
                }else{
                    uiEnToZh.put(en, zh);
                }
            }
            for(String key : ambiguousReverse) uiEnToZh.remove(key);
            uiZhKeys.addAll(uiZhToEn.keys());
            uiZhKeys.sort((a, b) -> Integer.compare(b.length(), a.length()));
            uiEnKeys.addAll(uiEnToZh.keys());
            uiEnKeys.sort((a, b) -> Integer.compare(b.length(), a.length()));
        }catch(Throwable t){
            Log.warn("[dsh-planet] language: cannot read workshop_en.json (@)", t.getMessage());
        }
    }

    private static void putPair(ObjectMap<String, String> en, ObjectMap<String, String> zh,
                                String key, @Nullable String enValue, @Nullable String zhValue){
        if(enValue != null) en.put(key, enValue);
        if(zhValue != null) zh.put(key, zhValue);
    }

    private static void addPair(String key, @Nullable String enValue, @Nullable String zhValue){
        if(enValue == null || zhValue == null || enValue.isEmpty() || zhValue.isEmpty() || enValue.equals(zhValue)
            || enValue.length() < 2 || zhValue.indexOf('{') >= 0 && zhValue.indexOf('}') >= 0 && enValue.indexOf('{') < 0){
            return;
        }
        //The same English word can have different translations in different
        //contexts ("Power" the stat vs "Power" the building named Power).
        //Only keep unambiguous value pairs for free-standing label translation.
        String old = enToZh.get(enValue);
        if(old != null && !old.equals(zhValue)){
            ambiguous.add(enValue);
            enToZh.remove(enValue);
            zhToEn.remove(old);
            return;
        }
        if(ambiguous.contains(enValue)) return;
        enToZh.put(enValue, zhValue);
        //Do not let one Chinese value bounce back to a different English meaning.
        String rev = zhToEn.get(zhValue);
        if(rev == null || rev.equals(enValue)){
            zhToEn.put(zhValue, enValue);
        }else{
            zhToEn.remove(zhValue);
        }
    }

    /* ------------------------------------------------------------------ */
    /* Applying                                                           */
    /* ------------------------------------------------------------------ */

    private static void applyCurrent(){
        ensureLoaded();
        boolean zh = isChinese();
        applyBundle(zh);
        applyContent(zh);
    }

    private static void applyBundle(boolean chinese){
        if(Core.bundle == null) return;
        ObjectMap<String, String> props = Core.bundle.getProperties();
        for(String key : bundleEn.keys()){
            String value = bundleEn.get(key);
            if(chinese && bundleZh.containsKey(key)) value = bundleZh.get(key);
            props.put(key, value);
        }
        if(chinese){
            for(String key : bundleZh.keys()){
                if(!bundleEn.containsKey(key)) props.put(key, bundleZh.get(key));
            }
        }else{
            //A key that only exists in the Chinese bundle would otherwise stay Chinese.
            for(String key : bundleZh.keys()){
                if(!bundleEn.containsKey(key)) props.remove(key);
            }
        }
    }

    private static void applyContent(boolean chinese){
        if(content == null) return;
        for(UnlockableContent u : originals.keys()){
            String prefix = u.getContentType().name() + "." + u.name;
            String name = chinese ? contentZh.get(prefix) : contentEn.get(prefix);
            if(name != null && !name.isEmpty()){
                u.localizedName = name;
            }else{
                String[] orig = originals.get(u);
                if(orig != null && orig[0] != null) u.localizedName = orig[0];
            }

            String desc = chinese ? descZh.get(prefix) : descEn.get(prefix);
            if(desc != null){
                u.description = desc;
            }else{
                String[] orig = originals.get(u);
                if(orig != null) u.description = orig[1];
            }

            String details = chinese ? detailsZh.get(prefix) : detailsEn.get(prefix);
            if(details != null){
                u.details = details;
            }else{
                String[] orig = originals.get(u);
                if(orig != null) u.details = orig[2];
            }
        }

        //Custom turrets/units are cloned from a template at creation time.
        //Their description and details were copied from the template in
        //whichever language was active at that moment.  Follow the template
        //when those fields still match the template text, but never overwrite
        //a description the player has edited.
        content.each(c -> {
            if(!(c instanceof UnlockableContent u) || !WorkshopContent.isCustom(u)) return;
            Content template = WorkshopContent.templateOf(u);
            if(!(template instanceof UnlockableContent tu)) return;
            String prefix = tu.getContentType().name() + "." + tu.name;
            String oldDescEn = descEn.get(prefix);
            String oldDescZh = descZh.get(prefix);
            String newDesc = chinese ? oldDescZh : oldDescEn;
            if(newDesc != null && u.description != null
                && (u.description.equals(oldDescEn) || u.description.equals(oldDescZh))){
                u.description = newDesc;
            }
            String oldDetailsEn = detailsEn.get(prefix);
            String oldDetailsZh = detailsZh.get(prefix);
            String newDetails = chinese ? oldDetailsZh : oldDetailsEn;
            if(newDetails != null && u.details != null
                && (u.details.equals(oldDetailsEn) || u.details.equals(oldDetailsZh))){
                u.details = newDetails;
            }
        });
    }

    /* ------------------------------------------------------------------ */
    /* Scene label translation                                            */
    /* ------------------------------------------------------------------ */

    private static void translateScene(){
        if(Core.scene == null || Core.scene.root == null) return;
        boolean chinese = isChinese();
        translateGroup(Core.scene.root, chinese);
    }

    private static void translateGroup(Element element, boolean chinese){
        if(element == null) return;
        //Never rewrite editable text or the labels inside a text input.
        if(element instanceof TextField || element instanceof TextArea) return;
        if(element instanceof Label label){
            String current = label.getText() == null ? "" : label.getText().toString();
            if(!current.isEmpty()){
                String target = chinese ? translateToZh(current) : translateToEn(current);
                if(target != null && !target.equals(current)) label.setText(target);
            }
        }
        if(element instanceof Group group){
            SnapshotSeq<Element> children = group.getChildren();
            for(int i = 0; i < children.size; i++){
                translateGroup(children.get(i), chinese);
            }
        }
    }

    private static @Nullable String translateToZh(String text){
        String value = enToZh.get(text);
        if(value != null) return value;
        value = rawNameZh.get(text);
        if(value != null) return value;
        value = uiEnToZh.get(text);
        if(value != null) return value;
        if(uiEnKeys.isEmpty() || !containsLatin(text)) return null;
        String cached = enPhraseCache.get(text);
        if(cached != null) return cached.equals(text) ? null : cached;
        String translated = replacePhrases(text, uiEnKeys, uiEnToZh);
        enPhraseCache.put(text, translated);
        return translated.equals(text) ? null : translated;
    }

    private static @Nullable String translateToEn(String text){
        String value = uiZhToEn.get(text);
        if(value != null) return value;
        value = zhToEn.get(text);
        if(value != null) return value;
        if(uiZhKeys.isEmpty() || !containsCjk(text)) return null;
        String cached = zhPhraseCache.get(text);
        if(cached != null) return cached.equals(text) ? null : cached;
        String translated = replacePhrases(text, uiZhKeys, uiZhToEn);
        zhPhraseCache.put(text, translated);
        return translated.equals(text) ? null : translated;
    }

    private static String replacePhrases(String text, Seq<String> keys, ObjectMap<String, String> dictionary){
        String out = text;
        for(int i = 0; i < keys.size; i++){
            String key = keys.get(i);
            if(out.contains(key)){
                out = out.replace(key, dictionary.get(key));
            }
        }
        return out;
    }

    private static boolean containsLatin(String s){
        for(int i = 0; i < s.length(); i++){
            char ch = s.charAt(i);
            if((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')) return true;
        }
        return false;
    }

    /* ------------------------------------------------------------------ */
    /* Settings category                                                  */
    /* ------------------------------------------------------------------ */

    private static void refreshSettings(){
        if(categoryTable == null) return;
        fillSettings(categoryTable);
    }

    private static void fillSettings(Table table){
        ensureLoaded();
        table.clearChildren();
        boolean zh = isChinese();
        table.top().left();

        Table card = new Table(Styles.grayPanel);
        card.margin(18f);
        card.left();
        float width = Math.min(820f, Math.max(280f, Core.graphics.getWidth() / Scl.scl(1f) - 440f));

        card.add(new Label(zh ? "游戏显示语言" : "Game display language")).color(Pal.accent).left().padBottom(4f).row();
        Label intro = hint(zh
            ? "选择中文后，游戏、已安装模组与自定义内容里显示的英文会自动切换为中文。离线读取本机自带的官方中英文本，不联网。"
            : "Chinese automatically translates English shown by the game, installed mods and content names using the official bundled English/Chinese texts. No network is used.");
        card.add(intro).width(width).left().padBottom(12f).row();

        Table choices = new Table();
        choices.left();
        ButtonGroup<TextButton> group = new ButtonGroup<>();
        group.setMinCheckCount(1);
        group.setMaxCheckCount(1);

        TextButton zhBtn = new TextButton(zh ? "中文（自动翻译英文）" : "Chinese (auto-translate English)", Styles.flatTogglet);
        zhBtn.clicked(() -> setMode(ZH_CN));
        group.add(zhBtn);
        choices.add(zhBtn).height(58f).width(Math.min(360f, width)).padRight(8f).padBottom(4f);

        TextButton enBtn = new TextButton("English", Styles.flatTogglet);
        enBtn.clicked(() -> setMode(EN));
        group.add(enBtn);
        choices.add(enBtn).height(58f).width(180f).padBottom(4f);
        if(width < 480f) choices.row();
        zhBtn.setChecked(zh);
        enBtn.setChecked(!zh);
        card.add(choices).left().padBottom(8f).row();

        Label current = hint(zh
            ? "当前：中文 · 已载入 游戏 / 模组词条 " + phraseCount() + " 条、工坊界面译文 " + uiPhraseCount()
                + " 条、内容名称 " + contentCount() + " 个。"
            : "Current: English · loaded " + phraseCount() + " game/mod entries, " + uiPhraseCount()
                + " workshop UI strings and " + contentCount() + " content names.");
        card.add(current).width(width).left().padBottom(8f).row();

        Label how = hint(zh
            ? "作用范围：主菜单、设置、自定义工坊、原版界面、已安装 MOD 的文本、方块 / 物品 / 兵种等名称，以及当前屏幕中由程序拼接出的标签。切换立即生效，不需要重启。技术属性页中的字段 ID 仍会保留英文，方便与模组数据对照。"
            : "Applies to menus, settings, this workshop, vanilla UI, installed mods, block/item/unit names and labels assembled on the current screen. The switch is immediate. Technical field IDs in the full-properties page stay in English as data references.");
        card.add(how).width(width).left().padBottom(10f).row();

        Table actions = new Table();
        actions.left();
        actions.button(zh ? "重新扫描翻译库" : "Rescan translation data", Icon.refresh, LanguageManager::reload)
            .height(42f).padRight(8f);
        card.add(actions).left().row();

        table.add(card).left().growX().pad(10f).row();

        Table perf = new Table(Styles.grayPanel);
        perf.margin(18f);
        perf.left();
        Label perfTitle = new Label(zh ? "性能" : "Performance");
        perfTitle.setColor(Pal.accent);
        perf.add(perfTitle).left().padBottom(4f).row();
        perf.add(hint(zh
            ? "这些选项只影响客户端渲染，不会改变存档或游戏中实际运行逻辑。"
            : "These options only affect client rendering; saves and simulation logic are unchanged."))
            .width(width).left().padBottom(8f).row();

        Table bulletRow = new Table();
        bulletRow.left();
        bulletRow.add(new Label(zh ? "子弹渲染上限（默认 5000；负数 = 不限制）" : "Bullet render limit (default 5000; negative = unlimited)"))
            .left().growX();
        TextField bulletField = new TextField(String.valueOf(WorkshopPerformance.bulletLimit()));
        bulletField.setMaxLength(12);
        bulletField.changed(() -> {
            try{
                WorkshopPerformance.setBulletLimit(Integer.parseInt(bulletField.getText().trim()));
            }catch(Throwable ignored){
            }
        });
        bulletRow.add(bulletField).width(130f).right();
        perf.add(bulletRow).width(width).left().padBottom(3f).row();
        perf.add(hint(zh
            ? "当一帧中可见子弹数量超过上限时，多出的子弹只停止渲染（仍正常飞行与结算）；调为 0 可完全不渲染子弹。"
            : "Visible bullets above this count are skipped for that frame (they still simulate normally); 0 hides all bullets."))
            .width(width).left().padBottom(10f).row();

        boolean freeze = WorkshopPerformance.freezeEnabled();
        TextButton freezeBtn = new TextButton(
            freeze ? (zh ? "卡死保护：开启" : "Freeze protection: ON")
                   : (zh ? "卡死保护：关闭" : "Freeze protection: OFF"),
            Styles.flatTogglet);
        freezeBtn.setChecked(freeze);
        freezeBtn.clicked(() -> {
            boolean now = !WorkshopPerformance.freezeEnabled();
            WorkshopPerformance.setFreezeEnabled(now);
            freezeBtn.setChecked(now);
            freezeBtn.setText(now ? (zh ? "卡死保护：开启" : "Freeze protection: ON")
                                  : (zh ? "卡死保护：关闭" : "Freeze protection: OFF"));
        });
        perf.add(freezeBtn).left().height(46f).padBottom(4f).row();

        Table tpsRow = new Table();
        tpsRow.left();
        tpsRow.add(new Label(zh ? "最小 TPS（默认 1，必须与 FPS 同时低于设置值才触发）"
            : "Minimum TPS (default 1; only triggers together with FPS below its setting)")).left().growX();
        TextField tpsField = new TextField(String.valueOf(WorkshopPerformance.freezeTpsMin()));
        tpsField.setMaxLength(12);
        tpsField.changed(() -> {
            try{
                WorkshopPerformance.setFreezeTpsMin(Float.parseFloat(tpsField.getText().trim()));
            }catch(Throwable ignored){
            }
        });
        tpsRow.add(tpsField).width(130f).right();
        perf.add(tpsRow).width(width).left().padBottom(3f).row();

        Table fpsRow = new Table();
        fpsRow.left();
        fpsRow.add(new Label(zh ? "最小 FPS（默认 5，必须与 TPS 同时低于设置值才触发）"
            : "Minimum FPS (default 5; only triggers together with TPS below its setting)")).left().growX();
        TextField fpsField = new TextField(String.valueOf(WorkshopPerformance.freezeFpsMin()));
        fpsField.setMaxLength(12);
        fpsField.changed(() -> {
            try{
                WorkshopPerformance.setFreezeFpsMin(Float.parseFloat(fpsField.getText().trim()));
            }catch(Throwable ignored){
            }
        });
        fpsRow.add(fpsField).width(130f).right();
        perf.add(fpsRow).width(width).left().padBottom(3f).row();

        Table unitLimitRow = new Table();
        unitLimitRow.left();
        unitLimitRow.add(new Label(zh ? "兵种检测（默认 25000，单位总数超过时触发；仅主机有效）"
            : "Unit detection (default 25000; triggers when unit count exceeds it; host only)")).left().growX();
        TextField unitLimitField = new TextField(String.valueOf(WorkshopPerformance.unitLimit()));
        unitLimitField.setMaxLength(12);
        unitLimitField.changed(() -> {
            try{
                WorkshopPerformance.setUnitLimit(Integer.parseInt(unitLimitField.getText().trim()));
            }catch(Throwable ignored){
            }
        });
        unitLimitRow.add(unitLimitField).width(130f).right();
        perf.add(unitLimitRow).width(width).left().padBottom(3f).row();

        Table unitFpsRow = new Table();
        unitFpsRow.left();
        unitFpsRow.add(new Label(zh ? "兵种抹除触发 FPS（默认 5）" : "Unit cull trigger FPS (default 5)"))
            .left().growX();
        TextField unitFpsField = new TextField(String.valueOf(WorkshopPerformance.unitFpsMin()));
        unitFpsField.setMaxLength(12);
        unitFpsField.changed(() -> {
            try{
                WorkshopPerformance.setUnitFpsMin(Float.parseFloat(unitFpsField.getText().trim()));
            }catch(Throwable ignored){
            }
        });
        unitFpsRow.add(unitFpsField).width(130f).right();
        perf.add(unitFpsRow).width(width).left().padBottom(3f).row();

        Table unitTpsRow = new Table();
        unitTpsRow.left();
        unitTpsRow.add(new Label(zh ? "兵种抹除触发 TPS（默认 1）" : "Unit cull trigger TPS (default 1)"))
            .left().growX();
        TextField unitTpsField = new TextField(String.valueOf(WorkshopPerformance.unitTpsMin()));
        unitTpsField.setMaxLength(12);
        unitTpsField.changed(() -> {
            try{
                WorkshopPerformance.setUnitTpsMin(Float.parseFloat(unitTpsField.getText().trim()));
            }catch(Throwable ignored){
            }
        });
        unitTpsRow.add(unitTpsField).width(130f).right();
        perf.add(unitTpsRow).width(width).left().padBottom(3f).row();
        perf.add(hint(zh
            ? "兵种抹除：当 FPS < 触发 FPS、TPS < 触发 TPS，且单位总数大于「兵种检测」值时，每 10 秒对所有兵种类型各随机抹除约 20% 的单位。仅单人/主机有效；作为客户端加入其他服务器时不生效。"
            : "Unit culling: when FPS < trigger FPS, TPS < trigger TPS, and total units exceed 'Unit detection', each 10 seconds about 20% of every unit type is removed at random. Host/single-player only; never applied when joining another server as a client."))
            .width(width).left().wrap().padBottom(3f).row();
        perf.add(hint(zh
            ? "卡死保护按真实时间每 10 秒检测一次：只有 FPS < 最小 FPS 且 TPS < 最小 TPS 才推进一档。依次关闭：①环境光/行星大气层 ②建筑特效/动态液体 ③子弹渲染 ④兵种/建筑渲染。四档都完成后，只有 FPS < 1 且 TPS < 1（固定不可更改）才退出至主菜单。每一步都会在左下角提示，恢复后自动还原画面设置。"
            : "Freeze protection checks every 10 real seconds: a step advances only when FPS < min FPS AND TPS < min TPS. It disables, in order: light/planet atmosphere, building effects/animated liquids, bullet rendering, unit/building rendering. After all four steps, it returns to the main menu only when FPS < 1 AND TPS < 1 (fixed, not configurable). Every step shows a bottom-left notice and settings are restored on recovery."))
            .width(width).left().wrap().row();

        table.add(perf).left().growX().pad(10f).row();
    }

    private static Label hint(String text){
        Label label = new Label(text);
        label.setColor(Color.lightGray);
        label.setWrap(true);
        try{
            label.setFontScale(0.9f);
        }catch(Throwable ignored){
        }
        return label;
    }
}
