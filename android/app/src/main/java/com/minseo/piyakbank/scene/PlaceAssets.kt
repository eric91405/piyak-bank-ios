package com.minseo.piyakbank.scene

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.Matrix
import org.json.JSONObject
import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The four outdoor places, exported from the SceneKit originals (`PiyakOutdoor*.swift`):
 * each place's world baked into one model, the props, crops and snacks beside them, and the
 * light, sky and fog they were lit with. Only the place on screen is read from the file.
 */
internal class PlaceAssets private constructor(private val json: JSONObject, val map: PlaceMap) {
    /** How a place is lit and framed. Light is linear, as SceneKit adds it up. */
    class Scenery(
        val place: PlaceMap.Place, val map: PlaceMap,
        /** Sixteen colours, bottom to top. */
        val sky: FloatArray, val fog: FloatArray, val fogStart: Float, val fogEnd: Float, val fogExponent: Float,
        val ambient: FloatArray, val sun: FloatArray, val towardSun: FloatArray, val fill: FloatArray, val towardFill: FloatArray,
        val pictures: Map<String, Bitmap>
    )

    fun scenery(id: String, assets: AssetManager): Scenery {
        val place = json.getJSONObject("places").getJSONObject(id)
        val light = place.getJSONObject("light")
        fun lit(color: String, power: String) = linear(light.getString(color)).also { rgb -> val scale = light.getDouble(power).toFloat() / 1000f; for (i in 0..2) rgb[i] *= scale }
        fun toward(name: String) = with(PlaceMap) { light.getJSONArray(name).floats(3) }.let { d ->
            val length = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]).coerceAtLeast(1e-6f)
            floatArrayOf(-d[0] / length, -d[1] / length, -d[2] / length)
        }
        val sky = place.getJSONArray("sky").also { check(it.length() == SKY) }.let { list -> FloatArray(SKY * 3).also { out -> for (i in 0 until SKY) hex(list.getString(i)).copyInto(out, i * 3) } }
        val names = buckets(place.getJSONObject("model")).mapNotNull { it.texture }.toSet()
        val listed = json.getJSONObject("pictures")
        val pictures = names.associateWith { name ->
            assets.open("scene/" + listed.getJSONObject(name).getString("file")).use { checkNotNull(BitmapFactory.decodeStream(it)) { "Unreadable picture $name" } }
        }
        return Scenery(map.places.getValue(id), map, sky, hex(place.getString("fog")), place.getDouble("fogStart").toFloat(), place.getDouble("fogEnd").toFloat(),
            place.getDouble("fogExponent").toFloat(), lit("ambientColor", "ambient"), lit("sunColor", "sun"), toward("direction"),
            lit("fill", "fillPower"), toward("fillDirection"), pictures)
    }

    /** The place itself, with its own prop where one is put out. */
    fun world(id: String, prop: String?, assets: AssetManager): List<SceneAssets.Batch> {
        val builder = Builder()
        val place = json.getJSONObject("places").getJSONObject(id)
        add(builder, place.getJSONObject("model"), "", null, assets)
        val model = prop?.let { json.getJSONObject("props").optJSONObject(it) }
        if (model != null) {
            val stand = map.places.getValue(id).prop
            add(builder, model.getJSONObject("model"), "", placed(stand.x, stand.y, stand.z, stand.yaw), assets)
        }
        if (id == "camp") add(builder, json.getJSONObject("stick"), "item:stick", null, assets)
        if (id == "roof") {
            // The wand's ring faces +z at its own origin; the stick runs back down to the right wing.
            val pink = floatArrayOf(1f, .561f, .694f); val yellow = floatArrayOf(1f, .878f, .4f)
            val ring = 18
            repeat(ring) { step ->
                val from = Math.PI * 2 * step / ring; val to = Math.PI * 2 * (step + 1) / ring
                builder.tube("item:wand", pink, floatArrayOf((cos(from) * .11).toFloat(), (sin(from) * .11).toFloat(), 0f),
                    floatArrayOf((cos(to) * .11).toFloat(), (sin(to) * .11).toFloat(), 0f), .016f)
            }
            builder.tube("item:wand", yellow, floatArrayOf(0f, -.11f, 0f), floatArrayOf(.26f, -.5f, -.3f), .013f)
            repeat(BUBBLES) { builder.sphere("item:bubble.$it") }
        }
        return builder.build()
    }

    /** What grows in the farm's plot, the picture on its sign, and the sparkle over a ripe crop. */
    fun garden(crop: String, stage: Int, assets: AssetManager): List<SceneAssets.Batch> {
        val model = json.getJSONObject("crops").optJSONObject(crop) ?: return emptyList()
        val plot = map.plot
        val builder = Builder()
        val bed = placed(plot.x, plot.y, plot.z, plot.yaw)
        val plant = bed.copyOf().also { Matrix.translateM(it, 0, plot.plant[0], plot.plant[1], plot.plant[2]) }
        add(builder, model.getJSONArray("stages").getJSONObject(stage.coerceIn(0, 3)), "", plant, assets)
        val sign = bed.copyOf().also {
            Matrix.translateM(it, 0, plot.picture[0], plot.picture[1], plot.picture[2])
            Matrix.scaleM(it, 0, plot.pictureScale, plot.pictureScale, plot.pictureScale)
        }
        add(builder, model.getJSONObject("produce"), "", sign, assets)
        if (stage >= 3) add(builder, json.getJSONObject("plot").getJSONObject("sparkle"), "item:sparkle", null, assets)
        return builder.build()
    }

    /** What the chick holds: `snack:<id>` or `crop:<id>` (the picked produce). */
    fun held(item: String, assets: AssetManager): List<SceneAssets.Batch> {
        val id = item.substringAfter(':')
        val model = if (item.startsWith("snack:")) json.getJSONObject("snacks").optJSONObject(id)?.getJSONObject("model")
        else json.getJSONObject("crops").optJSONObject(id)?.getJSONObject("produce")
        return Builder().also { add(it, model ?: return emptyList(), "item:held", null, assets) }.build()
    }

    private class Look(val color: FloatArray, val emission: FloatArray?, val texture: String?, val flat: Boolean)

    private fun buckets(model: JSONObject): List<Look> = model.getJSONArray("buckets").let { list ->
        List(list.length()) { i ->
            list.getJSONObject(i).let { Look(hex(it.getString("c")), it.optString("e").takeIf(String::isNotEmpty)?.let(::linear), it.optString("t").takeIf(String::isNotEmpty), it.optBoolean("flat")) }
        }
    }

    /** Reads a model's own bytes of `places.bin` and bakes them where `transform` puts them. */
    private fun add(builder: Builder, model: JSONObject, rig: String, transform: FloatArray?, assets: AssetManager) {
        val offset = model.getLong("offset")
        val length = model.getInt("length")
        check(offset >= 0 && length in 8..BUDGET) { "A model outside the memory budget" }
        val bytes = ByteArray(length)
        assets.open("scene/places.bin").use { stream ->
            var left = offset
            while (left > 0) { val skipped = stream.skip(left); check(skipped > 0) { "places.bin is shorter than its index" }; left -= skipped }
            DataInputStream(stream).readFully(bytes)
        }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buckets(model).forEach { look ->
            val vertices = buffer.int.also { check(it in 1..65_535) }
            val indices = buffer.int.also { check(it in 3..3_000_000 && it % 3 == 0) }
            val width = if (look.texture != null) 8 else 6
            check(buffer.remaining() >= vertices * width * 4 + indices * 2)
            builder.add(rig, look, buffer, vertices, indices, transform)
        }
        check(!buffer.hasRemaining()) { "A model's records do not fill its bytes" }
    }

    /** Collects triangles by how they are drawn, into as few draws as sixteen-bit indices allow. */
    private class Builder {
        private class Part(val rig: String, val look: Look, val stride: Int) {
            var vertices = FloatArray(4096); var used = 0
            var indices = ShortArray(4096); var count = 0
            val low = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE)
            val high = floatArrayOf(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
            fun room(floats: Int, shorts: Int) {
                if (used + floats > vertices.size) vertices = vertices.copyOf(maxOf(vertices.size * 2, used + floats))
                if (count + shorts > indices.size) indices = indices.copyOf(maxOf(indices.size * 2, count + shorts))
            }
        }
        private val open = linkedMapOf<String, Part>()
        private val done = mutableListOf<Part>()

        fun add(rig: String, look: Look, buffer: ByteBuffer, vertexCount: Int, indexCount: Int, m: FloatArray?) {
            val stride = if (look.texture != null) SceneAssets.STRIDE + 2 else SceneAssets.STRIDE
            val key = "$rig|${look.emission?.joinToString()}|${look.texture}|${look.flat}"
            var part = open.getOrPut(key) { Part(rig, look, stride) }
            if (part.used / stride + vertexCount > 65_535) { done += part; part = Part(rig, look, stride); open[key] = part }
            part.room(vertexCount * stride, indexCount)
            val base = part.used / stride
            val out = part.vertices
            var at = part.used
            repeat(vertexCount) {
                var x = buffer.float; var y = buffer.float; var z = buffer.float
                var nx = buffer.float; var ny = buffer.float; var nz = buffer.float
                check(x.isFinite() && y.isFinite() && z.isFinite() && nx.isFinite() && ny.isFinite() && nz.isFinite())
                if (m != null) {
                    val px = m[0] * x + m[4] * y + m[8] * z + m[12]
                    val py = m[1] * x + m[5] * y + m[9] * z + m[13]
                    val pz = m[2] * x + m[6] * y + m[10] * z + m[14]
                    // A turn, a move and one even scale: the normal only needs the turn.
                    val tx = m[0] * nx + m[4] * ny + m[8] * nz
                    val ty = m[1] * nx + m[5] * ny + m[9] * nz
                    val tz = m[2] * nx + m[6] * ny + m[10] * nz
                    val length = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-6f)
                    x = px; y = py; z = pz; nx = tx / length; ny = ty / length; nz = tz / length
                }
                out[at] = x; out[at + 1] = y; out[at + 2] = z; out[at + 3] = nx; out[at + 4] = ny; out[at + 5] = nz
                out[at + 6] = look.color[0]; out[at + 7] = look.color[1]; out[at + 8] = look.color[2]; out[at + 9] = 1f
                if (stride > SceneAssets.STRIDE) { out[at + 10] = buffer.float; out[at + 11] = buffer.float }
                part.low[0] = minOf(part.low[0], x); part.low[1] = minOf(part.low[1], y); part.low[2] = minOf(part.low[2], z)
                part.high[0] = maxOf(part.high[0], x); part.high[1] = maxOf(part.high[1], y); part.high[2] = maxOf(part.high[2], z)
                at += stride
            }
            part.used = at
            repeat(indexCount) {
                val index = buffer.short.toInt() and 0xffff
                check(index < vertexCount)
                part.indices[part.count++] = (index + base).toShort()
            }
        }

        /** A six-sided stick from one point to another, added to the rig's own part. */
        fun tube(rig: String, color: FloatArray, from: FloatArray, to: FloatArray, radius: Float) {
            val part = open.getOrPut("$rig|tube") { Part(rig, Look(color, null, null, false), SceneAssets.STRIDE) }
            val sides = 6
            val axis = FloatArray(3) { to[it] - from[it] }
            val length = sqrt(axis[0] * axis[0] + axis[1] * axis[1] + axis[2] * axis[2]).coerceAtLeast(1e-6f)
            for (i in 0..2) axis[i] /= length
            // Two directions across the stick.
            val other = if (abs(axis[1]) < .9f) floatArrayOf(0f, 1f, 0f) else floatArrayOf(1f, 0f, 0f)
            val u = floatArrayOf(axis[1] * other[2] - axis[2] * other[1], axis[2] * other[0] - axis[0] * other[2], axis[0] * other[1] - axis[1] * other[0])
            val ul = sqrt(u[0] * u[0] + u[1] * u[1] + u[2] * u[2]); for (i in 0..2) u[i] /= ul
            val v = floatArrayOf(axis[1] * u[2] - axis[2] * u[1], axis[2] * u[0] - axis[0] * u[2], axis[0] * u[1] - axis[1] * u[0])
            part.room((sides + 1) * 2 * SceneAssets.STRIDE, sides * 6)
            val base = part.used / SceneAssets.STRIDE
            check(base + (sides + 1) * 2 <= 65_535)
            for (step in 0..sides) {
                val turn = Math.PI * 2 * step / sides
                val c = cos(turn).toFloat(); val s = sin(turn).toFloat()
                val normal = FloatArray(3) { u[it] * c + v[it] * s }
                for (end in listOf(from, to)) {
                    val at = FloatArray(3) { end[it] + normal[it] * radius }
                    floatArrayOf(at[0], at[1], at[2], normal[0], normal[1], normal[2], color[0], color[1], color[2], 1f).copyInto(part.vertices, part.used)
                    part.used += SceneAssets.STRIDE
                    for (i in 0..2) { part.low[i] = min(part.low[i], at[i]); part.high[i] = max(part.high[i], at[i]) }
                }
            }
            for (step in 0 until sides) {
                val a = base + step * 2
                shortArrayOf(a.toShort(), (a + 1).toShort(), (a + 2).toShort(), (a + 2).toShort(), (a + 1).toShort(), (a + 3).toShort()).copyInto(part.indices, part.count); part.count += 6
            }
        }

        /** A soap bubble: a ball of radius 1, drawn see-through with a coloured rim. */
        fun sphere(rig: String) {
            val part = Part(rig, Look(floatArrayOf(.93f, .98f, 1f), null, null, false), SceneAssets.STRIDE)
            val rings = 12
            val around = 20
            part.room((rings + 1) * (around + 1) * SceneAssets.STRIDE, rings * around * 6)
            for (ring in 0..rings) for (step in 0..around) {
                val polar = Math.PI * ring / rings
                val turn = Math.PI * 2 * step / around
                val x = (sin(polar) * cos(turn)).toFloat(); val y = cos(polar).toFloat(); val z = (sin(polar) * sin(turn)).toFloat()
                floatArrayOf(x, y, z, x, y, z, .93f, .98f, 1f, .5f).copyInto(part.vertices, part.used); part.used += SceneAssets.STRIDE
            }
            for (ring in 0 until rings) for (step in 0 until around) {
                val a = ring * (around + 1) + step
                val b = a + around + 1
                shortArrayOf(a.toShort(), b.toShort(), (a + 1).toShort(), (a + 1).toShort(), b.toShort(), (b + 1).toShort()).copyInto(part.indices, part.count); part.count += 6
            }
            part.low.fill(-1f); part.high.fill(1f)
            done += part
        }

        fun build(): List<SceneAssets.Batch> = (done + open.values).filter { it.count > 0 }.map { part ->
            val vertices = ByteBuffer.allocateDirect(part.used * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            vertices.put(part.vertices, 0, part.used); vertices.position(0)
            val indices = ByteBuffer.allocateDirect(part.count * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
            indices.put(part.indices, 0, part.count); indices.position(0)
            SceneAssets.Batch(part.rig, vertices, indices, part.count, FloatArray(3) { (part.low[it] + part.high[it]) / 2f },
                part.stride, part.look.texture, part.look.emission, part.look.flat)
        }
    }

    companion object {
        const val SKY = 16
        const val BUBBLES = 8
        /** No single model is larger than the largest place (about 2.6 MB). */
        private const val BUDGET = 16 * 1024 * 1024
        @Volatile private var cached: PlaceAssets? = null
        @Synchronized fun load(assets: AssetManager): PlaceAssets {
            cached?.let { return it }
            val json = assets.open("scene/places.json").bufferedReader().use { JSONObject(it.readText()) }
            return PlaceAssets(json, PlaceMap(json)).also { cached = it }
        }

        /** Where something stands: moved to a point of the ground and turned about the up axis. */
        fun placed(x: Float, y: Float, z: Float, yaw: Float) = FloatArray(16).also {
            Matrix.setIdentityM(it, 0)
            Matrix.translateM(it, 0, x, y, z)
            Matrix.rotateM(it, 0, Math.toDegrees(yaw.toDouble()).toFloat(), 0f, 1f, 0f)
        }

        fun hex(value: String): FloatArray {
            check(value.length == 6) { "Not a colour: $value" }
            val number = value.toInt(16)
            return floatArrayOf((number shr 16 and 0xff) / 255f, (number shr 8 and 0xff) / 255f, (number and 0xff) / 255f)
        }
        /** A display colour as the light it stands for. */
        fun linear(value: String) = hex(value).also { for (i in 0..2) it[i] = it[i].pow(2.2f) }
    }
}
