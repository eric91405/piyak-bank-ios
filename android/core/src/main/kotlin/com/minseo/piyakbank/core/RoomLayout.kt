package com.minseo.piyakbank.core

import kotlin.math.abs
import kotlin.math.hypot

/** The little room has a clear front aisle. Every walk uses it rather than crossing furniture. */
data class RoomPoint(val x: Double, val z: Double) {
    fun distance(other: RoomPoint): Double = hypot(other.x - x, other.z - z)
}

@Suppress("EnumEntryName")
enum class RoomActivity(val title: String) {
    greet("반가워! 오늘도 함께해"), celebrate("같이 놀아 주니 신나!"), lookAround("우리 방을 산책하는 중"),
    stretch("쭉쭉, 기지개 켜는 중"), water("초록 친구에게 물 주는 중"), read("좋아하는 책을 읽는 중"),
    work("책상에서 꼼지락꼼지락"), piano("작은 연주회를 여는 중"), rest("소파에서 잠깐 쉬는 중"),
    watch("재미있는 장면을 구경하는 중"), pet("강아지 친구를 쓰다듬는 중"), play("장난감을 가지고 노는 중"),
    inspect("새로운 소품을 살펴보는 중"), tidy("내 물건을 가지런히 정리하는 중"),
    // The attic's telescope.
    stargaze("망원경으로 하늘을 보는 중"),
}

data class RoomVisit(
    val activity: RoomActivity,
    val point: RoomPoint,
    val facing: RoomPoint,
    val durationSeconds: Double,
    /** For rest: what the chick sits on (the sofa unless set; the bed in the bedroom). */
    val seat: String? = null,
    /** Shown instead of the activity's own line. */
    val label: String? = null,
    /** Falls asleep once the eyes close (the bedroom's nap). */
    val dozes: Boolean = false,
) {
    val title: String get() = label ?: activity.title
}

/**
 * Where a room's big furniture, floor prop and wall decoration stand, and where the chick
 * stands to use them. Every room keeps the same floor, walls and front aisle, so the walk
 * never changes; a layout only moves the objects and their stops.
 */
data class RoomLayout(
    /** The room this layout belongs to: room, bedroom or attic. */
    val room: String,
    val id: String,
    val title: String,
    val summary: String,
    val furniture: Anchor,
    val prop: Anchor,
    val wall: WallSpot,
    /** Where the chick stands to look at the wall, clear of everything else. */
    val wallVisit: RoomPoint,
    /** Visits to what is built into the room (the bed, the telescope). Only when not working. */
    val extras: List<RoomVisit> = emptyList(),
    /** What the chick does with a paused shift, if the room has something for it. */
    val breakVisit: RoomVisit? = null,
    /** Built-in pieces the walk must keep clear of. */
    val fixtures: List<Fixture> = emptyList(),
) {
    /** An object on the floor and the floor point the chick uses it from, facing the object. */
    data class Anchor(val x: Double, val z: Double, val visit: RoomPoint) {
        val point: RoomPoint get() = RoomPoint(x, z)
    }
    /** A wall decoration's centre. `yaw` turns it to face into the room (0 on the back wall). */
    data class WallSpot(val x: Double, val y: Double, val z: Double, val yaw: Double = 0.0)
    /** Centre and half size on the floor. */
    data class Fixture(val x: Double, val z: Double, val halfX: Double, val halfZ: Double)

    companion object {
        /** The classic room, exactly as it was before layouts existed. */
        val standard: RoomLayout get() = Rooms.layouts("room")[0]
    }
}

object Rooms {
    val rooms: List<String> = listOf("room", "bedroom", "attic")

    fun layouts(room: String): List<RoomLayout> = when (room) {
        "bedroom" -> bedroom
        "attic" -> attic
        else -> living
    }

    /** The chosen layout of a room, or its first one. `stored` is `room=window;bedroom=center`. */
    fun layout(room: String, stored: String): RoomLayout {
        val options = layouts(room)
        val id = choices(stored)[room]
        return options.firstOrNull { it.id == id } ?: options[0]
    }

    /** The stored value after choosing `layout` for `room`; other rooms keep their choice. */
    fun storing(layout: String, room: String, stored: String): String {
        val all = choices(stored).toSortedMap()
        all[room] = layout
        return all.entries.joinToString(";") { "${it.key}=${it.value}" }
    }

    private fun choices(stored: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        stored.split(';').forEach { pair ->
            val index = pair.indexOf('=')
            if (index > 0 && index < pair.length - 1) result[pair.substring(0, index)] = pair.substring(index + 1)
        }
        return result
    }

