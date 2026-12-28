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
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RespiratoryRateRecord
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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.reflect.KClass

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
    /** Last night, in minutes. Null if the sleep came without stages. */
    val deep: Long? = null,
    val rem: Long? = null,
    val light: Long? = null,
    /** Last night: milliseconds, and breaths per minute. */
    val hrv: Double? = null,
    val breaths: Double? = null,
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
        deep?.let { put("deep", it) }
        rem?.let { put("rem", it) }
        light?.let { put("light", it) }
        hrv?.let { put("hrv", it) }
        breaths?.let { put("breaths", it) }
        put("week", JSONArray(week))
    }.toString()

    companion object {
        val sample = FitData(LocalDate.now(), 6482, 4720.0, 412.0, 1876.0, 9.0, 72, listOf(5200, 8100, 10400, 3900, 7600, 11200, 6482), 437, 58, LocalDate.now().atTime(16, 5).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), 64, 98, 275, 48.0, 15.0)

        fun fromJson(text: String): FitData? = try {
            val o = JSONObject(text)
            fun num(k: String) = if (o.has(k)) o.getDouble(k) else null
            val w = o.getJSONArray("week")
            FitData(
                LocalDate.parse(o.getString("day")), num("steps")?.toLong(), num("meters"), num("active"),
                num("total"), num("floors"), num("bpm")?.toLong(), List(w.length()) { w.getLong(it) },
                num("sleep")?.toLong(), num("resting")?.toLong(), if (o.has("asOf")) o.getLong("asOf") else null,
                num("deep")?.toLong(), num("rem")?.toLong(), num("light")?.toLong(), num("hrv"), num("breaths"),
            )
        } catch (e: org.json.JSONException) {
            null
        }
    }
}

/** Whether Google Health may write to Health Connect. */
enum class Sharing { ON, OFF, NO_APP }

