/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.mixin;

import java.nio.file.Path;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.SavedDataStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

// Where the game keeps a saved-data file, for WaystoneBackup
@Mixin(SavedDataStorage.class)
public interface SavedDataStorageAccessor {
    @Invoker("getDataFile")
    Path sswaystones$getDataFile(Identifier id);
}
