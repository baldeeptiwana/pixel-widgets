package com.baldeep.pixelwidgets

import android.content.Context
import android.content.pm.PackageManager
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.FloorsClimbedRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId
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
    val sleepMinutes: Long? = null,
    val resting: Long? = null,
    /** When the newest reading was taken, which tells how old the Fitbit's last sync is. Null if there is none. */
    val asOf: Long? = null,
) {
    /** Health Connect answered, but had nothing from Google Health. */
    val isEmpty get() = steps == null && meters == null && totalKcal == null && floors == null && bpm == null &&
        sleepMinutes == null && resting == null && week.all { it == 0L }

    fun toJson(): String = JSONObject().apply {
        put("day", day.toString())
        steps?.let { put("steps", it) }
        meters?.let { put("meters", it) }
        activeKcal?.let { put("active", it) }
        totalKcal?.let { put("total", it) }
        floors?.let { put("floors", it) }
        bpm?.let { put("bpm", it) }
        sleepMinutes?.let { put("sleep", it) }
        resting?.let { put("resting", it) }
        asOf?.let { put("asOf", it) }
        put("week", JSONArray(week))
    }.toString()

    companion object {
        val sample = FitData(LocalDate.now(), 6482, 4720.0, 412.0, 1876.0, 9.0, 72, listOf(5200, 8100, 10400, 3900, 7600, 11200, 6482), 437, 58, LocalDate.now().atTime(16, 5).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())

        fun fromJson(text: String): FitData? = try {
            val o = JSONObject(text)
            fun num(k: String) = if (o.has(k)) o.getDouble(k) else null
            val w = o.getJSONArray("week")
            FitData(
                LocalDate.parse(o.getString("day")), num("steps")?.toLong(), num("meters"), num("active"),
                num("total"), num("floors"), num("bpm")?.toLong(), List(w.length()) { w.getLong(it) },
                num("sleep")?.toLong(), num("resting")?.toLong(), if (o.has("asOf")) o.getLong("asOf") else null,
            )
        } catch (e: org.json.JSONException) {
            null
        }
    }
}

/** Whether Google Health may write to Health Connect. */
enum class Sharing { ON, OFF, NO_APP }

object Health {
    const val GOOGLE_HEALTH = "com.fitbit.FitbitMobile"

    /** Without a filter, Health Connect adds steps that the phone itself counted. */
    private val googleHealth = setOf(DataOrigin(GOOGLE_HEALTH))

