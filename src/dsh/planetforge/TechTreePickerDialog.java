package dsh.planetforge;

import arc.*;
import arc.graphics.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.Planets;
import mindustry.gen.Icon;
import mindustry.gen.Tex;
import mindustry.graphics.Pal;
import mindustry.type.Planet;
import mindustry.ui.*;
import mindustry.ui.dialogs.BaseDialog;

import static mindustry.Vars.*;

/**
 * Planet chooser for the custom technology-tree editor.  Vanilla, mod and
 * mod-created planets are shown in separate groups with their own headings.
 */
public class TechTreePickerDialog extends BaseDialog{
    public TechTreePickerDialog(){
        super("选择星球");
        setFillParent(true);
        background(Styles.black8);
        cont.background(Styles.black8);
        addCloseButton();

        Seq<Planet> vanilla = new Seq<>();
        Seq<Planet> modded = new Seq<>();
        Seq<Planet> custom = new Seq<>();
        ObjectSet<String> seen = new ObjectSet<>();

        for(Planet p : content.planets()){
            if(p == null || p == Planets.sun || p.name == null) continue;
            boolean customPlanet = PlanetForgeMod.planetDataById.containsKey(p.name);
            if(!customPlanet && (!p.accessible || p.techTree == null)) continue;
            if(customPlanet){
                if(seen.add(p.name)) custom.add(p);
            }else if(p.minfo != null && p.minfo.mod != null){
                if(seen.add(p.name)) modded.add(p);
            }else{
                if(seen.add(p.name)) vanilla.add(p);
            }
        }
        //Custom planets are normally in content.planets(); add them defensively
        //in case a planet was just created at runtime.
        for(PlanetForgeMod.PlanetData data : PlanetForgeMod.planetsData){
            if(data == null || data.id == null || !seen.add(data.id)) continue;
            Planet p = content.planet(data.id);
            if(p != null) custom.add(p);
        }

        vanilla.sort((a, b) -> a.localizedName.compareToIgnoreCase(b.localizedName));
        modded.sort((a, b) -> a.localizedName.compareToIgnoreCase(b.localizedName));
        custom.sort((a, b) -> a.localizedName.compareToIgnoreCase(b.localizedName));

        float width = Math.min(980f, Math.max(320f, Core.graphics.getWidth() / Scl.scl(1f) - 36f));
        cont.add(new Label("选择要编辑科技树的星球")).color(Pal.accent).left().pad(10f, 12f, 4f, 12f).row();
        Label tip = hint("原版星球、MOD 星球和自定义星球分开显示；点击星球后进入科技树编辑界面。");
        cont.add(tip).width(width).left().pad(0f, 12f, 8f, 12f).row();

        Table list = new Table();
        list.top().left();
        addGroup(list, "原版星球", vanilla, width, "没有原版星球");
        addGroup(list, "MOD 星球", modded, width, "当前没有已启用的 MOD 星球");
        addGroup(list, "自定义星球", custom, width, "当前没有自定义星球");

        ScrollPane pane = new ScrollPane(list);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        cont.add(pane).width(width).grow().pad(0f, 8f, 6f, 8f).row();
    }

    private void addGroup(Table list, String title, Seq<Planet> planets, float width, String emptyText){
        list.add(new Label(title)).color(Pal.accent).left().padTop(10f).padBottom(3f).padLeft(6f).row();
        Image line = new Image(Tex.whiteui);
        line.setColor(1f, 1f, 1f, 0.14f);
        list.add(line).growX().height(1f).padBottom(6f).row();
        if(planets.isEmpty()){
            list.add(hint(emptyText)).left().padLeft(8f).padBottom(6f).row();
            return;
        }

        int cols = width >= 760f ? 4 : width >= 520f ? 3 : 2;
        float cellW = Math.max(120f, (width - cols * 8f - 12f) / cols);
        Table grid = new Table();
        grid.left();
        int col = 0;
        for(Planet planet : planets){
            grid.add(planetButton(planet)).width(cellW).height(64f).pad(3f);
            if(++col >= cols){
                col = 0;
                grid.row();
            }
        }
        list.add(grid).growX().row();
    }

    private Button planetButton(Planet planet){
        Button button = new Button(Styles.flatTogglet);
        button.left();
        button.margin(6f, 8f, 6f, 8f);

        Image icon = new Image(Icon.planet);
        icon.setColor(planet.iconColor);
        button.add(icon).size(36f).padRight(8f);

        Table labels = new Table();
        labels.left();
        labels.add(new Label(planet.localizedName)).color(Color.white).left().row();
        int nodes = CustomTechTrees.draftFor(planet).nodes.length;
        labels.add(new Label("科技树：" + nodes + " 项")).color(Color.lightGray).left();
        button.add(labels).left().growX();

        button.clicked(() -> {
            hide();
            new CustomTechTreeDialog(planet).show();
        });
        return button;
    }

    private static Label hint(String text){
        Label label = new Label(text);
        label.setColor(Color.lightGray);
        label.setWrap(true);
        return label;
    }
}
