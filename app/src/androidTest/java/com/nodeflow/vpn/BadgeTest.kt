package com.nodeflow.vpn

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.nodeflow.vpn.data.LocalStore
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class BadgeTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun createRenameAndRemoveBeforeEnrollment() {
        val store = LocalStore(ui.activity)
        assumeTrue(store.read().let { it.nodes.isEmpty() && it.badges.isEmpty() })
        fun await(text: String) = ui.waitUntil(8_000) {
            ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        await("Бейджи")
        ui.onNode(hasText("Бейджи") and hasClickAction()).performClick()
        ui.onNodeWithText("Создать бейдж").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("Дом")
        ui.onNodeWithContentDescription("Мятный").performClick()
        ui.onAllNodesWithText("Создать бейдж").onLast().performClick()
        await("Конфигов · 0")
        val badge = store.read().badges.single()
        assertEquals(1, badge.color)
        ui.onNodeWithContentDescription("Действия · Дом").performClick()
        ui.onNodeWithText("Изменить").performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("Семья")
        ui.onNodeWithText("Сохранить").performClick()
        ui.waitUntil(5_000) { store.read().badges.single().name == "Семья" }
        assertEquals(badge.id, store.read().badges.single().id)
        val file = File(ui.activity.noBackupFilesDir, "library.v1")
        assertFalse(file.readBytes().decodeToString().contains("Семья"))
        ui.activityRule.scenario.recreate()
        await("Бейджи")
        ui.onNode(hasText("Бейджи") and hasClickAction()).performClick()
        ui.onNodeWithText("Семья").assertIsDisplayed()
        ui.onNodeWithContentDescription("Действия · Семья").performClick()
        ui.onNodeWithText("Удалить").performClick()
        ui.onNodeWithText("Удалить").performClick()
        ui.waitUntil(5_000) { store.read().badges.isEmpty() }
        ui.onNodeWithText("Создать бейдж").assertIsDisplayed()
    }
}
