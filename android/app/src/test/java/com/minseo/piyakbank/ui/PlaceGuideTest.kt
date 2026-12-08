package com.minseo.piyakbank.ui

import com.minseo.piyakbank.core.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PlaceGuideTest {
    private val now = ClockSample(1_790_000_000_000, 100_000, "boot")
    private fun fresh() = DomainEngine.fresh(now)
    private fun AppState.owning(id: String, equipped: Boolean = true) = copy(owned = owned + OwnedItem(id, now.wallMillis, equipped))
    private fun AppState.seeded(crop: String, at: Long) =
        copy(ledger = ledger + PointEntry("seed-$at", -100, PointKind.PURCHASE, at, Garden.SEED_PREFIX + crop))
    private fun AppState.worked(from: Long, millis: Long) =
        copy(receipts = receipts + RewardReceipt("shift-$from", listOf(Interval(from, from + millis)), from + millis))

    @Test fun everySpotOfEveryPlaceOpensWhatItSells() {
        Places.all.forEach { place ->
            val spots = Spots.spots(place.id)
            assertTrue(place.id, spots.isNotEmpty())
            spots.forEach { spot ->
                val opens = SpotOpens.of(spot.kind)
                // A spot with shelves opens them; one with nothing to sell never shows an empty shop.
                assertEquals("${place.id}/${spot.id}", spot.slots.isNotEmpty(), opens == SpotOpens.shop)
            }
        }
    }

    @Test fun theStreetTheFarmTheRoofAndTheCampOpenTheirOwnThings() {
        fun opens(place: String) = Spots.spots(place).map { SpotOpens.of(it.kind) }
        assertEquals(listOf(SpotOpens.cart, SpotOpens.vending, SpotOpens.shop, SpotOpens.shop), opens("street"))
        assertEquals(listOf(SpotOpens.garden, SpotOpens.sniff, SpotOpens.shop), opens("farm"))
        assertEquals(listOf(SpotOpens.photo, SpotOpens.bubbles, SpotOpens.shop), opens("roof"))
        assertEquals(listOf(SpotOpens.roast, SpotOpens.hammock, SpotOpens.shop), opens("camp"))
        assertEquals(SpotOpens.nap, opens("bedroom").first())
        assertEquals(SpotOpens.stargaze, opens("attic").first())
        assertTrue(opens("room").all { it == SpotOpens.shop })
    }

    @Test fun aDecorSpotNamesWhatStandsThereOrThatItIsEmpty() {
        val furniture = Spots.spot(Spot.Kind.furniture, "room")!!
        val bare = fresh().let { state -> state.copy(owned = state.owned.filterNot { Catalog.find(it.catalogId)?.slot == DecorSlot.bigFurniture }) }
        assertEquals("비어 있어요 · ${furniture.caption}", spotDetail(furniture, bare))
        assertEquals("지금: 책장", spotDetail(furniture, bare.owning("bigFurniture.bookshelf")))
        // Owned but put away is not what stands there.
        assertEquals("비어 있어요 · ${furniture.caption}", spotDetail(furniture, bare.owning("bigFurniture.bookshelf", equipped = false)))
    }

    @Test fun theWallOnlyNamesItsDecorationAndAPlacePropItsOwnSlot() {
        val wall = Spots.spot(Spot.Kind.wall, "room")!!
        val bare = fresh().let { state -> state.copy(owned = state.owned.filterNot { Catalog.find(it.catalogId)?.slot == DecorSlot.wallDeco }) }
        assertNull(spotDetail(wall, bare))
        assertEquals("지금: 벽시계 · 방 테마도 골라요", spotDetail(wall, bare.owning("wallDeco.clock")))

        val prop = Spots.spot(Spot.Kind.placeProp, "roof")!!
        assertEquals("비어 있어요 · ${prop.caption}", spotDetail(prop, fresh()))
        val roofProp = Catalog.items.first { it.slot == DecorSlot.roofProp }
        assertEquals("지금: ${roofProp.name}", spotDetail(prop, fresh().owning(roofProp.id)))
        // Another place's prop does not fill this one's spot.
        val campProp = Catalog.items.first { it.slot == DecorSlot.campProp }
        assertEquals("비어 있어요 · ${prop.caption}", spotDetail(prop, fresh().owning(campProp.id)))
    }

    @Test fun theGardenSaysWhatGrowsAndOnlyTheFarmShowsAWaitingHarvest() {
        val garden = Spots.spot(Spot.Kind.garden, "farm")!!
        val empty = fresh()
        assertNull(spotDetail(garden, empty))
        assertFalse(harvestWaits("farm", empty))

        val planted = empty.seeded("lettuce", 1_000_000)
        assertEquals("상추 자라는 중", spotDetail(garden, planted))
        assertFalse(harvestWaits("farm", planted))

        // An hour of timer work after planting: ready. Work before planting never counts.
        val early = empty.worked(0, 3_600_000).seeded("lettuce", 5_000_000)
        assertEquals("상추 자라는 중", spotDetail(garden, early))
        val grown = planted.worked(1_000_000, 3_600_000)
        assertEquals("상추 다 자랐어요! 수확하러 가요", spotDetail(garden, grown))
        assertTrue(harvestWaits("farm", grown))
        assertFalse(harvestWaits("street", grown))
        assertFalse(harvestWaits("room", grown))
    }

    @Test fun actionSpotsHaveNothingToName() {
        listOf("street" to Spot.Kind.snackStall, "roof" to Spot.Kind.photo, "camp" to Spot.Kind.hammock, "bedroom" to Spot.Kind.bed).forEach { (place, kind) ->
            assertNull("$place/$kind", spotDetail(Spots.spot(kind, place)!!, fresh()))
        }
    }

    @Test fun growingTimeRoundsMinutesUpAndDropsEmptyParts() {
        assertEquals("0분", GardenText.duration(0))
        assertEquals("1분", GardenText.duration(1))
        assertEquals("1분", GardenText.duration(60_000))
        assertEquals("2분", GardenText.duration(60_001))
        assertEquals("59분", GardenText.duration(59 * 60_000L))
        assertEquals("1시간", GardenText.duration(59 * 60_000L + 1))
        assertEquals("1시간", GardenText.duration(3_600_000))
        assertEquals("1시간 1분", GardenText.duration(3_600_001))
        assertEquals("7시간 30분", GardenText.duration(27_000_000))
        assertEquals("0분", GardenText.duration(-5))
        Garden.crops.forEach { crop -> assertEquals(GardenText.hours(crop.growMillis), GardenText.duration(crop.growMillis)) }
    }

    @Test fun everyGrowthStageHasItsWord() {
        assertEquals(listOf("씨앗", "새싹", "쑥쑥 자라는 중", "수확할 때예요"), (0..3).map(GardenText::stage))
    }

    @Test fun aSavedPrintIsNamedForItsPlaceAndDay() {
        assertEquals("삐약뱅크_옥상정원_2026-12-08.png", photoFileName("옥상 정원", LocalDate.of(2026, 12, 8)))
        assertEquals("삐약뱅크_ab_2027-01-02.png", photoFileName("a/b:*?", LocalDate.of(2027, 1, 2)))
    }
}
