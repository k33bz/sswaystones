/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.storage;

// Waystone data is saved when it changes, not whenever it is read. Every setter
// on a record, on its access settings and on a player's discovered list reports
// here, and the loaded store marks itself dirty. No Minecraft imports, so the
// model classes stay unit testable.
public final class StorageChanges {
    private static final Runnable NONE = () -> {
    };
    private static volatile Runnable listener = NONE;

    private StorageChanges() {
    }

    public static void listen(Runnable onChange) {
        listener = onChange == null ? NONE : onChange;
    }

    public static void mark() {
        listener.run();
    }
}
