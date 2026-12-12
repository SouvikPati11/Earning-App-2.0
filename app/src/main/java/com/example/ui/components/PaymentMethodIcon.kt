package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.WithdrawalMethod

/**
 * Crisp vector brand badges for withdrawal payment methods:
 * UPI, Bank (IMPS), Binance Pay, USDT, and Google Play Gift Card.
 */
@Composable
fun PaymentMethodLogo(
    method: WithdrawalMethod,
    modifier: Modifier = Modifier,
    size: Dp = 34.dp
) {
    val shape = RoundedCornerShape(10.dp)
    when (method) {
        WithdrawalMethod.UPI -> {
            Surface(
                modifier = modifier.size(size),
                shape = shape,
                color = Color.White,
                border = BorderStroke(1.dp, Color(0xFFE0E5EC))
            ) {
                val textMeasurer = rememberTextMeasurer()
                Canvas(modifier = Modifier.fillMaxSize().padding(3.dp)) {
                    val w = this.size.width
                    val h = this.size.height

                    // Iconic dual UPI orange & green chevrons on the right
                    val orangePath = Path().apply {
                        moveTo(w * 0.62f, h * 0.16f)
                        lineTo(w * 0.78f, h * 0.42f)
                        lineTo(w * 0.56f, h * 0.64f)
                        close()
                    }
                    val greenPath = Path().apply {
                        moveTo(w * 0.75f, h * 0.16f)
                        lineTo(w * 0.92f, h * 0.42f)
                        lineTo(w * 0.69f, h * 0.64f)
                        close()
                    }
                    drawPath(orangePath, Color(0xFFED752E))
                    drawPath(greenPath, Color(0xFF097939))

                    val textLayout = textMeasurer.measure(
                        text = "UPI",
                        style = TextStyle(
                            color = Color(0xFF3E444D),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 8.sp,
                            letterSpacing = (-0.2).sp
                        )
                    )
                    drawText(
                        textLayoutResult = textLayout,
                        topLeft = Offset(w * 0.06f, h * 0.56f)
                    )
                }
            }
        }

        WithdrawalMethod.IMPS -> {
            Box(
                modifier = modifier
                    .size(size)
                    .background(Color(0xFF1D4ED8).copy(alpha = 0.14f), shape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.AccountBalance,
                    contentDescription = "Bank Transfer",
                    tint = Color(0xFF1D4ED8),
                    modifier = Modifier.size(size * 0.56f)
                )
            }
        }

        WithdrawalMethod.BINANCE -> {
            Box(
                modifier = modifier
                    .size(size)
                    .background(Color(0xFF1E2026), shape),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize().padding(size * 0.18f)) {
                    val cx = this.size.width / 2f
                    val cy = this.size.height / 2f
                    val gold = Color(0xFFF0B90B)
                    val s = this.size.minDimension

                    fun diamond(x: Float, y: Float, r: Float): Path = Path().apply {
                        moveTo(x, y - r)
                        lineTo(x + r, y)
                        lineTo(x, y + r)
                        lineTo(x - r, y)
                        close()
                    }

                    // Binance center diamond + 4 outer chevron segments
                    val outerTop = Path().apply {
                        moveTo(cx, cy - s * 0.48f)
                        lineTo(cx + s * 0.30f, cy - s * 0.18f)
                        lineTo(cx + s * 0.19f, cy - s * 0.07f)
                        lineTo(cx, cy - s * 0.26f)
                        lineTo(cx - s * 0.19f, cy - s * 0.07f)
                        lineTo(cx - s * 0.30f, cy - s * 0.18f)
                        close()
                    }
                    val outerBottom = Path().apply {
                        moveTo(cx, cy + s * 0.48f)
                        lineTo(cx + s * 0.30f, cy + s * 0.18f)
                        lineTo(cx + s * 0.19f, cy + s * 0.07f)
                        lineTo(cx, cy + s * 0.26f)
                        lineTo(cx - s * 0.19f, cy + s * 0.07f)
                        lineTo(cx - s * 0.30f, cy + s * 0.18f)
                        close()
                    }
                    drawPath(outerTop, gold)
                    drawPath(outerBottom, gold)
                    drawPath(diamond(cx, cy, s * 0.13f), gold)
                    drawPath(diamond(cx - s * 0.35f, cy, s * 0.11f), gold)
                    drawPath(diamond(cx + s * 0.35f, cy, s * 0.11f), gold)
                }
            }
        }

        WithdrawalMethod.USDT -> {
            val textMeasurer = rememberTextMeasurer()
            Box(
                modifier = modifier
                    .size(size)
                    .background(Color(0xFF26A17B), shape),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val label = textMeasurer.measure(
                        text = "₮",
                        style = TextStyle(
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp
                        )
                    )
                    drawText(
                        textLayoutResult = label,
                        topLeft = Offset(
                            x = (this.size.width - label.size.width) / 2f,
                            y = (this.size.height - label.size.height) / 2f
                        )
                    )
                }
            }
        }

        WithdrawalMethod.GIFT_CARD -> {
            Surface(
                modifier = modifier.size(size),
                shape = shape,
                color = Color.White,
                border = BorderStroke(1.dp, Color(0xFFE0E5EC))
            ) {
                Canvas(modifier = Modifier.fillMaxSize().padding(size * 0.20f)) {
                    val w = this.size.width
                    val h = this.size.height
                    val tipX = w * 0.94f
                    val tipY = h * 0.50f
                    val leftX = w * 0.10f
                    val topY = h * 0.06f
                    val botY = h * 0.94f
                    val midX = w * 0.56f
                    val midY = h * 0.50f

                    // Google Play 4-color triangle
                    val blue = Path().apply {
                        moveTo(leftX, topY)
                        lineTo(midX, midY)
                        lineTo(leftX, botY)
                        close()
                    }
                    val green = Path().apply {
                        moveTo(leftX, topY)
                        lineTo(w * 0.72f, h * 0.34f)
                        lineTo(midX, midY)
                        close()
                    }
                    val red = Path().apply {
                        moveTo(leftX, botY)
                        lineTo(midX, midY)
                        lineTo(w * 0.72f, h * 0.66f)
                        close()
                    }
                    val yellow = Path().apply {
                        moveTo(midX, midY)
                        lineTo(w * 0.72f, h * 0.34f)
                        lineTo(tipX, tipY)
                        lineTo(w * 0.72f, h * 0.66f)
                        close()
                    }
                    drawPath(blue, Color(0xFF4285F4))
                    drawPath(green, Color(0xFF34A853))
                    drawPath(red, Color(0xFFEA4335))
                    drawPath(yellow, Color(0xFFFBBC05))
                }
            }
        }
    }
}
