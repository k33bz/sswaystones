/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import lol.sylvie.sswaystones.storage.WaystoneRecord.AccessSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// The store is saved only when something reports a change, so every setter has
// to report
class StorageChangesTest {
    private final AtomicInteger changes = new AtomicInteger();

    @BeforeEach
    void listen() {
        StorageChanges.listen(changes::incrementAndGet);
    }

    @AfterEach
    void stopListening() {
        StorageChanges.listen(null);
    }

    @Test
    void everyAccessSetterReports() {
        AccessSettings a = new AccessSettings(false, false, "");
        a.setGlobal(true);
        a.setServerOwned(true);
        a.setTeam("red");
        a.setNameHidden(true);
        assertEquals(4, changes.get());
    }

    @Test
    void discoveringAndForgettingReport() {
        PlayerData data = new PlayerData();
        data.discover("A");
        data.forget("A");
        assertEquals(2, changes.get());
    }

    @Test
    void nothingToSaveWhenNothingChanged() {
        PlayerData data = new PlayerData(List.of("A"));
        data.discover("A"); // already known
        data.forget("B"); // never known
        data.hasDiscovered("A");
        data.getDiscoveredWaystones();
        assertEquals(0, changes.get());
    }

    @Test
    void markingWithNoStoreLoadedIsHarmless() {
        StorageChanges.listen(null);
        StorageChanges.mark();
        assertEquals(0, changes.get());
    }
}
