package com.veritas.reader.ui.screens

import android.view.Gravity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.ui.kit.OutlinedTextField
import java.util.Random

/** Sums up the choices and asks for a name before the library opens. */
@Composable
fun OnboardingReadyCelebrationScreen(
    userName: String,
    onUserNameChange: (String) -> Unit = {},
    personaTitle: String = "Deep Study",
    interest: String = "Books & Novels",
    voiceTitle: String = "Aura",
    aiTitle: String = "Google Gemini"
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        OnboardingHeading(menuString(R.string.vern_setup_ready), menuString(R.string.vern_setup_ready_body))
        OutlinedTextField(userName, onUserNameChange, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(menuString(R.string.ui_your_name_optional)) })
        SheetGroup {
            InfoItem(menuString(R.string.l10n_discipline), personaTitle)
            InfoItem(menuString(R.string.l10n_material), interest)
            InfoItem(menuString(R.string.settings_option_narrator), voiceTitle)
            InfoItem(menuString(R.string.vern_setup_assistant), aiTitle)
        }
    }
}

/**
 * Particle data model for confetti rendering.
 */
data class ConfettiParticle(
    val x: Float,
    val y: Float,
    val speedY: Float,
    val speedX: Float,
    val color: Color,
    val size: Float,
    val rotation: Float,
    val rotationSpeed: Float,
    val shapeType: Int // 0: circle, 1: rectangle, 2: triangle
)

/**
 * Animated confetti overlay for triumphant moments.
 */
@Composable
fun ConfettiOverlay(
    modifier: Modifier = Modifier,
    onFinished: () -> Unit
) {
    var particles by remember { mutableStateOf(emptyList<ConfettiParticle>()) }
    var durationCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        val random = Random()
        val colors = listOf(
            Color(0xFFFFC107), // Yellow
            Color(0xFFFF5722), // Orange
            Color(0xFF4CAF50), // Green
            Color(0xFF2196F3), // Blue
            Color(0xFF9C27B0), // Purple
            Color(0xFFE91E63), // Pink
            Color(0xFF00BCD4)  // Cyan
        )

        particles = List(120) {
            ConfettiParticle(
                x = 0.1f + random.nextFloat() * 0.8f,
                y = -0.2f - random.nextFloat() * 0.4f,
                speedY = 0.008f + random.nextFloat() * 0.015f,
                speedX = -0.006f + random.nextFloat() * 0.012f,
                color = colors[random.nextInt(colors.size)],
                size = 12f + random.nextFloat() * 18f,
                rotation = random.nextFloat() * 360f,
                rotationSpeed = -6f + random.nextFloat() * 12f,
                shapeType = random.nextInt(3)
            )
        }

        while (durationCount < 240) { // ~4 seconds at 60fps
            withFrameMillis {
                particles = particles.map { p ->
                    val newY = p.y + p.speedY
                    val newX = p.x + p.speedX
                    val newRotation = p.rotation + p.rotationSpeed
                    // Gravity and wind drift simulated
                    p.copy(
                        x = if (newX < -0.05f) 1.05f else if (newX > 1.05f) -0.05f else newX,
                        y = if (newY > 1.1f) -0.1f else newY,
                        rotation = newRotation
                    )
                }
            }
            durationCount++
        }
        onFinished()
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val canvasWidth = size.width
        val canvasHeight = size.height

        particles.forEach { p ->
            val px = p.x * canvasWidth
            val py = p.y * canvasHeight

            if (py in -100f..(canvasHeight + 100f)) {
                withTransform({
                    rotate(p.rotation, pivot = Offset(px, py))
                }) {
                    when (p.shapeType) {
                        1 -> { // Rectangle / Ribbon
                            drawRect(
                                color = p.color,
                                topLeft = Offset(px - p.size, py - p.size / 2f),
                                size = Size(p.size * 2f, p.size)
                            )
                        }
                        2 -> { // Triangle
                            val path = androidx.compose.ui.graphics.Path().apply {
                                moveTo(px, py - p.size)
                                lineTo(px - p.size, py + p.size)
                                lineTo(px + p.size, py + p.size)
                                close()
                            }
                            drawPath(path = path, color = p.color)
                        }
                        else -> { // Circle / Dot
                            drawCircle(
                                color = p.color,
                                radius = p.size / 1.5f,
                                center = Offset(px, py)
                            )
                        }
                    }
                }
            }
        }
    }
}
