package com.minseo.piyakbank.core

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class SpotsTest {
    private val places = PlaceUnlock.places

    @Test fun everyPlaceHasSpotsAndEachSellsWhatBelongsThere() {
        for (place in places) {
            val spots = Spots.spots(place)
            assertTrue("$place has nowhere to go", spots.isNotEmpty())
            assertEquals(spots.size, spots.map { it.id }.toSet().size)
            for (spot in spots) {
                assertTrue(spot.title.isNotEmpty() && spot.caption.isNotEmpty() && spot.arrival.isNotEmpty())
                assertEquals(spot, Spots.spot(spot.kind, place))
                // A room spot sells room things; an outdoor prop spot only that place's prop.
                spot.slots.forEach { slot -> slot.outdoorPlace?.let { assertTrue(it == place && spot.kind == Spot.Kind.placeProp) } }
            }
        }
        // Every room slot is sold at one of the room's spots, and nowhere twice.
        val roomSlots = Spots.spots("room").flatMap { it.slots }
        assertEquals(DecorSlot.entries.filter { it.isRoom }.toSet(), roomSlots.toSet())
        assertEquals(roomSlots.size, roomSlots.toSet().size)
        // The bedroom and the attic add their bed and telescope to the room's spots.
        assertEquals(listOf(Spot.Kind.bed) + Spots.spots("room").map { it.kind }, Spots.spots("bedroom").map { it.kind })
        assertEquals(listOf(Spot.Kind.telescope) + Spots.spots("room").map { it.kind }, Spots.spots("attic").map { it.kind })
        assertTrue(Spots.spot(Spot.Kind.bed, "room") == null && Spots.spot(Spot.Kind.telescope, "bedroom") == null)
        // Outfits are sold at the street's clothes shop; snacks, seeds and photos have their own spots.
        assertEquals(listOf(DecorSlot.bodyFront, DecorSlot.headTop, DecorSlot.eyes, DecorSlot.neck), Spots.spot(Spot.Kind.outfitShop, "street")?.slots)
        assertTrue(Spots.spot(Spot.Kind.snackStall, "street")!!.slots.isEmpty())
        assertTrue(Spots.spot(Spot.Kind.garden, "farm") != null && Spots.spot(Spot.Kind.photo, "roof") != null)
        assertTrue(Spots.spot(Spot.Kind.campfire, "camp") != null && Spots.spot(Spot.Kind.snackStall, "camp") == null)
        // One more thing to do at each outdoor place, and nothing for sale there but drinks.
        for ((kind, place) in listOf(Spot.Kind.vending to "street", Spot.Kind.flowers to "farm", Spot.Kind.bubbles to "roof", Spot.Kind.hammock to "camp")) {
            assertTrue("$kind at $place", Spots.spot(kind, place)!!.slots.isEmpty())
            assertEquals(listOf(place), places.filter { Spots.spot(kind, it) != null })
        }
        // Each outdoor place sells exactly its own prop slot.
        for (place in listOf("street", "farm", "roof", "camp")) {
            assertEquals(listOf(DecorSlot.placeProp(place)), Spots.spot(Spot.Kind.placeProp, place)?.slots)
        }
    }

    @Test fun theWalkLabelUsesTheRightParticle() {
        assertEquals("간식 수레로 가는 중", Spots.spot(Spot.Kind.snackStall, "street")?.walkLabel)
        assertEquals("옷가게로 가는 중", Spots.spot(Spot.Kind.outfitShop, "street")?.walkLabel)
        assertEquals("내 텃밭으로 가는 중", Spots.spot(Spot.Kind.garden, "farm")?.walkLabel)
        assertEquals("큰 가구 자리로 가는 중", Spots.spot(Spot.Kind.furniture, "room")?.walkLabel)
        assertEquals("벽 앞으로 가는 중", Spots.spot(Spot.Kind.wall, "room")?.walkLabel)
        assertEquals("모닥불로 가는 중", Spots.spot(Spot.Kind.campfire, "camp")?.walkLabel)
        assertEquals("자판기로 가는 중", Spots.spot(Spot.Kind.vending, "street")?.walkLabel)
        assertEquals("들꽃으로 가는 중", Spots.spot(Spot.Kind.flowers, "farm")?.walkLabel)
        assertEquals("해먹으로 가는 중", Spots.spot(Spot.Kind.hammock, "camp")?.walkLabel)
        assertEquals("침대로 가는 중", Spots.spot(Spot.Kind.bed, "bedroom")?.walkLabel)
        assertEquals("로", Spots.josa("마을", "으로", "로"))
        assertEquals("로", Spots.josa("ABC", "으로", "로"))
    }

    @Test fun roomSpotsFaceWhatTheyAreAbout() {
        for (room in Rooms.rooms) for (layout in Rooms.layouts(room)) {
            assertEquals(layout.furniture.visit to layout.furniture.point, layout.stand(Spot.Kind.furniture))
            assertEquals(layout.prop.visit to layout.prop.point, layout.stand(Spot.Kind.floorProp))
            assertEquals(ActivityPlan.home, layout.stand(Spot.Kind.rug)?.first)
            assertNull(layout.stand(Spot.Kind.snackStall))
            // The bed and the telescope are where the room's break is spent, and only there.
            val bed = layout.stand(Spot.Kind.bed)
            val telescope = layout.stand(Spot.Kind.telescope)
            assertTrue((bed != null) == (room == "bedroom") && (telescope != null) == (room == "attic"))
            (bed ?: telescope)?.let { assertEquals(layout.breakVisit!!.point to layout.breakVisit!!.facing, it) }
            // The wall spot looks at the wall decoration, from in front of it.
            val (point, facing) = layout.stand(Spot.Kind.wall)!!
            if (abs(layout.wall.yaw) > 0.1) assertTrue(facing.x < point.x && abs(facing.z - layout.wall.z) < 0.01)
            else assertTrue(facing.z < point.z && abs(facing.x - layout.wall.x) < 0.01)
        }
    }
}
