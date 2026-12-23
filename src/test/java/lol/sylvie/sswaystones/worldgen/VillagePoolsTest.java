/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class VillagePoolsTest {
    @Test
    void townsAndTowersDeadEndsGetAStreetShrineInTheVillagesStyle() {
        assertEquals("village/street_end/plains/waystone",
                VillagePools.shrineFor("kaisyn", "village/swamp_boat/terminators"));
        assertEquals("village/street_end/desert/waystone",
                VillagePools.shrineFor("kaisyn", "village/badlands_pueblo/terminators"));
        assertEquals("village/street_end/taiga/waystone",
                VillagePools.shrineFor("kaisyn", "village/old_growth_taiga_polish/terminators"));
        assertEquals("village/street_end/snowy/waystone",
                VillagePools.shrineFor("kaisyn", "village/snowy_taiga_viking/terminators"));
        assertEquals("village/street_end/plains/waystone",
                VillagePools.shrineFor("kaisyn", "village/exclusives/mediterranean/terminators"));
    }

    @Test
    void terralithDeadEndsGetARoadShrine() {
        assertEquals("village/road_end/plains/waystone",
                VillagePools.shrineFor("terralith", "village/fortified/terminators"));
        assertEquals("village/road_end/desert/waystone",
                VillagePools.shrineFor("terralith", "village/desert/terminators"));
        assertEquals(4, VillagePools.weightFor("terralith"));
        assertEquals(1, VillagePools.weightFor("kaisyn"));
    }

    @Test
    void otherPoolsAreLeftAlone() {
        assertNull(VillagePools.shrineFor("kaisyn", "village/swamp_boat/streets"));
        assertNull(VillagePools.shrineFor("kaisyn", "village/swamp_boat/houses"));
        assertNull(VillagePools.shrineFor("terralith", "village/fortified/roads"));
        assertNull(VillagePools.shrineFor("minecraft", "village/plains/terminators"));
        assertNull(VillagePools.shrineFor("someone", "village/x/terminators"));
    }
}
