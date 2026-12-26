package com.yohuadan.bj40launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.media.MediaMetadata
import android.media.Rating
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextClock
import android.widget.TextView
import java.util.concurrent.Executor
import kotlin.math.roundToInt

/** Controls are real Views. The stage uses the same coordinate space as the 1740 × 720 artwork. */
internal class MusicPage(
    context: Context,
    private val loader: Executor,
    private val selectSource: () -> Unit,
    private val openSource: () -> Unit,
    private val previous: () -> Unit,
    private val next: () -> Unit,
    private val playPause: () -> Unit,
    private val controller: () -> MediaController?,
    private val onEffectsChanged: () -> Unit,
    private val requestAudio: () -> Unit,
    private val customize: () -> Unit = {},
    private val libraryEnabled: Boolean = false,
    private val onSeek: (PlaybackTrack?, Long) -> Unit = { _, target ->
        controller()?.transportControls?.seekTo(target)
    }
) : FrameLayout(context) {
    private var options = CabinOptions()
    private var night = false
    private val store = MusicThemeStore(context)
    private var theme = if (libraryEnabled) store.theme else MusicTheme.forDisplay(store.theme)
    private var motion = store.motion
    private var autoHide = store.autoHide
    private val controls = FrameLayout(context)
    private val samples = WaveEnvelope()
    private val waveProgress = WaveProgress(samples)
    private val wave = ImmersiveWave(context, samples).apply {
        id = R.id.immersive_wave
        visibility = INVISIBLE
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private var performance = Performance.BALANCED
    private val frameClock = WaveClock()
    private val choreographer = Choreographer.getInstance()
    private var framePending = false
    private val waveFrame = Choreographer.FrameCallback { time ->
        framePending = false
        if (canRenderWave()) {
            val seconds = frameClock.tick(time, performance.waveFps)
            if (seconds > 0f) {
                samples.advance(seconds)
                if (immersive) wave.invalidate() else timeline.invalidate()
            }
            scheduleWaveFrame()
        } else frameClock.reset()
    }
    private var lastSampleMs = 0L
    private val staleWave = object : Runnable {
        override fun run() {
            val remaining = 900L - (SystemClock.uptimeMillis() - lastSampleMs)
            if (remaining > 0) postDelayed(this, remaining) else clearWaveform()
        }
    }
    private var immersive = false
    private var touching = false
    private var wakeGesture = false
    private var mediaId: String? = null
    private var queueItemId: Long? = null
    private val revealAfterStop = Runnable {
        if (active && !playing && immersive) revealControls()
    }
    private val hideControls = Runnable {
        if (canHideControls()) setImmersive(true)
    }
    private val stage = FrameLayout(context)
    private var unit = 1f
    private val scene = MusicScene(context, loader)
    private var picker: FrameLayout? = null
    private var active = false
    private var playing = false
    private var hasSession = false
    private var position = 0L
    private var positionTime = 0L
    private var playbackRate = 0f
    private var duration = 0L
    private var lyrics = LyricsContent("")
    private var lyricIndex = Int.MIN_VALUE
    private var trackTitle = ""
    private var performer = ""
    private var sourceName = ""
    private lateinit var title: TextView
    private lateinit var artist: TextView
    private var cachedIcon: Drawable? = null
    private lateinit var sourceChevron: ImageView
    private lateinit var sourceIconView: ImageView
    private lateinit var source: TextView
    private lateinit var play: ImageButton
    private lateinit var back: ImageButton
    private lateinit var forward: ImageButton
    private lateinit var heart: ImageButton
    private lateinit var elapsed: TextView
    private lateinit var total: TextView
    private lateinit var timeline: SeekBar
    private val lines = mutableMapOf<Int, TextView>()
    private var boundTrack: PlaybackTrack? = null
    private var dragTrack: PlaybackTrack? = null
    private var seeking = false
    val waveColor get() = theme.waveColor()
    val controlsVisible get() = !immersive && picker == null
    private val waveEnabled get() = options[if (immersive) Option.IMMERSIVE_WAVE else Option.PROGRESS_WAVE] != 3
    val needsAudio get() = active && performance != Performance.FAST && motion && options.motion && picker == null &&
        (theme == MusicTheme.HIFI || waveEnabled)

    init {
        id = R.id.music_page
        setBackgroundColor(Color.BLACK)
        // The scene fills the app window. Only the interactive layer is fit inside it.
        addView(scene, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(wave, LayoutParams(LayoutParams.MATCH_PARENT, 120, Gravity.BOTTOM))
        addView(stage, LayoutParams(1740, 720, Gravity.CENTER))
        renderTheme()
    }

    // Keep native hit targets in window pixels, including the scaled music and theme controls.
    private class Slot(val x: Int, var y: Int, val w: Int, val h: Int, view: View) :
        LayoutParams(w, h) {
        val font = (view as? TextView)?.textSize
        val padding = (view as? ImageButton)?.paddingLeft
        var measuredUnit = 0f
    }

    private fun px(value: Int) = (value * unit).roundToInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val scale = minOf(w / 1740f, h / 720f)
        if (scale > 0f && scale != unit) {
            unit = scale
            stage.layoutParams.width = px(1740)
            stage.layoutParams.height = px(720)
            wave.layoutParams.height = px(120)
        }
        measureSlots(stage)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun measureSlots(parent: FrameLayout) {
        for (index in 0 until parent.childCount) {
            val child = parent.getChildAt(index)
            val slot = child.layoutParams as Slot
            if (slot.measuredUnit != unit) {
                slot.measuredUnit = unit
                slot.width = px(slot.w)
                slot.height = px(slot.h)
                slot.leftMargin = px(slot.x)
                slot.topMargin = px(slot.y)
                if (child is TextView && slot.font != null) {
                    child.setTextSize(TypedValue.COMPLEX_UNIT_PX, slot.font * unit)
                }
                slot.padding?.let {
                    val pad = px(it)
                    child.setPadding(pad, pad, pad, pad)
                }
                if (child.id == R.id.music_source) {
                    source.setTextSize(TypedValue.COMPLEX_UNIT_PX, 28f * unit)
                    if (CarPlatform.universal) {
                        sourceIconView.layoutParams.apply { width = px(40); height = px(40) }
                        sourceChevron.layoutParams.apply { width = px(26); height = px(26) }
                        (source.layoutParams as LinearLayout.LayoutParams).apply {
                            marginStart = px(12)
                            marginEnd = px(12)
                        }
                    }
                    val reserved = if (CarPlatform.universal) px(90) else 90
                    source.maxWidth = (slot.width - reserved).coerceAtLeast(1)
                    source.layoutParams.height = slot.height
                }
            }
            if (child is FrameLayout) measureSlots(child)
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        scene.setContentTransform(unit, stage.left.toFloat(), stage.top.toFloat())
    }

    fun configure(
        next: CabinOptions,
        dark: Boolean,
        force: Boolean = false,
        performance: Performance = this.performance
    ) {
        val changed = performance != this.performance
        if (!force && !changed && night == dark && options == next) return
        this.performance = performance
        if (changed) frameClock.reset()
        val previous = options
        options = next
        night = dark
        autoHide = store.autoHide
        motion = store.motion
        val chosen = next.theme(night, store.theme)
        if (!force && !changed && previous == next && chosen == theme) return
        if (picker != null) closePicker()
        theme = chosen
        revealControls()
        renderTheme()
        if (active) onEffectsChanged()
    }

    fun release() {
        clearWaveform()
        removeCallbacks(hideControls)
        removeCallbacks(revealAfterStop)
        galleryGeneration++
        thumbnails.evictAll()
        scene.release()
    }

    private fun FrameLayout.put(view: View, x: Int, y: Int, w: Int, h: Int) {
        addView(view, Slot(x, y, w, h, view))
    }

    private fun label(size: Int, color: Int, centered: Boolean = false) = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, size.toFloat())
        setTextColor(color)
        gravity = if (centered) Gravity.CENTER else Gravity.START or Gravity.CENTER_VERTICAL
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
        setShadowLayer(5f, 0f, 2f, 0x77000000)
    }

    private fun surface(color: Int, radius: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
    }

    private fun icon(image: Int, description: Int, tint: Int, action: () -> Unit) =
        ImageButton(context).apply {
            setImageResource(image)
            contentDescription = context.getString(description)
            setColorFilter(tint)
            background = RippleDrawable(ColorStateList.valueOf(0x44ffffff), null, surface(-1, 80f))
            setPadding(21, 21, 21, 21)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setOnClickListener { action() }
        }

    private fun renderTheme() {
        stage.removeAllViews()
        controls.removeAllViews()
        seeking = false
        lines.clear()
        lyricIndex = Int.MIN_VALUE
        galleryGeneration++
        galleryKey = null
        scene.select(theme, options)
        wave.configure(theme.waveColor(), options[Option.IMMERSIVE_WAVE])
        contentDescription = context.getString(theme.label)
        val accent = theme.accent
        val ink = if (theme == MusicTheme.NIGHT) accent else Color.WHITE
        controls.put(TextClock(context).apply {
            format12Hour = "HH:mm"
            format24Hour = "HH:mm"
            setTextColor(ink)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 30f)
            gravity = Gravity.CENTER_VERTICAL
        }, 32, 56, 165, 72)
        sourceIconView = ImageView(context).apply {
            id = R.id.music_source_icon
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        source = label(28, ink).apply { maxWidth = 324 }
        val badge = LinearLayout(context).apply {
            id = R.id.music_source
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            addView(sourceIconView, 40, 40)
            addView(source, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, 76).apply {
                marginStart = 12
                marginEnd = 12
            })
            sourceChevron = ImageView(context).apply {
                setImageResource(R.drawable.ic_source_chevron)
                setColorFilter(ink)
            }
            addView(sourceChevron, 26, 26)
            setOnClickListener { selectSource() }
        }
        controls.put(badge, 1200, 608, 400, 80)
        renderSourceIcon()
        controls.put(icon(R.drawable.ic_music_palette, R.string.music_themes, ink, ::showPicker).apply {
            id = R.id.music_themes
        }, 1612, 604, 96, 88)

        fun metadata(x: Int, y: Int, w: Int, size: Int, center: Boolean) {
            title = label(size, ink, center).apply { typeface = Typeface.DEFAULT_BOLD }
            artist = label(29, ink, center).apply { alpha = 0.84f }
            stage.put(title, x, y, w, size + 18)
            stage.put(artist, x, y + size + 16, w, 42)
        }
        fun line(offset: Int, x: Int, y: Int, w: Int, size: Int, center: Boolean) {
            val tone = when (options[Option.TONE]) {
                1 -> Color.WHITE
                2 -> 0xffffce80.toInt()
                3 -> 0xff91ffdb.toInt()
                else -> if (offset == 0) accent else ink
            }
            val font = when (options[Option.SIZE]) {
                1 -> size * 1.12f
                2 -> size * 0.85f
                else -> size.toFloat()
            }
            val view = label(font.toInt(), tone, center)
            if (offset == 0 && options[Option.WEIGHT] == 0) view.typeface = Typeface.DEFAULT_BOLD
            if (offset != 0) view.alpha = if (kotlin.math.abs(offset) == 1) 0.65f else 0.36f
            stage.put(view, x, y, w, size + 21)
            lines[offset] = view
        }
        when (theme) {
            MusicTheme.OCEAN -> {
                metadata(65, 444, 658, 39, true)
                for (i in -2..2) line(i, 768, 296 + i * 74, 940, if (i == 0) 56 else 37, false)
            }
            MusicTheme.GALLERY -> {
                metadata(320, 431, 1100, 35, true)
                artist.visibility = GONE
                line(0, 170, 489, 1400, 34, true)
            }
            MusicTheme.LAKE, MusicTheme.NIGHT, MusicTheme.SPACE -> {
                val night = theme == MusicTheme.NIGHT
                metadata(550, 64, 640, 44, true)
                val y = if (theme == MusicTheme.SPACE) 196 else 242
                line(0, 95, y, 1550, if (night) 80 else 66, true)
                line(1, 150, y + 114, 1440, 40, true)
            }
            else -> {
                val x = when (theme) {
                    MusicTheme.WILDERNESS -> 1060
                    MusicTheme.HIFI -> 995
                    else -> 840
                }
                val w = 1700 - x
                metadata(x, 138, w, 44, false)
                for (i in -1..1) line(i, x, 320 + i * 78, w, if (i == 0) 44 else 33, false)
            }
        }
        val count = intArrayOf(0, 1, 3, 5)[options[Option.LINES]]
        if (count != 0) {
            val middle = lines.getValue(0)
            val bounds = middle.layoutParams as Slot
            val centered = middle.gravity == Gravity.CENTER
            lines.values.forEach(stage::removeView)
            lines.clear()
            val gallery = theme == MusicTheme.GALLERY
            if (gallery && count > 1) {
                (title.layoutParams as Slot).y = 190
                scene.compactGallery = true
            }
            val available = if (theme == MusicTheme.OCEAN) 373 else 292
            val spacing = minOf(94, available / count)
            val centerY = if (count == 1) bounds.y + bounds.h / 2 else when {
                gallery -> 391
                theme == MusicTheme.OCEAN -> 338
                else -> 382
            }
            for (offset in -count / 2..count / 2) {
                val size = if (offset == 0) minOf(if (count == 1) 62 else spacing - 20, 56)
                    else minOf(spacing - 26, 36)
                line(offset, bounds.x, centerY + offset * spacing - (size + 21) / 2,
                    bounds.w, size, centered)
            }
        }
        buildControls(accent)
        stage.put(controls, 0, 0, 1740, 720)
        refresh()
    }

    private fun buildControls(accent: Int) {
        val inset = if (theme == MusicTheme.LAKE || theme == MusicTheme.NIGHT) 225 else 38
        elapsed = label(24, accent, true)
        total = label(24, accent, true)
        controls.put(elapsed, inset, 544, 126, 52)
        controls.put(total, 1614 - inset, 544, 126, 52)
        timeline = object : SeekBar(context) {
            override fun onDraw(canvas: Canvas) {
                val enabled = samples.available && options[Option.PROGRESS_WAVE] != 3
                val fraction = if (seeking || !playing) progress.toFloat() / max else
                    playbackFraction(position, duration, playbackRate, SystemClock.elapsedRealtime() - positionTime)
                waveProgress.draw(canvas, paddingLeft.toFloat(), width - paddingRight.toFloat(),
                    height.toFloat(), fraction, if (enabled) theme.waveColor() else accent,
                    options[Option.PROGRESS_WAVE], isPressed)
            }
        }.apply {
            id = R.id.wave_timeline
            max = MUSIC_PROGRESS_MAX
            setPadding(16, 0, 16, 0)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(bar: SeekBar) {
                    parent.requestDisallowInterceptTouchEvent(true)
                    dragTrack = boundTrack
                    seeking = true
                }
                override fun onProgressChanged(bar: SeekBar, value: Int, user: Boolean) {
                    if (user) elapsed.text = formatMediaTime(seekPosition(duration, value, max))
                }
                override fun onStopTrackingTouch(bar: SeekBar) {
                    seeking = false
                    val target = seekPosition(duration, bar.progress, max)
                    onSeek(dragTrack, target)
                    dragTrack = null
                    elapsed.text = formatMediaTime(position)
                }
            })
        }
        controls.put(timeline, inset + 118, 534, 1504 - inset * 2, 70)
        back = icon(R.drawable.ic_previous, R.string.previous_track, accent, previous)
        forward = icon(R.drawable.ic_next, R.string.next_track, accent, next)
        play = icon(R.drawable.ic_play, R.string.play, Color.BLACK, playPause).apply {
            background = surface(accent, 48f)
            setPadding(12, 12, 12, 12)
        }
        back.setPadding(9, 9, 9, 9)
        forward.setPadding(9, 9, 9, 9)
        controls.put(back, 644, 602, 92, 92)
        controls.put(play, 824, 602, 92, 92)
        controls.put(forward, 1004, 602, 92, 92)
        if (libraryEnabled) {
            heart = icon(R.drawable.ic_music_heart, R.string.music_heart, accent, ::toggleFavorite)
            heart.setOnLongClickListener {
                showLocalFavorites()
                true
            }
            val queue = icon(R.drawable.ic_music_queue, R.string.music_queue, accent, ::showQueue)
            controls.put(heart, 464, 602, 92, 92)
            controls.put(queue, 1100, 602, 92, 92)
        }
    }

    private fun showQueue() {
        val session = controller()
        val items = session?.queue.orEmpty()
        val builder = android.app.AlertDialog.Builder(context)
            .setTitle(R.string.music_queue)
            .setNegativeButton(R.string.close, null)
        if (session == null || items.isEmpty()) {
            builder.setMessage(R.string.queue_unavailable)
                .setPositiveButton(R.string.open_player) { _, _ -> openSource() }
        } else {
            val labels = items.map { it.description.title ?: context.getString(R.string.media_unknown_title) }
            val current = currentIndex(items)
            if (supports(PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM)) {
                builder.setSingleChoiceItems(labels.toTypedArray(), current) { d, i ->
                    if (controller()?.sessionToken == session.sessionToken) {
                        session.transportControls.skipToQueueItem(items[i].queueId)
                    }
                    d.dismiss()
                }
            } else {
                builder.setTitle(R.string.queue_read_only)
                builder.setItems(labels.mapIndexed { i, label ->
                    if (i == current) "▶  $label" else label.toString()
                }.toTypedArray(), null)
            }
        }
        showList(builder)
    }

    private fun showList(builder: android.app.AlertDialog.Builder) {
        val dialog = builder.show()
        queueDialog = dialog
        dialog.setOnDismissListener {
            if (queueDialog == it) {
                queueDialog = null
                scheduleHide()
            }
        }
    }

    private var queueDialog: android.app.Dialog? = null
    private var actions = 0L
    private fun supports(action: Long) = (actions and action) != 0L
    private val favorites by lazy { context.launcherPreferences("music_favorites") }

    private fun ratingType(): Int {
        if (!supports(PlaybackState.ACTION_SET_RATING)) return Rating.RATING_NONE
        return when (val type = controller()?.ratingType) {
            Rating.RATING_HEART, Rating.RATING_THUMB_UP_DOWN -> type
            else -> Rating.RATING_NONE
        }
    }

    private fun favoriteKey(): String? {
        val pkg = controller()?.packageName ?: return null
        if (!hasSession || trackTitle.isBlank() || trackTitle == context.getString(R.string.media_unknown_title)) return null
        return org.json.JSONArray(listOf(pkg, mediaId?.takeIf { it.isNotBlank() } ?: trackTitle, performer)).toString()
    }

    private fun liked(): Boolean {
        val type = ratingType()
        if (type == Rating.RATING_NONE) return favoriteKey()?.let(favorites::contains) == true
        val rating = controller()?.metadata?.getRating(MediaMetadata.METADATA_KEY_USER_RATING)
        return rating?.hasHeart() == true || rating?.isThumbUp == true
    }

    private fun toggleFavorite() {
        val add = !liked()
        when (ratingType()) {
            Rating.RATING_HEART -> controller()?.transportControls?.setRating(Rating.newHeartRating(add))
            Rating.RATING_THUMB_UP_DOWN -> controller()?.transportControls?.setRating(Rating.newThumbRating(add))
            else -> {
                val key = favoriteKey() ?: return LauncherToast.show(context, R.string.no_current_song)
                if (add) favorites.edit().putString(key, listOf(trackTitle, performer).joinToString(" · ")).apply()
                else favorites.edit().remove(key).apply()
                heart.setColorFilter(if (add) 0xffff615b.toInt() else theme.accent)
                LauncherToast.show(context, if (add) R.string.local_song_saved else R.string.local_song_removed)
            }
        }
    }

    private fun showLocalFavorites() {
        val songs = favorites.all.values.filterIsInstance<String>().sorted()
        val dialog = android.app.AlertDialog.Builder(context).setTitle(R.string.local_songs)
            .setNegativeButton(R.string.close, null)
        if (songs.isEmpty()) dialog.setMessage(R.string.local_songs_empty)
        else dialog.setItems(songs.toTypedArray(), null)
        showList(dialog)
    }

    fun bind(
        source: String, title: String, artist: String, artwork: Bitmap?,
        content: LyricsContent, isPlaying: Boolean, connected: Boolean,
        id: String? = null, queueId: Long? = null, sourceIcon: Drawable? = null,
        track: PlaybackTrack? = null, availableActions: Long = transportActions(controller()?.playbackState?.actions)
    ) {
        val wasPlaying = playing
        if (mediaId != id || trackTitle != title || sourceName != source) clearWaveform()
        mediaId = id
        queueItemId = queueId
        if (sourceIcon !== cachedIcon) {
            cachedIcon = sourceIcon
            renderSourceIcon()
        }
        if (active && motion && options.motion && trackTitle.isNotBlank() && trackTitle != title) {
            this.title.translationX = 28f
            this.title.animate().translationX(0f).setDuration(200).start()
        }
        sourceName = source
        trackTitle = title
        performer = artist
        if (lyrics != content) lyricIndex = Int.MIN_VALUE
        lyrics = content
        playing = isPlaying
        hasSession = connected
        boundTrack = track
        actions = availableActions
        trackCover = artwork
        refresh()
        // Song changes are not touches. Preserve the hidden state and the current idle deadline.
        if (playing != wasPlaying) {
            removeCallbacks(revealAfterStop)
            removeCallbacks(hideControls)
            if (playing) {
                scheduleHide()
            } else if (active && immersive) {
                postDelayed(revealAfterStop, TRACK_CHANGE_GRACE_MS)
            }
        }
    }

    private fun renderSourceIcon() {
        // Share the cached artwork but keep drawable bounds and callbacks local to this view.
        val icon = cachedIcon
        if (icon != null) {
            sourceIconView.clearColorFilter()
            sourceIconView.setImageDrawable(icon.constantState?.newDrawable(resources)?.mutate() ?: icon)
        } else {
            sourceIconView.setImageResource(R.drawable.ic_music)
            sourceIconView.setColorFilter(if (theme == MusicTheme.NIGHT) theme.accent else Color.WHITE)
        }
    }

    private fun refresh() {
        source.text = sourceName
        title.text = if (theme == MusicTheme.GALLERY) listOf(trackTitle, performer).joinToString("   |   ") else trackTitle
        artist.text = performer
        play.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        play.contentDescription = context.getString(if (playing) R.string.pause else R.string.play)
        back.isEnabled = hasSession && supports(PlaybackState.ACTION_SKIP_TO_PREVIOUS)
        forward.isEnabled = hasSession && supports(PlaybackState.ACTION_SKIP_TO_NEXT)
        play.isEnabled = !hasSession || canToggle(actions, playing)
        back.alpha = if (back.isEnabled) 1f else 0.36f
        forward.alpha = if (forward.isEnabled) 1f else 0.36f
        play.alpha = if (play.isEnabled) 1f else 0.55f
        if (libraryEnabled) heart.setColorFilter(if (liked()) 0xffff615b.toInt() else theme.accent)
        if (theme == MusicTheme.GALLERY) updateQueue(controller()?.queue) else scene.cover(trackCover)
        progress(position, duration, playbackRate)
        updateMotion()
    }

    private var trackCover: Bitmap? = null
    @Volatile private var galleryGeneration = 0
    private var galleryKey: List<Any?>? = null
    private val thumbnails = object : android.util.LruCache<android.net.Uri, Bitmap>(2048) {
        override fun sizeOf(key: android.net.Uri, value: Bitmap) = maxOf(1, value.byteCount / 1024)
    }

    private fun currentIndex(items: List<MediaSession.QueueItem>): Int {
        val current = controller()?.playbackState?.activeQueueItemId ?: queueItemId
        val byId = items.indexOfFirst { it.queueId == current && it.queueId >= 0 }
        if (byId >= 0) return byId
        val id = mediaId?.takeIf { it.isNotBlank() }
        if (id != null) {
            val match = items.indices.singleOrNull { items[it].description.mediaId == id }
            if (match != null) return match
        }
        val matches = items.indices.filter { items[it].description.title?.toString()?.trim() == trackTitle.trim() }
        return matches.singleOrNull() ?: matches.singleOrNull {
            items[it].description.subtitle?.toString() == performer
        } ?: -1
    }

    fun updateQueue(queue: List<MediaSession.QueueItem>?) {
        if (theme != MusicTheme.GALLERY) return
        val items = queue.orEmpty()
        val center = currentIndex(items)
        val slots = listOf(-2, -1, 1, 2, 0).map { offset ->
            if (center < 0) null else items.getOrNull(center + offset)?.description
        }
        val token = controller()?.sessionToken
        val key = listOf(token, center, trackTitle, performer, trackCover?.generationId, slots.map {
            listOf(it?.mediaId, it?.title?.toString(), it?.iconUri, it?.iconBitmap?.generationId)
        })
        if (key == galleryKey) return
        galleryKey = key
        val generation = ++galleryGeneration
        val covers = slots.map { it?.iconBitmap ?: it?.iconUri?.let(thumbnails::get) }.toMutableList()
        if (trackCover != null) covers[4] = trackCover
        fun publish() {
            scene.neighbors = covers.take(4)
            scene.cover(covers[4])
        }
        publish()
        val pending = slots.indices.filter { covers[it] == null && slots[it]?.iconUri != null }
        if (pending.isEmpty()) return
        loader.execute {
            val decoded = pending.mapNotNull { index ->
                if (generation != galleryGeneration) return@execute
                val uri = slots[index]?.iconUri ?: return@mapNotNull null
                if (uri.scheme !in listOf("content", "android.resource")) return@mapNotNull null
                val bitmap = runCatching {
                    val input = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
                    android.graphics.ImageDecoder.decodeBitmap(input) { decoder, info, _ ->
                        val largest = maxOf(info.size.width, info.size.height)
                        decoder.setTargetSampleSize(maxOf(1, (largest + 383) / 384))
                        decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                }.getOrNull() ?: return@mapNotNull null
                thumbnails.put(uri, bitmap)
                index to bitmap
            }
            post {
                if (generation == galleryGeneration && token == controller()?.sessionToken) {
                    decoded.forEach { (index, bitmap) -> covers[index] = bitmap }
                    publish()
                }
            }
        }
    }

    fun progress(now: Long, length: Long, rate: Float = 0f) {
        positionTime = SystemClock.elapsedRealtime()
        playbackRate = rate
        val timeChanged = position / 1000 != now / 1000 || elapsed.text.isEmpty()
        val lengthChanged = duration != length || total.text.isEmpty()
        position = now
        duration = length
        timeline.isEnabled = length > 0 && supports(PlaybackState.ACTION_SEEK_TO)
        if (!seeking) {
            if (timeChanged) elapsed.text = formatMediaTime(now)
            timeline.progress = calculateMediaProgress(now, length, timeline.max)
        }
        if (lengthChanged) total.text = if (length > 0) formatMediaTime(length) else context.getString(R.string.media_duration_unknown)
        val index = activeTimedLyricIndex(lyrics.timedLines, now)
        if (index == lyricIndex) return
        val scroll = motion && options.motion && active && playing && picker == null &&
            lyricIndex >= 0 && index == lyricIndex + 1
        lyricIndex = index
        val window = lyricWindow(lyrics, now)
        lines.forEach { (offset, view) ->
            if (scroll) {
                view.translationY = if (immersive) immersiveOffset() + 28f * unit else 28f * unit
                view.animate().translationY(if (immersive) immersiveOffset() else 0f).setDuration(235L).start()
            }
            val text = window[offset + 2]
            view.text = if (text == context.getString(R.string.media_lyrics_unavailable)) {
                context.getString(R.string.music_missing_lyrics)
            } else text
        }
    }

    fun waveform(data: ByteArray) {
        if (!needsAudio || !playing || data.isEmpty()) return
        if (theme == MusicTheme.HIFI) scene.waveform(data)
        if (!waveEnabled) return
        val gain = when (options[Option.GAIN]) {
            1 -> 0.6f
            2 -> 1.6f
            else -> 1f
        }
        val now = SystemClock.uptimeMillis()
        val interval = if (samples.available) now - lastSampleMs else DEFAULT_CAPTURE_MS
        lastSampleMs = now
        if (!samples.available) postDelayed(staleWave, 900L)
        samples.update(data, gain, interval)
        if (immersive && wave.visibility != VISIBLE) showWave(true)
        scheduleWaveFrame()
    }

    private fun canRenderWave() = samples.available && playing && needsAudio && waveEnabled &&
        isAttachedToWindow && isShown && windowVisibility == VISIBLE &&
        SystemClock.uptimeMillis() - lastSampleMs < 180L

    private fun scheduleWaveFrame() {
        if (framePending || !canRenderWave()) return
        framePending = true
        choreographer.postFrameCallback(waveFrame)
    }

    fun clearWaveform() {
        if (framePending) choreographer.removeFrameCallback(waveFrame)
        framePending = false
        frameClock.reset()
        removeCallbacks(staleWave)
        if (!samples.available) return
        samples.clear()
        wave.animate().cancel()
        wave.visibility = INVISIBLE
        timeline.invalidate()
    }

    private fun showWave(show: Boolean) {
        wave.animate().cancel()
        if (show && samples.available && options[Option.IMMERSIVE_WAVE] != 3) {
            wave.visibility = VISIBLE
            wave.alpha = 0f
            wave.translationY = 36f * unit
            wave.animate().alpha(1f).translationY(0f).setDuration(240).start()
        } else if (wave.visibility == VISIBLE) {
            wave.animate().alpha(0f).translationY(36f * unit).setDuration(160)
                .withEndAction { wave.visibility = INVISIBLE }.start()
        }
    }

    fun setActive(value: Boolean) {
        active = value
        touching = false
        wakeGesture = false
        revealControls()
        if (!active) {
            queueDialog?.dismiss()
            closePicker()
        }
        updateMotion()
    }

    private fun updateMotion() {
        val animate = active && picker == null && motion && options.motion
        if (!animate || !playing || !waveEnabled || performance == Performance.FAST) clearWaveform()
        scene.animatePlayback(animate && playing, animate)
    }

    private fun canHideControls() = active && playing && autoHide && !touching &&
        !seeking && picker == null && queueDialog == null && hasWindowFocus()

    private fun scheduleHide() {
        removeCallbacks(hideControls)
        if (!immersive && canHideControls()) postDelayed(hideControls, options.delaySeconds * 1000L)
    }

    private fun revealControls() {
        removeCallbacks(revealAfterStop)
        setImmersive(false)
        scheduleHide()
    }

    private fun immersiveOffset() = (if (lines.size >= 5 || theme == MusicTheme.OCEAN) 40f else 72f) * unit

    private fun setImmersive(hidden: Boolean) {
        if (immersive == hidden) return
        val wasNeeded = needsAudio
        immersive = hidden
        if (!waveEnabled) clearWaveform() else showWave(hidden)
        if (wasNeeded != needsAudio) onEffectsChanged()
        val durationMs = if (motion && options.motion && active) 240L else 0L
        controls.animate().cancel()
        controls.visibility = VISIBLE
        controls.animate().alpha(if (hidden) 0f else 1f).setDuration(durationMs).withEndAction {
            if (immersive) controls.visibility = INVISIBLE
        }.start()

        // Enlarge the album only on themes that draw it. Keep full-bleed photos stationary.
        val album = theme == MusicTheme.OCEAN || theme == MusicTheme.GALLERY
        val zoom = if (hidden && album) 1.13f else 1f
        scene.animate().scaleX(zoom).scaleY(zoom).setDuration(durationMs).start()
        val offset = if (hidden) immersiveOffset() else 0f
        title.animate().translationY(offset).setDuration(durationMs).start()
        artist.animate().translationY(offset).setDuration(durationMs).start()
        val lyricZoom = if (hidden) 1.08f else 1f
        lines.values.forEach { line ->
            line.animate().translationY(offset).scaleX(lyricZoom).scaleY(lyricZoom)
                .setDuration(durationMs).start()
        }
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) scheduleHide() else removeCallbacks(hideControls)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hideControls)
        removeCallbacks(revealAfterStop)
        clearWaveform()
        super.onDetachedFromWindow()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            touching = true
            wakeGesture = immersive
            if (picker != null) parent.requestDisallowInterceptTouchEvent(true)
            revealControls()
        }
        // Consume the whole wake tap, even if it landed on play or the seek bar.
        // The parent can still intercept horizontal swipes and send ACTION_CANCEL.
        val handled = wakeGesture || super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            touching = false
            wakeGesture = false
            revealControls()
        }
        return handled
    }

    fun showPicker() {
        if (picker != null) return
        val panel = FrameLayout(context).apply {
            setBackgroundColor(0xff12151c.toInt())
            isClickable = true
        }
        picker = panel
        scene.visibility = INVISIBLE
        setBackgroundColor(0xff12151c.toInt())
        revealControls()
        updateMotion()
        onEffectsChanged()
        val orange = 0xffffb35d.toInt()
        panel.put(label(38, -1).apply {
            setText(R.string.music_themes)
            typeface = Typeface.DEFAULT_BOLD
        }, 50, 50, 300, 96)
        if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            panel.put(label(26, orange, true).apply {
                setText(R.string.authorize_wave)
                background = surface(0xff303643.toInt(), 24f)
                setOnClickListener {
                    closePicker()
                    requestAudio()
                }
            }, 388, 64, 236, 66)
        }
        fun setting(viewId: Int, label: Int, checked: Boolean, change: (Boolean) -> Unit) = Switch(context).apply {
            id = viewId
            setText(label)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 26f)
            setTextColor(-1)
            switchPadding = 18
            isChecked = checked
            thumbTintList = ColorStateList.valueOf(orange)
            setOnCheckedChangeListener { _, enabled -> change(enabled) }
        }
        panel.put(label(26, orange, true).apply {
            id = R.id.music_tuning
            setText(R.string.music_setup)
            background = surface(0xff303643.toInt(), 24f)
            setOnClickListener {
                closePicker()
                customize()
            }
        }, 674, 64, 210, 66)
        panel.put(setting(R.id.music_auto_hide, R.string.music_auto_hide, autoHide) {
            autoHide = it
            store.autoHide = it
        }.apply {
            text = context.getString(R.string.hide_label, options.delaySeconds)
        }, 968, 55, 352, 84)
        panel.put(setting(R.id.music_motion, R.string.music_motion, motion) {
            motion = it
            store.motion = it
        }, 1380, 55, 210, 84)
        panel.put(icon(R.drawable.ic_close, R.string.close, -1) { closePicker() }, 1623, 52, 90, 90)
        MusicTheme.visible.forEachIndexed { index, option ->
            val selected = theme == option
            val card = FrameLayout(context).apply {
                background = surface(if (selected) 0xff392b21.toInt() else 0xff22252d.toInt(), 20f)
                clipToOutline = true
                isSelected = selected
                contentDescription = context.getString(option.label)
                put(ImageView(context).apply {
                    setImageResource(option.preview)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                }, 0, 0, 392, 162)
                put(label(27, if (selected) orange else -1).apply {
                    setText(option.label)
                }, 22, 162, 290, 78)
                put(label(32, if (selected) orange else 0xff838895.toInt(), true).apply {
                    text = if (selected) "✓" else "○"
                }, 321, 162, 56, 78)
                foreground = surface(Color.TRANSPARENT, 20f).apply {
                    setStroke(if (selected) 3 else 1, if (selected) orange else 0xff414550.toInt())
                }
                setOnClickListener {
                    selectTheme(option)
                }
            }
            val rowStart = if (index < 4) 50 else 258
            panel.put(card, rowStart + index % 4 * 416, 158 + index / 4 * 268, 392, 240)
        }
        stage.put(panel, 0, 0, 1740, 720)
    }

    fun selectTheme(option: MusicTheme) {
        if (option !in MusicTheme.visible) return
        if (theme == option) {
            store.theme = option
            closePicker()
            return
        }
        theme = option
        store.theme = option
        closePicker()
        renderTheme()
        revealControls()
    }

    fun closePicker(): Boolean {
        val panel = picker ?: return false
        stage.removeView(panel)
        picker = null
        scene.visibility = VISIBLE
        setBackgroundColor(Color.BLACK)
        revealControls()
        updateMotion()
        onEffectsChanged()
        return true
    }
}
