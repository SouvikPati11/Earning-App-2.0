package com.example.ui.auth

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.AuthDarkSkyMid
import com.example.ui.theme.AuthDarkSkyTop
import com.example.ui.theme.AuthGoldBright
import com.example.ui.theme.AuthGoldRich
import com.example.ui.theme.AuthGoldWarm
import com.example.ui.theme.AuthHeroGlowTint
import com.example.ui.theme.AuthRoyalBlue
import com.example.ui.theme.AuthRoyalBlueBright
import com.example.ui.theme.AuthRoyalBlueDeep
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.AuthSkyBottom
import com.example.ui.theme.AuthSkyMid
import com.example.ui.theme.AuthSkyTop
import com.example.ui.theme.GoogleLogoBlue
import com.example.ui.theme.GoogleLogoGreen
import com.example.ui.theme.GoogleLogoRed
import com.example.ui.theme.GoogleLogoYellow
import com.example.ui.theme.InterFontFamily

@Composable
internal fun AuthBrandHeader(
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val bcpInk = if (isDarkTheme) Color.White else AuthRoyalBlueDeep

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_launcher_art),
            contentDescription = stringResource(R.string.app_name),
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(68.dp)
                .clip(RoundedCornerShape(16.dp))
        )

        Spacer(Modifier.width(10.dp))

        Column(horizontalAlignment = Alignment.Start) {
            Text(
                text = stringResource(R.string.auth_brand_bcp),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontStyle = FontStyle.Italic,
                fontSize = 36.sp,
                lineHeight = 36.sp,
                letterSpacing = (-1.0).sp,
                color = bcpInk
            )
            Box(
                modifier = Modifier
                    .offset(y = (-4).dp)
                    .rotate(-3f)
                    .shadow(6.dp, RoundedCornerShape(999.dp), ambientColor = AuthRoyalBlue.copy(alpha = 0.35f))
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(AuthRoyalBlueBright, AuthRoyalBlue)
                        )
                    )
                    .padding(horizontal = 18.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.auth_brand_arena),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontStyle = FontStyle.Italic,
                    fontSize = 20.sp,
                    lineHeight = 22.sp,
                    color = Color.White
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AuthHeadlineBlock(
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val highlightColor = if (isDarkTheme) AuthGoldBright else AuthRoyalBlue

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.Center,
            verticalArrangement = Arrangement.Top
        ) {
            Text(
                text = stringResource(R.string.auth_headline_prefix),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                letterSpacing = (-0.4).sp,
                color = MaterialTheme.colorScheme.onBackground
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.auth_headline_highlight),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    letterSpacing = (-0.4).sp,
                    color = highlightColor
                )
                Canvas(
                    modifier = Modifier
                        .width(148.dp)
                        .height(7.dp)
                ) {
                    val path = Path().apply {
                        moveTo(size.width * 0.02f, size.height * 0.72f)
                        quadraticTo(
                            size.width * 0.50f,
                            size.height * 0.05f,
                            size.width * 0.98f,
                            size.height * 0.62f
                        )
                    }
                    drawPath(
                        path = path,
                        brush = Brush.horizontalGradient(
                            colors = listOf(AuthGoldBright, AuthGoldRich, AuthGoldBright)
                        ),
                        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        Text(
            text = stringResource(R.string.auth_subheadline),
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun AuthHeroStage(
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "auth_hero_float")
    val floatOffset by transition.animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "badge_float_y"
    )

    val stageFadeColor = if (isDarkTheme) MaterialTheme.colorScheme.background else AuthSkyMid

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(294.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        // Subtle radial glow behind student figure
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
        ) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        AuthHeroGlowTint.copy(alpha = if (isDarkTheme) 0.16f else 0.75f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.48f),
                    radius = size.minDimension * 0.52f
                )
            )
        }

        // Bundled 3D college student illustration centered cleanly above the wave
        Box(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .fillMaxWidth()
                .height(264.dp)
                .align(Alignment.TopCenter),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_login_student_hero_3d_1796728101431),
                contentDescription = stringResource(R.string.auth_hero_cd),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            )

            // Soft top & side edge blend into sky background (no rectangular cutout look)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to stageFadeColor.copy(alpha = if (isDarkTheme) 0.45f else 0.85f),
                            0.14f to Color.Transparent,
                            0.84f to Color.Transparent,
                            1.0f to AuthRoyalBlueBright.copy(alpha = 0.25f)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to stageFadeColor.copy(alpha = if (isDarkTheme) 0.55f else 0.92f),
                            0.12f to Color.Transparent,
                            0.88f to Color.Transparent,
                            1.0f to stageFadeColor.copy(alpha = if (isDarkTheme) 0.55f else 0.92f)
                        )
                    )
            )
        }

        // Floating "Earn More" pill + 3D golden crown on upper-left
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 18.dp, top = 28.dp)
                .offset(y = floatOffset.dp)
                .rotate(-5f)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                shadowElevation = 8.dp,
                color = Color.Transparent,
                modifier = Modifier.padding(top = 12.dp, start = 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .background(
                            Brush.linearGradient(
                                colors = listOf(AuthRoyalBlueBright, AuthRoyalBlue)
                            )
                        )
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.auth_badge_earn_more),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        lineHeight = 15.sp,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                }
            }
            GoldenCrownCanvas(
                modifier = Modifier
                    .size(width = 30.dp, height = 22.dp)
                    .align(Alignment.TopStart)
                    .rotate(-10f)
            )
        }

        // Floating "Play & Win" pill + controller icon on mid-right
        Surface(
            shape = RoundedCornerShape(16.dp),
            shadowElevation = 8.dp,
            color = Color.Transparent,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 18.dp, top = 4.dp)
                .offset(y = (-floatOffset).dp)
                .rotate(-4f)
        ) {
            Row(
                modifier = Modifier
                    .background(
                        Brush.linearGradient(
                            colors = listOf(AuthRoyalBlueBright, AuthRoyalBlue)
                        )
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.SportsEsports,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.auth_badge_play_win),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    lineHeight = 15.sp,
                    color = Color.White
                )
            }
        }

        // Layered Royal-Blue Curved Hero Wave transitioning into the Login Card
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
                .align(Alignment.BottomCenter)
        ) {
            val w = size.width
            val h = size.height

            // Soft upper cobalt glow ribbon
            val upperWave = Path().apply {
                moveTo(0f, h * 0.20f)
                cubicTo(
                    w * 0.26f, h * 0.56f,
                    w * 0.72f, h * 0.42f,
                    w, h * 0.08f
                )
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path = upperWave,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        AuthRoyalBlueBright.copy(alpha = 0.75f),
                        AuthRoyalBlue.copy(alpha = 0.90f),
                        AuthRoyalBlueBright.copy(alpha = 0.75f)
                    )
                )
            )

            // Main rich royal-blue wave cradling the white card
            val mainWave = Path().apply {
                moveTo(0f, h * 0.34f)
                cubicTo(
                    w * 0.30f, h * 0.66f,
                    w * 0.70f, h * 0.56f,
                    w, h * 0.24f
                )
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path = mainWave,
                brush = Brush.verticalGradient(
                    colors = listOf(AuthRoyalBlueBright, AuthRoyalBlue, AuthRoyalBlueDeep)
                )
            )
        }
    }
}

