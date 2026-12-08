package com.minseo.piyakbank.ui

import android.content.ActivityNotFoundException
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import android.graphics.Typeface
import com.minseo.piyakbank.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.minseo.piyakbank.core.Garden
import com.minseo.piyakbank.core.Places
import com.minseo.piyakbank.core.RoomActivity
import com.minseo.piyakbank.core.Spot
import com.minseo.piyakbank.core.Spots
import com.minseo.piyakbank.platform.PhotoResult
import com.minseo.piyakbank.platform.PhotoStatus
import com.minseo.piyakbank.platform.PhotoViewModel
import com.minseo.piyakbank.platform.PiyakViewModel
import com.minseo.piyakbank.platform.UiState
import com.minseo.piyakbank.scene.PiyakRoomView
import java.time.LocalDate

/**
 * What the home screen has open over the chick's place: the place list, the spots (갈 곳) and
 * the sheet of the spot the chick walked to. Kept above the room panel, so a rotation that
 * moves the panel to the other column leaves the open sheet as it was.
 */
@Stable
internal class PlaceVisit {
    var places by mutableStateOf(false)
    var spots by mutableStateOf(false)
    /** The decor spot whose shelf is open, by its kind. */
    var shop by mutableStateOf<String?>(null)
    /** `cart` or `vending`. */
    var stand by mutableStateOf<String?>(null)
    var garden by mutableStateOf(false)
    /** Something was bought, set out or moved at the open shelf: the chick looks at it afterwards. */
    var changed by mutableStateOf(false)
    /** The taller panel, seen from further back. */
    var wide by mutableStateOf(false)
    /** Photos taken so far: each one strikes the next pose. */
    var shots by mutableIntStateOf(0)
    /** The panel's scene, while it is on screen. Never saved. */
    var view: PiyakRoomView? = null
    /** Counts the camera's flashes: [PhotoFlash] whitens the place each time it goes up. Never saved. */
    var flashes by mutableIntStateOf(0)
    /** Sends the chick to a spot picked in 갈 곳; set by [PlaceVisitHost]. Never saved. */
    var pick: (Spot) -> Unit = {}
    /** True while the 갈 곳 button shows the popover itself through [SpotPopover]. Never saved. */
    var popoverAtButton by mutableStateOf(false)

    companion object {
        val Saver = listSaver<PlaceVisit, Any?>(
            save = { listOf(it.places, it.spots, it.shop, it.stand, it.garden, it.changed, it.wide, it.shots) },
            restore = { saved ->
                PlaceVisit().apply {
                    places = saved[0] as Boolean; spots = saved[1] as Boolean; shop = saved[2] as String?
                    stand = saved[3] as String?; garden = saved[4] as Boolean; changed = saved[5] as Boolean
                    wide = saved[6] as Boolean; shots = saved[7] as Int
                }
            },
        )
    }
}

/**
 * 갈 곳's popover, for the 갈 곳 button: call it inside the button's own `Box` so the popover
 * opens to its left with the arrow pointing at it. It shows while `visit.spots` is on.
 */
@Composable
internal fun SpotPopover(visit: PlaceVisit, ui: UiState) {
    DisposableEffect(visit) {
        visit.popoverAtButton = true
        onDispose { visit.popoverAtButton = false }
    }
    val data = ui.data ?: return
    if (visit.spots) SpotPicker(Places.stored(ui.settings.place, data.ledger), ui, anchor = null,
        onPick = { spot -> visit.spots = false; visit.pick(spot) }, onDismiss = { visit.spots = false })
}

/**
 * The camera's flash as on iPhone: white over the place that fades in 0.45 s when a photo is
 * taken. Put it over the scene and under the stickers, the size of the panel. It takes no touches.
 */
