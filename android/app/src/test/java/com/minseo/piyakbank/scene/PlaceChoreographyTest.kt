package com.minseo.piyakbank.scene

import com.minseo.piyakbank.core.Garden
import com.minseo.piyakbank.core.SnackStall
import com.minseo.piyakbank.core.Spot
import com.minseo.piyakbank.core.Spots
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** The outdoor walk, against the bundled map itself (the file the app reads). */
class PlaceChoreographyTest {
    private val map = PlaceMap(JSONObject(File("src/main/assets/scene/places.json").readText()))
    private fun walk(id: String, working: Boolean = false, onBreak: Boolean = false, prop: String? = null,
                     growing: PlaceChoreography.Growing? = null) =
        PlaceChoreography(map, map.places.getValue(id)).also { it.configure(working, onBreak, prop, growing) }
    private fun PlaceChoreography.run(seconds: Float, each: (RoomChoreography.Pose) -> Unit = {}) {
        repeat((seconds / .05f).toInt()) { each(sample(.05f)) }
    }
    private fun inside(p: RoomChoreography.Point, center: RoomChoreography.Point, half: RoomChoreography.Point, margin: Float = .05f) =
        abs(p.x - center.x) < half.x - margin && abs(p.z - center.z) < half.z - margin

    @Test fun everyPlaceWalksAllItsStopsOnTheGround() {
        PlaceMap.PLACES.forEach { id ->
            val place = map.places.getValue(id)
            val subject = walk(id)
            val said = mutableSetOf<String>()
            subject.run(400f) { pose ->
                said += pose.label
                assertEquals("$id leaves the ground", place.ground.height(pose.point.x, pose.point.z) + PlaceChoreography.LIFT, pose.height, 1e-4f)
                assertTrue(pose.angle.isFinite() && pose.blink in 0f..1f && pose.roll == 0f)
            }
            place.stops.filter { it.pose != "pass" }.forEach { assertTrue("$id never reaches \"${it.label}\": $said", it.label in said) }
            assertTrue(place.walkLabel in said)
        }
    }

    @Test fun aPlacePropJoinsTheWalkWithItsOwnLine() {
        PlaceMap.PLACES.forEach { id ->
            val prop = map.props.keys.first { it.startsWith("${id}Prop.") }
            val stand = map.places.getValue(id).prop.visit
            val subject = walk(id, prop = prop)
            var visited = false
            subject.run(400f) { pose -> if (pose.label == map.props.getValue(prop).label) { visited = true; assertEquals(0f, pose.point.distance(stand), 1e-3f) } }
            assertTrue("$prop is never visited", visited)
            // Without the prop nobody walks over to its empty spot.
            var empty = true
            walk(id).run(400f) { pose -> if (pose.activity != "walk" && pose.point.distance(stand) < .05f) empty = false }
            assertTrue(empty)
        }
    }

    @Test fun theFarmWalkLooksInOnTheCropAndNeverCrossesThePlot() {
        val plot = map.plot.at
        listOf(0 to "상추 씨앗이 싹 트길 기다리는 중", 1 to "상추 새싹에 물 주는 중", 2 to "상추가 얼마나 컸나 보는 중", 3 to "상추가 다 자랐어! 수확해 줘").forEach { (stage, line) ->
            val subject = walk("farm", growing = PlaceChoreography.Growing("lettuce", "상추", stage))
            val said = mutableSetOf<String>()
            subject.run(300f) { pose ->
                said += pose.label
                assertFalse("The walk crosses the plot at ${pose.point}", inside(pose.point, plot, PlaceChoreography.PLOT_CLEARANCE))
            }
            assertTrue("$line is missing from $said", line in said)
        }
        val said = mutableSetOf<String>()
        walk("farm").run(300f) { said += it.label }
        assertTrue(said.none { "텃밭" in it && it != map.places.getValue("farm").walkLabel })
        assertEquals("당근이 얼마나 컸나 보는 중", "당근${Spots.josa("당근", "이", "가")} 얼마나 컸나 보는 중")
    }

