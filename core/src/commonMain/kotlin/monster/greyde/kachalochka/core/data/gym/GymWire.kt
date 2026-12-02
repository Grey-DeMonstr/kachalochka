package monster.greyde.kachalochka.core.data.gym

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import monster.greyde.kachalochka.core.domain.gym.CalendarDay
import monster.greyde.kachalochka.core.domain.gym.DayBest
import monster.greyde.kachalochka.core.domain.gym.Machine
import monster.greyde.kachalochka.core.domain.gym.MachineId
import monster.greyde.kachalochka.core.domain.gym.PhotoId
import monster.greyde.kachalochka.core.domain.gym.Visit
import monster.greyde.kachalochka.core.domain.gym.VisitId
import monster.greyde.kachalochka.core.domain.gym.WeightMode
import monster.greyde.kachalochka.core.domain.gym.WeightUnit
import monster.greyde.kachalochka.core.domain.gym.WorkoutSet
import monster.greyde.kachalochka.core.domain.gym.WorkoutSetId
import monster.greyde.kachalochka.core.domain.identity.UserId
import kotlin.time.Instant

const val MACHINE_TABLE: String = "machine"
const val VISIT_TABLE: String = "visit"
const val WORKOUT_SET_TABLE: String = "workout_set"

fun WeightMode.wireName(): String =
    when (this) {
        WeightMode.Total -> "total"
        WeightMode.PerSide -> "per_side"
        WeightMode.Counterweight -> "counterweight"
    }

// A mode this version does not know must not stop a pull.
fun weightModeOf(wire: String): WeightMode =
    WeightMode.entries.firstOrNull { it.wireName() == wire } ?: WeightMode.Total

fun WeightUnit.wireName(): String =
    when (this) {
        WeightUnit.Kg -> "kg"
        WeightUnit.Lb -> "lb"
        WeightUnit.Custom -> "custom"
    }

internal fun photoIdOf(id: String?): PhotoId? =
    id?.let {
        try {
            PhotoId(it.lowercase())
        } catch (_: IllegalArgumentException) {
            null
        }
    }

internal fun machineIdsText(ids: List<MachineId>): String =
    Json.encodeToString(ids.map { it.value })

// An entry another client wrote that is not an id is dropped, not fatal.
internal fun machineIdsOf(text: String): List<MachineId> {
    val entries =
        try {
            Json.parseToJsonElement(text) as? JsonArray
        } catch (_: SerializationException) {
            null
        } ?: return emptyList()
    return entries
        .mapNotNull { (it as? JsonPrimitive)?.takeIf { value -> value.isString }?.content }
        .mapNotNull { runCatching { MachineId(it) }.getOrNull() }
        .distinct()
}

// A unit this version does not know must not stop a pull either.
fun weightUnitOf(wire: String): WeightUnit =
    WeightUnit.entries.firstOrNull { it.wireName() == wire } ?: WeightUnit.Kg

@Serializable
internal data class MachineRow(
    val id: String,
    @SerialName("user_id") val userId: String?,
    val name: String,
    @SerialName("setup_note") val setupNote: String,
    @SerialName("weight_mode") val weightMode: String,
    @SerialName("platform_weight") val platformWeight: Double,
    @SerialName("platform_included") val platformIncluded: Boolean,
    val unit: String,
    // No default: an upsert leaves a column it is not sent unchanged, and supabase-kt
    // skips defaults.
    @SerialName("unit_label") val unitLabel: String,
    @SerialName("weight_step") val weightStep: Double,
    @SerialName("updated_at") val updatedAt: String,
    val deleted: Boolean,
    @SerialName("cover_photo") val coverPhoto: String?,
    // A friend answer kept before this column existed has no value; null is never sent over one.
    @SerialName("platform_per_side") val platformPerSide: Boolean? = null,
) {
    fun toMachine(): Machine =
        Machine(
            id = MachineId(id),
            userId = userId?.let(::UserId),
            name = name,
            setupNote = setupNote,
            weightMode = weightModeOf(weightMode),
            platformWeight = platformWeight,
            platformIncluded = platformIncluded,
            unit = weightUnitOf(unit),
            unitLabel = unitLabel,
            weightStep = weightStep,
            updatedAt = Instant.parse(updatedAt),
            deleted = deleted,
            coverPhoto = photoIdOf(coverPhoto),
            platformPerSide = platformPerSide,
        )

    companion object {
        fun of(machine: Machine): MachineRow =
            MachineRow(
                id = machine.id.value,
                userId = machine.userId?.value,
                name = machine.name,
                setupNote = machine.setupNote,
                weightMode = machine.weightMode.wireName(),
                platformWeight = machine.platformWeight,
                platformIncluded = machine.platformIncluded,
                unit = machine.unit.wireName(),
                unitLabel = machine.unitLabel,
                weightStep = machine.weightStep,
                updatedAt = machine.updatedAt.toString(),
                deleted = machine.deleted,
                coverPhoto = machine.coverPhoto?.value,
                platformPerSide = machine.platformPerSide,
            )
    }
}