    val permissions: Set<String> = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
        HealthPermission.getReadPermission(FloorsClimbedRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(RestingHeartRateRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND,
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("health", Context.MODE_PRIVATE)

    /** The last numbers read, if they are of today. */
    fun saved(ctx: Context): FitData? =
        prefs(ctx).getString("data", null)?.let(FitData::fromJson)?.takeIf { it.day == LocalDate.now() }

    /** Google Health's own access: this app can only read what that app may write. */
    fun sharing(ctx: Context): Sharing {
        val pm = ctx.packageManager
        try {
            pm.getPackageInfo(GOOGLE_HEALTH, 0)
        } catch (e: PackageManager.NameNotFoundException) {
            return Sharing.NO_APP
        }
        val any = listOf("STEPS", "HEART_RATE", "SLEEP", "DISTANCE")
            .any { pm.checkPermission("android.permission.health.WRITE_$it", GOOGLE_HEALTH) == PackageManager.PERMISSION_GRANTED }
        return if (any) Sharing.ON else Sharing.OFF
    }

    /** The numbers that are missing today although others came, and whether Google Health may write each. */
    fun gaps(ctx: Context, d: FitData): List<Pair<String, Boolean>> = listOf(
        Triple("distance", "DISTANCE", d.meters == null),
        Triple("calories", "TOTAL_CALORIES_BURNED", d.totalKcal == null),
        Triple("sleep", "SLEEP", d.sleepMinutes == null),
        Triple("heart rate", "HEART_RATE", d.bpm == null),
        Triple("resting heart rate", "RESTING_HEART_RATE", d.resting == null),
    ).filter { it.third }.map { (name, permission, _) ->
        name to (ctx.packageManager.checkPermission("android.permission.health.WRITE_$permission", GOOGLE_HEALTH) == PackageManager.PERMISSION_GRANTED)
    }

    /** Why the widget has no numbers at all, in a few words. Null if it has some, or if they are only on their way. */
    fun problem(ctx: Context): String? {
        if (!connected(ctx)) return "Tap to connect Health Connect"
        val data = saved(ctx)
        if (data != null && !data.isEmpty) return null
        return when {
            sharing(ctx) == Sharing.NO_APP -> "Google Health isn't installed"
            sharing(ctx) == Sharing.OFF -> "Google Health isn't sharing. Tap to fix"
            data != null -> "Nothing from Google Health yet. Tap for help"
            ctx.checkSelfPermission(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND) != PackageManager.PERMISSION_GRANTED ->
                "Background access is off. Tap to fix"
            else -> null
        }
    }

    /** Apps whose steps are in Health Connect, when Google Health's are not. */
    fun others(ctx: Context): List<String> =
        prefs(ctx).getString("others", null)?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()

    /** What Health Connect said when the last read failed. Null if it worked. */
    fun failure(ctx: Context): String? = prefs(ctx).getString("failure", null)

    private fun sourceName(ctx: Context, source: String): String = when {
        source == "android" || source.startsWith("com.android.healthconnect.phone") -> "this phone's own counter"
        source.startsWith("com.android.healthconnect.") -> "a connected device"
        else -> try {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(source, 0)).toString() + " ($source)"
        } catch (e: PackageManager.NameNotFoundException) {
            source
        }
    }

    /** Who else wrote a heartbeat or a night's sleep of late: something worn, which a phone's own step counter is not. */
    private suspend fun wornSources(client: HealthConnectClient, ok: Set<String>): Set<DataOrigin> {
        val lately = TimeRangeFilter.between(Instant.now().minus(24, ChronoUnit.HOURS), Instant.now())
        val out = mutableSetOf<DataOrigin>()
        if (HealthPermission.getReadPermission(HeartRateRecord::class) in ok) {
            out += client.readRecords(ReadRecordsRequest(HeartRateRecord::class, lately, ascendingOrder = false, pageSize = 1)).records.map { it.metadata.dataOrigin }
        }
        if (out.isEmpty() && HealthPermission.getReadPermission(SleepSessionRecord::class) in ok) {
            out += client.readRecords(ReadRecordsRequest(SleepSessionRecord::class, lately, ascendingOrder = false, pageSize = 1)).records.map { it.metadata.dataOrigin }
        }
        return out
    }

    private suspend fun findOthers(ctx: Context, client: HealthConnectClient): List<String> = try {
        val now = LocalDateTime.now()
        client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(now.minusDays(7), now)))
            .dataOrigins.map { sourceName(ctx, it.packageName) }.distinct()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    fun connected(ctx: Context) = prefs(ctx).getBoolean("connected", false)

    /** What the person has allowed. Null if Health Connect did not answer, which says nothing about access. */
    suspend fun granted(ctx: Context): Set<String>? = try {
        if (HealthConnectClient.getSdkStatus(ctx) != HealthConnectClient.SDK_AVAILABLE) emptySet()
        else HealthConnectClient.getOrCreate(ctx).permissionController.getGrantedPermissions()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** Reads today's numbers and saves them. False if nothing could be read: the last numbers stay. */
    suspend fun refresh(ctx: Context): Boolean {
        val ok = granted(ctx) ?: return false
        val stepsOk = HealthPermission.getReadPermission(StepsRecord::class) in ok
        prefs(ctx).edit().putBoolean("connected", stepsOk).apply()
        if (!stepsOk) return false
        return try {
            val client = HealthConnectClient.getOrCreate(ctx)
            var data = read(client, ok, googleHealth)
            if (data.isEmpty) {
                val worn = wornSources(client, ok)
                if (worn.isNotEmpty()) data = read(client, ok, worn)
            }
            val others = if (data.isEmpty) findOthers(ctx, client) else emptyList()
            prefs(ctx).edit().putString("data", data.toJson()).putString("others", others.joinToString("\n")).remove("failure").apply()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Health Connect refuses reads at times (rate limit, no background access).
            prefs(ctx).edit().putString("failure", e.message ?: e.javaClass.simpleName).apply()
            false
        }
    }

    private val awake = setOf(
        SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
    )

    private fun minutesAsleep(s: SleepSessionRecord): Long {
        val out = s.stages.filter { it.stage in awake }.sumOf { Duration.between(it.startTime, it.endTime).toMinutes() }
        return Duration.between(s.startTime, s.endTime).toMinutes() - out
    }

    private suspend fun read(client: HealthConnectClient, ok: Set<String>, from: Set<DataOrigin>): FitData {
        val today = LocalDate.now()
        val start = today.atStartOfDay()
        val now = LocalDateTime.now()

        val metrics = mutableSetOf<AggregateMetric<*>>(StepsRecord.COUNT_TOTAL)
        if (HealthPermission.getReadPermission(DistanceRecord::class) in ok) metrics += DistanceRecord.DISTANCE_TOTAL
        if (HealthPermission.getReadPermission(FloorsClimbedRecord::class) in ok) metrics += FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL
        if (HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class) in ok) metrics += ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL
        if (HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class) in ok) metrics += TotalCaloriesBurnedRecord.ENERGY_TOTAL
        val sum = client.aggregate(AggregateRequest(metrics, TimeRangeFilter.between(start, now), from))

