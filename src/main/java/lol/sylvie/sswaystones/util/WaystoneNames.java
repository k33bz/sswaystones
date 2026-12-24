/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.util;

// Cleans waystone names. Kept free of Minecraft types so it can be unit tested
public final class WaystoneNames {
    public static final int MAX_LENGTH = 32;
    public static final String FALLBACK = "Waystone";
    private static final char SECTION_SIGN = '§';
    private static final int ZERO_WIDTH_NON_JOINER = 0x200C;
    private static final int ZERO_WIDTH_JOINER = 0x200D;
    // Hangul fillers and the blank braille pattern: letters and symbols by
    // category, but they draw nothing
    private static final String INVISIBLE_LETTERS = "\u115F\u1160\u3164\uFFA0\u2800";

    private WaystoneNames() {
    }

    /**
     * Drops legacy formatting codes, control characters and invisible format
     * characters, trims the ends, then caps the length.
     *
     * <p>
     * The Java anvil and dialog inputs already refuse '§', but Bedrock forms and
     * {@code /waystonesettings apply} pass text through untouched, so a name could
     * carry colour codes, obfuscation or line breaks into everyone's viewer and the
     * floating name hologram. Every name is cleaned here, including names loaded
     * from older saves.
     */
    public static String sanitize(String name) {
        if (name == null)
            return "";
        StringBuilder out = new StringBuilder(Math.min(name.length(), MAX_LENGTH));
        int i = 0;
        while (i < name.length()) {
            int cp = name.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == SECTION_SIGN) {
                // the code character that follows the sign goes too
                if (i < name.length())
                    i += Character.charCount(name.codePointAt(i));
                continue;
            }
            if (isDropped(cp))
                continue;
            if (out.length() + Character.charCount(cp) > MAX_LENGTH)
                break;
            out.appendCodePoint(cp);
        }
        return out.toString().strip();
    }

    // Control characters, line and paragraph separators, halves of a broken
    // surrogate pair, and invisible format characters: zero-width spaces and
    // the bidirectional overrides that reorder the text around a name in
    // everyone's viewer and in /sswaystones list. The two joiners stay, some
    // scripts need them to spell words
    private static boolean isDropped(int cp) {
        if (cp == ZERO_WIDTH_NON_JOINER || cp == ZERO_WIDTH_JOINER)
            return false;
        return switch (Character.getType(cp)) {
            case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
                    Character.SURROGATE ->
                true;
            default -> false;
        };
    }

    // A name nobody can see: empty, or only spaces, joiners and the blank
    // letters some scripts have. setWaystoneName keeps the old name instead
    public static boolean isBlank(String name) {
        if (name == null)
            return true;
        return name.codePoints().allMatch(cp -> Character.isWhitespace(cp) || Character.isSpaceChar(cp)
                || cp == ZERO_WIDTH_NON_JOINER || cp == ZERO_WIDTH_JOINER || INVISIBLE_LETTERS.indexOf(cp) >= 0);
    }
}
