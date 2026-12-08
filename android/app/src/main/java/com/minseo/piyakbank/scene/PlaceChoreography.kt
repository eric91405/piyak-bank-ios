package com.minseo.piyakbank.scene

import com.minseo.piyakbank.core.Crop
import com.minseo.piyakbank.core.Snack
import com.minseo.piyakbank.core.Spot
import com.minseo.piyakbank.core.Spots
import kotlin.math.*

private typealias Point = RoomChoreography.Point

/**
 * The chick's walk in an outdoor place, on the scene clock like the rooms': the place's own
 * stops in a loop, the way round what stands in the road, a spot picked on the home screen
 * (갈 곳), and what it does there (a snack, the plot, the fire, the hammock…). The numbers are
 * the SceneKit original's (`PiyakOutdoorBehavior`); the stops come from the exported map.
 */
internal class PlaceChoreography(private val map: PlaceMap, val place: PlaceMap.Place) {
    sealed interface Action {
        data class Eat(val snack: Snack) : Action
        data class Plant(val crop: Crop) : Action
        data class Harvest(val crop: Crop) : Action
        data object Roast : Action
        data object Sniff : Action
        data object Bubbles : Action
        data object Hammock : Action
    }
    /** What grows in the farm's plot: the crop and its stage (0 seed … 3 ready). */
    data class Growing(val crop: String, val name: String, val stage: Int)

    private class Step(
        val from: Point, val to: Point, val duration: Float, val activity: String, val label: String,
        val facing: Float? = null, val stride: Float = .56f,
        /** A pose in several parts keeps one clock: this part starts at `offset` of `total`. */
        val offset: Float = 0f, val total: Float = duration,
        val event: (() -> Unit)? = null, val eventAt: Float = 0f,
        val item: String = "",
        /** Plays again this many times: the break's roasting never ends, a spot's wait does. */
        val repeats: Int = 0, val waits: Boolean = false,
        /** Off the ground: the hop into the hammock and back. */
        val fromHeight: Float? = null, val toHeight: Float? = null
    )

    private var working = false
    private var resting = false
    private var prop: String? = null
    private var growing: Growing? = null
    private var started = false
    private var steps = emptyList<Step>()
    private var index = 0
    private var elapsed = 0f
    private var clock = 0f
    private var angle = place.homeYaw
    private var reacting = false
    private var reactionSequence = 0L
    private var fired = false
    private var repeated = 0
    var pose = RoomChoreography.Pose(point = place.home, height = place.ground.height(place.home.x, place.home.z) + LIFT,
                                     angle = place.homeYaw, label = place.stops[0].label)
        private set
    /** In the hammock, or on the way in or out: the camera comes round to its open side. */
    var napping = false; private set

    /** `onBreak`: a paused shift at the camp is spent by the fire with a marshmallow. */
    fun configure(working: Boolean, onBreak: Boolean, prop: String?, growing: Growing?) {
        val rests = onBreak && place.id == "camp"
        val changed = !started || this.working != working || resting != rests || this.prop != prop || (this.growing == null) != (growing == null)
        this.growing = growing
        if (!changed) return
        this.working = working; resting = rests; this.prop = prop; started = true
        // Something in flight ends in the new walk by itself.
        if (!reacting) start(routine(here()))
    }

    /** A tap: a wave, then a cheer, in turn, right where the chick stands. */
    fun react(): Boolean {
        if (reacting || napping) return false
        val greet = reactionSequence++ % 2 == 0L
        val at = here()
        act(listOf(pose(at, if (greet) "greet" else "cheer", if (greet) "반가워! 같이 산책하자" else "같이 놀아 주니 신나!", if (greet) 2.4f else 2.8f, towardCamera(at))), at)
        return true
    }

    fun perform(action: Action): Boolean = when (action) {
        is Action.Eat -> eat(action.snack)
        is Action.Plant -> tend(action.crop, harvesting = false)
        is Action.Harvest -> tend(action.crop, harvesting = true)
        Action.Roast -> if (place.id != "camp") false else { act(fireside(here(), loop = false), FIRE_SEAT); true }
        Action.Sniff -> sniff()
        Action.Bubbles -> bubbles()
        Action.Hammock -> hammock()
    }

