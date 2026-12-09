package com.aroplayer.tv.ui

import android.view.View

/** Kumanda odağında hafif büyüme; TV listelerinde okunabilir vurgu. */
fun View.enableTvFocus(scale: Float = 1.06f, duration: Long = 110L) {
    setOnFocusChangeListener { v, focused ->
        val s = if (focused) scale else 1f
        v.animate()
            .scaleX(s)
            .scaleY(s)
            .setDuration(duration)
            .start()
    }
}
