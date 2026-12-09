package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.CurrencyOption
import com.example.data.model.ExpenseCategory
import com.example.ui.theme.MonoFontFamily
import com.example.ui.viewmodel.CategorySpend
import com.example.ui.viewmodel.DailySpendPoint
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

@Composable
fun BudgetGaugeRing(
    ratio: Float,
    modifier: Modifier = Modifier,
    trackColor: Color = Color.White.copy(alpha = 0.16f),
    safeColor: Color = Color(0xFF7BE4B8),
    warnColor: Color = Color(0xFFF6C36C),
    overColor: Color = Color(0xFFFF8F7A),
    centerContent: @Composable () -> Unit
) {
    val clamped = ratio.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "budget_ring"
    )
    val activeBrush = when {
        ratio >= 1f -> Brush.sweepGradient(listOf(warnColor, overColor, overColor))
        ratio >= 0.8f -> Brush.sweepGradient(listOf(safeColor, warnColor, warnColor))
        else -> Brush.sweepGradient(listOf(safeColor, Color(0xFFA7F3D0), safeColor))
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 11.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            val topLeft = Offset(inset, inset)

            drawArc(
                color = trackColor,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (animatedProgress > 0.005f) {
                drawArc(
                    brush = activeBrush,
                    startAngle = 135f,
                    sweepAngle = 270f * animatedProgress,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        centerContent()
    }
}

@Composable
fun CategoryDonutChart(
    breakdown: List<CategorySpend>,
    currency: CurrencyOption,
    totalCents: Long,
    selectedCategory: ExpenseCategory?,
    onSelectCategory: (ExpenseCategory?) -> Unit,
    modifier: Modifier = Modifier
) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val selectedItem = breakdown.firstOrNull { it.category == selectedCategory }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(breakdown) {
                    detectTapGestures { offset ->
                        if (breakdown.isEmpty()) return@detectTapGestures
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val dx = offset.x - cx
                        val dy = offset.y - cy
                        val dist = hypot(dx, dy)
                        val outerR = minOf(cx, cy)
                        val innerR = outerR * 0.45f
                        if (dist in innerR..outerR) {
                            var angle = (atan2(dy, dx) * 180f / PI.toFloat()) + 90f
                            if (angle < 0f) angle += 360f
                            var start = 0f
                            for (slice in breakdown) {
                                val sweep = slice.percentage * 360f
                                if (angle >= start && angle <= start + sweep) {
                                    val next = if (selectedCategory == slice.category) null else slice.category
                                    onSelectCategory(next)
                                    break
                                }
                                start += sweep
                            }
                        } else {
                            onSelectCategory(null)
                        }
                    }
                }
        ) {
            val baseStroke = 26.dp.toPx()
            val selectedStroke = 32.dp.toPx()
            val maxStroke = selectedStroke
            val inset = maxStroke / 2f
            val arcSize = Size(size.width - maxStroke, size.height - maxStroke)
            val topLeft = Offset(inset, inset)

            if (breakdown.isEmpty() || totalCents <= 0L) {
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = baseStroke)
                )
            } else {
                val gapDegrees = if (breakdown.size > 1) 2.5f else 0f
                var startAngle = -90f
                breakdown.forEach { item ->
                    val rawSweep = item.percentage * 360f
                    val sweep = (rawSweep - gapDegrees).coerceAtLeast(1.5f)
                    val isSelected = selectedCategory == item.category
                    val isDimmed = selectedCategory != null && !isSelected
                    drawArc(
                        color = if (isDimmed) item.category.color.copy(alpha = 0.28f) else item.category.color,
                        startAngle = startAngle,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(
                            width = if (isSelected) selectedStroke else baseStroke,
                            cap = StrokeCap.Butt
                        )
                    )
                    startAngle += rawSweep
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 24.dp)
        ) {
            Text(
                text = selectedItem?.category?.label ?: "Total Spent",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = currency.formatCents(selectedItem?.totalCents ?: totalCents),
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            if (selectedItem != null) {
                Text(
                    text = "${(selectedItem.percentage * 100).toInt()}% • ${selectedItem.count} entries",
                    style = MaterialTheme.typography.labelSmall,
                    color = selectedItem.category.color
                )
            }
        }
    }
}

@Composable
fun DailySpendingBarChart(
    points: List<DailySpendPoint>,
    currency: CurrencyOption,
    dailyAverageCents: Long,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val mutedColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
    val guideColor = MaterialTheme.colorScheme.outlineVariant
    val secondaryColor = MaterialTheme.colorScheme.secondary

    var selectedDayIndex by remember(points) {
        val peakIdx = points.indices.maxByOrNull { points[it].totalCents } ?: -1
        mutableIntStateOf(if (peakIdx >= 0 && points[peakIdx].totalCents > 0L) peakIdx else -1)
    }

    val maxVal = remember(points) {
        (points.maxOfOrNull { it.totalCents } ?: 0L).coerceAtLeast(1L)
    }

    Column(modifier = modifier) {
        val highlighted = points.getOrNull(selectedDayIndex)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (highlighted != null && highlighted.totalCents > 0L) {
                    "Day ${highlighted.dayOfMonth}: ${currency.formatCents(highlighted.totalCents)}"
                } else {
                    "Tap any bar to inspect a day"
                },
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Avg ${currency.formatCents(dailyAverageCents, includeDecimals = false)}/day",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        if (points.isEmpty()) return@detectTapGestures
                        val slotWidth = size.width / points.size.toFloat()
                        val idx = (offset.x / slotWidth).toInt().coerceIn(0, points.lastIndex)
                        selectedDayIndex = idx
                    }
                }
        ) {
            if (points.isEmpty()) return@Canvas

            val chartHeight = size.height - 10.dp.toPx()
            val slotWidth = size.width / points.size.toFloat()
            val barWidth = (slotWidth * 0.62f).coerceIn(3.dp.toPx(), 16.dp.toPx())

            // Average dashed line
            if (dailyAverageCents > 0L) {
                val avgY = chartHeight - ((dailyAverageCents.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f) * chartHeight)
                drawLine(
                    color = secondaryColor.copy(alpha = 0.65f),
                    start = Offset(0f, avgY),
                    end = Offset(size.width, avgY),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                )
            }

            // Baseline
            drawLine(
                color = guideColor,
                start = Offset(0f, chartHeight),
                end = Offset(size.width, chartHeight),
                strokeWidth = 1.dp.toPx()
            )

            points.forEachIndexed { idx, point ->
                val ratio = (point.totalCents.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                val barHeight = if (point.totalCents > 0L) {
                    (ratio * chartHeight).coerceAtLeast(6.dp.toPx())
                } else {
                    2.dp.toPx()
                }
                val x = idx * slotWidth + (slotWidth - barWidth) / 2f
                val y = chartHeight - barHeight
                val isSelected = idx == selectedDayIndex
                val color = when {
                    point.totalCents == 0L -> guideColor.copy(alpha = 0.45f)
                    isSelected -> secondaryColor
                    else -> if (selectedDayIndex >= 0) mutedColor else primaryColor
                }
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, y),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "1",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${points.size / 2}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${points.size}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
