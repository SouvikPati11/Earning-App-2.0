package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.DiamondConfigPayload
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.DiamondCyan
import com.example.ui.theme.DiamondSkirt

/**
 * One-way atomic server-side BCP -> Diamonds conversion dialog.
 * Diamonds can NEVER be converted back into BCP.
 */
@Composable
fun BcpToDiamondConvertDialog(
    availableBcp: Long,
    diamondBalance: Long,
    diamondConfig: DiamondConfigPayload,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (amountBcp: Long) -> Unit
) {
    val cfg = diamondConfig.normalized()
    var amountText by remember { mutableStateOf(cfg.minConversionBcp.toString()) }
    val amountBcp = amountText.toLongOrNull() ?: 0L
    val previewDiamonds = cfg.previewConversionDiamonds(amountBcp)

    val validationError = when {
        !cfg.conversionEnabled -> "Conversion is temporarily paused by Admin."
        amountBcp <= 0L -> "Enter a valid BCP amount."
        amountBcp < cfg.minConversionBcp -> "Minimum conversion is ${cfg.minConversionBcp} BCP."
        amountBcp > cfg.maxConversionBcp -> "Maximum conversion is ${cfg.maxConversionBcp} BCP."
        amountBcp > availableBcp -> "Insufficient BCP balance (available: $availableBcp BCP)."
        previewDiamonds <= 0L -> "Amount is too small for current rate."
        else -> null
    }

    Dialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .widthIn(max = 440.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, DiamondCyan.copy(alpha = 0.40f))
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Filled.SwapHoriz,
                        contentDescription = "Convert BCP to Diamonds",
                        tint = DiamondCyan,
                        modifier = Modifier.size(28.dp)
                    )
                    Column {
                        Text(
                            text = "Convert BCP → Diamonds",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "One-way conversion • Rate: 1 BCP = ${cfg.conversionRateDiamondsPerBcp} 💎",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = DiamondCyan.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, DiamondCyan.copy(alpha = 0.30f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Info, contentDescription = null, tint = DiamondCyan, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Diamonds are non-withdrawable in-app currency and can NEVER be converted back into BCP.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Available BCP", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$availableBcp BCP", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Current Diamonds", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("💎 $diamondBalance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = DiamondCyan)
                    }
                }

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { ch -> ch.isDigit() }.take(7) },
                    label = { Text("BCP to Convert (min ${cfg.minConversionBcp})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("convert_bcp_input")
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("You will receive", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "💎 $previewDiamonds Diamonds",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = DiamondCyan,
                            modifier = Modifier.testTag("convert_preview_diamonds")
                        )
                    }
                }

                if (validationError != null) {
                    Text(
                        text = validationError,
                        style = MaterialTheme.typography.bodySmall,
                        color = CoralDanger
                    )
                }

                Tactile3dButton(
                    text = if (isSubmitting) "Converting..." else "Convert $amountBcp BCP → 💎 $previewDiamonds",
                    enabled = validationError == null && !isSubmitting,
                    isLoading = isSubmitting,
                    containerColor = DiamondCyan,
                    skirtColor = DiamondSkirt,
                    height = 48.dp,
                    modifier = Modifier.fillMaxWidth().testTag("confirm_convert_bcp_button"),
                    onClick = { onConfirm(amountBcp) }
                )

                Arena3dSecondaryButton(
                    text = "Cancel",
                    enabled = !isSubmitting,
                    onClick = onDismiss,
                    height = 48.dp,
                    modifier = Modifier.fillMaxWidth().testTag("cancel_convert_bcp_button")
                )
            }
        }
    }
}
