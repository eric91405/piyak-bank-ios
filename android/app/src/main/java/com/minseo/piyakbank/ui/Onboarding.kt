package com.minseo.piyakbank.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minseo.piyakbank.R
import com.minseo.piyakbank.core.EarningsCalculator
import com.minseo.piyakbank.platform.UiState

/**
 * The first launch, as on iPhone: the four-page guide, then 마지막 준비 for the wage.
 * Nothing is saved until 삐약이 만나러 가기.
 */
@Composable
internal fun Onboarding(ui: UiState, onStart: (Int) -> Unit) {
    var setup by rememberSaveable { mutableStateOf(false) }
    var privacy by rememberSaveable { mutableStateOf(false) }
    // Back from 마지막 준비 returns to the guide's last page rather than its first.
    var cameBack by rememberSaveable { mutableStateOf(false) }
    var wage by rememberSaveable { mutableStateOf(ui.settings.wage.toString()) }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (!setup) {
            UsageGuide(ui, replay = false, initialPage = if (cameBack) GuidePage.entries.lastIndex else 0) { setup = true }
        } else {
            BackHandler(!privacy) { setup = false; cameBack = true }
            BackHandler(privacy) { privacy = false }
            // Each page keeps its scroll position while the other is shown, as in the iPhone's NavigationStack.
            val pages = rememberSaveableStateHolder()
            AnimatedContent(privacy, transitionSpec = { pushTransition(targetState) }, label = "setup") { reading ->
                pages.SaveableStateProvider(reading) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        if (reading) Box(Modifier.fillMaxSize().safeDrawingPadding()) { PrivacyPolicyPage { privacy = false } }
                        else FinalSetup(ui, wage, { wage = it }, onPrivacy = { privacy = true }, onStart = onStart)
                    }
                }
            }
        }
    }
}

/** 마지막 준비: the chick, the wage field and its notes, with 삐약이 만나러 가기 fixed at the bottom. */
@Composable
private fun FinalSetup(ui: UiState, wage: String, onWage: (String) -> Unit, onPrivacy: () -> Unit, onStart: (Int) -> Unit) {
    val focus = LocalFocusManager.current
    val value = wage.toIntOrNull()
    val valid = value != null && value in 1..EarningsCalculator.maximumWage
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TitleBar("마지막 준비")
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(painterResource(R.drawable.app_mascot), null, Modifier.height(140.dp), contentScale = ContentScale.Fit)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("이제, 함께 시작해요", style = TextStyle(fontFamily = Jua, fontSize = 34.sp, lineHeight = 41.sp),
                        color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
                    Text("예상 수익을 계산할\n기본 시급을 알려주세요.", style = FormBody, color = secondary, textAlign = TextAlign.Center)
                }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("기본 시급", style = TextStyle(fontFamily = Jua, fontSize = 19.sp, lineHeight = 24.sp), color = MaterialTheme.colorScheme.onBackground)
                    Row(
                        Modifier.fillMaxWidth().sticker(MaterialTheme.colorScheme.surface, radius = 18.dp, depth = 3.dp).padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val field = TextStyle(fontFamily = Jua, fontSize = 28.sp, lineHeight = 34.sp)
                        BasicTextField(
                            value = wage, onValueChange = { onWage(it.filter(Char::isDigit).take(8)) },
                            modifier = Modifier.weight(1f).semantics { contentDescription = "기본 시급, 원" },
                            singleLine = true, textStyle = field.copy(color = MaterialTheme.colorScheme.onSurface),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                            cursorBrush = SolidColor(accent()),
                            decorationBox = { inner ->
                                Box {
                                    if (wage.isEmpty()) Text("시급", style = field, color = secondary)
                                    inner()
                                }
                            },
                        )
                        Text("원 / 시간", style = FormBody, color = secondary)
                    }
                    Text("1~1,000,000원 · 나중에 설정에서 바꿀 수 있어요.\n시급은 예상 수익에만 반영되며 꾸미기 포인트에는 영향을 주지 않아요.",
                        style = FormCaption, color = secondary)
                    if (!valid) Text("1~1,000,000원 사이의 숫자를 입력해 주세요.", style = FormCaption, color = accent())
                }
                Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Security, null, Modifier.size(16.dp).padding(top = 1.dp), tint = secondary)
                    Text("회원가입과 광고 없이 사용해요.\n근무 기록을 개발자 서버로 보내지 않아요.", style = FormFootnote, color = secondary)
                }
                Text("예상 수익은 세금·수당을 반영하지 않아요. 포인트는 현금이나 금융 자산이 아니며, 현금 전환·송금·인출 기능은 없어요.",
                    style = FormCaption, color = secondary, modifier = Modifier.fillMaxWidth())
                // A plain link in the page's text colour, as the iPhone's NavigationLink here.
                Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onPrivacy).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    Text("개인정보 처리방침 확인", style = FormSubheadline, color = MaterialTheme.colorScheme.onBackground)
                }
            }
        }
        Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.TopCenter) {
            GameButton(
                onClick = { if (valid) { focus.clearFocus(); onStart(value!!) } },
                enabled = valid && !ui.busy,
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 16.dp),
            ) { Text("삐약이 만나러 가기") }
        }
    }
}
