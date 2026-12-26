package com.yohuadan.bj40launcher

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.Spannable
import android.text.SpannableString
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * 面向 Android 9 车机的轻量桌面。
 *
 * 首帧只创建静态桌面；应用扫描在后台线程进行，避免阻塞冷启动。
 */
class MainActivity : Activity() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val appLoader = Executors.newSingleThreadExecutor()

    private lateinit var profile: DesktopProfile
    private val status by lazy { DesktopStatus(this) }
    private var lastPlayer: String? = null
    private var sessionList = emptyList<MediaController>()
    private val sessionWatcher = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            if (activityStarted && musicAppStore.follow) chooseSession()
        }
    }

    private fun currentPlayer() = if (musicAppStore.follow) {
        activeMediaController?.packageName ?: lastPlayer ?: musicAppStore.selectedPackage()
    } else musicAppStore.selectedPackage()

    private lateinit var vehicle: VehicleHeroView
    private lateinit var welcome: TextView
    private lateinit var signature: TextView
    private lateinit var vehicleTitle: TextView
    private var detectedName: String? = null
    private lateinit var badge: TextView
    private lateinit var nightShade: View
    private lateinit var heroLabel: TextView
    private var meterPanel: MeterPanel? = null
    private var reopenGeneral = false
    private var reopenGuide = false
    private var pendingReport: DiagnosticReport? = null
    private val navigation by lazy { AmapMonitor(this, ::renderGuide) }
    private lateinit var routeTitle: TextView
    private lateinit var routeHint: TextView
    private var lastGuide: AmapGuide? = null
    private val navPrefs by lazy { launcherPreferences("navigation") }
    private lateinit var navigationButton: Button
    private lateinit var navigationLabel: TextView
    private val secondaryActions = mutableListOf<Button>()
    private val screen by lazy {
        val config = resources.configuration
        if (!CarPlatform.universal) ScreenLayout.WIDE
        else screenLayout(config.screenWidthDp, config.screenHeightDp, requestedLayout())
    }
    private val stacked get() = screen != ScreenLayout.WIDE
    private val compact get() = screen == ScreenLayout.COMPACT
    private val lowHeight get() = compact && resources.configuration.screenHeightDp < 480
    private val narrow get() = compact && resources.configuration.screenWidthDp < 900
    private val favoriteColumns get() = if (stacked) FAVORITES_LIMIT else FAVORITES_COLUMNS
    private lateinit var panels: List<View>
    private var artView: View? = null
    private var artDate: TextView? = null
    private var photoColor = COLOR_ACCENT
    private var accent = COLOR_ACCENT
    private lateinit var appRepository: LauncherAppRepository
    private val appIcons by lazy { LauncherIcons(appLoader, mainExecutor) }
    private lateinit var favoritesStore: FavoritesStore
    private lateinit var shortcutManager: SystemShortcutActions
    private lateinit var layoutModeStore: LayoutModeStore
    private lateinit var musicAppStore: MusicAppStore
    private lateinit var wallpaperStore: WallpaperStore
    private lateinit var clockView: TextView
    private lateinit var dateView: TextView
    private lateinit var appCountView: TextView
    private lateinit var favoritesGrid: GridLayout
    private lateinit var classicContent: View
    private lateinit var foreground: LinearLayout
    private lateinit var homeHeader: View
    private var musicPage: MusicPage? = null
    private var pageContainer: FrameLayout? = null
    private var classicPageDot: View? = null
    private var musicPageDot: View? = null
    private lateinit var mediaSessionManager: MediaSessionManager
    private lateinit var outputMixVisualizer: OutputMixVisualizer
    private lateinit var wallpaperView: ImageView
    private lateinit var auroraBackgroundView: AuroraBackgroundView
    private val mediaPanels = mutableListOf<MediaPanelViews>()

    private var activeMediaController: MediaController? = null
    private var mediaSessionListenerRegistered = false
    private var startGeneration = 0
    private var mediaReady = false
    private val reconnect = MediaReconnect()
    private val retryMedia = Runnable { connectToMediaSession() }
    private val mediaConnectionChanged: () -> Unit = {
        if (activityStarted && mediaReady) {
            center?.refreshPermissions?.invoke()
            connectToMediaSession()
        }
    }
    private var activityStarted = false
    private var mediaPlaying = false
    private var mediaDurationMs = 0L
    private var mediaPositionBaseMs = 0L
    private var mediaPositionTimestampMs = 0L
    private var mediaPlaybackSpeed = 0f
    private var lastMediaResyncElapsedMs = 0L
    private var audioTrackUnavailableNotified = false
    private var loadedWallpaperUri: Uri? = null
    private var wallpaperLoadVersion = 0
    private var pendingVehiclePhoto: Long? = null
    private var currentLayoutMode = LayoutMode.CLASSIC

    private var installedApps: List<LaunchableApp> = emptyList()
    private var packageReceiverRegistered = false
    private var appLoadGeneration = 0
    private var appsDirty = true
    private var loadingApps = false
    private var retryScan = true
    private val refreshApps = Runnable {
        if (activityStarted) {
            refreshMappedApps()
            loadInstalledApps()
        }
    }
    private var activeDialog: Dialog? = null

    private val clockUpdater = object : Runnable {
        override fun run() {
            updateClock()
            val delay = MILLIS_PER_MINUTE - (System.currentTimeMillis() % MILLIS_PER_MINUTE)
            mainHandler.postDelayed(this, delay)
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_PACKAGE_REMOVED && !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) {
                intent.data?.schemeSpecificPart?.let { removed ->
                    musicAppStore.removed(removed)
                    if (lastPlayer == removed) lastPlayer = null
                }
            }
            appsDirty = true
            retryScan = true
            appLoadGeneration++
            mainHandler.removeCallbacks(refreshApps)
            if (activityStarted) mainHandler.postDelayed(refreshApps, 350L)
        }
    }

    private val mediaProgressUpdater = object : Runnable {
        override fun run() {
            if (SystemClock.elapsedRealtime() - lastMediaResyncElapsedMs >=
                MEDIA_PROGRESS_RESYNC_INTERVAL_MS
            ) {
                resyncMediaProgress()
            }
            updateMediaProgressUi()
            if (mediaPlaying && activityStarted && artView == null) {
                val interval = if (currentLayoutMode == LayoutMode.MUSIC && musicPage?.controlsVisible == true) 150L else 500L
                mainHandler.postDelayed(this, interval)
            }
        }
    }

    private val mediaControllerCallback = object : MediaController.Callback() {
        override fun onQueueChanged(queue: MutableList<android.media.session.MediaSession.QueueItem>?) {
            musicPage?.updateQueue(queue)
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            updateMediaUi()
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            // Auto mode is already handled by the session list watcher.
            if (!musicAppStore.follow) updateMediaUi()
        }

        override fun onExtrasChanged(extras: Bundle?) {
            updateMediaUi()
        }

        override fun onSessionDestroyed() {
            connectToMediaSession()
        }
    }

    private val activeSessionsListener = MediaSessionManager.OnActiveSessionsChangedListener {
        connectToMediaController(it.orEmpty())
    }

    private val notificationLyricsObserver: () -> Unit = {
        mainHandler.post {
            if (activityStarted && !isFinishing && !isDestroyed) updateMediaUi()
        }
    }

    private lateinit var systemArea: LauncherArea
    private var clearance = DockClearance()

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        if (!CarPlatform.universal) return
        val config = base.resources.configuration
        systemArea = base.launcherArea()
        clearance = base.dockClearance(systemArea)
        val area = clearance.remaining(systemArea)
        val dpi = area.densityForWindow(config.densityDpi)
        if (dpi > 0 && area.width > 0 && area.height > 0 &&
            (dpi != config.densityDpi || area != systemArea || Build.VERSION.SDK_INT >= 35)) {
            applyOverrideConfiguration(android.content.res.Configuration().apply {
                densityDpi = dpi
                screenWidthDp = area.width * 160 / dpi
                screenHeightDp = area.height * 160 / dpi
            })
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        profile = DesktopProfile.load(this)
        appRepository = LauncherAppRepository(this)
        favoritesStore = FavoritesStore(this)
        shortcutManager = SystemShortcutProvider.create(this)
        layoutModeStore = LayoutModeStore(this)
        musicAppStore = MusicAppStore(this)
        wallpaperStore = WallpaperStore(this)
        mediaSessionManager = getSystemService(MediaSessionManager::class.java)
        outputMixVisualizer = OutputMixVisualizer { waveform ->
            if (!isFinishing && !isDestroyed) {
                if (currentLayoutMode == LayoutMode.MUSIC) musicPage?.waveform(waveform)
                else mediaPanels.forEach { it.audioTrack?.updateWaveform(waveform) }
            }
        }
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        setContentView(createHomeView().also { it.fitLauncherInsets(clearance) })
        if (CarPlatform.universal && Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, ::handleLauncherBack)
        }
        renderFavorites()
        if (CarPlatform.universal && savedInstanceState != null) {
            val guide = savedInstanceState.getBoolean("return_guide")
            val general = savedInstanceState.getBoolean("return_general")
            if (guide || general) foreground.post {
                if (!isFinishing && !isDestroyed) showSettingsCenter(general = general, setup = guide)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (CarPlatform.universal) {
            setIntent(intent)
            refreshSetupPrompt()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (reopenGeneral) outState.putBoolean("return_general", true)
        if (reopenGuide) outState.putBoolean("return_guide", true)
    }

    override fun onStart() {
        super.onStart()
        activityStarted = true
        navigation.foreground(true)
        meterPanel?.foreground(true)
        if (useAmap() && navPrefs.getBoolean("listen", true)) navigation.start()
        MediaNotificationListener.launcherVisible(true)
        mainHandler.removeCallbacks(clockUpdater)
        mainHandler.post(clockUpdater)
        mainHandler.removeCallbacks(mediaProgressUpdater)
        ensureMediaProgressTicker()
        registerPackageReceiver()
        MediaNotificationListener.addObserver(notificationLyricsObserver)
        if (CarPlatform.universal) MediaNotificationListener.addConnectionObserver(mediaConnectionChanged)
        if (currentLayoutMode == LayoutMode.MUSIC && musicPage == null) {
            ensureMusicPage()
            musicPage?.visibility = View.VISIBLE
        }
        musicPage?.setActive(currentLayoutMode == LayoutMode.MUSIC)
        val generation = ++startGeneration
        foreground.postOnAnimation {
            foreground.post {
                if (activityStarted && generation == startGeneration && !isDestroyed && !isFinishing) {
                    configureStatus()
                    refreshMappedApps()
                    if (!CarPlatform.universal) appLoader.execute {
                        val detected = readVehicleName(applicationContext)
                        mainHandler.post {
                            if (activityStarted && generation == startGeneration && !isDestroyed && !isFinishing) {
                                detectedName = detected
                                updateVehicleTitle()
                            }
                        }
                    }
                    mediaReady = true
                    connectToMediaSession()
                    loadInstalledApps()
                    loadWallpaperAsync()
                }
            }
        }
    }

    override fun onStop() {
        activityStarted = false
        mediaReady = false
        mainHandler.removeCallbacks(retryMedia)
        reconnect.reset()
        if (CarPlatform.universal) MediaNotificationListener.removeConnectionObserver(mediaConnectionChanged)
        navigation.foreground(false)
        meterPanel?.foreground(false)
        status.monitor(false)
        closeArt()
        musicPage?.setActive(false)
        appLoadGeneration++
        updateOutputMixVisualizerState()
        mainHandler.removeCallbacks(refreshApps)
        mainHandler.removeCallbacks(clockUpdater)
        mainHandler.removeCallbacks(mediaProgressUpdater)
        MediaNotificationListener.removeObserver(notificationLyricsObserver)
        val musicPackages = if (IslandSettings(this).enabled) {
            installedApps.filter(::isLikelyMusicApp).mapTo(mutableSetOf()) { it.component.packageName }
        } else emptySet()
        val current = currentPlayer()
        disconnectMediaSession()
        MediaNotificationListener.setObservedPackage(null)
        MediaNotificationListener.launcherVisible(false, current, musicPackages)
        super.onStop()
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level < android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) return
        if (!activityStarted || currentLayoutMode == LayoutMode.CLASSIC) {
            musicPage?.let {
                it.setActive(false)
                it.release()
                pageContainer?.removeView(it)
            }
            musicPage = null
        }
        if (!activityStarted || currentLayoutMode == LayoutMode.MUSIC) {
            mediaPanels.forEach { it.artwork?.setImageDrawable(null) }
            wallpaperView.setImageDrawable(null)
            loadedWallpaperUri = null
        }
        if (!activityStarted) {
            wallpaperLoadVersion++
            mediaPanels.forEach {
                it.musicAppIcon?.tag = null
                it.musicAppIcon?.setImageDrawable(null)
            }
            appIcons.clear()
            installedApps = emptyList()
            appsDirty = true
            favoritesGrid.removeAllViews()
        }
    }

    override fun onDestroy() {
        // Dialog 的窗口挂在 WindowManager 上，Activity 销毁前不主动关闭会报 WindowLeaked。
        confirmation?.dismiss()
        runCatching { activeDialog?.dismiss() }
        activeDialog = null
        meterPanel?.stop()
        navigation.diagnostics = null
        navigation.stop()
        outputMixVisualizer.stop()
        if (packageReceiverRegistered) {
            unregisterReceiver(packageReceiver)
            packageReceiverRegistered = false
        }
        pendingVehiclePhoto?.let(VehiclePhotos::cancel)
        musicPage?.release()
        appIcons.clear()
        appLoader.shutdownNow()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (CarPlatform.universal && requestCode == AUDIO_TRACK_PERMISSION_REQUEST_CODE &&
            grantResults.isNotEmpty()) {
            platformPrefs().edit().putBoolean("audio_denied",
                grantResults.first() != PackageManager.PERMISSION_GRANTED).apply()
        }
        center?.refreshPermissions?.invoke()
        when (requestCode) {
            AUDIO_TRACK_PERMISSION_REQUEST_CODE -> {
                if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                    audioTrackUnavailableNotified = false
                    updateOutputMixVisualizerState()
                } else {
                    LauncherToast.show(this, R.string.audio_track_permission_denied)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() = handleLauncherBack()

    private fun handleLauncherBack() {
        if (closeArt()) return
        if (currentLayoutMode == LayoutMode.MUSIC && musicPage?.closePicker() != true) {
            applyLayoutMode(LayoutMode.CLASSIC, persist = true)
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == EXPORT_DIAGNOSTICS) {
            val report = pendingReport
            pendingReport = null
            val destination = data?.data
            if (resultCode != RESULT_OK || destination == null) {
                LauncherToast.show(this, R.string.diag_cancel)
            } else if (report == null) {
                LauncherToast.show(this, R.string.diag_failed)
            } else {
                LauncherToast.show(this, R.string.diag_exporting)
                appLoader.execute {
                    val written = runCatching {
                        requireNotNull(contentResolver.openOutputStream(destination, "wt")).use {
                            report.write(applicationContext, it)
                        }
                    }.isSuccess
                    mainHandler.post {
                        if (!isFinishing && !isDestroyed) LauncherToast.show(this,
                            if (written) R.string.diag_saved else R.string.diag_failed)
                    }
                }
            }
            return
        }
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        if (requestCode == IMPORT_CONFIG || requestCode == EXPORT_CONFIG) {
            transferBackup(uri, requestCode == IMPORT_CONFIG)
            return
        }
        if (requestCode == VEHICLE_PHOTO && CarPlatform.universal) {
            val token = VehiclePhotos.begin()
            pendingVehiclePhoto = token
            appLoader.execute {
                val saved = VehiclePhotos.save(applicationContext, uri, token)
                mainHandler.post {
                    if (pendingVehiclePhoto != token) return@post
                    pendingVehiclePhoto = null
                    if (isDestroyed || isFinishing || !VehiclePhotos.current(token)) return@post
                    if (saved) {
                        vehicle.show(profile, accent)
                        if (center?.findViewById<View>(R.id.platform_photo) != null) center?.select()
                    }
                    LauncherToast.show(this, if (saved) R.string.platform_photo_ok else R.string.vehicle_failed)
                }
            }
            return
        }
        if (requestCode != WALLPAPER_REQUEST_CODE && requestCode != MUSIC_PHOTO) return
        val readPermissionGranted =
            data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0
        val persisted = readPermissionGranted && runCatching {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }.isSuccess
        if (!persisted) {
            LauncherToast.show(this, R.string.wallpaper_failed)
            return
        }
        if (requestCode == MUSIC_PHOTO) {
            appLoader.execute {
                val image = decodeWallpaperBitmap(uri, 1280, 530)
                val ok = runCatching {
                    requireNotNull(image)
                    val temp = java.io.File(filesDir, "music-temp.jpg")
                    temp.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 88, it)) }
                    check(temp.renameTo(java.io.File(filesDir, "music-photo.jpg")))
                }.isSuccess
                mainHandler.post {
                    if (wallpaperStore.load() != uri) releaseWallpaperPermission(uri)
                    if (isDestroyed || isFinishing) return@post
                    if (ok) {
                        profile = profile.copy(options = profile.options.with(Option.BACKGROUND, 1))
                        profile.save(this)
                        musicPage?.configure(profile.effectiveOptions, isNight(), true)
                        if (center?.detailTitle == R.string.music_setup) {
                            center?.back()
                            showOptions(false)
                        }
                    }
                    LauncherToast.show(this, if (ok) R.string.music_background_set else R.string.wallpaper_failed)
                }
            }
            return
        }
        validateAndCommitWallpaper(uri)
    }

    private fun validateAndCommitWallpaper(uri: Uri) {
        val previousUri = wallpaperStore.load()
        val loadVersion = ++wallpaperLoadVersion
        val targetWidth = resources.displayMetrics.widthPixels
        val targetHeight = resources.displayMetrics.heightPixels
        appLoader.execute {
            val bitmap = decodeWallpaperBitmap(uri, targetWidth, targetHeight)
            val color = bitmap?.let(::wallpaperAccent) ?: COLOR_ACCENT
            mainHandler.post {
                if (loadVersion != wallpaperLoadVersion || isFinishing || isDestroyed) {
                    if (uri != wallpaperStore.load()) releaseWallpaperPermission(uri)
                    return@post
                }
                if (bitmap == null) {
                    if (uri != previousUri) releaseWallpaperPermission(uri)
                    LauncherToast.show(this, R.string.wallpaper_failed)
                    return@post
                }

                wallpaperStore.save(uri)
                refreshWallpaper?.invoke()
                previousUri?.takeIf { it != uri }?.let(::releaseWallpaperPermission)
                wallpaperView.setImageBitmap(bitmap)
                wallpaperView.visibility = View.VISIBLE
                auroraBackgroundView.setWallpaperStyle(WallpaperSelection.AURORA)
                auroraBackgroundView.setWallpaperActive(true)
                loadedWallpaperUri = uri
                photoColor = color
                updateAppearance()
                fadeWallpaper()
                LauncherToast.show(this, R.string.wallpaper_selected)
            }
        }
    }

    private fun decodeWallpaperBitmap(uri: Uri, targetWidth: Int, targetHeight: Int): Bitmap? =
        runCatching {
            val source = ImageDecoder.createSource(contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val targetSize = calculateWallpaperDecodeSize(
                    info.size.width,
                    info.size.height,
                    targetWidth,
                    targetHeight
                )
                if (targetSize.first != info.size.width || targetSize.second != info.size.height) {
                    decoder.setTargetSize(targetSize.first, targetSize.second)
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }.getOrNull()

    private fun configureStatus() {
        status.motion = profile.effectiveOptions.motion
        status.monitor(activityStarted && artView == null && profile.options[Option.ALERT] == 0)
    }

    private fun showSystemStatus() {
        val controls = DesktopControls(this, accent)
        val section = section(R.string.status_title, R.string.status_hint,
            R.drawable.ic_settings, controls, 0.66f, 0.86f)
        controls.status(status.snapshot()) { choice ->
            if (center == null) section.close()
            when (choice) {
                R.string.meter_title -> showMeterDiagnostics()
                R.string.nav_diagnostics -> showNavigationDiagnostics()
                R.string.status_files -> shortcutManager.openStorageCleanup()
                R.string.car_settings -> shortcutManager.openCarSettings()
                else -> runCatching { startActivity(Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)) }
                    .onFailure { LauncherToast.show(this, R.string.app_unavailable) }
            }
        }
        section.show()
    }

    private fun showOptions(garage: Boolean) {
        val controls = DesktopControls(this, accent)
        val tabs = if (garage) null else LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val preview = if (garage) VehicleHeroView(this, appLoader) {} else null
        val body = if (preview == null) controls else LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            preview.id = View.NO_ID
            preview.isClickable = false
            preview.contentDescription = null
            addView(preview, linearParams(0, dp(264), 0.9f).apply { marginEnd = dp(24) })
            addView(controls, linearParams(0, MATCH_PARENT, 1.45f))
        }
        val section = section(
            if (garage) R.string.garage_title else R.string.music_setup,
            if (garage) R.string.garage_hint else R.string.music_setup_hint,
            if (garage) R.drawable.ic_home else R.drawable.ic_music, body, 0.84f, if (garage) 0.78f else 0.81f,
            headerActions = tabs
        )
        fun commit(options: CabinOptions) {
            val updated = profile.copy(
                options = options, rear = options[Option.ANGLE] in listOf(1, 4),
                carMotion = if (garage) options[Option.LIGHT] != 0 else profile.carMotion
            )
            if (!garage) MusicThemeStore(this).autoHide = options[Option.DELAY] != 4
            if (garage && CarPlatform.universal && (options[Option.ANGLE] != profile.options[Option.ANGLE] ||
                    options[Option.COLOR] != profile.options[Option.COLOR])) {
                VehiclePhotos.display(this@MainActivity, false)
            }
            saveProfile(updated)
        }
        val initial = if (garage) profile else profile.copy(
            options = profile.options.with(Option.DELAY, profile.options.hideChoice(MusicThemeStore(this).autoHide))
        )
        controls.customize(initial, garage, { options ->
            preview?.show(profile.copy(options = options, carMotion = true), accent)
        }, {
            if (garage || center == null) section.close()
            openWallpaperPicker(if (garage) VEHICLE_PHOTO else MUSIC_PHOTO)
        }, tabs, musicPage?.waveColor ?: accent, detectedName, ::commit) {
            section.close()
            status.display(getString(R.string.status_applied))
        }
        section.show()
    }

    private fun isNight() = profile.night(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY))

    private fun sceneSettings(dialog: Dialog, controls: DesktopControls) {
        controls.scenes(profile.art, {
            dialog.dismiss()
            if (activeMediaController?.playbackState?.state == PlaybackState.STATE_PAUSED) {
                runCatching { activeMediaController?.transportControls?.play() }
            }
            shortcutManager.openAmap()
        }, { theme ->
            dialog.dismiss()
            ensureMusicPage()
            musicPage?.selectTheme(theme)
            applyLayoutMode(LayoutMode.MUSIC, true)
        }, { style ->
            dialog.dismiss()
            showArt(style)
        })
    }

    private fun showArt(style: ArtStyle) {
        profile = profile.copy(art = style)
        profile.save(this)
        val root = findViewById<FrameLayout>(android.R.id.content)
        val art = FrameLayout(this).apply {
            id = R.id.desktop_art
            setBackgroundColor(Color.BLACK)
            contentDescription = getString(R.string.art_exit)
            setOnClickListener { closeArt() }
        }
        status.monitor(false)
        artView = art
        foreground.visibility = View.INVISIBLE
        mainHandler.removeCallbacks(mediaProgressUpdater)
        updateOutputMixVisualizerState()
        if (style != ArtStyle.MINIMAL) {
            val photo = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
            art.addView(photo, frameParams(MATCH_PARENT, MATCH_PARENT))
            val image = if (style == ArtStyle.SPACE) R.drawable.music_space else R.drawable.music_lake
            appLoader.execute {
                val bitmap = android.graphics.BitmapFactory.decodeResource(resources, image)
                mainHandler.post { if (artView === art) photo.setImageBitmap(bitmap) }
            }
        }
        val center = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0x33000000)
        }
        val ink = if (style == ArtStyle.MINIMAL) 0xffffbd79.toInt() else Color.WHITE
        center.addView(android.widget.TextClock(this).apply {
            format12Hour = "HH:mm"
            format24Hour = "HH:mm"
            gravity = Gravity.CENTER
            textSize = 150f
            setTextColor(ink)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setShadowLayer(12f, 0f, 3f, Color.BLACK)
        }, linearParams(MATCH_PARENT, WRAP_CONTENT))
        artDate = textView(28f, ink).apply {
            text = dateView.text
            gravity = Gravity.CENTER
            setShadowLayer(12f, 0f, 3f, Color.BLACK)
        }
        center.addView(artDate, linearParams(MATCH_PARENT, WRAP_CONTENT))
        art.addView(center, frameParams(MATCH_PARENT, MATCH_PARENT))
        art.addView(textView(18f, Color.LTGRAY).apply {
            setText(R.string.art_exit)
            gravity = Gravity.CENTER
        }, FrameLayout.LayoutParams(MATCH_PARENT, dp(76), Gravity.BOTTOM))
        root.addView(art, frameParams(MATCH_PARENT, MATCH_PARENT))
    }

    private fun closeArt(): Boolean {
        val art = artView ?: return false
        (art.parent as? ViewGroup)?.removeView(art)
        artView = null
        artDate = null
        foreground.visibility = View.VISIBLE
        if (activityStarted) {
            configureStatus()
            updateMediaUi()
        }
        return true
    }

    @Suppress("DEPRECATION")
    private fun chooseBackup(importing: Boolean) {
        val action = if (importing) Intent.ACTION_OPEN_DOCUMENT else Intent.ACTION_CREATE_DOCUMENT
        val intent = Intent(action).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = if (importing) "*/*" else "application/json"
            if (!importing) putExtra(Intent.EXTRA_TITLE, "${CarPlatform.filePrefix}-launcher.json")
        }
        runCatching { startActivityForResult(intent, if (importing) IMPORT_CONFIG else EXPORT_CONFIG) }
            .onFailure { LauncherToast.show(this, R.string.backup_failed) }
    }

    private fun transferBackup(uri: Uri, importing: Boolean) {
        val export = if (importing) null else DesktopBackup.capture(this)
        appLoader.execute {
            val result = runCatching {
                if (export != null) {
                    requireNotNull(contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use {
                        it.write(export.encode())
                    }
                    null
                } else {
                    requireNotNull(contentResolver.openInputStream(uri)).bufferedReader().use { reader ->
                        val buffer = CharArray(MAX_BACKUP_CHARS + 1)
                        var length = 0
                        while (length < buffer.size) {
                            val count = reader.read(buffer, length, buffer.size - length)
                            if (count <= 0) break
                            length += count
                        }
                        DesktopBackup.decode(String(buffer, 0, length))
                    }
                }
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                val backup = result.getOrNull()
                when {
                    result.isFailure -> LauncherToast.show(this,
                        if (importing) R.string.backup_invalid else R.string.backup_failed)
                    backup == null -> LauncherToast.show(this, R.string.backup_success)
                    else -> confirmRestore(backup)
                }
            }
        }
    }

    private fun confirmRestore(backup: DesktopBackup) {
        confirmation = android.app.AlertDialog.Builder(this)
            .setTitle(R.string.desktop_import)
            .setMessage(getString(R.string.backup_prompt, backup.favorites.size,
                backup.musicPackage.ifBlank { getString(R.string.backup_no_app) }))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.desktop_import) { _, _ ->
                val oldWallpaper = wallpaperStore.load()
                appLoadGeneration++
                wallpaperLoadVersion++
                backup.restore(this)
                if (backup.wallpaper != WallpaperSelection.CUSTOM) {
                    oldWallpaper?.let(::releaseWallpaperPermission)
                }
                recreate()
            }.show()
    }

    private var center: SettingsCenter? = null
    private var setupPrompt: View? = null
    private var confirmation: Dialog? = null
    private var refreshWallpaper: (() -> Unit)? = null

    private class Section(val show: () -> Unit, val close: () -> Unit)

    // Desktop shortcuts use their original dialog. Inside settings, keep the same window.
    private fun section(
        titleRes: Int, subtitleRes: Int, iconRes: Int, content: View,
        widthFraction: Float = 0.9f, heightFraction: Float = 0.84f, headerActions: View? = null
    ): Section {
        val host = center
        if (host != null) return Section(
            { host.detail(titleRes, content, headerActions) },
            { host.back() }
        )
        val dialog = createLauncherDialog(titleRes, subtitleRes, iconRes, content,
            widthFraction, heightFraction, headerActions)
        return Section(dialog::show, dialog::dismiss)
    }

    private fun openOverlaySettings() {
        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
        if (CarPlatform.universal) {
            openAccessSettings(intent, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION), appDetails())
            return
        }
        runCatching { startActivity(intent) }
            .recoverCatching { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)) }
            .onFailure { LauncherToast.show(this, R.string.media_settings_failed) }
    }

    private fun external(intent: Intent) {
        runCatching { startActivity(intent) }
            .onFailure { LauncherToast.show(this, R.string.app_unavailable) }
    }

    override fun onResume() {
        super.onResume()
        center?.refreshPermissions?.invoke()
        if (CarPlatform.universal && mediaReady) connectToMediaSession()
    }

    private fun saveProfile(next: DesktopProfile, refreshMusic: Boolean = false) {
        val rearrange = next.order != profile.order
        val effectsChanged = profile.effectiveOptions.motion != next.effectiveOptions.motion ||
            profile.performance != next.performance || refreshMusic
        val statusChanged = effectsChanged || profile.options[Option.ALERT] != next.options[Option.ALERT]
        profile = next
        next.save(this)
        if (rearrange) arrangePanels(classicContent as LinearLayout)
        if (statusChanged) configureStatus()
        if (refreshMusic) musicPage?.configure(next.effectiveOptions, isNight(), true)
        updateAppearance()
        if (effectsChanged) updateOutputMixVisualizerState()
    }

    private fun permissionsPage(panel: SettingsCenter) {
        val page = SettingsList(this, accent)
        page.note(if (CarPlatform.universal) R.string.setup_audio_info else R.string.center_enable_hint)
        val listener = page.entry(R.string.island_listener, viewId = R.id.setup_listener,
            click = ::openMediaAccessSettings)
        val overlay = page.entry(R.string.island_overlay, viewId = R.id.setup_overlay,
            click = ::openOverlaySettings)
        val usage = page.entry(R.string.island_usage, viewId = R.id.setup_usage) { openUsageAccess() }
        val audio = page.entry(R.string.center_audio, viewId = R.id.setup_audio) {
            when {
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                    requestAudioTrackPermission()
                CarPlatform.universal -> openAccessSettings(appDetails())
                else -> external(appDetails())
            }
        }
        panel.detail(R.string.center_permissions, page) {
            val access = launcherAccess(if (CarPlatform.universal) notificationGrant() else hasNotificationAccess())
            fun label(allowed: Boolean?) = when (allowed) {
                true -> R.string.center_allowed
                false -> R.string.center_grant
                null -> R.string.setup_unknown
            }
            listener.setText(label(access.notifications))
            overlay.setText(label(access.overlay))
            usage.setText(label(access.usage))
            audio.setText(if (access.audio == false && needsAudioSettings()) R.string.setup_app_details
                else label(access.audio))
        }
    }

    private fun confirmReset(title: Int, reset: () -> Unit) {
        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(if (title == R.string.center_reset) R.string.center_reset_hint else R.string.center_reset_module)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(title) { _, _ ->
                reset()
                if (title != R.string.center_reset) center?.select()
            }
            .create()
        confirmation = dialog
        dialog.show()
    }

    private fun restoreDefaults() {
        val old = wallpaperStore.load()
        if (CarPlatform.universal) {
            VehiclePhotos.remove(this)
            platformPrefs().edit().clear().apply()
        }
        appLoadGeneration++
        wallpaperLoadVersion++
        DesktopBackup(
            DesktopProfile.defaults(), emptyList(), "", WallpaperSelection.AURORA, AudioTrackStyle.LINE,
            MusicTheme.WILDERNESS, motion = true, autoHide = true, page = LayoutMode.CLASSIC,
            island = IslandBackup(IslandStyle(), IslandRule(), false), navigation = true
        ).restore(this)
        old?.let(::releaseWallpaperPermission)
        recreate()
    }

    private fun showScenes() {
        val controls = DesktopControls(this, accent)
        val dialog = createLauncherDialog(R.string.desktop_scenes, R.string.scenes_hint,
            R.drawable.ic_wallpaper, controls, 0.76f, 0.65f)
        sceneSettings(dialog, controls)
        dialog.show()
    }

    private fun deleteVehiclePhoto() {
        confirmation = android.app.AlertDialog.Builder(this)
            .setTitle(R.string.vehicle_delete)
            .setMessage(R.string.vehicle_delete_hint)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.vehicle_delete) { _, _ ->
                VehiclePhotos.remove(this)
                vehicle.show(profile, accent)
                center?.select()
            }.show()
    }

    private fun chooseTarget(slot: CarShortcut?) {
        lateinit var page: Section
        val picker = ShortcutPicker(this, slot, appLoader, save = { component ->
            val key = requireNotNull(slot)
            platformPrefs().edit().putString(key.name, component?.flattenToString()).apply()
            if (key == CarShortcut.NAVIGATION) {
                if (useAmap() && navPrefs.getBoolean("listen", true)) navigation.start() else navigation.stop()
                refreshNavigationTarget()
            }
            refreshShortcuts()
            page.close()
        }, hiddenChanged = {
            appsDirty = true
            appLoadGeneration++
            loadInstalledApps()
        })
        page = section(slot?.label ?: R.string.platform_hidden, R.string.platform_hint,
            slot?.icon ?: R.drawable.ic_apps, picker)
        page.show()
    }

    private var refreshMappings: (() -> Unit)? = null

    private fun refreshMappedApps() {
        if (!CarPlatform.universal) return
        refreshNavigationTarget()
        refreshMappings?.invoke()
        center?.takeIf { it.detailTitle == R.string.platform_guide }?.refreshPermissions?.invoke()
        activeDialog?.findViewById<ShortcutPicker>(R.id.platform_picker_view)?.reload()
    }

    private fun platformSettings(host: SettingsCenter) {
        val page = SettingsList(this, accent)
        page.note(R.string.platform_hint)
        val summaries = CarShortcut.entries.associateWith { slot ->
            page.entry(slot.label) { chooseTarget(slot) }
        }
        page.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                refreshMappings = {
                    summaries.forEach { (slot, value) -> value.text = shortcutSummary(slot) }
                }
                refreshMappings?.invoke()
            }
            override fun onViewDetachedFromWindow(v: View) {
                refreshMappings = null
            }
        })
        page.entry(R.string.platform_hidden) { chooseTarget(null) }
        if (Build.VERSION.SDK_INT >= 29) {
            page.entry(R.string.center_home, getString(R.string.platform_system_boot), R.id.platform_home_role) {
                chooseHome()
            }
        } else {
            page.toggle(R.string.platform_boot, CarPlatform.bootEnabled(this), R.id.platform_boot) {
                platformPrefs().edit().putBoolean("boot", it).apply()
            }
        }
        page.note(R.string.platform_mappings)
        host.detail(R.string.platform_apps, page)
    }

    private fun refreshSetupPrompt() {
        val prompt = setupPrompt ?: return
        val show = needsSetup(intent?.hasCategory(Intent.CATEGORY_HOME) == true)
        prompt.visibility = if (show) View.VISIBLE else View.GONE
        badge.visibility = if (show) View.GONE else View.VISIBLE
        welcome.visibility = badge.visibility
    }

    private fun dockSettings(panel: SettingsCenter) {
        val fromGuide = panel.detailTitle == R.string.platform_guide
        val controls = SettingsList(this, accent)
        controls.dockControls(clearance, systemArea) { next ->
            platformPrefs().edit().putInt("dock_x", next.horizontal)
                .putInt("dock_y", next.vertical).apply()
            reopenGuide = fromGuide
            reopenGeneral = !fromGuide
            recreate()
        }
        panel.detail(R.string.dock_clearance, controls)
    }

    private fun platformGuide(host: SettingsCenter) {
        val page = SettingsList(this, accent)
        val area = if (foreground.width > 0 && foreground.height > 0)
            LauncherArea(foreground.width, foreground.height) else clearance.remaining(systemArea)
        val display = getString(R.string.platform_display, area.width, area.height,
            resources.displayMetrics.densityDpi, getString(screen.label))
        page.note(R.string.setup_intro)
        page.info(getString(R.string.setup_display, Build.VERSION.RELEASE, display), R.id.setup_display)
        page.entry(R.string.dock_clearance, getString(R.string.setup_fit)) { dockSettings(host) }
        val factory = page.entry(R.string.factory_launcher, viewId = R.id.setup_factory) {
            chooseTarget(CarShortcut.HOME)
        }
        val nav = page.entry(R.string.platform_nav, viewId = R.id.setup_nav) { selectNavigationApp() }
        page.entry(R.string.setup_apps, getString(R.string.setup_app_hint), R.id.platform_apps) {
            platformSettings(host)
        }
        val media = page.entry(R.string.setup_access, viewId = R.id.center_permissions) { permissionsPage(host) }
        val island = page.entry(R.string.setup_island, viewId = R.id.setup_island) { permissionsPage(host) }
        page.note(R.string.setup_home_hint)
        val home = page.entry(R.string.center_home, viewId = R.id.setup_home) { chooseHome() }
        page.note(if (Build.VERSION.SDK_INT >= 29) R.string.setup_home_new else R.string.setup_home_old)
        val finish = dialogActionButton(R.string.setup_finish, true).apply {
            id = R.id.setup_finish
            setOnClickListener {
                platformPrefs().edit().putBoolean("guided", true).remove("guide_skipped").apply()
                refreshSetupPrompt()
                activeDialog?.dismiss()
            }
        }
        var checkVersion = 0
        host.detail(R.string.platform_guide, page, finish) {
            val access = launcherAccess()
            val version = ++checkVersion
            if (mappedApp(CarShortcut.HOME) != null) {
                factory.text = shortcutSummary(CarShortcut.HOME)
            } else {
                factory.setText(R.string.setup_factory_missing)
                appLoader.execute {
                    val count = runCatching { applicationContext.launchTargets(true).size }.getOrNull()
                    mainHandler.post {
                        if (version != checkVersion || !page.isAttachedToWindow || isDestroyed) return@post
                        factory.text = when (count) {
                            null -> getString(R.string.setup_unknown)
                            0 -> getString(R.string.setup_no_home)
                            else -> getString(R.string.setup_home_count, count)
                        }
                    }
                }
            }
            nav.text = shortcutSummary(CarShortcut.NAVIGATION)
            media.setText(when (access.notifications) {
                true -> R.string.setup_media_on
                false -> R.string.setup_media_off
                null -> R.string.setup_unknown
            })
            island.setText(access.islandStatus(IslandSettings(this).rule.mode != IslandMode.ALL))
            home.setText(when (currentHomeStatus()) {
                true -> R.string.center_default
                false -> R.string.setup_home_manual
                null -> R.string.setup_unknown
            })
        }
    }

    internal fun selectNavigationApp() {
        chooseTarget(CarShortcut.NAVIGATION)
    }

    private var missingNavigation = false

    private fun refreshNavigationTarget() {
        if (!CarPlatform.universal) return
        val amap = useAmap()
        val mapped = mappedApp(CarShortcut.NAVIGATION)
        val target = mapped?.let { resolveShortcut(CarShortcut.NAVIGATION, it) }
        val missing = if (mapped != null) target == null else
            appRepository.installedLaunchablePackages.isNotEmpty() &&
                AMAP_PACKAGE !in appRepository.installedLaunchablePackages
        missingNavigation = missing
        navigationButton.setText(when {
            missing -> R.string.platform_picker
            amap -> R.string.amap_open_full
            else -> R.string.platform_open
        })
        if (missing || !amap || navigation.current == null) {
            lastGuide = null
            routeTitle.text = when {
                missing -> getString(R.string.platform_nav)
                target != null -> target.label
                else -> getString(R.string.amap)
            }
            routeHint.setText(when {
                missing && mapped != null -> R.string.platform_missing_nav
                missing -> R.string.platform_choose_nav
                amap -> R.string.dashboard_navigation_hint
                else -> R.string.platform_map_hint
            })
            navigationLabel.setText(R.string.dashboard_navigation_status)
        } else renderGuide()
    }

    private val shortcutBar by lazy { LinearLayout(this) }

    private fun refreshShortcuts() {
        if (!CarPlatform.universal) return
        secondaryActions.removeAll { it.parent === shortcutBar }
        shortcutBar.removeAllViews()
        fun add(slot: CarShortcut?, label: Int, icon: Int, click: () -> Unit) {
            val button = quickActionButton(label, icon, action = click).apply {
                setSingleLine()
                ellipsize = android.text.TextUtils.TruncateAt.END
                textSize = 16f
                if (slot != null) setOnLongClickListener { chooseTarget(slot); true }
            }
            shortcutBar.addView(button, linearParams(0, MATCH_PARENT, 1f).apply { marginEnd = dp(6) })
        }
        add(CarShortcut.HOME, if (mappedApp(CarShortcut.HOME) == null) R.string.platform_home else R.string.factory_launcher,
            R.drawable.ic_home) { shortcutManager.openFactoryLauncher() }
        for (slot in listOf(CarShortcut.BLUETOOTH, CarShortcut.RADIO, CarShortcut.PHONE)) {
            val component = mappedApp(slot) ?: continue
            add(slot, slot.label, slot.icon) {
                runCatching { startActivity(mappedIntent(slot, component)) }
                    .onFailure { chooseTarget(slot) }
            }
        }
        if (shortcutBar.childCount == 1) {
            add(null, R.string.platform_apps_short, R.drawable.ic_apps) { showSettingsCenter(openMappings = true) }
        }
        if (shortcutBar.childCount >= 3 || narrow) {
            for (i in 0 until shortcutBar.childCount) {
                (shortcutBar.getChildAt(i) as Button).apply {
                    setCompoundDrawables(null, null, null, null)
                    setPadding(dp(3), 0, dp(3), 0)
                }
            }
        }
    }

    private fun showSettingsCenter(openMappings: Boolean = false, general: Boolean = false, setup: Boolean = false) {
        val panel = SettingsCenter(this, accent)
        val dialog = createLauncherDialog(R.string.center_title, R.string.center_hint,
            R.drawable.ic_settings, panel, 1f, 1f)
        center = panel
        dialog.setOnDismissListener {
            if (center === panel) center = null
            if (activeDialog === dialog) activeDialog = null
        }
        // On Android 16 the same Back action can reach both the key listener and dispatcher.
        if (!CarPlatform.universal || Build.VERSION.SDK_INT < 36) {
            dialog.setOnKeyListener { _, key, event ->
                key == android.view.KeyEvent.KEYCODE_BACK &&
                    event.action == android.view.KeyEvent.ACTION_UP && panel.back()
            }
        }
        fun page(build: SettingsList.() -> Unit) = SettingsList(this, accent).apply(build)
        fun labels(array: Int) = resources.getStringArray(array).toList()
        panel.tab(R.id.desktop_settings, R.string.center_desktop, R.drawable.ic_home) {
            page {
                if (needsSetup(homeLaunch = false)) {
                    entry(R.string.platform_guide, getString(R.string.platform_setup), R.id.platform_guide) {
                        platformGuide(panel)
                    }
                }
                layouts(profile.order) { saveProfile(profile.copy(order = it)) }
                entry(R.string.wallpaper_and_audio, viewId = R.id.personalization_appearance) {
                    panel.detail(R.string.wallpaper_and_audio, wallpaperSettings())
                }
                entry(R.string.favorites, getString(R.string.center_count, favoritesStore.current().size, FAVORITES_LIMIT)) {
                    showAppDrawer(manage = true)
                }
                entry(R.string.garage_title, vehicleTitle.text.toString()) { showOptions(true) }
                if (CarPlatform.universal) {
                    val stored = platformPrefs().contains("photo")
                    val showing = vehiclePhotoVersion() > 0
                    entry(R.string.platform_photo, getString(when {
                        showing -> R.string.vehicle_active
                        stored -> R.string.vehicle_kept
                        else -> R.string.vehicle_builtin
                    }), R.id.platform_photo) { openWallpaperPicker(VEHICLE_PHOTO) }
                    if (stored) {
                        entry(if (showing) R.string.platform_remove else R.string.vehicle_resume) {
                            VehiclePhotos.display(this@MainActivity, !showing)
                            vehicle.show(profile, accent)
                            panel.select()
                        }
                        if (showing) toggle(R.string.vehicle_fill, platformPrefs().getBoolean("photo_fill", false),
                            R.id.vehicle_fill) { fill ->
                            platformPrefs().edit().putBoolean("photo_fill", fill).apply()
                            vehicle.show(profile, accent)
                        }
                        entry(R.string.vehicle_delete) { deleteVehiclePhoto() }
                    }
                }
                entry(R.string.center_more, viewId = R.id.center_more) {
                    panel.detail(R.string.center_more, page {
                        toggle(R.string.desktop_tint, profile.adaptiveColor) {
                            saveProfile(profile.copy(adaptiveColor = it))
                        }
                        toggle(R.string.badge_title, profile.options[Option.ALERT] == 0) {
                            saveProfile(profile.copy(options = profile.options.with(Option.ALERT, if (it) 0 else 1)))
                        }
                        if (profile.performance == Performance.BALANCED) {
                            toggle(R.string.motion_title, profile.options.motion) {
                                saveProfile(profile.copy(options = profile.options.with(Option.MOTION, if (it) 0 else 1)))
                            }
                        }
                        entry(R.string.desktop_restore_layout) {
                            saveProfile(profile.copy(order = PanelOrder.CLASSIC))
                            panel.back()
                        }
                    })
                }
            }
        }
        panel.tab(R.id.center_music, R.string.center_music, R.drawable.ic_music) {
            val store = MusicThemeStore(this)
            val options = profile.options
            page {
                val pkg = musicAppStore.selectedPackage()
                val source = if (musicAppStore.follow) getString(R.string.music_auto)
                    else installedApps.firstOrNull { it.component.packageName == pkg }?.label
                        ?: pkg ?: getString(R.string.backup_no_app)
                entry(R.string.center_source, source) { showMusicAppSelector() }
                entry(R.string.music_themes, getString(options.theme(isNight(), store.theme).label)) {
                    panel.detail(R.string.music_themes, settingsThemes(store))
                }
                choose(R.string.center_lyrics, labels(R.array.center_lyric_choices),
                    LyricPreset.entries.indexOfFirst { it.matches(options) }) {
                    saveProfile(profile.copy(options = LyricPreset.entries[it].applyTo(profile.options)))
                }
                choose(R.string.center_effects, labels(R.array.center_effect_choices),
                    MusicEffects.entries.indexOfFirst { it.matches(options, store.motion) }) {
                    val preset = MusicEffects.entries[it]
                    store.motion = preset != MusicEffects.STILL
                    saveProfile(profile.copy(options = preset.applyTo(profile.options)), refreshMusic = true)
                }
                choose(R.string.center_delay, labels(R.array.hide_times),
                    options.hideChoice(store.autoHide)) {
                    store.autoHide = it != 4
                    saveProfile(profile.copy(options = profile.options.with(Option.DELAY, it)), refreshMusic = true)
                }
                entry(R.string.center_more, getString(R.string.center_advanced)) { showOptions(false) }
                if (!profile.effectiveOptions.motion) note(R.string.center_fast_hint)
                entry(R.string.center_reset_music) {
                    confirmReset(R.string.center_reset_music) {
                        store.theme = MusicTheme.WILDERNESS
                        store.motion = true
                        store.autoHide = true
                        val keep = profile.options.values.filterKeys { it.ordinal < Option.SIZE.ordinal }
                        val defaults = MusicEffects.LIGHT.applyTo(profile.options.copy(values = keep))
                        saveProfile(profile.copy(options = defaults), refreshMusic = true)
                    }
                }
            }
        }
        panel.tab(R.id.island_tab, R.string.island_title, R.drawable.ic_music_heart) {
            val island = IslandSettingsView(this, accent, ::hasNotificationAccess, ::openMediaAccessSettings,
                ::openOverlaySettings) {
                confirmReset(R.string.center_reset_island) {
                    IslandBackup(IslandStyle(), IslandRule(), false).restore(this)
                }
            }
            panel.refreshPermissions = island::refresh
            island
        }
        panel.tab(R.id.center_general, R.string.center_general, R.drawable.ic_settings) {
            page {
                if (CarPlatform.universal) {
                    entry(R.string.platform_apps, viewId = R.id.platform_apps) { platformSettings(panel) }
                    entry(R.string.platform_guide, viewId = R.id.platform_guide) { platformGuide(panel) }
                    entry(R.string.dock_clearance) { dockSettings(panel) }
                    choose(R.string.platform_layout, ScreenLayout.entries.map { getString(it.label) },
                        requestedLayout().ordinal) { choice ->
                        if (choice != requestedLayout().ordinal) {
                            reopenGeneral = true
                            platformPrefs().edit().putString("layout", ScreenLayout.entries[choice].name).apply()
                            recreate()
                        }
                    }
                    note(R.string.platform_layout_hint)
                }
                owner(profile) { name, signature -> saveProfile(profile.copy(owner = name, greeting = signature)) }
                choose(R.string.desktop_light, listOf(R.string.center_auto, R.string.light_day, R.string.light_night)
                    .map { getString(it) }, profile.lighting.ordinal) {
                    saveProfile(profile.copy(lighting = Lighting.entries[it]))
                }
                note(R.string.center_day_hint)
                choose(R.string.center_performance, labels(R.array.center_performance_choices), profile.performance.ordinal) {
                    saveProfile(profile.copy(performance = Performance.entries[it]))
                }
                note(R.string.center_perf_hint)
                entry(R.string.center_permissions, viewId = R.id.center_permissions) { permissionsPage(panel) }
                entry(R.string.center_backup) {
                    panel.detail(R.string.center_backup, page {
                        note(R.string.center_backup_hint)
                        entry(R.string.desktop_export) { chooseBackup(false) }
                        entry(R.string.desktop_import) { chooseBackup(true) }
                        entry(R.string.center_reset, viewId = R.id.center_reset) {
                            confirmReset(R.string.center_reset, ::restoreDefaults)
                        }
                    })
                }
                val summary = entry(R.string.center_home) { chooseHome() }
                panel.refreshPermissions = {
                    val mine = isCurrentHome()
                    summary.setText(if (mine) R.string.center_default else R.string.center_other)
                }
                panel.refreshPermissions?.invoke()
                entry(R.string.car_settings) { shortcutManager.openCarSettings() }
            }
        }
        panel.tab(R.id.center_about, R.string.center_about, R.drawable.ic_apps) {
            val info = packageManager.getPackageInfo(packageName, 0)
            page {
                entry(R.string.center_help, getString(R.string.center_version,
                    getString(R.string.app_name), info.versionName, info.longVersionCode)) {
                    panel.detail(R.string.center_help, page { note(R.string.center_help_text) })
                }
                if (!CarPlatform.universal) entry(R.string.center_releases, getString(R.string.center_browser)) {
                    external(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/yohuadan-git/android-car-BJ40/releases")))
                }
                val metrics = resources.displayMetrics
                entry(R.string.center_diagnostics, getString(R.string.center_device, Build.MODEL,
                    Build.VERSION.RELEASE, metrics.widthPixels, metrics.heightPixels)) { showSystemStatus() }
                entry(R.string.nav_diagnostics) { showNavigationDiagnostics() }
                entry(R.string.meter_title) { showMeterDiagnostics() }
            }
        }
        panel.select(if (openMappings || general) 3 else 0)
        if (openMappings) platformSettings(panel)
        if (setup) platformGuide(panel)
        dialog.show()
        if (CarPlatform.universal && Build.VERSION.SDK_INT >= 33) {
            dialog.onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) {
                if (!panel.back()) dialog.dismiss()
            }
        }
    }

    private fun settingsThemes(store: MusicThemeStore): View {
        val grid = GridLayout(this).apply { columnCount = 4 }
        val slot = if (isNight()) Option.NIGHT else Option.DAY
        val scheduled = profile.options[slot] in MusicTheme.visibleKeys.drop(1)
        val tiles = mutableListOf<View>()
        fun highlight() {
            val chosen = profile.options.theme(isNight(), store.theme)
            tiles.forEachIndexed { i, tile -> stylePersonalizationTile(tile, MusicTheme.visible[i] == chosen) }
        }
        MusicTheme.visible.forEachIndexed { i, theme ->
            val tile = createPersonalizationTile(theme.label, ImageView(this).apply {
                setImageResource(theme.preview)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, 116)
            tiles.add(tile)
            tile.setOnClickListener {
                if (scheduled) {
                    saveProfile(profile.copy(options = profile.options.with(slot, theme.ordinal + 1)))
                } else {
                    store.theme = theme
                    musicPage?.configure(profile.effectiveOptions, isNight(), true)
                }
                highlight()
            }
            addPersonalizationTile(grid, tile, i, 4)
        }
        highlight()
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(textView(18f, accent).apply {
                setText(if (scheduled) slot.title else R.string.use_default)
                gravity = Gravity.CENTER_VERTICAL
            }, MATCH_PARENT, dp(46))
            addView(grid, MATCH_PARENT, dp(352))
        }
        return ScrollView(this).apply { addView(body) }
    }

    private fun wallpaperSettings(): View {
        val wallpaperOptions = listOf(
            WallpaperSelection.AURORA to R.string.wallpaper_aurora,
            WallpaperSelection.MIDNIGHT to R.string.wallpaper_midnight,
            WallpaperSelection.OCEAN to R.string.wallpaper_ocean,
            WallpaperSelection.SUNSET to R.string.wallpaper_sunset,
            WallpaperSelection.CYBER_GRID to R.string.wallpaper_cyber_grid,
            WallpaperSelection.HUD_CIRCUIT to R.string.wallpaper_hud_circuit,
            WallpaperSelection.DIGITAL_NEBULA to R.string.wallpaper_digital_nebula
        )
        val trackOptions = listOf(
            AudioTrackStyle.LINE to R.string.audio_track_line,
            AudioTrackStyle.MIRROR to R.string.audio_track_mirror,
            AudioTrackStyle.BARS to R.string.audio_track_bars,
            AudioTrackStyle.AURORA_RIBBON to R.string.audio_track_aurora_ribbon,
            AudioTrackStyle.MOUNTAIN_GRADIENT to R.string.audio_track_mountain,
            AudioTrackStyle.GLOW_DOTS to R.string.audio_track_glow_dots,
            AudioTrackStyle.DUAL_BREATH to R.string.audio_track_dual_breath,
            AudioTrackStyle.PULSE_LINE to R.string.audio_track_pulse_line,
            AudioTrackStyle.STAR_PARTICLES to R.string.audio_track_star_particles,
            AudioTrackStyle.CYBER_GRID to R.string.audio_track_cyber_grid,
            AudioTrackStyle.HOLOGRAM_SCAN to R.string.audio_track_hologram_scan,
            AudioTrackStyle.QUANTUM_ARC to R.string.audio_track_quantum_arc
        )
        val wallpaperTiles = linkedMapOf<WallpaperSelection, View>()
        val trackTiles = linkedMapOf<AudioTrackStyle, View>()
        val wallpaperGrid = GridLayout(this).apply {
            columnCount = 4
            rowCount = 2
            alignmentMode = GridLayout.ALIGN_BOUNDS
        }
        wallpaperOptions.forEachIndexed { index, (selection, labelRes) ->
            val tile = createPersonalizationTile(
                labelRes,
                createWallpaperPreview(selection)
            )
            wallpaperTiles[selection] = tile
            addPersonalizationTile(wallpaperGrid, tile, index, 4)
        }
        val localTile = createPersonalizationTile(
            R.string.wallpaper_local,
            ImageView(this).apply {
                setImageDrawable(tintedIcon(R.drawable.ic_wallpaper, COLOR_ACCENT, 30))
                setPadding(dp(32), dp(10), dp(32), dp(10))
                background = roundedBackground(COLOR_GLASS_PANEL, dp(14).toFloat())
            }
        )
        wallpaperTiles[WallpaperSelection.CUSTOM] = localTile
        addPersonalizationTile(wallpaperGrid, localTile, 7, 4)

        val demoWaveform = ByteArray(128) { index ->
            (128 + ((index * 37) % 120) - 60).toByte()
        }
        val trackGrid = GridLayout(this).apply {
            columnCount = 4
            rowCount = 3
            alignmentMode = GridLayout.ALIGN_BOUNDS
        }
        trackOptions.forEachIndexed { index, (style, labelRes) ->
            val preview = RealAudioTrackView(this).apply {
                setStyle(style)
                setBottomAnchored(true)
                updateWaveform(demoWaveform)
                setPadding(dp(8), dp(8), dp(8), dp(8))
                background = roundedBackground(COLOR_GLASS_PANEL, dp(14).toFloat())
            }
            val tile = createPersonalizationTile(labelRes, preview, previewHeightDp = 38)
            trackTiles[style] = tile
            addPersonalizationTile(trackGrid, tile, index, 4)
        }

        val contentBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(textView(17f, Color.WHITE).apply {
                    text = getString(R.string.built_in_wallpapers)
                    typeface = Typeface.DEFAULT_BOLD
                }, linearParams(0, WRAP_CONTENT, 1f))
                addView(dialogActionButton(R.string.wallpaper_reset, false).apply {
                    setOnClickListener { wallpaperTiles.getValue(WallpaperSelection.AURORA).performClick() }
                }, linearParams(dp(158), dp(46)))
            }, linearParams(MATCH_PARENT, dp(52)))
            addView(wallpaperGrid, linearParams(MATCH_PARENT, dp(168)))
            addView(textView(17f, Color.WHITE).apply {
                text = getString(R.string.audio_track_styles)
                typeface = Typeface.create("sans", Typeface.BOLD)
                gravity = Gravity.BOTTOM
            }, linearParams(MATCH_PARENT, dp(38)))
            addView(trackGrid, linearParams(MATCH_PARENT, dp(246)))
        }
        val content = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(contentBody, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        fun refreshSelection() {
            val selectedWallpaper = wallpaperStore.loadSelection()
            wallpaperTiles.forEach { (selection, tile) ->
                stylePersonalizationTile(tile, selection == selectedWallpaper)
            }
            val selectedTrack = wallpaperStore.loadAudioTrackStyle()
            trackTiles.forEach { (style, tile) ->
                stylePersonalizationTile(tile, style == selectedTrack)
            }
        }

        wallpaperOptions.forEach { (selection, _) ->
            wallpaperTiles.getValue(selection).setOnClickListener {
                applyBuiltInWallpaper(selection)
                refreshSelection()
                LauncherToast.show(this, R.string.wallpaper_selected)
            }
        }
        localTile.setOnClickListener {
            openWallpaperPicker()
        }
        trackOptions.forEach { (style, _) ->
            trackTiles.getValue(style).setOnClickListener {
                wallpaperStore.saveAudioTrackStyle(style)
                mediaPanels.forEach { panel -> panel.audioTrack?.setStyle(style) }
                refreshSelection()
                LauncherToast.show(this, R.string.audio_track_style_selected)
            }
        }
        refreshSelection()
        content.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { refreshWallpaper = ::refreshSelection }
            override fun onViewDetachedFromWindow(v: View) { refreshWallpaper = null }
        })
        return content
    }

    private fun createPersonalizationTile(
        labelRes: Int,
        preview: View,
        previewHeightDp: Int = 48
    ): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(5), dp(6), dp(3))
            addView(preview, linearParams(MATCH_PARENT, dp(previewHeightDp)))
            addView(textView(14f, Color.WHITE).apply {
                text = getString(labelRes)
                gravity = Gravity.CENTER
                maxLines = 1
            }, linearParams(MATCH_PARENT, dp(24)))
        }

    private fun addPersonalizationTile(
        grid: GridLayout,
        tile: View,
        position: Int,
        columnCount: Int
    ) {
        val column = position % columnCount
        grid.addView(tile, GridLayout.LayoutParams(
            GridLayout.spec(position / columnCount, 1f),
            GridLayout.spec(column, 1f)
        ).apply {
            width = 0
            height = 0
            setMargins(
                dp(if (column == 0) 0 else 5),
                dp(4),
                dp(if (column == columnCount - 1) 0 else 5),
                dp(4)
            )
        })
    }

    private fun stylePersonalizationTile(tile: View, selected: Boolean) {
        tile.background = roundedBackground(
            if (selected) COLOR_CARD_PRESSED else COLOR_CARD,
            dp(18).toFloat(),
            if (selected) COLOR_ACCENT else COLOR_CARD_STROKE,
            dp(if (selected) 2 else 1)
        )
    }

    /** 缩略图直接复用桌面渲染器，选择时看到的就是最终效果。 */
    private fun createWallpaperPreview(selection: WallpaperSelection): View {
        val radius = dp(14).toFloat()
        return AuroraBackgroundView(this).apply {
            setWallpaperStyle(selection)
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radius)
                }
            }
            clipToOutline = true
        }
    }

    private fun applyBuiltInWallpaper(selection: WallpaperSelection) {
        if (selection == WallpaperSelection.CUSTOM) return
        wallpaperStore.load()?.let(::releaseWallpaperPermission)
        wallpaperStore.saveBuiltIn(selection)
        updateAppearance()
        wallpaperLoadVersion++
        loadedWallpaperUri = null
        wallpaperView.setImageDrawable(null)
        wallpaperView.visibility = View.GONE
        auroraBackgroundView.setWallpaperActive(false)
        auroraBackgroundView.setWallpaperStyle(selection)
        fadeWallpaper()
    }

    private fun fadeWallpaper() {
        if (!profile.effectiveOptions.motion || currentLayoutMode != LayoutMode.CLASSIC) return
        val view = if (wallpaperView.visibility == View.VISIBLE) wallpaperView else auroraBackgroundView
        view.alpha = 0.45f
        view.animate().alpha(1f).setDuration(210).start()
    }

    @Suppress("DEPRECATION")
    private fun openWallpaperPicker(request: Int = WALLPAPER_REQUEST_CODE) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (request != VEHICLE_PHOTO) addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        runCatching { startActivityForResult(intent, request) }
            .recoverCatching {
                if (request != VEHICLE_PHOTO) throw it
                startActivityForResult(intent.setAction(Intent.ACTION_GET_CONTENT), request)
            }.onFailure {
                LauncherToast.show(this, if (request == VEHICLE_PHOTO) R.string.vehicle_no_picker
                    else R.string.wallpaper_failed)
            }
    }

    private fun loadWallpaperAsync(
        showSuccess: Boolean = false,
        showFailure: Boolean = false
    ) {
        val selection = wallpaperStore.loadSelection()
        if (selection != WallpaperSelection.CUSTOM) {
            wallpaperLoadVersion++
            loadedWallpaperUri = null
            wallpaperView.setImageDrawable(null)
            wallpaperView.visibility = View.GONE
            auroraBackgroundView.setWallpaperActive(false)
            auroraBackgroundView.setWallpaperStyle(selection)
            return
        }
        val uri = wallpaperStore.load()
        if (uri == null) {
            wallpaperLoadVersion++
            loadedWallpaperUri = null
            wallpaperView.setImageDrawable(null)
            wallpaperView.visibility = View.GONE
            auroraBackgroundView.setWallpaperStyle(WallpaperSelection.AURORA)
            auroraBackgroundView.setWallpaperActive(false)
            return
        }
        if (uri == loadedWallpaperUri && wallpaperView.drawable != null) {
            if (showSuccess) LauncherToast.show(this, R.string.wallpaper_selected)
            return
        }

        val loadVersion = ++wallpaperLoadVersion
        val targetWidth = resources.displayMetrics.widthPixels
        val targetHeight = resources.displayMetrics.heightPixels
        appLoader.execute {
            val bitmap = decodeWallpaperBitmap(uri, targetWidth, targetHeight)
            val color = bitmap?.let(::wallpaperAccent) ?: COLOR_ACCENT
            mainHandler.post {
                if (loadVersion != wallpaperLoadVersion || isFinishing || isDestroyed) return@post
                if (bitmap == null) {
                    wallpaperView.setImageDrawable(null)
                    wallpaperView.visibility = View.GONE
                    auroraBackgroundView.setWallpaperStyle(WallpaperSelection.AURORA)
                    auroraBackgroundView.setWallpaperActive(false)
                    if (showFailure) LauncherToast.show(this, R.string.wallpaper_failed)
                } else {
                    wallpaperView.setImageBitmap(bitmap)
                    wallpaperView.visibility = View.VISIBLE
                    auroraBackgroundView.setWallpaperStyle(WallpaperSelection.AURORA)
                    auroraBackgroundView.setWallpaperActive(true)
                    loadedWallpaperUri = uri
                    photoColor = color
                    updateAppearance()
                    if (showSuccess) LauncherToast.show(this, R.string.wallpaper_selected)
                }
            }
        }
    }

    private fun releaseWallpaperPermission(uri: Uri) {
        runCatching {
            contentResolver.releasePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    private fun needsAudioSettings(): Boolean = CarPlatform.universal &&
        platformPrefs().getBoolean("audio_denied", false) &&
        !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)

    private fun requestAudioTrackPermission() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            audioTrackUnavailableNotified = false
            updateOutputMixVisualizerState()
            return
        }
        if (needsAudioSettings()) {
            openAccessSettings(appDetails())
            return
        }
        requestPermissions(
            arrayOf(Manifest.permission.RECORD_AUDIO),
            AUDIO_TRACK_PERMISSION_REQUEST_CODE
        )
    }

    private fun updateOutputMixVisualizerState() {
        val hasPermission =
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val needsAudio = profile.performance != Performance.FAST &&
            (currentLayoutMode == LayoutMode.CLASSIC || musicPage?.needsAudio == true)
        if (activityStarted && artView == null && mediaPlaying && hasPermission && needsAudio) {
            val started = outputMixVisualizer.start()
            if (!started) musicPage?.clearWaveform()
            if (!started && !audioTrackUnavailableNotified) {
                audioTrackUnavailableNotified = true
                LauncherToast.show(this, R.string.audio_track_unavailable)
            }
        } else {
            outputMixVisualizer.stop()
            musicPage?.clearWaveform()
            mediaPanels.forEach { it.audioTrack?.clearWaveform() }
        }
    }

    private fun createHomeView(): View {
        val root = FrameLayout(this)
        wallpaperView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        root.addView(wallpaperView, frameParams(MATCH_PARENT, MATCH_PARENT))
        auroraBackgroundView = AuroraBackgroundView(this)
        root.addView(auroraBackgroundView, frameParams(MATCH_PARENT, MATCH_PARENT))

        foreground = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        homeHeader = createHeader()
        foreground.addView(homeHeader, linearParams(MATCH_PARENT, dp(if (compact) 68 else 88)))

        val contentContainer: FrameLayout = if (ENABLE_MUSIC) {
            SwipePageContainer(this).apply {
                onSwipeLeft = {
                    if (currentLayoutMode == LayoutMode.CLASSIC) {
                        applyLayoutMode(LayoutMode.MUSIC, persist = true)
                    }
                }
                onSwipeRight = {
                    if (currentLayoutMode == LayoutMode.MUSIC) {
                        applyLayoutMode(LayoutMode.CLASSIC, persist = true)
                    }
                }
            }
        } else {
            FrameLayout(this)
        }
        contentContainer.id = R.id.page_container
        classicContent = createClassicContent()
        contentContainer.addView(classicContent, frameParams(MATCH_PARENT, MATCH_PARENT))
        pageContainer = contentContainer
        foreground.addView(contentContainer, linearParams(MATCH_PARENT, 0, 1f))
        applyLayoutMode(layoutModeStore.load(), persist = false)
        root.addView(foreground, frameParams(MATCH_PARENT, MATCH_PARENT))
        nightShade = View(this).apply { setBackgroundColor(0x330b0603) }
        root.addView(nightShade, frameParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(status.banner, FrameLayout.LayoutParams(dp(430), dp(54), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(35)
        })
        return root
    }

    /** 音乐页只在真正需要时才构建，避免默认经典布局下白白多建一棵重视图树。 */
    private fun ensureMusicPage() {
        if (musicPage != null) return
        val page = MusicPage(
            this, appLoader,
            selectSource = ::showMusicAppSelector,
            openSource = ::openCurrentMediaApp,
            previous = ::skipPrevious,
            next = ::skipNext,
            playPause = {
                if (currentPlayer() == null && !musicAppStore.follow) showMusicAppSelector() else togglePlayback()
            },
            controller = { activeMediaController },
            onEffectsChanged = ::updateOutputMixVisualizerState,
            requestAudio = ::requestAudioTrackPermission,
            customize = { showOptions(false) }
        )
        page.configure(profile.effectiveOptions, isNight())
        page.configureMediaPanelActions()
        musicPage = page
        pageContainer?.addView(page, frameParams(MATCH_PARENT, MATCH_PARENT))
    }

    private fun updatePageDots() {
        val onMusicPage = currentLayoutMode == LayoutMode.MUSIC
        setDotActive(classicPageDot, !onMusicPage)
        setDotActive(musicPageDot, onMusicPage)
    }

    private fun setDotActive(dot: View?, active: Boolean) {
        dot?.background = roundedBackground(
            if (active) accent else COLOR_TEXT_MUTED,
            dp(5).toFloat()
        )
    }

    private fun createClassicContent(): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        panels = if (stacked) listOf(createHeroPanel(), createRouteCard(), createExpandedMediaPanel(),
            createFavoritesPanel()) else listOf(createHeroPanel(), createClassicCenterColumn(), createExpandedMediaPanel())
        arrangePanels(this)
    }

    private fun arrangePanels(row: LinearLayout) {
        row.removeAllViews()
        if (stacked) {
            // Keep real touch targets on 16:9 screens, with shortcuts in one full-width row.
            panels.forEach { (it.parent as? ViewGroup)?.removeView(it) }
            row.orientation = LinearLayout.VERTICAL
            val top = LinearLayout(this)
            val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val navigationFirst = profile.order == PanelOrder.SHORTCUTS_LEFT
            val hero = panels[0]
            val route = panels[1]
            val gap = dp(if (compact) 8 else 14)
            val navHeight = dp(if (lowHeight) 100 else if (compact) 116 else 152)
            if (navigationFirst) left.addView(route, MATCH_PARENT, navHeight)
            left.addView(hero, linearParams(MATCH_PARENT, 0, 1f).apply {
                if (navigationFirst) topMargin = gap else bottomMargin = gap
            })
            if (!navigationFirst) left.addView(route, MATCH_PARENT, navHeight)
            val musicFirst = profile.order == PanelOrder.MUSIC_LEFT
            top.addView(if (musicFirst) panels[2] else left, linearParams(0, MATCH_PARENT, 1f))
            top.addView(space(gap), linearParams(gap, MATCH_PARENT))
            top.addView(if (musicFirst) left else panels[2], linearParams(0, MATCH_PARENT, 1f))
            row.addView(top, linearParams(MATCH_PARENT, 0, 1f).apply { bottomMargin = gap })
            row.addView(panels[3], MATCH_PARENT, dp(if (compact) 80 else 92))
            return
        }
        val indices = profile.order.slots
        val weights = listOf(1.08f, 0.82f, 1.05f)
        indices.forEachIndexed { slot, index ->
            if (slot != 0) row.addView(space(dp(18)), linearParams(dp(18), MATCH_PARENT))
            row.addView(panels[index], linearParams(0, MATCH_PARENT, weights[index]))
        }
    }

    private fun createHeader(): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL

        clockView = textView(if (compact) 38f else 52f, Color.WHITE).apply {
            id = R.id.status_clock
            setOnClickListener { showSystemStatus() }
            typeface = Typeface.create("sans", Typeface.BOLD)
        }
        addView(clockView, linearParams(WRAP_CONTENT, WRAP_CONTENT))

        dateView = textView(22f, COLOR_TEXT_SECONDARY).apply {
            if (CarPlatform.universal) {
                setSingleLine()
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            setPadding(dp(if (narrow) 10 else 24), dp(12), 0, 0)
        }
        addView(dateView, linearParams(0, WRAP_CONTENT, 1f))

        badge = TextView(context).apply {
            text = getString(R.string.vehicle_badge)
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = roundedBackground(COLOR_ACCENT_DARK_TRANSLUCENT, dp(22).toFloat())
        }
        addView(badge, linearParams(dp(44), dp(44)))
        welcome = textView(18f, Color.WHITE).apply {
            maxWidth = dp(if (narrow) 132 else 244)
            setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(10), 0, dp(22), 0)
        }
        addView(welcome, linearParams(WRAP_CONTENT, WRAP_CONTENT))
        if (CarPlatform.universal) {
            val prompt = LinearLayout(context)
            prompt.addView(dialogActionButton(R.string.platform_setup, true).apply {
                id = R.id.setup_start
                setOnClickListener { showSettingsCenter(setup = true) }
            }, dp(116), MATCH_PARENT)
            prompt.addView(dialogActionButton(R.string.setup_skip, false).apply {
                id = R.id.setup_skip
                setOnClickListener {
                    platformPrefs().edit().putBoolean("guide_skipped", true).apply()
                    refreshSetupPrompt()
                }
            }, linearParams(dp(74), MATCH_PARENT).apply { marginStart = dp(8) })
            addView(prompt, linearParams(WRAP_CONTENT, dp(52)).apply { marginEnd = dp(12) })
            setupPrompt = prompt
            refreshSetupPrompt()
        }
        if (ENABLE_MUSIC) {
            addView(createPageIndicator().apply {
                setOnClickListener { applyLayoutMode(LayoutMode.MUSIC, persist = true) }
            }, linearParams(dp(70), dp(38)))
            addView(space(dp(12)), linearParams(dp(12), dp(60)))
        }

        addView(ImageButton(context).apply {
            setImageDrawable(tintedIcon(R.drawable.ic_wallpaper, Color.WHITE, 28))
            id = R.id.desktop_scenes
            contentDescription = getString(R.string.desktop_scenes)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = actionBackground(primary = false, radius = dp(18).toFloat())
            setOnClickListener { showScenes() }
        }, linearParams(dp(60), dp(60)))
        addView(space(dp(10)), linearParams(dp(10), dp(60)))

        addView(ImageButton(context).apply {
            setImageDrawable(tintedIcon(R.drawable.ic_settings, Color.WHITE, 28))
            id = R.id.personalization
            contentDescription = getString(R.string.center_title)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = actionBackground(primary = false, radius = dp(18).toFloat())
            setOnClickListener { showSettingsCenter() }
        }, linearParams(dp(60), dp(60)))
    }

    private fun createPageIndicator(): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        contentDescription = getString(R.string.layout_swipe_hint)
        background = roundedBackground(
            COLOR_PANEL_TRANSLUCENT,
            dp(19).toFloat(),
            COLOR_CARD_STROKE,
            dp(1)
        )
        classicPageDot = View(context)
        musicPageDot = View(context)
        addView(requireNotNull(classicPageDot), linearParams(dp(9), dp(9)))
        addView(space(dp(10)), linearParams(dp(10), dp(9)))
        addView(requireNotNull(musicPageDot), linearParams(dp(9), dp(9)))
    }

    private fun createHeroPanel(): View = FrameLayout(this).apply {
        background = roundedBackground(
            COLOR_GLASS_PANEL_TRANSLUCENT,
            dp(28).toFloat(),
            COLOR_CARD_STROKE,
            dp(1)
        )
        clipToOutline = true
        vehicle = VehicleHeroView(context, appLoader) { angle ->
            if (CarPlatform.universal && (vehiclePhotoVersion() > 0 || pendingVehiclePhoto != null)) {
                VehiclePhotos.display(this@MainActivity, false)
                vehicle.show(profile, accent)
                return@VehicleHeroView
            }
            profile = profile.copy(rear = angle == 1 || angle == 4,
                options = profile.options.with(Option.ANGLE, angle))
            profile.save(this@MainActivity)
            vehicle.show(profile, accent)
        }

        vehicle.setOnLongClickListener {
            showOptions(true)
            true
        }
        val overlay = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            if (stacked) setPadding(dp(16), dp(8), dp(16), dp(10))
            else setPadding(dp(28), dp(26), dp(28), dp(24))
        }
        heroLabel = textView(16f, COLOR_ACCENT).apply { text = getString(R.string.app_name) }
        val heroHeader = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            if (!stacked) addView(heroLabel, linearParams(0, WRAP_CONTENT, 1f))
            addView(dialogActionButton(R.string.garage_title, false).apply {
                id = R.id.garage_open
                setOnClickListener { showOptions(true) }
            }, linearParams(dp(116), dp(44)))
        }
        overlay.addView(heroHeader)
        vehicleTitle = textView(if (stacked) 24f else 34f, Color.WHITE).apply {
            id = R.id.vehicle_title
            setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END
            typeface = Typeface.create("sans", Typeface.BOLD)
            setPadding(0, dp(6), 0, 0)
        }
        updateVehicleTitle()
        if (stacked) {
            heroHeader.addView(vehicleTitle, 0, linearParams(0, WRAP_CONTENT, 1f))
        } else overlay.addView(vehicleTitle, linearParams(MATCH_PARENT, WRAP_CONTENT))
        signature = textView(18f, COLOR_TEXT_SECONDARY).apply {
            setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(5), 0, 0)
        }
        if (screen == ScreenLayout.STANDARD) {
            heroHeader.addView(signature, 1, linearParams(0, WRAP_CONTENT, 1f))
        } else if (!compact) overlay.addView(signature)
        overlay.addView(vehicle, linearParams(MATCH_PARENT, 0, 1f))
        appCountView = textView(15f, COLOR_TEXT_SECONDARY).apply {
            text = getString(R.string.apps_loading)
            setPadding(0, 0, 0, dp(12))
        }
        if (!stacked) overlay.addView(appCountView)
        overlay.addView(createMaintenanceActions(), linearParams(MATCH_PARENT, dp(if (compact) 48 else 62)))
        addView(overlay, frameParams(MATCH_PARENT, MATCH_PARENT))
    }

    private fun createClassicCenterColumn(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(createRouteCard(), linearParams(MATCH_PARENT, 0, 1.08f))
        addView(space(dp(16)), linearParams(MATCH_PARENT, dp(16)))
        addView(createFavoritesPanel(), linearParams(MATCH_PARENT, 0, 0.92f))
    }

    @Suppress("DEPRECATION")
    private fun exportReport(report: DiagnosticReport) {
        if (pendingReport != null) return
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_TITLE, "${CarPlatform.filePrefix}-Diagnostic-$stamp.zip")
        }
        pendingReport = report
        runCatching { startActivityForResult(intent, EXPORT_DIAGNOSTICS) }.onFailure {
            pendingReport = null
            LauncherToast.show(this, R.string.diag_failed)
        }
    }

    private fun showMeterDiagnostics() {
        val panel = meterPanel ?: MeterPanel(this, navigation, ::hasNotificationAccess, appLoader, ::exportReport)
            .also { meterPanel = it }
        (panel.parent as? ViewGroup)?.removeView(panel)
        val section = section(R.string.meter_title, R.string.meter_hint,
            R.drawable.ic_navigation, panel, 0.94f, 0.94f)
        panel.foreground(true)
        section.show()
    }

    private fun showNavigationDiagnostics() {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val report = textView(18f, Color.WHITE).apply {
            id = R.id.nav_report
            setLineSpacing(dp(8).toFloat(), 1f)
            setPadding(0, dp(18), 0, dp(12))
        }
        val scroll = ScrollView(this).apply { addView(report) }
        panel.addView(scroll, linearParams(MATCH_PARENT, 0, 1f))
        val actions = LinearLayout(this)
        val toggle = dialogActionButton(R.string.nav_stop, false).apply {
            id = R.id.nav_toggle
            setOnClickListener {
                val enabled = !navigation.enabled
                navPrefs.edit().putBoolean("listen", enabled).apply()
                if (enabled) navigation.start() else navigation.stop()
            }
        }
        actions.addView(toggle, linearParams(0, MATCH_PARENT, 1f))
        actions.addView(dialogActionButton(R.string.meter_title, false).apply {
            id = R.id.meter_open
            setOnClickListener {
                if (center == null) activeDialog?.dismiss()
                showMeterDiagnostics()
            }
        }, linearParams(0, MATCH_PARENT, 1f).apply { marginStart = dp(16) })
        actions.addView(dialogActionButton(R.string.amap_open_full, true).apply {
            setOnClickListener {
                if (useAmap()) shortcutManager.openAmap()
                else external(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(AMAP_PACKAGE))
            }
        }, linearParams(0, MATCH_PARENT, 1f).apply { marginStart = dp(16) })
        panel.addView(actions, linearParams(MATCH_PARENT, dp(58)))
        val section = section(R.string.nav_diagnostics, R.string.nav_test_hint,
            R.drawable.ic_navigation, panel, 0.76f, 0.82f)
        val update: () -> Unit = {
            report.text = navigation.report()
            toggle.setText(if (navigation.enabled) R.string.nav_stop else R.string.nav_start)
        }
        panel.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                navigation.diagnostics = update
                update()
            }
            override fun onViewDetachedFromWindow(v: View) {
                if (navigation.diagnostics === update) navigation.diagnostics = null
            }
        })
        section.show()
    }

    private fun renderGuide() {
        if (!useAmap() || missingNavigation) return
        val guide = navigation.current
        if (lastGuide === guide || (guide != null && lastGuide?.copy(receivedAt = guide.receivedAt) == guide)) return
        lastGuide = guide
        if (guide == null) {
            navigationLabel.setText(R.string.dashboard_navigation_status)
            routeTitle.setText(R.string.dashboard_navigation)
            routeHint.setText(R.string.dashboard_navigation_hint)
        } else {
            val mode = getString(if (guide.mode == 1) R.string.nav_simulation else R.string.nav_active)
            navigationLabel.text = listOf(mode, guide.next.ifBlank { guide.current })
                .filter(String::isNotBlank).joinToString("  ·  ")
            routeTitle.text = navigation.instruction(guide)
            routeHint.text = navigation.summary(guide).ifBlank { getString(R.string.dashboard_navigation_hint) }
        }
    }

    private fun navigationLongPress(): Boolean {
        if (useAmap() && !missingNavigation) showNavigationDiagnostics()
        else chooseTarget(CarShortcut.NAVIGATION)
        return true
    }

    private fun createRouteCard(): View = FrameLayout(this).apply {
        id = R.id.navigation_card
        setOnLongClickListener { navigationLongPress() }
        background = roundedBackground(
            COLOR_GLASS_PANEL_TRANSLUCENT,
            dp(26).toFloat(),
            COLOR_NAVIGATION_STROKE,
            dp(1)
        )
        clipToOutline = true
        setOnClickListener { shortcutManager.openAmap() }
        addView(RoutePreviewView(context).apply {
            if (CarPlatform.universal) alpha = if (compact) 0.2f else 0.52f
        }, frameParams(MATCH_PARENT, MATCH_PARENT))

        val overlay = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            if (stacked) setPadding(dp(16), dp(8), dp(16), dp(8))
            else setPadding(dp(28), dp(24), dp(28), dp(24))
        }
        navigationLabel = textView(16f, COLOR_ACCENT).apply {
            setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END
            text = getString(R.string.dashboard_navigation_status)
        }
        overlay.addView(navigationLabel)
        routeTitle = textView(if (stacked) 23f else 32f, Color.WHITE).apply {
            id = R.id.route_title
            setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END
            text = getString(R.string.dashboard_navigation)
            typeface = Typeface.create("sans", Typeface.BOLD)
            setPadding(0, dp(8), 0, 0)
        }
        overlay.addView(routeTitle)
        routeHint = textView(16f, COLOR_TEXT_SECONDARY).apply {
            setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END
            text = getString(R.string.dashboard_navigation_hint)
            setPadding(0, dp(6), 0, 0)
        }
        overlay.addView(routeHint)
        if (!stacked) overlay.addView(space(dp(1)), linearParams(MATCH_PARENT, 0, 1f))
        navigationButton = quickActionButton(R.string.amap_open_full, R.drawable.ic_navigation, primary = true) {
            shortcutManager.openAmap()
        }
        navigationButton.setOnLongClickListener { navigationLongPress() }
        if (stacked) {
            navigationButton.setCompoundDrawables(null, null, null, null)
            navigationButton.textSize = 15f
            addView(navigationButton, FrameLayout.LayoutParams(dp(128), dp(52), Gravity.END or Gravity.CENTER_VERTICAL)
                .apply { marginEnd = dp(12) })
            overlay.gravity = Gravity.CENTER_VERTICAL
            overlay.setPadding(dp(16), dp(4), dp(148), dp(4))
        } else overlay.addView(navigationButton, linearParams(dp(230), dp(60)))
        addView(overlay, frameParams(MATCH_PARENT, MATCH_PARENT))
    }

    private fun applyLayoutMode(mode: LayoutMode, persist: Boolean) {
        val resolvedMode = resolveLayoutMode(mode, ENABLE_MUSIC)
        currentLayoutMode = resolvedMode
        val onMusicPage = resolvedMode == LayoutMode.MUSIC
        if (onMusicPage) ensureMusicPage()
        (pageContainer as? SwipePageContainer)?.apply {
            motion = profile.effectiveOptions.motion
            musicVisible = onMusicPage
        }
        classicContent.visibility = if (onMusicPage) View.GONE else View.VISIBLE
        homeHeader.visibility = classicContent.visibility
        if (onMusicPage) foreground.setPadding(0, 0, 0, 0)
        else if (stacked) foreground.setPadding(dp(16), dp(4), dp(16), dp(10))
        else foreground.setPadding(dp(36), dp(20), dp(36), dp(24))
        musicPage?.visibility = if (onMusicPage) View.VISIBLE else View.GONE
        musicPage?.setActive(onMusicPage && activityStarted)
        updatePageDots()
        if (persist && ENABLE_MUSIC) layoutModeStore.save(resolvedMode)
        if (activityStarted) {
            if (!onMusicPage && loadedWallpaperUri == null && wallpaperStore.loadSelection() == WallpaperSelection.CUSTOM) {
                loadWallpaperAsync()
            }
            updateMediaUi()
        }
    }

    private fun quickActionButton(
        textRes: Int,
        iconRes: Int,
        primary: Boolean = false,
        vertical: Boolean = false,
        action: () -> Unit
    ): Button = Button(this).apply {
        text = getString(textRes)
        textSize = if (vertical) 18f else 17f
        setTextColor(if (primary) COLOR_BUTTON_TEXT else Color.WHITE)
        isAllCaps = false
        if (!primary) secondaryActions.add(this)
        val iconColor = if (primary) COLOR_BUTTON_TEXT else COLOR_ACCENT
        val icon = tintedIcon(iconRes, iconColor, if (vertical) 32 else 24)
        if (vertical) {
            setCompoundDrawables(null, icon, null, null)
        } else {
            setCompoundDrawables(icon, null, null, null)
        }
        compoundDrawablePadding = dp(if (vertical) 8 else 10)
        setPadding(dp(12), dp(8), dp(12), dp(8))
        background = actionBackground(primary, dp(if (vertical) 24 else 18).toFloat())
        elevation = dp(2).toFloat()
        setOnClickListener { action() }
    }

    private fun createMaintenanceActions(): View = if (CarPlatform.universal) {
        refreshShortcuts()
        shortcutBar
    } else LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(quickActionButton(R.string.factory_launcher, R.drawable.ic_home) {
            shortcutManager.openFactoryLauncher()
        }, linearParams(0, MATCH_PARENT, 1f))
        addView(space(dp(10)), linearParams(dp(10), MATCH_PARENT))
        addView(quickActionButton(R.string.clean_background, R.drawable.ic_clean) { cleanCachedApps() },
            linearParams(0, MATCH_PARENT, 1f))
        addView(space(dp(10)), linearParams(dp(10), MATCH_PARENT))
        addView(quickActionButton(R.string.storage_cleanup, R.drawable.ic_storage) { shortcutManager.openStorageCleanup() },
            linearParams(0, MATCH_PARENT, 1f))
    }

    private fun createExpandedMediaPanel(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        if (stacked) setPadding(dp(16), dp(8), dp(16), dp(4))
        else setPadding(dp(28), dp(26), dp(28), dp(8))
        background = roundedBackground(COLOR_PANEL_TRANSLUCENT, dp(28).toFloat(), COLOR_CARD_STROKE, dp(1))
        elevation = dp(2).toFloat()
        configureMediaPanelActions()

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val musicAppIcon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
        }
        val authorizationLabel = textView(15f, COLOR_ACCENT).apply {
            text = getString(R.string.media_authorize)
            gravity = Gravity.CENTER_VERTICAL
            typeface = Typeface.create("sans", Typeface.BOLD)
        }
        val audioPulseView = AudioPulseView(context).apply {
            visibility = View.GONE
        }
        val badgeTop = FrameLayout(context).apply {
            addView(musicAppIcon, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.START or Gravity.CENTER_VERTICAL))
            addView(authorizationLabel, frameParams(MATCH_PARENT, MATCH_PARENT))
            addView(
                audioPulseView,
                FrameLayout.LayoutParams(dp(32), dp(24), Gravity.END or Gravity.CENTER_VERTICAL)
            )
        }
        header.addView(badgeTop, linearParams(dp(96), dp(48)))
        header.addView(space(dp(1)), linearParams(0, MATCH_PARENT, 1f))
        addView(header, linearParams(MATCH_PARENT, dp(if (lowHeight) 36 else 48)))

        val lyricsView = textView(21f, COLOR_TEXT_SECONDARY).apply {
            gravity = Gravity.CENTER
            setLineSpacing(dp(7).toFloat(), 1f)
            setPadding(dp(24), dp(18), dp(24), dp(18))
            minimumHeight = dp(270)
        }
        val lyricsScroller = ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            visibility = View.GONE
            addView(lyricsView, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        val coverSize = when (screen) {
            ScreenLayout.COMPACT -> 128
            ScreenLayout.STANDARD -> 192
            else -> 270
        }
        val artworkView = object : ImageView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                if (!CarPlatform.universal) return super.onMeasure(widthMeasureSpec, heightMeasureSpec)
                val side = minOf(dp(coverSize), MeasureSpec.getSize(widthMeasureSpec),
                    MeasureSpec.getSize(heightMeasureSpec))
                setMeasuredDimension(side, side)
            }
        }.apply {
            id = R.id.desktop_cover
            scaleType = ImageView.ScaleType.CENTER
            setImageDrawable(tintedIcon(R.drawable.ic_music, Color.WHITE, 64))
            if (!CarPlatform.universal) setPadding(dp(82), dp(82), dp(82), dp(82))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(COLOR_ACCENT_DARK, COLOR_GLASS_PANEL)
            ).apply {
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), COLOR_CARD_STROKE)
            }
            clipToOutline = true
        }
        val mediaContent = FrameLayout(context).apply {
            isClickable = true
            isFocusable = true
            val size = if (CarPlatform.universal) WRAP_CONTENT else dp(coverSize)
            addView(artworkView, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
            addView(lyricsScroller, frameParams(MATCH_PARENT, MATCH_PARENT))
        }
        addView(mediaContent, linearParams(MATCH_PARENT, 0, 1f).apply {
            topMargin = dp(10)
        })

        val songInfo = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val titleView = textView(22f, Color.WHITE).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            typeface = Typeface.create("sans", Typeface.BOLD)
        }
        val artistView = textView(14f, COLOR_TEXT_MUTED).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(5), 0, 0)
        }
        songInfo.addView(titleView, linearParams(MATCH_PARENT, WRAP_CONTENT))
        songInfo.addView(artistView, linearParams(MATCH_PARENT, WRAP_CONTENT))
        if (lowHeight) {
            songInfo.orientation = LinearLayout.HORIZONTAL
            titleView.layoutParams = linearParams(0, WRAP_CONTENT, 1f)
            artistView.layoutParams = linearParams(0, WRAP_CONTENT, 1f)
        }
        addView(songInfo, linearParams(MATCH_PARENT, dp(if (lowHeight) 34 else 58)).apply {
            topMargin = dp(6)
        })

        val currentTimeView = textView(12f, COLOR_TEXT_MUTED).apply {
            text = formatMediaTime(0)
            gravity = Gravity.CENTER_VERTICAL
        }
        val durationView = textView(12f, COLOR_TEXT_MUTED).apply {
            text = formatMediaTime(0)
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
        }
        val progressView = ProgressBar(
            context,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = MEDIA_PROGRESS_MAX
            progress = 0
            progressTintList = ColorStateList.valueOf(COLOR_ACCENT)
            progressBackgroundTintList = ColorStateList.valueOf(COLOR_CARD)
        }
        val progressRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(currentTimeView, linearParams(dp(48), MATCH_PARENT))
            addView(progressView, linearParams(0, dp(4), 1f).apply {
                leftMargin = dp(10)
                rightMargin = dp(10)
            })
            addView(durationView, linearParams(dp(48), MATCH_PARENT))
        }
        addView(progressRow, linearParams(MATCH_PARENT, dp(28)).apply {
            topMargin = dp(4)
        })

        val controls = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val previousButton = mediaButton(
            R.drawable.ic_previous,
            R.string.previous_track,
            borderless = true,
            iconSizeDp = 28
        ) { skipPrevious() }
        val playButton = mediaButton(
            R.drawable.ic_play,
            R.string.play,
            borderless = true,
            iconSizeDp = 38
        ) { togglePlayback() }
        val nextButton = mediaButton(
            R.drawable.ic_next,
            R.string.next_track,
            borderless = true,
            iconSizeDp = 28
        ) { skipNext() }
        controls.addView(previousButton, linearParams(dp(62), dp(62)))
        controls.addView(playButton, linearParams(dp(84), dp(78)).apply {
            leftMargin = dp(14)
            rightMargin = dp(14)
        })
        controls.addView(nextButton, linearParams(dp(62), dp(62)))

        val realAudioTrack = RealAudioTrackView(context).apply {
            setStyle(wallpaperStore.loadAudioTrackStyle())
            setBottomAnchored(true)
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            contentDescription = getString(R.string.audio_track_permission_hint)
            setOnClickListener { requestAudioTrackPermission() }
        }
        val controlsAndTrack = FrameLayout(context).apply {
            addView(realAudioTrack, frameParams(MATCH_PARENT, MATCH_PARENT))
            addView(
                controls,
                FrameLayout.LayoutParams(MATCH_PARENT, dp(82), Gravity.TOP)
            )
        }
        addView(controlsAndTrack, linearParams(MATCH_PARENT, dp(if (compact) 82 else 104)).apply {
            topMargin = dp(4)
        })

        val panelViews = MediaPanelViews(
            title = titleView,
            artist = artistView,
            lyrics = lyricsView,
            previous = previousButton,
            play = playButton,
            next = nextButton,
            playIconColor = COLOR_ACCENT,
            artwork = artworkView,
            contentSwitcher = mediaContent,
            progress = progressView,
            currentTime = currentTimeView,
            duration = durationView,
            musicAppIcon = musicAppIcon,
            authorizationLabel = authorizationLabel,
            audioPulse = audioPulseView,
            audioTrack = realAudioTrack,
            lyricsContainer = lyricsScroller,
            lyricsScroller = lyricsScroller,
            playIconSizeDp = 38
        )
        mediaContent.setOnClickListener { toggleMediaContent(panelViews) }
        lyricsView.setOnClickListener { toggleMediaContent(panelViews) }
        mediaPanels += panelViews
        updateMediaUi()
    }

    private fun toggleMediaContent(panel: MediaPanelViews) {
        if (panel.artwork == null) return
        panel.showingLyrics = !panel.showingLyrics
        renderMediaContent(panel)
        if (panel.showingLyrics) updateMediaProgressUi()
    }

    private fun renderMediaContent(panel: MediaPanelViews) {
        val artwork = panel.artwork ?: return
        artwork.visibility = if (panel.showingLyrics) View.GONE else View.VISIBLE
        panel.lyricsContainer?.visibility = if (panel.showingLyrics) View.VISIBLE else View.GONE
        val nextModeRes = if (panel.showingLyrics) R.string.show_artwork else R.string.show_lyrics
        panel.contentSwitcher?.contentDescription = getString(nextModeRes)
    }

    private fun updateMediaArtwork(panel: MediaPanelViews, bitmap: Bitmap?) {
        val artwork = panel.artwork ?: return
        if (bitmap == null) {
            artwork.scaleType = ImageView.ScaleType.CENTER
            val padding = if (CarPlatform.universal) 0 else dp(82)
            artwork.setPadding(padding, padding, padding, padding)
            artwork.setImageDrawable(tintedIcon(R.drawable.ic_music, Color.WHITE, 64))
        } else {
            artwork.scaleType = ImageView.ScaleType.CENTER_CROP
            artwork.setPadding(0, 0, 0, 0)
            artwork.setImageBitmap(bitmap)
        }
        renderMediaContent(panel)
    }

    private fun bindAppIcon(view: ImageView, app: LaunchableApp) {
        if (view.tag === app) return
        view.tag = app
        if (appIcons[app] == null) view.setImageResource(R.drawable.ic_apps)
        appIcons.request(app, view) { icon ->
            if (view.tag === app && !isDestroyed) {
                view.setImageDrawable(icon?.constantState?.newDrawable(resources) ?: icon
                    ?: packageManager.defaultActivityIcon)
            }
        }
    }

    private fun musicSourceIcon(app: LaunchableApp?): Drawable? {
        if (app == null) return null
        val page = musicPage ?: return null
        val cached = appIcons[app]
        if (cached == null) appIcons.request(app, page) { icon ->
            if (icon != null && activityStarted && currentLayoutMode == LayoutMode.MUSIC &&
                musicPage === page && app.component.packageName == currentPlayer() && app in installedApps) {
                updateMediaUi()
            }
        }
        return cached
    }

    private fun updateMusicAppBadge(panel: MediaPanelViews, selectedPackage: String?) {
        val iconView = panel.musicAppIcon ?: return
        val authorizationLabel = panel.authorizationLabel ?: return
        val selectedApp = installedApps.firstOrNull {
            it.component.packageName == selectedPackage
        }
        if (selectedApp == null) {
            iconView.tag = null
            iconView.setImageDrawable(null)
            iconView.visibility = View.GONE
            authorizationLabel.visibility = View.VISIBLE
            panel.audioPulse?.visibility = View.GONE
            panel.audioPulse?.setPlaying(false)
            panel.audioTrack?.visibility = View.GONE
            panel.audioTrack?.clearWaveform()
        } else {
            bindAppIcon(iconView, selectedApp)
            iconView.visibility = View.VISIBLE
            authorizationLabel.visibility = View.GONE
            panel.audioPulse?.visibility = View.VISIBLE
            panel.audioTrack?.visibility = View.VISIBLE
        }
    }

    private fun updatePanelLyrics(
        panel: MediaPanelViews,
        lyrics: CharSequence,
        timedLines: List<TimedLyricLine> = emptyList()
    ) {
        if (
            panel.lyrics.text.toString() == lyrics.toString() &&
            panel.timedLyrics == timedLines
        ) {
            return
        }
        panel.timedLyrics = timedLines
        panel.currentTimedLyricIndex = -1
        panel.lyrics.text = lyrics
        panel.lyricsScroller?.let { scroller ->
            scroller.post { scroller.scrollTo(0, 0) }
        }
    }

    private fun syncLyricsToPosition(panel: MediaPanelViews, positionMs: Long) {
        if (!panel.showingLyrics || panel.timedLyrics.isEmpty()) return
        val lyricIndex = activeTimedLyricIndex(panel.timedLyrics, positionMs)
        if (lyricIndex == panel.currentTimedLyricIndex) return

        val rawLyrics = panel.lyrics.text.toString()
        val lines = rawLyrics.split('\n')
        val lineIndex = lyricIndex.coerceIn(0, (lines.size - 1).coerceAtLeast(0))
        var lineStart = 0
        repeat(lineIndex) { index -> lineStart += lines[index].length + 1 }
        val lineEnd = (lineStart + lines.getOrElse(lineIndex) { "" }.length)
            .coerceAtMost(rawLyrics.length)
        val highlighted = SpannableString(rawLyrics)
        if (lyricIndex >= 0 && lineEnd > lineStart) {
            highlighted.setSpan(
                ForegroundColorSpan(COLOR_ACCENT),
                lineStart,
                lineEnd,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            highlighted.setSpan(
                StyleSpan(Typeface.BOLD),
                lineStart,
                lineEnd,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        panel.lyrics.text = highlighted
        panel.currentTimedLyricIndex = lyricIndex

        panel.lyricsScroller?.let { scroller ->
            scroller.post {
                if (lyricIndex < 0) {
                    scroller.smoothScrollTo(0, 0)
                    return@post
                }
                val layout = panel.lyrics.layout ?: return@post
                val visualLine = layout.getLineForOffset(lineStart.coerceAtMost(rawLyrics.length))
                val lineCenter = (layout.getLineTop(visualLine) + layout.getLineBottom(visualLine)) / 2
                val targetY = (lineCenter - scroller.height / 2).coerceAtLeast(0)
                scroller.smoothScrollTo(0, targetY)
            }
        }
    }

    private fun View.configureMediaPanelActions() {
        setOnClickListener {
            if (currentPlayer() == null && !musicAppStore.follow) {
                showMusicAppSelector()
            } else if (!hasNotificationAccess()) {
                openMediaAccessSettings()
            } else {
                openCurrentMediaApp()
            }
        }
        setOnLongClickListener {
            showMusicAppSelector()
            true
        }
    }

    private fun mediaButton(
        iconRes: Int,
        descriptionRes: Int,
        primary: Boolean = false,
        borderless: Boolean = false,
        iconSizeDp: Int = 24,
        action: () -> Unit
    ): ImageButton =
        ImageButton(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageDrawable(tintedIcon(
                iconRes,
                if (primary) COLOR_BUTTON_TEXT else Color.WHITE,
                iconSizeDp
            ))
            contentDescription = getString(descriptionRes)
            setPadding(dp(15), dp(15), dp(15), dp(15))
            background = when {
                primary -> mediaControlBackground(primary = true)
                borderless -> mediaControlBackground(primary = false)
                else -> actionBackground(primary = false, radius = dp(16).toFloat())
            }
            setOnClickListener { action() }
        }

    private fun mediaControlBackground(primary: Boolean): Drawable = StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_pressed),
            roundedBackground(
                if (primary) COLOR_ACCENT_PRESSED else COLOR_CARD_PRESSED,
                dp(40).toFloat()
            )
        )
        addState(
            intArrayOf(),
            roundedBackground(
                if (primary) COLOR_ACCENT else Color.TRANSPARENT,
                dp(40).toFloat()
            )
        )
    }

    private fun createFavoritesPanel(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(14), dp(18), dp(12))
        background = roundedBackground(COLOR_PANEL_TRANSLUCENT, dp(22).toFloat(), COLOR_CARD_STROKE, dp(1))
        elevation = dp(2).toFloat()

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(textView(22f, Color.WHITE).apply {
                text = getString(R.string.favorites)
                typeface = Typeface.create("sans", Typeface.BOLD)
            }, linearParams(0, WRAP_CONTENT, 1f))
            addView(ImageButton(context).apply {
                setImageDrawable(tintedIcon(R.drawable.ic_apps, COLOR_ACCENT))
                contentDescription = getString(R.string.all_apps)
                setPadding(dp(9), dp(9), dp(9), dp(9))
                background = actionBackground(primary = false, radius = dp(14).toFloat())
                setOnClickListener { showAppDrawer() }
            }, linearParams(dp(40), dp(40)))
        }
        if (stacked) {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(4), dp(12), dp(4))
            addView(header, dp(152), WRAP_CONTENT)
        } else addView(header)
        favoritesGrid = GridLayout(context).apply {
            columnCount = favoriteColumns
            rowCount = FAVORITES_LIMIT / favoriteColumns
            alignmentMode = GridLayout.ALIGN_BOUNDS
            useDefaultMargins = false
        }
        addView(favoritesGrid, if (stacked) linearParams(0, MATCH_PARENT, 1f)
            else linearParams(MATCH_PARENT, 0, 1f))
    }

    private fun loadInstalledApps() {
        if (!appsDirty || loadingApps || !activityStarted) return
        loadingApps = true
        val generation = appLoadGeneration
        appLoader.execute {
            val snapshot = runCatching { appRepository.load() }.getOrNull()
            val launchable = appRepository.installedLaunchablePackages
            mainHandler.post {
                loadingApps = false
                if (!activityStarted || isFinishing || isDestroyed) return@post
                if (generation != appLoadGeneration) {
                    loadInstalledApps()
                    return@post
                }
                // Failure and incomplete boot snapshots must not replace a known-good list.
                if (snapshot == null || launchable.isEmpty() || snapshot.isEmpty()) {
                    if (installedApps.isEmpty()) appCountView.setText(R.string.apps_retry)
                    if (retryScan) {
                        retryScan = false
                        mainHandler.postDelayed(refreshApps, 2500L)
                    }
                    return@post
                }
                val settingsOnly = snapshot.all { it.component.packageName == ANDROID_SETTINGS_PACKAGE }
                if (settingsOnly && retryScan) {
                    retryScan = false
                    mainHandler.postDelayed(refreshApps, 2500L)
                    if (installedApps.isNotEmpty()) return@post
                } else {
                    appsDirty = false
                }
                installedApps = snapshot
                refreshNavigationTarget()
                favoritesStore.loadAndReconcile(
                    snapshot.mapTo(mutableSetOf()) { it.component.flattenToString() }, FAVORITES_LIMIT
                )
                appCountView.text = getString(R.string.apps_count, snapshot.size)
                renderFavorites()
                if (musicAppStore.follow || activeMediaController?.packageName != currentPlayer()) {
                    chooseSession()
                } else updateMediaUi()
            }
        }
    }

    private fun showAppDrawer(manage: Boolean = false) {
        val appSnapshot = installedApps
        if (appSnapshot.isEmpty()) {
            LauncherToast.show(this, R.string.apps_loading)
            loadInstalledApps()
            return
        }
        val installedComponents = appSnapshot
            .mapTo(mutableSetOf()) { it.component.flattenToString() }
        val originalSelection = favoritesStore.current()
            .filter(installedComponents::contains)
        val selectedComponents = originalSelection.toCollection(linkedSetOf())
        var selectionMode = manage
        val appAdapter = AppGridAdapter(
            apps = appSnapshot,
            favoriteSelection = selectedComponents,
            selectionMode = selectionMode
        )
        val searchInput = EditText(this).apply {
            hint = getString(R.string.search_apps)
            setSingleLine(true)
            textSize = 18f
            setTextColor(Color.WHITE)
            setHintTextColor(COLOR_TEXT_MUTED)
            setPadding(dp(20), 0, dp(20), 0)
            background = roundedBackground(COLOR_CARD, dp(18).toFloat())
        }
        val grid = GridView(this).apply {
            numColumns = when {
                compact -> if (manage) 3 else 4
                manage -> MUSIC_SELECTOR_COLUMNS
                stacked -> 5
                else -> APP_DRAWER_COLUMNS
            }
            horizontalSpacing = dp(10)
            verticalSpacing = dp(12)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            clipToPadding = false
            setSelector(android.R.color.transparent)
            adapter = appAdapter
        }
        val selectionStatus = textView(15f, COLOR_TEXT_MUTED).apply {
            gravity = Gravity.CENTER_VERTICAL
        }
        val cancelSelectionButton = dialogActionButton(R.string.cancel, primary = false)
        val manageFavoritesButton = dialogActionButton(R.string.manage_favorites, primary = true)
        val selectionBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(selectionStatus, linearParams(0, MATCH_PARENT, 1f))
            addView(cancelSelectionButton, linearParams(dp(100), dp(48)).apply {
                rightMargin = dp(10)
            })
            addView(manageFavoritesButton, linearParams(dp(150), dp(48)))
        }
        val drawerContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, 0)
            addView(searchInput, linearParams(MATCH_PARENT, dp(58)))
            addView(selectionBar, linearParams(MATCH_PARENT, dp(58)).apply {
                topMargin = dp(8)
            })
            addView(grid, linearParams(MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(4)
            })
        }
        val section = section(
            titleRes = R.string.all_apps,
            subtitleRes = R.string.pin_app,
            iconRes = R.drawable.ic_apps,
            content = drawerContent
        )

        fun updateSelectionUi() {
            selectionStatus.text = getString(
                R.string.favorites_selection_count,
                selectedComponents.size,
                FAVORITES_LIMIT
            )
            cancelSelectionButton.visibility = if (selectionMode) View.VISIBLE else View.GONE
            manageFavoritesButton.text = getString(
                if (selectionMode) R.string.save_favorites else R.string.manage_favorites
            )
            appAdapter.updateFavoriteSelection(selectedComponents, selectionMode)
        }

        fun toggleSelection(app: LaunchableApp) {
            val component = app.component.flattenToString()
            val result = togglePinnedComponent(
                selectedComponents.toList(),
                component,
                FAVORITES_LIMIT
            )
            if (result.limitReached) {
                LauncherToast.show(this, R.string.favorites_full)
                return
            }
            selectedComponents.clear()
            selectedComponents.addAll(result.components)
            updateSelectionUi()
        }

        grid.setOnItemClickListener { _, _, position, _ ->
            appAdapter.getItemOrNull(position)?.let { app ->
                if (selectionMode) {
                    toggleSelection(app)
                } else {
                    launch(app)
                    section.close()
                }
            }
        }
        grid.setOnItemLongClickListener { _, _, position, _ ->
            val app = appAdapter.getItemOrNull(position) ?: return@setOnItemLongClickListener false
            val result = handleFavoriteLongPress(
                selectedComponents.toList(),
                app.component.flattenToString(),
                FAVORITES_LIMIT
            )
            selectionMode = result.selectionMode
            if (result.limitReached) {
                LauncherToast.show(this, R.string.favorites_full)
            } else {
                selectedComponents.clear()
                selectedComponents.addAll(result.components)
            }
            updateSelectionUi()
            true
        }
        manageFavoritesButton.setOnClickListener {
            if (!selectionMode) {
                selectionMode = true
                updateSelectionUi()
            } else {
                favoritesStore.save(selectedComponents.toList())
                renderFavorites()
                LauncherToast.show(this, R.string.favorites_updated)
                section.close()
            }
        }
        cancelSelectionButton.setOnClickListener {
            if (manage) return@setOnClickListener section.close()
            selectedComponents.clear()
            selectedComponents.addAll(originalSelection)
            selectionMode = false
            updateSelectionUi()
        }
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) {
                val query = text?.toString()?.trim().orEmpty()
                appAdapter.submitApps(
                    if (query.isEmpty()) {
                        appSnapshot
                    } else {
                        appSnapshot.filter {
                            it.label.contains(query, ignoreCase = true) ||
                                it.component.packageName.contains(query, ignoreCase = true)
                        }
                    }
                )
            }

            override fun afterTextChanged(text: Editable?) = Unit
        })
        updateSelectionUi()
        section.show()
    }

    private fun showMusicAppSelector() {
        val candidates = installedApps.distinctBy { it.component.packageName }
            .sortedByDescending(::isLikelyMusicApp)
        val selectedPackage = currentPlayer()
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val follow = android.widget.Switch(this).apply {
            id = R.id.music_follow
            text = getString(R.string.music_auto)
            textSize = 21f
            setTextColor(Color.WHITE)
            isChecked = musicAppStore.follow
        }
        body.addView(follow, linearParams(MATCH_PARENT, dp(62)))
        body.addView(textView(17f, accent).apply { setText(R.string.music_all) })
        val grid = GridView(this).apply {
            numColumns = if (compact) 3 else MUSIC_SELECTOR_COLUMNS
            horizontalSpacing = dp(12)
            verticalSpacing = dp(12)
            setPadding(0, dp(16), 0, dp(8))
            clipToPadding = false
            setSelector(android.R.color.transparent)
            adapter = AppGridAdapter(candidates, selectedPackage)
        }
        body.addView(grid, linearParams(MATCH_PARENT, 0, 1f))
        val section = section(
            titleRes = R.string.select_music_app,
            subtitleRes = R.string.media_hint,
            iconRes = R.drawable.ic_music,
            content = body,
            widthFraction = 0.72f,
            heightFraction = 0.7f
        )
        follow.setOnCheckedChangeListener { _, checked ->
            if (!checked) {
                selectedPackage?.let(musicAppStore::select)
                lastPlayer = null
            }
            musicAppStore.follow = checked
            section.close()
            connectToMediaSession()
            if (checked && !hasNotificationAccess()) openMediaAccessSettings()
        }
        grid.setOnItemClickListener { _, _, index, _ ->
            val selected = candidates[index]
            musicAppStore.follow = false
            lastPlayer = null
            musicAppStore.select(selected.component.packageName)
            section.close()
            connectToMediaSession()
            LauncherToast.show(this, getString(R.string.music_app_selected, selected.label))
        }
        section.show()
    }

    private fun dialogActionButton(textRes: Int, primary: Boolean): Button = Button(this).apply {
        text = getString(textRes)
        textSize = 15f
        setTextColor(if (primary) COLOR_BUTTON_TEXT else Color.WHITE)
        isAllCaps = false
        minWidth = 0
        minHeight = 0
        setPadding(dp(14), 0, dp(14), 0)
        background = actionBackground(primary, dp(16).toFloat())
    }

    private fun createLauncherDialog(
        titleRes: Int,
        subtitleRes: Int,
        iconRes: Int,
        content: View,
        widthFraction: Float = 0.9f,
        heightFraction: Float = 0.84f,
        headerActions: View? = null
    ): Dialog {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(ImageView(this).apply {
            setImageDrawable(tintedIcon(iconRes, Color.WHITE, 28))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = roundedBackground(COLOR_ACCENT_DARK, dp(18).toFloat())
        }, linearParams(dp(56), dp(56)).apply {
            rightMargin = dp(16)
        })

        val titleColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            addView(textView(27f, Color.WHITE).apply {
                text = getString(titleRes)
                typeface = Typeface.create("sans", Typeface.BOLD)
            })
            addView(textView(15f, COLOR_TEXT_MUTED).apply {
                id = R.id.dialog_hint
                text = getString(subtitleRes)
                setPadding(0, dp(5), 0, 0)
            })
        }
        header.addView(titleColumn, linearParams(0, MATCH_PARENT, 1f))
        if (headerActions != null) {
            header.addView(headerActions, linearParams(0, MATCH_PARENT, 1.2f))
        }
        header.addView(ImageButton(this).apply {
            setImageDrawable(tintedIcon(R.drawable.ic_close, Color.WHITE, 24))
            contentDescription = getString(R.string.close)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = actionBackground(primary = false, radius = dp(17).toFloat())
            setOnClickListener { dialog.dismiss() }
        }, linearParams(dp(54), dp(54)).apply {
            leftMargin = dp(16)
        })

        val surface = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(26), dp(24), dp(26), dp(22))
            background = roundedBackground(
                COLOR_PANEL,
                dp(28).toFloat(),
                COLOR_CARD_STROKE,
                dp(1)
            )
            elevation = dp(12).toFloat()
            addView(header, linearParams(MATCH_PARENT, dp(60)))
            addView(content, linearParams(MATCH_PARENT, 0, 1f))
        }
        dialog.setContentView(surface)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            attributes = attributes.apply { dimAmount = 0.62f }
        }
        dialog.setOnShowListener {
            if (profile.effectiveOptions.motion) {
                surface.translationY = dp(16).toFloat()
                surface.alpha = 0.7f
                surface.animate().translationY(0f).alpha(1f).setDuration(180).start()
            }
            dialog.window?.apply {
                val metrics = resources.displayMetrics
                // Some taskbar implementations report a taller Configuration than the laid-out content.
                val area = when {
                    !CarPlatform.universal -> LauncherArea(metrics.widthPixels, metrics.heightPixels)
                    foreground.width > 0 && foreground.height > 0 ->
                        LauncherArea(foreground.width, foreground.height)
                    else -> launcherArea()
                }
                setLayout(
                    (area.width * widthFraction).toInt(),
                    (area.height * heightFraction).toInt()
                )
                setGravity(Gravity.CENTER)
                if (CarPlatform.universal) attributes = attributes.apply {
                    x = clearance.horizontal / 2
                    y = clearance.vertical / 2
                }
            }
        }
        dialog.setOnDismissListener {
            if (activeDialog === dialog) activeDialog = null
        }
        activeDialog = dialog
        return dialog
    }

    private fun isLikelyMusicApp(app: LaunchableApp): Boolean {
        val searchable = (app.label + " " + app.component.packageName).lowercase(Locale.ROOT)
        return MUSIC_APP_KEYWORDS.any(searchable::contains)
    }

    private fun renderFavorites() {
        favoritesGrid.removeAllViews()
        val appsByComponent = installedApps.associateBy { it.component.flattenToString() }
        val pinned = favoritesStore.current().mapNotNull(appsByComponent::get)

        repeat(FAVORITES_LIMIT) { index ->
            val app = pinned.getOrNull(index)
            val tile = if (app == null) View(this) else createFavoriteTile(app)
            val params = GridLayout.LayoutParams(
                GridLayout.spec(index / favoriteColumns, 1f),
                GridLayout.spec(index % favoriteColumns, 1f)
            ).apply {
                width = 0
                height = 0
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            favoritesGrid.addView(tile, params)
        }
    }

    private fun createFavoriteTile(app: LaunchableApp): View = createAppTile(app).apply {
        setOnClickListener { launch(app) }
        setOnLongClickListener {
            toggleFavorite(app)
            true
        }
    }

    private fun createAppTile(app: LaunchableApp): View = AppTileView(this, compact = true).apply { bind(app) }

    private fun toggleFavorite(app: LaunchableApp) {
        val component = app.component.flattenToString()
        val installedComponents = installedApps
            .mapTo(mutableSetOf()) { it.component.flattenToString() }
        val pinned = reconcilePinnedComponents(
            favoritesStore.current(),
            installedComponents,
            FAVORITES_LIMIT
        ).toMutableList()
        if (component !in installedComponents) {
            favoritesStore.save(pinned)
            LauncherToast.show(this, R.string.app_unavailable)
            return
        }
        val existingIndex = pinned.indexOf(component)
        val message = if (existingIndex >= 0) {
            pinned.removeAt(existingIndex)
            getString(R.string.unpinned, app.label)
        } else {
            if (pinned.size >= FAVORITES_LIMIT) {
                LauncherToast.show(this, R.string.favorites_full)
                return
            }
            pinned.add(component)
            getString(R.string.pinned, app.label)
        }
        favoritesStore.save(pinned)
        renderFavorites()
        LauncherToast.show(this, message)
    }

    private fun launch(app: LaunchableApp) {
        runCatching { appRepository.launch(app) }.onFailure {
            LauncherToast.show(this, getString(R.string.launch_failed, app.label))
        }
    }

    private fun cleanCachedApps() {
        LauncherToast.show(this, R.string.cleaning_background)
        appLoader.execute {
            val activityManager = getSystemService(ActivityManager::class.java)
            val protectedPackages = CarPlatform.protectedPackages + listOfNotNull(
                packageName,
                musicAppStore.selectedPackage(),
                activeMediaController?.packageName
            )
            val candidates = activityManager.runningAppProcesses.orEmpty()
                .asSequence()
                .filter { it.importance >= ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED }
                .flatMap { it.pkgList.orEmpty().asSequence() }
                .distinct()
                .filterNot { candidate ->
                    protectedPackages.any { protected ->
                        candidate == protected || candidate.startsWith(protected + ".")
                    }
                }
                .filter { candidate ->
                    runCatching {
                        val appInfo = packageManager.getApplicationInfo(candidate, 0)
                        appInfo.uid >= Process.FIRST_APPLICATION_UID &&
                            appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM == 0
                    }.getOrDefault(false)
                }
                .toList()

            candidates.forEach(activityManager::killBackgroundProcesses)
            mainHandler.post {
                LauncherToast.show(
                    this,
                    if (candidates.isEmpty()) {
                        getString(R.string.nothing_to_clean)
                    } else {
                        getString(R.string.background_cleaned, candidates.size)
                    }
                )
            }
        }
    }

    private fun connectToMediaSession() {
        if (!activityStarted) return
        mainHandler.removeCallbacks(retryMedia)
        if (!hasNotificationAccess()) {
            reconnect.reset()
            MediaNotificationListener.setObservedPackage(null)
            disconnectMediaSession()
            updateMediaUi()
            return
        }
        val listenerComponent = ComponentName(this, MediaNotificationListener::class.java)
        runCatching {
            if (!mediaSessionListenerRegistered) {
                mediaSessionManager.addOnActiveSessionsChangedListener(
                    activeSessionsListener,
                    listenerComponent,
                    mainHandler
                )
                mediaSessionListenerRegistered = true
            }
            connectToMediaController(mediaSessionManager.getActiveSessions(listenerComponent))
            reconnect.reset()
        }.onFailure {
            disconnectMediaSession()
            updateMediaUi()
            if (CarPlatform.universal && hasNotificationAccess()) {
                reconnect.nextDelay()?.let { mainHandler.postDelayed(retryMedia, it) }
            }
        }
    }

    private fun connectToMediaController(controllers: List<MediaController>) {
        if (!activityStarted || !mediaSessionListenerRegistered) return
        sessionList.forEach { it.unregisterCallback(sessionWatcher) }
        sessionList = controllers
        if (musicAppStore.follow) {
            controllers.forEach { it.registerCallback(sessionWatcher, mainHandler) }
        }
        chooseSession()
    }

    private fun chooseSession() {
        val locked = musicAppStore.selectedPackage()
        val follow = musicAppStore.follow
        val choices = sessionList.map { player ->
            player.candidate(locked, follow) {
                installedApps.any { it.component.packageName == player.packageName && isLikelyMusicApp(it) }
            }
        }
        val selected = choosePlayer(choices, locked, follow, lastPlayer)?.let(sessionList::get)
        if (activeMediaController?.sessionToken != selected?.sessionToken) {
            activeMediaController?.unregisterCallback(mediaControllerCallback)
            activeMediaController = selected
            selected?.registerCallback(mediaControllerCallback, mainHandler)
        }
        if (follow && selected != null) lastPlayer = selected.packageName
        MediaNotificationListener.setObservedPackage(currentPlayer())
        updateMediaUi()
    }

    private fun disconnectMediaSession() {
        sessionList.forEach { it.unregisterCallback(sessionWatcher) }
        sessionList = emptyList()
        activeMediaController?.unregisterCallback(mediaControllerCallback)
        activeMediaController = null
        if (mediaSessionListenerRegistered) {
            runCatching { mediaSessionManager.removeOnActiveSessionsChangedListener(activeSessionsListener) }
            mediaSessionListenerRegistered = false
        }
    }

    private fun updateMediaUi() {
        if (!activityStarted || mediaPanels.isEmpty() || artView != null) return
        val selectedPackage = currentPlayer()
        val source = installedApps.firstOrNull { it.component.packageName == selectedPackage }
        val controller = activeMediaController?.takeIf { it.packageName == selectedPackage }
        when {
            selectedPackage == null && musicAppStore.follow && hasNotificationAccess() -> return renderIdleMedia(
                null, getString(R.string.music_auto), R.string.media_follow_hint, R.string.media_lyrics_waiting
            )
            selectedPackage == null -> return renderIdleMedia(
                null, getString(R.string.music_app_not_selected),
                R.string.music_app_not_selected_hint, R.string.media_lyrics_not_selected
            )
            !hasNotificationAccess() -> return renderIdleMedia(
                selectedPackage, getString(R.string.media_permission_title),
                R.string.media_permission_description, R.string.media_lyrics_permission_required
            )
            controller == null -> return renderIdleMedia(
                selectedPackage, source?.label ?: getString(R.string.media_waiting_title),
                R.string.music_app_idle_hint, R.string.media_lyrics_waiting, canLaunch = true
            )
        }

        val metadata = controller.metadata
        val playbackState = controller.playbackState
        val title = metadata?.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: metadata?.getText(MediaMetadata.METADATA_KEY_TITLE)
            ?: getString(R.string.media_unknown_title)
        val artist = metadata?.getText(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getText(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: getString(R.string.media_unknown_artist)
        val artwork = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val lyrics = findLyrics(controller) ?: LyricsContent(
            getString(R.string.media_lyrics_unavailable)
        )
        val isPlaying = playbackState?.state == PlaybackState.STATE_PLAYING
        if (isPlaying) status.song(title.toString(), currentLayoutMode == LayoutMode.CLASSIC)
        val actions = transportActions(playbackState?.actions)
        if (currentLayoutMode == LayoutMode.CLASSIC) mediaPanels.forEach { panel ->
            panel.title.text = title
            panel.artist.text = artist
            updatePanelLyrics(panel, lyrics.text, lyrics.timedLines)
            panel.previous.isEnabled = actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L
            panel.next.isEnabled = actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L
            panel.play.isEnabled = canToggle(actions, isPlaying)
            panel.previous.alpha = if (panel.previous.isEnabled) 1f else DISABLED_CONTROL_ALPHA
            panel.play.alpha = if (panel.play.isEnabled) 1f else DISABLED_CONTROL_ALPHA
            panel.next.alpha = if (panel.next.isEnabled) 1f else DISABLED_CONTROL_ALPHA
            panel.play.setImageDrawable(tintedIcon(
                if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                panel.playIconColor,
                panel.playIconSizeDp
            ))
            panel.play.contentDescription = getString(if (isPlaying) R.string.pause else R.string.play)
            updateMediaArtwork(panel, artwork)
            updateMusicAppBadge(panel, selectedPackage)
            panel.audioPulse?.setPlaying(isPlaying)
        }
        mediaPlaying = isPlaying
        rememberMediaProgress(
            playbackState,
            metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L
        )
        if (currentLayoutMode == LayoutMode.MUSIC) {
            musicPage?.bind(
                source?.label ?: selectedPackage, title.toString(), artist.toString(),
                artwork, lyrics, isPlaying, true,
                metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID),
                playbackState?.activeQueueItemId, musicSourceIcon(source)
            )
        }
        refreshPlayback()
    }

    private fun renderIdleMedia(
        selected: String?, title: String, hint: Int, message: Int, canLaunch: Boolean = false
    ) {
        val artist = getString(hint)
        val lyrics = getString(message)
        if (currentLayoutMode == LayoutMode.CLASSIC) mediaPanels.forEach { panel ->
            panel.title.text = title
            panel.artist.text = artist
            updatePanelLyrics(panel, lyrics)
            panel.previous.isEnabled = false
            panel.next.isEnabled = false
            panel.play.isEnabled = canLaunch
            panel.previous.alpha = DISABLED_CONTROL_ALPHA
            panel.next.alpha = DISABLED_CONTROL_ALPHA
            panel.play.alpha = if (canLaunch) 1f else DISABLED_CONTROL_ALPHA
            panel.play.setImageDrawable(tintedIcon(
                R.drawable.ic_play,
                if (canLaunch) panel.playIconColor else COLOR_TEXT_MUTED,
                panel.playIconSizeDp
            ))
            panel.play.contentDescription = getString(R.string.play)
            updateMediaArtwork(panel, null)
            updateMusicAppBadge(panel, selected)
            panel.audioPulse?.setPlaying(false)
        }
        mediaPlaying = false
        rememberMediaProgress(null, 0L)
        if (currentLayoutMode == LayoutMode.MUSIC) {
            val source = installedApps.firstOrNull { it.component.packageName == selected }
            musicPage?.bind(
                source?.label ?: getString(R.string.select_music_app), title, artist, null,
                LyricsContent(lyrics), false, false, sourceIcon = musicSourceIcon(source)
            )
        }
        refreshPlayback()
    }

    private fun refreshPlayback() {
        ensureMediaProgressTicker()
        updateOutputMixVisualizerState()
        updateMediaProgressUi()
    }

    /** 进度只按本地时钟推算，避免每秒向媒体会话发 binder 取 metadata/playbackState。 */
    private fun rememberMediaProgress(state: PlaybackState?, durationMs: Long) {
        mediaDurationMs = durationMs
        if (state == null) {
            mediaPositionBaseMs = 0L
            mediaPositionTimestampMs = 0L
            mediaPlaybackSpeed = 0f
            return
        }
        mediaPositionBaseMs = state.position.coerceAtLeast(0L)
        mediaPlaybackSpeed =
            if (state.state == PlaybackState.STATE_PLAYING) state.playbackSpeed else 0f
        mediaPositionTimestampMs = if (mediaPlaybackSpeed != 0f) {
            if (state.lastPositionUpdateTime > 0L) {
                state.lastPositionUpdateTime
            } else {
                SystemClock.elapsedRealtime()
            }
        } else {
            0L
        }
    }

    /** 低频校准：应对少数只更新位置、不发回调的会话。 */
    private fun resyncMediaProgress() {
        lastMediaResyncElapsedMs = SystemClock.elapsedRealtime()
        val controller = activeMediaController
        rememberMediaProgress(
            controller?.playbackState,
            controller?.metadata
                ?.getLong(MediaMetadata.METADATA_KEY_DURATION)
                ?.coerceAtLeast(0L)
                ?: 0L
        )
    }

    private fun ensureMediaProgressTicker() {
        mainHandler.removeCallbacks(mediaProgressUpdater)
        if (activityStarted && artView == null && mediaPlaying) mainHandler.post(mediaProgressUpdater)
    }

    private fun updateMediaProgressUi() {
        if (artView != null) return
        val elapsed = if (mediaPositionTimestampMs > 0L && mediaPlaybackSpeed != 0f) {
            ((SystemClock.elapsedRealtime() - mediaPositionTimestampMs) * mediaPlaybackSpeed).toLong()
        } else {
            0L
        }
        val position = clampMediaPosition(mediaPositionBaseMs + elapsed, mediaDurationMs)
        if (currentLayoutMode == LayoutMode.MUSIC) {
            musicPage?.progress(position, mediaDurationMs)
            return
        }
        mediaPanels.forEach { panel ->
            panel.progress?.progress = calculateMediaProgress(
                position,
                mediaDurationMs,
                MEDIA_PROGRESS_MAX
            )
            panel.currentTime?.text = formatMediaTime(position)
            panel.duration?.text = if (mediaDurationMs > 0L) {
                formatMediaTime(mediaDurationMs)
            } else {
                getString(R.string.media_duration_unknown)
            }
            syncLyricsToPosition(panel, position)
        }
    }

    private fun togglePlayback() {
        if (!hasNotificationAccess()) {
            openMediaAccessSettings()
            return
        }
        activeMediaController?.let { controller ->
            if (controller.playbackState?.state == PlaybackState.STATE_PLAYING) {
                controller.transportControls.pause()
            } else {
                controller.transportControls.play()
            }
        } ?: openCurrentMediaApp()
    }

    private fun openCurrentMediaApp() {
        val mediaPackage = currentPlayer()
        if (mediaPackage == null) {
            showMusicAppSelector()
            return
        }
        runCatching { appRepository.launchPackage(mediaPackage) }
            .onFailure {
                LauncherToast.show(this, R.string.media_app_failed)
            }
    }

    private fun skipPrevious() {
        activeMediaController?.transportControls?.skipToPrevious()
    }

    private fun skipNext() {
        activeMediaController?.transportControls?.skipToNext()
    }

    private fun hasNotificationAccess(): Boolean {
        if (CarPlatform.universal) return notificationGrant() == true
        val enabledListeners = Settings.Secure.getString(
            contentResolver,
            ENABLED_NOTIFICATION_LISTENERS_SETTING
        ).orEmpty()
        return enabledListeners.split(':')
            .mapNotNull(ComponentName::unflattenFromString)
            .any { it.packageName == packageName }
    }

    private fun openMediaAccessSettings() {
        if (CarPlatform.universal) {
            openAccessSettings(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), appDetails())
            return
        }
        runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            .onFailure {
                LauncherToast.show(this, R.string.media_settings_failed)
            }
    }

    private fun registerPackageReceiver() {
        if (packageReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(packageReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(packageReceiver, filter)
        }
        packageReceiverRegistered = true
    }

    private var appearanceHour = -1

    private fun updateClock() {
        val now = Date()
        clockView.text = SimpleDateFormat("HH:mm", Locale.CHINA).format(now)
        dateView.text = SimpleDateFormat("M月d日 EEEE", Locale.CHINA).format(now)
        artDate?.text = dateView.text
        // Theme and greeting depend on the hour. Other preference edits update immediately.
        if (appearanceHour != java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
            updateAppearance()
        }
    }

    private fun updateVehicleTitle() {
        val label = profile.options.vehicleLabel(detectedName, getString(R.string.vehicle_name))
        if (vehicleTitle.text != label) vehicleTitle.text = label
    }

    private fun updateAppearance() {
        updateVehicleTitle()
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        appearanceHour = hour
        val dark = profile.night(hour)
        musicPage?.configure(profile.effectiveOptions, dark)
        val greeting = when (hour) {
            in 5..11 -> R.string.welcome_morning
            in 12..17 -> R.string.welcome_day
            else -> R.string.welcome_evening
        }
        welcome.text = getString(greeting, profile.owner.ifBlank { getString(R.string.owner_default) })
        signature.text = profile.greeting.ifBlank { getString(R.string.vehicle_tagline) }
        accent = when {
            dark -> 0xffffbf79.toInt()
            !profile.adaptiveColor -> COLOR_ACCENT
            else -> when (wallpaperStore.loadSelection()) {
                WallpaperSelection.CUSTOM -> photoColor
                WallpaperSelection.SUNSET -> 0xffffa97a.toInt()
                WallpaperSelection.CYBER_GRID, WallpaperSelection.DIGITAL_NEBULA -> 0xffc9acff.toInt()
                WallpaperSelection.OCEAN, WallpaperSelection.HUD_CIRCUIT -> 0xff61eed8.toInt()
                else -> COLOR_ACCENT
            }
        }
        nightShade.visibility = if (dark) View.VISIBLE else View.GONE
        clockView.setTextColor(if (dark) accent else Color.WHITE)
        heroLabel.setTextColor(accent)
        navigationLabel.setTextColor(accent)
        navigationButton.background = actionBackground(true, dp(18).toFloat())
        secondaryActions.forEach { it.compoundDrawables.firstOrNull()?.setTint(accent) }
        mediaPanels.forEach { panel ->
            panel.progress?.progressTintList = ColorStateList.valueOf(accent)
            panel.authorizationLabel?.setTextColor(accent)
        }
        badge.background = roundedBackground(accent, dp(22).toFloat())
        badge.setTextColor(COLOR_BUTTON_TEXT)
        updatePageDots()
        vehicle.show(profile, accent)
        (pageContainer as? SwipePageContainer)?.motion = profile.effectiveOptions.motion
    }

    private fun textView(sizeSp: Float, color: Int): TextView = TextView(this).apply {
        textSize = sizeSp
        setTextColor(color)
        includeFontPadding = false
    }

    private fun tintedIcon(iconRes: Int, color: Int, sizeDp: Int = 24): Drawable =
        requireNotNull(getDrawable(iconRes)).mutate().apply {
            setTint(color)
            setBounds(0, 0, dp(sizeDp), dp(sizeDp))
        }

    private fun actionBackground(primary: Boolean, radius: Float): Drawable =
        StateListDrawable().apply {
            val normalColor = if (primary) accent else COLOR_CARD
            val pressedColor = if (primary) COLOR_ACCENT_PRESSED else COLOR_CARD_PRESSED
            addState(
                intArrayOf(android.R.attr.state_pressed),
                roundedBackground(pressedColor, radius, COLOR_CARD_STROKE, dp(1))
            )
            addState(
                intArrayOf(),
                roundedBackground(normalColor, radius, COLOR_CARD_STROKE, dp(1))
            )
        }

    private fun roundedBackground(
        color: Int,
        radius: Float,
        strokeColor: Int = Color.TRANSPARENT,
        strokeWidth: Int = 0
    ): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(color)
            if (strokeWidth > 0) setStroke(strokeWidth, strokeColor)
        }

    private fun space(width: Int): View = View(this).apply { minimumWidth = width }

    private fun linearParams(width: Int, height: Int, weight: Float = 0f) =
        LinearLayout.LayoutParams(width, height, weight)

    private fun frameParams(width: Int, height: Int) =
        FrameLayout.LayoutParams(width, height)

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    private inner class AppGridAdapter(
        apps: List<LaunchableApp>,
        private val selectedPackage: String? = null,
        favoriteSelection: Set<String> = emptySet(),
        selectionMode: Boolean = false
    ) : BaseAdapter() {
        private var apps: List<LaunchableApp> = apps
        private var favoriteSelection: Set<String> = favoriteSelection.toSet()
        private var selectionMode: Boolean = selectionMode

        override fun getCount(): Int = apps.size
        override fun getItem(position: Int): LaunchableApp = apps[position]
        override fun getItemId(position: Int): Long = position.toLong()

        fun getItemOrNull(position: Int): LaunchableApp? = apps.getOrNull(position)

        fun submitApps(newApps: List<LaunchableApp>) {
            apps = newApps
            notifyDataSetChanged()
        }

        fun updateFavoriteSelection(selected: Set<String>, enabled: Boolean) {
            favoriteSelection = selected.toSet()
            selectionMode = enabled
            notifyDataSetChanged()
        }

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val tile = convertView as? AppTileView ?: AppTileView(this@MainActivity).apply {
                minimumHeight = dp(112)
            }
            val app = getItem(position)
            val isFavoriteSelected = app.component.flattenToString() in favoriteSelection
            tile.bind(app, if (selectionMode) isFavoriteSelected else null)
            tile.background = if (
                app.component.packageName == selectedPackage ||
                selectionMode && isFavoriteSelected
            ) {
                roundedBackground(
                    COLOR_CARD_PRESSED,
                    dp(18).toFloat(),
                    COLOR_ACCENT,
                    dp(2)
                )
            } else {
                actionBackground(primary = false, radius = dp(18).toFloat())
            }
            return tile
        }
    }

    private inner class AppTileView(
        context: Context,
        private val compact: Boolean = false
    ) : LinearLayout(context) {
        private val iconView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        private val labelView = textView(if (compact) 12f else 16f, Color.WHITE).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(if (compact) 3 else 7), 0, 0)
        }

        init {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            val horizontalPadding = if (compact) 5 else 10
            val verticalPadding = if (compact) 5 else 12
            val iconSize = if (compact) 34 else 58
            setPadding(
                dp(horizontalPadding),
                dp(verticalPadding),
                dp(horizontalPadding),
                dp(if (compact) 4 else 10)
            )
            addView(iconView, linearParams(dp(iconSize), dp(iconSize)))
            addView(labelView, linearParams(MATCH_PARENT, WRAP_CONTENT))
        }

        fun bind(app: LaunchableApp, selectionState: Boolean? = null) {
            bindAppIcon(iconView, app)
            labelView.text = when (selectionState) {
                true -> "✓ ${app.label}"
                false -> "○ ${app.label}"
                null -> app.label
            }
            labelView.setTextColor(if (selectionState == true) COLOR_ACCENT else Color.WHITE)
        }
    }

    private data class MediaPanelViews(
        val title: TextView,
        val artist: TextView,
        val lyrics: TextView,
        val previous: ImageButton,
        val play: ImageButton,
        val next: ImageButton,
        val playIconColor: Int,
        val artwork: ImageView? = null,
        val contentSwitcher: View? = null,
        val progress: ProgressBar? = null,
        val currentTime: TextView? = null,
        val duration: TextView? = null,
        val musicAppIcon: ImageView? = null,
        val authorizationLabel: TextView? = null,
        val audioPulse: AudioPulseView? = null,
        val audioTrack: RealAudioTrackView? = null,
        val lyricsContainer: View? = null,
        val lyricsScroller: ScrollView? = null,
        val playIconSizeDp: Int = 24,
        var showingLyrics: Boolean = false,
        var timedLyrics: List<TimedLyricLine> = emptyList(),
        var currentTimedLyricIndex: Int = -1
    )

    private companion object {
        const val ENABLE_MUSIC = true
        const val VEHICLE_PHOTO = 1111
        const val MUSIC_PHOTO = 1110
        const val EXPORT_DIAGNOSTICS = 1103
        const val EXPORT_CONFIG = 1101
        const val IMPORT_CONFIG = 1102
        const val WALLPAPER_REQUEST_CODE = 1001
        const val AUDIO_TRACK_PERMISSION_REQUEST_CODE = 1002
        const val FAVORITES_LIMIT = 6
        const val FAVORITES_COLUMNS = 3
        const val FAVORITES_ROWS = 2
        const val APP_DRAWER_COLUMNS = 6
        const val MUSIC_SELECTOR_COLUMNS = 4
        const val MILLIS_PER_MINUTE = 60_000L
        const val MEDIA_PROGRESS_MAX = 1_000
        const val MEDIA_PROGRESS_RESYNC_INTERVAL_MS = 10_000L
        const val DISABLED_CONTROL_ALPHA = 0.35f
        const val ENABLED_NOTIFICATION_LISTENERS_SETTING = "enabled_notification_listeners"
        const val MATCH_PARENT = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP_CONTENT = ViewGroup.LayoutParams.WRAP_CONTENT

        val COLOR_ACCENT = Color.rgb(99, 199, 245)
        val COLOR_ACCENT_PRESSED = Color.rgb(73, 171, 218)
        val COLOR_ACCENT_DARK = Color.rgb(24, 132, 168)
        val COLOR_ACCENT_DARK_TRANSLUCENT = Color.argb(210, 24, 132, 168)
        val COLOR_BUTTON_TEXT = Color.rgb(5, 22, 34)
        val COLOR_PANEL = Color.rgb(17, 27, 38)
        val COLOR_PANEL_TRANSLUCENT = Color.argb(210, 17, 27, 38)
        val COLOR_CARD = Color.rgb(31, 45, 59)
        val COLOR_CARD_PRESSED = Color.rgb(42, 61, 78)
        val COLOR_CARD_STROKE = Color.rgb(48, 67, 84)
        val COLOR_GLASS_PANEL = Color.rgb(13, 23, 34)
        val COLOR_GLASS_PANEL_TRANSLUCENT = Color.argb(195, 13, 23, 34)
        val COLOR_TEXT_SECONDARY = Color.rgb(184, 197, 210)
        val COLOR_TEXT_MUTED = Color.rgb(135, 151, 166)
        val COLOR_NAVIGATION_STROKE = Color.rgb(37, 103, 124)

        val MUSIC_APP_KEYWORDS = listOf(
            "音乐",
            "music",
            "audio",
            "player",
            "网易云",
            "qq音乐",
            "酷狗",
            "酷我"
        )
    }
}