    /** The roof's photo: turns to the camera and holds a pose; `moment` is when the picture is taken. */
    fun photo(style: Int, moment: () -> Unit): Boolean {
        val at = here()
        val facing = towardCamera(at)
        val name = "photo${style.mod(3)}"
        act(listOf(pose(at, name, "찰칵! 사진 찍는 중", .9f, facing, total = 2.4f),
                   pose(at, name, "찰칵! 사진 찍는 중", 1.5f, facing, offset = .9f, total = 2.4f, event = moment)), at)
        return true
    }

    /**
     * 갈 곳: trots over (round the snack cart on the street), turns to the spot and looks it over
     * while `arrived` opens it; or, after something new, cheers. False when the place has no such spot.
     */
    fun go(spot: Spot, admire: Boolean, arrived: () -> Unit): Boolean {
        val stand = stand(spot.kind) ?: return false
        // New clothes are shown off right away, wherever the chick stands.
        val showsOff = admire && spot.kind == Spot.Kind.outfitShop
        var cursor = here()
        val next = mutableListOf<Step>()
        if (!showsOff) (stand.third + stand.first).forEach { stop ->
            val around = if (place.id == "street") cartDetour(cursor, stop) else emptyList()
            (around + stop).forEach { point -> next += path(cursor, point, spot.walkLabel, hurry = true); cursor = point }
        }
        if (admire) next += pose(cursor, "cheer", if (spot.kind == Spot.Kind.outfitShop) "새 옷 어때? 잘 어울려?" else "새로 놓은 게 마음에 쏙 들어!", 3f, .3f)
        else {
            val looking = if (spot.kind == Spot.Kind.photo) "greet" else "inspect"
            next += pose(cursor, looking, spot.arrival, 3.2f, stand.second, event = arrived, eventAt = TURN)
            // The spot is open on screen now: the chick stays by it until `release`, a minute at most.
            next += Step(cursor, cursor, 3.2f, looking, spot.arrival, stand.second, repeats = WAITS, waits = true)
        }
        act(next, cursor)
        return true
    }

    /** The spot's sheet closed with nothing to do: back to the walk. */
    fun release() {
        if (steps.getOrNull(index)?.waits != true) return
        reacting = false
        start(routine(here()))
    }

