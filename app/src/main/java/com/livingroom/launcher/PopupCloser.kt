package com.livingroom.launcher

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent

/**
 * Closes Android's "TV Manager isn't available" message, which the vendor app sets off every 30 minutes, even over a film.
 * It hears only window changes from Android itself (see popup_closer.xml) and cannot read what other apps show.
 */
class PopupCloser : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        // ponytail: matches the English message; needs another match if the box's language is changed
        if (event.text.none { it.startsWith("TV Manager isn\u2019t available") }) return
        Log.i("PopupCloser", "Closed the TV Manager message")
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    override fun onInterrupt() = Unit
}
