package com.dataespresso.squarechess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebsiteUpdateTest {
    @Test fun readsTheWebsitesLatestJson() {
        val json = """{"version": "1.10.0", "versionCode": 22, "file": "square-chess-1.10.0.apk", "desktop": {"version": "1.9.0"}}"""
        assertEquals(WebsiteRelease("1.10.0", 22), parseWebsiteRelease(json))
    }

    @Test fun somethingElseIsNoRelease() {
        assertNull(parseWebsiteRelease("<html>Not found</html>"))
        assertNull(parseWebsiteRelease("""{"version": "1.10.0"}"""))
    }
}
