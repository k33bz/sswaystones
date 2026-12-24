/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.worldgen;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lol.sylvie.sswaystones.util.WaystoneNames;

/**
 * Waystones that worldgen puts in a landmark: a tower, a stone circle, a shrine
 * out in the wild.
 * <p>
 * The structure template marks the waystone's block entity with
 * {@code landmark:"<kind>"}. Nobody placed that block, so it has no owner; when
 * a player first uses it the kind decides the name and the icon it is
 * registered with. A data pack can mark its own templates the same way: a kind
 * this table does not know still makes a landmark, with a plain name.
 * <p>
 * Pure string logic, no Minecraft types, so it is unit tested.
 */
public final class Landmarks {
    private Landmarks() {
    }

    /**
     * @param namePattern
     *            the waystone name, with {@code %s} for the generated word
     * @param icon
     *            an item id, or empty for the server-owned marker
     */
    public record Kind(String id, String namePattern, String icon) {
        /**
         * The name for a landmark of this kind. One too long for a waystone falls back
         * to the generated word alone, never a cut-off suffix.
         */
        public String nameFor(String generated) {
            String named = namePattern.formatted(generated);
            return named.length() <= WaystoneNames.MAX_LENGTH ? named : generated;
        }
    }

    public static final Kind GENERIC = new Kind("", "%s", "");

    public static final List<Kind> KINDS = List.of(new Kind("wayside_shrine", "%s Shrine", "minecraft:lantern"),
            new Kind("stone_circle", "%s Stones", "minecraft:mossy_stone_bricks"),
            new Kind("wizard_tower", "%s Tower", "minecraft:amethyst_shard"),
            new Kind("ruined_tower", "%s Ruin", "minecraft:cracked_deepslate_bricks"),
            new Kind("lighthouse", "%s Light", "minecraft:sea_lantern"),
            new Kind("nether_outpost", "%s Outpost", "minecraft:gilded_blackstone"),
            new Kind("end_obelisk", "%s Obelisk", "minecraft:end_rod"),
            new Kind("mangrove_shrine", "%s Landing", "minecraft:mud_bricks"),
            new Kind("pale_shrine", "%s Hollow", "minecraft:resin_bricks"),
            new Kind("badlands_arch", "%s Arch", "minecraft:red_sandstone"),
            new Kind("ocean_rock", "%s Rock", "minecraft:prismarine_bricks"),
            new Kind("summit_cairn", "%s Cairn", "minecraft:tuff_bricks"));

    private static final Map<String, Kind> BY_ID = KINDS.stream()
            .collect(Collectors.toUnmodifiableMap(Kind::id, Function.identity()));

    /** Whether a block entity's marker names a landmark at all. */
    public static boolean isLandmark(String marker) {
        return marker != null && !marker.isBlank();
    }

    /** The kind for a marker; an unknown one gets the generic kind. */
    public static Kind of(String marker) {
        if (marker == null)
            return GENERIC;
        return BY_ID.getOrDefault(marker.trim(), GENERIC);
    }
}
