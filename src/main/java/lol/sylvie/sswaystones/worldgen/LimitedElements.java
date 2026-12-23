/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.worldgen;

import lol.sylvie.sswaystones.Waystones;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;

/**
 * One waystone per village when Lithostitched is installed.
 * <p>
 * Lithostitched (a library Terralith and others depend on) swaps the game's
 * jigsaw assembler for its own, so {@code JigsawPlacerMixin}, which caps
 * waystones in the vanilla assembler, never runs. Its assembler has the cap
 * built in: an element wrapped with a maximum count and a group name is placed
 * at most that often per structure. Every shrine shares one group, so a village
 * holds one at most.
 * <p>
 * Reached by reflection so the mod needs no Lithostitched at build time or at
 * run time.
 */
public final class LimitedElements {
    private LimitedElements() {
    }

    private static final String API = "dev.worldgen.lithostitched.api.worldgen.poolelement.DelegatingElementBuilder";
    private static final String CONFIG = "dev.worldgen.lithostitched.worldgen.poolelement.DelegatingConfig";
    private static final String ELEMENT = "dev.worldgen.lithostitched.worldgen.poolelement.DelegatingPoolElement";
    private static boolean warned = false;

    /**
     * {@code element} limited to one per structure, or {@code element} itself
     * without Lithostitched.
     */
    public static StructurePoolElement onePerStructure(StructurePoolElement element) {
        if (!FabricLoader.getInstance().isModLoaded("lithostitched")) {
            return element;
        }
        try {
            Class<?> api = Class.forName(API);
            Object builder = api.getMethod("create", StructurePoolElement.class).invoke(null, element);
            builder = api.getMethod("limitedCount", int.class).invoke(builder, 1);
            builder = api.getMethod("named", Identifier.class).invoke(builder, Waystones.id("village_waystone"));
            Object config = api.getMethod("build").invoke(builder);
            return (StructurePoolElement) Class.forName(ELEMENT).getConstructor(Class.forName(CONFIG))
                    .newInstance(config);
        } catch (ReflectiveOperationException | RuntimeException e) {
            if (!warned) {
                warned = true;
                Waystones.LOGGER.warn(
                        "Lithostitched is installed but its element limit could not be used; villages may hold more than one waystone",
                        e);
            }
            return element;
        }
    }
}