        val days = client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                setOf(StepsRecord.COUNT_TOTAL),
                TimeRangeFilter.between(start.minusDays(6), now),
                Period.ofDays(1),
                from,
            )
        ).associate { it.startTime.toLocalDate() to (it.result[StepsRecord.COUNT_TOTAL] ?: 0L) }

        // A phone has no pulse sensor, so a heart reading from any source is one from the wrist
        suspend fun beatBy(by: Set<DataOrigin>) = if (HealthPermission.getReadPermission(HeartRateRecord::class) in ok) {
            client.readRecords(
                ReadRecordsRequest(
                    HeartRateRecord::class,
                    TimeRangeFilter.between(Instant.now().minus(12, ChronoUnit.HOURS), Instant.now()),
                    dataOriginFilter = by,
                    ascendingOrder = false,
                    pageSize = 1,
                )
            ).records.firstOrNull()?.samples?.maxByOrNull { it.time }
        } else null

        suspend fun restingBy(by: Set<DataOrigin>) = if (HealthPermission.getReadPermission(RestingHeartRateRecord::class) in ok) {
            client.readRecords(
                ReadRecordsRequest(
                    RestingHeartRateRecord::class,
                    // To the end of today, as the day's value may carry a time later than now
                    TimeRangeFilter.between(start.minusDays(1), start.plusDays(1)),
                    dataOriginFilter = by,
                    ascendingOrder = false,
                    pageSize = 1,
                )
            ).records.firstOrNull()?.beatsPerMinute
        } else null

        val beat = beatBy(from) ?: beatBy(emptySet())
        val resting = restingBy(from) ?: restingBy(emptySet())

        // Last night: the longest sleep that ended today
        val sleep = if (HealthPermission.getReadPermission(SleepSessionRecord::class) in ok) {
            client.readRecords(ReadRecordsRequest(SleepSessionRecord::class, TimeRangeFilter.between(start.minusHours(12), now), from))
                .records
                .filter { it.endTime.atZone(ZoneId.systemDefault()).toLocalDate() == today }
                .maxOfOrNull(::minutesAsleep)
        } else null

        // With no heart reading, the end of the newest steps
        val newest = beat?.time ?: client.readRecords(
            ReadRecordsRequest(
                StepsRecord::class,
                TimeRangeFilter.between(start, now),
                dataOriginFilter = from,
                ascendingOrder = false,
                pageSize = 1,
            )
        ).records.firstOrNull()?.endTime

        return FitData(
            day = today,
            steps = sum[StepsRecord.COUNT_TOTAL],
            meters = sum[DistanceRecord.DISTANCE_TOTAL]?.inMeters,
            activeKcal = sum[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories,
            totalKcal = sum[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories,
            floors = sum[FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL],
            bpm = beat?.beatsPerMinute,
            sleepMinutes = sleep,
            resting = resting,
            asOf = newest?.let { minOf(it, Instant.now()).toEpochMilli() },
            week = (6L downTo 0L).map { days[today.minusDays(it)] ?: 0L },
        )
    }
}
