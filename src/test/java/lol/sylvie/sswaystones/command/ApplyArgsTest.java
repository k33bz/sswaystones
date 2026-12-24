/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import lol.sylvie.sswaystones.gui.AccessMode;
import org.junit.jupiter.api.Test;

class ApplyArgsTest {

    @Test
    void parsesHashAndAllFields() {
        ApplyArgs a = ApplyArgs.parse("abc123 access:global hidename:true name:My Waystone");
        assertEquals("abc123", a.hash());
        assertEquals("My Waystone", a.newName().orElse(null));
        assertTrue(a.hideName().orElse(false));
        assertEquals(AccessMode.GLOBAL, a.accessMode().orElse(null));
    }

    // Names with colons

    @Test
    void nameMayContainColonsAndSpaces() {
        // "Base: north" used to be cut at the colon
        ApplyArgs a = ApplyArgs.parse("h1 access:private hidename:- name:Base: north");
        assertEquals("Base: north", a.newName().orElse(null));
        assertEquals(AccessMode.PRIVATE, a.accessMode().orElse(null));
    }

    @Test
    void nameCanEvenLookLikeKeyTokens() {
        // everything after name: is taken as is
        ApplyArgs a = ApplyArgs.parse("h1 access:team name:global:true server:yes");
        assertEquals("global:true server:yes", a.newName().orElse(null));
        assertEquals(AccessMode.TEAM, a.accessMode().orElse(null));
    }

    @Test
    void emptyNameValueIsPreserved() {
        ApplyArgs a = ApplyArgs.parse("h1 hidename:false name:");
        assertEquals("", a.newName().orElse("MISSING")); // present but empty
    }

    // "-" and missing tokens

    @Test
    void dashSentinelMeansLeaveUnchanged() {
        ApplyArgs a = ApplyArgs.parse("h1 access:- hidename:- name:-");
        assertTrue(a.newName().isEmpty(), "name:- => leave unchanged");
        assertTrue(a.hideName().isEmpty(), "hidename:- => leave unchanged");
        assertTrue(a.accessMode().isEmpty(), "access:- => no mode applied");
    }

    @Test
    void missingTokensAreEmpty() {
        ApplyArgs a = ApplyArgs.parse("justhash");
        assertEquals("justhash", a.hash());
        assertTrue(a.newName().isEmpty());
        assertTrue(a.hideName().isEmpty());
        assertTrue(a.accessMode().isEmpty());
        assertTrue(a.global().isEmpty());
    }

    @Test
    void hidenameParsesTrueFalse() {
        assertTrue(ApplyArgs.parse("h hidename:true").hideName().orElse(false));
        assertFalse(ApplyArgs.parse("h hidename:false").hideName().orElse(true));
        assertTrue(ApplyArgs.parse("h hidename:on").hideName().orElse(false));
    }

    // access: wins over the per-field flags

    @Test
    void accessWinsAndSuppressesLegacyFields() {
        ApplyArgs a = ApplyArgs.parse("h1 global:true team:true server:true access:private name:x");
        assertEquals(AccessMode.PRIVATE, a.accessMode().orElse(null));
        // the flags are dropped, not applied first
        assertTrue(a.global().isEmpty(), "global suppressed by access:");
        assertTrue(a.team().isEmpty(), "team suppressed by access:");
        assertTrue(a.server().isEmpty(), "server suppressed by access:");
    }

    @Test
    void legacyFieldsParseWhenNoAccessGiven() {
        ApplyArgs a = ApplyArgs.parse("h1 global:true team:false server:true hidename:true name:n");
        assertTrue(a.accessMode().isEmpty());
        assertTrue(a.global().orElse(false));
        assertFalse(a.team().orElse(true));
        assertTrue(a.server().orElse(false));
        assertTrue(a.hideName().orElse(false));
    }

    @Test
    void legacyDashSentinelLeavesFieldUnchanged() {
        ApplyArgs a = ApplyArgs.parse("h1 global:- team:true server:-");
        assertTrue(a.global().isEmpty());
        assertTrue(a.team().orElse(false));
        assertTrue(a.server().isEmpty());
    }

    @Test
    void whitespaceIsTolerated() {
        // the tail is trimmed once; spaces inside the name stay
        ApplyArgs a = ApplyArgs.parse("   h1    access:global    hidename:true    name:Trimmed Name  ");
        assertEquals("h1", a.hash());
        assertEquals(AccessMode.GLOBAL, a.accessMode().orElse(null));
        assertEquals("Trimmed Name", a.newName().orElse(null));
    }

    @Test
    void dialogEscapingIsUndone() {
        // the client escapes quotes and backslashes in the dialog's text field
        assertEquals("Matt's Base", ApplyArgs.parse("h1 access:private name:Matt\\'s Base").newName().orElse(null));
        assertEquals("The \"Hub\"", ApplyArgs.parse("h1 name:The \\\"Hub\\\"").newName().orElse(null));
        assertEquals("C:\\temp", ApplyArgs.parse("h1 name:C:\\\\temp").newName().orElse(null));
    }

    @Test
    void escapedPairsAreReadLeftToRight() {
        // an escaped backslash followed by an escaped quote is a backslash and
        // a quote
        assertEquals("\\'", ApplyArgs.unescape("\\\\\\'"));
    }

    @Test
    void aSavedNameSurvivesBeingSentBackUnchanged() {
        // the dialog re-sends the name on every save, escaped again each time
        String name = "Matt's \"Base\" \\o/";
        String escaped = name.replace("\\", "\\\\").replace("'", "\\'").replace("\"", "\\\"");
        assertEquals(name, ApplyArgs.parse("h1 name:" + escaped).newName().orElse(null));
    }

    @Test
    void otherBackslashesAreLeftAlone() {
        assertEquals("a\\b", ApplyArgs.unescape("a\\b"));
        assertEquals("end\\", ApplyArgs.unescape("end\\"));
    }
}
