package monster.greyde.kachalochka.core.domain.gym

import monster.greyde.kachalochka.core.domain.identity.UserId
import kotlin.time.Instant

/** [Counterweight] assists the lift, so a smaller weight is progress. */
enum class WeightMode { Total, PerSide, Counterweight }

enum class WeightUnit { Kg, Lb, Custom }

data class Machine(
    val id: MachineId,
    val userId: UserId?,
    val name: String,
    val setupNote: String,
    val weightMode: WeightMode,
    val platformWeight: Double,
    val platformIncluded: Boolean,
    val unit: WeightUnit,
    val unitLabel: String,
    val weightStep: Double,
    val updatedAt: Instant,
    val deleted: Boolean,
    val tags: Set<String> = emptySet(),
    /** The photo chosen to stand for the machine; see [coverPhoto]. */
    val coverPhoto: PhotoId? = null,
    /** True when a per-side weight has the platform weight on each side; null until answered. */
    val platformPerSide: Boolean? = null,
) {
    companion object {
        fun new(
            name: String,
            userId: UserId?,
            now: Instant,
        ): Machine =
            Machine(
                id = MachineId.random(),
                userId = userId,
                name = name,
                setupNote = "",
                weightMode = WeightMode.Total,
                platformWeight = 0.0,
                platformIncluded = false,
                unit = WeightUnit.Kg,
                unitLabel = "",
                weightStep = 2.5,
                updatedAt = now,
                deleted = false,
                platformPerSide = false,
            )
    }
}

/** Of [own], the machine that stands for [shown]: one of its cluster, else one of its name. */
fun ownStandIn(
    shown: Machine,
    own: List<Machine>,
    clusters: MachineClusters,
): Machine? {
    val cluster = clusters.of(shown.id)
    return own.firstOrNull { it.id in cluster }
        ?: own.firstOrNull { sameName(it.name, shown.name) }
}

/** Machine names that differ only in letter case or outer spaces are one name. */
fun sameName(
    a: String,
    b: String,
): Boolean = a.trim().equals(b.trim(), ignoreCase = true)

/** [owner]'s copy of a friend's machine, tags and all, and the link that makes them one. */
fun linkedCopy(
    friend: Machine,
    owner: UserId?,
    now: Instant,
): Pair<Machine, MachineLink> {
    val copy =
        friend.copy(
            id = MachineId.random(),
            userId = owner,
            updatedAt = now,
            deleted = false,
        )
    return copy to MachineLink(MachineLinkId.random(), owner, copy.id, friend.id, now, false)
}

val machineOrder: Comparator<Machine> = compareBy { it.name.lowercase() }
