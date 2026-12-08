package com.minseo.piyakbank.scene

import com.minseo.piyakbank.core.ActivityPlan
import com.minseo.piyakbank.core.RoomActivity
import com.minseo.piyakbank.core.RoomLayout
import com.minseo.piyakbank.core.RoomPoint
import com.minseo.piyakbank.core.RoomVisit
import com.minseo.piyakbank.core.Rooms
import com.minseo.piyakbank.core.Spot
import com.minseo.piyakbank.core.stand
import kotlin.math.*

/**
 * Scene-clock choreography of the three rooms. No timer, work reward clock or Android
 * lifecycle dependency: where the chick goes comes from the core's `ActivityPlan` and the
 * room's layout, and time only moves when a frame is drawn.
 */
internal class RoomChoreography {
    data class Point(val x: Float, val z: Float) {
        fun distance(other: Point) = hypot(other.x - x, other.z - z)
    }
    /** Where the chick sits for a rest: the sofa's cushion or the bedroom's bed. */
    data class Seat(val x: Float, val y: Float, val z: Float)
    data class Visit(
        val activity: String, val point: Point, val facing: Point, val duration: Float,
        val label: String = title(activity), val seat: Seat? = null, val dozes: Boolean = false,
        /** Runs once, after the turn: a spot picked on the home screen opens here. */
        val arrived: (() -> Unit)? = null,
        /** Plays again this many times while the spot is open on screen, until `release`. */
        val waits: Int = 0
    )
    data class Pose(
        var point: Point = HOME, var height: Float = 0f, var angle: Float = 0.18f,
        var gait: Float = 0f, var activity: String = "greet", var progress: Float = 0f,
        var envelope: Float = 0f, var blink: Float = 1f, var seated: Float = 0f,
        /** What the chick is doing, in words. */
        var label: String = title("greet"),
        /** 0…1 while it sleeps on the bed or in the hammock. */
        var asleep: Float = 0f,
        /** Outdoors only: what it holds (a snack, a crop, the roasting stick) and how much is left. */
        var item: String = "", var itemSize: Float = 0f,
        /** Outdoors only: lying on its side in the hammock, in radians. */
        var roll: Float = 0f
    )
    private data class Step(
        val from: Point, val to: Point, val duration: Float, val visit: Visit? = null,
        val label: String = WALK, val stride: Float = .56f,
        /** Getting off a seat: the height the hop down starts from. */
        val drop: Float = 0f
    )
    private var equipment = emptyMap<String, String>()
    private var working = false
    private var resting = false
    private var layout = RoomLayout.standard
    private var steps = emptyList<Step>()
    private var index = 0
    private var elapsed = 0f
    private var clock = 0f
    private var angle = .18f
    private var reacting = false
    private var reactionSequence = 0L
    private var announced = false
    private var waited = 0
    var pose = Pose(); private set

    /** `onBreak`: a paused shift is spent at the room's bed or telescope, if it has one. */
    fun configure(equipped: Map<String, String>, working: Boolean, layout: RoomLayout = RoomLayout.standard, onBreak: Boolean = false) {
        val rests = onBreak && layout.breakVisit != null
        if (equipment == equipped && this.working == working && this.layout == layout && resting == rests && steps.isNotEmpty()) return
        val moved = equipment != equipped || this.layout != layout || steps.isEmpty()
        equipment = equipped.toMap(); this.working = working; this.layout = layout; resting = rests
        reacting = false
        if (moved || pose.seated > .01f) {
            // New furniture starts from a safe grounded waypoint; no resumed
            // furniture pose can retain an old item's seat height.
            pose = Pose(); angle = .18f
            rebuild(HOME, life())
        } else {
            // Only the shift changed: carry on from where the chick stands.
            rebuild(pose.point, life())
        }
    }

    fun react(): Boolean {
        if (reacting || pose.seated > 0.01f) return false
        val point = pose.point
        val here = RoomPoint(point.x.toDouble(), point.z.toDouble())
        val selected = ActivityPlan.reaction(equipment, working, reactionSequence++, here, layout)
        // A greeting stays exactly where the chick stands, not on a point rounded through doubles.
        val visit = selected.visit().let { if (selected.point == here) it.copy(point = point) else it }
        rebuild(point, listOf(visit)); reacting = true
        return true
    }