    fun sample(delta: Float): RoomChoreography.Pose {
        val dt = delta.coerceIn(0f, .1f)
        clock += dt; elapsed += dt
        if (steps.isEmpty()) start(routine(here()))
        while (elapsed >= steps[index].duration) {
            val done = steps[index]
            fire(done)
            elapsed -= done.duration; fired = false
            if (repeated < done.repeats) { repeated++; continue }
            index++; repeated = 0
            if (index >= steps.size) { reacting = false; start(routine(done.to), keep = elapsed) }
        }
        val step = steps[index]
        if (elapsed >= step.eventAt) fire(step)
        val fraction = (elapsed / step.duration).coerceIn(0f, 1f)
        val t = step.offset + elapsed
        val x = step.from.x + (step.to.x - step.from.x) * fraction
        val z = step.from.z + (step.to.z - step.from.z) * fraction
        val result = RoomChoreography.Pose(point = Point(x, z), height = place.ground.height(x, z) + LIFT)
        result.activity = step.activity; result.label = step.label; result.progress = t
        result.envelope = min(RoomChoreography.smooth(t / .5f), RoomChoreography.smooth((step.total - t) / .5f))
        var target = step.facing ?: if (step.activity == "walk") RoomChoreography.heading(step.from, step.to) else angle
        napping = step.fromHeight != null
        when (step.activity) {
            "walk" -> result.gait = sin(elapsed * PI.toFloat() * 2 / step.stride) *
                min(RoomChoreography.smooth(elapsed / .2f), RoomChoreography.smooth((step.duration - elapsed) / .2f))
            "rest" -> result.seated = min(RoomChoreography.smooth(t / 1.25f), RoomChoreography.smooth((step.total - t) / 1.25f))
            "sit" -> result.seated = RoomChoreography.smooth(fraction)
            "rise" -> result.seated = 1f - RoomChoreography.smooth(fraction)
            "roast" -> {
                result.seated = 1f
                result.item = step.item
                result.itemSize = min(RoomChoreography.smooth(t / .6f), RoomChoreography.smooth((5.65f - t) / .45f))
                // Turns to the camera to chew, and back to the fire for the next one.
                val face = min(RoomChoreography.smooth((t - 5.3f) / .5f), RoomChoreography.smooth((ROAST_CYCLE - .1f - t) / .55f))
                target = FIRE_FACING + turn(FIRE_FACING, towardCamera(FIRE_SEAT)) * .9f * face
            }
            "eat" -> {
                val eaten = BITES.count { t >= it }
                val appear = RoomChoreography.smooth((t - .1f) / .35f)
                result.item = step.item
                result.itemSize = appear * (1f + .3f * sin(appear * PI.toFloat())) * floatArrayOf(1f, .72f, .45f, 0f)[eaten] * 1.6f
            }
            "drink" -> {
                val appear = RoomChoreography.smooth((t - .1f) / .35f)
                result.item = step.item
                result.itemSize = appear * (1f + .3f * sin(appear * PI.toFloat())) * (1f - RoomChoreography.smooth((t - (step.total - 1.3f)) / .4f)) * 1.6f
            }
            "show" -> { result.item = step.item; result.itemSize = 1.4f * RoomChoreography.smooth(t / .3f) }
            "hop", "hammock" -> {
                val low = step.fromHeight ?: result.height
                val high = step.toHeight ?: result.height
                val eased = RoomChoreography.smooth(fraction)
                result.point = Point(step.from.x + (step.to.x - step.from.x) * eased, step.from.z + (step.to.z - step.from.z) * eased)
                if (step.activity == "hop") {
                    result.height = low + (high - low) * eased + sin(fraction * PI.toFloat()) * .55f
                } else {
                    // Lies down along the hammock once it has landed, rocking a little.
                    val settled = min(RoomChoreography.smooth(t), RoomChoreography.smooth((step.total - t) / .8f))
                    result.height = high
                    result.roll = (HAMMOCK_ROLL - sin(t * 1.7f) * .045f) * settled
                    result.seated = settled
                    result.asleep = RoomChoreography.smooth((t - 1.4f) / .5f) * RoomChoreography.smooth((step.total - 1f - t) / .4f)
                }
            }
        }
        angle += turn(angle, target) * min(1f, dt * 8f)
        result.angle = angle
        val blinkPhase = (clock + 2.4f) % 4.8f
        result.blink = 1f - .94f * max(0f, 1f - abs(blinkPhase - 2.7f) / .11f)
        if (result.asleep > .5f || (step.activity == "rest" && result.seated > .99f)) result.blink = .15f
        pose = result
        return result
    }

    // MARK: - What the chick does at a spot

    private fun eat(snack: Snack): Boolean {
        val at = here()
        val next = mutableListOf<Step>()
        var end = at
        if (snack.isDrink) {
            if (place.id == "street" && at.distance(VENDING_STAND) < .6f) {
                next += pose(at, "press", "자판기 버튼 꾹!", .9f, VENDING_FACING)
                next += walk(at, VENDING_SIP, "${snack.name} 들고 나오는 중")
                end = VENDING_SIP
            }
            next += pose(end, "drink", snack.line, DRINK, towardCamera(end), item = "snack:${snack.id}")
        } else next += pose(at, "eat", snack.line, EAT, towardCamera(at), item = "snack:${snack.id}")
        act(next, end)
        return true
    }

    /** Plants (sows, then waters) or picks the crop at the plot. */
    private fun tend(crop: Crop, harvesting: Boolean): Boolean {
        if (place.id != "farm") return false
        val stand = plotStand
        val next = path(here(), stand).toMutableList()
        if (harvesting) {
            next += pose(stand, "pull", "${crop.name} 수확하는 중", 1.7f, PLOT_FACING)
            next += pose(stand, "show", crop.line, SHOW, towardCamera(stand), item = "crop:${crop.id}")
        } else {
            next += pose(stand, "sow", "${crop.name} 씨앗 심는 중", 1.4f, PLOT_FACING)
            next += pose(stand, "water", "${crop.name}${Spots.josa(crop.name, "을", "를")} 심고 물 주는 중", 4.2f, PLOT_FACING)
        }
        act(next, stand)
        return true
    }

