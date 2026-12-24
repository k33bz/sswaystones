/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.gui;

// Viewer page and forget rules, kept out of JavaViewerGui so they can be unit tested
public final class WaystoneViewerLogic {
    public static final int ITEMS_PER_PAGE = 9 * 5;
    // Ticks between two viewer opens by the same player
    public static final int OPEN_COOLDOWN_TICKS = 5;

    private WaystoneViewerLogic() {
    }

    public static int maxPages(int count) {
        return Math.max(Math.ceilDiv(Math.max(count, 0), ITEMS_PER_PAGE), 1);
    }

    public static int previousPage(int pageIndex, int maxPages) {
        int p = pageIndex - 1;
        return p < 0 ? maxPages - 1 : p;
    }

    public static int nextPage(int pageIndex, int maxPages) {
        int p = pageIndex + 1;
        return p >= maxPages ? 0 : p;
    }

    public static boolean canForget(boolean effectivelyGlobal, boolean ownedByViewer, boolean trackedByStorage) {
        return !effectivelyGlobal && !ownedByViewer && trackedByStorage;
    }

    // lastOpenTick is null for a player who has not opened the viewer since
    // joining. The tick counter restarts with the server, so a last open "in
    // the future" does not block
    public static boolean openAllowed(Integer lastOpenTick, int nowTick) {
        return lastOpenTick == null || nowTick < lastOpenTick || nowTick - lastOpenTick >= OPEN_COOLDOWN_TICKS;
    }

    // The lore hint skips the storage lookup
    public static boolean showForgetLore(boolean effectivelyGlobal, boolean ownedByViewer) {
        return !effectivelyGlobal && !ownedByViewer;
    }
}
