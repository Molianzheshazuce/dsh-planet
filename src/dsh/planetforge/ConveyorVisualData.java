package dsh.planetforge;

/**
 * Texture animation for a custom conveyor.
 * baseTexture is an optional static underlay; moveTexture is an optional
 * animated frame sheet drawn above it.
 */
public class ConveyorVisualData{
    public static final int ROWS = 7;
    public static final int MAX_FRAMES = 16;

    public String baseTexture = "";
    public String moveTexture = "";
    public int moveFrames = 1;
    public int moveColumns = 1;
    public float moveFps = 8f;
    public float baseOffsetX, baseOffsetY, baseScale = 1f;
    public float moveOffsetX, moveOffsetY, moveScale = 1f;
    /** Per-connection-pattern frame textures: [row 0..6][frame 0..15]. */
    public String[][] tiles = new String[ROWS][MAX_FRAMES];
    public int frames = 4;
    public float fps = 8f;
    public float tileOffsetX, tileOffsetY, tileScale = 1f;
    /** Stacked-conveyor state textures (move / load / unload / edge). */
    public String stackMoveTexture = "";
    public String stackLoadTexture = "";
    public String stackUnloadTexture = "";
    public String stackEdgeTexture = "";

    public boolean hasAnyTexture(){
        return (baseTexture != null && !baseTexture.isEmpty())
            || (moveTexture != null && !moveTexture.isEmpty())
            || hasTiles();
    }

    public boolean hasTiles(){
        if(tiles == null) return false;
        for(String[] row : tiles){
            if(row == null) continue;
            for(String file : row) if(file != null && !file.isEmpty()) return true;
        }
        return false;
    }

    public boolean hasStackTextures(){
        return (stackMoveTexture != null && !stackMoveTexture.isEmpty())
            || (stackLoadTexture != null && !stackLoadTexture.isEmpty())
            || (stackUnloadTexture != null && !stackUnloadTexture.isEmpty())
            || (stackEdgeTexture != null && !stackEdgeTexture.isEmpty());
    }

    public String tile(int row, int frame){
        if(tiles == null || row < 0 || row >= tiles.length) return "";
        String[] line = tiles[row];
        if(line == null || frame < 0 || frame >= line.length) return "";
        return line[frame] == null ? "" : line[frame];
    }

    public void setTile(int row, int frame, String file){
        if(tiles == null) tiles = new String[ROWS][MAX_FRAMES];
        if(row < 0 || row >= tiles.length) return;
        if(tiles[row] == null) tiles[row] = new String[MAX_FRAMES];
        if(frame < 0 || frame >= tiles[row].length) return;
        tiles[row][frame] = file == null ? "" : file;
    }

    public ConveyorVisualData copy(){
        ConveyorVisualData out = new ConveyorVisualData();
        out.baseTexture = baseTexture;
        out.moveTexture = moveTexture;
        out.moveFrames = moveFrames;
        out.moveColumns = moveColumns;
        out.moveFps = moveFps;
        out.baseOffsetX = baseOffsetX;
        out.baseOffsetY = baseOffsetY;
        out.baseScale = baseScale;
        out.moveOffsetX = moveOffsetX;
        out.moveOffsetY = moveOffsetY;
        out.moveScale = moveScale;
        out.frames = frames;
        out.fps = fps;
        out.tileOffsetX = tileOffsetX;
        out.tileOffsetY = tileOffsetY;
        out.tileScale = tileScale;
        out.stackMoveTexture = stackMoveTexture;
        out.stackLoadTexture = stackLoadTexture;
        out.stackUnloadTexture = stackUnloadTexture;
        out.stackEdgeTexture = stackEdgeTexture;
        out.tiles = new String[ROWS][MAX_FRAMES];
        if(tiles != null){
            for(int r = 0; r < Math.min(ROWS, tiles.length); r++){
                if(tiles[r] != null){
                    System.arraycopy(tiles[r], 0, out.tiles[r], 0,
                        Math.min(MAX_FRAMES, tiles[r].length));
                }
            }
        }
        return out;
    }
}