    /** Leans in to the flowers for a long sniff, then: "에… 에취!" */
    private fun sniff(): Boolean {
        if (place.id != "farm") return false
        val next = path(here(), FLOWER_STAND).toMutableList()
        next += pose(FLOWER_STAND, "sniff", "킁킁, 꽃향기 맡는 중", 2.8f, FLOWER_FACING, total = 5.8f)
        next += pose(FLOWER_STAND, "sniff", "에… 에취!", 1f, FLOWER_FACING, offset = 2.8f, total = 5.8f)
        next += pose(FLOWER_STAND, "sniff", "헤헤, 꽃가루가 간지러웠어", 2f, FLOWER_FACING, offset = 3.8f, total = 5.8f)
        act(next, FLOWER_STAND)
        return true
    }

    private fun bubbles(): Boolean {
        if (place.id != "roof") return false
        val next = path(here(), BUBBLE_STAND).toMutableList()
        next += pose(BUBBLE_STAND, "bubbles", "후~ 비눗방울 부는 중", 4f, BUBBLE_FACING, total = BUBBLES)
        next += pose(BUBBLE_STAND, "bubbles", "와, 비눗방울이 하늘로 날아가!", BUBBLES - 4f, BUBBLE_FACING, offset = 4f, total = BUBBLES)
        act(next, BUBBLE_STAND)
        return true
    }

    private fun hammock(): Boolean {
        if (place.id != "camp") return false
        val ground = place.ground.height(HAMMOCK_STAND.x, HAMMOCK_STAND.z) + LIFT
        val seat = Point(HAMMOCK_SEAT[0], HAMMOCK_SEAT[2])
        val height = HAMMOCK_SEAT[1]
        val next = path(here(), HAMMOCK_STAND).toMutableList()
        next += Step(HAMMOCK_STAND, seat, .85f, "hop", "해먹으로 폴짝!", HAMMOCK_OUT, fromHeight = ground, toHeight = height)
        next += Step(seat, seat, HAMMOCK_NAP, "hammock", "해먹에서 흔들흔들 낮잠 자는 중", HAMMOCK_OUT, fromHeight = height, toHeight = height)
        next += Step(seat, HAMMOCK_STAND, .7f, "hop", "해먹에서 흔들흔들 낮잠 자는 중", HAMMOCK_OUT, fromHeight = height, toHeight = ground)
        next += pose(HAMMOCK_STAND, "stretch", "아함, 잘 잤다!", 2.6f, HAMMOCK_OUT)
        act(next, HAMMOCK_STAND)
        return true
    }

    /** Walks to the seat, sits, and roasts: once, or for the whole break. */
    private fun fireside(start: Point, loop: Boolean): List<Step> {
        val label = if (loop) "쉬는 동안 모닥불에 마시멜로 굽는 중" else "모닥불에 마시멜로 굽는 중"
        val next = path(start, FIRE_SEAT).toMutableList()
        next += pose(FIRE_SEAT, "sit", label, .8f, FIRE_FACING)
        next += Step(FIRE_SEAT, FIRE_SEAT, ROAST_CYCLE, "roast", label, FIRE_FACING, item = "stick", repeats = if (loop) Int.MAX_VALUE else 0)
        if (!loop) next += pose(FIRE_SEAT, "rise", label, .7f, FIRE_FACING)
        return next
    }

    // MARK: - The walk

    /** The place's stops, with its own prop's when one stands there. */
    private fun spots(): List<PlaceMap.Stop> {
        val look = prop?.let(map.props::get) ?: return place.stops
        val stand = place.prop
        val visit = PlaceMap.Stop(look.label, stand.visit.x, stand.visit.z, stand.facing, look.pose, PROP_VISIT)
        // Waypoints after the visit, to walk back round things in the way.
        val back = stand.detour.map { PlaceMap.Stop("", it.x, it.z, 0f, "pass", 0f) }
        return place.stops.take(stand.after + 1) + visit + back + place.stops.drop(stand.after + 1)
    }

