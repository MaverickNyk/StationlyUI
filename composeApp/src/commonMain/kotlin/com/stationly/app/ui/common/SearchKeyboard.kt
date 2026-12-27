package com.stationly.app.ui.common

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController

/**
 * The keyboard and search fields, the same everywhere (owner, 2026-12-24: a
 * search field low on a page had its results hidden under the keyboard, "a
 * common bad pattern that can happen anywhere"). A search field rises to the
 * top while it is in use; dragging its results, or the keyboard's own Search
 * key, puts the keyboard away.
 */
class SearchKeyboard internal constructor(
    private val keyboard: SoftwareKeyboardController?,
    private val focus: FocusManager,
) {
    /** Put the keyboard away and drop focus: both, or the caret keeps blinking and the next tap reopens it. */
    fun dismiss() {
        keyboard?.hide()
        focus.clearFocus()
    }

    /** For a list of results: a drag by the user puts the keyboard away, as every native list does. */
    val dismissOnDrag: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.UserInput && available.y != 0f) dismiss()
            return Offset.Zero
        }
    }
}

@Composable
fun rememberSearchKeyboard(): SearchKeyboard {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    return remember(keyboard, focus) { SearchKeyboard(keyboard, focus) }
}

/** Whether the keyboard is on screen now. */
@Composable
fun keyboardUp(): Boolean = WindowInsets.ime.getBottom(LocalDensity.current) > 0
