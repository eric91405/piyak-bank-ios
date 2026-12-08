package com.minseo.piyakbank.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import org.junit.Assert.*
import org.junit.Test

class RoomLayoutTest {
    private val chick = 0.38
    private val floorX = -2.25..2.4
    private val floorZ = -1.82..1.95

    /** How close a walk segment comes to a box on the floor (centre, half size). */
    private fun clearance(a: RoomPoint, b: RoomPoint, x: Double, z: Double, hx: Double, hz: Double): Double {
        val steps = max(1, (a.distance(b) / 0.02).toInt())
        return (0..steps).minOf { i ->
            val t = i.toDouble() / steps
            val px = a.x + (b.x - a.x) * t
            val pz = a.z + (b.z - a.z) * t
            hypot(max(0.0, abs(px - x) - hx), max(0.0, abs(pz - z) - hz))
        }
    }

    /** Every place the chick walks in a room with furniture and a prop. */
    private fun walks(layout: RoomLayout): List<Pair<RoomPoint, RoomPoint>> {
        val equipped = mapOf("bigFurniture" to "bigFurniture.sofa", "floorProp" to "floorProp.toybox")
        val stops = mutableListOf<RoomPoint>()
        for (working in listOf(false, true)) {
            stops += ActivityPlan.home
            stops += ActivityPlan.itinerary(equipped, working, layout).map { it.point }
            stops += ActivityPlan.home
        }
        layout.breakVisit?.let { stops += it.point; stops += ActivityPlan.home }
        // The spots picked on the home screen (갈 곳).
        stops += listOf(Spot.Kind.furniture, Spot.Kind.floorProp, Spot.Kind.wall, Spot.Kind.rug).mapNotNull { layout.stand(it)?.first }
        val segments = mutableListOf<Pair<RoomPoint, RoomPoint>>()
        fun add(from: RoomPoint, to: RoomPoint) {
            var cursor = from
            ActivityPlan.route(from, to).forEach { point -> segments += cursor to point; cursor = point }
        }
        stops.zipWithNext().forEach { (from, to) -> add(from, to) }
        // Any stop can be followed by any other after a touch.
        stops.forEach { from -> stops.forEach { to -> add(from, to) } }
        return segments
    }

    @Test fun everyRoomLayoutKeepsTheWalkClearOfFurniturePropsAndBuiltIns() {
        for (room in Rooms.rooms) {
            val layouts = Rooms.layouts(room)
            assertTrue(layouts.isNotEmpty())
            assertEquals(layouts.size, layouts.map { it.id }.toSet().size)
            for (layout in layouts) {
                assertEquals(room, layout.room)
                for ((a, b) in walks(layout)) {
                    val name = "$room.${layout.id}: $a → $b"
                    assertTrue("$name brushes the furniture", clearance(a, b, layout.furniture.x, layout.furniture.z, 0.66, 0.4) >= chick)
                    assertTrue("$name brushes the prop", clearance(a, b, layout.prop.x, layout.prop.z, 0.0, 0.0) - 0.4 >= chick)
                    layout.fixtures.forEach { fixture ->
                        assertTrue("$name brushes a built-in piece", clearance(a, b, fixture.x, fixture.z, fixture.halfX, fixture.halfZ) >= chick)
                    }
                    assertTrue(name, a.x in floorX && a.z in floorZ)
                }
            }
        }
    }

    @Test fun objectsStayOnTheFloorApartAndUnderTheAtticRoof() {
        for (room in Rooms.rooms) for (layout in Rooms.layouts(room)) {
            val f = layout.furniture
            val p = layout.prop
            assertTrue(f.x - 0.66 in floorX && f.x + 0.66 in floorX && f.z - 0.4 in floorZ)
            assertTrue(p.x - 0.4 in floorX && p.x + 0.4 in floorX && p.z + 0.4 in floorZ)
            // Furniture and prop do not touch each other or the room's own pieces.
            assertTrue(hypot(max(0.0, abs(p.x - f.x) - 0.66), max(0.0, abs(p.z - f.z) - 0.4)) > 0.45)
            layout.fixtures.forEach { fixture ->
                assertTrue(hypot(max(0.0, abs(p.x - fixture.x) - fixture.halfX), max(0.0, abs(p.z - fixture.z) - fixture.halfZ)) > 0.45)
                assertTrue(abs(f.x - fixture.x) > 0.66 + fixture.halfX + 0.05 || abs(f.z - fixture.z) > 0.4 + fixture.halfZ + 0.05)
            }
            if (room == "attic") {
                // The wardrobe (1.76 tall) fits under the slope; so does a lamp or balloons.
                assertTrue(Rooms.atticCeiling(f.x - 0.67) >= 1.85)
                assertTrue(Rooms.atticCeiling(p.x) >= 1.6 && Rooms.atticCeiling(p.x - 0.37) >= 1.4)
                assertTrue(Rooms.atticCeiling(layout.wall.x - 0.7) >= layout.wall.y + 0.38)
            }
        }
    }

