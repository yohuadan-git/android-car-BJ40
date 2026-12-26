package com.yohuadan.bj40launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.session.PlaybackState
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView

/** Pixel dimensions match the BJ40 display. Only the visible capsule owns a touch region. */
internal class IslandWindow(
    host: Context,
    private val profile: DesktopProfile,
    private val command: (Long) -> Unit,
    private val resize: (Boolean) -> Unit,
    private val interaction: () -> Unit
) {
    private val context = host.islandWindowContext()
    private val wm = context.getSystemService(WindowManager::class.java)
    private val settings = IslandSettings(context)
    private var style = settings.read().active(profile.lighting)
    val delayMs get() = style.delay * 1000L
    private val mint = style.skin.tint
    private var albumColor: Int? = null
    private var lastArt: Bitmap? = null
    private var playing = false
    private var frame = context.islandFrame()
    private var dockClearance = context.dockClearance(frame)
    private var area = dockClearance.remaining(frame)

    private fun updateFrame(next: LauncherArea) {
        frame = next
        dockClearance = context.dockClearance(frame)
        area = dockClearance.remaining(frame)
    }

    private val root: FrameLayout = object : FrameLayout(context) {
        override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
            super.onConfigurationChanged(newConfig)
            if (CarPlatform.universal) post(reflow)
        }
    }
    private val small = IslandCapsule(context)
    private val captureRetry = MediaReconnect()
    private var captureBlocked = false
    private val retryCapture = Runnable {
        captureBlocked = false
        updateBars()
    }
    private val capture = OutputMixVisualizer { data -> small.bars.sample(data) }
    private val large = object : FrameLayout(context) {
        override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
            if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN ||
                event.actionMasked == android.view.MotionEvent.ACTION_UP) interaction()
            return super.dispatchTouchEvent(event)
        }
    }
    private val params = WindowManager.LayoutParams(
        452, 64, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or (if (CarPlatform.universal) Gravity.LEFT else Gravity.START)
        if (style.passthrough) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        fitIsland(context, style.passthrough)
        title = context.getString(R.string.island_title)
    }
    var visible = false
        private set
    var expanded = false
        private set

    private fun FrameLayout.put(v: View, x: Int, y: Int, w: Int, h: Int) {
        addView(v, FrameLayout.LayoutParams(w, h).apply {
            leftMargin = x
            topMargin = y
        })
    }

    private fun textView(size: Int, color: Int = Color.WHITE) = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, size.toFloat())
        setTextColor(color)
        gravity = Gravity.CENTER_VERTICAL
        setSingleLine()
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
    }

    private fun art(radius: Float) = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = GradientDrawable().apply {
            setColor(0xff253544.toInt())
            cornerRadius = radius
        }
        clipToOutline = true
    }

    private val bigCover = art(15f)
    private val current = textView(24, mint)
    private val song = textView(27).apply { typeface = Typeface.DEFAULT_BOLD }
    private val artist = textView(19, 0xffbdc8d6.toInt())
    private val elapsed = textView(17)
    private val duration = textView(17)
    private val progress = View(context).apply { setBackgroundColor(mint); pivotX = 0f }

    private fun button(icon: Int, label: Int, click: () -> Unit) = ImageButton(context).apply {
        setImageResource(icon)
        setColorFilter(style.skin.ink)
        setBackgroundColor(Color.TRANSPARENT)
        setPadding(10, 8, 10, 8)
        scaleType = ImageView.ScaleType.FIT_CENTER
        contentDescription = context.getString(label)
        setOnClickListener { click() }
    }

    private val back = button(R.drawable.ic_previous, R.string.previous_track) {
        command(PlaybackState.ACTION_SKIP_TO_PREVIOUS)
    }
    private val next = button(R.drawable.ic_next, R.string.next_track) {
        command(PlaybackState.ACTION_SKIP_TO_NEXT)
    }
    private val toggle = button(R.drawable.ic_pause, R.string.pause) {
        command(PlaybackState.ACTION_PLAY_PAUSE)
    }.apply {
        setColorFilter(Color.BLACK)
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
    }

    private val reflow = Runnable {
        if (visible) {
            val nextFrame = context.islandFrame()
            if (nextFrame != frame) {
                updateFrame(nextFrame)
                position()
                runCatching { wm.updateViewLayout(root, params) }.onFailure { hide() }
            }
        }
    }

    init {
        root.id = R.id.island_capsule
        if (CarPlatform.universal) root.setOnApplyWindowInsetsListener { view, insets ->
            view.removeCallbacks(reflow)
            view.post(reflow)
            insets
        }
        root.addView(small, -1, -1)
        root.addView(large, -1, -1)
        small.id = R.id.island_expand
        small.setOnClickListener { if (visible && !expanded) resize(true) }
        installDrag()
        large.put(bigCover, 24, 18, 82, 82)
        large.put(song, 126, 10, 254, 44)
        large.put(artist, 390, 10, 166, 44)
        large.put(current, 126, 55, 475, 44)
        large.put(button(R.drawable.ic_source_chevron, R.string.island_collapse) {
            resize(false)
        }.apply { id = R.id.island_collapse; rotation = 180f }, 560, 4, 62, 56)
        large.put(elapsed, 23, 102, 80, 38)
        large.put(duration, 530, 102, 80, 38)
        large.put(View(context).apply { setBackgroundColor(0xff535d68.toInt()) }, 100, 119, 420, 4)
        large.put(progress, 100, 119, 420, 4)
        large.put(back, 158, 140, 100, 68)
        large.put(toggle, 285, 142, 62, 62)
        large.put(next, 374, 140, 100, 68)
        applySkin()
    }

    private fun applySkin() {
        small.style(style, albumColor)
        current.scrollLyrics(style.scroll)
        large.background = IslandSurface(style, true, albumColor)
        song.setTextColor(style.skin.ink)
        artist.setTextColor(style.skin.ink)
        elapsed.setTextColor(style.skin.ink)
        duration.setTextColor(style.skin.ink)
        toggle.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(mint) }
        val withArt = style.art && !style.skin.minimal
        bigCover.visibility = if (withArt) View.VISIBLE else View.GONE
        for (v in listOf(song, current)) {
            val lp = v.layoutParams ?: continue
            val p = lp as FrameLayout.LayoutParams
            if (!withArt && p.leftMargin == 126) {
                p.leftMargin = 28
                p.width += 98
                v.layoutParams = p
            }
        }
    }

    private fun stopCapture() {
        small.removeCallbacks(retryCapture)
        captureBlocked = false
        captureRetry.reset()
        capture.stop()
    }

    private fun updateBars() {
        val active = profile.performance != Performance.FAST && visible && !expanded && playing && style.wave && !style.skin.minimal
        val permitted = active && context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        small.bars.mode = when {
            !permitted -> {
                stopCapture()
                if (active) IslandBars.Mode.DECORATIVE else IslandBars.Mode.OFF
            }
            // Playback callbacks must not restart an unavailable effect in a tight loop.
            captureBlocked -> IslandBars.Mode.DECORATIVE
            capture.start() -> {
                captureRetry.reset()
                IslandBars.Mode.CAPTURE
            }
            else -> {
                captureBlocked = true
                captureRetry.nextDelay()?.let { small.postDelayed(retryCapture, it) }
                IslandBars.Mode.DECORATIVE
            }
        }
    }

    private fun position() {
        val bounds = style.bounds(area.width, area.height, expanded)
        if (expanded) {
            val scale = bounds.panelScale()
            val layout = large.layoutParams
            layout.width = maxOf(632, bounds.width)
            layout.height = 216
            large.layoutParams = layout
            large.pivotX = 0f
            large.pivotY = 0f
            large.scaleX = scale
            large.scaleY = scale
            large.translationX = (bounds.width - layout.width * scale) / 2f
            for (i in 0 until large.childCount) {
                large.getChildAt(i).translationX = (layout.width - 632) / 2f
            }
        }
        params.x = bounds.left + dockClearance.left
        params.y = bounds.top + dockClearance.top
        params.width = bounds.width
        params.height = bounds.height
    }

    private var dragging = false
    private var edge = 0
    private var initial = style
    private var downX = 0f
    private var downY = 0f
    private var movePending = false
    private val move = Runnable {
        movePending = false
        if (visible && !expanded) {
            position()
            runCatching { wm.updateViewLayout(root, params) }.onFailure { hide() }
        }
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun installDrag() {
        val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                downX = e.rawX
                downY = e.rawY
                initial = style.copy(x = params.x - dockClearance.left,
                    y = params.y - dockClearance.top, width = params.width)
                edge = when {
                    e.x < 65 -> -1
                    e.x > params.width - 65 -> 1
                    else -> 0
                }
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                if (style.locked || !visible || expanded) return
                dragging = true
                small.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                small.foreground = GradientDrawable().apply {
                    cornerRadius = style.radius.toFloat()
                    setStroke(3, mint)
                }
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean = small.performClick()

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (!style.locked) {
                    style = style.copy(x = -1, y = 48)
                    settings.savePlacement(style)
                    move.run()
                }
                return true
            }
        })
        small.setOnTouchListener { _, event ->
            gestures.onTouchEvent(event)
            if (dragging) when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    val dock = CarPlatform.dockWidth(area.width)
                    style = if (edge == 0) initial.copy(x = maxOf(dock, initial.x + dx), y = initial.y + dy)
                    else {
                        val limit = if (edge < 0) initial.x + initial.width - dock else area.width - initial.x
                        val width = (initial.width + edge * dx).coerceIn(320, minOf(1000, maxOf(320, limit)))
                        initial.copy(width = width, x = if (edge < 0) initial.x + initial.width - width else initial.x)
                    }
                    if (!movePending) {
                        movePending = true
                        root.postOnAnimation(move)
                    }
                }
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                    dragging = false
                    small.foreground = null
                    root.removeCallbacks(move)
                    style = if (event.actionMasked == MotionEvent.ACTION_CANCEL) settings.read().active(profile.lighting)
                        else style.snapped(area.width, area.height)
                    settings.savePlacement(style)
                    move.run()
                }
            }
            true
        }
    }

    fun show(open: Boolean) {
        if (visible && open == expanded) return
        expanded = open
        small.visibility = if (open) View.GONE else View.VISIBLE
        large.visibility = if (open) View.VISIBLE else View.GONE
        updateFrame(context.islandFrame())
        position()
        if (visible) wm.updateViewLayout(root, params) else wm.addView(root, params)
        visible = true
        updateBars()
    }

    fun hide() {
        stopCapture()
        if (visible) runCatching { wm.removeViewImmediate(root) }
        root.removeCallbacks(move)
        root.removeCallbacks(reflow)
        movePending = false
        dragging = false
        small.foreground = null
        small.bars.mode = IslandBars.Mode.OFF
        small.artwork(null)
        lastArt = null
        bigCover.setImageDrawable(null)
        visible = false
        expanded = false
    }

    fun bind(title: String, performer: String, bitmap: Bitmap?, playing: Boolean, actions: Long) {
        song.text = title
        artist.text = performer
        if (bitmap !== lastArt || bigCover.drawable == null) {
            lastArt = bitmap
            small.artwork(bitmap)
            if (bitmap != null) bigCover.setImageBitmap(bitmap) else bigCover.setImageResource(R.drawable.ic_music)
            if (style.skin == IslandSkin.ALBUM) {
                albumColor = bitmap?.let {
                    runCatching {
                        val hsv = FloatArray(3)
                        Color.colorToHSV(wallpaperAccent(it), hsv)
                        hsv[2] = 0.53f
                        Color.HSVToColor(hsv)
                    }.getOrNull()
                }
                applySkin()
            }
        }
        this.playing = playing
        current.scrollLyrics(playing && style.scroll)
        small.scrolling(playing && style.scroll)
        updateBars()
        toggle.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        toggle.contentDescription = context.getString(if (playing) R.string.pause else R.string.play)
        back.isEnabled = actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L
        next.isEnabled = actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L
        toggle.isEnabled = canToggle(actions, playing)
        for (view in listOf(back, next, toggle)) view.alpha = if (view.isEnabled) 1f else 0.4f
    }

    fun update(lyric: String, position: Long, length: Long) {
        if (current.text.toString() != lyric) {
            small.lyric(lyric)
            current.text = lyric
            small.contentDescription = context.getString(R.string.island_expand) + " " + lyric
        }
        if (expanded) {
            elapsed.text = formatMediaTime(position)
            duration.text = if (length > 0) formatMediaTime(length) else context.getString(R.string.media_duration_unknown)
            progress.scaleX = calculateMediaProgress(position, length, 1000) / 1000f
        }
    }
}
