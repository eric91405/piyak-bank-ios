package com.minseo.piyakbank.scene

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.Color
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import com.minseo.piyakbank.core.Crop
import com.minseo.piyakbank.core.Places
import com.minseo.piyakbank.core.RoomActivity
import com.minseo.piyakbank.core.Rooms
import com.minseo.piyakbank.core.Snack
import com.minseo.piyakbank.core.Spot
import java.util.concurrent.Executors
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import java.util.concurrent.atomic.AtomicInteger

/**
 * Native offline 3D room and outdoor places. Host must forward ON_RESUME/ON_PAUSE and set
 * animated false for reduced motion, power saving, thermal pressure and item previews.
 * All public methods are main-thread APIs; assets are decoded on one shared worker.
 */
class PiyakRoomView(context: Context) : FrameLayout(context) {
    /** What grows in the farm's plot: the crop, its name and its stage (0 seed … 3 ready). */
    data class Garden(val crop: String, val name: String, val stage: Int)
    /**
     * Where the chick is: a room (`room`, `bedroom`, `attic`) with its chosen layouts, or an
     * outdoor place. `onBreak` is a paused shift; `wide` the taller view from further back.
     */
    data class Stage(val place: String = Places.DEFAULT, val layouts: String = "", val onBreak: Boolean = false,
                     val garden: Garden? = null, val wide: Boolean = false, val home: Boolean = false)