@Composable
internal fun GoogleContinuePillButton(
    text: String,
    isLoading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val ctaShape = RoundedCornerShape(999.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 3.dp)
    ) {
        // 3D bottom extrusion base for unmistakable depth and tap prominence
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(y = 3.5.dp)
                .shadow(
                    elevation = 14.dp,
                    shape = ctaShape,
                    ambientColor = AuthRoyalBlue.copy(alpha = 0.45f),
                    spotColor = AuthRoyalBlue.copy(alpha = 0.55f)
                )
                .clip(ctaShape)
                .background(BrandBlueSkirt)
        )

        Surface(
            shape = ctaShape,
            color = Color.Transparent,
            border = BorderStroke(
                width = 1.4.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.45f),
                        AuthGoldBright.copy(alpha = 0.90f),
                        Color.White.copy(alpha = 0.45f)
                    )
                )
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .minimumInteractiveComponentSize()
                .clip(ctaShape)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            AuthRoyalBlueBright,
                            AuthRoyalBlue,
                            IndigoAccent
                        )
                    )
                )
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = ripple(color = Color.White),
                    onClick = onClick
                )
                .testTag("google_sign_in_button")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.White,
                    shadowElevation = 2.dp,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.5.dp,
                                color = AuthRoyalBlue
                            )
                        } else {
                            GoogleBrandMark(modifier = Modifier.size(22.dp))
                        }
                    }
                }

                Spacer(Modifier.width(12.dp))

                Text(
                    text = text,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    letterSpacing = 0.2.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )

                Spacer(Modifier.width(12.dp))

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun GoogleBrandMark(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val diameter = size.minDimension
        val strokeWidth = diameter * 0.21f
        val inset = strokeWidth / 2f
        val arcRect = Rect(
            left = inset,
            top = inset,
            right = diameter - inset,
            bottom = diameter - inset
        )
        val arcSize = Size(arcRect.width, arcRect.height)
        val topLeft = arcRect.topLeft

        // Red upper arc
        drawArc(
            color = GoogleLogoRed,
            startAngle = -145f,
            sweepAngle = 105f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Yellow left arc
        drawArc(
            color = GoogleLogoYellow,
            startAngle = 140f,
            sweepAngle = 78f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Green lower arc
        drawArc(
            color = GoogleLogoGreen,
            startAngle = 38f,
            sweepAngle = 104f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Blue right arc
        drawArc(
            color = GoogleLogoBlue,
            startAngle = -8f,
            sweepAngle = 52f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Horizontal blue bar for the "G"
        drawLine(
            color = GoogleLogoBlue,
            start = Offset(diameter * 0.50f, diameter * 0.50f),
            end = Offset(diameter - inset * 0.7f, diameter * 0.50f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Butt
        )
    }
}

@Composable
internal fun GoldenCrownCanvas(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val crown = Path().apply {
            moveTo(w * 0.08f, h * 0.85f)
            lineTo(w * 0.04f, h * 0.28f)
            lineTo(w * 0.30f, h * 0.52f)
            lineTo(w * 0.50f, h * 0.14f)
            lineTo(w * 0.70f, h * 0.52f)
            lineTo(w * 0.96f, h * 0.28f)
            lineTo(w * 0.92f, h * 0.85f)
            close()
        }
        drawPath(
            path = crown,
            brush = Brush.verticalGradient(
                colors = listOf(AuthGoldBright, AuthGoldRich, AuthGoldWarm)
            )
        )
        drawCircle(color = AuthGoldBright, radius = w * 0.06f, center = Offset(w * 0.06f, h * 0.24f))
        drawCircle(color = AuthGoldBright, radius = w * 0.07f, center = Offset(w * 0.50f, h * 0.12f))
        drawCircle(color = AuthGoldBright, radius = w * 0.06f, center = Offset(w * 0.94f, h * 0.24f))
    }
}

@Composable
internal fun AuthFooterBanner(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Canvas(
            modifier = Modifier
                .matchParentSize()
        ) {
            val w = size.width
            val h = size.height

            // Golden swooping accent wave behind the blue wave
            val goldWave = Path().apply {
                moveTo(0f, 0f)
                cubicTo(
                    w * 0.28f, h * 0.34f,
                    w * 0.72f, h * 0.28f,
                    w, h * 0.02f
                )
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path = goldWave,
                brush = Brush.horizontalGradient(
                    colors = listOf(AuthGoldBright, AuthGoldRich, AuthGoldBright)
                )
            )

            // Main royal-blue curved footer wave
            val blueWave = Path().apply {
                moveTo(0f, h * 0.26f)
                cubicTo(
                    w * 0.32f, 0f,
                    w * 0.68f, h * 0.02f,
                    w, h * 0.26f
                )
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path = blueWave,
                brush = Brush.verticalGradient(
                    colors = listOf(AuthRoyalBlueBright, AuthRoyalBlue, AuthRoyalBlueDeep)
                )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 26.dp, bottom = 14.dp, start = 24.dp, end = 24.dp)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_art),
                contentDescription = stringResource(R.string.app_name),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(7.dp))
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.app_name),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontStyle = FontStyle.Italic,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                color = Color.White
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.widthIn(max = 320.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                HorizontalDivider(
                    modifier = Modifier.weight(1f),
                    thickness = 0.8.dp,
                    color = Color.White.copy(alpha = 0.28f)
                )
                Text(
                    text = stringResource(R.string.auth_footer_tagline),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = Color.White.copy(alpha = 0.90f),
                    modifier = Modifier.padding(horizontal = 10.dp)
                )
                HorizontalDivider(
                    modifier = Modifier.weight(1f),
                    thickness = 0.8.dp,
                    color = Color.White.copy(alpha = 0.28f)
                )
            }
        }
    }
}

@Composable
internal fun AuthTopAtmosphere(
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val skyColors = if (isDarkTheme) {
        listOf(
            AuthDarkSkyTop,
            AuthDarkSkyMid,
            MaterialTheme.colorScheme.background
        )
    } else {
        listOf(AuthSkyTop, AuthSkyMid, AuthSkyBottom)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(colors = skyColors))
    )
}