    /**
     * 갈 곳: trots over, turns to the spot and looks it over while `arrived` opens it; or,
     * after something new was put there, cheers at it. False when the room has no such spot.
     */
    fun go(spot: Spot, admire: Boolean, arrived: () -> Unit): Boolean {
        val stand = layout.stand(spot.kind) ?: return false
        val (start, down) = interrupt()
        val point = stand.first.point()
        val visit = if (admire) {
            // Beside the new piece, turned to the viewer so the joy shows on its face.
            Visit("celebrate", point, Point(point.x + 1.85f, point.z + 5.55f), 3f, "새로 들인 게 마음에 쏙 들어!")
        } else Visit("inspect", point, stand.second.point(), 3.2f, spot.arrival, arrived = arrived)
        // The spot is open on screen after that: the chick stays by it until `release`, a minute at most.
        val waiting = if (admire) emptyList() else listOf(Visit("inspect", point, stand.second.point(), 3.2f, spot.arrival, waits = WAITS))
        rebuild(start, listOf(visit) + waiting, down, spot.walkLabel, hurry = true); reacting = true
        return true
    }

    /** The spot's sheet closed with nothing to do: back to the walk. */
    fun release() {
        if ((steps.getOrNull(index)?.visit?.waits ?: 0) == 0) return
        reacting = false
        rebuild(pose.point, life())
    }

    /** The bed or the telescope picked on the home screen: `seconds` there, as on a break. */
    fun spend(activity: RoomActivity, seconds: Float): Boolean {
        val rest = layout.breakVisit?.takeIf { it.activity == activity } ?: return false
        val (start, down) = interrupt()
        rebuild(start, listOf(rest.visit().copy(duration = seconds)), down, rest.title); reacting = true
        return true
    }

    fun sample(delta: Float): Pose {
        val dt = delta.coerceIn(0f, 0.1f)
        clock += dt; elapsed += dt
        if (steps.isEmpty()) rebuild(HOME, life())
        while (elapsed >= steps[index].duration) {
            elapsed -= steps[index].duration
            val endpoint = steps[index].to
            if (waited < (steps[index].visit?.waits ?: 0)) { waited++; continue }
            index++; announced = false; waited = 0
            if (index >= steps.size) { reacting = false; rebuild(endpoint, life()) }
        }
        val step = steps[index]
        val fraction = (elapsed / step.duration).coerceIn(0f, 1f)
        val result = Pose(point = Point(step.from.x + (step.to.x - step.from.x) * fraction, step.from.z + (step.to.z - step.from.z) * fraction))
        val visit = step.visit
        val targetAngle = if (visit == null) heading(step.from, step.to) else heading(visit.point, visit.facing)
        angle += atan2(sin(targetAngle - angle), cos(targetAngle - angle)) * min(1f, dt * 8f)
        result.angle = angle
        result.progress = elapsed
        result.envelope = min(smooth(elapsed / .5f), smooth((step.duration - elapsed) / .5f))
        if (visit == null) {
            result.activity = "walk"; result.label = step.label
            if (step.drop > 0f) {
                // Off the cushion in one small hop, never straight down through it.
                result.height = step.drop * (1f - smooth(fraction)) + sin(fraction * PI.toFloat()) * .1f
                result.seated = 1f - smooth(fraction)
            } else {
                result.gait = sin(elapsed * PI.toFloat() * 2 / step.stride) * min(smooth(elapsed / .18f), smooth((step.duration - elapsed) / .18f))
            }
        } else {
            result.activity = visit.activity; result.label = visit.label
            val seat = visit.seat
            if (visit.activity == "rest" && seat != null) {
                val seated = min(smooth(elapsed / 1.25f), smooth((step.duration - elapsed) / 1.25f))
                result.seated = seated
                result.point = Point(visit.point.x + (seat.x - visit.point.x) * seated, visit.point.z + (seat.z - visit.point.z) * seated)
                result.height = seat.y * seated + sin(seated * PI.toFloat()) * .1f
                result.angle += atan2(sin(.18f - result.angle), cos(.18f - result.angle)) * seated
                if (visit.dozes) result.asleep = smooth((elapsed - 2.4f) / .8f) * smooth((step.duration - 1.6f - elapsed) / .4f)
            }
            if (visit.arrived != null && !announced && elapsed >= .42f) { announced = true; visit.arrived.invoke() }
        }
        val blinkPhase = (clock + 2.4f) % 4.8f
        result.blink = 1f - .94f * max(0f, 1f - abs(blinkPhase - 2.7f) / .11f)
        if (result.seated > .99f || result.asleep > .5f) result.blink = .15f
        pose = result
        return result
    }

