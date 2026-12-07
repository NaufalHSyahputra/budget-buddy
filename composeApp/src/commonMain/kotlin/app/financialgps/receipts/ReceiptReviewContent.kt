package app.financialgps.receipts

import app.financialgps.ui.components.SingleLineText
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.financialgps.resources.Res
import app.financialgps.resources.ph_x
import app.financialgps.ui.components.AppBottomSheet
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.HeaderButton
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography

@Composable
internal fun ReceiptLoadingSheet(onClose: () -> Unit) {
    AppBottomSheet(true, onDismissRequest = onClose, paneLabel = "Reading receipt") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.md), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            SingleLineText("Reading receipt...", Modifier.weight(1f).padding(end = AppSpacing.md), style = LocalAppTypography.current.titleMd)
            HeaderButton(Res.drawable.ph_x, "Cancel receipt scan", onClose)
        }
    }
}

@Composable
internal fun ReceiptReviewContent(review: ReceiptReview, needsAmount: Boolean, onView: () -> Unit) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val parsed = review.parsed
    val source = when {
        parsed.institution == null -> "Scanned Receipt"
        parsed.institution == "QRIS" -> "Detected · QRIS"
        parsed.isQris -> "Detected · ${parsed.institution} · QRIS"
        else -> "Detected · ${parsed.institution}"
    }
    FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.sm, spacing = AppSpacing.sm, containerColor = colors.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            review.image?.let { bitmap ->
                Image(bitmap, "Receipt thumbnail", Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
            }
            SingleLineText(source, Modifier.weight(1f).padding(end = AppSpacing.md), style = typography.labelMd, color = colors.onPrimaryContainer)
            if (review.image != null) SecondaryAction("View Receipt", onView)
        }
        if (needsAmount) Text("Couldn't read the amount—please enter it below", style = typography.bodySm)
        parsed.warning?.let {
            Text(it, Modifier.fillMaxWidth().background(colors.warningContainer, RoundedCornerShape(8.dp)).padding(AppSpacing.sm),
                color = colors.onWarningContainer, style = typography.bodySm)
        }
    }
}

@Composable
internal fun ReceiptLightbox(bitmap: androidx.compose.ui.graphics.ImageBitmap, onClose: () -> Unit) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    var scale by remember { mutableFloatStateOf(1f) }
    var position by remember { mutableStateOf(Offset.Zero) }
    val gestures = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 8f)
        position = if (scale == 1f) Offset.Zero else position + pan
    }
    Column(Modifier.fillMaxSize().background(colors.surface).safeDrawingPadding().padding(AppSpacing.md)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SingleLineText("Receipt", Modifier.weight(1f).padding(end = AppSpacing.md), style = typography.titleMd)
            SecondaryAction("Zoom Out", {
                scale = (scale / 1.4f).coerceAtLeast(1f)
                if (scale == 1f) position = Offset.Zero
            }, enabled = scale > 1f)
            SecondaryAction("Zoom In", { scale = (scale * 1.4f).coerceAtMost(8f) }, enabled = scale < 8f)
            HeaderButton(Res.drawable.ph_x, "Close receipt", onClose)
        }
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().transformable(gestures), contentAlignment = Alignment.Center) {
            Image(bitmap, "Receipt preview", Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = position.x
                translationY = position.y
            }, contentScale = ContentScale.Fit)
        }
    }
}
