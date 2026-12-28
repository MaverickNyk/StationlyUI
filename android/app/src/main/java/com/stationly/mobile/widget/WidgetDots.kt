package com.stationly.mobile.widget

import android.content.Context
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import androidx.core.content.ContextCompat
import com.stationly.mobile.R

/**
 * A widget's page dots, as one coloured text: the page showing in the board's
 * amber, the others faint. The same look as the app's `BoardPageDots` (home
 * board, screensaver) and the iPhone widget's dots.
 */
internal object WidgetDots {
    /** More pages than this show "2/9" instead: a long row of dots says less. */
    const val MOST = 8
    /** The dots' size against the page bar's count text. */
    const val SCALE = 0.62f
    private const val DOT = "\u25CF"
    private const val GAP = "\u2009"

    fun of(context: Context, page: Int, count: Int): CharSequence {
        val lit = ContextCompat.getColor(context, R.color.tfl_amber)
        val dim = (lit and 0x00FFFFFF) or (0x4D shl 24) // 30%
        val out = SpannableStringBuilder()
        for (i in 0 until count) {
            if (i > 0) out.append(GAP)
            val start = out.length
            out.append(DOT)
            out.setSpan(ForegroundColorSpan(if (i == page) lit else dim), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return out
    }
}
