package com.fenleon.passes.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.thelightphone.lp3Keyboard.ui.LayoutOptions
import com.thelightphone.lp3Keyboard.ui.viewmodel.EnQwertyLp3KeyboardViewModel
import com.thelightphone.lp3Keyboard.ui.viewmodel.Lp3KeyboardViewModel
import com.thelightphone.lp3Keyboard.ui.viewmodel.TextFieldKeyboardCallback
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightBottomBar
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.LocalHapticsEnabled
import com.thelightphone.sdk.ui.defaultKeyboardOptions
import com.thelightphone.sdk.ui.designVerticalPxToDp
import com.thelightphone.sdk.ui.designVerticalPxToSp
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.keyboard.LightEmbeddedLp3Keyboard
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * The Notes editor — the Chats-composer input: the draft sits above an
 * embedded LP3 keyboard in small paragraph text, vertically centered while it
 * fits and scrolling to the newest line when it outgrows the panel, with
 * tap/drag cursor placement and the LP3 underline. Return inserts a newline,
 * the emoji key is on, the voice key off. SAVE stays in the keyboard's
 * bottom-bar slot (the stock editor's placement). Result: the trimmed text
 * ("" clears the field).
 */
class NotesEditorScreen(
    sealedActivity: SealedLightActivity,
    private val initial: String,
) : SimpleLightScreen<String>(sealedActivity) {

    @Composable
    override fun Content() {
        val themeColors by LightThemeController.colors.collectAsState()
        val keyboardOptionsFlow = remember {
            MutableStateFlow(defaultKeyboardOptions())
        }
        val textState = rememberTextFieldState(initial)
        val buzz = rememberHapticBuzz()
        val capsTarget = remember { mutableStateOf<Lp3KeyboardViewModel<*>?>(null) }
        val keyboardCallback = remember(textState) {
            TextFieldKeyboardCallback(
                state = textState,
                singleLine = false,
                onHaptic = { buzz() },
                onCapsModeChange = { caps -> capsTarget.value?.setCapsMode(caps) },
            )
        }
        val keyboardViewModel = remember(keyboardCallback) {
            EnQwertyLp3KeyboardViewModel<Unit>(
                keyboardCallback,
                keyboardOptionsFlow = keyboardOptionsFlow,
                optionsForLayout = { LayoutOptions(displayCloseButton = !it.isRootLayout) },
            )
        }
        capsTarget.value = keyboardViewModel
        LaunchedEffect(keyboardCallback) {
            snapshotFlow { textState.selection to textState.text.toString() }
                .collect { keyboardCallback.updateCapsMode() }
        }

        var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
        val colors = LightThemeTokens.colors
        val inputStyle = LightThemeTokens.typography.paragraph
            .copy(color = colors.content)
            .scaledForScreenHeight()

        LightTheme(colors = themeColors) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LightThemeTokens.colors.background),
            ) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(
                        icon = LightIcons.BACK,
                        onClick = { goBack() },
                        contentDescription = "Back without saving",
                    ),
                    center = LightTopBarCenter.Text(text = "Edit Notes"),
                    modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 2f.gridUnitsAsDp()),
                ) {
                    val scrollState = rememberScrollState()
                    LaunchedEffect(Unit) {
                        snapshotFlow { scrollState.maxValue }
                            .distinctUntilChanged()
                            .collect { max -> if (max > 0) scrollState.scrollTo(max) }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight()
                            .verticalScroll(scrollState),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        // The draft + cursor live in their own Box so tap /
                        // drag-to-place reads text-relative coordinates.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        textLayout?.let { layout ->
                                            textState.edit {
                                                selection =
                                                    TextRange(layout.getOffsetForPosition(down.position))
                                            }
                                        }
                                        drag(down.id) { change ->
                                            val delta = change.position - change.previousPosition
                                            // Only mostly-horizontal drags move
                                            // the cursor; vertical drags stay
                                            // free for scrolling.
                                            if (abs(delta.y) <= abs(delta.x)) {
                                                textLayout?.let { layout ->
                                                    textState.edit {
                                                        selection = TextRange(
                                                            layout.getOffsetForPosition(change.position),
                                                        )
                                                    }
                                                }
                                                change.consume()
                                            }
                                        }
                                    }
                                },
                        ) {
                            BasicText(
                                text = textState.text.toString(),
                                style = inputStyle,
                                onTextLayout = { textLayout = it },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            textLayout?.let { layout ->
                                val cursorPos = textState.selection.min
                                    .coerceIn(0, layout.layoutInput.text.length)
                                val rect = layout.getCursorRect(cursorPos)
                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset(rect.left.toInt(), rect.top.toInt()) }
                                        .width(2.dp)
                                        .height(with(LocalDensity.current) { rect.height.toDp() })
                                        .background(colors.content),
                                )
                            }
                        }
                        Spacer(Modifier.height(0.5f.gridUnitsAsDp()))
                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3f.designVerticalPxToDp())
                                .background(colors.content),
                        )
                    }
                }
                LightEmbeddedLp3Keyboard(
                    viewModel = keyboardViewModel,
                    additionalBottomHeight = 5f.gridUnitsAsDp(),
                    bottomBar = {
                        LightBottomBar(
                            items = listOf(
                                LightBarButton.Text(
                                    text = "SAVE",
                                    onClick = { goBack(textState.text.toString().trim()) },
                                ),
                            ),
                        )
                    },
                )
            }
        }
    }
}

/**
 * Passes-local copy of the SDK's internal text-height scaling: upstream keeps
 * `TextStyle.scaledForScreenHeight()` internal, but its math is public
 * ([designVerticalPxToSp]) — same result, no SDK change needed (same helper
 * as the Chats composer).
 */
@Composable
private fun TextStyle.scaledForScreenHeight(): TextStyle {
    @Composable fun TextUnit.scaled(): TextUnit =
        if (this == TextUnit.Unspecified) this else value.designVerticalPxToSp()
    return copy(
        fontSize = fontSize.scaled(),
        lineHeight = lineHeight.scaled(),
        letterSpacing = letterSpacing.scaled(),
    )
}

/** The app's gesture buzz — the same LongPress-type click [lightClickable]
 *  gives, gated by [LocalHapticsEnabled]. */
@Composable
private fun rememberHapticBuzz(): () -> Unit {
    val haptic = LocalHapticFeedback.current
    val enabled = rememberUpdatedState(LocalHapticsEnabled.current)
    return remember(haptic) {
        {
            if (enabled.value) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
}
