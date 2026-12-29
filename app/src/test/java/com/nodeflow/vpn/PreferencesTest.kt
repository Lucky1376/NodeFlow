package com.nodeflow.vpn

import com.nodeflow.vpn.data.*
import com.nodeflow.vpn.ui.hues
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class PreferencesTest {
    @Test fun existingLibrariesKeepPaletteAndDefaults() {
        val old = Json.decodeFromString<Library>("""{"badges":[{"name":"Дом","color":1,"id":"12"}]}""")
        assertEquals(Preferences(), old.preferences)
        assertEquals(1, old.badges.single().color)
        assertTrue(old.palette.isEmpty())
        assertEquals(PALETTE_SIZE, hues.size)
        assertEquals("Мятный", hues[1])
        assertThrows(IllegalArgumentException::class.java) { old.preset(1, true) }
        assertThrows(IllegalArgumentException::class.java) { old.saveBadge(null, "Кафе", PALETTE_SIZE) }
    }

    @Test fun presetsAreIndependentAndMergeByValue() {
        val custom = 0xffc3127b.toInt()
        val local = Library().preset(custom, true).preset(custom, true)
            .saveBadge(null, "Дом", custom).saveBadge(null, "Мои", custom)
        val removed = local.preset(custom, false)
        assertTrue(removed.palette.isEmpty())
        assertTrue(removed.badges.all { it.color == custom })
        val preferences = Preferences(AppTheme.LIGHT, dynamic = false, haptics = false)
        val incoming = local.preset(-1, true).copy(preferences = preferences)
        val merged = local.merge(incoming).library
        assertEquals(Preferences(), merged.preferences)
        assertEquals(listOf(custom, -1), merged.palette)
        assertEquals(2, merged.badges.size)
        val pass = newToken().toCharArray()
        assertEquals(incoming, Backup.open(Backup.seal(incoming, pass).inputStream(), pass))
    }

    @Test fun releaseCheckUsesNumbersAndIgnoresBranchesAndDrafts() {
        val releases = """[
            {"tag_name":"v0.0.9","draft":false,"prerelease":false},
            {"tag_name":"v0.0.10","draft":false,"prerelease":false,"assets":[{"name":"NodeFlow.apk"}]},
            {"tag_name":"v2.0.0","draft":true,"prerelease":false},
            {"tag_name":"v1.0.0","draft":false,"prerelease":true},
            {"tag_name":"v4.0.0/../test","draft":false,"prerelease":false}
        ]"""
        assertNull(latestRelease("[]"))
        val latest = checkNotNull(latestRelease(releases))
        assertEquals("https://github.com/Lucky1376/NodeFlow/releases/tag/v0.0.10", latest.page)
        assertTrue(latest.newerThan("0.0.9"))
        assertTrue(latest.hasApk)
        assertFalse(latest.newerThan("0.0.10"))
        assertFalse(latest.newerThan("0.1.0"))
    }
}
