package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.CallDirection
import com.example.model.CallRecording
import com.example.model.UploadStatus
import com.example.model.effectiveDisplayStatus
import com.example.model.isFirestoreSyncFailed
import com.example.model.isWebhookFailureOnly
import com.example.recording.AudioPlaybackManager
import com.example.ui.screens.formatDurationMmSs
import com.example.ui.screens.formatFileSize
import com.example.ui.screens.formatRecordingTimestamp
import com.example.ui.screens.highlightSearchMatches
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateCard
import com.example.ui.theme.SlateElevated

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordingItemCard(
  modifier: Modifier = Modifier,
  recording: CallRecording,
  deviceLabel: String,
  isFromCurrentDevice: Boolean,
  searchTokens: List<String>,
  selectedTagFilter: String?,
  isSelected: Boolean,
  isStarred: Boolean = false,
  isThisActiveAudio: Boolean,
  isLoadingAudio: Boolean,
  isPlaying: Boolean,
  speechBoostEnabled: Boolean,
  playbackSpeed: Float = 1.0f,
  positionMs: Int,
  durationMs: Int,
  waveformAmplitudes: List<Float> = emptyList(),
  isWaveformLoading: Boolean = false,
  isWaveformReal: Boolean = false,
  isUploading: Boolean,
  isSharing: Boolean = false,
  isDownloading: Boolean = false,
  onToggleSelect: () -> Unit,
  onToggleStar: () -> Unit = {},
  onTogglePlay: () -> Unit,
  onSeek: (Int) -> Unit,
  onSkipBackward: () -> Unit = {},
  onSkipForward: () -> Unit = {},
  onCycleSpeed: () -> Unit = {},
  onToggleSpeechBoost: () -> Unit,
  onShare: () -> Unit = {},
  onDownload: () -> Unit = {},
  onUpload: () -> Unit,
  onTagClick: (String) -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  val direction = CallDirection.safeValueOf(recording.callDirection)
  val status = recording.effectiveDisplayStatus(isUploading)

  val (badgeBg, badgeFg, statusShortLabel) =
    when (status) {
      UploadStatus.UPLOADED -> Triple(EmeraldContainer, EmeraldBright, "সিঙ্কড")
      UploadStatus.UPLOADING -> Triple(CyanContainer, CyanSecondary, "চলছে")
      UploadStatus.PENDING -> Triple(AmberContainer, AmberWarning, "অপেক্ষমাণ")
      UploadStatus.FAILED -> Triple(CoralContainer, CoralError, "ব্যর্থ")
    }

  val (directionIcon, directionAccent, directionBg) =
    when (direction) {
      CallDirection.OUTGOING ->
        Triple(Icons.AutoMirrored.Rounded.CallMade, EmeraldBright, EmeraldContainer)
      CallDirection.INCOMING ->
        Triple(Icons.AutoMirrored.Rounded.CallReceived, CyanSecondary, CyanContainer)
      CallDirection.MANUAL ->
        Triple(Icons.Rounded.Mic, AmberWarning, AmberContainer)
    }

  val hasContactName = recording.contactName.isNotBlank()
  val displayTitle =
    if (hasContactName) recording.contactName
    else recording.phoneNumber.ifBlank { "অজানা কল" }
  val formattedTimestamp =
    remember(recording.createdAt, recording.updatedAt) {
      formatRecordingTimestamp(recording.createdAt?.toDate() ?: recording.updatedAt?.toDate())
    }
  val hasWebAudio = recording.audioUrl.isNotBlank() || recording.audioChunkCount > 0L

  val cardInteraction = remember { MutableInteractionSource() }
  val isHovered by cardInteraction.collectIsHoveredAsState()
  val isPressed by cardInteraction.collectIsPressedAsState()
  var entered by remember(recording.id) { mutableStateOf(false) }
  LaunchedEffect(recording.id) { entered = true }
  val entryAlpha by
    animateFloatAsState(
      targetValue = if (entered) 1f else 0f,
      animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
      label = "recording_card_entry_alpha",
    )
  val cardScale by
    animateFloatAsState(
      targetValue =
        when {
          isPressed -> 0.986f
          isHovered -> 1.012f
          else -> 1f
        },
      animationSpec = spring(),
      label = "recording_card_scale",
    )

  val borderColor =
    when {
      isSelected -> EmeraldBright
      isThisActiveAudio -> EmeraldPrimary.copy(alpha = 0.72f)
      isStarred -> AmberWarning.copy(alpha = 0.45f)
      isHovered -> EmeraldBright.copy(alpha = 0.55f)
      else -> SlateBorder
    }

  Card(
    modifier =
      modifier
        .fillMaxWidth()
        .hoverable(interactionSource = cardInteraction)
        .graphicsLayer {
          alpha = entryAlpha
          scaleX = cardScale
          scaleY = cardScale
        }
        .border(
          width = if (isSelected || isThisActiveAudio) 1.5.dp else 1.dp,
          color = borderColor,
          shape = MaterialTheme.shapes.large,
        )
        .testTag("recording_card_${recording.id}"),
    shape = MaterialTheme.shapes.large,
    colors =
      CardDefaults.cardColors(
        containerColor = if (isSelected) EmeraldContainer.copy(alpha = 0.30f) else SlateCard
      ),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      // Header Row: Direction avatar + caller title + status pill + selection checkbox
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(
          modifier =
            Modifier.size(44.dp)
              .clip(CircleShape)
              .background(
                Brush.linearGradient(
                  listOf(directionBg, directionBg.copy(alpha = 0.65f))
                )
              )
              .border(1.dp, directionAccent.copy(alpha = 0.45f), CircleShape),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = directionIcon,
            contentDescription = direction.labelBn,
            tint = directionAccent,
            modifier = Modifier.size(22.dp),
          )
        }

        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          Text(
            text =
              highlightSearchMatches(
                text = displayTitle,
                tokens = searchTokens,
                highlightBg = EmeraldPrimary.copy(alpha = 0.28f),
                highlightFg = EmeraldBright,
              ),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = direction.labelBn,
            style = MaterialTheme.typography.labelMedium,
            color = directionAccent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Surface(
          color = badgeBg,
          shape = RoundedCornerShape(50),
          modifier = Modifier.border(1.dp, badgeFg.copy(alpha = 0.28f), RoundedCornerShape(50)),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector =
                when (status) {
                  UploadStatus.UPLOADED -> Icons.Rounded.CloudDone
                  UploadStatus.FAILED -> Icons.Rounded.ErrorOutline
                  else -> Icons.Rounded.CloudUpload
                },
              contentDescription = status.labelBn,
              modifier = Modifier.size(13.dp),
              tint = badgeFg,
            )
            Text(
              text = statusShortLabel,
              style = MaterialTheme.typography.labelMedium,
              color = badgeFg,
              maxLines = 1,
            )
          }
        }

        IconButton(
          onClick = onToggleStar,
          modifier =
            Modifier.minimumInteractiveComponentSize()
              .testTag("star_button_${recording.id}"),
        ) {
          Icon(
            imageVector = if (isStarred) Icons.Rounded.Star else Icons.Rounded.StarOutline,
            contentDescription = if (isStarred) "স্টার সরান" else "স্টার করুন",
            tint = if (isStarred) AmberWarning else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
          )
        }

        Checkbox(
          checked = isSelected,
          onCheckedChange = { onToggleSelect() },
          colors =
            CheckboxDefaults.colors(
              checkedColor = EmeraldPrimary,
              checkmarkColor = MidnightNavy,
              uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
          modifier =
            Modifier.minimumInteractiveComponentSize()
              .testTag("select_checkbox_${recording.id}"),
        )
      }

      // Structured Metadata Strip: phone number, timestamp, duration & file size
      Surface(
        color = MidnightNavy.copy(alpha = 0.50f),
        shape = MaterialTheme.shapes.medium,
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, SlateBorder.copy(alpha = 0.65f), MaterialTheme.shapes.medium),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (hasContactName && recording.phoneNumber.isNotBlank()) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Phone,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
              )
              Text(
                text =
                  highlightSearchMatches(
                    text = recording.phoneNumber,
                    tokens = searchTokens,
                    highlightBg = EmeraldPrimary.copy(alpha = 0.28f),
                    highlightFg = EmeraldBright,
                  ),
                style =
                  MaterialTheme.typography.labelMedium.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Medium,
                  ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
              modifier = Modifier.weight(1f),
            ) {
              Icon(
                imageVector = Icons.Rounded.AccessTime,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
              )
              Text(
                text = formattedTimestamp,
                style =
                  MaterialTheme.typography.labelMedium.copy(
                    fontFamily = MonoFontFamily
                  ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }

            Surface(
              color = SlateElevated,
              shape = RoundedCornerShape(8.dp),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.GraphicEq,
                  contentDescription = null,
                  tint = EmeraldBright,
                  modifier = Modifier.size(13.dp),
                )
                Text(
                  text =
                    "${formatDurationMmSs(recording.durationSeconds)} · ${formatFileSize(recording.fileSizeBytes)}",
                  style =
                    MaterialTheme.typography.labelSmall.copy(
                      fontFamily = MonoFontFamily,
                      fontWeight = FontWeight.SemiBold,
                    ),
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                )
              }
            }
          }
        }
      }

      // Device & Dual-Destination Sync Status Chips (Firestore + Website)
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        val fsFailed = recording.isFirestoreSyncFailed()
        val webhookFailedOnly = recording.isWebhookFailureOnly()
        Surface(
          color =
            when {
              hasWebAudio -> EmeraldContainer.copy(alpha = 0.55f)
              fsFailed -> CoralContainer.copy(alpha = 0.65f)
              else -> AmberContainer.copy(alpha = 0.55f)
            },
          shape = RoundedCornerShape(50),
          modifier = Modifier.testTag("firestore_chip_${recording.id}"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector =
                when {
                  hasWebAudio -> Icons.Rounded.CloudDone
                  fsFailed -> Icons.Rounded.ErrorOutline
                  else -> Icons.Rounded.CloudUpload
                },
              contentDescription = null,
              tint =
                when {
                  hasWebAudio -> EmeraldBright
                  fsFailed -> CoralError
                  else -> AmberWarning
                },
              modifier = Modifier.size(12.dp),
            )
            Text(
              text =
                when {
                  !isFromCurrentDevice && hasWebAudio -> "Firestore ✓ • প্লেযোগ্য"
                  !isFromCurrentDevice && fsFailed -> "Firestore ব্যর্থ"
                  !isFromCurrentDevice -> "অন্য ডিভাইস • সিঙ্ক বাকি"
                  hasWebAudio -> "Firestore ✓"
                  fsFailed -> "Firestore ব্যর্থ"
                  else -> "Firestore বাকি"
                },
              style = MaterialTheme.typography.labelSmall,
              color =
                when {
                  hasWebAudio -> EmeraldBright
                  fsFailed -> CoralError
                  else -> AmberWarning
                },
            )
          }
        }

        if (recording.webhookEndpoint.isNotBlank() || webhookFailedOnly) {
          val webOk = recording.httpResponseCode in 200..299
          val webFailed = (status == UploadStatus.FAILED && !webOk) || webhookFailedOnly
          Surface(
            color =
              when {
                webOk -> CyanContainer.copy(alpha = 0.65f)
                webFailed -> CoralContainer.copy(alpha = 0.65f)
                else -> AmberContainer.copy(alpha = 0.55f)
              },
            shape = RoundedCornerShape(50),
            modifier = Modifier.testTag("website_chip_${recording.id}"),
          ) {
            Text(
              text =
                when {
                  webOk -> "ওয়েবসাইট ✓"
                  webFailed ->
                    if (recording.httpResponseCode > 0) "ওয়েবসাইট HTTP ${recording.httpResponseCode}"
                    else "ওয়েবসাইট ব্যর্থ"
                  else -> "ওয়েবসাইট বাকি"
                },
              style = MaterialTheme.typography.labelSmall,
              color =
                when {
                  webOk -> CyanSecondary
                  webFailed -> CoralError
                  else -> AmberWarning
                },
              modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            )
          }
        }

        if (deviceLabel.isNotBlank()) {
          Surface(
            color = CyanContainer.copy(alpha = 0.65f),
            shape = RoundedCornerShape(50),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Smartphone,
                contentDescription = null,
                tint = CyanSecondary,
                modifier = Modifier.size(12.dp),
              )
              Text(
                text = if (isFromCurrentDevice) "এই ফোন • $deviceLabel" else deviceLabel,
                style = MaterialTheme.typography.labelSmall,
                color = CyanSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }

      if (recording.tags.isNotEmpty()) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          recording.tags.forEach { tag ->
            val isTagActive = selectedTagFilter.equals(tag, ignoreCase = true)
            Surface(
              color = if (isTagActive) EmeraldContainer else CyanContainer,
              shape = RoundedCornerShape(50),
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .border(
                    1.dp,
                    if (isTagActive) EmeraldBright else CyanSecondary.copy(alpha = 0.35f),
                    RoundedCornerShape(50),
                  )
                  .clip(RoundedCornerShape(50))
                  .clickable { onTagClick(tag) },
            ) {
              Text(
                text =
                  highlightSearchMatches(
                    text = "#$tag",
                    tokens = searchTokens,
                    highlightBg = EmeraldPrimary.copy(alpha = 0.28f),
                    highlightFg = EmeraldBright,
                  ),
                style = MaterialTheme.typography.labelSmall,
                color = if (isTagActive) EmeraldBright else CyanSecondary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }
        }
      }

      if (recording.notes.isNotBlank()) {
        Text(
          text =
            highlightSearchMatches(
              text = recording.notes,
              tokens = searchTokens,
              highlightBg = EmeraldPrimary.copy(alpha = 0.28f),
              highlightFg = EmeraldBright,
            ),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 3,
          overflow = TextOverflow.Ellipsis,
        )
      }

      AnimatedVisibility(
        visible = isThisActiveAudio,
        enter =
          slideInVertically(
            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
            initialOffsetY = { -it / 2 },
          ) +
            expandVertically(
              animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
              expandFrom = Alignment.Top,
            ) +
            fadeIn(animationSpec = tween(durationMillis = 220)),
        exit =
          slideOutVertically(
            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
            targetOffsetY = { -it / 3 },
          ) +
            shrinkVertically(
              animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
              shrinkTowards = Alignment.Top,
            ) +
            fadeOut(animationSpec = tween(durationMillis = 160)),
      ) {
        val playerPulseTransition = rememberInfiniteTransition(label = "player_border_pulse")
        val animatedBorderAlpha =
          if (isPlaying) {
            playerPulseTransition.animateFloat(
              initialValue = 0.28f,
              targetValue = 0.72f,
              animationSpec =
                infiniteRepeatable(
                  animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
                  repeatMode = RepeatMode.Reverse,
                ),
              label = "player_border_alpha",
            ).value
          } else {
            0.32f
          }
        Surface(
          color = MidnightNavy.copy(alpha = 0.80f),
          shape = MaterialTheme.shapes.medium,
          modifier =
            Modifier.fillMaxWidth()
              .testTag("active_audio_player_bar")
              .border(
                1.dp,
                EmeraldPrimary.copy(alpha = animatedBorderAlpha),
                MaterialTheme.shapes.medium,
              ),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                EqualizerPulseIndicator(isPlaying = isPlaying)
                Text(
                  text = if (isPlaying) "এখন চলছে" else "বিরতি",
                  style = MaterialTheme.typography.labelMedium,
                  color = EmeraldBright,
                  fontWeight = FontWeight.SemiBold,
                )
              }
              FilterChip(
                selected = speechBoostEnabled,
                onClick = onToggleSpeechBoost,
                label = {
                  Text(
                    text = if (speechBoostEnabled) "ভয়েস বুস্ট +14dB ✓" else "সাধারণ ভয়েস",
                    style = MaterialTheme.typography.labelSmall,
                  )
                },
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = EmeraldContainer,
                    selectedLabelColor = EmeraldBright,
                  ),
                modifier = Modifier.testTag("speech_boost_toggle"),
              )
            }
            Spacer(modifier = Modifier.height(6.dp))
            PlaybackWaveformVisualizer(
              amplitudes = waveformAmplitudes,
              positionMs = positionMs,
              durationMs = durationMs,
              isPlaying = isPlaying,
              isLoading = isWaveformLoading,
              isRealWaveform = isWaveformReal,
              onSeek = onSeek,
            )
            Row(
              modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                IconButton(
                  onClick = onSkipBackward,
                  modifier =
                    Modifier.minimumInteractiveComponentSize().testTag("skip_back_10s_button"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Replay10,
                    contentDescription = "১০ সেকেন্ড পেছনে",
                    tint = CyanSecondary,
                    modifier = Modifier.size(24.dp),
                  )
                }
                IconButton(
                  onClick = onTogglePlay,
                  modifier =
                    Modifier.minimumInteractiveComponentSize().testTag("player_play_pause_button"),
                ) {
                  Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "বিরতি" else "শুনুন",
                    tint = EmeraldBright,
                    modifier = Modifier.size(26.dp),
                  )
                }
                IconButton(
                  onClick = onSkipForward,
                  modifier =
                    Modifier.minimumInteractiveComponentSize().testTag("skip_forward_10s_button"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Forward10,
                    contentDescription = "১০ সেকেন্ড সামনে",
                    tint = CyanSecondary,
                    modifier = Modifier.size(24.dp),
                  )
                }
              }

              FilterChip(
                selected = kotlin.math.abs(playbackSpeed - 1.0f) > 0.01f,
                onClick = onCycleSpeed,
                label = {
                  Text(
                    text = "গতি ${AudioPlaybackManager.formatSpeedLabel(playbackSpeed)}",
                    style =
                      MaterialTheme.typography.labelSmall.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                      ),
                  )
                },
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = CyanContainer,
                    selectedLabelColor = CyanSecondary,
                  ),
                modifier = Modifier.minimumInteractiveComponentSize().testTag("playback_speed_chip"),
              )
            }
          }
        }
      }

      if (recording.serverResponse.isNotBlank()) {
        val isFailedResponse = status == UploadStatus.FAILED
        Surface(
          color = if (isFailedResponse) CoralContainer.copy(alpha = 0.55f) else MidnightNavy.copy(alpha = 0.6f),
          shape = MaterialTheme.shapes.small,
          modifier =
            Modifier.fillMaxWidth()
              .then(
                if (isFailedResponse) {
                  Modifier.border(1.dp, CoralError.copy(alpha = 0.45f), MaterialTheme.shapes.small)
                } else {
                  Modifier
                }
              ),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            if (isFailedResponse) {
              Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = CoralError,
                modifier = Modifier.size(14.dp),
              )
            }
            Text(
              text =
                if (recording.httpResponseCode > 0) "HTTP ${recording.httpResponseCode}: ${recording.serverResponse}"
                else recording.serverResponse,
              style = MaterialTheme.typography.labelSmall,
              color = if (isFailedResponse) CoralError else MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }

      // Action bar
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedButton(
            onClick = onTogglePlay,
            enabled = !isLoadingAudio,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("play_button_${recording.id}"),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
          ) {
            if (isLoadingAudio) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = EmeraldBright,
                strokeWidth = 2.dp,
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("লোড...", color = EmeraldBright, maxLines = 1)
            } else {
              Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "বিরতি" else "শুনুন",
                tint = EmeraldBright,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(if (isPlaying) "থামান" else "শুনুন", color = EmeraldBright, maxLines = 1)
            }
          }

          val needsCloudSync = recording.audioUrl.isBlank() && recording.audioChunkCount == 0L
          val isFailedUpload = status == UploadStatus.FAILED
          Button(
            onClick = onUpload,
            enabled = !isUploading,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("upload_button_${recording.id}"),
            shape = RoundedCornerShape(12.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = if (isFailedUpload) CoralError else SlateElevated,
                contentColor = if (isFailedUpload) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSurface,
              ),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
          ) {
            if (isUploading) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = CyanSecondary,
                strokeWidth = 2.dp,
              )
            } else {
              Icon(
                imageVector = if (isFailedUpload) Icons.Rounded.Refresh else Icons.Rounded.CloudUpload,
                contentDescription = if (isFailedUpload) "আবার চেষ্টা করুন" else "ওয়েবসাইটে পাঠান",
                tint = if (isFailedUpload) MaterialTheme.colorScheme.onError else CyanSecondary,
                modifier = Modifier.size(18.dp),
              )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text =
                when {
                  isFailedUpload -> "রিট্রাই"
                  needsCloudSync -> "সিঙ্ক"
                  status == UploadStatus.UPLOADED -> "আবার"
                  else -> "আপলোড"
                },
              fontWeight = if (isFailedUpload) FontWeight.Bold else FontWeight.Medium,
              maxLines = 1,
            )
          }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = onDownload,
            enabled = !isDownloading,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("download_button_${recording.id}"),
          ) {
            if (isDownloading) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = EmeraldBright,
                strokeWidth = 2.dp,
              )
            } else {
              Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = "অডিও ডাউনলোড করুন",
                tint = EmeraldBright,
                modifier = Modifier.size(20.dp),
              )
            }
          }
          IconButton(
            onClick = onShare,
            enabled = !isSharing,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("share_button_${recording.id}"),
          ) {
            if (isSharing) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = CyanSecondary,
                strokeWidth = 2.dp,
              )
            } else {
              Icon(
                imageVector = Icons.Rounded.Share,
                contentDescription = "অডিও শেয়ার করুন",
                tint = CyanSecondary,
                modifier = Modifier.size(20.dp),
              )
            }
          }
          IconButton(
            onClick = onEdit,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("edit_button_${recording.id}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Edit,
              contentDescription = "তথ্য এডিট করুন",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
          }
          IconButton(
            onClick = onDelete,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("delete_button_${recording.id}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.DeleteOutline,
              contentDescription = "রেকর্ডিং মুছুন",
              tint = CoralError,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun EqualizerPulseIndicator(isPlaying: Boolean) {
  val transition = rememberInfiniteTransition(label = "audio_eq_pulse")
  val durations = remember { listOf(420, 340, 480, 380, 460) }
  val animatedHeights =
    durations.mapIndexed { idx, duration ->
      val liveTarget =
        if (isPlaying) {
          transition.animateFloat(
            initialValue = 0.24f,
            targetValue = 1f,
            animationSpec =
              infiniteRepeatable(
                animation = tween(durationMillis = duration, delayMillis = idx * 60),
                repeatMode = RepeatMode.Reverse,
              ),
            label = "eq_bar_$idx",
          ).value
        } else {
          0.26f
        }
      animateFloatAsState(
        targetValue = liveTarget,
        animationSpec = tween(durationMillis = if (isPlaying) 90 else 220),
        label = "eq_bar_smooth_$idx",
      ).value
    }

  val pulseScale =
    if (isPlaying) {
      transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.24f,
        animationSpec =
          infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
          ),
        label = "eq_halo_scale",
      ).value
    } else {
      1f
    }

  val pulseAlpha =
    if (isPlaying) {
      transition.animateFloat(
        initialValue = 0.65f,
        targetValue = 0f,
        animationSpec =
          infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
          ),
        label = "eq_halo_alpha",
      ).value
    } else {
      0f
    }

  Box(contentAlignment = Alignment.Center, modifier = Modifier.size(40.dp)) {
    Box(
      modifier =
        Modifier.size(36.dp)
          .graphicsLayer {
            scaleX = pulseScale
            scaleY = pulseScale
            alpha = pulseAlpha
          }
          .border(1.5.dp, EmeraldBright, RoundedCornerShape(10.dp))
    )
    Box(
      contentAlignment = Alignment.BottomCenter,
      modifier =
        Modifier.size(36.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(EmeraldPrimary.copy(alpha = if (isPlaying) 0.18f else 0.10f))
          .border(
            1.dp,
            EmeraldPrimary.copy(alpha = if (isPlaying) 0.6f else 0.3f),
            RoundedCornerShape(10.dp),
          )
          .padding(horizontal = 5.dp, vertical = 7.dp),
    ) {
      Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        modifier = Modifier.height(20.dp),
      ) {
        animatedHeights.forEachIndexed { idx, fraction ->
          Box(
            modifier =
              Modifier.width(3.dp)
                .height((18f * fraction).dp)
                .clip(RoundedCornerShape(50))
                .background(if (idx % 2 == 0) EmeraldBright else CyanSecondary)
          )
        }
      }
    }
  }
}
