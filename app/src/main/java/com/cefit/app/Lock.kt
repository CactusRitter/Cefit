package com.cefit.app

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Whether the phone's lock was given to look at Cefit. A short time out of it (the camera, the browser) does not ask again. */
class Lock(private val now: () -> Long = SystemClock::elapsedRealtime) {
    private val _open = MutableStateFlow(false)
    val open: StateFlow<Boolean> = _open
    private var left: Long? = null

    fun opened() { _open.value = true }
    fun left() { left = now() }
    fun back() { if (left?.let { now() - it >= AWAY } == true) _open.value = false; left = null }

    private companion object { const val AWAY = 60_000L }
}
