package com.nodeflow.vpn

import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.test.platform.app.InstrumentationRegistry
import com.nodeflow.vpn.data.*
import org.junit.Assert.*
import org.junit.Test
import java.io.FileNotFoundException

class ProfileDocumentsTest {
    @Test fun onlyTheSelectedProfileCanBeRead() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = app.contentResolver
        val node = parseNode("nodeflow://203.0.113.1|9090|51820|51821|1080|443|${"aa".repeat(32)}", "Test", newToken())
        val wg = Profile("Test", node.id, Protocol.WG, emptySet(), 2, pending = null)
        val awg = wg.copy(protocol = Protocol.AWG)
        val roots = DocumentsContract.buildRootsUri("${app.packageName}.profiles")
        fun folders() = resolver.query(roots, null, null, null, null)!!.use { it.count }
        try {
            val first = ProfileDocuments.offer(app, wg, node, false)
            assertEquals(0, folders())
            assertEquals(wg.export(node), resolver.openInputStream(first)!!.bufferedReader().use { it.readText() })
            assertThrows(FileNotFoundException::class.java) { resolver.openOutputStream(first)?.close() }
            val second = ProfileDocuments.offer(app, awg, node, true)
            assertEquals(1, folders())
            assertNotEquals(first, second)
            assertThrows(FileNotFoundException::class.java) { resolver.openInputStream(first)?.close() }
            resolver.query(second, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)!!.use {
                assertTrue(it.moveToFirst())
                assertEquals(awg.filename, it.getString(0))
            }
            assertEquals(awg.export(node), resolver.openInputStream(second)!!.bufferedReader().use { it.readText() })
            ProfileDocuments.clear(app)
            assertEquals(0, folders())
            assertThrows(FileNotFoundException::class.java) { resolver.openInputStream(second)?.close() }
        } finally {
            ProfileDocuments.clear(app)
        }
    }
}
