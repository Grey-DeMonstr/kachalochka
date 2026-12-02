package monster.greyde.kachalochka.core.domain.gym

import kotlin.time.Instant

private val Machine.sides: Int
    get() = if (weightMode == WeightMode.PerSide) 2 else 1

/** The platform weight a set's total has on top of its recorded weights. */
private val Machine.platformOffset: Double
    get() =
        when {
            platformIncluded -> 0.0
            platformPerSide == true -> platformWeight * sides
            else -> platformWeight
        }

/**
 * What every weight recorded on [from], in [to]'s unit and sides, changes by to keep its total
 * under [to]'s platform.
 */
fun platformShift(
    from: Machine,
    to: Machine,
): Double {
    val offset = convertedWeight(from.platformOffset, from.unit, to.unit, to.weightStep)
    return roundWeight((offset - to.platformOffset) / to.sides)
}

fun shiftedSets(
    sets: List<WorkoutSet>,
    shift: Double,
    now: Instant,
): List<WorkoutSet> =
    sets.map {
        it.copy(
            weight = roundWeight(it.weight + shift).coerceAtLeast(0.0),
            updatedAt = now,
        )
    }
