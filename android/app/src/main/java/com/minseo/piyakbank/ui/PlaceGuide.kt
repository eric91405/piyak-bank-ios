package com.minseo.piyakbank.ui

import com.minseo.piyakbank.core.AppState
import com.minseo.piyakbank.core.Catalog
import com.minseo.piyakbank.core.DecorSlot
import com.minseo.piyakbank.core.Garden
import com.minseo.piyakbank.core.Spot
import java.time.LocalDate

/** What opens, or what the chick does, once it has walked to a spot (갈 곳). */
@Suppress("EnumEntryName")
internal enum class SpotOpens {
    /** A shelf for the spot's decor slots. */
    shop,
    cart, vending, garden, photo,
    /** Done at once, with nothing to choose. */
    roast, sniff, bubbles, hammock, nap, stargaze;

    companion object {
        fun of(kind: Spot.Kind): SpotOpens = when (kind) {
            Spot.Kind.snackStall -> cart
            Spot.Kind.vending -> vending
            Spot.Kind.garden -> garden
            Spot.Kind.photo -> photo
            Spot.Kind.campfire -> roast
            Spot.Kind.flowers -> sniff
            Spot.Kind.bubbles -> bubbles
            Spot.Kind.hammock -> hammock
            Spot.Kind.bed -> nap
            Spot.Kind.telescope -> stargaze
            Spot.Kind.furniture, Spot.Kind.floorProp, Spot.Kind.wall, Spot.Kind.rug,
            Spot.Kind.outfitShop, Spot.Kind.placeProp -> shop
        }
    }
}

/** What is at a spot now, for the list: the piece set out there, or that it is empty. */
internal fun spotDetail(spot: Spot, data: AppState): String? {
    fun equipped(slot: DecorSlot) = data.owned.firstOrNull { it.equipped && Catalog.find(it.catalogId)?.slot == slot }?.let { Catalog.find(it.catalogId)?.name }
    return when (spot.kind) {
        Spot.Kind.garden -> Garden.planting(data)?.let { if (it.isReady) "${it.crop.name} 다 자랐어요! 수확하러 가요" else "${it.crop.name} 자라는 중" }
        Spot.Kind.furniture, Spot.Kind.floorProp, Spot.Kind.rug, Spot.Kind.placeProp ->
            spot.slots.firstOrNull()?.let { slot -> equipped(slot)?.let { "지금: $it" } ?: "비어 있어요 · ${spot.caption}" }
        // The room theme is always set, so only the wall decoration is named.
        Spot.Kind.wall -> equipped(DecorSlot.wallDeco)?.let { "지금: $it · 방 테마도 골라요" }
        else -> null
    }
}

/** True when the plot's crop waits to be picked: the spot list and its button show a dot. */
internal fun harvestWaits(place: String, data: AppState): Boolean = place == Garden.PLACE && Garden.planting(data)?.isReady == true

internal object GardenText {
    fun stage(stage: Int) = when { stage < 1 -> "씨앗"; stage == 1 -> "새싹"; stage == 2 -> "쑥쑥 자라는 중"; else -> "수확할 때예요" }
    fun hours(millis: Long) = "${millis / 3_600_000}시간"
    /** Minutes rounded up, so a crop is never said to be ready a moment early. */
    fun duration(millis: Long): String {
        val minutes = (maxOf(0L, millis) + 59_999) / 60_000
        return if (minutes < 60) "${minutes}분" else if (minutes % 60 == 0L) "${minutes / 60}시간" else "${minutes / 60}시간 ${minutes % 60}분"
    }
}

/** The suggested name of a saved print: no spaces, and the day it was taken. */
internal fun photoFileName(place: String, day: LocalDate): String =
    "삐약뱅크_${place.filterNot { it.isWhitespace() || it in "/\\:*?\"<>|" }}_$day.png"