@Composable
internal fun PhotoFlash(visit: PlaceVisit, modifier: Modifier = Modifier) {
    val white = remember { Animatable(0f) }
    var seen by remember { mutableIntStateOf(visit.flashes) }
    val flashes = visit.flashes
    LaunchedEffect(flashes) {
        if (flashes == seen) return@LaunchedEffect
        seen = flashes
        white.snapTo(.85f)
        white.animateTo(0f, tween(450, easing = CubicBezierEasing(0f, 0f, .58f, 1f)))
    }
    Spacer(modifier.clearAndSetSemantics {}.drawBehind { if (white.value > 0f) drawRect(Color.White.copy(alpha = white.value)) })
}

/** The sheets of `visit`, and what the chick does when it gets to a spot. */
@Composable
internal fun PlaceVisitHost(visit: PlaceVisit, ui: UiState, viewModel: PiyakViewModel) {
    val data = ui.data ?: return
    val context = LocalContext.current
    // The print is lettered like the rest of the app.
    val lettering = remember(context) { runCatching { ResourcesCompat.getFont(context, R.font.jua_regular) }.getOrNull() ?: Typeface.DEFAULT_BOLD }
    val place = Places.stored(ui.settings.place, data.ledger)
    val current by rememberUpdatedState(place)
    val lively by rememberUpdatedState(ui.settings.animationEnabled)
    val photos: PhotoViewModel = viewModel()
    val photo by photos.status.collectAsStateWithLifecycle()
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri -> photos.save(uri) }
    // iOS: a success tap for what is done at a place, a light one as the camera goes off.
    val haptic = rememberHaptic()
    var noSaver by rememberSaveable { mutableStateOf(false) }

    val arrived: (Spot) -> Unit = remember(visit, photos, haptic) { { spot ->
        val here = current
        val scene = visit.view
        // The place may have changed while the chick was on its way.
        if (Spots.spot(spot.kind, here.id) == spot) when (SpotOpens.of(spot.kind)) {
            SpotOpens.shop -> { visit.changed = false; visit.shop = spot.kind.name }
            SpotOpens.cart -> visit.stand = "cart"
            SpotOpens.vending -> visit.stand = "vending"
            SpotOpens.garden -> visit.garden = true
            SpotOpens.photo -> if (scene != null) {
                haptic(HapticFeedbackType.ContextClick)
                scene.takePhoto(visit.shots++) { picture ->
                    if (picture != null) {
                        // With motion reduced (here or in the system) there is no flash and no pause before the print.
                        val moving = lively && Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
                        if (moving) visit.flashes++
                        photos.develop(picture, here.title, LocalDate.now(), lettering, revealAfterMillis = if (moving) 700L else 0L)
                    } else scene.onActivityChanged?.invoke("사진을 찍지 못했어요. 다시 해 볼까?")
                }
            }
            SpotOpens.roast -> { scene?.roast(); haptic(HapticFeedbackType.Confirm) }
            SpotOpens.sniff -> { scene?.sniff(); haptic(HapticFeedbackType.Confirm) }
            SpotOpens.bubbles -> { scene?.blowBubbles(); haptic(HapticFeedbackType.Confirm) }
            SpotOpens.hammock -> { scene?.napInHammock(); haptic(HapticFeedbackType.Confirm) }
            SpotOpens.nap -> { scene?.spend(RoomActivity.rest, 16f); haptic(HapticFeedbackType.Confirm) }
            SpotOpens.stargaze -> { scene?.spend(RoomActivity.stargaze, 12f); haptic(HapticFeedbackType.Confirm) }
        }
    } }

    // The chick walks to the picked spot; `arrived` opens it there.
    val go: (Spot) -> Unit = remember(visit, arrived) { { spot ->
        val scene = visit.view
        if (scene != null) scene.go(spot) { arrived(spot) } else arrived(spot)
    } }
    SideEffect { visit.pick = go }

    if (visit.places) PlacePickerSheet(ui, viewModel) { visit.places = false }
    // Normally the 갈 곳 button shows the popover (SpotPopover); this is for a home screen without it.
    if (visit.spots && !visit.popoverAtButton) SpotPicker(place, ui, anchor = null,
        onPick = { spot -> visit.spots = false; go(spot) }, onDismiss = { visit.spots = false })

    val shelf = visit.shop?.let { kind -> Spots.spots(place.id).firstOrNull { it.kind.name == kind } }
    // A shelf that this place does not have (the place changed under it) is closed.
    if (visit.shop != null && shelf == null) SideEffect { visit.shop = null; visit.changed = false }
    if (shelf != null) SpotShopSheet(shelf, place, ui, viewModel, onChange = { visit.changed = true }, onDismiss = {
        visit.shop = null
        if (visit.changed) visit.view?.go(shelf, admire = true) else visit.view?.resumeWalk()
        visit.changed = false
    })
    visit.stand?.let { stand ->
        // Only the street has the cart and the machine.
        if (place.id != "street") SideEffect { visit.stand = null }
        else SnackStallSheet(stand, ui, viewModel, onServed = { snack -> visit.stand = null; visit.view?.eat(snack); haptic(HapticFeedbackType.Confirm) },
            onDismiss = { visit.stand = null; visit.view?.resumeWalk() })
    }
    if (visit.garden) {
        if (place.id != Garden.PLACE) SideEffect { visit.garden = false }
        else GardenSheet(ui, viewModel, onPlanted = { crop -> visit.garden = false; visit.view?.plant(crop); haptic(HapticFeedbackType.Confirm) },
            onHarvested = { crop -> visit.garden = false; visit.view?.harvest(crop); haptic(HapticFeedbackType.Confirm) },
            onDismiss = { visit.garden = false; visit.view?.resumeWalk() })
    }
    if (photo.print != null) PhotoSheet(photo, onSave = {
        try { saveAs.launch(photoFileName(photo.title, photo.day ?: LocalDate.now())) }
        catch (_: ActivityNotFoundException) { noSaver = true }
    }, onDismiss = photos::close, onFailureSeen = photos::dismissFailure)
    if (noSaver) IosAlert("저장하지 못했어요", "사진 파일을 저장할 앱을 찾지 못했어요.", listOf(IosAction("확인", bold = true) {}), onDismiss = { noSaver = false })
}

