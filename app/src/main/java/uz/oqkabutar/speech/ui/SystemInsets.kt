// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.ui

import android.os.Build
import android.view.View
import android.view.WindowInsets

/**
 * Edge-to-edge (mandatory for targetSdk 36): adds the system bar / cutout insets to the view's own padding, so the
 * layout padding is kept (`fitsSystemWindows` would replace it). With [includeIme] the content also stays above the
 * on-screen keyboard, because `adjustResize` no longer shrinks an edge-to-edge window.
 */
object SystemInsets {
    fun apply(root: View, includeIme: Boolean) {
        val left = root.paddingLeft
        val top = root.paddingTop
        val right = root.paddingRight
        val bottom = root.paddingBottom
        root.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                var types = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                if (includeIme) types = types or WindowInsets.Type.ime()
                val i = insets.getInsets(types)
                view.setPadding(left + i.left, top + i.top, right + i.right, bottom + i.bottom)
                WindowInsets.CONSUMED
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(
                    left + insets.systemWindowInsetLeft,
                    top + insets.systemWindowInsetTop,
                    right + insets.systemWindowInsetRight,
                    bottom + insets.systemWindowInsetBottom,
                )
                @Suppress("DEPRECATION")
                insets.consumeSystemWindowInsets()
            }
        }
    }
}
