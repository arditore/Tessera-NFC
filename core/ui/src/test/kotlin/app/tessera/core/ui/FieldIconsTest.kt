package app.tessera.core.ui

import androidx.compose.ui.graphics.vector.PathParser
import app.tessera.core.ui.icon.FieldIcons
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldIconsTest {
    @Test
    fun everyIconPathParses() {
        for ((name, path) in FieldIcons.all) {
            val nodes = PathParser().parsePathString(path).toNodes()
            assertTrue("$name has no path nodes", nodes.size > 2)
        }
    }
}
