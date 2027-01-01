// Android bootstrap for the unified PC/Android package.
// On Android the mod loader can list the mod but does not always initialize the
// pre-dexed Java side. Load the same classes.dex in memory and run the exact PC
// Java implementation. There is intentionally no separate Android editor.

(function(){
    var android = false;
    try {
        android = Core.app.isAndroid();
    } catch(e) {
        android = false;
    }

    if (!android) {
        return;
    }

    try {
        var lm = Vars.mods.getMod("dsh-planet");
        if (lm == null) lm = Vars.mods.getMod("dsh-planet-android");
        if (lm == null) {
            Log.err("[dsh-planet-js] mod entry not found");
            return;
        }

        //Scripts run before mods.loadContent()/init(), so the normal Java
        //loader has a valid lm.main here but planet is still null. Never
        //bootstrap a second copy of classes.dex in that case: the normal
        //pipeline will call loadContent() and init() right after scripts.
        //Only use the in-memory fallback when the Android loader could not
        //instantiate the pre-dexed mod class at all.
        if (lm.main != null) {
            Log.info("[dsh-planet-js] Java side loaded by normal mod loader; skipping in-memory dex");
            return;
        }

        var zip = new Packages.java.util.zip.ZipFile(lm.file.file());
        var entry = zip.getEntry("classes.dex");
        if (entry == null) {
            zip.close();
            Log.err("[dsh-planet-js] classes.dex missing from package");
            return;
        }

        var input = zip.getInputStream(entry);
        var output = new Packages.java.io.ByteArrayOutputStream();
        var buffer = java.lang.reflect.Array.newInstance(java.lang.Byte.TYPE, 8192);
        var count;
        while ((count = input.read(buffer, 0, buffer.length)) > 0) {
            output.write(buffer, 0, count);
        }
        input.close();
        zip.close();

        var bytes = output.toByteArray();
        var dexBuffer = Packages.java.nio.ByteBuffer.wrap(bytes);
        var loader = new Packages.dalvik.system.InMemoryDexClassLoader(
            dexBuffer, Vars.mods.mainLoader());
        var cls = loader.loadClass("dsh.planetforge.PlanetForgeMod");

        //Mods.getConfigFolder(mod) needs the existing metadata under this class.
        try {
            var field = Vars.mods.getClass().getDeclaredField("metas");
            field.setAccessible(true);
            var metas = field.get(Vars.mods);
            metas.put(cls, lm.meta);
        } catch(e) {
            Log.err("[dsh-planet-js] meta register failed: " + e);
        }

        var mod = cls.newInstance();
        mod.loadContent();
        var planet = cls.getField("planet").get(null);
        if (planet != null) {
            planet.init();
            if (planet.load != null) planet.load();
        }
        mod.init();

        //ClientLoadEvent already fired before scripts ran.
        Events.fire(new Packages.mindustry.game.EventType.ClientLoadEvent());
        Log.info("[dsh-planet-js] Java side initialized from classes.dex");
    } catch(e) {
        Log.err("[dsh-planet-js] Android Java bootstrap failed: " + e);
    }
})();
