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
            // The element class is not part of the API and has moved between versions
            // (worldgen.poolelement in 1.x, impl.worldgen.poolelement in 2.x). It sits
            // beside the config the builder returns.
            Class<?> configType = config.getClass();
            Class<?> elementType = Class.forName(configType.getPackageName() + ".DelegatingPoolElement", true,
                    configType.getClassLoader());
            return (StructurePoolElement) elementType.getConstructor(configType).newInstance(config);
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
