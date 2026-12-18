package com.example.core

import android.os.Looper
import android.os.MessageQueue
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Suspends until the host lifecycle is resumed, the view is attached, laid out,
 * and has window focus (bounded by a short fallback timeout), the next frame has
 * been scheduled, and the main looper drains its pending message queue.
 *
 * Keeps heavy startup or resume work (such as CameraX binding or Credential Manager
 * IPC) from contending with an active WindowManager SurfaceSyncGroup transaction.
 */
internal suspend fun awaitWindowSettled(
    view: View,
    lifecycleOwner: LifecycleOwner,
    extraSettleMs: Long = 0L,
    focusTimeoutMs: Long = 1_200L,
    idleTimeoutMs: Long = 350L,
) {
    lifecycleOwner.lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
    awaitAttached(view)
    awaitLaidOut(view)
    withTimeoutOrNull(focusTimeoutMs) {
        awaitWindowFocus(view)
    }
    withFrameNanos { }
    if (Looper.myLooper() == Looper.getMainLooper()) {
        withTimeoutOrNull(idleTimeoutMs) {
            awaitMainLooperIdle()
        }
    }
    if (extraSettleMs > 0L) {
        delay(extraSettleMs)
    }
}

private suspend fun awaitAttached(view: View) {
    if (view.isAttachedToWindow) return
    suspendCancellableCoroutine { cont ->
        val listener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                view.removeOnAttachStateChangeListener(this)
                if (cont.isActive) cont.resume(Unit)
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        }
        view.addOnAttachStateChangeListener(listener)
        cont.invokeOnCancellation { view.removeOnAttachStateChangeListener(listener) }
        if (view.isAttachedToWindow && cont.isActive) {
            view.removeOnAttachStateChangeListener(listener)
            cont.resume(Unit)
        }
    }
}

private suspend fun awaitLaidOut(view: View) {
    if (view.isAttachedToWindow && view.isLaidOut && view.width > 0 && view.height > 0) return
    suspendCancellableCoroutine { cont ->
        lateinit var layoutListener: View.OnLayoutChangeListener
        lateinit var attachListener: View.OnAttachStateChangeListener
        fun cleanup() {
            view.removeOnLayoutChangeListener(layoutListener)
            view.removeOnAttachStateChangeListener(attachListener)
        }
        fun tryResume() {
            if (cont.isActive && view.isAttachedToWindow && view.width > 0 && view.height > 0) {
                cleanup()
                cont.resume(Unit)
            }
        }
        layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> tryResume() }
        attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                tryResume()
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        }
        view.addOnLayoutChangeListener(layoutListener)
        view.addOnAttachStateChangeListener(attachListener)
        cont.invokeOnCancellation { cleanup() }
        tryResume()
    }
}

private suspend fun awaitWindowFocus(view: View) {
    if (view.hasWindowFocus()) return
    val initialObserver = view.viewTreeObserver
    suspendCancellableCoroutine { cont ->
        lateinit var listener: ViewTreeObserver.OnWindowFocusChangeListener
        fun cleanup() {
            if (initialObserver.isAlive) {
                initialObserver.removeOnWindowFocusChangeListener(listener)
            }
            val currentObserver = view.viewTreeObserver
            if (currentObserver !== initialObserver && currentObserver.isAlive) {
                currentObserver.removeOnWindowFocusChangeListener(listener)
            }
        }
        listener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus && cont.isActive) {
                cleanup()
                cont.resume(Unit)
            }
        }
        initialObserver.addOnWindowFocusChangeListener(listener)
        cont.invokeOnCancellation { cleanup() }
        if (view.hasWindowFocus() && cont.isActive) {
            cleanup()
            cont.resume(Unit)
        }
    }
}

private suspend fun awaitMainLooperIdle() {
    val queue = Looper.myQueue()
    suspendCancellableCoroutine { cont ->
        val idleHandler = MessageQueue.IdleHandler {
            if (cont.isActive) cont.resume(Unit)
            false
        }
        queue.addIdleHandler(idleHandler)
        cont.invokeOnCancellation { queue.removeIdleHandler(idleHandler) }
    }
}
