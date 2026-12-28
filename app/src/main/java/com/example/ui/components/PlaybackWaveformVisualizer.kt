package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateElevated
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Interactive audio waveform visualizer and tap/drag scrubber for recorded call playback.
 */
@Composable
fun PlaybackWaveformVisualizer(
  amplitudes: List<Float>,
  positionMs: Int,
  durationMs: Int,
  isPlaying: Boolean,
  isLoading: Boolean,
  isRealWaveform: Boolean,
  onSeek: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val safeDuration = durationMs.coerceAtLeast(1)
  val playbackFraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

  var isDragging by remember { mutableStateOf(false) }
  var dragFraction by remember { mutableFloatStateOf(playbackFraction) }
  val activeFraction = if (isDragging) dragFraction else playbackFraction
  val displayPositionMs =
    if (isDragging) (dragFraction * safeDuration).roundToInt() else positionMs.coerceIn(0, safeDuration)

  val transition = rememberInfiniteTransition(label = "waveform_anim")
  val playBreath by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = (Math.PI * 2.0).toFloat(),
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1600, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "play_breath_phase",
    )
  val shimmerPos by
    transition.animateFloat(
      initialValue = -0.25f,
      targetValue = 1.25f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1150, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "loading_shimmer_pos",
    )

  val bars =
    remember(amplitudes) {
      if (amplitudes.isNotEmpty()) amplitudes
      else List(48) { idx ->
        val envelope = 0.35f + 0.50f * sin((idx.toDouble() / 47.0) * Math.PI).toFloat()
        (0.18f + envelope * 0.45f * abs(sin(idx * 0.65)).toFloat()).coerceIn(0.14f, 0.85f)
      }
    }

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    BoxWithConstraints(
      modifier =
        Modifier.fillMaxWidth()
          .height(60.dp)
          .semantics {
            contentDescription =
              "অডিও ওয়েভফর্ম স্ক্রাবার, বর্তমান সময় ${formatWaveformMs(displayPositionMs)} / ${formatWaveformMs(safeDuration)}"
          }
          .testTag("playback_waveform_visualizer"),
    ) {
      val density = LocalDensity.current
      val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)

      // Floating timestamp tooltip while scrubbing
      if (isDragging) {
        val badgeWidthPx = with(density) { 54.dp.toPx() }
        val offsetX =
          (activeFraction * widthPx - badgeWidthPx / 2f)
            .coerceIn(0f, (widthPx - badgeWidthPx).coerceAtLeast(0f))
        Surface(
          color = EmeraldPrimary,
          shape = RoundedCornerShape(6.dp),
          modifier =
            Modifier.align(Alignment.TopStart)
              .offset { IntOffset(offsetX.roundToInt(), -with(density) { 6.dp.toPx() }.roundToInt()) }
              .testTag("waveform_scrub_tooltip"),
        ) {
          Text(
            text = formatWaveformMs(displayPositionMs),
            style =
              MaterialTheme.typography.labelSmall.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold,
              ),
            color = MidnightNavy,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }
      }

      Canvas(
        modifier =
          Modifier.fillMaxSize()
            .padding(vertical = 4.dp)
            .pointerInput(safeDuration) {
              detectTapGestures { offset ->
                val f = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                onSeek((f * safeDuration).roundToInt())
              }
            }
            .pointerInput(safeDuration) {
              detectHorizontalDragGestures(
                onDragStart = { offset ->
                  isDragging = true
                  dragFraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                },
                onDragEnd = {
                  val targetMs = (dragFraction * safeDuration).roundToInt()
                  isDragging = false
                  onSeek(targetMs)
                },
                onDragCancel = { isDragging = false },
                onHorizontalDrag = { change, _ ->
                  change.consume()
                  dragFraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                },
              )
            },
      ) {
        val totalWidth = size.width
        val totalHeight = size.height
        val centerY = totalHeight / 2f
        val barCount = bars.size.coerceAtLeast(1)
        val slotWidth = totalWidth / barCount
        val barWidth = (slotWidth * 0.58f).coerceIn(2.dp.toPx(), 6.dp.toPx())
        val cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
        val maxBarHeight = (totalHeight - 8.dp.toPx()).coerceAtLeast(12.dp.toPx())
        val minBarHeight = 4.dp.toPx()

        val playedBrush =
          Brush.verticalGradient(
            colors = listOf(EmeraldBright, EmeraldPrimary, EmeraldBright),
          )
        val activeHeadBrush =
          Brush.verticalGradient(
            colors = listOf(CyanSecondary, EmeraldBright, CyanSecondary),
          )
        val unplayedColor = SlateBorder.copy(alpha = 0.85f)
        val shimmerColor = CyanSecondary.copy(alpha = 0.55f)
        val trackLineColor = SlateElevated.copy(alpha = 0.7f)

        // Subtle center baseline
        drawLine(
          color = trackLineColor,
          start = Offset(0f, centerY),
          end = Offset(totalWidth, centerY),
          strokeWidth = 1.dp.toPx(),
        )

        val playheadX = activeFraction * totalWidth

        bars.forEachIndexed { idx, rawAmp ->
          val barCenterX = (idx + 0.5f) * slotWidth
          val barFraction = barCenterX / totalWidth
          val distFromHead = abs(barFraction - activeFraction)

          // Gentle live breathing boost around playhead while actively playing
          val breathBoost =
            if (isPlaying && !isLoading && distFromHead < 0.08f) {
              val proximity = (1f - distFromHead / 0.08f)
              val pulse =
                (sin((playBreath + idx * 0.6f).toDouble()).toFloat() * 0.5f + 0.5f) *
                  0.22f *
                  proximity
              pulse
            } else {
              0f
            }

          // Smooth sweep wave during audio extraction
          val loadingFactor =
            if (isLoading) {
              val shimmerDist = abs(barFraction - shimmerPos)
              val bump = (1f - (shimmerDist / 0.20f).coerceIn(0f, 1f))
              0.28f + bump * 0.52f
            } else {
              (rawAmp + breathBoost).coerceIn(0.08f, 1.0f)
            }

          val barHeight = (minBarHeight + loadingFactor * (maxBarHeight - minBarHeight))
          val topY = centerY - barHeight / 2f
          val leftX = barCenterX - barWidth / 2f

          val isPlayed = barCenterX <= playheadX
          val isNearHead = distFromHead < (slotWidth / totalWidth) * 1.4f

          when {
            isLoading -> {
              val dist = abs(barFraction - shimmerPos)
              val color =
                if (dist < 0.16f) shimmerColor
                else SlateBorder.copy(alpha = 0.55f)
              drawRoundRect(
                color = color,
                topLeft = Offset(leftX, topY),
                size = Size(barWidth, barHeight),
                cornerRadius = cornerRadius,
              )
            }
            isNearHead && (isPlaying || isDragging) -> {
              drawRoundRect(
                brush = activeHeadBrush,
                topLeft = Offset(leftX, topY),
                size = Size(barWidth, barHeight),
                cornerRadius = cornerRadius,
              )
            }
            isPlayed -> {
              drawRoundRect(
                brush = playedBrush,
                topLeft = Offset(leftX, topY),
                size = Size(barWidth, barHeight),
                cornerRadius = cornerRadius,
              )
            }
            else -> {
              drawRoundRect(
                color = unplayedColor,
                topLeft = Offset(leftX, topY),
                size = Size(barWidth, barHeight),
                cornerRadius = cornerRadius,
              )
            }
          }
        }

        // Playhead indicator line + top/bottom caps
        if (!isLoading) {
          val clampedHeadX = playheadX.coerceIn(2.dp.toPx(), (totalWidth - 2.dp.toPx()).coerceAtLeast(2.dp.toPx()))
          drawLine(
            color = Color.White.copy(alpha = if (isDragging) 0.95f else 0.78f),
            start = Offset(clampedHeadX, 1.dp.toPx()),
            end = Offset(clampedHeadX, totalHeight - 1.dp.toPx()),
            strokeWidth = if (isDragging) 2.5.dp.toPx() else 2.dp.toPx(),
          )
          drawCircle(
            color = if (isDragging) CyanSecondary else EmeraldBright,
            radius = if (isDragging) 5.dp.toPx() else 3.8.dp.toPx(),
            center = Offset(clampedHeadX, centerY),
          )
        }
      }
    }

    // Timestamps + waveform source badge
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = formatWaveformMs(displayPositionMs),
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
        color = if (isDragging) EmeraldBright else MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier =
          Modifier.background(
              color = if (isRealWaveform) EmeraldContainer.copy(alpha = 0.65f) else SlateElevated.copy(alpha = 0.65f),
              shape = RoundedCornerShape(50),
            )
            .padding(horizontal = 7.dp, vertical = 2.dp)
            .testTag("waveform_status_badge"),
      ) {
        Icon(
          imageVector = Icons.Rounded.GraphicEq,
          contentDescription = null,
          tint = if (isRealWaveform) EmeraldBright else TextSecondary,
          modifier = Modifier.size(12.dp),
        )
        Text(
          text =
            when {
              isLoading -> "ওয়েভফর্ম তৈরি হচ্ছে..."
              isRealWaveform -> "অডিও ওয়েভফর্ম"
              else -> "ট্যাপ/ড্র্যাগ করে শুনুন"
            },
          style = MaterialTheme.typography.labelSmall,
          color = if (isRealWaveform) EmeraldBright else TextSecondary,
        )
      }

      Text(
        text = formatWaveformMs(safeDuration),
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

private fun formatWaveformMs(ms: Int): String {
  val totalSec = (ms / 1000).coerceAtLeast(0)
  val hrs = totalSec / 3600
  val mins = (totalSec % 3600) / 60
  val secs = totalSec % 60
  return if (hrs > 0) {
    String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
  } else {
    String.format(Locale.US, "%02d:%02d", mins, secs)
  }
}