    private fun routine(start: Point): List<Step> {
        // A break at the camp is spent by the fire with a marshmallow, until work resumes.
        if (resting) return fireside(start, loop = true)
        val spots = spots()
        // Waypoints are never a resting place: resume at the real stop nearest to the chick.
        val nearest = spots.indices.filter { spots[it].pose != "pass" }.minByOrNull { spots[it].point.distance(start) } ?: 0
        val ordered = spots.drop(nearest) + spots.take(nearest)
        val stops: MutableList<PlaceMap.Stop?> = ordered.toMutableList()
        val farm = place.id == "farm"
        // With a crop in the plot, the walk looks in on it right after the greeting.
        if (farm && growing != null) {
            val greeting = ordered.indexOfFirst { it.x == spots[0].x && it.z == spots[0].z }
            if (greeting >= 0) stops.add(greeting + 1, null)
        }
        // The farm's own walk knows nothing of the plot, so it goes round it.
        fun leg(from: Point, to: Point) = if (farm) path(from, to) else walk(from, to)
        val next = mutableListOf<Step>()
        var cursor = ordered[0].point
        next += leg(start, cursor)
        stops.forEach { stop ->
            val target = stop?.point ?: plotStand
            next += leg(cursor, target)
            if (stop == null) next += plotVisit()
            else if (stop.pose != "pass") next += pose(target, stop.pose, stop.label, stop.duration, stop.facing)
            cursor = target
        }
        next += leg(cursor, ordered[0].point)
        return next
    }

    private fun plotVisit(): Step {
        val garden = growing
        val label = if (garden == null) "빈 텃밭을 둘러보는 중" else when {
            garden.stage < 1 -> "${garden.name} 씨앗이 싹 트길 기다리는 중"
            garden.stage == 1 -> "${garden.name} 새싹에 물 주는 중"
            garden.stage == 2 -> "${garden.name}${Spots.josa(garden.name, "이", "가")} 얼마나 컸나 보는 중"
            else -> "${garden.name}${Spots.josa(garden.name, "이", "가")} 다 자랐어! 수확해 줘"
        }
        val stage = garden?.stage ?: 0
        return pose(plotStand, if (stage >= 3) "cheer" else if (stage >= 2) "inspect" else "water", label, 5f, PLOT_FACING)
    }

    private fun walk(from: Point, to: Point, label: String = place.walkLabel, hurry: Boolean = false): List<Step> {
        val distance = from.distance(to)
        if (distance <= .03f) return emptyList()
        return listOf(Step(from, to, max(.8f, distance / if (hurry) 1.9f else if (working) 1.05f else .9f), "walk", label, stride = if (hurry) .4f else .56f))
    }

    /** A walk that keeps clear of the camp's fire and the farm's plot. */
    private fun path(from: Point, to: Point, label: String = place.walkLabel, hurry: Boolean = false): List<Step> {
        var cursor = from
        return waypoints(from, to).flatMap { point -> walk(cursor, point, label, hurry).also { cursor = point } }
    }

    fun waypoints(from: Point, to: Point): List<Point> {
        val points = mutableListOf<Point>()
        val plot = map.plot.at
        if (place.id == "camp" && distance(FIRE, from, to) < 1.7f) points += FIRE_WAYPOINT
        else if (place.id == "farm" && crosses(from, to, plot, PLOT_CLEARANCE)) {
            // Round the plot's front corners, on the camera side.
            val left = Point(plot.x - PLOT_CLEARANCE.x, plot.z + PLOT_CLEARANCE.z)
            val right = Point(plot.x + PLOT_CLEARANCE.x, plot.z + PLOT_CLEARANCE.z)
            if (from.x < plot.x) { points += left; if (to.x > plot.x) points += right }
            else { points += right; if (to.x < plot.x) points += left }
        }
        points += to
        return points
    }

