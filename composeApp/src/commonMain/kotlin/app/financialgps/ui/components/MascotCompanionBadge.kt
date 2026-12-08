package app.financialgps.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.*
import app.financialgps.domain.MascotMood
import app.financialgps.domain.MascotMood.*
import app.financialgps.ui.navigation.RegisterWorkspaceModal
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
internal fun BudgetBuddyMascot(mood: MascotMood, modifier: Modifier) {
    val colors = LocalAppColors.current
    val ink = Color(0xFF57372F)
    val fur = if (colors.isDark) Color(0xFFF0B699) else Color(0xFFE7A985)
    val muzzle = Color(0xFFFBE4C9)
    val accent = lerp(fur, colors.primary, 0.45f)
    Canvas(modifier) {
        scale(size.width / 64f, size.height / 64f, Offset.Zero) {
            // Keep face, elbows, and raised paws inside the same square at every size.
            outlinedOval(ink, fur, 18f, 37f, 28f, 23f)
            when (mood) {
                HAPPY_RELAXED -> outlinedOval(ink, fur, 45f, 31f, 13f, 19f)
                CELEBRATING -> {
                    outlinedOval(ink, fur, 5f, 28f, 13f, 21f)
                    outlinedOval(ink, fur, 46f, 28f, 13f, 21f)
                }
                else -> Unit
            }
            rotate(if (mood == COZY_RESTING) -9f else 0f, Offset(32f, 26f)) {
                outlinedOval(ink, fur, 10f, 5f, 15f, 15f)
                outlinedOval(ink, fur, 39f, 5f, 15f, 15f)
                ellipse(accent, 14f, 9f, 7f, 7f)
                ellipse(accent, 43f, 9f, 7f, 7f)
                outlinedOval(ink, fur, 10f, 10f, 44f, 36f)
                ellipse(muzzle, 21f, 29f, 22f, 13f)
                ellipse(ink, 29f, 29f, 6f, 4f)

                for (x in listOf(23f, 41f)) {
                    when (mood) {
                        COZY_RESTING -> curve(ink, x - 3f, 24f, x, 29f, x + 3f, 24f)
                        CELEBRATING -> curve(ink, x - 3f, 26f, x, 20f, x + 3f, 26f)
                        CURIOUS_SEARCHING -> {
                            drawCircle(muzzle, 3.1f, Offset(x, 25f))
                            drawCircle(ink, 1.9f, Offset(x + .8f, 25f))
                        }
                        else -> drawCircle(ink, 1.9f, Offset(x, 24.5f))
                    }
                    ellipse(accent, x - 4f, 29f, 5f, 3.4f)
                }
                when (mood) {
                    CAREFUL_SAVING -> {
                        drawLine(ink, Offset(20f, 20f), Offset(26f, 21.5f), 1.5f, StrokeCap.Round)
                        drawLine(ink, Offset(38f, 21.5f), Offset(44f, 20f), 1.5f, StrokeCap.Round)
                        drawLine(ink, Offset(30f, 37f), Offset(34f, 37f), 1.6f, StrokeCap.Round)
                    }
                    CELEBRATING -> {
                        ellipse(ink, 27f, 34f, 10f, 6f)
                        ellipse(accent, 29.5f, 37.5f, 5f, 2f)
                    }
                    CURIOUS_SEARCHING -> {
                        curve(ink, 20f, 20.5f, 23f, 16.5f, 26f, 19.5f)
                        ellipse(ink, 30.5f, 35f, 3f, 4f)
                    }
                    else -> curve(ink, 27.5f, 35.5f, 32f, 41f, 36.5f, 35.5f)
                }
            }
            when (mood) {
                CURIOUS_SEARCHING -> {
                    outlinedOval(ink, fur, 47f, 17f, 10f, 27f)
                    rotate(-15f, Offset(45f, 17f)) { outlinedOval(ink, fur, 36f, 12f, 18f, 10f) }
                }
                CAREFUL_SAVING -> {
                    outlinedOval(ink, fur, 20f, 46f, 13f, 11f)
                    outlinedOval(ink, fur, 31f, 46f, 13f, 11f)
                }
                COZY_RESTING, HAPPY_RELAXED -> {
                    outlinedOval(ink, fur, 14f, 47f, 14f, 11f)
                    outlinedOval(ink, fur, 36f, 47f, 14f, 11f)
                }
                CELEBRATING -> Unit
            }
        }
    }
}

