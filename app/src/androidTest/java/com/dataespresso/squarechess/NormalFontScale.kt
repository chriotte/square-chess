package com.dataespresso.squarechess

import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.ExternalResource

/**
 * For tests that read the puzzle header or measure the board: they expect the default text size.
 * With large text the header leaves out its second line ("Rated · 1100") to keep the board big,
 * which is right for the player but not what these tests check. The phone's own text size is set
 * to 1.0 for the test and put back afterwards.
 */
class NormalFontScale : ExternalResource() {
    private var before: String? = null

    private fun shell(command: String): String {
        val fd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().use { it.readText() }.trim()
    }

    override fun before() {
        before = shell("settings get system font_scale")
        if (before != "1.0") { shell("settings put system font_scale 1.0"); SystemClock.sleep(500) }
    }

    override fun after() {
        before?.takeIf { it != "1.0" && it != "null" && it.isNotBlank() }?.let { shell("settings put system font_scale $it") }
    }
}
