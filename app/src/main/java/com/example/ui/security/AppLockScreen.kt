package com.example.ui.security

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateCard
import com.example.ui.theme.SlateElevated

@Composable
fun AppLockScreen(
  biometricEnabled: Boolean,
  onVerifyPin: (String) -> Boolean,
  onUnlocked: () -> Unit,
) {
  val context = LocalContext.current
  val canUseBiometric =
    remember(context, biometricEnabled) {
      biometricEnabled && AppLockController.canUseBiometricOrDeviceCredential(context)
    }

  var enteredPin by remember { mutableStateOf("") }
  var errorText by remember { mutableStateOf<String?>(null) }

  fun attemptPinVerify(candidate: String) {
    if (onVerifyPin(candidate)) {
      errorText = null
      enteredPin = ""
      onUnlocked()
    } else {
      errorText = "ভুল PIN দিয়েছেন — আবার চেষ্টা করুন"
      enteredPin = ""
    }
  }

  LaunchedEffect(canUseBiometric) {
    if (canUseBiometric) {
      AppLockController.launchBiometricPrompt(
        context = context,
        onSuccess = onUnlocked,
        onFailureOrFallback = { msg -> if (!msg.isNullOrBlank()) errorText = msg },
      )
    }
  }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(
          Brush.verticalGradient(
            colors = listOf(MidnightNavy, SlateCard.copy(alpha = 0.92f), MidnightNavy)
          )
        )
        .safeDrawingPadding()
        .padding(horizontal = 24.dp, vertical = 20.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().widthIn(max = 380.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
      Surface(
        shape = CircleShape,
        color = EmeraldContainer.copy(alpha = 0.55f),
        modifier =
          Modifier.size(72.dp).border(1.5.dp, EmeraldBright.copy(alpha = 0.6f), CircleShape),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = "CallSync লক করা আছে",
            tint = EmeraldBright,
            modifier = Modifier.size(34.dp),
          )
        }
      }

      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = "CallSync সুরক্ষিত",
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.Bold,
          textAlign = TextAlign.Center,
        )
        Text(
          text = "কল রেকর্ডিং ও ভল্ট খুলতে আপনার ৪-৬ সংখ্যার PIN দিন",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
      }

      // PIN dots indicator
      Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 6.dp).testTag("app_lock_dots"),
      ) {
        val slots = maxOf(4, enteredPin.length.coerceAtMost(6))
        repeat(slots) { idx ->
          val filled = idx < enteredPin.length
          Box(
            modifier =
              Modifier.size(16.dp)
                .clip(CircleShape)
                .background(if (filled) EmeraldBright else SlateElevated)
                .border(
                  1.5.dp,
                  when {
                    errorText != null -> CoralError
                    filled -> EmeraldBright
                    else -> SlateBorder
                  },
                  CircleShape,
                )
          )
        }
      }

      AnimatedVisibility(visible = errorText != null) {
        Text(
          text = errorText.orEmpty(),
          style = MaterialTheme.typography.bodyMedium,
          color = CoralError,
          textAlign = TextAlign.Center,
        )
      }

      // Tactile Numeric Keypad
      val rows =
        listOf(
          listOf("1", "2", "3"),
          listOf("4", "5", "6"),
          listOf("7", "8", "9"),
        )
      Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        rows.forEach { row ->
          Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            row.forEach { digit ->
              PinKeyButton(
                label = digit,
                testTag = "pin_key_$digit",
                onClick = {
                  errorText = null
                  if (enteredPin.length < 6) {
                    val next = enteredPin + digit
                    enteredPin = next
                    if (next.length >= 4 && onVerifyPin(next)) {
                      enteredPin = ""
                      onUnlocked()
                    } else if (next.length == 6) {
                      errorText = "ভুল PIN দিয়েছেন — আবার চেষ্টা করুন"
                      enteredPin = ""
                    }
                  }
                },
              )
            }
          }
        }

        Row(
          horizontalArrangement = Arrangement.spacedBy(18.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (canUseBiometric) {
            PinIconButton(
              contentDescription = "ফিঙ্গারপ্রিন্ট বা স্ক্রিন লক দিয়ে খুলুন",
              icon = Icons.Rounded.Fingerprint,
              tint = CyanSecondary,
              testTag = "pin_unlock_biometric",
              onClick = {
                AppLockController.launchBiometricPrompt(
                  context = context,
                  onSuccess = onUnlocked,
                  onFailureOrFallback = { msg -> if (!msg.isNullOrBlank()) errorText = msg },
                )
              },
            )
          } else {
            Spacer(modifier = Modifier.size(68.dp))
          }

          PinKeyButton(
            label = "0",
            testTag = "pin_key_0",
            onClick = {
              errorText = null
              if (enteredPin.length < 6) {
                val next = enteredPin + "0"
                enteredPin = next
                if (next.length >= 4 && onVerifyPin(next)) {
                  enteredPin = ""
                  onUnlocked()
                } else if (next.length == 6) {
                  errorText = "ভুল PIN দিয়েছেন — আবার চেষ্টা করুন"
                  enteredPin = ""
                }
              }
            },
          )

          PinIconButton(
            contentDescription = "মুছুন",
            icon = Icons.AutoMirrored.Rounded.Backspace,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            testTag = "pin_backspace",
            onClick = {
              errorText = null
              if (enteredPin.isNotEmpty()) {
                enteredPin = enteredPin.dropLast(1)
              }
            },
          )
        }
      }

      if (enteredPin.length >= 4) {
        FilledTonalButton(
          onClick = { attemptPinVerify(enteredPin) },
          modifier =
            Modifier.fillMaxWidth(0.75f)
              .height(48.dp)
              .minimumInteractiveComponentSize()
              .testTag("pin_submit_button"),
          shape = RoundedCornerShape(14.dp),
        ) {
          Icon(Icons.Rounded.Check, contentDescription = null, tint = EmeraldBright)
          Text(
            text = "  আনলক করুন",
            color = EmeraldBright,
            fontWeight = FontWeight.SemiBold,
          )
        }
      }
    }
  }
}

@Composable
private fun PinKeyButton(
  label: String,
  testTag: String,
  onClick: () -> Unit,
) {
  Surface(
    color = SlateCard,
    shape = CircleShape,
    modifier =
      Modifier.size(68.dp)
        .clip(CircleShape)
        .border(1.dp, SlateBorder, CircleShape)
        .clickable(onClick = onClick)
        .testTag(testTag),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Text(
        text = label,
        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFontFamily),
        fontWeight = FontWeight.SemiBold,
      )
    }
  }
}

@Composable
private fun PinIconButton(
  contentDescription: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  tint: androidx.compose.ui.graphics.Color,
  testTag: String,
  onClick: () -> Unit,
) {
  Surface(
    color = SlateElevated.copy(alpha = 0.7f),
    shape = CircleShape,
    modifier =
      Modifier.size(68.dp)
        .clip(CircleShape)
        .border(1.dp, SlateBorder.copy(alpha = 0.7f), CircleShape)
        .clickable(onClick = onClick)
        .testTag(testTag),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = tint,
        modifier = Modifier.size(26.dp),
      )
    }
  }
}
