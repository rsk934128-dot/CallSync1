package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.CallRecording
import com.example.model.RegisteredDevice
import com.example.ui.screens.formatTotalDurationSummary
import com.example.ui.theme.AmberWarning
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
import com.example.ui.theme.VioletAccent
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

private enum class TrendChartMode {
  STACKED_BAR,
  AREA_LINE,
}

data class TrendDeviceInfo(
  val deviceId: String,
  val deviceName: String,
  val totalSeconds: Long,
  val totalCalls: Int,
  val colorIndex: Int,
)

data class DailyDeviceBucket(
  val deviceId: String,
  val durationSeconds: Long,
  val callCount: Int,
)

data class DailyCallTrendPoint(
  val dayStartEpochMs: Long,
  val shortLabel: String,
  val fullDateLabel: String,
  val totalDurationSeconds: Long,
  val totalCallCount: Int,
  val perDevice: Map<String, DailyDeviceBucket>,
)

data class SevenDayCallTrendData(
  val days: List<DailyCallTrendPoint>,
  val devices: List<TrendDeviceInfo>,
  val totalDurationSeconds: Long,
  val totalCalls: Int,
  val averageDailySeconds: Long,
)

private fun startOfDayCalendar(offsetDaysFromToday: Int): Calendar =
  Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
    add(Calendar.DAY_OF_YEAR, offsetDaysFromToday)
  }

private fun formatShortDayLabel(date: Date, isToday: Boolean): String {
  if (isToday) return "আজ"
  return when (Calendar.getInstance().apply { time = date }.get(Calendar.DAY_OF_WEEK)) {
    Calendar.SUNDAY -> "রবি"
    Calendar.MONDAY -> "সোম"
    Calendar.TUESDAY -> "মঙ্গল"
    Calendar.WEDNESDAY -> "বুধ"
    Calendar.THURSDAY -> "বৃহঃ"
    Calendar.FRIDAY -> "শুক্র"
    Calendar.SATURDAY -> "শনি"
    else -> SimpleDateFormat("dd", Locale.getDefault()).format(date)
  }
}

private fun formatAxisDurationLabel(seconds: Long): String {
  val safe = seconds.coerceAtLeast(0L)
  return when {
    safe == 0L -> "0"
    safe >= 3600L -> String.format(Locale.US, "%.1fh", safe / 3600.0)
    safe >= 60L -> "${safe / 60L}m"
    else -> "${safe}s"
  }
}