    private fun anchor(x: Double, z: Double, visitX: Double, visitZ: Double) =
        RoomLayout.Anchor(x, z, RoomPoint(visitX, visitZ))

    /** 우리 방: the window is on the back wall to the right, the door on the left wall. */
    private val living = listOf(
        RoomLayout("room", "corner", "왼쪽 구석", "큰 가구는 왼쪽 구석, 소품은 오른쪽 앞",
            anchor(-1.45, -0.9, -1.28, 0.16), anchor(1.65, 0.5, 0.83, 0.73),
            RoomLayout.WallSpot(-0.45, 1.92, -1.76), RoomPoint(-0.3, -0.2)),
        RoomLayout("room", "window", "창가", "큰 가구는 창문 아래, 소품은 왼쪽 앞",
            anchor(1.25, -0.95, 1.08, 0.14), anchor(-1.55, 0.45, -0.73, 0.68),
            RoomLayout.WallSpot(-1.3, 1.75, -1.76), RoomPoint(-0.75, -0.45)),
        RoomLayout("room", "center", "벽 가운데", "큰 가구는 뒷벽 가운데, 벽 장식은 왼쪽 벽",
            anchor(-0.45, -0.95, -0.28, 0.14), anchor(1.65, 0.5, 0.83, 0.73),
            RoomLayout.WallSpot(-2.24, 1.75, -0.6, Math.PI / 2), RoomPoint(-1.55, -0.35)),
    )

    /** 침실: a bed against the back wall on the left, its window on the left wall above it. */
    const val BED_SEAT = "interaction.bed"
    val bed = RoomLayout.Fixture(-1.475, -1.025, 0.725, 0.825)
    private val bedside = RoomPoint(-0.3, -0.05)
    private val bedFacing = RoomPoint(-1.45, -1.2)
    private val bedVisits = listOf(RoomVisit(RoomActivity.rest, bedside, bedFacing, 8.0,
        seat = BED_SEAT, label = "침대에 폭 앉아 쉬는 중"))
    private val bedNap = RoomVisit(RoomActivity.rest, bedside, bedFacing, 40.0,
        seat = BED_SEAT, label = "침대에서 새근새근 낮잠 자는 중", dozes = true)
    private val bedroom = listOf(
        RoomLayout("bedroom", "right", "오른쪽 벽", "큰 가구는 오른쪽 벽, 소품은 왼쪽 앞, 벽 장식은 침대 위",
            anchor(1.2, -0.95, 1.03, 0.12), anchor(-1.5, 0.75, -0.68, 0.98),
            RoomLayout.WallSpot(-1.45, 1.85, -1.76), RoomPoint(-0.25, 0.1),
            extras = bedVisits, breakVisit = bedNap, fixtures = listOf(bed)),
        RoomLayout("bedroom", "center", "침대 옆", "큰 가구는 침대 바로 옆, 소품은 오른쪽 앞",
            anchor(0.3, -0.95, 0.47, 0.12), anchor(1.65, 0.5, 0.83, 0.73),
            RoomLayout.WallSpot(1.35, 1.85, -1.76), RoomPoint(0.15, 0.1),
            extras = bedVisits, breakVisit = bedNap, fixtures = listOf(bed)),
    )

    /**
     * 다락방: the roof slopes down to a low wall on the left; a round window and a telescope
     * on the right. Tall furniture stands where the ceiling is high enough.
     * The ceiling's height over a point of the floor, up from the low wall's top to the ridge.
     */
    fun atticCeiling(x: Double): Double = 1.15 + (x + 2.33) * 0.75
    const val ATTIC_RIDGE = 0.5
    /** The round window on the gable, right of the ridge: centre on the wall and radius. */
    const val ATTIC_WINDOW_X = 1.9
    const val ATTIC_WINDOW_Y = 1.3
    const val ATTIC_WINDOW_RADIUS = 0.38
    /** The telescope's tripod. Its tube runs along the back wall up to the round window. */
    val telescopeStand = RoomPoint(1.1, -1.3)
    val telescope = RoomLayout.Fixture(1.1, -1.365, 0.225, 0.195)
    val boxes = RoomLayout.Fixture(-1.85, -1.45, 0.4, 0.4)
    private val eyepiece = RoomPoint(0.48, -0.9)
    private val skyward = RoomPoint(ATTIC_WINDOW_X, -1.82)
    private val telescopeVisits = listOf(RoomVisit(RoomActivity.stargaze, eyepiece, skyward, 7.0))
    private val stargazing = RoomVisit(RoomActivity.stargaze, eyepiece, skyward, 20.0, label = "망원경으로 별을 세는 중")
    private val attic = listOf(
        RoomLayout("attic", "hatch", "다락 문 옆", "소품은 다락 문 옆 앞쪽, 큰 가구는 천장이 높은 곳",
            anchor(-0.6, -0.95, -0.43, 0.12), anchor(-1.3, 0.55, -0.45, 0.7),
            RoomLayout.WallSpot(0.3, 2.05, -1.76), RoomPoint(0.45, -0.45),
            extras = telescopeVisits, breakVisit = stargazing, fixtures = listOf(telescope, boxes)),
        RoomLayout("attic", "nook", "낮은 지붕 아래", "소품은 낮은 지붕 아래 상자 옆",
            anchor(-0.6, -0.95, -0.43, 0.12), anchor(-1.6, -0.1, -0.8, 0.1),
            RoomLayout.WallSpot(0.3, 2.05, -1.76), RoomPoint(0.45, -0.45),
            extras = telescopeVisits, breakVisit = stargazing, fixtures = listOf(telescope, boxes)),
    )
}