/** What came of a read. */
enum class Read { NEWER, SAME, FAILED }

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
        HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class),
        HealthPermission.getReadPermission(RespiratoryRateRecord::class),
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
    fun gaps(ctx: Context, d: FitData): List<Pair<String, Boolean>> {
        val shown = Widgets.ids(ctx, Kind.FIT).flatMap { Styles.load(ctx, Kind.FIT, it).stats }
        // Only for who shows them: nobody else needs to hear of them
        fun lacks(stat: Stat, permission: String, none: Boolean) =
            none && stat in shown && ctx.checkSelfPermission("android.permission.health.READ_$permission") == PackageManager.PERMISSION_GRANTED
        return listOf(
            Triple("distance", "DISTANCE", d.meters == null),
            Triple("calories", "TOTAL_CALORIES_BURNED", d.totalKcal == null),
            Triple("sleep", "SLEEP", d.sleepMinutes == null),
            Triple("heart rate", "HEART_RATE", d.bpm == null),
            Triple("resting heart rate", "RESTING_HEART_RATE", d.resting == null),
            Triple("heart rate variability", "HEART_RATE_VARIABILITY", lacks(Stat.HRV, "HEART_RATE_VARIABILITY", d.hrv == null)),
            Triple("breathing rate", "RESPIRATORY_RATE", lacks(Stat.BREATHING, "RESPIRATORY_RATE", d.breaths == null)),
        ).filter { it.third }.map { (name, permission, _) ->
            name to (ctx.packageManager.checkPermission("android.permission.health.WRITE_$permission", GOOGLE_HEALTH) == PackageManager.PERMISSION_GRANTED)
        }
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

    /** Reads today's numbers and saves them. If nothing could be read, the last numbers stay. */
    suspend fun refresh(ctx: Context): Read {
        val ok = granted(ctx) ?: return Read.FAILED.also { prefs(ctx).edit().putString("failure", "Health Connect didn't answer").apply() }
        val stepsOk = HealthPermission.getReadPermission(StepsRecord::class) in ok
        prefs(ctx).edit().putBoolean("connected", stepsOk).apply()
        if (!stepsOk) return Read.FAILED
        return try {
            val client = HealthConnectClient.getOrCreate(ctx)
            val old = saved(ctx)
            var data = read(client, ok, googleHealth, old)
            if (data.isEmpty) {
                val worn = wornSources(client, ok)
                if (worn.isNotEmpty()) data = read(client, ok, worn, old)
            }
            val others = if (data.isEmpty) findOthers(ctx, client) else emptyList()
            prefs(ctx).edit().putString("data", data.toJson()).putString("others", others.joinToString("\n")).remove("failure").apply()
            // Not the calories, whose sum grows with the clock alone
            if (old != null && data.asOf == old.asOf && data.steps == old.steps) Read.SAME else Read.NEWER
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Health Connect refuses reads at times (rate limit, no background access).
            prefs(ctx).edit().putString("failure", e.message ?: e.javaClass.simpleName).apply()
            Read.FAILED
        }
    }

    private val awake = setOf(
        SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
    )

    /** In the order in which the widget shows them. */
    private val asleep = listOf(SleepSessionRecord.STAGE_TYPE_DEEP, SleepSessionRecord.STAGE_TYPE_REM, SleepSessionRecord.STAGE_TYPE_LIGHT)

    private fun minutesIn(s: SleepSessionRecord, stages: Set<Int>): Long =
        s.stages.filter { it.stage in stages }.sumOf { Duration.between(it.startTime, it.endTime).toMinutes() }

    private fun minutesAsleep(s: SleepSessionRecord): Long = Duration.between(s.startTime, s.endTime).toMinutes() - minutesIn(s, awake)

    /** All at once, as a tap waits for it. Only the steps must succeed: a refused read keeps that number as it was in [old]. */
    private suspend fun read(client: HealthConnectClient, ok: Set<String>, from: Set<DataOrigin>, old: FitData?): FitData = coroutineScope {
        val today = LocalDate.now()
        val start = today.atStartOfDay()
        val now = LocalDateTime.now()

        suspend fun <T> or(last: T, get: suspend () -> T): T = try {
            get()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            last
        }

        suspend fun <R : Record> newest(type: KClass<R>, range: TimeRangeFilter, by: Set<DataOrigin>, count: Int = 1): List<R> =
            if (HealthPermission.getReadPermission(type) !in ok) emptyList()
            else client.readRecords(ReadRecordsRequest(type, range, dataOriginFilter = by, ascendingOrder = false, pageSize = count)).records

        // A phone has no sensor for the pulse or the breath, so such a reading from any source is one from the wrist
        suspend fun <R : Record> worn(type: KClass<R>, range: TimeRangeFilter, count: Int = 1): List<R> =
            newest(type, range, from, count).ifEmpty { newest(type, range, emptySet(), count) }

        val metrics = mutableSetOf<AggregateMetric<*>>(StepsRecord.COUNT_TOTAL)
        if (HealthPermission.getReadPermission(DistanceRecord::class) in ok) metrics += DistanceRecord.DISTANCE_TOTAL
        if (HealthPermission.getReadPermission(FloorsClimbedRecord::class) in ok) metrics += FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL
        if (HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class) in ok) metrics += ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL
        if (HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class) in ok) metrics += TotalCaloriesBurnedRecord.ENERGY_TOTAL
        val sums = async { client.aggregate(AggregateRequest(metrics, TimeRangeFilter.between(start, now), from)) }

        val week = async {
            or(old?.week ?: emptyList()) {
                val days = client.aggregateGroupByPeriod(
                    AggregateGroupByPeriodRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(start.minusDays(6), now), Period.ofDays(1), from)
                ).associate { it.startTime.toLocalDate() to (it.result[StepsRecord.COUNT_TOTAL] ?: 0L) }
                (6L downTo 0L).map { days[today.minusDays(it)] ?: 0L }
            }
        }

        // The pulse and its time. With no heart reading, the end of the newest steps.
        val beat = async {
            or(old?.bpm to old?.asOf) {
                val lately = TimeRangeFilter.between(Instant.now().minus(12, ChronoUnit.HOURS), Instant.now())
                val last = worn(HeartRateRecord::class, lately).firstOrNull()?.samples?.maxByOrNull { it.time }
                val time = last?.time ?: newest(StepsRecord::class, TimeRangeFilter.between(start, now), from).firstOrNull()?.endTime
                last?.beatsPerMinute to time?.let { minOf(it, Instant.now()).toEpochMilli() }
            }
        }

        // To the end of today, as the day's value may carry a time later than now
        val resting = async {
            or(old?.resting) { worn(RestingHeartRateRecord::class, TimeRangeFilter.between(start.minusDays(1), start.plusDays(1))).firstOrNull()?.beatsPerMinute }
        }

        // One value for the night, or many through it: the mean is right for both
        val night = TimeRangeFilter.between(start.minusHours(6), start.plusDays(1))
        val hrv = async {
            or(old?.hrv) { worn(HeartRateVariabilityRmssdRecord::class, night, 1000).map { it.heartRateVariabilityMillis }.takeIf { it.isNotEmpty() }?.average() }
        }
        val breaths = async {
            or(old?.breaths) { worn(RespiratoryRateRecord::class, night, 1000).map { it.rate }.takeIf { it.isNotEmpty() }?.average() }
        }

        // Last night: the longest sleep that ended today. Minutes asleep, and in each stage.
        val sleep = async {
            or(listOf(old?.sleepMinutes, old?.deep, old?.rem, old?.light)) {
                val last = newest(SleepSessionRecord::class, TimeRangeFilter.between(start.minusHours(12), now), from, 100)
                    .filter { it.endTime.atZone(ZoneId.systemDefault()).toLocalDate() == today }
                    .maxByOrNull(::minutesAsleep)
                val staged = last?.stages.orEmpty().any { it.stage in asleep }
                listOf(last?.let(::minutesAsleep)) + asleep.map { if (staged) minutesIn(last!!, setOf(it)) else null }
            }
        }

        val sum = sums.await()
        val (bpm, asOf) = beat.await()
        val (minutes, deep, rem, light) = sleep.await()
        FitData(
            day = today,
            steps = sum[StepsRecord.COUNT_TOTAL],
            meters = sum[DistanceRecord.DISTANCE_TOTAL]?.inMeters,
            activeKcal = sum[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories,
            totalKcal = sum[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories,
            floors = sum[FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL],
            bpm = bpm,
            sleepMinutes = minutes,
            resting = resting.await(),
            asOf = asOf,
            week = week.await(),
            deep = deep,
            rem = rem,
            light = light,
            hrv = hrv.await(),
            breaths = breaths.await(),
        )
    }
}