    @Test fun aSpotOpensOnlyOnceTheChickIsThereAndTheStreetWalkGoesRoundTheCart() {
        PlaceMap.PLACES.forEach { id ->
            Spots.spots(id).forEach { spot ->
                val subject = walk(id)
                subject.run(37f)
                val stand = checkNotNull(subject.stand(spot.kind)) { "$id has nowhere to stand for ${spot.kind}" }
                var arrivals = 0
                var where: RoomChoreography.Point? = null
                assertTrue(subject.go(spot, admire = false) { arrivals++; where = subject.pose.point })
                var labelled = false
                subject.run(40f) { pose ->
                    if (arrivals == 0 && pose.activity == "walk") { labelled = true; assertEquals(spot.walkLabel, pose.label) }
                    // The cart itself; its stand is beside it, on the open road.
                    if (id == "street") assertFalse("The trot crosses the cart", inside(pose.point, map.cart.at, RoomChoreography.Point(1.2f, .6f), 0f))
                }
                assertEquals("${spot.kind} opened $arrivals times", 1, arrivals)
                assertEquals(0f, checkNotNull(where).distance(stand.first), 1e-3f)
                assertTrue(labelled)
                // While the spot is open the chick waits by it; closed, it walks on.
                assertEquals(0f, subject.pose.point.distance(stand.first), 1e-3f)
                assertEquals(spot.arrival, subject.pose.label)
                subject.release()
                var left = false
                subject.run(30f) { if (it.point.distance(stand.first) > .5f) left = true }
                assertTrue("${spot.kind}: never walks on", left)
                assertEquals(1, arrivals)
            }
        }
        // A room's spot is not an outdoor one.
        assertFalse(walk("street").go(Spots.spots("room")[0], admire = false) {})
    }

    @Test fun newClothesAreShownOffWhereTheChickStands() {
        val subject = walk("street")
        subject.run(20f)
        val before = subject.pose.point
        var opened = false
        assertTrue(subject.go(checkNotNull(Spots.spot(Spot.Kind.outfitShop, "street")), admire = true) { opened = true })
        val pose = subject.sample(.05f)
        assertEquals("cheer", pose.activity)
        assertEquals("새 옷 어때? 잘 어울려?", pose.label)
        assertEquals(0f, pose.point.distance(before), 1e-3f)
        subject.run(10f)
        assertFalse(opened)
    }

    @Test fun aSnackIsEatenInThreeBitesAndADrinkFromTheMachineIsCarriedOut() {
        val snack = SnackStall.menu[0]
        val subject = walk("street")
        subject.run(12f)
        val at = subject.pose.point
        assertTrue(subject.perform(PlaceChoreography.Action.Eat(snack)))
        val sizes = mutableListOf<Float>()
        subject.run(PlaceChoreography.EAT - .1f) { pose ->
            assertEquals("eat", pose.activity); assertEquals(snack.line, pose.label); assertEquals("snack:${snack.id}", pose.item)
            assertEquals(0f, pose.point.distance(at), 1e-3f)
            sizes += pose.itemSize
        }
        // Whole, then smaller at each bite, then gone.
        assertTrue(sizes.max() > 1.5f && sizes.last() == 0f)
        assertTrue(sizes[(1.5f / .05f).toInt()] > sizes[(2.3f / .05f).toInt()] && sizes[(2.3f / .05f).toInt()] > sizes[(2.65f / .05f).toInt()].coerceAtMost(.7f))
        subject.run(3f)
        assertEquals("", subject.pose.item)

        val drink = SnackStall.drinks[0]
        val machine = walk("street")
        assertTrue(machine.go(checkNotNull(Spots.spot(Spot.Kind.vending, "street")), admire = false) {})
        // However long the menu stays open, the chick is still at the machine.
        machine.run(45f)
        assertTrue(machine.perform(PlaceChoreography.Action.Eat(drink)))
        val said = mutableListOf<String>()
        machine.run(12f) { if (said.lastOrNull() != it.label) said += it.label }
        assertEquals(listOf("자판기 버튼 꾹!", "${drink.name} 들고 나오는 중", drink.line), said.take(3))
    }

    @Test fun plantingAndHarvestingHappenAtThePlot() {
        val crop = Garden.crops[1]
        val subject = walk("farm")
        assertTrue(subject.perform(PlaceChoreography.Action.Plant(crop)))
        val said = mutableListOf<String>()
        subject.run(30f) { pose ->
            if (said.lastOrNull() != pose.label) said += pose.label
            if (pose.activity == "sow" || pose.label == "당근을 심고 물 주는 중") assertEquals(0f, pose.point.distance(RoomChoreography.Point(map.plot.x - 1.55f, map.plot.z)), 1e-3f)
        }
        assertTrue(said.containsAll(listOf("당근 씨앗 심는 중", "당근을 심고 물 주는 중")))
        subject.configure(false, false, null, PlaceChoreography.Growing(crop.id, crop.name, 3))
        assertTrue(subject.perform(PlaceChoreography.Action.Harvest(crop)))
        var shown = false
        subject.run(30f) { pose -> if (pose.item == "crop:${crop.id}") { shown = true; assertEquals(crop.line, pose.label) } }
        assertTrue(shown)
        // The plot, the flowers and the fire belong to their own places.
        assertFalse(walk("street").perform(PlaceChoreography.Action.Plant(crop)))
        assertFalse(walk("roof").perform(PlaceChoreography.Action.Sniff))
        assertFalse(walk("farm").perform(PlaceChoreography.Action.Roast))
        assertFalse(walk("camp").perform(PlaceChoreography.Action.Bubbles))
        assertFalse(walk("roof").perform(PlaceChoreography.Action.Hammock))
    }

