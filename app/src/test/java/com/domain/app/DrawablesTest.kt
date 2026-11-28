package com.domain.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** aapt2 garbles a string over 32,767 characters, and the app crashes drawing it (2.53). */
class DrawablesTest {
    @Test
    fun pathDataFitsAapt() {
        val drawables = File("src/main/res/drawable").listFiles().orEmpty().filter { it.extension == "xml" }
        assertTrue(drawables.isNotEmpty())
        for (file in drawables) {
            for (path in Regex("pathData=\"([^\"]*)\"").findAll(file.readText())) {
                val length = path.groupValues[1].length
                assertTrue("${file.name}: pathData is $length characters", length <= 32_767)
            }
        }
    }
}
