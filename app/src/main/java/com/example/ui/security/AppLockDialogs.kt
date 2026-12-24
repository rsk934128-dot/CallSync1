package com.example.ui.security

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateCard

@Composable
fun AppLockSettingsCard(
  appLockEnabled: Boolean,
  biometricEnabled: Boolean,
  onToggleAppLock: (Boolean) -> Unit,
  onToggleBiometric: (Boolean) -> Unit,
  onOpenChangePinDialog: () -> Unit,
  onLockNow: () -> Unit,
) {
  val context = LocalContext.current
  val deviceSupportsBiometric =
    remember(context) { AppLockController.canUseBiometricOrDeviceCredential(context) }

  Card(
    modifier =
      Modifier.fillMaxWidth()
        .border(1.dp, SlateBorder, MaterialTheme.shapes.large)
        .testTag("app_lock_card"),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = SlateCard),
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = if (appLockEnabled) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
            contentDescription = null,
            tint = if (appLockEnabled) EmeraldBright else CyanSecondary,
          )
          Column {
            Text(
              text = "অ্যাপ লক ও গোপনীয়তা",
              style = MaterialTheme.typography.titleMedium,
            )
            Text(
              text =
                if (appLockEnabled) "অ্যাপ খুলতে PIN বা ফিঙ্গারপ্রিন্ট সুরক্ষা চালু আছে"
                else "অন্য কেউ আপনার কল রেকর্ডিং না দেখার জন্য PIN ও ফিঙ্গারপ্রিন্ট লক চালু করুন",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Switch(
          checked = appLockEnabled,
          onCheckedChange = onToggleAppLock,
          modifier = Modifier.testTag("app_lock_switch"),
          colors =
            SwitchDefaults.colors(
              checkedThumbColor = MidnightNavy,
              checkedTrackColor = EmeraldPrimary,
            ),
        )
      }

      if (appLockEnabled) {
        if (deviceSupportsBiometric) {
          Surface(
            color = MidnightNavy.copy(alpha = 0.65f),
            shape = MaterialTheme.shapes.medium,
            modifier =
              Modifier.fillMaxWidth()
                .border(1.dp, SlateBorder.copy(alpha = 0.7f), MaterialTheme.shapes.medium),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Fingerprint,
                contentDescription = null,
                tint = if (biometricEnabled) EmeraldBright else CyanSecondary,
              )
              Column(modifier = Modifier.weight(1f)) {
                Text("ফিঙ্গারপ্রিন্ট / স্ক্রিন লক আনলক", style = MaterialTheme.typography.labelLarge)
                Text(
                  text = "PIN-এর পাশাপাশি দ্রুত বায়োমেট্রিক দিয়ে অ্যাপ খুলুন",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = biometricEnabled,
                onCheckedChange = onToggleBiometric,
                modifier = Modifier.testTag("app_lock_biometric_switch"),
                colors =
                  SwitchDefaults.colors(
                    checkedThumbColor = MidnightNavy,
                    checkedTrackColor = EmeraldPrimary,
                  ),
              )
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(
            onClick = onOpenChangePinDialog,
            modifier =
              Modifier.weight(1f)
                .minimumInteractiveComponentSize()
                .testTag("change_app_pin_button"),
            shape = RoundedCornerShape(12.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Password,
              contentDescription = null,
              tint = CyanSecondary,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("PIN পরিবর্তন", color = CyanSecondary)
          }

          Button(
            onClick = onLockNow,
            modifier =
              Modifier.weight(1f)
                .minimumInteractiveComponentSize()
                .testTag("lock_now_inline_button"),
            shape = RoundedCornerShape(12.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = EmeraldContainer,
                contentColor = EmeraldBright,
              ),
          ) {
            Icon(
              imageVector = Icons.Rounded.Lock,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("এখনই লক করুন", fontWeight = FontWeight.SemiBold)
          }
        }
      }
    }
  }
}

@Composable
fun SetupAppLockPinDialog(
  isUpdatingExisting: Boolean,
  biometricAvailable: Boolean,
  initialBiometricChecked: Boolean,
  onDismiss: () -> Unit,
  onConfirmPin: (pin: String, enableBiometric: Boolean) -> Unit,
) {
  var pin by remember { mutableStateOf("") }
  var confirmPin by remember { mutableStateOf("") }
  var enableBio by remember { mutableStateOf(initialBiometricChecked) }
  var errorMsg by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(if (isUpdatingExisting) "অ্যাপ লক PIN পরিবর্তন" else "নতুন অ্যাপ লক PIN সেট করুন")
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "৪ থেকে ৬ সংখ্যার একটি গোপন PIN দিন। অ্যাপ ছাড়লেই এটি স্বয়ংক্রিয়ভাবে লক হয়ে যাবে।",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = pin,
          onValueChange = { raw ->
            val digits = raw.filter { it.isDigit() }.take(6)
            pin = digits
            errorMsg = null
          },
          label = { Text("নতুন PIN (৪–৬ সংখ্যা)") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
          modifier = Modifier.fillMaxWidth().testTag("setup_pin_input"),
        )
        OutlinedTextField(
          value = confirmPin,
          onValueChange = { raw ->
            val digits = raw.filter { it.isDigit() }.take(6)
            confirmPin = digits
            errorMsg = null
          },
          label = { Text("পুনরায় PIN লিখুন") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
          modifier = Modifier.fillMaxWidth().testTag("confirm_pin_input"),
        )
        if (biometricAvailable) {
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clickable { enableBio = !enableBio },
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Checkbox(
              checked = enableBio,
              onCheckedChange = { enableBio = it },
              colors = CheckboxDefaults.colors(checkedColor = EmeraldPrimary),
            )
            Text(
              text = "ফিঙ্গারপ্রিন্ট / ফোন স্ক্রিন লক দিয়েও আনলক চালু রাখুন",
              style = MaterialTheme.typography.bodyMedium,
              modifier = Modifier.weight(1f),
            )
          }
        }
        if (errorMsg != null) {
          Text(
            text = errorMsg.orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            color = CoralError,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          when {
            pin.length !in 4..6 -> errorMsg = "PIN কমপক্ষে ৪ এবং সর্বোচ্চ ৬ সংখ্যার হতে হবে"
            pin != confirmPin -> errorMsg = "দুটি PIN এক হয়নি — আবার মিলিয়ে লিখুন"
            else -> onConfirmPin(pin, enableBio)
          }
        },
        modifier = Modifier.testTag("save_app_lock_pin_button"),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = EmeraldPrimary,
            contentColor = MidnightNavy,
          ),
      ) {
        Text("সংরক্ষণ ও চালু করুন", fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("বাতিল") }
    },
  )
}

@Composable
fun VerifyPinToDisableDialog(
  onVerifyPin: (String) -> Boolean,
  onDismiss: () -> Unit,
  onDisabled: () -> Unit,
) {
  var currentPin by remember { mutableStateOf("") }
  var errorMsg by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("অ্যাপ লক বন্ধ করুন") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "নিরাপত্তার জন্য অ্যাপ লক বন্ধ করতে বর্তমান PIN দিন।",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = currentPin,
          onValueChange = { raw ->
            currentPin = raw.filter { it.isDigit() }.take(6)
            errorMsg = null
          },
          label = { Text("বর্তমান PIN") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
          modifier = Modifier.fillMaxWidth().testTag("disable_pin_verify_input"),
        )
        if (errorMsg != null) {
          Text(
            text = errorMsg.orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            color = CoralError,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (onVerifyPin(currentPin)) {
            onDisabled()
          } else {
            errorMsg = "বর্তমান PIN সঠিক নয়"
          }
        },
        modifier = Modifier.testTag("confirm_disable_app_lock_button"),
        colors = ButtonDefaults.buttonColors(containerColor = CoralError),
      ) {
        Text("লক বন্ধ করুন")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("বাতিল") }
    },
  )
}