    @Test fun aBreakAtTheCampIsSpentByTheFireUntilWorkResumes() {
        val subject = walk("camp", working = true, onBreak = true)
        subject.run(30f)
        repeat(3) {
            subject.run(20f) { pose ->
                assertEquals("쉬는 동안 모닥불에 마시멜로 굽는 중", pose.label)
                assertEquals(0f, pose.point.distance(PlaceChoreography.FIRE_SEAT), 1e-3f)
            }
        }
        assertEquals("roast", subject.pose.activity)
        subject.configure(true, false, null, null)
        val said = mutableSetOf<String>()
        subject.run(60f) { said += it.label }
        assertTrue(map.places.getValue("camp").walkLabel in said)
        // Elsewhere a break changes nothing: only the camp has a fire.
        val street = walk("street", working = true, onBreak = true)
        street.run(30f) { assertNotEquals("roast", it.activity) }
    }

    @Test fun theHammockLiftsTheChickForItsNapAndPutsItBackOnTheGround() {
        val subject = walk("camp")
        assertTrue(subject.perform(PlaceChoreography.Action.Hammock))
        var highest = 0f
        var slept = false
        var camera = false
        subject.run(60f) { pose ->
            highest = maxOf(highest, pose.height)
            if (pose.activity == "hammock") { camera = camera || subject.napping; if (pose.asleep > .9f) { slept = true; assertEquals(.15f, pose.blink, 0f) } }
            if (!subject.napping) assertEquals(0f, pose.roll, 0f)
        }
        assertTrue(slept && camera)
        assertTrue(highest > 1.3f && highest < 2f)
        val place = map.places.getValue("camp")
        assertEquals(place.ground.height(subject.pose.point.x, subject.pose.point.z) + PlaceChoreography.LIFT, subject.pose.height, 1e-4f)
        assertFalse(subject.napping)
    }

    @Test fun tapsTakeTurnsAndDoNotPileUp() {
        val subject = walk("roof")
        subject.run(5f)
        assertTrue(subject.react())
        assertEquals("반가워! 같이 산책하자", subject.sample(.05f).label)
        repeat(20) { assertFalse(subject.react()) }
        subject.run(4f)
        assertTrue(subject.react())
        assertEquals("같이 놀아 주니 신나!", subject.sample(.05f).label)
        // A hidden scene's clock stands still.
        val before = subject.pose.copy()
        repeat(50) { subject.sample(0f) }
        assertEquals(before, subject.pose)
    }

    @Test fun thePhotoIsTakenWhileThePoseIsHeld() {
        val subject = walk("roof")
        subject.run(8f)
        var taken: RoomChoreography.Pose? = null
        assertTrue(subject.photo(2) { taken = subject.pose })
        subject.run(3f) { assertTrue(taken != null || it.activity == "photo2") }
        assertEquals("photo2", checkNotNull(taken).activity)
        assertEquals("찰칵! 사진 찍는 중", checkNotNull(taken).label)
    }

    @Test fun boxesAndSegments() {
        val box = RoomChoreography.Point(3f, 4f)
        val half = RoomChoreography.Point(1.35f, 1.2f)
        assertTrue(PlaceChoreography.crosses(RoomChoreography.Point(0f, 4f), RoomChoreography.Point(6f, 4f), box, half))
        assertTrue(PlaceChoreography.crosses(RoomChoreography.Point(3f, 0f), RoomChoreography.Point(3f, 9f), box, half))
        assertFalse(PlaceChoreography.crosses(RoomChoreography.Point(0f, 0f), RoomChoreography.Point(6f, 0f), box, half))
        assertFalse(PlaceChoreography.crosses(RoomChoreography.Point(0f, 4f), RoomChoreography.Point(1f, 4f), box, half))
        assertEquals(1f, PlaceChoreography.distance(RoomChoreography.Point(1f, 1f), RoomChoreography.Point(0f, 0f), RoomChoreography.Point(5f, 0f)), 1e-6f)
        assertEquals(5f, PlaceChoreography.distance(RoomChoreography.Point(-3f, 4f), RoomChoreography.Point(0f, 0f), RoomChoreography.Point(5f, 0f)), 1e-6f)
        // Left of the plot to its right: round both front corners, on the camera side.
        val farm = walk("farm")
        assertEquals(listOf(RoomChoreography.Point(1.65f, 5.2f), RoomChoreography.Point(4.35f, 5.2f), RoomChoreography.Point(6f, 4f)),
            farm.waypoints(RoomChoreography.Point(0f, 4f), RoomChoreography.Point(6f, 4f)))
        // The camp's fire is walked round by its waypoint.
        assertEquals(PlaceChoreography.FIRE_WAYPOINT, walk("camp").waypoints(RoomChoreography.Point(2f, 0f), RoomChoreography.Point(3f, 5f)).first())
    }
}
