package com.liquidfloat.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

val Accent1 = Color(0xFF7CE7FF)
val Accent2 = Color(0xFFB69CFF)
val Accent3 = Color(0xFFFF9BD2)

/**
 * Efek "liquid glass": basis gelap transparan + gradient putih (refraksi),
 * tepi bercahaya (specular border) dan kilau di bagian atas.
 */
fun Modifier.glass(shape: Shape = RoundedCornerShape(28.dp), strength: Float = 1f): Modifier = this
    .shadow(14.dp, shape, clip = false, ambientColor = Color(0x22000000), spotColor = Color(0x55000000))
    .clip(shape)
    .background(Color(0x4D12121C))
    .background(
        Brush.linearGradient(
            listOf(
                Color.White.copy(0.26f * strength),
                Color.White.copy(0.06f * strength),
                Color.White.copy(0.14f * strength)
            )
        )
    )
    .border(
        1.dp,
        Brush.linearGradient(listOf(Color.White.copy(0.85f), Color.White.copy(0.05f), Color.White.copy(0.45f))),
        shape
    )
    .drawWithContent {
        drawContent()
        drawRect(Brush.verticalGradient(listOf(Color.White.copy(0.16f), Color.Transparent), endY = size.height * 0.5f))
    }

/** Latar belakang bergerak (blob berwarna) untuk layar utama. */
@Composable
fun GlassBackdrop() {
    val t = rememberInfiniteTransition(label = "bg")
    val a by t.animateFloat(0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(1f, 0f, infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Reverse), label = "b")
    Box(Modifier.fillMaxSize().background(Color(0xFF07070D))) {
        Canvas(Modifier.fillMaxSize()) {
            fun blob(c: Color, cx: Float, cy: Float, r: Float) =
                drawCircle(Brush.radialGradient(listOf(c.copy(0.55f), Color.Transparent), Offset(cx, cy), r), r, Offset(cx, cy))
            blob(Accent2, size.width * (0.15f + 0.6f * a), size.height * (0.12f + 0.2f * b), size.width * 0.8f)
            blob(Accent1, size.width * (0.9f - 0.6f * b), size.height * (0.45f + 0.15f * a), size.width * 0.75f)
            blob(Accent3, size.width * (0.2f + 0.5f * b), size.height * (0.85f - 0.2f * a), size.width * 0.7f)
        }
    }
}
