package io.github.isramorantebalrog.qrreader

import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScannerTest {
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets

    @Test
    fun readsEveryTestImage() {
        val expected = JSONObject(assets.open("codes/expected.json").reader().readText())
        assertTrue(expected.length() > 0)
        val scanner = Scanner()
        val failures = expected.keys().asSequence().mapNotNull { name ->
            val bitmap = assets.open("codes/$name.png").use(BitmapFactory::decodeStream)
            val want = expected.getJSONArray(name).let { a -> List(a.length(), a::getString) }.toSet()
            val got = scanner.read(bitmap).map { it.text }.toSet()
            if (got == want) null else "$name: $got"
        }.toList()
        assertEquals(emptyList<String>(), failures)
    }
}