private fun DrawScope.ellipse(color: Color, x: Float, y: Float, width: Float, height: Float) =
    drawOval(color, Offset(x, y), Size(width, height))

private fun DrawScope.outlinedOval(ink: Color, fill: Color, x: Float, y: Float, width: Float, height: Float) {
    ellipse(ink, x, y, width, height)
    ellipse(fill, x + 1.6f, y + 1.6f, width - 3.2f, height - 3.2f)
}

private fun DrawScope.curve(ink: Color, x: Float, y: Float, cx: Float, cy: Float, endX: Float, endY: Float) {
    val path = Path().apply {
        moveTo(x, y)
        quadraticTo(cx, cy, endX, endY)
    }
    drawPath(path, ink, style = Stroke(1.6f, cap = StrokeCap.Round))
}

internal data class MascotMessage(val owner: Any, val text: String, val anchor: Rect)

internal class MascotSpeech {
    var message by mutableStateOf<MascotMessage?>(null)

    fun close(owner: Any) {
        if (message?.owner === owner) message = null
    }
}

internal val LocalMascotSpeech = staticCompositionLocalOf<MascotSpeech?> { null }

@Composable
internal fun MascotCompanionBadge(mood: MascotMood, avatarSize: Dp, modifier: Modifier = Modifier) {
    val speech = LocalMascotSpeech.current
    val owner = remember { Any() }
    var anchor by remember { mutableStateOf<Rect?>(null) }
    var tap by remember { mutableIntStateOf(0) }
    val bounce = remember { Animatable(1f) }
    LaunchedEffect(tap) {
        if (tap > 0) {
            bounce.animateTo(1.12f, tween(110))
            bounce.animateTo(1f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium))
        }
    }
    DisposableEffect(speech, owner) { onDispose { speech?.close(owner) } }

    Box(modifier.size(maxOf(48.dp, avatarSize)), contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().clip(CircleShape)
            .onGloballyPositioned { coordinates ->
                val bounds = coordinates.boundsInRoot()
                anchor = bounds
                val current = speech?.message
                if (current?.owner === owner && current.anchor != bounds) speech.message = current.copy(anchor = bounds)
            }
            .semantics {
                contentDescription = mood.description
                speech?.message?.takeIf { it.owner === owner }?.let { stateDescription = it.text }
            }
            .clickable(role = Role.Button, onClickLabel = "Hear from Buddy") {
                if (speech != null) anchor?.let { speech.message = MascotMessage(owner, mood.speech, it) }
                tap++
            }, contentAlignment = Alignment.Center) {
            BudgetBuddyMascot(mood, Modifier.size(avatarSize).graphicsLayer {
                scaleX = bounce.value
                scaleY = bounce.value
            })
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun MascotSpeechOverlay(speech: MascotSpeech) {
    val message = speech.message ?: return
    val close = { speech.close(message.owner) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val colors = LocalAppColors.current
    RegisterWorkspaceModal(close)
    BackHandler(onBack = close)
    LaunchedEffect(message.owner) {
        delay(4_000)
        close()
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().pointerInput(message.owner) { detectTapGestures { close() } })
        Layout(
            content = {
                Surface(onClick = close,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    shape = RoundedCornerShape(12.dp), color = colors.surfaceContainer,
                    contentColor = colors.onSurface, border = BorderStroke(1.dp, colors.outlineVariant),
                    shadowElevation = 4.dp) {
                    Text(message.text, Modifier.padding(12.dp), style = LocalAppTypography.current.bodySm)
                }
            },
            modifier = Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() },
        ) { nodes, constraints ->
            val inset = 12.dp.roundToPx()
            val gap = 6.dp.roundToPx()
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val maximum = minOf(256.dp.roundToPx(), (width - inset * 2).coerceAtLeast(0))
            val bubble = nodes.single().measure(Constraints(maxWidth = maximum, maxHeight = height))
            val x = (message.anchor.center.x - origin.x - bubble.width / 2).roundToInt()
                .coerceIn(inset, (width - inset - bubble.width).coerceAtLeast(inset))
            val below = (message.anchor.bottom - origin.y).roundToInt() + gap
            val y = if (below + bubble.height <= height - inset) below
                else (message.anchor.top - origin.y - gap - bubble.height).roundToInt().coerceAtLeast(inset)
            layout(width, height) { bubble.place(x, y) }
        }
    }
}
