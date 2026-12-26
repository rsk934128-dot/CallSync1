package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.CallRecording
import com.example.recording.PlaybackState
import com.example.recording.RepeatMode
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SlateCard
import com.example.ui.theme.SlateElevated
import java.util.Locale

@Composable
fun NowPlayingQueueBar(
  activeRecording: CallRecording,
  playbackState: PlaybackState,
  onTogglePlayPause: () -> Unit,
  onSkipPrevious: () -> Unit,
  onSkipNext: () -> Unit,
  onToggleAutoPlayNext: () -> Unit,
  onCycleRepeatMode: () -> Unit,
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isLoading = playbackState.loadingRecordingId == activeRecording.id
  val isPlaying = playbackState.playing && playbackState.activeRecordingId == activeRecording.id
  val titleLabel =
    activeRecording.contactName.ifBlank { activeRecording.phoneNumber.ifBlank { "কল রেকর্ডিং" } }
  val progressFraction =
    if (playbackState.durationMs > 0) {
      (playbackState.positionMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
      0f
    }

  Surface(
    color = SlateCard,
    shape = RoundedCornerShape(18.dp),
    shadowElevation = 6.dp,
    modifier =
      modifier
        .fillMaxWidth()
        .border(1.dp, EmeraldPrimary.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
        .testTag("now_playing_queue_bar"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Surface(
          color = EmeraldContainer,
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.size(34.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.GraphicEq,
            contentDescription = null,
            tint = EmeraldBright,
            modifier = Modifier.padding(7.dp),
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = titleLabel,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text =
              "${formatMsMmSs(playbackState.positionMs)} / ${formatMsMmSs(playbackState.durationMs)} • ${playbackState.repeatMode.labelBn}",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
            color = CyanSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        IconButton(
          onClick = onClose,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("stop_playback_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "প্লেব্যাক বন্ধ করুন",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
          )
        }
      }

      LinearProgressIndicator(
        progress = { progressFraction },
        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)),
        color = EmeraldPrimary,
        trackColor = SlateElevated,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = onSkipPrevious,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("skip_previous_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.SkipPrevious,
              contentDescription = "আগের কল",
              tint = MaterialTheme.colorScheme.onSurface,
            )
          }

          IconButton(
            onClick = onTogglePlayPause,
            modifier =
              Modifier.minimumInteractiveComponentSize().testTag("now_playing_toggle_button"),
          ) {
            if (isLoading) {
              CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.dp,
                color = EmeraldBright,
              )
            } else {
              Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "পজ করুন" else "চালু করুন",
                tint = EmeraldBright,
                modifier = Modifier.size(28.dp),
              )
            }
          }

          IconButton(
            onClick = onSkipNext,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("skip_next_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.SkipNext,
              contentDescription = "পরের কল",
              tint = MaterialTheme.colorScheme.onSurface,
            )
          }

          IconButton(
            onClick = onCycleRepeatMode,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("repeat_mode_button"),
          ) {
            Icon(
              imageVector =
                if (playbackState.repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne
                else Icons.Rounded.Repeat,
              contentDescription = playbackState.repeatMode.labelBn,
              tint =
                when (playbackState.repeatMode) {
                  RepeatMode.OFF -> MaterialTheme.colorScheme.onSurfaceVariant
                  RepeatMode.ONE -> EmeraldBright
                  RepeatMode.ALL -> CyanSecondary
                },
            )
          }
        }

        FilterChip(
          selected = playbackState.autoPlayNext,
          onClick = onToggleAutoPlayNext,
          label = {
            Text(
              text = if (playbackState.autoPlayNext) "অটো-পরবর্তী ✓" else "অটো-পরবর্তী",
              style = MaterialTheme.typography.labelSmall,
              maxLines = 1,
            )
          },
          colors =
            FilterChipDefaults.filterChipColors(
              selectedContainerColor = CyanContainer,
              selectedLabelColor = CyanSecondary,
            ),
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("autoplay_next_toggle"),
        )
      }
    }
  }
}

private fun formatMsMmSs(ms: Int): String {
  val totalSec = (ms / 1000).coerceAtLeast(0)
  val m = totalSec / 60
  val s = totalSec % 60
  return String.format(Locale.US, "%02d:%02d", m, s)
}
