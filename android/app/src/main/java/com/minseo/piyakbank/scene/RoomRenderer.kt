package com.minseo.piyakbank.scene

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.SystemClock
import com.minseo.piyakbank.core.RoomActivity
import com.minseo.piyakbank.core.RoomLayout
import com.minseo.piyakbank.core.Spot
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

/**
 * Draws the rooms (an orthographic doll's house, as before) and the outdoor places (a
 * perspective camera that follows the chick, lit as SceneKit lit them, under a sky, in fog).
 * Outdoor shadows are only the round one under the chick: SceneKit's cast shadows are not rebuilt.
 */
internal class RoomRenderer(
    private val onReady: () -> Unit,
    private val onFailure: (String) -> Unit,
    private val onActivity: (String) -> Unit
) : GLSurfaceView.Renderer {
    data class Configuration(
        val equipped: Map<String, String>, val animated: Boolean, val working: Boolean, val onBreak: Boolean = false,
        val layout: RoomLayout = RoomLayout.standard, val growing: PlaceChoreography.Growing? = null, val wide: Boolean = false,
        /** Home's room: framed by width as on iPhone (3.75, or 3.2 when the panel is tall) rather than the square fit. */
        val home: Boolean = false,
    )
    /** The colour around a room where nothing is drawn (red, green, blue). Outdoors the sky covers it. */
    @Volatile var backdrop = floatArrayOf(.965f, .945f, .91f)
    /**
     * iOS DotPaper behind a room, which shows through SceneKit's clear background: the first dot's
     * centre on this surface (x, y from the top), the step and the dot's radius, in pixels. Null for none.
     */
    @Volatile var dots: FloatArray? = null
    private class GPU(val batch: SceneAssets.Batch, val vertex: Int, val index: Int)
    private class Program(val id: Int) {
        val position = GLES20.glGetAttribLocation(id, "aPosition")
        val normal = GLES20.glGetAttribLocation(id, "aNormal")
        val color = GLES20.glGetAttribLocation(id, "aColor")
        val coordinate = GLES20.glGetAttribLocation(id, "aCoordinate")
        private val uniforms = HashMap<String, Int>()
        fun uniform(name: String) = uniforms.getOrPut(name) { GLES20.glGetUniformLocation(id, name) }
        val model = uniform("uModel"); val normalMatrix = uniform("uNormal"); val viewProjection = uniform("uViewProjection"); val alpha = uniform("uAlpha")
    }
    val pending = AtomicReference<SceneAssets.Composition?>(null)
    /** Models that come and go without the place: `garden` (the plot's crop) and `held` (a snack, a crop). */
    val groups = ConcurrentLinkedQueue<Triple<String, String, List<SceneAssets.Batch>>>()
    /** What was asked on the main thread, run on this one before the next frame. */
    private val requests = ConcurrentLinkedQueue<() -> Unit>()
    @Volatile var configuration = Configuration(emptyMap(), false, false)
    @Volatile var heading = 0f
    @Volatile var zoom = 1f
    /** An item's close-up turns all the way round and zooms from 0.7, as SceneKit's camera control does there. */
    @Volatile var free = false
    private val zoomed get() = if (free) zoom.coerceIn(.7f, 1.6f) else zoom.coerceIn(.72f, 1.6f)
    @Volatile var interactionRequested = false
    @Volatile var resetClock = true
    @Volatile var capture: ((Bitmap) -> Unit)? = null
    private var scene: SceneAssets.Composition? = null
    private var gpu = emptyList<GPU>()
    private val extras = linkedMapOf<String, Triple<String, List<SceneAssets.Batch>, List<GPU>>>()
    private var textures = emptyMap<String, Int>()
    private var room: Program? = null
    private var outdoors: Program? = null
    private var skyProgram = 0
    private var dotProgram = 0
    /** A strip over the whole surface, for the dots. */
    private var screen = 0
    /** The sky's strip, in a buffer of its own: 0 until a place is shown. */
    private var sky = 0
    private var width = 1
    private var height = 1
    private var clock = 0L
    private var failed = false
    private var ready = false
    private var activity = ""
    private val choreography = RoomChoreography()
    private var walk: PlaceChoreography? = null
    private val eye = FloatArray(3)
    private val camera = FloatArray(3)
    private val look = FloatArray(3)
    private var cameraSet = false
    private var seconds = 0f
    private val view = FloatArray(16)
    private val projection = FloatArray(16)
    private val viewProjection = FloatArray(16)
    private val model = FloatArray(16)
    private val inverse = FloatArray(16)
    private val normalMatrix = FloatArray(9)
    private val rigMatrices = linkedMapOf<String, FloatArray>()

    // MARK: - Asked from the main thread

    /** 갈 곳. `refused` when the place has no such spot or nothing moves (the caller opens it at once). */
    fun go(spot: Spot, admire: Boolean, arrived: () -> Unit, refused: () -> Unit) = ask {
        val went = configuration.animated && (walk?.go(spot, admire, arrived) ?: choreography.go(spot, admire, arrived))
        if (!went) refused()
    }
    /** The spot's sheet closed with nothing to do. */
    fun release() = ask { val stroll = walk; if (stroll != null) stroll.release() else choreography.release() }
    fun perform(action: PlaceChoreography.Action) = ask { if (configuration.animated) walk?.perform(action) }
    fun photo(style: Int, moment: () -> Unit) = ask { if (!configuration.animated || walk?.photo(style, moment) != true) moment() }
    fun spend(activity: RoomActivity, seconds: Float) = ask { if (configuration.animated && walk == null) choreography.spend(activity, seconds) }
    private fun ask(request: () -> Unit) { requests += request }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        try {
            failed = false; ready = false; resetClock = true
            // The EGL context may have been evicted in the background. Old VBO
            // names are invalid; re-upload the retained composition exactly once.
            gpu = emptyList(); textures = emptyMap(); sky = 0
            extras.keys.toList().forEach { name -> extras[name] = extras.getValue(name).let { Triple(it.first, it.second, emptyList()) } }
            room = Program(link(ROOM_VERTEX, ROOM_FRAGMENT))
            outdoors = Program(link(PLACE_VERTEX, PLACE_FRAGMENT))
            skyProgram = link(SKY_VERTEX, SKY_FRAGMENT)
            dotProgram = link(DOT_VERTEX, DOT_FRAGMENT)
            screen = IntArray(1).also { GLES20.glGenBuffers(1, it, 0) }[0].also { id ->
                val strip = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
                    .put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)).also { it.position(0) }
                GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, id)
                GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, 8 * 4, strip, GLES20.GL_STATIC_DRAW)
                GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
            }
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
            GLES20.glDepthFunc(GLES20.GL_LEQUAL)
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glDisable(GLES20.GL_CULL_FACE)
            GLES20.glClearColor(.965f, .945f, .91f, 1f)
            scene?.let(::upload)
            extras.keys.toList().forEach { name -> extras[name] = extras.getValue(name).let { Triple(it.first, it.second, it.second.map(::buffer)) } }
        } catch (error: Exception) { fail(error) }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        this.width = width.coerceAtLeast(1); this.height = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, this.width, this.height)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (failed) return
        try {
            pending.getAndSet(null)?.let { composition ->
                // Another place starts its own walk; the same place keeps where the chick was.
                if (composition.place?.place?.id != walk?.place?.id) { walk = composition.place?.let { PlaceChoreography(it.map, it.place) }; cameraSet = false }
                scene = composition; upload(composition)
            }
            while (true) {
                val (name, tag, batches) = groups.poll() ?: break
                extras.remove(name)?.third?.forEach { GLES20.glDeleteBuffers(2, intArrayOf(it.vertex, it.index), 0) }
                if (batches.isNotEmpty()) extras[name] = Triple(tag, batches, batches.map(::buffer))
            }
            backdrop.let { GLES20.glClearColor(it[0], it[1], it[2], 1f) }
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
            val current = scene ?: return
            val settings = configuration
            val outside = current.place
            val stroll = walk.takeIf { outside != null }
            if (stroll != null && outside != null) stroll.configure(settings.working, settings.onBreak, settings.equipped["${outside.place.id}Prop"], settings.growing)
            else choreography.configure(settings.equipped, settings.working, settings.layout, settings.onBreak)
            val now = SystemClock.uptimeMillis()
            val elapsed = if (resetClock || clock == 0L || !settings.animated) 0f else ((now - clock) / 1000f).coerceAtMost(.1f)
            clock = now; resetClock = false; seconds += elapsed
            while (true) (requests.poll() ?: break).invoke()
            if (interactionRequested) { interactionRequested = false; if (settings.animated) { if (stroll != null) stroll.react() else choreography.react() } }
            val pose = stroll?.sample(elapsed) ?: choreography.sample(elapsed)
            val label = if (settings.animated) pose.label else "삐약이가 잠시 쉬고 있어요"
            if (current.preview == null && label != activity) { activity = label; onActivity(label) }
            val program: Program
            if (outside != null) {
                frame(outside, pose, stroll?.napping == true, settings.wide, elapsed)
                drawSky()
                program = checkNotNull(outdoors)
                GLES20.glUseProgram(program.id)
                light(program, outside)
            } else {
                drawDots()
                buildCamera(current.preview, settings, elapsed)
                program = checkNotNull(room)
                GLES20.glUseProgram(program.id)
            }
            buildRigMatrices(current.rigs, pose, outside != null)
            GLES20.glUniformMatrix4fv(program.viewProjection, 1, false, viewProjection, 0)
            GLES20.glEnableVertexAttribArray(program.position)
            GLES20.glEnableVertexAttribArray(program.normal)
            GLES20.glEnableVertexAttribArray(program.color)
            gpu.forEach { if (!it.batch.rig.startsWith(SOAP)) draw(program, it, pose, outside, settings) }
            extras.forEach { (name, group) -> if (name != "held" || group.first == pose.item) group.third.forEach { draw(program, it, pose, outside, settings) } }
            if (outside != null && pose.activity == "bubbles") {
                // Soap is see-through: over everything else, and never hiding what is behind it.
                GLES20.glDepthMask(false)
                gpu.forEach { if (it.batch.rig.startsWith(SOAP)) draw(program, it, pose, outside, settings) }
                GLES20.glDepthMask(true)
            }
            // Nothing stays pointed at a buffer the next composition may delete.
            GLES20.glDisableVertexAttribArray(program.position)
            GLES20.glDisableVertexAttribArray(program.normal)
            GLES20.glDisableVertexAttribArray(program.color)
            if (program.coordinate >= 0) GLES20.glDisableVertexAttribArray(program.coordinate)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
            if (!ready) { check(GLES20.glGetError() == GLES20.GL_NO_ERROR) { "GL initialization failed" }; ready = true; onReady() }
            capture?.let { taken -> capture = null; taken(picture()) }
        } catch (error: Exception) { fail(error) }
    }

    private fun draw(program: Program, item: GPU, pose: RoomChoreography.Pose, outside: PlaceAssets.Scenery?, settings: Configuration) {
        val batch = item.batch
        val opacity = modelFor(batch, pose, outside, settings)
        if (opacity <= 0f) return
        GLES20.glUniformMatrix4fv(program.model, 1, false, model, 0)
        Matrix.invertM(inverse, 0, model, 0)
        // inverse transpose, packed column-major for the normal transform
        for (column in 0..2) for (row in 0..2) normalMatrix[column * 3 + row] = inverse[row * 4 + column]
        GLES20.glUniformMatrix3fv(program.normalMatrix, 1, false, normalMatrix, 0)
        GLES20.glUniform1f(program.alpha, opacity)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, item.vertex)
        val stride = batch.stride * 4
        GLES20.glVertexAttribPointer(program.position, 3, GLES20.GL_FLOAT, false, stride, 0)
        GLES20.glVertexAttribPointer(program.normal, 3, GLES20.GL_FLOAT, false, stride, 12)
        GLES20.glVertexAttribPointer(program.color, 4, GLES20.GL_FLOAT, false, stride, 24)
        if (outside != null) {
            val picture = batch.texture?.let(textures::get)
            if (picture != null && program.coordinate >= 0) {
                GLES20.glEnableVertexAttribArray(program.coordinate)
                GLES20.glVertexAttribPointer(program.coordinate, 2, GLES20.GL_FLOAT, false, stride, 40)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, picture)
            } else if (program.coordinate >= 0) GLES20.glDisableVertexAttribArray(program.coordinate)
            GLES20.glUniform1f(program.uniform("uPictured"), if (picture != null) 1f else 0f)
            GLES20.glUniform1f(program.uniform("uFlat"), if (batch.flat || batch.rig == "shadow") 1f else 0f)
            GLES20.glUniform1f(program.uniform("uRim"), if (batch.rig.startsWith(SOAP)) 1f else 0f)
            val glow = batch.emission
            GLES20.glUniform3f(program.uniform("uEmission"), glow?.get(0) ?: 0f, glow?.get(1) ?: 0f, glow?.get(2) ?: 0f)
        }
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, item.index)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, batch.count, GLES20.GL_UNSIGNED_SHORT, 0)
    }

    private fun buffer(batch: SceneAssets.Batch): GPU {
        val ids = IntArray(2); GLES20.glGenBuffers(2, ids, 0)
        batch.vertices.position(0); batch.indices.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, ids[0])
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, batch.vertices.capacity() * 4, batch.vertices, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, ids[1])
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, batch.indices.capacity() * 2, batch.indices, GLES20.GL_STATIC_DRAW)
        return GPU(batch, ids[0], ids[1])
    }

    private fun upload(composition: SceneAssets.Composition) {
        gpu.forEach { GLES20.glDeleteBuffers(2, intArrayOf(it.vertex, it.index), 0) }
        gpu = composition.batches.map(::buffer)
        if (textures.isNotEmpty()) GLES20.glDeleteTextures(textures.size, textures.values.toIntArray(), 0)
        textures = composition.place?.pictures.orEmpty().mapValues { (_, bitmap) ->
            val id = IntArray(1); GLES20.glGenTextures(1, id, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id[0])
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
            // OpenGL ES 2 repeats and mip-maps only pictures whose sides are powers of two.
            val even = bitmap.width.countOneBits() == 1 && bitmap.height.countOneBits() == 1
            val wrap = if (even) GLES20.GL_REPEAT else GLES20.GL_CLAMP_TO_EDGE
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, wrap)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, wrap)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, if (even) GLES20.GL_LINEAR_MIPMAP_LINEAR else GLES20.GL_LINEAR)
            if (even) GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
            id[0]
        }
        if (sky != 0) { GLES20.glDeleteBuffers(1, intArrayOf(sky), 0); sky = 0 }
        composition.place?.let { outside ->
            // A strip of sixteen bands across the whole view, bottom to top.
            val strip = ByteBuffer.allocateDirect(PlaceAssets.SKY * 2 * 5 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            for (row in 0 until PlaceAssets.SKY) for (side in 0..1) {
                strip.put(if (side == 0) -1f else 1f).put(-1f + 2f * row / (PlaceAssets.SKY - 1))
                strip.put(outside.sky, row * 3, 3)
            }
            strip.position(0)
            val id = IntArray(1); GLES20.glGenBuffers(1, id, 0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, id[0])
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, strip.capacity() * 4, strip, GLES20.GL_STATIC_DRAW)
            sky = id[0]
        }
        rigMatrices.clear(); composition.rigs.forEach { rigMatrices[it.name] = FloatArray(16) }
        ready = false
    }

    private fun drawSky() {
        if (sky == 0) return
        GLES20.glUseProgram(skyProgram)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST); GLES20.glDepthMask(false)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, sky)
        val position = GLES20.glGetAttribLocation(skyProgram, "aPosition")
        val color = GLES20.glGetAttribLocation(skyProgram, "aColor")
        GLES20.glEnableVertexAttribArray(position); GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 20, 0)
        GLES20.glEnableVertexAttribArray(color); GLES20.glVertexAttribPointer(color, 3, GLES20.GL_FLOAT, false, 20, 8)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, PlaceAssets.SKY * 2)
        GLES20.glDisableVertexAttribArray(position); GLES20.glDisableVertexAttribArray(color)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST); GLES20.glDepthMask(true)
    }

    /** The mint paper's dots, under the room: WarmInk at 13 %, as Modifier.dotPaper and iOS DotPaper. */
    private fun drawDots() {
        val grid = dots ?: return
        if (screen == 0) return
        GLES20.glUseProgram(dotProgram)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST); GLES20.glDepthMask(false)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, screen)
        val position = GLES20.glGetAttribLocation(dotProgram, "aPosition")
        GLES20.glEnableVertexAttribArray(position); GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 8, 0)
        // gl_FragCoord counts from the bottom, at pixel centres.
        GLES20.glUniform4f(GLES20.glGetUniformLocation(dotProgram, "uGrid"), grid[0], height - grid[1], grid[2], grid[3])
        GLES20.glUniform4f(GLES20.glGetUniformLocation(dotProgram, "uInk"), 43 / 255f, 42 / 255f, 63 / 255f, .13f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(position)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST); GLES20.glDepthMask(true)
    }

    private fun light(program: Program, outside: PlaceAssets.Scenery) {
        GLES20.glUniform3fv(program.uniform("uAmbient"), 1, outside.ambient, 0)
        GLES20.glUniform3fv(program.uniform("uSun"), 1, outside.sun, 0)
        GLES20.glUniform3fv(program.uniform("uTowardSun"), 1, outside.towardSun, 0)
        GLES20.glUniform3fv(program.uniform("uFill"), 1, outside.fill, 0)
        GLES20.glUniform3fv(program.uniform("uTowardFill"), 1, outside.towardFill, 0)
        GLES20.glUniform3fv(program.uniform("uFog"), 1, outside.fog, 0)
        GLES20.glUniform3f(program.uniform("uFogRange"), outside.fogStart, outside.fogEnd, outside.fogExponent)
        GLES20.glUniform3fv(program.uniform("uEye"), 1, camera, 0)
        GLES20.glUniform1i(program.uniform("uPicture"), 0)
        GLES20.glUniform1f(program.uniform("uSwirl"), (seconds * 1.3f) % (2f * PI.toFloat()))
    }

    // Home eases between the two iPhone framings over 0.35 s, as SceneKit's transaction does.
    private var homeScale = 0f
    private var homeFrom = 0f
    private var homeTarget = 0f
    private var homeProgress = 1f

    private fun homeHalfWidth(wide: Boolean, animated: Boolean, elapsed: Float): Float {
        val target = if (wide) 3.2f else 3.75f
        if (homeScale == 0f || !animated) {
            homeScale = target; homeFrom = target; homeTarget = target; homeProgress = 1f
            return target
        }
        if (target != homeTarget) { homeFrom = homeScale; homeTarget = target; homeProgress = 0f }
        if (homeProgress < 1f) {
            homeProgress = (homeProgress + elapsed / .35f).coerceAtMost(1f)
            val eased = homeProgress * homeProgress * (3f - 2f * homeProgress)
            homeScale = homeFrom + (homeTarget - homeFrom) * eased
        }
        return homeScale
    }

    private fun buildCamera(preview: SceneAssets.Preview?, settings: Configuration, elapsed: Float) {
        val degrees = if (free) heading else heading.coerceIn(-65f, 65f)
        val radians = degrees * PI.toFloat() / 180f
        val target = preview?.target ?: floatArrayOf(0f, 1.05f, 0f)
        val camera = preview?.camera ?: floatArrayOf(4.4f, 4.1f, 7.5f)
        val dx = camera[0] - target[0]; val dz = camera[2] - target[2]
        val x = target[0] + dx * cos(radians) + dz * sin(radians)
        val z = target[2] - dx * sin(radians) + dz * cos(radians)
        Matrix.setLookAtM(view, 0, x, camera[1], z, target[0], target[1], target[2], 0f, 1f, 0f)
        val aspect = width.toFloat() / height
        val vertical = if (settings.home && preview == null) {
            // iOS sets the camera's projection direction to horizontal on Home, so the width stays put.
            homeHalfWidth(settings.wide, settings.animated, elapsed) / aspect / zoomed
        } else {
            val extent = (preview?.scale ?: 3.1f) / zoomed
            // Match SceneKit's square framing and fit the whole room on narrow panels.
            extent / min(1f, aspect)
        }
        Matrix.orthoM(projection, 0, -vertical * aspect, vertical * aspect, -vertical, vertical, .1f, 100f)
        Matrix.multiplyMM(viewProjection, 0, projection, 0, view, 0)
    }

    /** The outdoor camera stays ahead of the chick and follows three quarters of its way. */
    private fun frame(outside: PlaceAssets.Scenery, pose: RoomChoreography.Pose, napping: Boolean, wide: Boolean, elapsed: Float) {
        val place = outside.place
        val framing = if (wide) outside.map.wide else outside.map.close
        val x = place.home.x + (pose.point.x - place.home.x) * place.follow
        val z = place.home.z + (pose.point.z - place.home.z) * place.follow
        val wantedEye = if (napping) PlaceChoreography.HAMMOCK_EYE else floatArrayOf(x + framing.eye[0], framing.eye[1], z + framing.eye[2])
        val wantedLook = if (napping) PlaceChoreography.HAMMOCK_LOOK else floatArrayOf(x + framing.look[0], framing.look[1], z + framing.look[2])
        // 8% of the way each sixtieth of a second, whatever the frame rate.
        val ease = if (cameraSet) 1f - .92f.pow(elapsed * 60f) else 1f
        for (i in 0..2) { eye[i] += (wantedEye[i] - eye[i]) * ease; look[i] += (wantedLook[i] - look[i]) * ease }
        cameraSet = true
        val radians = (if (free) heading else heading.coerceIn(-35f, 35f)) * PI.toFloat() / 180f
        val dx = eye[0] - look[0]; val dz = eye[2] - look[2]
        // Where the eye really is, after the viewer's own turn about what it looks at.
        camera[0] = look[0] + dx * cos(radians) + dz * sin(radians); camera[1] = eye[1]; camera[2] = look[2] - dx * sin(radians) + dz * cos(radians)
        Matrix.setLookAtM(view, 0, camera[0], camera[1], camera[2], look[0], look[1], look[2], 0f, 1f, 0f)
        val aspect = width.toFloat() / height
        // The field of view is the frame's height; a panel taller than wide keeps the same width in view.
        var field = framing.fov / zoomed
        if (aspect < 1f) field = Math.toDegrees(2.0 * atan(tan(Math.toRadians(field / 2.0)) / aspect)).toFloat()
        Matrix.perspectiveM(projection, 0, field.coerceIn(10f, 110f), aspect, .5f, 260f)
        Matrix.multiplyMM(viewProjection, 0, projection, 0, view, 0)
    }

    private fun buildRigMatrices(rigs: List<SceneAssets.Rig>, pose: RoomChoreography.Pose, outside: Boolean) {
        val a = pose.activity
        val t = pose.progress; val e = pose.envelope; val gait = pose.gait
        fun smooth(value: Float) = RoomChoreography.smooth(value)
        // A bite: a quick nod down to the snack, then back up to chew.
        var nod = 0f
        if (a == "eat") PlaceChoreography.BITES.forEach { bite -> val d = t - bite; if (d > -.16f && d < .32f) nod = max(nod, if (d < 0) smooth((d + .16f) / .16f) else 1f - smooth(d / .32f)) }
        val holding = if (a == "eat") min(smooth(t / .4f), smooth((3.2f - t) / .4f)) else 0f
        // Afterwards: a happy wiggle with squinting eyes and flapping wings.
        val delight = if (a == "eat") min(smooth((t - 3.15f) / .3f), smooth((PlaceChoreography.EAT - t) / .4f)) else if (a == "drink") min(smooth((t - 4.1f) / .3f), smooth((PlaceChoreography.DRINK - t) / .4f)) else 0f
        var sip = 0f
        if (a == "drink") PlaceChoreography.SIPS.forEach { start -> val d = t - start; if (d > 0f && d < .75f) sip = max(sip, min(smooth(d / .2f), smooth((.75f - d) / .2f))) }
        val drinking = if (a == "drink") min(smooth(t / .4f), smooth((4.1f - t) / .4f)) else 0f
        val stars = if (a == "stargaze") max(0f, sin(t * .7f - 1.2f)) else 0f
        val roasting = if (a == "roast") pose.itemSize else 0f
        val held = if (a.startsWith("photo")) min(smooth(t / .35f), smooth((2.4f - t) / .4f)) else 0f
        val lift = if (a == "show") smooth(t / .6f) * smooth((PlaceChoreography.SHOW - t) / .4f) else 0f
        // The sniff: leaning in, the build-up with the head back, the sneeze, a shake of the head.
        val sneeze = if (a == "sniff") max(0f, 1f - abs(t - 2.9f) / .25f) else 0f
        val shake = if (a == "sniff" && t > 3.1f) sin((t - 3.1f) * 14f) * max(0f, 1f - (t - 3.1f) / 1.2f) else 0f
        // Bubbles: the wand up, two long breaths, the head following them off, and delight once it is down.
        val wand = if (a == "bubbles") wandUp(t) else 0f
        var blow = 0f
        if (a == "bubbles") BLOWS.forEach { (start, end) -> if (t > start && t < end) blow = sin(PI.toFloat() * (t - start) / (end - start)) }
        val watch = if (a == "bubbles" && t > 1.6f) max(0f, 1f - blow) * e else 0f
        val joy = if (a == "bubbles") smooth((t - 4f) / .4f) * e else 0f
        rigs.forEach { rig ->
            val local = rig.matrix.copyOf()
            when (rig.name) {
                "piyak" -> {
                    Matrix.setIdentityM(local, 0)
                    Matrix.translateM(local, 0, pose.point.x, pose.height, pose.point.z)
                    // As SceneKit turns a node: the lie-down in the hammock is about the world's z, after the yaw.
                    if (pose.roll != 0f) Matrix.rotateM(local, 0, -pose.roll.degrees(), 0f, 0f, 1f)
                    Matrix.rotateM(local, 0, pose.angle.degrees(), 0f, 1f, 0f)
                    if (!outside) Matrix.scaleM(local, 0, .72f, .72f, .72f)
                }
                "eyes" -> Matrix.scaleM(local, 0, 1f, pose.blink * (1f - .7f * delight) * (1f - .6f * joy) * (if (a == "sniff" && t > 2.2f && t < 3.3f) .15f else 1f), 1f)
                "foot.left", "foot.right" -> {
                    val lifted = max(0f, gait * if (rig.name.endsWith("left")) 1 else -1)
                    Matrix.translateM(local, 0, 0f, lifted * .12f, pose.seated * .14f)
                    Matrix.rotateM(local, 0, (lifted * .25f - pose.seated * .7f).degrees(), 1f, 0f, 0f)
                }
                "bodyRig" -> {
                    Matrix.translateM(local, 0, 0f, -.06f * pose.seated, 0f)
                    val lean = when (a) {
                        "stargaze" -> .08f * e
                        "sow" -> .22f * e
                        "pull" -> (.3f - .42f * smooth((t - 1.05f) / .3f)) * e
                        "press" -> .1f * e
                        "sniff" -> if (t < 2.2f) .2f * smooth(t / .6f) else if (t < 2.8f) .2f - .32f * smooth((t - 2.2f) / .5f) else .32f * sneeze
                        else -> 0f
                    }
                    if (lean != 0f) Matrix.rotateM(local, 0, lean.degrees(), 1f, 0f, 0f)
                    Matrix.rotateM(local, 0, (gait * .065f + sin(t * 9f) * .07f * delight).degrees(), 0f, 0f, 1f)
                    Matrix.scaleM(local, 0, 1f, 1f - .15f * pose.seated + if (a == "stretch") .025f * e else 0f, 1f)
                }
                "headRig" -> {
                    Matrix.translateM(local, 0, 0f, -.15f * pose.seated, 0f)
                    val down = when (a) {
                        "read", "water", "pet", "tidy", "work", "piano" -> .15f * e
                        "stretch" -> -.14f * e
                        "eat" -> .07f * holding + .22f * nod + if (t > 1f && t < 3.3f) sin(t * 22f) * .025f else 0f
                        "drink" -> -.26f * sip
                        "sow" -> .2f * e
                        "pull" -> .22f * e
                        "show" -> -.12f * lift
                        "bubbles" -> .06f * wand + .05f * blow - .22f * watch * (.6f + .4f * sin(t * .9f))
                        "stargaze" -> (.12f - stars * .32f) * e
                        "sniff" -> if (t < 2.2f) .22f * smooth(t / .6f) + sin(t * 6f) * .03f else if (t < 2.8f) .22f - .5f * smooth((t - 2.2f) / .5f) else .4f * sneeze
                        else -> 0f
                    }
                    Matrix.rotateM(local, 0, down.degrees(), 1f, 0f, 0f)
                    val aside = when (a) {
                        "lookAround" -> sin(t * 1.35f) * .32f * e
                        "stargaze" -> stars * .18f * e
                        "roast" -> sin(t * .9f) * .08f
                        "sniff" -> shake * .22f
                        "bubbles" -> -.25f * watch * sin(t * .7f + .5f)
                        else -> 0f
                    }
                    Matrix.rotateM(local, 0, aside.degrees(), 0f, 1f, 0f)
                    val tilt = when (a) {
                        "greet", "celebrate", "cheer" -> sin(t * 5f) * .13f * e
                        "inspect", "rest", "watch" -> sin(t) * .08f * e
                        "eat", "drink" -> sin(t * 9f) * .1f * delight
                        "photo0", "photo1", "photo2" -> .1f * held
                        else -> -gait * .035f
                    }
                    Matrix.rotateM(local, 0, tilt.degrees(), 0f, 0f, 1f)
                }
                "wing.left", "wing.right" -> {
                    val side = if (rig.name.endsWith("left")) -1f else 1f
                    val right = side > 0
                    val front = when (a) {
                        "read" -> -1.1f * e
                        "piano", "work" -> (-1.2f + sin(t * 7f + side) * .17f) * e
                        "tidy" -> (-.9f + sin(t * 3.5f) * side * .16f) * e
                        "water" -> if (right) -1.2f * e else 0f
                        "pet", "play" -> if (right) (-.85f + sin(t * 4f) * .14f) * e else 0f
                        "eat" -> -1.05f * holding
                        "drink" -> if (right) -1.15f * drinking - .2f * sip else 0f
                        "press" -> if (right) -1.4f * e else 0f
                        "sow" -> if (right) (-.9f + sin(t * 9f) * .15f) * e else 0f
                        "pull" -> -1f * e
                        "show" -> -.45f * lift
                        "roast" -> if (right) -.95f * roasting else 0f
                        "bubbles" -> if (right) -1.15f * wand else 0f
                        "stargaze" -> if (right) (-1.05f + stars * .25f) * e else -.55f * e
                        else -> -side * gait * .32f
                    }
                    val wave = when (a) {
                        "greet", "celebrate", "photo0" -> if (!right) -(1.4f + sin(t * 9f) * .22f) * (if (a == "photo0") held else e) else .5f * (if (a == "photo0") held else e)
                        "cheer" -> side * (1.4f + sin(t * 13f) * .28f) * e
                        "stretch" -> side * 1.9f * e
                        "water" -> if (right) -.4f * e else 0f
                        "show" -> side * 1.5f * lift
                        "photo1" -> side * 1.75f * held
                        "photo2" -> side * 2.35f * held
                        "eat", "drink" -> side * (.5f + sin(t * 16f) * .35f) * delight
                        "bubbles" -> side * (.9f + sin(t * 13f) * .3f) * joy - if (right) .25f * wand else 0f
                        else -> 0f
                    }
                    Matrix.rotateM(local, 0, front.degrees(), 1f, 0f, 0f)
                    Matrix.rotateM(local, 0, wave.degrees(), 0f, 0f, 1f)
                }
            }
            val destination = rigMatrices.getValue(rig.name)
            val parent = rigMatrices[rig.parent]
            if (parent != null) Matrix.multiplyMM(destination, 0, parent, 0, local, 0) else local.copyInto(destination)
        }
    }

    private fun modelFor(batch: SceneAssets.Batch, pose: RoomChoreography.Pose, outside: PlaceAssets.Scenery?, settings: Configuration): Float {
        val rig = batch.rig
        val chick = rigMatrices["piyak"]
        val base = if (rig.startsWith("effect:") || rig.startsWith("item:")) chick else rigMatrices[rig]
        if (base != null) base.copyInto(model) else Matrix.setIdentityM(model, 0)
        val a = pose.activity
        val t = pose.progress
        if (rig == "shadow") {
            if (outside == null) {
                Matrix.translateM(model, 0, pose.point.x, 0f, pose.point.z)
                return 1f - pose.seated * .6f
            }
            // On the ground under the chick, and gone while it is up in the hammock.
            val ground = outside.place.ground.height(pose.point.x, pose.point.z)
            Matrix.translateM(model, 0, pose.point.x, ground + .05f, pose.point.z)
            Matrix.scaleM(model, 0, 1.39f, 1f, 1.39f)
            return (1f - (pose.height - ground - PlaceChoreography.LIFT) * 3f).coerceIn(0f, 1f) * (1f - pose.seated * .4f)
        }
        if (rig.startsWith("effect:")) {
            val effect = rig.substringAfter(':')
            when {
                effect == "book" -> { if (a != "read") return 0f }
                effect == "wateringCan" -> { if (a != "water") return 0f }
                effect.startsWith("drop.") -> {
                    if (a != "water" || pose.envelope < .5f) return 0f
                    val phase = (t * 1.5f + effect.substringAfter('.').toInt() / 6f) % 1f
                    Matrix.translateM(model, 0, .3f, .92f - phase * .48f, 1.04f + phase * .07f)
                    return (1 - phase) * .85f
                }
                // Outdoors the hearts are for joy only: a cheer, a snack that hit the spot, a crop held up.
                outside != null && a !in JOY -> return 0f
                outside != null && (a == "eat" || a == "drink") -> return min(RoomChoreography.smooth((t - 3.2f) / .4f), pose.envelope)
            }
            return pose.envelope
        }
        if (rig.startsWith("item:")) {
            when (val item = rig.substringAfter(':')) {
                "held" -> {
                    if (pose.itemSize <= .02f) return 0f
                    when (a) {
                        "show" -> { val up = RoomChoreography.smooth(t / .6f); Matrix.translateM(model, 0, 0f, 1.05f + 1.45f * up, 1f - .75f * up) }
                        "drink" -> {
                            var sip = 0f
                            PlaceChoreography.SIPS.forEach { start -> val d = t - start; if (d > 0f && d < .75f) sip = max(sip, min(RoomChoreography.smooth(d / .2f), RoomChoreography.smooth((.75f - d) / .2f))) }
                            Matrix.translateM(model, 0, 0f, .86f + .24f * sip, 1.09f - .12f * sip)
                            Matrix.rotateM(model, 0, -28f * sip, 1f, 0f, 0f)
                        }
                        else -> {
                            var nod = 0f
                            PlaceChoreography.BITES.forEach { bite -> val d = t - bite; if (d > -.16f && d < .32f) nod = max(nod, if (d < 0) RoomChoreography.smooth((d + .16f) / .16f) else 1f - RoomChoreography.smooth(d / .32f)) }
                            Matrix.translateM(model, 0, 0f, 1.04f + .06f * nod, 1.02f)
                        }
                    }
                    Matrix.scaleM(model, 0, pose.itemSize, pose.itemSize, pose.itemSize)
                }
                "stick" -> {
                    if (a != "roast" || pose.itemSize <= .02f) return 0f
                    // Held out over the flames, with a small turn of the wrist.
                    Matrix.translateM(model, 0, -.36f, .72f, .42f)
                    Matrix.rotateM(model, 0, (.9f * (1f - pose.itemSize) - .06f * pose.itemSize + sin(t * 1.4f) * .02f).degrees(), 1f, 0f, 0f)
                    Matrix.rotateM(model, 0, (.2f * pose.itemSize).degrees(), 0f, 1f, 0f)
                    Matrix.rotateM(model, 0, (sin(t * 2.2f) * .2f).degrees(), 0f, 0f, 1f)
                }
                "sparkle" -> {
                    val garden = settings.growing?.takeIf { it.stage >= 3 } ?: return 0f
                    val plot = outside?.map?.plot ?: return 0f
                    // Over the ripe crop, bobbing and turning.
                    val beat = sin(seconds * PI.toFloat() / .8f)
                    PlaceAssets.placed(plot.x, plot.y, plot.z, plot.yaw).copyInto(model)
                    Matrix.translateM(model, 0, plot.plant[0] + .3f, plot.plant[1] + (outside.map.cropHeights[garden.crop] ?: .5f) + .42f + .06f + .06f * beat, plot.plant[2] + .4f)
                    Matrix.rotateM(model, 0, seconds * 56f, 0f, 0f, 1f)
                    Matrix.scaleM(model, 0, 1.05f + .2f * beat, 1.05f + .2f * beat, 1.05f + .2f * beat)
                }
                "wand" -> {
                    val up = if (a == "bubbles") wandUp(t) else 0f
                    if (up < .05f) return 0f
                    Matrix.translateM(model, 0, WAND_RING[0], WAND_RING[1], WAND_RING[2])
                    Matrix.scaleM(model, 0, up, up, up)
                }
                else -> {
                    // Soap bubbles: off the wand's ring in two breaths, away from the chick and up, swaying.
                    if (a != "bubbles") return 0f
                    val number = item.substringAfter('.').toInt()
                    val age = t - BUBBLE_TIMES[number % BUBBLE_TIMES.size]
                    val life = 2.9f + number % 3 * .35f
                    if (age <= 0f || age >= life) return 0f
                    val spread = number % 4 * .28f - .42f
                    Matrix.translateM(model, 0, WAND_RING[0] + spread * age + sin(age * 2.3f + number) * .12f, WAND_RING[1] + .45f * age, WAND_RING[2] + .7f * age)
                    // Grows off the ring, wobbles, and pops at the end of its life.
                    val popping = RoomChoreography.smooth((age - life + .18f) / .18f)
                    val size = BUBBLE_RADII[number % 4] * RoomChoreography.smooth(age / .3f) * (1f + .04f * sin(age * 9f)) * (1f + .35f * popping)
                    Matrix.scaleM(model, 0, size, size * (1f - .05f * sin(age * 7f)), size)
                    return 1f - popping
                }
            }
            return 1f
        }
        if (rig.startsWith("prop:")) {
            val name = rig.substringAfter(':')
            var rotation = 0f
            when {
                name.startsWith("plant.leaf") && a == "water" -> rotation = sin(t * 2) * .06f
                name.startsWith("puppy.tail") && a == "pet" -> rotation = sin(t * 10) * .5f * pose.envelope
                name.startsWith("balloon.") && a == "play" -> rotation = sin(t * 2) * .08f * pose.envelope
                name.startsWith("piano.key") && a == "piano" -> Matrix.translateM(model, 0, 0f, -max(0f, sin(t * 7 + name.substringAfterLast('.').toFloat())) * .018f * pose.envelope, 0f)
            }
            if (rotation != 0f) {
                val c = batch.center
                Matrix.translateM(model, 0, c[0], c[1], c[2]); Matrix.rotateM(model, 0, rotation.degrees(), 0f, 0f, 1f); Matrix.translateM(model, 0, -c[0], -c[1], -c[2])
            }
        }
        return 1f
    }

    /** What is on screen now, the right way up. */
    private fun picture(): Bitmap {
        val pixels = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder())
        GLES20.glReadPixels(0, 0, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels)
        val upsideDown = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { pixels.position(0); it.copyPixelsFromBuffer(pixels) }
        val flip = android.graphics.Matrix().apply { preScale(1f, -1f) }
        return Bitmap.createBitmap(upsideDown, 0, 0, width, height, flip, false).also { upsideDown.recycle() }
    }

    private fun fail(error: Exception) {
        failed = true
        onFailure("이 기기에서 3D 방을 표시하지 못했어요. 근무 기록과 꾸미기는 계속 사용할 수 있어요.")
        android.util.Log.e("PiyakRoom", "Bundled room renderer failed", error)
    }

    private fun link(vertexSource: String, fragmentSource: String): Int {
        fun shader(type: Int, source: String): Int {
            val id = GLES20.glCreateShader(type)
            GLES20.glShaderSource(id, source); GLES20.glCompileShader(id)
            val result = IntArray(1); GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, result, 0)
            check(result[0] != 0) { GLES20.glGetShaderInfoLog(id) }
            return id
        }
        val vertex = shader(GLES20.GL_VERTEX_SHADER, vertexSource)
        val fragment = shader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        val id = GLES20.glCreateProgram()
        GLES20.glAttachShader(id, vertex); GLES20.glAttachShader(id, fragment); GLES20.glLinkProgram(id)
        GLES20.glDeleteShader(vertex); GLES20.glDeleteShader(fragment)
        val linked = IntArray(1); GLES20.glGetProgramiv(id, GLES20.GL_LINK_STATUS, linked, 0)
        check(linked[0] != 0) { GLES20.glGetProgramInfoLog(id) }
        return id
    }

    private fun Float.degrees() = this * 180f / PI.toFloat()

    private companion object {
        val JOY = setOf("celebrate", "cheer", "eat", "drink", "show")
        const val SOAP = "item:bubble"
        val BUBBLE_TIMES = floatArrayOf(.8f, 1.05f, 1.3f, 1.55f, 2.75f, 3f, 3.25f, 3.5f)
        val BUBBLE_RADII = floatArrayOf(.26f, .34f, .21f, .3f)
        val BLOWS = listOf(.65f to 1.75f, 2.6f to 3.7f)
        /** The wand's ring in front of the beak, in the chick's own space. */
        val WAND_RING = floatArrayOf(.04f, 1.44f, 1.12f)
        fun wandUp(t: Float) = RoomChoreography.smooth(t / .45f) * (1f - RoomChoreography.smooth((t - 3.7f) / .4f))

        val ROOM_VERTEX = """
            uniform mat4 uModel;
            uniform mat4 uViewProjection;
            uniform mat3 uNormal;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec4 aColor;
            varying vec3 vNormal;
            varying vec3 vWorld;
            varying vec4 vColor;
            void main() {
                vec4 world = uModel * vec4(aPosition, 1.0);
                gl_Position = uViewProjection * world;
                vWorld = world.xyz;
                vNormal = normalize(uNormal * aNormal);
                vColor = aColor;
            }
        """.trimIndent()
        /**
         * iOS PiyakScene.make's lights, added up in linear light as SceneKit does and shown through
         * the display's curve (see PLACE_VERTEX): ambient 330 of #FFF4E0, the directional key 650
         * coming over the room's open right side, and an omni fill 120 at (4, 2, 5). SceneKit's
         * physically based materials come out brighter than these lights alone: measured on the
         * iOS 26 simulator, the chick and the lit wall take about 1.45 times the light. The key's
         * shadows are not drawn.
         */
        val ROOM_FRAGMENT = """
            precision mediump float;
            varying vec3 vNormal;
            varying vec3 vWorld;
            varying vec4 vColor;
            uniform float uAlpha;
            void main() {
                vec3 normal = normalize(vNormal);
                if (!gl_FrontFacing) normal = -normal;
                vec3 light = 1.45 * (vec3(0.330, 0.2995, 0.2480)
                    + 0.65 * max(dot(normal, vec3(0.5230, 0.7993, 0.2960)), 0.0)
                    + 0.12 * max(dot(normal, normalize(vec3(4.0, 2.0, 5.0) - vWorld)), 0.0));
                gl_FragColor = vec4(vColor.rgb * pow(light, vec3(0.4545)), vColor.a * uAlpha);
            }
        """.trimIndent()

        /**
         * Outdoors the light is added up as SceneKit does, in linear light, and shown through
         * the display's curve: a colour times its light is `colour × light^(1/2.2)`. Both faces
         * of a surface are lit in the vertex shader; the fragment picks the one it sees.
         */
        val PLACE_VERTEX = """
            uniform mat4 uModel;
            uniform mat4 uViewProjection;
            uniform mat3 uNormal;
            uniform vec3 uAmbient;
            uniform vec3 uSun;
            uniform vec3 uTowardSun;
            uniform vec3 uFill;
            uniform vec3 uTowardFill;
            uniform vec3 uFogRange;
            uniform vec3 uEye;
            uniform float uFlat;
            uniform mediump float uRim;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec4 aColor;
            attribute vec2 aCoordinate;
            varying vec3 vFront;
            varying vec3 vBack;
            varying vec4 vColor;
            varying float vFog;
            varying float vRim;
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            varying highp vec2 vCoordinate;
            #else
            varying mediump vec2 vCoordinate;
            #endif
            vec3 lit(vec3 normal) {
                vec3 light = uAmbient + uSun * max(dot(normal, uTowardSun), 0.0) + uFill * max(dot(normal, uTowardFill), 0.0);
                return mix(pow(light, vec3(0.4545)), vec3(1.0), uFlat);
            }
            void main() {
                vec4 world = uModel * vec4(aPosition, 1.0);
                gl_Position = uViewProjection * world;
                vec3 normal = normalize(uNormal * aNormal);
                vFront = lit(normal);
                vBack = lit(-normal);
                vColor = aColor;
                vCoordinate = aCoordinate;
                float far = (distance(world.xyz, uEye) - uFogRange.x) / (uFogRange.y - uFogRange.x);
                vFog = pow(clamp(far, 0.0, 1.0), uFogRange.z);
                // A soap bubble is clear where it faces the eye and coloured towards its edge.
                vRim = uRim > 0.5 ? pow(1.0 - clamp(abs(dot(normal, normalize(uEye - world.xyz))), 0.0, 1.0), 1.5) : 0.0;
            }
        """.trimIndent()
        val PLACE_FRAGMENT = """
            precision mediump float;
            uniform float uAlpha;
            uniform float uPictured;
            uniform vec3 uEmission;
            uniform vec3 uFog;
            uniform sampler2D uPicture;
            uniform float uRim;
            uniform float uSwirl;
            varying vec3 vFront;
            varying vec3 vBack;
            varying vec4 vColor;
            varying float vFog;
            varying float vRim;
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            varying highp vec2 vCoordinate;
            #else
            varying mediump vec2 vCoordinate;
            #endif
            void main() {
                if (uRim > 0.5) {
                    // Pale blue, pink and a touch of gold, drifting with time.
                    float swirl = 0.5 + 0.5 * sin(vRim * 8.0 + uSwirl);
                    vec3 tint = mix(vec3(0.5, 0.82, 1.0), vec3(1.0, 0.58, 0.9), swirl);
                    tint = mix(tint, vec3(1.0, 0.92, 0.5), 0.4 * (1.0 - swirl) * vRim);
                    gl_FragColor = vec4(tint, (0.07 + 0.83 * vRim) * uAlpha);
                    return;
                }
                vec4 base = vColor;
                if (uPictured > 0.5) base *= texture2D(uPicture, vCoordinate);
                vec3 color = base.rgb * (gl_FrontFacing ? vFront : vBack);
                if (uEmission.r + uEmission.g + uEmission.b > 0.0) color = pow(pow(color, vec3(2.2)) + uEmission, vec3(0.4545));
                gl_FragColor = vec4(mix(min(color, vec3(1.0)), uFog, vFog), base.a * uAlpha);
            }
        """.trimIndent()
        val SKY_VERTEX = """
            attribute vec2 aPosition;
            attribute vec3 aColor;
            varying vec3 vColor;
            void main() {
                gl_Position = vec4(aPosition, 0.0, 1.0);
                vColor = aColor;
            }
        """.trimIndent()
        val SKY_FRAGMENT = """
            precision mediump float;
            varying vec3 vColor;
            void main() { gl_FragColor = vec4(vColor, 1.0); }
        """.trimIndent()
        val DOT_VERTEX = """
            attribute vec2 aPosition;
            void main() { gl_Position = vec4(aPosition, 0.0, 1.0); }
        """.trimIndent()
        // Pixel positions run past mediump's precision on a tall screen.
        val DOT_FRAGMENT = """
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            precision highp float;
            #else
            precision mediump float;
            #endif
            uniform vec4 uGrid;
            uniform vec4 uInk;
            void main() {
                vec2 offset = mod(gl_FragCoord.xy - uGrid.xy + 0.5 * uGrid.z, uGrid.z) - 0.5 * uGrid.z;
                float cover = 1.0 - smoothstep(uGrid.w - 0.5, uGrid.w + 0.5, length(offset));
                gl_FragColor = vec4(uInk.rgb, uInk.a * cover);
            }
        """.trimIndent()
    }
}