    var onInteraction: (() -> Unit)? = null
    var onActivityChanged: ((String) -> Unit)? = null
    /** What shows around a room. Cream unless the screen it is on has its own paper, as the phone's room panel does. */
    var backdrop: Int = Color.rgb(246, 241, 232)
        set(value) {
            field = value
            renderer.backdrop = floatArrayOf(Color.red(value) / 255f, Color.green(value) / 255f, Color.blue(value) / 255f)
            fallback.setBackgroundColor(value)
            requestFrame()
        }
    /** The paper's dots under a room (see RoomRenderer.dots), or null. */
    var dots: FloatArray? = null
        set(value) {
            field = value
            renderer.dots = value
            requestFrame()
        }
    var onRenderError: ((String) -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())
    private val generation = AtomicInteger()
    private val fallback = TextView(context).apply {
        text = "삐약이의 방을 준비하고 있어요"
        setTextColor(Color.rgb(87, 73, 63)); textSize = 16f
        gravity = android.view.Gravity.CENTER
        setPadding(32, 24, 32, 24)
        setBackgroundColor(Color.rgb(246, 241, 232))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private var gl: GLSurfaceView? = null
    private val renderer = RoomRenderer(
        onReady = { main.post { if (!renderFailed) fallback.visibility = GONE } },
        onFailure = { message -> main.post { showFailure(message) } },
        onActivity = { title -> main.post { if (isAttachedToWindow) onActivityChanged?.invoke(title) } }
    )
    private var resumed = false
    private var surfaceResumed = false
    private var renderFailed = false
    private var animated = false
    private var requestedAnimation = false
    private var working = false
    private var registered = false
    private val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { updateMotionPreference() }
    }
    private val animatorObserver = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) { updateMotionPreference() }
    }
    private val thermalListener = if (Build.VERSION.SDK_INT >= 29) PowerManager.OnThermalStatusChangedListener { main.post { updateMotionPreference() } } else null
    private var equipment: Map<String, String>? = null
    private var preview: String? = null
    private var stage = Stage()
    private var shown: Pair<String, String>? = null
    private var planted: Garden? = null
    private val outdoors get() = preview == null && Places.find(stage.place)?.isOutdoor == true
    private var frameQueued = false
    /**
     * Turning and zooming by touch, as SceneKit's camera control allows only on an item's close-up.
     * The home and shop rooms take taps alone, as on iOS: a drag over them scrolls the page instead.
     */
    var inspectable = false
        set(value) {
            if (field == value) return
            field = value
            renderer.free = value
            if (!value) { inspected = null; resetCamera() }
        }
    /** The last turn, zoom and reset count asked for by [inspect], and the move under way to them. */
    private var inspected: Triple<Float, Float, Int>? = null
    private var inspection: ValueAnimator? = null
    private var tapRecognized = false
    private var multiTouchGesture = false
    private val frame = object : Runnable {
        override fun run() {
            frameQueued = false
            if (canRender() && animated) {
                gl?.requestRender()
                frameQueued = true; main.postDelayed(this, FRAME_DELAY_MS)
            }
        }
    }
    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(event: MotionEvent) = true
        override fun onSingleTapUp(event: MotionEvent): Boolean { tapRecognized = true; return true }
        override fun onScroll(first: MotionEvent?, second: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (inspectable && !scale.isInProgress) rotateBy(-distanceX * .18f)
            return inspectable
        }
        override fun onDoubleTap(event: MotionEvent): Boolean { if (inspectable) resetCamera(); return inspectable }
    })
    private val scale = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean { zoomBy(detector.scaleFactor); return true }
    })

    init {
        clipChildren = true
        isClickable = true; isFocusable = true
        contentDescription = "삐약이의 3D 방. 두 번 눌러 함께 놀 수 있어요"
        val version = (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.deviceConfigurationInfo?.reqGlEsVersion ?: 0
        if (version >= 0x20000) {
            try {
                gl = GLSurfaceView(context).also { surface ->
                    surface.setEGLContextClientVersion(2)
                    // No MSAA requirement: devices without a multisampled EGL
                    // configuration still render the full original geometry.
                    surface.setEGLConfigChooser(DepthChooser())
                    surface.preserveEGLContextOnPause = true
                    surface.setRenderer(renderer)
                    surface.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                    surface.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    addView(surface, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                    // GLSurfaceView starts active; immediately park until host resumes.
                    surface.onPause()
                }
            } catch (_: RuntimeException) { renderFailed = true }
        } else renderFailed = true
        addView(fallback, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        if (renderFailed) fallback.text = "이 기기는 3D 방을 지원하지 않아요. 근무 기록과 꾸미기는 계속 사용할 수 있어요."
    }

    fun configure(equipped: Map<String, String>, animated: Boolean, working: Boolean, previewItemId: String? = null, stage: Stage = Stage()) {
        requestedAnimation = animated && previewItemId == null
        this.working = working
        val place = Places.find(stage.place)?.id ?: Places.DEFAULT
        val layout = Rooms.layout(place, stage.layouts)
        val scene = place to layout.id
        if (equipment != equipped || preview != previewItemId || shown != scene) {
            equipment = equipped.toMap(); preview = previewItemId; shown = scene
            val token = generation.incrementAndGet()
            val selected = equipped.toMap()
            val outside = previewItemId == null && Places.find(place)?.isOutdoor == true
            if (!renderFailed) loader.execute {
                try {
                    if (token != generation.get()) return@execute
                    val assets = context.applicationContext.assets
                    val rooms = SceneAssets.load(assets)
                    if (token != generation.get()) return@execute
                    val composition = if (outside) {
                        val places = PlaceAssets.load(assets)
                        SceneAssets.Composition(places.world(place, selected["${place}Prop"], assets) + rooms.character(selected), rooms.rigs, null, places.scenery(place, assets))
                    } else if (previewItemId == SceneAssets.CLOSE_UP) rooms.closeUp(selected)
                    else rooms.compose(selected, previewItemId, place, layout)
                    main.post {
                        if (token == generation.get() && !renderFailed) {
                            renderer.pending.set(composition)
                            renderer.resetClock = true
                            requestFrame()
                        }
                    }
                } catch (_: Exception) { main.post { if (token == generation.get()) showFailure("방의 모델을 불러오지 못했어요. 근무 기록과 꾸미기는 계속 사용할 수 있어요.") } }
            }
        }
        this.stage = stage.copy(place = place)
        // The plot's crop comes and goes on its own; the farm itself is not loaded again for it.
        val garden = stage.garden?.takeIf { place == "farm" && previewItemId == null }
        if (garden != planted) {
            planted = garden
            if (garden == null) renderer.groups += Triple("garden", "", emptyList())
            else if (!renderFailed) loader.execute {
                try {
                    val batches = PlaceAssets.load(context.applicationContext.assets).garden(garden.crop, garden.stage, context.applicationContext.assets)
                    main.post { if (planted == garden) { renderer.groups += Triple("garden", garden.crop, batches); requestFrame() } }
                } catch (_: Exception) { /* The plot stays as it was; the garden's own sheet still shows the crop. */ }
            }
        }
        contentDescription = if (outdoors) "삐약이가 있는 ${Places.find(place)?.title}. 두 번 눌러 함께 놀 수 있어요" else "삐약이의 3D 방. 두 번 눌러 함께 놀 수 있어요"
        updateMotionPreference()
        refreshRendering(); requestFrame()
    }

    /**
     * 갈 곳: the chick walks to the spot and `onArrived` runs once it is there (at once when
     * nothing can move). With `admire` it cheers at what was just put there instead.
     */
    fun go(spot: Spot, admire: Boolean = false, onArrived: () -> Unit = {}) {
        if (!canRender() || !animated || preview != null) { if (!admire) onArrived(); return }
        renderer.go(spot, admire, arrived = { main.post(onArrived) }, refused = { if (!admire) main.post(onArrived) })
        requestFrame()
    }

    /** The spot the chick was sent to is closed again: it goes back to its walk. */
    fun resumeWalk() { renderer.release(); requestFrame() }

    fun eat(snack: Snack) = act(PlaceChoreography.Action.Eat(snack), "snack:${snack.id}")
    fun plant(crop: Crop) = act(PlaceChoreography.Action.Plant(crop))
    fun harvest(crop: Crop) = act(PlaceChoreography.Action.Harvest(crop), "crop:${crop.id}")
    fun roast() = act(PlaceChoreography.Action.Roast)
    fun sniff() = act(PlaceChoreography.Action.Sniff)
    fun blowBubbles() = act(PlaceChoreography.Action.Bubbles)
    fun napInHammock() = act(PlaceChoreography.Action.Hammock)
    /** The bedroom's nap or the attic's stargazing, for a while, as on a break. */
    fun spend(activity: RoomActivity, seconds: Float) { if (canRender() && animated && !outdoors) { renderer.spend(activity, seconds); requestFrame() } }

    /** The chick poses for the camera; `onPicture` gets what the place looked like then, or null. */
    fun takePhoto(style: Int, onPicture: (Bitmap?) -> Unit) {
        if (!canRender() || !outdoors) { onPicture(null); return }
        var answered = false
        fun answer(picture: Bitmap?) { if (!answered) { answered = true; onPicture(picture) } }
        renderer.photo(style) { renderer.capture = { picture -> main.post { answer(picture) } } }
        requestFrame()
        // A frame may never come (the panel scrolled away): the caller is answered all the same.
        main.postDelayed({ if (!answered) { renderer.capture = null; answer(null) } }, 5_000)
    }

    private fun act(action: PlaceChoreography.Action, held: String? = null) {
        if (!canRender() || !animated || !outdoors) return
        if (held != null) loader.execute {
            try {
                val assets = context.applicationContext.assets
                renderer.groups += Triple("held", held, PlaceAssets.load(assets).held(held, assets))
            } catch (_: Exception) { /* The chick eats all the same, with empty wings. */ }
        }
        renderer.perform(action); requestFrame()
    }

    fun playInteraction() {
        if (!canRender() || preview != null) return
        if (animated) { renderer.interactionRequested = true; requestFrame() }
        onInteraction?.invoke()
    }

    /** A drag turns the close-up with no limit, as SceneKit's camera control does. */
    fun rotateBy(degrees: Float) {
        if (!inspectable || !degrees.isFinite()) return
        inspection?.cancel()
        renderer.heading += degrees; requestFrame()
    }

    fun zoomBy(factor: Float) {
        if (!inspectable || !factor.isFinite() || factor <= 0) return
        inspection?.cancel()
        renderer.zoom = (renderer.zoom * factor).coerceIn(.7f, 1.6f); requestFrame()
    }

    /**
     * The item sheet's turn (degrees, any amount) and zoom (0.7 to 1.6), as on iOS: from the pose
     * in view, eased in and out over 0.24 s; at once the first time and when animations are off.
     * A new `reset` count moves back even when the asked values are the same as before.
     */
    fun inspect(yaw: Float, zoom: Float, reset: Int) {
        if (!inspectable || !yaw.isFinite() || !zoom.isFinite()) return
        val target = Triple(yaw, zoom.coerceIn(.7f, 1.6f), reset)
        if (target == inspected) return
        val first = inspected == null
        inspected = target
        inspection?.cancel(); inspection = null
        val fromYaw = renderer.heading
        val fromZoom = renderer.zoom
        if (first || !canRender()) { renderer.heading = target.first; renderer.zoom = target.second; requestFrame(); return }
        // ValueAnimator follows the system animator scale: with animations removed it ends at once.
        inspection = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = INSPECTION_MS
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { animator ->
                val t = animator.animatedValue as Float
                renderer.heading = fromYaw + (target.first - fromYaw) * t
                renderer.zoom = fromZoom + (target.second - fromZoom) * t
                requestFrame()
            }
            start()
        }
    }

    fun resetCamera() { inspection?.cancel(); inspection = null; renderer.heading = 0f; renderer.zoom = 1f; requestFrame() }
    fun onHostResume() { resumed = true; refreshRendering() }
    fun onHostPause() { resumed = false; refreshRendering() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!registered) {
            if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(powerReceiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), Context.RECEIVER_NOT_EXPORTED)
            else context.registerReceiver(powerReceiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
            context.contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, animatorObserver)
            if (Build.VERSION.SDK_INT >= 29 && thermalListener != null) power.addThermalStatusListener(context.mainExecutor, thermalListener)
            registered = true
        }
        updateMotionPreference(); refreshRendering()
    }
    override fun onDetachedFromWindow() {
        removeFrames()
        // A move under way lands where it was going.
        inspection?.end(); inspection = null
        if (surfaceResumed) { gl?.onPause(); surfaceResumed = false }
        if (registered) {
            context.unregisterReceiver(powerReceiver)
            context.contentResolver.unregisterContentObserver(animatorObserver)
            if (Build.VERSION.SDK_INT >= 29 && thermalListener != null) power.removeThermalStatusListener(thermalListener)
            registered = false
        }
        renderer.resetClock = true
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        // View's superclass may invoke this before field initialization.
        if (gl != null) refreshRendering()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); if (gl != null) refreshRendering() }
    override fun performClick(): Boolean { super.performClick(); playInteraction(); return true }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) multiTouchGesture = false
        if (event.pointerCount > 1) multiTouchGesture = true
        tapRecognized = false
        if (inspectable) scale.onTouchEvent(event)
        // Both detectors need the complete pointer stream: skipping events
        // during a pinch can make the final UP look like a one-finger tap.
        gestures.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP && tapRecognized && !multiTouchGesture) {
            // Touch, TalkBack ACTION_CLICK and keyboard activation all use the
            // same callback and accessibility event supplied by performClick.
            performClick()
        }
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) multiTouchGesture = false
        return true
    }

    private fun canRender() = !renderFailed && resumed && isAttachedToWindow && isShown && windowVisibility == VISIBLE
    private fun updateMotionPreference() {
        val animatorEnabled = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        val warm = Build.VERSION.SDK_INT >= 29 && power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
        animated = requestedAnimation && animatorEnabled && !power.isPowerSaveMode && !warm
        renderer.configuration = RoomRenderer.Configuration(equipment.orEmpty(), animated, working, stage.onBreak,
            Rooms.layout(stage.place, stage.layouts), planted?.let { PlaceChoreography.Growing(it.crop, it.name, it.stage) }, stage.wide, stage.home)
        renderer.resetClock = true
        refreshRendering()
    }
    private fun refreshRendering() {
        val active = canRender()
        if (active != surfaceResumed) {
            if (active) gl?.onResume() else gl?.onPause()
            surfaceResumed = active; renderer.resetClock = true
        }
        if (!active || !animated) removeFrames()
        else if (!frameQueued) { frameQueued = true; main.post(frame) }
        if (active) requestFrame()
    }
    private fun removeFrames() { main.removeCallbacks(frame); frameQueued = false }
    private fun requestFrame() { if (canRender()) gl?.requestRender() }
    private fun showFailure(message: String) {
        renderFailed = true; fallback.text = message; fallback.visibility = VISIBLE
        refreshRendering(); onRenderError?.invoke(message)
    }

    companion object {
        // 42 ms = at most 23.81 requested frames/s. Dirty-mode never renders a
        // hidden continuous loop. This worker performs no Android/GPU rendering.
        private const val FRAME_DELAY_MS = 42L
        /** iOS ItemDetailSheet: SCNTransaction of 0.24 s, ease in and out. */
        private const val INSPECTION_MS = 240L
        private val loader = Executors.newSingleThreadExecutor { task -> Thread(task, "Piyak-scene-assets").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    }
}

