package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.simulation.MaterialCatalog
import com.example.simulation.MaterialCategory
import com.example.simulation.MaterialType
import kotlin.math.cos
import kotlin.math.sin

fun isMachineMaterialId(materialId: Byte): Boolean =
    MaterialCatalog.category(materialId) == MaterialCategory.MACHINES ||
        materialId == MaterialType.DYNAMITE.id

@Composable
fun MachineIconBadge(
    materialId: Byte,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp
) {
    val baseColor = MaterialCatalog.composeBaseColor(materialId)
    val accentColor = MaterialCatalog.composeAccentColor(materialId)
    val shape = RoundedCornerShape((size.value * 0.26f).coerceIn(4f, 10f).dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(Color(0xFF0E1624))
            .border(1.dp, accentColor.copy(alpha = 0.55f), shape)
            .padding((size.value * 0.14f).coerceAtLeast(2f).dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val cx = w * 0.5f
            val cy = h * 0.5f
            val stroke = (w * 0.11f).coerceAtLeast(1.3f)

            when (materialId) {
                MaterialType.MIXER.id -> {
                    val bucket = Path().apply {
                        moveTo(w * 0.14f, h * 0.14f)
                        lineTo(w * 0.14f, h * 0.56f)
                        lineTo(w * 0.42f, h * 0.90f)
                        moveTo(w * 0.86f, h * 0.14f)
                        lineTo(w * 0.86f, h * 0.56f)
                        lineTo(w * 0.58f, h * 0.90f)
                    }
                    drawPath(bucket, accentColor, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawCircle(Color(0xFF67E8F9), radius = w * 0.14f, center = Offset(cx, cy * 0.85f))
                }
                MaterialType.MIXER_ROTOR.id -> {
                    drawLine(accentColor, Offset(w * 0.18f, h * 0.18f), Offset(w * 0.82f, h * 0.82f), stroke, StrokeCap.Round)
                    drawLine(accentColor, Offset(w * 0.82f, h * 0.18f), Offset(w * 0.18f, h * 0.82f), stroke, StrokeCap.Round)
                    drawCircle(Color.White, radius = w * 0.13f, center = Offset(cx, cy))
                }
                MaterialType.WIRE.id -> {
                    drawLine(Color(0xFFD97706), Offset(w * 0.12f, h * 0.78f), Offset(w * 0.88f, h * 0.22f), stroke * 1.2f, StrokeCap.Round)
                    drawCircle(Color(0xFF38BDF8), radius = w * 0.13f, center = Offset(cx, cy))
                }
                MaterialType.BATTERY.id -> {
                    drawRoundRect(
                        color = baseColor.copy(alpha = 0.28f),
                        topLeft = Offset(w * 0.20f, h * 0.24f),
                        size = Size(w * 0.60f, h * 0.62f),
                        cornerRadius = CornerRadius(w * 0.10f)
                    )
                    drawRoundRect(
                        color = Color(0xFF34D399),
                        topLeft = Offset(w * 0.20f, h * 0.24f),
                        size = Size(w * 0.60f, h * 0.62f),
                        cornerRadius = CornerRadius(w * 0.10f),
                        style = Stroke(width = stroke)
                    )
                    drawRect(Color(0xFFDC2626), topLeft = Offset(w * 0.28f, h * 0.10f), size = Size(w * 0.16f, h * 0.14f))
                    drawRect(Color(0xFF2563EB), topLeft = Offset(w * 0.56f, h * 0.10f), size = Size(w * 0.16f, h * 0.14f))
                    drawLine(Color(0xFFFCA5A5), Offset(w * 0.36f, h * 0.44f), Offset(w * 0.36f, h * 0.66f), stroke * 0.9f, StrokeCap.Round)
                    drawLine(Color(0xFFFCA5A5), Offset(w * 0.26f, h * 0.55f), Offset(w * 0.46f, h * 0.55f), stroke * 0.9f, StrokeCap.Round)
                    drawLine(Color(0xFF93C5FD), Offset(w * 0.54f, h * 0.55f), Offset(w * 0.72f, h * 0.55f), stroke * 0.9f, StrokeCap.Round)
                }
                MaterialType.BATTERY_POS.id -> {
                    drawRoundRect(
                        color = Color(0xFFDC2626),
                        topLeft = Offset(w * 0.14f, h * 0.14f),
                        size = Size(w * 0.72f, h * 0.72f),
                        cornerRadius = CornerRadius(w * 0.18f)
                    )
                    drawLine(Color.White, Offset(cx, h * 0.28f), Offset(cx, h * 0.72f), stroke * 1.25f, StrokeCap.Round)
                    drawLine(Color.White, Offset(w * 0.28f, cy), Offset(w * 0.72f, cy), stroke * 1.25f, StrokeCap.Round)
                }
                MaterialType.BATTERY_NEG.id -> {
                    drawRoundRect(
                        color = Color(0xFF2563EB),
                        topLeft = Offset(w * 0.14f, h * 0.14f),
                        size = Size(w * 0.72f, h * 0.72f),
                        cornerRadius = CornerRadius(w * 0.18f)
                    )
                    drawLine(Color.White, Offset(w * 0.28f, cy), Offset(w * 0.72f, cy), stroke * 1.25f, StrokeCap.Round)
                }
                MaterialType.DYNAMITE.id -> {
                    drawRoundRect(
                        color = Color(0xFFEF4444),
                        topLeft = Offset(w * 0.24f, h * 0.28f),
                        size = Size(w * 0.52f, h * 0.58f),
                        cornerRadius = CornerRadius(w * 0.10f)
                    )
                    drawRect(Color(0xFF1E293B), topLeft = Offset(w * 0.24f, h * 0.42f), size = Size(w * 0.52f, h * 0.10f))
                    drawRect(Color(0xFF1E293B), topLeft = Offset(w * 0.24f, h * 0.64f), size = Size(w * 0.52f, h * 0.10f))
                    drawLine(Color(0xFFD6D3D1), Offset(cx, h * 0.28f), Offset(w * 0.66f, h * 0.14f), stroke * 0.9f, StrokeCap.Round)
                    drawCircle(Color(0xFFFDE047), radius = w * 0.12f, center = Offset(w * 0.70f, h * 0.14f))
                }
                MaterialType.T_REX.id -> {
                    val jaw = Path().apply {
                        moveTo(w * 0.16f, h * 0.72f)
                        lineTo(w * 0.34f, h * 0.54f)
                        lineTo(w * 0.34f, h * 0.24f)
                        lineTo(w * 0.84f, h * 0.24f)
                        lineTo(w * 0.84f, h * 0.44f)
                        lineTo(w * 0.56f, h * 0.44f)
                        lineTo(w * 0.56f, h * 0.56f)
                        lineTo(w * 0.80f, h * 0.56f)
                        lineTo(w * 0.80f, h * 0.66f)
                        lineTo(w * 0.48f, h * 0.66f)
                        lineTo(w * 0.42f, h * 0.84f)
                        lineTo(w * 0.26f, h * 0.84f)
                        close()
                    }
                    drawPath(jaw, Color(0xFF4ADE80))
                    drawCircle(Color(0xFF38BDF8), radius = w * 0.08f, center = Offset(w * 0.54f, h * 0.33f))
                }
                MaterialType.CHICKEN.id -> {
                    drawRoundRect(
                        color = Color(0xFFF8FAFC),
                        topLeft = Offset(w * 0.18f, h * 0.40f),
                        size = Size(w * 0.58f, h * 0.36f),
                        cornerRadius = CornerRadius(w * 0.16f)
                    )
                    drawCircle(Color(0xFFF8FAFC), radius = w * 0.18f, center = Offset(w * 0.64f, h * 0.34f))
                    drawCircle(Color(0xFFEF4444), radius = w * 0.08f, center = Offset(w * 0.60f, h * 0.16f))
                    drawLine(Color(0xFFF59E0B), Offset(w * 0.80f, h * 0.34f), Offset(w * 0.94f, h * 0.38f), stroke, StrokeCap.Round)
                    drawLine(Color(0xFFF59E0B), Offset(w * 0.38f, h * 0.76f), Offset(w * 0.38f, h * 0.90f), stroke * 0.8f, StrokeCap.Round)
                    drawLine(Color(0xFFF59E0B), Offset(w * 0.58f, h * 0.76f), Offset(w * 0.58f, h * 0.90f), stroke * 0.8f, StrokeCap.Round)
                }
                MaterialType.SWITCH.id -> {
                    drawLine(Color(0xFF94A3B8), Offset(w * 0.12f, h * 0.70f), Offset(w * 0.36f, h * 0.70f), stroke, StrokeCap.Round)
                    drawLine(Color(0xFF94A3B8), Offset(w * 0.64f, h * 0.70f), Offset(w * 0.88f, h * 0.70f), stroke, StrokeCap.Round)
                    drawLine(Color(0xFF34D399), Offset(w * 0.36f, h * 0.70f), Offset(w * 0.70f, h * 0.30f), stroke * 1.1f, StrokeCap.Round)
                    drawCircle(Color(0xFF34D399), radius = w * 0.10f, center = Offset(w * 0.36f, h * 0.70f))
                    drawCircle(Color(0xFF67E8F9), radius = w * 0.10f, center = Offset(w * 0.64f, h * 0.70f))
                }
                MaterialType.ARC_COIL.id -> {
                    drawLine(Color(0xFFA78BFA), Offset(cx, h * 0.88f), Offset(cx, h * 0.42f), stroke * 1.3f, StrokeCap.Round)
                    drawRoundRect(Color(0xFF67E8F9), Offset(w * 0.28f, h * 0.36f), Size(w * 0.44f, h * 0.14f), CornerRadius(w * 0.08f))
                    drawLine(Color.White, Offset(w * 0.22f, h * 0.24f), Offset(cx, h * 0.14f), stroke, StrokeCap.Round)
                    drawLine(Color(0xFF67E8F9), Offset(cx, h * 0.14f), Offset(w * 0.80f, h * 0.24f), stroke, StrokeCap.Round)
                }
                MaterialType.E_HEATER.id -> {
                    val zig = Path().apply {
                        moveTo(w * 0.14f, h * 0.72f)
                        lineTo(w * 0.32f, h * 0.28f)
                        lineTo(w * 0.50f, h * 0.72f)
                        lineTo(w * 0.68f, h * 0.28f)
                        lineTo(w * 0.86f, h * 0.72f)
                    }
                    drawPath(zig, Color(0xFFFB7185), style = Stroke(width = stroke * 1.1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                MaterialType.CRYO_COOLER.id -> {
                    for (k in 0..2) {
                        val rad = k * 1.0472f
                        val dx = cos(rad) * w * 0.38f
                        val dy = sin(rad) * h * 0.38f
                        drawLine(Color(0xFF7DD3FC), Offset(cx - dx, cy - dy), Offset(cx + dx, cy + dy), stroke, StrokeCap.Round)
                    }
                    drawCircle(Color.White, radius = w * 0.11f, center = Offset(cx, cy))
                }
                MaterialType.TURBO_PUMP.id -> {
                    val topChev = Path().apply {
                        moveTo(w * 0.24f, h * 0.22f)
                        lineTo(cx, h * 0.46f)
                        lineTo(w * 0.76f, h * 0.22f)
                    }
                    val botChev = Path().apply {
                        moveTo(w * 0.24f, h * 0.54f)
                        lineTo(cx, h * 0.78f)
                        lineTo(w * 0.76f, h * 0.54f)
                    }
                    drawPath(topChev, Color(0xFF38BDF8), style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(botChev, Color(0xFFE0F2FE), style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                MaterialType.GRINDER.id -> {
                    drawCircle(Color(0xFFE2E8F0), radius = w * 0.28f, center = Offset(cx, cy), style = Stroke(width = stroke * 1.2f))
                    for (k in 0..5) {
                        val rad = k * 1.0472f
                        val ox = cx + cos(rad) * w * 0.40f
                        val oy = cy + sin(rad) * h * 0.40f
                        val ix = cx + cos(rad) * w * 0.24f
                        val iy = cy + sin(rad) * h * 0.24f
                        drawLine(Color(0xFFFACC15), Offset(ix, iy), Offset(ox, oy), stroke, StrokeCap.Round)
                    }
                }
                MaterialType.CONVEYOR_R.id -> {
                    val arr1 = Path().apply {
                        moveTo(w * 0.20f, h * 0.24f)
                        lineTo(w * 0.48f, cy)
                        lineTo(w * 0.20f, h * 0.76f)
                    }
                    val arr2 = Path().apply {
                        moveTo(w * 0.52f, h * 0.24f)
                        lineTo(w * 0.80f, cy)
                        lineTo(w * 0.52f, h * 0.76f)
                    }
                    drawPath(arr1, Color(0xFF22D3EE), style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(arr2, Color(0xFF67E8F9), style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                MaterialType.CONVEYOR_L.id -> {
                    val arr1 = Path().apply {
                        moveTo(w * 0.48f, h * 0.24f)
                        lineTo(w * 0.20f, cy)
                        lineTo(w * 0.48f, h * 0.76f)
                    }
                    val arr2 = Path().apply {
                        moveTo(w * 0.80f, h * 0.24f)
                        lineTo(w * 0.52f, cy)
                        lineTo(w * 0.80f, h * 0.76f)
                    }
                    drawPath(arr1, Color(0xFFFDE047), style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(arr2, Color(0xFFF59E0B), style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                MaterialType.VACUUM_FAN.id -> {
                    val topChev = Path().apply {
                        moveTo(w * 0.24f, h * 0.44f)
                        lineTo(cx, h * 0.20f)
                        lineTo(w * 0.76f, h * 0.44f)
                    }
                    val botChev = Path().apply {
                        moveTo(w * 0.24f, h * 0.76f)
                        lineTo(cx, h * 0.52f)
                        lineTo(w * 0.76f, h * 0.76f)
                    }
                    drawPath(topChev, Color(0xFFE0F2FE), style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(botChev, Color(0xFF38BDF8), style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                MaterialType.CENTRIFUGE.id -> {
                    drawArc(
                        color = Color(0xFFA78BFA),
                        startAngle = 20f,
                        sweepAngle = 140f,
                        useCenter = false,
                        topLeft = Offset(w * 0.16f, h * 0.16f),
                        size = Size(w * 0.68f, h * 0.68f),
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = Color(0xFF67E8F9),
                        startAngle = 200f,
                        sweepAngle = 140f,
                        useCenter = false,
                        topLeft = Offset(w * 0.16f, h * 0.16f),
                        size = Size(w * 0.68f, h * 0.68f),
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                    drawCircle(Color.White, radius = w * 0.10f, center = Offset(cx, cy))
                }
                MaterialType.SOLAR_CELL.id -> {
                    drawRoundRect(
                        color = Color(0xFF1D4ED8),
                        topLeft = Offset(w * 0.14f, h * 0.24f),
                        size = Size(w * 0.72f, h * 0.56f),
                        cornerRadius = CornerRadius(w * 0.08f)
                    )
                    drawLine(Color(0xFF38BDF8), Offset(cx, h * 0.24f), Offset(cx, h * 0.80f), stroke * 0.7f)
                    drawLine(Color(0xFF38BDF8), Offset(w * 0.14f, cy * 1.04f), Offset(w * 0.86f, cy * 1.04f), stroke * 0.7f)
                    drawCircle(Color(0xFFFACC15), radius = w * 0.13f, center = Offset(w * 0.78f, h * 0.22f))
                }
                else -> {
                    drawCircle(accentColor, radius = w * 0.34f, center = Offset(cx, cy))
                }
            }
        }
    }
}

@Composable
fun CompactSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    testTagName: String,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "Search",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        },
        textStyle = MaterialTheme.typography.bodyMedium,
        shape = RoundedCornerShape(10.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Color(0xFF131924),
            unfocusedContainerColor = Color(0xFF131924),
            focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
            unfocusedBorderColor = Color.White.copy(alpha = 0.14f)
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTagName)
    )
}
