package com.example.myapplication.ui.settings

import com.example.myapplication.data.local.DevPreferencesKeys
import com.example.myapplication.ui.shared.theme.LightPalette
import org.junit.Assert.assertTrue
import org.junit.Test

/** Новый интерфейс и анимация «назад» влиты в основу: флагов больше нет, старые ключи стираются. */
class UiModeFlagTest {

    @Test
    fun modern_ui_and_extera_back_are_always_on() {
        assertTrue(SettingsUiState().modernUi)
        assertTrue(SettingsUiState().devExteraBack)
    }

    /** Прежний «Новый дизайн» постоянный, а второй, занявший его переключатель, никому не включается сам. */
    @Test
    fun first_redesign_is_permanent_and_the_next_one_is_opt_in() {
        val retired = DevPreferencesKeys.RETIRED_UI_FLAGS.map { it.name }
        assertTrue(LightPalette.warm)
        assertTrue("dev_new_design" in retired)
        assertTrue(DevPreferencesKeys.NEXT_DESIGN.name !in retired)
        assertTrue(!SettingsUiState().devNextDesign)
    }

    @Test
    fun retired_keys_include_the_merged_flags_once() {
        val names = DevPreferencesKeys.RETIRED_UI_FLAGS.map { it.name }
        assertTrue("dev_legacy_ui" in names)
        assertTrue("dev_extera_back" in names)
        // Без повторов: каждый удалённый ключ в списке один раз.
        assertTrue(names.toSet().size == names.size)
    }
}