    /** Round the snack cart's right side, the open road, for a walk that would cross it. */
    fun cartDetour(from: Point, to: Point): List<Point> {
        val at = map.cart.at
        if (!crosses(from, to, at, CART_CLEARANCE)) return emptyList()
        fun corner(p: Point) = if (p.z > at.z + CART_CLEARANCE.z) Point(at.x + CART_CLEARANCE.x, at.z + CART_CLEARANCE.z)
            else if (p.z < at.z - CART_CLEARANCE.z) Point(at.x + CART_CLEARANCE.x, at.z - CART_CLEARANCE.z) else null
        val points = mutableListOf<Point>()
        listOfNotNull(corner(from), corner(to)).forEach { if (points.lastOrNull() != it) points += it }
        return points
    }

    /** Where the chick stands at a spot, what it faces there, and the way to it. */
    fun stand(kind: Spot.Kind): Triple<Point, Float, List<Point>>? = when (place.id to kind) {
        "street" to Spot.Kind.snackStall -> Triple(map.cart.stand, map.cart.facing, emptyList())
        "street" to Spot.Kind.outfitShop -> Triple(OUTFIT_STAND, -1.25f, emptyList())
        "street" to Spot.Kind.vending -> Triple(VENDING_STAND, VENDING_FACING, emptyList())
        "farm" to Spot.Kind.garden -> Triple(plotStand, PLOT_FACING, emptyList())
        "farm" to Spot.Kind.flowers -> Triple(FLOWER_STAND, FLOWER_FACING, emptyList())
        "roof" to Spot.Kind.photo -> Triple(PHOTO_STAND, .3f, emptyList())
        "roof" to Spot.Kind.bubbles -> Triple(BUBBLE_STAND, BUBBLE_FACING, emptyList())
        "camp" to Spot.Kind.campfire -> Triple(FIRE_SEAT, FIRE_FACING, emptyList())
        "camp" to Spot.Kind.hammock -> Triple(HAMMOCK_STAND, HAMMOCK_OUT + PI.toFloat(), emptyList())
        else -> if (kind == Spot.Kind.placeProp) Triple(place.prop.visit, place.prop.facing, place.prop.detour.reversed()) else null
    }

    private val plotStand get() = Point(map.plot.x - 1.55f, map.plot.z)

    // MARK: - Steps

    private fun pose(at: Point, activity: String, label: String, duration: Float, facing: Float?, offset: Float = 0f,
                     total: Float = duration, item: String = "", event: (() -> Unit)? = null, eventAt: Float = 0f) =
        Step(at, at, duration, activity, label, facing, offset = offset, total = total, event = event, eventAt = eventAt, item = item)

    /** Takes the walk over for something asked for; a beat afterwards, the walk comes back. */
    private fun act(next: List<Step>, end: Point) {
        start(next + Step(end, end, .6f, "idle", next.lastOrNull()?.label ?: place.walkLabel))
        reacting = true
    }

    private fun start(next: List<Step>, keep: Float = 0f) { steps = next; index = 0; elapsed = keep; fired = false; repeated = 0; napping = false }
    private fun fire(step: Step) { if (!fired) { fired = true; step.event?.invoke() } }
    /** On the ground: out of the hammock it is the spot beside it. */
    private fun here(): Point = if (napping) HAMMOCK_STAND else pose.point

    /** Which way the camera is from `p`: it follows the chick from the front. */
    fun towardCamera(p: Point): Float {
        val x = place.home.x + (p.x - place.home.x) * place.follow + map.close.eye[0]
        val z = place.home.z + (p.z - place.home.z) * place.follow + map.close.eye[2]
        return atan2(x - p.x, z - p.z)
    }