@Serializable
internal data class VisitRow(
    val id: String,
    @SerialName("user_id") val userId: String?,
    val day: String?,
    @SerialName("recorded_at") val recordedAt: String,
    // Clients before 1.0.2 read a visit without an end as their running visit.
    @SerialName("ended_at") val endedAt: String?,
    @SerialName("updated_at") val updatedAt: String,
    val deleted: Boolean,
    val planned: String,
) {
    fun toVisit(): Visit =
        Visit(
            id = VisitId(id),
            userId = userId?.let(::UserId),
            day = day?.let(CalendarDay::parse),
            recordedAt = Instant.parse(recordedAt),
            updatedAt = Instant.parse(updatedAt),
            deleted = deleted,
            planned = machineIdsOf(planned),
        )

    companion object {
        fun of(visit: Visit): VisitRow =
            VisitRow(
                id = visit.id.value,
                userId = visit.userId?.value,
                day = visit.day?.iso,
                recordedAt = visit.recordedAt.toString(),
                endedAt = visit.recordedAt.toString(),
                updatedAt = visit.updatedAt.toString(),
                deleted = visit.deleted,
                planned = machineIdsText(visit.planned),
            )
    }
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
internal data class WorkoutSetRow(
    val id: String,
    @SerialName("user_id") val userId: String?,
    @SerialName("visit_id") val visitId: String,
    @SerialName("machine_id") val machineId: String,
    val weight: Double,
    val reps: Int,
    val position: Int,
    @SerialName("recorded_at") val recordedAt: String,
    @SerialName("updated_at") val updatedAt: String,
    val deleted: Boolean,
    val comment: String,
    @SerialName("prior_best_weight") val priorBestWeight: Double? = null,
    @SerialName("prior_best_reps") val priorBestReps: Int? = null,
    @SerialName("prior_best_sets") val priorBestSets: Int? = null,
    // Sent when false as well, so a cleared flag reaches the server.
    @EncodeDefault val pyramid: Boolean = false,
) {
    fun toWorkoutSet(): WorkoutSet =
        WorkoutSet(
            id = WorkoutSetId(id),
            userId = userId?.let(::UserId),
            visitId = VisitId(visitId),
            machineId = MachineId(machineId),
            weight = weight,
            reps = reps,
            position = position,
            recordedAt = Instant.parse(recordedAt),
            updatedAt = Instant.parse(updatedAt),
            deleted = deleted,
            comment = comment,
            priorBest =
                priorBestWeight?.let {
                    DayBest(it, checkNotNull(priorBestReps), checkNotNull(priorBestSets))
                },
            pyramid = pyramid,
        )

    companion object {
        fun of(set: WorkoutSet): WorkoutSetRow =
            WorkoutSetRow(
                id = set.id.value,
                userId = set.userId?.value,
                visitId = set.visitId.value,
                machineId = set.machineId.value,
                weight = set.weight,
                reps = set.reps,
                position = set.position,
                recordedAt = set.recordedAt.toString(),
                updatedAt = set.updatedAt.toString(),
                deleted = set.deleted,
                comment = set.comment,
                priorBestWeight = set.priorBest?.weight,
                priorBestReps = set.priorBest?.reps,
                priorBestSets = set.priorBest?.sets,
                pyramid = set.pyramid,
            )
    }
}

/** The columns [WorkoutSetRepository.storePriorBest] writes. */
@Serializable
internal data class PriorBestPatch(
    @SerialName("prior_best_weight") val weight: Double,
    @SerialName("prior_best_reps") val reps: Int,
    @SerialName("prior_best_sets") val sets: Int,
    @SerialName("updated_at") val updatedAt: String,
)