object ActivityPlan {
    val home = RoomPoint(0.15, 0.45)
    const val FRONT_AISLE = 1.12
    private val outward = RoomPoint(2.0, 6.0)

    fun itinerary(equipped: Map<String, String>, working: Boolean,
                  layout: RoomLayout = RoomLayout.standard): List<RoomVisit> = buildList {
        add(RoomVisit(RoomActivity.greet, home, outward, 4.0))
        val prop = equipped["floorProp"]?.let { id ->
            val activity = when (id) {
                "floorProp.plant", "floorProp.cactus" -> RoomActivity.water
                "floorProp.books" -> RoomActivity.read
                "floorProp.puppy" -> RoomActivity.pet
                "floorProp.balloons", "floorProp.toybox" -> RoomActivity.play
                "floorProp.coin_pile" -> RoomActivity.tidy
                else -> RoomActivity.inspect
            }
            RoomVisit(activity, layout.prop.visit, layout.prop.point, 7.0)
        }
        val furniture = equipped["bigFurniture"]?.let { id ->
            val activity = when (id) {
                "bigFurniture.sofa" -> RoomActivity.rest
                "bigFurniture.piano" -> RoomActivity.piano
                "bigFurniture.desk" -> if (working) RoomActivity.work else RoomActivity.read
                "bigFurniture.bookshelf", "bigFurniture.shelf" -> RoomActivity.read
                "bigFurniture.tv" -> RoomActivity.watch
                else -> RoomActivity.tidy
            }
            RoomVisit(activity, layout.furniture.visit, layout.furniture.point, 9.0)
        }
        // While working, spend the first longer visit at the desk; otherwise greet the pet/plant first.
        if (working && furniture != null) add(furniture)
        if (prop != null) add(prop)
        add(RoomVisit(RoomActivity.lookAround, RoomPoint(-0.45, 1.12), RoomPoint(-2.0, 2.0), 3.0))
        if (!working && furniture != null) add(furniture)
        // The room's own bed or telescope, between shifts.
        if (!working) addAll(layout.extras)
        add(RoomVisit(RoomActivity.stretch, RoomPoint(0.05, 0.66), outward, 5.0))
        add(RoomVisit(RoomActivity.lookAround, RoomPoint(0.58, 1.12), RoomPoint(2.0, -1.0), 3.0))
    }

    /**
     * Touches cycle deterministically, so quick repeat taps never start random competing
     * actions. Greetings stay on the current safe floor waypoint; equipped-object visits
     * reuse the same contact points as the normal walk.
     */
    fun reaction(equipped: Map<String, String>, working: Boolean, sequence: Long, at: RoomPoint,
                 layout: RoomLayout = RoomLayout.standard): RoomVisit {
        val choices = listOf(RoomVisit(RoomActivity.greet, at, outward, 2.4),
            RoomVisit(RoomActivity.celebrate, at, outward, 2.8)) +
            itinerary(equipped, working, layout)
                .filter { it.activity !in listOf(RoomActivity.greet, RoomActivity.lookAround, RoomActivity.stretch) }
                .map { it.copy(durationSeconds = if (it.activity == RoomActivity.rest) 6.0 else 5.0) }
        return choices[Math.floorMod(sequence, choices.size.toLong()).toInt()]
    }

    fun route(from: RoomPoint, to: RoomPoint): List<RoomPoint> {
        if (from.distance(to) <= 0.025) return emptyList()
        if (abs(from.x - to.x) < 0.025) return listOf(to)
        // Travel sideways only in front of both furniture and the floor prop.
        var cursor = from
        return listOf(RoomPoint(from.x, FRONT_AISLE), RoomPoint(to.x, FRONT_AISLE), to).filter { point ->
            if (cursor.distance(point) > 0.025) { cursor = point; true } else false
        }
    }
}