    companion object {
        /** The chick's feet stand this far over the ground. */
        const val LIFT = .02f
        const val TURN = .42f
        const val EAT = 5.2f
        const val DRINK = 5.6f
        const val SHOW = 3.6f
        const val ROAST_CYCLE = 8f
        const val BUBBLES = 7.2f
        const val HAMMOCK_NAP = 12f
        const val PROP_VISIT = 6f
        const val WAITS = 18
        val BITES = floatArrayOf(1f, 1.85f, 2.7f)
        val SIPS = floatArrayOf(1f, 2.05f, 3.1f)
        const val PLOT_FACING = (PI / 2).toFloat()
        val PLOT_CLEARANCE = Point(1.35f, 1.2f)
        val CART_CLEARANCE = Point(1.7f, 1.1f)
        val FIRE = Point(2.7f, 2.3f)
        val FIRE_SEAT = Point(.6f, 3.2f)
        val FIRE_WAYPOINT = Point(1.2f, .4f)
        val FIRE_FACING = atan2(FIRE.x - FIRE_SEAT.x, FIRE.z - FIRE_SEAT.z)
        val OUTFIT_STAND = Point(-4.2f, -8.6f)
        val PHOTO_STAND = Point(0f, -8.3f)
        val VENDING_STAND = Point(-4.4f, 4.7f)
        const val VENDING_FACING = (-PI / 2).toFloat()
        val VENDING_SIP = Point(-2.4f, 5.6f)
        val FLOWER = Point(2.1f, 6.55f)
        val FLOWER_STAND = Point(1.5f, 5.7f)
        val FLOWER_FACING = atan2(FLOWER.x - FLOWER_STAND.x, FLOWER.z - FLOWER_STAND.z)
        val BUBBLE_STAND = Point(3.2f, 5.4f)
        const val BUBBLE_FACING = .5f
        /** The hammock's low middle between the two trees, and which way its open side faces. */
        private val HAMMOCK_MIDDLE = floatArrayOf(8.4f, 1.5f, -4.4f)
        private val HAMMOCK_SIDE = hypot(-2.1f, 3f).let { Point(-2.1f / it, 3f / it) }
        val HAMMOCK_STAND = Point(HAMMOCK_MIDDLE[0] + HAMMOCK_SIDE.x * 1.05f, HAMMOCK_MIDDLE[2] + HAMMOCK_SIDE.z * 1.05f)
        val HAMMOCK_OUT = atan2(HAMMOCK_SIDE.x, HAMMOCK_SIDE.z)
        /** Along the hammock, toward its foot end by the second tree. */
        private val HAMMOCK_ALONG = Point(HAMMOCK_SIDE.z, -HAMMOCK_SIDE.x)
        const val HAMMOCK_ROLL = 1.15f
        val HAMMOCK_SEAT = floatArrayOf(HAMMOCK_MIDDLE[0] - HAMMOCK_ALONG.x * .38f + HAMMOCK_SIDE.x * .08f, HAMMOCK_MIDDLE[1] - .12f,
                                        HAMMOCK_MIDDLE[2] - HAMMOCK_ALONG.z * .38f + HAMMOCK_SIDE.z * .08f)
        /** For the nap the camera moves to the front of the hammock, lower and nearer. */
        val HAMMOCK_EYE = floatArrayOf(4.12f, 3.97f, 6.9f)
        val HAMMOCK_LOOK = floatArrayOf(HAMMOCK_SEAT[0] + HAMMOCK_ALONG.x * .6f, HAMMOCK_SEAT[1] + .9f, HAMMOCK_SEAT[2] + HAMMOCK_ALONG.z * .6f)

        fun turn(from: Float, to: Float) = atan2(sin(to - from), cos(to - from))

        /** Whether the walk from `a` to `b` touches the box `center ± half` (slab clipping). */
        fun crosses(a: Point, b: Point, center: Point, half: Point): Boolean {
            var enter = 0f
            var leave = 1f
            for ((from, delta, middle, size) in listOf(listOf(a.x, b.x - a.x, center.x, half.x), listOf(a.z, b.z - a.z, center.z, half.z))) {
                if (abs(delta) < 1e-6f) { if (abs(from - middle) > size) return false; continue }
                val first = (middle - size - from) / delta
                val second = (middle + size - from) / delta
                enter = max(enter, min(first, second)); leave = min(leave, max(first, second))
                if (enter > leave) return false
            }
            return true
        }

        fun distance(p: Point, a: Point, b: Point): Float {
            val dx = b.x - a.x
            val dz = b.z - a.z
            val length = dx * dx + dz * dz
            val t = if (length < 1e-9f) 0f else (((p.x - a.x) * dx + (p.z - a.z) * dz) / length).coerceIn(0f, 1f)
            return hypot(p.x - (a.x + dx * t), p.z - (a.z + dz * t))
        }
    }
}
