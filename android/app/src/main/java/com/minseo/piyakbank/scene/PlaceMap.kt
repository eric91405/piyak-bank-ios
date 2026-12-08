package com.minseo.piyakbank.scene

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.floor

/**
 * Where things stand in the four outdoor places and how the chick walks them, read from
 * `scene/places.json` (exported from the SceneKit originals). No geometry and no Android
 * graphics here, so the walk can be tested on the JVM against the bundled file itself.
 */
internal class PlaceMap(json: JSONObject) {
    class Stop(val label: String, val x: Float, val z: Float, val facing: Float, val pose: String, val duration: Float) {
        val point get() = RoomChoreography.Point(x, z)
    }
    /** A place's own prop: where it stands, where the chick stands by it, and the way back. */
    class Stand(val x: Float, val y: Float, val z: Float, val yaw: Float, val visit: RoomChoreography.Point, val facing: Float,
                val detour: List<RoomChoreography.Point>, val after: Int)
    /** The ground's height on a grid, as SceneKit's own `ground(x, z)` gave it. */
    class Grid(private val minX: Float, private val minZ: Float, private val step: Float, private val columns: Int, private val rows: Int, private val heights: FloatArray) {
        fun height(x: Float, z: Float): Float {
            val column = ((x - minX) / step).coerceIn(0f, columns - 1f)
            val row = ((z - minZ) / step).coerceIn(0f, rows - 1f)
            val c = floor(column).toInt().coerceAtMost(columns - 2)
            val r = floor(row).toInt().coerceAtMost(rows - 2)
            val fx = column - c
            val fz = row - r
            fun at(rr: Int, cc: Int) = heights[rr * columns + cc]
            val near = at(r, c) + (at(r, c + 1) - at(r, c)) * fx
            val far = at(r + 1, c) + (at(r + 1, c + 1) - at(r + 1, c)) * fx
            return near + (far - near) * fz
        }
    }
    class Place(val id: String, val home: RoomChoreography.Point, val homeYaw: Float, val follow: Float, val walkLabel: String,
                val stops: List<Stop>, val prop: Stand, val ground: Grid)
    class Framing(val eye: FloatArray, val look: FloatArray, val fov: Float)
    class PropLook(val label: String, val pose: String)
    class Cart(val at: RoomChoreography.Point, val stand: RoomChoreography.Point, val facing: Float)
    class Plot(val x: Float, val y: Float, val z: Float, val yaw: Float, val plant: FloatArray, val picture: FloatArray, val pictureScale: Float) {
        val at get() = RoomChoreography.Point(x, z)
    }

    val places: Map<String, Place>
    val props: Map<String, PropLook>
    val close: Framing
    val wide: Framing
    val cart: Cart
    val plot: Plot
    val cropHeights: Map<String, Float>

    init {
        check(json.getInt("version") == 1) { "Unknown places format" }
        val all = json.getJSONObject("places")
        places = PLACES.associateWith { id ->
            val place = all.getJSONObject(id)
            val home = place.getJSONArray("home").floats(3)
            val stops = place.getJSONArray("stops").let { list ->
                List(list.length()) { i ->
                    list.getJSONObject(i).let { Stop(it.getString("label"), it.number("x"), it.number("z"), it.number("facing"), it.getString("pose"), it.number("duration")) }
                }
            }
            check(stops.isNotEmpty() && stops[0].pose != "pass") { "$id has no first stop" }
            val prop = place.getJSONObject("prop").let { stand ->
                val visit = stand.getJSONArray("visit").floats(3)
                val detour = stand.getJSONArray("detour").let { list -> List(list.length()) { i -> list.getJSONArray(i).floats(2).let { RoomChoreography.Point(it[0], it[1]) } } }
                Stand(stand.number("x"), stand.number("y"), stand.number("z"), stand.number("yaw"), RoomChoreography.Point(visit[0], visit[1]), visit[2], detour,
                      stand.getInt("after").also { check(it in stops.indices) })
            }
            val ground = place.getJSONObject("ground").let { grid ->
                val columns = grid.getInt("columns")
                val rows = grid.getInt("rows")
                check(columns in 2..512 && rows in 2..512)
                Grid(grid.number("minX"), grid.number("minZ"), grid.number("step").also { check(it > 0f) }, columns, rows, grid.getJSONArray("heights").floats(columns * rows))
            }
            Place(id, RoomChoreography.Point(home[0], home[2]), place.number("homeYaw"), place.number("follow"), place.getString("walkLabel"), stops, prop, ground)
        }
        props = json.getJSONObject("props").let { list -> list.keys().asSequence().associateWith { id -> list.getJSONObject(id).let { PropLook(it.getString("label"), it.getString("pose")) } } }
        fun framing(name: String) = json.getJSONObject(name).let { Framing(it.getJSONArray("eye").floats(3), it.getJSONArray("look").floats(3), it.number("fov")) }
        close = framing("close"); wide = framing("wide")
        cart = json.getJSONObject("cart").let { value ->
            val stand = value.getJSONArray("stand").floats(2)
            Cart(RoomChoreography.Point(value.number("x"), value.number("z")), RoomChoreography.Point(stand[0], stand[1]), value.number("facing"))
        }
        plot = json.getJSONObject("plot").let {
            Plot(it.number("x"), it.number("y"), it.number("z"), it.number("yaw"), it.getJSONArray("plant").floats(3), it.getJSONArray("picture").floats(3), it.number("pictureScale"))
        }
        cropHeights = json.getJSONObject("crops").let { crops -> crops.keys().asSequence().associateWith { crops.getJSONObject(it).number("height") } }
    }

    companion object {
        val PLACES = listOf("street", "farm", "roof", "camp")
        fun JSONObject.number(name: String): Float = getDouble(name).toFloat().also { check(it.isFinite()) { "$name is not a number" } }
        fun JSONArray.floats(count: Int): FloatArray {
            check(length() == count)
            return FloatArray(count) { getDouble(it).toFloat().also { value -> check(value.isFinite()) } }
        }
    }
}
