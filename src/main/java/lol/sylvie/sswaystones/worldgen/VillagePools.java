/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.worldgen;

/**
 * Which village pools of other mods get a waystone shrine, and which shrine.
 * Pure string logic, no Minecraft types, so it is unit tested.
 */
public final class VillagePools {
    private VillagePools() {
    }

    /** Towns and Towers keeps its pools under this namespace. */
    public static final String TOWNS_AND_TOWERS = "kaisyn";
    public static final String TERRALITH = "terralith";

    /**
     * The shrine for a pool of another mod, as a template path under this mod's
     * namespace, or null if the pool is not a village dead-end pool we know how to
     * join.
     * <p>
     * Towns and Towers dead ends attach by {@code minecraft:street} like vanilla
     * ones; Terralith's attach by {@code minecraft:road}. Both get a dead-end copy
     * of the shrine, whose own connectors lead nowhere, so a shrine never grows
     * vanilla streets out of a modded village.
     */
    public static String shrineFor(String namespace, String path) {
        if (TOWNS_AND_TOWERS.equals(namespace) && path.startsWith("village/") && path.endsWith("/terminators")) {
            return "village/street_end/" + style(path) + "/waystone";
        }
        if (TERRALITH.equals(namespace) && path.equals("village/fortified/terminators")) {
            return "village/road_end/plains/waystone";
        }
        if (TERRALITH.equals(namespace) && path.equals("village/desert/terminators")) {
            return "village/road_end/desert/waystone";
        }
        return null;
    }

    /**
     * How often the shrine is offered in that pool. Terralith weights each of its
     * four dead ends 4, the others weight theirs 1; the shrine matches one of them.
     */
    public static int weightFor(String namespace) {
        return TERRALITH.equals(namespace) ? 4 : 1;
    }

    /** The shrine style that suits a village type named in a pool path. */
    static String style(String path) {
        if (path.contains("desert") || path.contains("badlands")) {
            return "desert";
        }
        if (path.contains("snowy") || path.contains("grove")) {
            return "snowy";
        }
        if (path.contains("taiga")) {
            return "taiga";
        }
        if (path.contains("savanna")) {
            return "savanna";
        }
        return "plains";
    }
}