/**
 * Opaque 8-bit colour, as before. A place reaches 260 m back, so a 24-bit depth buffer is
 * asked for first; a device without one gets the 16 bits the rooms always had.
 */
private class DepthChooser : GLSurfaceView.EGLConfigChooser {
    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        for (depth in intArrayOf(24, 16)) {
            val wanted = intArrayOf(EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, depth, EGL10.EGL_RENDERABLE_TYPE, 4 /* EGL_OPENGL_ES2_BIT */, EGL10.EGL_NONE)
            val count = IntArray(1)
            if (!egl.eglChooseConfig(display, wanted, null, 0, count) || count[0] <= 0) continue
            val configs = arrayOfNulls<EGLConfig>(count[0])
            if (!egl.eglChooseConfig(display, wanted, configs, configs.size, count)) continue
            val value = IntArray(1)
            fun size(config: EGLConfig, attribute: Int) = if (egl.eglGetConfigAttrib(display, config, attribute, value)) value[0] else 0
            val found = configs.take(count[0]).filterNotNull()
            // An opaque one if the device has it; otherwise the first of the right sizes.
            (found.firstOrNull { config ->
                size(config, EGL10.EGL_RED_SIZE) == 8 && size(config, EGL10.EGL_GREEN_SIZE) == 8 &&
                    size(config, EGL10.EGL_BLUE_SIZE) == 8 && size(config, EGL10.EGL_ALPHA_SIZE) == 0
            } ?: found.firstOrNull())?.let { return it }
        }
        throw IllegalArgumentException("No 8-bit EGL configuration")
    }
}
