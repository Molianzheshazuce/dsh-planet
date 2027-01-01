package dsh.planetforge;

import arc.graphics.*;
import arc.graphics.g3d.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.math.geom.*;
import arc.util.*;
import mindustry.Vars;
import mindustry.graphics.*;
import mindustry.graphics.g3d.*;
import mindustry.type.*;

/** Planet mesh with optional decorative rings. */
public class ForgePlanetMesh extends PlanetMesh{
    private static final String PLANET_VERT =
        "attribute vec4 a_position;\n" +
        "attribute vec3 a_normal;\n" +
        "attribute vec4 a_color;\n" +
        "attribute vec4 a_emissive;\n" +
        "uniform mat4 u_proj;\n" +
        "uniform mat4 u_trans;\n" +
        "uniform vec3 u_lightdir;\n" +
        "uniform vec3 u_campos;\n" +
        "uniform vec3 u_ambientColor;\n" +
        "uniform float u_emissive;\n" +
        "varying vec4 v_col;\n" +
        "const vec3 diffuse = vec3(0.01);\n" +
        "void main(){\n" +
        "    vec3 specular = vec3(0.0);\n" +
        "    vec3 lightReflect = normalize(reflect(a_normal, u_lightdir));\n" +
        "    vec3 vertexEye = normalize(u_campos - (u_trans * a_position).xyz);\n" +
        "    float albedo = 1.0 - a_color.a;\n" +
        "    float specularFactor = dot(vertexEye, lightReflect);\n" +
        "    if(specularFactor > 0.0){\n" +
        "        specular = vec3(pow(specularFactor, 40.0)) * albedo;\n" +
        "    }\n" +
        "    vec3 norc = (u_ambientColor + specular) * (diffuse + vec3(clamp((dot(a_normal, u_lightdir) + 1.0) / 2.0, 0.0, 1.0)));\n" +
        "    float night = clamp(pow(max(0.0, (1.0 - norc.r) * 1.2), 3.0), 0.0, 1.0);\n" +
        "    //Day still shows the team lights at a lower strength; the night side is brighter.\n" +
        "    float glow = clamp(a_emissive.a * u_emissive * mix(0.55, 1.25, night), 0.0, 1.0);\n" +
        "    v_col = vec4(mix(a_color.rgb, a_emissive.rgb, glow), 1.0) * vec4(mix(norc, vec3(1.0), glow), 1.0);\n" +
        "    gl_Position = u_proj * u_trans * a_position;\n" +
        "}\n";
    private static final String PLANET_FRAG =
        "varying vec4 v_col;\n" +
        "void main(){\n" +
        "    gl_FragColor = v_col;\n" +
        "}\n";

    private Mesh ringMesh;
    private Shader ringShader;
    private boolean reportedCrash;

    public ForgePlanetMesh(Planet planet){
        super(planet, MeshBuilder.buildHex(planet.generator, 6, planet.radius, 0.2f), Shaders.planet);
        try{
            //Replace the vanilla planet shader so team lights remain visible in
            //daylight (vanilla's shader blends them in on the night side only).
            shader = new GlowPlanetShader();
        }catch(Throwable t){
            arc.util.Log.err("[dsh-planet] planet glow shader failed, using vanilla shader", t);
        }

        if(planet.generator instanceof ForgePlanetGenerator gen && gen.ring){
            ringMesh = buildRingMesh(planet, gen.ringInner, gen.ringOuter, gen.ringColor, gen.ringAlpha);
            try{
                ringShader = new Shader(
                    "attribute vec4 a_position;\nattribute vec4 a_color;\n" +
                    "uniform mat4 u_proj;\nuniform mat4 u_trans;\nvarying vec4 v_col;\n" +
                    "void main(){ v_col = a_color; gl_Position = u_proj * u_trans * a_position; }",
                    "varying vec4 v_col;\nvoid main(){ gl_FragColor = v_col; }"
                );
            }catch(Throwable t){
                arc.util.Log.err("[dsh-planet] ring shader failed", t);
                ringShader = Shaders.unlit;
            }
        }
    }

    @Override
    public void preRender(PlanetParams params){
        if(shader instanceof GlowPlanetShader glow){
            glow.lightDir.set(planet.solarSystem.position).sub(planet.position).rotate(Vec3.Y, planet.getRotation()).nor();
            glow.ambientColor.set(planet.solarSystem.lightColor);
            glow.emissive = planet.generator != null && planet.generator.isEmissive();
        }
        Shaders.planet.planet = planet;
        Shaders.planet.emissive = planet.generator != null && planet.generator.isEmissive();
        Shaders.planet.lightDir.set(planet.solarSystem.position).sub(planet.position).rotate(Vec3.Y, planet.getRotation()).nor();
        Shaders.planet.ambientColor.set(planet.solarSystem.lightColor);
    }

