package com.yohuadan.bj40launcher

import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper

/** Android 9's native periodic capture thread can outlive release during overlay handoff.
 * Pull samples and release on the same queue, and discard frames from a stopped session. */
internal class OutputMixVisualizer(
    private val onWaveform: (ByteArray) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private var capture: Handler? = null
    private var visualizer: Visualizer? = null

    fun start(): Boolean {
        if (capture != null) return true
        return runCatching {
            val effect = Visualizer(0)
            visualizer = effect
            val size = Visualizer.getCaptureSizeRange().first()
            check(effect.setCaptureSize(size) == Visualizer.SUCCESS)
            check(effect.setEnabled(true) == Visualizer.SUCCESS)
            val thread = HandlerThread("OutputMix")
            thread.start()
            val queue = Handler(thread.looper)
            capture = queue
            val samples = ByteArray(size)
            queue.post(object : Runnable {
                override fun run() {
                    if (runCatching { effect.getWaveForm(samples) }.getOrNull() == Visualizer.SUCCESS) {
                        val frame = samples.copyOf()
                        main.post { if (capture === queue) onWaveform(frame) }
                    }
                    queue.postDelayed(this, 83L)
                }
            })
            true
        }.getOrElse {
            stop()
            false
        }
    }

    fun stop() {
        val effect = visualizer ?: return
        val queue = capture
        capture = null
        visualizer = null
        fun release() {
            runCatching { effect.enabled = false }
            runCatching { effect.release() }
        }
        if (queue == null) release() else {
            queue.removeCallbacksAndMessages(null)
            queue.post {
                release()
                queue.looper.quit()
            }
        }
    }
}
