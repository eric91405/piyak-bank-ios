package com.minseo.piyakbank.scene

import com.minseo.piyakbank.core.RoomActivity
import com.minseo.piyakbank.core.Rooms
import com.minseo.piyakbank.core.Spot
import com.minseo.piyakbank.core.Spots
import com.minseo.piyakbank.core.stand
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class RoomChoreographyTest {
    @Test fun crossRoomTravelUsesFrontAisle() {
        val start = RoomChoreography.Point(.83f, .73f)
        val end = RoomChoreography.Point(-1.28f, .16f)
        val route = RoomChoreography.route(start, end)
        assertEquals(listOf(RoomChoreography.Point(.83f, 1.12f), RoomChoreography.Point(-1.28f, 1.12f), end), route)
        assertTrue(RoomChoreography.route(start, start).isEmpty())
    }

    @Test fun equippedFurnitureAndPropDriveBoundedGroundedInteractions() {
        val cases = listOf(
            Triple("bigFurniture.sofa", "floorProp.plant", setOf("rest", "water")),
            Triple("bigFurniture.piano", "floorProp.puppy", setOf("piano", "pet")),
            Triple("bigFurniture.bookshelf", "floorProp.toybox", setOf("read", "play"))
        )
        cases.forEach { (furniture, prop, expected) ->
            val subject = RoomChoreography()
            subject.configure(mapOf("bigFurniture" to furniture, "floorProp" to prop), false)
            val observed = mutableSetOf<String>()
            repeat(3_600) {
                val pose = subject.sample(.05f)
                observed += pose.activity
                assertTrue(pose.point.x in -1.8f..1.0f)
                assertTrue(pose.point.z in -.8f..1.13f)
                assertTrue(pose.height in 0f..0.6f)
                if (pose.activity != "rest") assertEquals(0f, pose.height, 0f)
                assertTrue(pose.angle.isFinite())
            }
            assertTrue("Missing interaction $expected in $observed", observed.containsAll(expected))
        }
    }

    @Test fun hiddenRoomClockAndRapidTapsCannotAdvanceOrQueuePoses() {
        val subject = RoomChoreography()
        subject.configure(mapOf("floorProp" to "floorProp.books"), false)
        repeat(70) { subject.sample(.05f) }
        val before = subject.pose.copy()
        repeat(100) { subject.sample(0f) }
        assertEquals(before, subject.pose)
        assertTrue(subject.react())
        repeat(100) { assertFalse(subject.react()) }
        repeat(80) { subject.sample(.05f) }
        assertTrue(subject.react())
    }

    @Test fun replacingSofaDuringRestResetsToSafeFloorWaypoint() {
        val subject = RoomChoreography()
        subject.configure(mapOf("bigFurniture" to "bigFurniture.sofa"), false)
        var found = false
        repeat(2_000) {
            if (!found && subject.sample(.05f).seated > .8f) found = true
        }
        assertTrue(found)
        subject.configure(mapOf("bigFurniture" to "bigFurniture.desk"), true)
        val pose = subject.sample(0f)
        assertEquals(RoomChoreography.HOME, pose.point)
        assertEquals(0f, pose.height, 0f)
        assertEquals(0f, pose.seated, 0f)
    }

    @Test fun everyLayoutKeepsTheSofaVisitOnItsOwnCushion() {
        Rooms.layouts("room").forEach { layout ->
            val subject = RoomChoreography()
            subject.configure(mapOf("bigFurniture" to "bigFurniture.sofa"), false, layout)
            var seated: RoomChoreography.Pose? = null
            repeat(2_400) { val pose = subject.sample(.05f); if (pose.seated > .999f) seated = pose.copy() }
            val pose = checkNotNull(seated) { "${layout.id}: never sits" }
            assertEquals(layout.furniture.x.toFloat() - .12f, pose.point.x, 1e-3f)
            assertEquals(layout.furniture.z.toFloat() + .13f, pose.point.z, 1e-3f)
            assertEquals(.49f, pose.height, 1e-3f)
        }
    }

    @Test fun aBreakIsSpentOnTheBedOrAtTheTelescope() {
        val bedroom = RoomChoreography()
        bedroom.configure(emptyMap(), true, Rooms.layouts("bedroom")[0], onBreak = true)
        var asleep = false
        val said = mutableSetOf<String>()
        repeat(1_600) {
            val pose = bedroom.sample(.05f); said += pose.label
            if (pose.asleep > .9f) { asleep = true; assertEquals(RoomChoreography.BED.y, pose.height, 1e-3f); assertEquals(.15f, pose.blink, 0f) }
        }
        assertTrue(asleep)
        assertTrue("침대에서 새근새근 낮잠 자는 중" in said && "쭉쭉, 기지개 켜는 중" in said)
        assertFalse(said.any { it == "반가워! 오늘도 함께해" })

        val attic = RoomChoreography()
        attic.configure(emptyMap(), true, Rooms.layouts("attic")[0], onBreak = true)
        val seen = mutableSetOf<String>()
        repeat(800) { val pose = attic.sample(.05f); seen += pose.activity; assertEquals(0f, pose.height, 0f) }
        assertTrue("stargaze" in seen)
        // The classic room has neither: a break there is the usual walk.
        val room = RoomChoreography()
        room.configure(emptyMap(), true, onBreak = true)
        assertEquals("greet", room.sample(.05f).activity)
    }

    @Test fun aRoomSpotOpensOnArrivalAndTheChickGetsOffTheSofaFirst() {
        Rooms.rooms.forEach { name ->
            Rooms.layouts(name).forEach { layout ->
                Spots.spots(name).forEach { spot ->
                    val subject = RoomChoreography()
                    subject.configure(mapOf("bigFurniture" to "bigFurniture.sofa"), false, layout)
                    // Somewhere in the walk, sometimes on the sofa.
                    repeat(400 + spot.kind.ordinal * 97) { subject.sample(.05f) }
                    val stand = checkNotNull(layout.stand(spot.kind)) { "$name/${layout.id} has no ${spot.kind}" }
                    var arrivals = 0
                    var where: RoomChoreography.Pose? = null
                    assertTrue(subject.go(spot, admire = false) { arrivals++; where = subject.pose.copy() })
                    var previous = subject.pose.height
                    repeat(500) {
                        val pose = subject.sample(.05f)
                        // Down from a seat in one smooth hop, never through the cushion in a frame.
                        assertTrue(abs(pose.height - previous) < .12f); previous = pose.height
                        if (arrivals == 0 && pose.activity == "walk" && pose.seated == 0f) assertEquals(spot.walkLabel, pose.label)
                    }
                    assertEquals(1, arrivals)
                    val there = checkNotNull(where)
                    assertEquals(stand.first.x.toFloat(), there.point.x, 1e-3f)
                    assertEquals(stand.first.z.toFloat(), there.point.z, 1e-3f)
                    assertEquals(0f, there.height, 0f)
                    assertEquals(spot.arrival, there.label)
                    // While the spot is open the chick waits by it; closed, it walks on.
                    assertEquals(there.point, subject.pose.point)
                    subject.release()
                    var left = false
                    repeat(600) { if (subject.sample(.05f).point.distance(there.point) > .3f) left = true }
                    assertTrue(left || spot.kind == Spot.Kind.rug)
                    assertEquals(1, arrivals)
                }
            }
        }
        val subject = RoomChoreography()
        subject.configure(emptyMap(), false)
        assertFalse(subject.go(checkNotNull(Spots.spot(Spot.Kind.snackStall, "street")), admire = false) {})
        assertFalse(subject.spend(RoomActivity.rest, 12f))
        subject.configure(emptyMap(), false, Rooms.layouts("bedroom")[1])
        assertTrue(subject.spend(RoomActivity.rest, 12f))
        var slept = false
        repeat(600) { if (subject.sample(.05f).asleep > .9f) slept = true }
        assertTrue(slept)
    }
}