    @Override
    public void render(PlanetParams params, Mat3D projection, Mat3D transform){
        try{
            super.render(params, projection, transform);

            if(ringMesh == null) return;

            Gl.depthMask(false);
            Gl.disable(Gl.cullFace);
            Blending.normal.apply();

            ringShader.bind();
            ringShader.setUniformMatrix4("u_proj", projection.val);
            ringShader.setUniformMatrix4("u_trans", transform.val);
            ringShader.apply();
            ringMesh.render(ringShader, Gl.triangles);

            Gl.enable(Gl.cullFace);
            Gl.depthMask(true);
        }catch(Throwable t){
            if(!reportedCrash){
                reportedCrash = true;
                PlanetForgeMod.reportCrash("星球渲染失败", t);
            }
        }
    }

    @Override
    public void dispose(){
        super.dispose();
        if(ringMesh != null){
            ringMesh.dispose();
            ringMesh = null;
        }
    }

    private Mesh buildRingMesh(Planet planet, float innerMult, float outerMult, Color color, float alpha){
        int segments = 192;
        float inner = planet.radius * innerMult;
        float outer = planet.radius * outerMult;
        Color base = color == null ? Color.valueOf("b8d8ff") : color;
        float a = Mathf.clamp(alpha, 0f, 1f);

        //Several concentric bands with different opacity read as a real ring system
        //instead of a flat translucent disc.
        float[] bands = {0f, 0.10f, 0.22f, 0.36f, 0.52f, 0.66f, 0.78f, 0.90f, 1f};
        float[] bandAlpha = {0.06f, 0.46f, 0.72f, 0.30f, 0.62f, 0.42f, 0.86f, 0.34f, 0.08f};
        int bandCount = bands.length - 1;

        float[] vertices = new float[segments * bandCount * 6 * 4];
        int offset = 0;

        for(int b = 0; b < bandCount; b++){
            float r0 = Mathf.lerp(inner, outer, bands[b]);
            float r1 = Mathf.lerp(inner, outer, bands[b + 1]);
            float aa = Mathf.clamp(bandAlpha[b] * a * 1.6f, 0f, 1f);
            Color c = new Color(base).lerp(Color.white, 0.06f * (b % 2));
            float colorBits = Tmp.c1.set(c).a(aa).toFloatBits();

            for(int i = 0; i < segments; i++){
                float angle = i / (float)segments * Mathf.PI2;
                float nextAngle = (i + 1) / (float)segments * Mathf.PI2;
                float cos = Mathf.cos(angle), sin = Mathf.sin(angle);
                float nextCos = Mathf.cos(nextAngle), nextSin = Mathf.sin(nextAngle);

                offset = ringVertex(vertices, offset, cos * r0, sin * r0, colorBits);
                offset = ringVertex(vertices, offset, cos * r1, sin * r1, colorBits);
                offset = ringVertex(vertices, offset, nextCos * r0, nextSin * r0, colorBits);

                offset = ringVertex(vertices, offset, nextCos * r0, nextSin * r0, colorBits);
                offset = ringVertex(vertices, offset, cos * r1, sin * r1, colorBits);
                offset = ringVertex(vertices, offset, nextCos * r1, nextSin * r1, colorBits);
            }
        }

        Mesh mesh = new Mesh(true, segments * bandCount * 6, 0,
            VertexAttribute.position3, VertexAttribute.color);
        mesh.setVertices(vertices);
        return mesh;
    }

    private int ringVertex(float[] array, int offset, float x, float z, float colorBits){
        //Tilt the ring slightly around X so it is not edge-on in the planet view.
        float tilt = 22f * Mathf.degRad;
        array[offset] = x;
        array[offset + 1] = z * Mathf.sin(tilt);
        array[offset + 2] = z * Mathf.cos(tilt);
        array[offset + 3] = colorBits;
        return offset + 4;
    }

    private class GlowPlanetShader extends Shader{
        final Vec3 lightDir = new Vec3();
        final Color ambientColor = new Color();
        boolean emissive = true;

        GlowPlanetShader(){
            super(PLANET_VERT, PLANET_FRAG);
        }

        @Override
        public void apply(){
            setUniformf("u_lightdir", lightDir);
            setUniformf("u_ambientColor", ambientColor.r, ambientColor.g, ambientColor.b);
            setUniformf("u_campos", Vars.renderer.planets.cam.position);
            setUniformf("u_emissive", emissive ? 1f : 0f);
        }
    }
}
