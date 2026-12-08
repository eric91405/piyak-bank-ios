package com.minseo.piyakbank.ui

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.res.ResourcesCompat
import android.graphics.Typeface
import com.minseo.piyakbank.R
import androidx.compose.ui.unit.dp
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

/** The sheets of `visit`, and what the chick does when it gets to a spot. */
@Composable
internal fun PlaceVisitHost(visit: PlaceVisit, ui: UiState, viewModel: PiyakViewModel) {
    val data = ui.data ?: return
    val context = LocalContext.current
    // The print is lettered like the rest of the app.
    val lettering = remember(context) { runCatching { ResourcesCompat.getFont(context, R.font.jua_regular) }.getOrNull() ?: Typeface.DEFAULT_BOLD }
    val place = Places.stored(ui.settings.place, data.ledger)
    val current by rememberUpdatedState(place)
    val photos: PhotoViewModel = viewModel()
    val photo by photos.status.collectAsStateWithLifecycle()
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri -> photos.save(uri) }

    val arrived: (Spot) -> Unit = remember(visit, photos) { { spot ->
        val here = current
        val scene = visit.view
        // The place may have changed while the chick was on its way.
        if (Spots.spot(spot.kind, here.id) == spot) when (SpotOpens.of(spot.kind)) {
            SpotOpens.shop -> { visit.changed = false; visit.shop = spot.kind.name }
            SpotOpens.cart -> visit.stand = "cart"
            SpotOpens.vending -> visit.stand = "vending"
            SpotOpens.garden -> visit.garden = true
            SpotOpens.photo -> scene?.takePhoto(visit.shots++) { picture ->
                if (picture != null) photos.develop(picture, here.title, LocalDate.now(), lettering)
                else scene.onActivityChanged?.invoke("사진을 찍지 못했어요. 다시 해 볼까?")
            }
            SpotOpens.roast -> scene?.roast()
            SpotOpens.sniff -> scene?.sniff()
            SpotOpens.bubbles -> scene?.blowBubbles()
            SpotOpens.hammock -> scene?.napInHammock()
            SpotOpens.nap -> scene?.spend(RoomActivity.rest, 16f)
            SpotOpens.stargaze -> scene?.spend(RoomActivity.stargaze, 12f)
        }
    } }

    if (visit.places) PlacePickerSheet(ui, viewModel) { visit.places = false }
    if (visit.spots) SpotPickerSheet(place, ui, onPick = { spot ->
        visit.spots = false
        val scene = visit.view
        if (scene != null) scene.go(spot) { arrived(spot) } else arrived(spot)
    }, onDismiss = { visit.spots = false })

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
        else SnackStallSheet(stand, ui, viewModel, onServed = { snack -> visit.stand = null; visit.view?.eat(snack) },
            onDismiss = { visit.stand = null; visit.view?.resumeWalk() })
    }
    if (visit.garden) {
        if (place.id != Garden.PLACE) SideEffect { visit.garden = false }
        else GardenSheet(ui, viewModel, onPlanted = { crop -> visit.garden = false; visit.view?.plant(crop) },
            onHarvested = { crop -> visit.garden = false; visit.view?.harvest(crop) },
            onDismiss = { visit.garden = false; visit.view?.resumeWalk() })
    }
    if (photo.print != null) PhotoSheet(photo, onSave = {
        try { saveAs.launch(photoFileName(photo.title, photo.day ?: LocalDate.now())) }
        catch (_: ActivityNotFoundException) { Toast.makeText(context, "파일 저장 앱을 찾지 못했어요.", Toast.LENGTH_LONG).show() }
    }, onDismiss = photos::close)
}

/** The print of the photo just taken. It leaves the app only when it is saved, to where the user picks. */
@Composable
internal fun PhotoSheet(status: PhotoStatus, onSave: () -> Unit, onDismiss: () -> Unit) {
    val print = status.print ?: return
    val picture = remember(print) { print.asImageBitmap() }
    val saved = status.result == PhotoResult.SAVED
    SheetDialog("찰칵! 삐약이 사진", onDismiss, enabled = !status.writing, bottomBar = {
        GameButton(onClick = onSave, enabled = !status.writing && !saved, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Icon(if (saved) Icons.Rounded.Check else Icons.Rounded.SaveAlt, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (saved) "사진을 저장했어요" else if (status.writing) "저장하는 중이에요" else "사진 파일로 저장")
        }
        if (status.result == PhotoResult.FAILED) ErrorText("저장하지 못했어요. 저장 위치와 공간을 확인해 주세요.")
        Text("사진은 저장할 때만 앱 밖으로 나가요. 저장할 위치는 직접 골라요.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }) {
        Image(picture, contentDescription = "${status.title}에서 찍은 삐약이 사진", contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().aspectRatio(print.width.toFloat() / print.height))
    }
}
