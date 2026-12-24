/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import lol.sylvie.sswaystones.Waystones;
import lol.sylvie.sswaystones.mixin.SavedDataStorageAccessor;
import net.minecraft.server.MinecraftServer;

// The game writes saved data straight onto its file, and a file it cannot read
// is replaced by an empty store at the next save. Who owns a waystone exists
// nowhere else, so a server killed in the middle of a save could lose every
// waystone for good. Each start that loads waystone data keeps a copy of the
// file it loaded from, and a start that loads nothing while such a copy exists
// says so
public final class WaystoneBackup {
    private WaystoneBackup() {
    }

    public static void onServerStarted(MinecraftServer server) {
        try {
            WaystoneStorage storage = WaystoneStorage.getServerState(server);
            Path file = ((SavedDataStorageAccessor) server.getDataStorage())
                    .sswaystones$getDataFile(WaystoneStorage.id());
            Path backup = file.resolveSibling(file.getFileName() + ".bak");

            boolean loadedNothing = storage.getWaystones().isEmpty() && storage.getPlayers().isEmpty();
            if (!loadedNothing) {
                // Nothing has been saved yet this run, so the file is still the
                // one that was just read
                if (Files.exists(file))
                    Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
            } else if (Files.exists(backup)) {
                Waystones.LOGGER.error(
                        "No waystone data was loaded, but a copy from the last good start exists at {}. If waystones "
                                + "are missing, stop the server and copy it over {}. Delete the copy if the data was "
                                + "cleared on purpose.",
                        backup, file);
            }
        } catch (IOException | RuntimeException e) {
            Waystones.LOGGER.warn("Could not back up the waystone data", e);
        }
    }
}