/**
 * iPhone's `PiyakPhotoSheet`: the print of the photo just taken on a full-height sheet. It leaves
 * the app only when it is saved, to where the user picks.
 */
@Composable
internal fun PhotoSheet(status: PhotoStatus, onSave: () -> Unit, onDismiss: () -> Unit, onFailureSeen: () -> Unit) {
    val print = status.print ?: return
    val picture = remember(print) { print.asImageBitmap() }
    val saved = status.result == PhotoResult.SAVED
    // A success tap once the file is written, as on iPhone; not again when the sheet comes back after a rotation.
    val haptic = rememberHaptic()
    var heard by remember { mutableStateOf(status.result) }
    LaunchedEffect(status.result) {
        if (status.result == PhotoResult.SAVED && heard != PhotoResult.SAVED) haptic(HapticFeedbackType.Confirm)
        heard = status.result
    }
    IosSheet("찰칵! 삐약이 사진", onDismiss, leading = SheetAction("닫기", enabled = !status.writing, onClick = onDismiss), dismissible = !status.writing,
        contentPadding = PaddingValues(20.dp), spacing = 16.dp, bottomBar = {
            GameButton(onClick = onSave, enabled = !status.writing && !saved, modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
                Text(if (saved) "사진을 저장했어요" else "사진 파일로 저장")
            }
        }) {
        Image(picture, contentDescription = "${status.title}에서 찍은 삐약이 사진", contentScale = ContentScale.Fit,
            modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 360.dp).fillMaxWidth().aspectRatio(print.width.toFloat() / print.height))
        Text("사진은 저장할 때만 앱 밖으로 나가요. 저장할 위치는 직접 골라요.", style = FormCaption, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
    if (status.result == PhotoResult.FAILED) IosAlert("저장하지 못했어요", "사진 파일을 쓰지 못했어요. 저장할 위치와 남은 공간을 확인한 뒤 다시 해 보세요.",
        listOf(IosAction("확인", bold = true) {}), onDismiss = onFailureSeen)
}
