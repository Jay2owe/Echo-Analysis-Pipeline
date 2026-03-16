package echo.pipeline.echo;

/**
 * Classification of an Echo Revolutions dataset based on its tile grid
 * and z-stack dimensions.
 *
 * <ul>
 *   <li>{@link #IMAGE} -- single-tile, single z-plane</li>
 *   <li>{@link #TILE} -- multi-tile mosaic, single z-plane</li>
 *   <li>{@link #IMAGE_STACK} -- single-tile z-stack</li>
 *   <li>{@link #TILE_STACK} -- multi-tile mosaic z-stack</li>
 * </ul>
 */
public enum DatasetType {

    /** Single field-of-view, single z-plane. */
    IMAGE,

    /** Tiled mosaic (multiple rows/columns), single z-plane. */
    TILE,

    /** Single field-of-view with z-stack. */
    IMAGE_STACK,

    /** Tiled mosaic with z-stack. */
    TILE_STACK;

    /**
     * Classify a dataset based on tiling and z-stack properties.
     *
     * @param tiled    true if the grid has more than 1 row or more than 1 column
     * @param zStacked true if the z-stack range spans more than one plane
     * @return the appropriate DatasetType
     */
    public static DatasetType classify(boolean tiled, boolean zStacked) {
        if (tiled && zStacked) return TILE_STACK;
        if (tiled)             return TILE;
        if (zStacked)          return IMAGE_STACK;
        return IMAGE;
    }
}
