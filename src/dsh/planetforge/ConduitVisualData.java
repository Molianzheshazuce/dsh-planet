package dsh.planetforge;

/** Per-connection shell textures for a custom fluid conduit. */
public class ConduitVisualData{
    public static final int ROWS = 5;

    /** Indexed by Conduit tiling pattern 0..4. */
    public String[] topTextures = new String[ROWS];
    public String[] bottomTextures = new String[ROWS];
    /** End cap drawn when the conduit faces a non-liquid block. */
    public String capTexture = "";

    public ConduitVisualData copy(){
        ConduitVisualData out = new ConduitVisualData();
        for(int i = 0; i < ROWS; i++){
            out.topTextures[i] = topTextures == null || i >= topTextures.length ? "" : topTextures[i];
            out.bottomTextures[i] = bottomTextures == null || i >= bottomTextures.length ? "" : bottomTextures[i];
        }
        out.capTexture = capTexture;
        return out;
    }
}
