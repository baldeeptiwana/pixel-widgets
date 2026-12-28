package com.baldeep.pixelwidgets

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.FloorsClimbedRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.temporal.ChronoUnit

/** What the Fitbit widget shows. A null value was not in Health Connect. */
data class FitData(
    val day: LocalDate,
    val steps: Long? = null,
    val meters: Double? = null,
    val activeKcal: Double? = null,
    val totalKcal: Double? = null,
    val floors: Double? = null,
    val bpm: Long? = null,
    /** Steps on the last 7 days, today last. */
    val week: List<Long> = emptyList(),
) {
    fun toJson(): String = JSONObject().apply {
        put("day", day.toString())
        steps?.let { put("steps", it) }
        meters?.let { put("meters", it) }
        activeKcal?.let { put("active", it) }
        totalKcal?.let { put("total", it) }
        floors?.let { put("floors", it) }
        bpm?.let { put("bpm", it) }
        put("week", JSONArray(week))
    }.toString()

    companion object {
        val sample = FitData(LocalDate.now(), 6482, 4720.0, 412.0, 1876.0, 9.0, 72, listOf(5200, 8100, 10400, 3900, 7600, 11200, 6482))

        fun fromJson(text: String): FitData? = try {
            val o = JSONObject(text)
            fun num(k: String) = if (o.has(k)) o.getDouble(k) else null
            val w = o.getJSONArray("week")
            FitData(
                LocalDate.parse(o.getString("day")), num("steps")?.toLong(), num("meters"), num("active"),
                num("total"), num("floors"), num("bpm")?.toLong(), List(w.length()) { w.getLong(it) },
            )
        } catch (e: org.json.JSONException) {
            null
        }
    }
}

object Health {
    const val GOOGLE_HEALTH = "com.fitbit.FitbitMobile"

    val permissions: Set<String> = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
        HealthPermission.getReadPermission(FloorsClimbedRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND,
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("health", Context.MODE_PRIVATE)

    /** The last numbers read, if they are of today. */
    fun saved(ctx: Context): FitData? =
        prefs(ctx).getString("data", null)?.let(FitData::fromJson)?.takeIf { it.day == LocalDate.now() }

    fun connected(ctx: Context) = prefs(ctx).getBoolean("connected", false)

    suspend fun granted(ctx: Context): Set<String> = try {
        if (HealthConnectClient.getSdkStatus(ctx) != HealthConnectClient.SDK_AVAILABLE) emptySet()
        else HealthConnectClient.getOrCreate(ctx).permissionController.getGrantedPermissions()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptySet()
    }

    /** Reads today's numbers and saves them. False if nothing could be read: the last numbers stay. */
    suspend fun refresh(ctx: Context): Boolean {
        val ok = granted(ctx)
        val stepsOk = HealthPermission.getReadPermission(StepsRecord::class) in ok
        prefs(ctx).edit().putBoolean("connected", stepsOk).apply()
        if (!stepsOk) return false
        return try {
            val data = read(HealthConnectClient.getOrCreate(ctx), ok)
            prefs(ctx).edit().putString("data", data.toJson()).apply()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Health Connect refuses reads at times (rate limit, no background access).
            false
        }
    }

    private suspend fun read(client: HealthConnectClient, ok: Set<String>): FitData {
        val today = LocalDate.now()
        val start = today.atStartOfDay()
        val now = LocalDateTime.now()

        val metrics = mutableSetOf<AggregateMetric<*>>(StepsRecord.COUNT_TOTAL)
        if (HealthPermission.getReadPermission(DistanceRecord::class) in ok) metrics += DistanceRecord.DISTANCE_TOTAL
        if (HealthPermission.getReadPermission(FloorsClimbedRecord::class) in ok) metrics += FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL
        if (HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class) in ok) metrics += ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL
        if (HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class) in ok) metrics += TotalCaloriesBurnedRecord.ENERGY_TOTAL
        val sum = client.aggregate(AggregateRequest(metrics, TimeRangeFilter.between(start, now)))

        val days = client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                setOf(StepsRecord.COUNT_TOTAL),
                TimeRangeFilter.between(start.minusDays(6), now),
                Period.ofDays(1),
            )
        ).associate { it.startTime.toLocalDate() to (it.result[StepsRecord.COUNT_TOTAL] ?: 0L) }

        val bpm = if (HealthPermission.getReadPermission(HeartRateRecord::class) in ok) {
            client.readRecords(
                ReadRecordsRequest(
                    HeartRateRecord::class,
                    TimeRangeFilter.between(Instant.now().minus(12, ChronoUnit.HOURS), Instant.now()),
                    ascendingOrder = false,
                    pageSize = 1,
                )
            ).records.firstOrNull()?.samples?.maxByOrNull { it.time }?.beatsPerMinute
        } else null

        return FitData(
            day = today,
            steps = sum[StepsRecord.COUNT_TOTAL] ?: 0L,
            meters = sum[DistanceRecord.DISTANCE_TOTAL]?.inMeters,
            activeKcal = sum[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories,
            totalKcal = sum[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories,
            floors = sum[FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL],
            bpm = bpm,
            week = (6L downTo 0L).map { days[today.minusDays(it)] ?: 0L },
        )
    }
}