private fun computeSevenDayTrends(
  recordings: List<CallRecording>,
  registeredDevices: List<RegisteredDevice>,
  selectedDeviceId: String?,
): SevenDayCallTrendData {
  val deviceLookup = registeredDevices.associateBy { it.deviceId }
  val dayStarts = (-6..0).map { offset -> startOfDayCalendar(offset).timeInMillis }
  val tomorrowStartMs = startOfDayCalendar(1).timeInMillis
  val windowStartMs = dayStarts.first()

  val dayDeviceAgg = Array(7) { linkedMapOf<String, DailyDeviceBucket>() }
  val deviceTotals = linkedMapOf<String, Triple<String, Long, Int>>()

  for (rec in recordings) {
    val recDate = rec.createdAt?.toDate() ?: rec.updatedAt?.toDate() ?: continue
    val recMs = recDate.time
    if (recMs < windowStartMs || recMs >= tomorrowStartMs) continue

    val devId = rec.deviceId.trim().ifEmpty { "_unknown_" }
    val resolvedName =
      if (devId == "_unknown_") {
        rec.deviceName.ifBlank { "অন্যান্য ডিভাইস" }
      } else {
        deviceLookup[devId]?.let { it.deviceName.ifBlank { it.deviceModel } }
          ?.ifBlank { rec.deviceName }
          ?: rec.deviceName.ifBlank { "ফোন (${devId.take(6)})" }
      }

    val dur = rec.durationSeconds.coerceAtLeast(0L)
    val prevTot = deviceTotals[devId]
    deviceTotals[devId] =
      Triple(
        prevTot?.first?.ifBlank { resolvedName } ?: resolvedName,
        (prevTot?.second ?: 0L) + dur,
        (prevTot?.third ?: 0) + 1,
      )

    if (selectedDeviceId != null && devId != selectedDeviceId) continue

    var dayIndex = -1
    for (i in 0..6) {
      val nextStart = if (i < 6) dayStarts[i + 1] else tomorrowStartMs
      if (recMs >= dayStarts[i] && recMs < nextStart) {
        dayIndex = i
        break
      }
    }
    if (dayIndex in 0..6) {
      val map = dayDeviceAgg[dayIndex]
      val prev = map[devId]
      map[devId] =
        DailyDeviceBucket(
          deviceId = devId,
          durationSeconds = (prev?.durationSeconds ?: 0L) + dur,
          callCount = (prev?.callCount ?: 0) + 1,
        )
    }
  }

  val orderedDevices =
    deviceTotals.entries
      .sortedWith(
        compareByDescending<Map.Entry<String, Triple<String, Long, Int>>> { it.value.second }
          .thenByDescending { it.value.third }
      )
      .mapIndexed { idx, entry ->
        TrendDeviceInfo(
          deviceId = entry.key,
          deviceName = entry.value.first,
          totalSeconds = entry.value.second,
          totalCalls = entry.value.third,
          colorIndex = idx,
        )
      }

  val fullDateFmt = SimpleDateFormat("dd MMM", Locale.getDefault())
  val days =
    dayStarts.mapIndexed { idx, startMs ->
      val date = Date(startMs)
      val buckets = dayDeviceAgg[idx]
      val totalDur = buckets.values.sumOf { it.durationSeconds }
      val totalCnt = buckets.values.sumOf { it.callCount }
      val shortLabel = formatShortDayLabel(date, isToday = idx == 6)
      val fullLabel =
        if (idx == 6) "আজ • ${fullDateFmt.format(date)}"
        else if (idx == 5) "গতকাল • ${fullDateFmt.format(date)}"
        else "$shortLabel • ${fullDateFmt.format(date)}"
      DailyCallTrendPoint(
        dayStartEpochMs = startMs,
        shortLabel = shortLabel,
        fullDateLabel = fullLabel,
        totalDurationSeconds = totalDur,
        totalCallCount = totalCnt,
        perDevice = buckets,
      )
    }

  val totalDuration = days.sumOf { it.totalDurationSeconds }
  val totalCalls = days.sumOf { it.totalCallCount }
  return SevenDayCallTrendData(
    days = days,
    devices = orderedDevices,
    totalDurationSeconds = totalDuration,
    totalCalls = totalCalls,
    averageDailySeconds = totalDuration / 7L,
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CallDurationTrendCard(
  recordings: List<CallRecording>,
  devices: List<RegisteredDevice>,
  modifier: Modifier = Modifier,
) {
  var chartMode by remember { mutableStateOf(TrendChartMode.STACKED_BAR) }
  var selectedDeviceFilter by remember { mutableStateOf<String?>(null) }

  val trendData =
    remember(recordings, devices, selectedDeviceFilter) {
      computeSevenDayTrends(recordings, devices, selectedDeviceFilter)
    }

  val defaultDayIndex =
    remember(trendData.days) {
      if (trendData.days.lastOrNull()?.totalCallCount ?: 0 > 0) 6
      else {
        val peakIdx = trendData.days.indices.maxByOrNull { trendData.days[it].totalDurationSeconds }
        if (peakIdx != null && trendData.days[peakIdx].totalDurationSeconds > 0L) peakIdx else 6
      }
    }
  var selectedDayIndex by remember(defaultDayIndex) { mutableIntStateOf(defaultDayIndex) }

  val segmentPalette =
    remember {
      listOf(EmeraldBright, CyanSecondary, AmberWarning, VioletAccent, EmeraldPrimary)
    }
  val deviceColorMap =
    remember(trendData.devices, segmentPalette) {
      trendData.devices.associate { it.deviceId to segmentPalette[it.colorIndex % segmentPalette.size] }
    }

  val rawMaxSec = remember(trendData.days) { trendData.days.maxOfOrNull { it.totalDurationSeconds } ?: 0L }
  val yAxisMaxSec =
    remember(rawMaxSec) {
      when {
        rawMaxSec <= 0L -> 60L
        rawMaxSec < 60L -> ((ceil(rawMaxSec / 15.0) * 15.0).toLong()).coerceAtLeast(30L)
        rawMaxSec < 600L -> ((ceil(rawMaxSec / 60.0) * 60.0).toLong())
        rawMaxSec < 3600L -> ((ceil(rawMaxSec / 300.0) * 300.0).toLong())
        else -> ((ceil(rawMaxSec / 900.0) * 900.0).toLong())
      }
    }

  val animProgress by
    animateFloatAsState(
      targetValue = 1f,
      animationSpec = tween(durationMillis = 550),
      label = "call_duration_trend_anim",
    )

  val selectedDay = trendData.days.getOrElse(selectedDayIndex) { trendData.days.last() }

  Surface(
    color = SlateCard,
    shape = MaterialTheme.shapes.large,
    modifier =
      modifier
        .fillMaxWidth()
        .border(
          width = 1.dp,
          brush =
            Brush.linearGradient(
              listOf(
                CyanSecondary.copy(alpha = 0.45f),
                EmeraldPrimary.copy(alpha = 0.30f),
                SlateBorder,
              )
            ),
          shape = MaterialTheme.shapes.large,
        )
        .testTag("call_duration_trend_card"),
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .background(
            Brush.linearGradient(
              listOf(CyanContainer.copy(alpha = 0.24f), SlateCard)
            )
          )
          .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Header + Chart Type Toggle (Stacked Bar / Smooth Area Line)
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.weight(1f),
        ) {
          Box(
            modifier =
              Modifier.size(38.dp)
                .clip(CircleShape)
                .background(CyanContainer.copy(alpha = 0.85f))
                .border(1.dp, CyanSecondary.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.BarChart,
              contentDescription = "৭ দিনের কল ট্রেন্ড",
              tint = CyanSecondary,
              modifier = Modifier.size(20.dp),
            )
          }
          Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
              text = "৭ দিনের কল ট্রেন্ড",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "সব সিঙ্কড ডিভাইসের কল দৈর্ঘ্য বিশ্লেষণ",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        Surface(
          color = MidnightNavy.copy(alpha = 0.85f),
          shape = RoundedCornerShape(50),
          modifier = Modifier.border(1.dp, SlateBorder, RoundedCornerShape(50)),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            ChartModeIconButton(
              selected = chartMode == TrendChartMode.STACKED_BAR,
              icon = Icons.Rounded.BarChart,
              contentDescription = "বার চার্ট",
              testTag = "trend_mode_bar_button",
              onClick = { chartMode = TrendChartMode.STACKED_BAR },
            )
            ChartModeIconButton(
              selected = chartMode == TrendChartMode.AREA_LINE,
              icon = Icons.Rounded.ShowChart,
              contentDescription = "লাইন ট্রেন্ড চার্ট",
              testTag = "trend_mode_line_button",
              onClick = { chartMode = TrendChartMode.AREA_LINE },
            )
          }
        }
      }

      // 7-Day Aggregate Stat Tiles
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        TrendSummaryPill(
          label = "৭ দিনে মোট",
          value = formatTotalDurationSummary(trendData.totalDurationSeconds),
          accent = EmeraldBright,
          modifier = Modifier.weight(1f),
        )
        TrendSummaryPill(
          label = "মোট কল",
          value = trendData.totalCalls.toString(),
          accent = CyanSecondary,
          modifier = Modifier.weight(1f),
        )
        TrendSummaryPill(
          label = "দৈনিক গড়",
          value = formatTotalDurationSummary(trendData.averageDailySeconds),
          accent = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f),
        )
      }

      // Chart Area (Y-axis + Canvas + Interactive Tap Columns)
      val gridColor = SlateBorder.copy(alpha = 0.55f)
      val highlightBg = CyanSecondary.copy(alpha = 0.12f)
      val mutedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
          modifier = Modifier.fillMaxWidth().height(156.dp),
        ) {
          Row(modifier = Modifier.fillMaxSize()) {
            // Y-axis Labels
            Column(
              modifier = Modifier.width(34.dp).fillMaxHeight().padding(top = 6.dp, bottom = 2.dp),
              verticalArrangement = Arrangement.SpaceBetween,
              horizontalAlignment = Alignment.End,
            ) {
              Text(
                text = formatAxisDurationLabel(yAxisMaxSec),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = mutedLabelColor,
                maxLines = 1,
              )
              Text(
                text = formatAxisDurationLabel(yAxisMaxSec / 2L),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = mutedLabelColor,
                maxLines = 1,
              )
              Text(
                text = "0",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = mutedLabelColor,
                maxLines = 1,
              )
            }

            // Canvas Plot + Invisible Tap Slots
            Box(
              modifier =
                Modifier.weight(1f)
                  .fillMaxHeight()
                  .padding(start = 6.dp, top = 8.dp, bottom = 4.dp),
            ) {
              Canvas(
                modifier =
                  Modifier.fillMaxSize()
                    .testTag("call_duration_trend_canvas"),
              ) {
                val plotW = size.width
                val plotH = size.height
                if (plotW <= 0f || plotH <= 0f) return@Canvas

                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                // Horizontal Grid Lines (top, mid, bottom)
                listOf(0f, 0.5f, 1f).forEach { frac ->
                  val y = plotH * frac
                  drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(plotW, y),
                    strokeWidth = if (frac == 1f) 1.5.dp.toPx() else 1.dp.toPx(),
                    pathEffect = if (frac == 1f) null else dashEffect,
                  )
                }

                val slotW = plotW / 7f

                // Selected Day Column Highlight
                drawRoundRect(
                  color = highlightBg,
                  topLeft = Offset(selectedDayIndex * slotW + 2.dp.toPx(), 0f),
                  size = Size((slotW - 4.dp.toPx()).coerceAtLeast(1f), plotH),
                  cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                )

                if (chartMode == TrendChartMode.STACKED_BAR) {
                  val barW = (slotW * 0.54f).coerceIn(10.dp.toPx(), 28.dp.toPx())
                  val deviceOrder = trendData.devices.map { it.deviceId }

                  trendData.days.forEachIndexed { dayIdx, day ->
                    val centerX = dayIdx * slotW + slotW / 2f
                    val leftX = centerX - barW / 2f
                    if (day.totalDurationSeconds <= 0L) {
                      // Subtle zero baseline cap
                      drawRoundRect(
                        color = SlateBorder.copy(alpha = 0.7f),
                        topLeft = Offset(leftX, plotH - 2.dp.toPx()),
                        size = Size(barW, 2.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                      )
                    } else {
                      var cursorBottomY = plotH
                      val activeEntries =
                        deviceOrder.mapNotNull { devId ->
                          day.perDevice[devId]?.takeIf { it.durationSeconds > 0L }
                        }
                      val gapPx = if (activeEntries.size > 1) 2.dp.toPx() else 0f

                      activeEntries.forEachIndexed { segIdx, bucket ->
                        val ratio = (bucket.durationSeconds.toFloat() / yAxisMaxSec.toFloat()).coerceIn(0f, 1f)
                        val rawH = (plotH * ratio * animProgress)
                        val segH = rawH.coerceAtLeast(3.dp.toPx()).coerceAtMost(cursorBottomY)
                        val topY = (cursorBottomY - segH).coerceAtLeast(0f)
                        val segColor =
                          deviceColorMap[bucket.deviceId] ?: EmeraldBright
                        val alpha = if (dayIdx == selectedDayIndex) 1f else 0.82f
                        drawRoundRect(
                          color = segColor.copy(alpha = alpha),
                          topLeft = Offset(leftX, topY),
                          size = Size(barW, segH),
                          cornerRadius =
                            if (segIdx == activeEntries.lastIndex) CornerRadius(5.dp.toPx(), 5.dp.toPx())
                            else CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                        )
                        cursorBottomY = (topY - gapPx).coerceAtLeast(0f)
                      }
                    }
                  }
                } else {
                  // Smooth Area Line Chart Mode
                  val lineColor =
                    selectedDeviceFilter?.let { deviceColorMap[it] } ?: EmeraldBright
                  val points =
                    trendData.days.mapIndexed { idx, day ->
                      val x = idx * slotW + slotW / 2f
                      val ratio =
                        (day.totalDurationSeconds.toFloat() / yAxisMaxSec.toFloat()).coerceIn(0f, 1f)
                      val y = plotH - (plotH * ratio * animProgress)
                      Offset(x, y)
                    }

                  if (points.size >= 2) {
                    val linePath = Path().apply {
                      moveTo(points.first().x, points.first().y)
                      for (i in 1 until points.size) {
                        val prev = points[i - 1]
                        val curr = points[i]
                        val midX = (prev.x + curr.x) / 2f
                        cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                      }
                    }
                    val fillPath =
                      Path().apply {
                        addPath(linePath)
                        lineTo(points.last().x, plotH)
                        lineTo(points.first().x, plotH)
                        close()
                      }
                    drawPath(
                      path = fillPath,
                      brush =
                        Brush.verticalGradient(
                          colors = listOf(lineColor.copy(alpha = 0.36f), Color.Transparent),
                          startY = 0f,
                          endY = plotH,
                        ),
                    )
                    drawPath(
                      path = linePath,
                      color = lineColor,
                      style =
                        Stroke(
                          width = 2.6.dp.toPx(),
                          cap = StrokeCap.Round,
                          join = StrokeJoin.Round,
                        ),
                    )
                  }

                  points.forEachIndexed { idx, pt ->
                    val isSel = idx == selectedDayIndex
                    if (isSel) {
                      drawLine(
                        color = lineColor.copy(alpha = 0.55f),
                        start = Offset(pt.x, pt.y),
                        end = Offset(pt.x, plotH),
                        strokeWidth = 1.2.dp.toPx(),
                        pathEffect = dashEffect,
                      )
                      drawCircle(
                        color = lineColor.copy(alpha = 0.25f),
                        radius = 9.dp.toPx(),
                        center = pt,
                      )
                    }
                    drawCircle(
                      color = if (isSel) MidnightNavy else lineColor,
                      radius = if (isSel) 5.dp.toPx() else 3.2.dp.toPx(),
                      center = pt,
                    )
                    if (isSel) {
                      drawCircle(
                        color = lineColor,
                        radius = 5.dp.toPx(),
                        center = pt,
                        style = Stroke(width = 2.2.dp.toPx()),
                      )
                    }
                  }
                }
              }

              // 7 Full-height Clickable Slots for Reliable Tap Selection
              Row(modifier = Modifier.fillMaxSize()) {
                trendData.days.forEachIndexed { idx, day ->
                  Box(
                    modifier =
                      Modifier.weight(1f)
                        .fillMaxHeight()
                        .minimumInteractiveComponentSize()
                        .clickable { selectedDayIndex = idx }
                        .testTag("trend_day_slot_$idx"),
                  )
                }
              }
            }
          }
        }

        // X-Axis Day Labels aligned under plot columns
        Row(
          modifier = Modifier.fillMaxWidth().padding(start = 40.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          trendData.days.forEachIndexed { idx, day ->
            val isSelected = idx == selectedDayIndex
            Text(
              text = day.shortLabel,
              style =
                MaterialTheme.typography.labelSmall.copy(
                  fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                ),
              color = if (isSelected) EmeraldBright else mutedLabelColor,
              textAlign = TextAlign.Center,
              maxLines = 1,
              modifier =
                Modifier.weight(1f)
                  .clip(RoundedCornerShape(6.dp))
                  .clickable { selectedDayIndex = idx }
                  .padding(vertical = 2.dp),
            )
          }
        }
      }

      // Selected Day Tooltip Detail Box
      Surface(
        color = MidnightNavy.copy(alpha = 0.68f),
        shape = MaterialTheme.shapes.medium,
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, SlateBorder.copy(alpha = 0.65f), MaterialTheme.shapes.medium)
            .testTag("trend_selected_day_tooltip"),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = selectedDay.fullDateLabel,
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text =
                "${formatTotalDurationSummary(selectedDay.totalDurationSeconds)} • ${selectedDay.totalCallCount}টি কল",
              style =
                MaterialTheme.typography.labelMedium.copy(
                  fontFamily = MonoFontFamily,
                  fontWeight = FontWeight.Bold,
                ),
              color = EmeraldBright,
            )
          }

          if (selectedDay.perDevice.isEmpty()) {
            Text(
              text = "এই দিনে কোনো কল রেকর্ড পাওয়া যায়নি",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              trendData.devices.forEach { dev ->
                val bucket = selectedDay.perDevice[dev.deviceId] ?: return@forEach
                val dotColor = deviceColorMap[dev.deviceId] ?: EmeraldBright
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                  Box(
                    modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor)
                  )
                  Text(
                    text =
                      "${dev.deviceName}: ${formatTotalDurationSummary(bucket.durationSeconds)} (${bucket.callCount})",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
        }
      }

      // Interactive Device Legend (Tap to filter trend chart to a single device)
      if (trendData.devices.isNotEmpty()) {
        FlowRow(
          modifier = Modifier.fillMaxWidth().testTag("trend_device_legend"),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          trendData.devices.forEach { dev ->
            val dotColor = deviceColorMap[dev.deviceId] ?: EmeraldBright
            val isSelected = selectedDeviceFilter == dev.deviceId
            Surface(
              color =
                if (isSelected) dotColor.copy(alpha = 0.2f)
                else SlateElevated.copy(alpha = 0.65f),
              shape = RoundedCornerShape(50),
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .border(
                    width = 1.dp,
                    color = if (isSelected) dotColor else SlateBorder.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(50),
                  )
                  .clip(RoundedCornerShape(50))
                  .clickable {
                    selectedDeviceFilter = if (isSelected) null else dev.deviceId
                  }
                  .testTag("trend_legend_${dev.deviceId}"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Box(
                  modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor)
                )
                Text(
                  text = dev.deviceName,
                  style = MaterialTheme.typography.labelSmall,
                  color = if (isSelected) dotColor else MaterialTheme.colorScheme.onSurface,
                  fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ChartModeIconButton(
  selected: Boolean,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  contentDescription: String,
  testTag: String,
  onClick: () -> Unit,
) {
  Box(
    modifier =
      Modifier.minimumInteractiveComponentSize()
        .size(34.dp)
        .padding(2.dp)
        .clip(CircleShape)
        .background(if (selected) EmeraldContainer else Color.Transparent)
        .clickable(onClick = onClick)
        .testTag(testTag),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = contentDescription,
      tint = if (selected) EmeraldBright else MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(18.dp),
    )
  }
}

@Composable
private fun TrendSummaryPill(
  label: String,
  value: String,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = MidnightNavy.copy(alpha = 0.55f),
    shape = MaterialTheme.shapes.medium,
    modifier =
      modifier.border(1.dp, SlateBorder.copy(alpha = 0.55f), MaterialTheme.shapes.medium),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = value,
        style =
          MaterialTheme.typography.titleSmall.copy(
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.Bold,
          ),
        color = accent,
        maxLines = 1,
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
    }
  }
}
