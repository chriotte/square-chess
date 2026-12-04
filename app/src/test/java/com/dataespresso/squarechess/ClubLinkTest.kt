package com.dataespresso.squarechess

import org.junit.Assert.*
import org.junit.Test

class ClubLinkTest {
    @Test fun keptAcrossRestartsAndOnlyForWebLinks() {
        val link = ClubLink("Juniors", "Riverside Chess Club", 1, "https://squarechess.org/groups/#/my")
        assertEquals(link, ClubLink.fromJson(link.toJson()))
        assertEquals(ClubLink("Square Chess", null, 2, "https://squarechess.org/clubs/?c=square-chess"),
            ClubLink.fromJson(ClubLink("Square Chess", null, 2, "https://squarechess.org/clubs/?c=square-chess").toJson()))
        // Nothing stored, or a link that is not a web page: no tile.
        assertNull(ClubLink.fromJson(null))
        assertNull(ClubLink.fromJson(ClubLink("X", null, 1, "javascript:alert(1)").toJson()))
    }
}