    @Test fun theClassicRoomKeepsItsSpotsAndOnlyNewRoomsHaveBuiltIns() {
        val standard = RoomLayout.standard
        assertTrue(standard.room == "room" && standard.id == "corner")
        assertEquals(RoomPoint(-1.45, -0.9), standard.furniture.point)
        assertEquals(RoomPoint(-1.28, 0.16), standard.furniture.visit)
        assertEquals(RoomPoint(1.65, 0.5), standard.prop.point)
        assertEquals(RoomPoint(0.83, 0.73), standard.prop.visit)
        assertTrue(Rooms.layouts("room").all { it.extras.isEmpty() && it.breakVisit == null && it.fixtures.isEmpty() })
        val equipped = mapOf("bigFurniture" to "bigFurniture.piano")
        val bedroom = Rooms.layouts("bedroom")[0]
        // The bed between shifts and for a paused one; not while working.
        assertTrue(ActivityPlan.itinerary(equipped, false, bedroom).any { it.seat == Rooms.BED_SEAT })
        assertTrue(ActivityPlan.itinerary(equipped, true, bedroom).none { it.seat != null })
        assertTrue(bedroom.breakVisit?.activity == RoomActivity.rest && bedroom.breakVisit?.seat == Rooms.BED_SEAT && bedroom.breakVisit?.dozes == true)
        assertEquals(40.0, bedroom.breakVisit!!.durationSeconds, 0.0)
        val attic = Rooms.layouts("attic")[1]
        assertEquals(RoomActivity.stargaze, attic.breakVisit?.activity)
        assertTrue(ActivityPlan.itinerary(emptyMap(), false, attic).any { it.activity == RoomActivity.stargaze })
        // The piano moves with the layout, and so does its visit.
        val window = Rooms.layouts("room")[1]
        val piano = ActivityPlan.itinerary(equipped, false, window).first { it.activity == RoomActivity.piano }
        assertTrue(piano.point == window.furniture.visit && piano.facing == window.furniture.point)
    }

    @Test fun eachRoomRemembersItsOwnLayout() {
        assertEquals("corner", Rooms.layout("room", "").id)
        var stored = Rooms.storing("window", "room", "")
        stored = Rooms.storing("center", "bedroom", stored)
        assertEquals("bedroom=center;room=window", stored)
        assertEquals("window", Rooms.layout("room", stored).id)
        assertEquals("center", Rooms.layout("bedroom", stored).id)
        assertEquals("hatch", Rooms.layout("attic", stored).id)
        stored = Rooms.storing("corner", "room", stored)
        assertEquals("corner", Rooms.layout("room", stored).id)
        assertEquals("center", Rooms.layout("bedroom", stored).id)
        // Unknown or broken values fall back to the room's first layout.
        assertEquals("corner", Rooms.layout("room", "room=sofa_on_roof;=;x").id)
        assertEquals("room", Rooms.layout("basement", "basement=window").room)
    }

    @Test fun theStandardWalkIsTheOneBeforeLayouts() {
        val equipped = mapOf("bigFurniture" to "bigFurniture.sofa", "floorProp" to "floorProp.plant")
        val idle = ActivityPlan.itinerary(equipped, false)
        assertEquals(listOf(RoomActivity.greet, RoomActivity.water, RoomActivity.lookAround, RoomActivity.rest,
            RoomActivity.stretch, RoomActivity.lookAround), idle.map { it.activity })
        assertEquals(listOf(4.0, 7.0, 3.0, 9.0, 5.0, 3.0), idle.map { it.durationSeconds })
        val working = ActivityPlan.itinerary(mapOf("bigFurniture" to "bigFurniture.desk"), true)
        assertEquals(RoomActivity.work, working[1].activity)
        assertEquals(RoomActivity.read, ActivityPlan.itinerary(mapOf("bigFurniture" to "bigFurniture.desk"), false)[2].activity)
        // Sideways travel only along the front aisle.
        assertEquals(listOf(RoomPoint(0.15, 1.12), RoomPoint(-1.28, 1.12), RoomPoint(-1.28, 0.16)),
            ActivityPlan.route(ActivityPlan.home, RoomPoint(-1.28, 0.16)))
        assertTrue(ActivityPlan.route(ActivityPlan.home, ActivityPlan.home).isEmpty())
        // Touch reactions cycle in a fixed order and shorten the object visits.
        val reactions = (0L..4L).map { ActivityPlan.reaction(equipped, false, it, ActivityPlan.home) }
        assertEquals(listOf(RoomActivity.greet, RoomActivity.celebrate, RoomActivity.water, RoomActivity.rest, RoomActivity.greet), reactions.map { it.activity })
        assertEquals(listOf(2.4, 2.8, 5.0, 6.0, 2.4), reactions.map { it.durationSeconds })
    }
}