    /** Stops what the chick was doing; from a seat it first hops down to the floor beside it. */
    private fun interrupt(): Pair<Point, List<Step>> {
        val seat = steps.getOrNull(index)?.visit?.takeIf { pose.seated > .01f }
        if (seat != null) return seat.point to listOf(Step(pose.point, seat.point, .6f, drop = pose.height))
        return pose.point to emptyList()
    }

    private fun rebuild(start: Point, visits: List<Visit>, first: List<Step> = emptyList(), label: String = WALK, hurry: Boolean = false) {
        val next = first.toMutableList(); var cursor = start
        visits.forEach { visit ->
            route(cursor, visit.point).forEach { point ->
                val speed = if (hurry) .7f else if (working) .42f else .36f
                next += Step(cursor, point, max(.55f, cursor.distance(point) / speed), label = label, stride = if (hurry) .42f else .56f); cursor = point
            }
            next += Step(cursor, cursor, visit.duration, visit)
        }
        steps = next; index = 0; elapsed = 0f; announced = false; waited = 0
    }

    /** The walk round the room; or, on a break, the bed or the telescope with a stretch now and then. */
    private fun life(): List<Visit> {
        val rest = layout.breakVisit
        if (resting && rest != null) return listOf(rest.visit(), Visit("stretch", rest.point.point(), Point(2f, 6f), 3.5f))
        return ActivityPlan.itinerary(equipment, working, layout).map { it.visit() }
    }

    private fun RoomVisit.visit() = Visit(
        activity.name, point.point(), facing.point(), durationSeconds.toFloat(), title,
        seat = if (activity != RoomActivity.rest) null else if (seat == Rooms.BED_SEAT) BED
        // The sofa's cushion, wherever the layout stands the furniture.
        else Seat(layout.furniture.x.toFloat() - .12f, .49f, layout.furniture.z.toFloat() + .13f),
        dozes = dozes
    )
    private fun RoomPoint.point() = Point(x.toFloat(), z.toFloat())

    companion object {
        val HOME = Point(.15f, .45f)
        /** The bedroom's bed (`shells.bedroom.seats` in scene.json; the asset check holds the two together). */
        val BED = Seat(-1.445f, .5f, -1.25f)
        const val WALK = "우리 방을 산책하는 중"
        const val WAITS = 18
        /** Sideways only along the front aisle, as the core lays it out. */
        fun route(start: Point, end: Point): List<Point> {
            if (start.distance(end) <= .025f) return emptyList()
            if (abs(start.x - end.x) < .025f) return listOf(end)
            val aisle = ActivityPlan.FRONT_AISLE.toFloat()
            var cursor = start
            return listOf(Point(start.x, aisle), Point(end.x, aisle), end).filter { next ->
                if (cursor.distance(next) > .025f) { cursor = next; true } else false
            }
        }
        fun heading(from: Point, to: Point) = atan2(to.x - from.x, to.z - from.z)
        fun smooth(value: Float): Float { val v = value.coerceIn(0f, 1f); return v * v * (3 - 2 * v) }
        fun title(activity: String) = if (activity == "walk") WALK else RoomActivity.entries.firstOrNull { it.name == activity }?.title ?: RoomActivity.greet.title
    }
}
