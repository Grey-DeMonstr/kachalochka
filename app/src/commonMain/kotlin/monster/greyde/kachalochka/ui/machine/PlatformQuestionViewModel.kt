package monster.greyde.kachalochka.ui.machine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import monster.greyde.kachalochka.core.domain.gym.Machine
import monster.greyde.kachalochka.core.domain.gym.MachineId
import monster.greyde.kachalochka.core.domain.gym.MachineRepository
import monster.greyde.kachalochka.core.domain.gym.WeightMode
import monster.greyde.kachalochka.core.domain.identity.CurrentUser
import monster.greyde.kachalochka.ui.format.formatNumber
import monster.greyde.kachalochka.ui.format.unitLabel
import kotlin.time.Clock

data class PlatformAnswerUi(
    val id: MachineId,
    val name: String,
    val platform: String,
    val perSide: Boolean,
)

/** Asks what each own per-side platform weight means, until every one has an answer. */
class PlatformQuestionViewModel(
    private val machines: MachineRepository,
    private val currentUser: CurrentUser,
    private val clock: Clock,
) : ViewModel() {
    private val mutableQuestions = MutableStateFlow<List<PlatformAnswerUi>>(emptyList())
    val questions: StateFlow<List<PlatformAnswerUi>> = mutableQuestions

    fun check() {
        viewModelScope.launch {
            mutableQuestions.value =
                machines.all(currentUser.id()).filter(::unanswered).map {
                    val platform = "${formatNumber(it.platformWeight)} ${unitLabel(it)}"
                    PlatformAnswerUi(it.id, it.name, platform, perSide = false)
                }
        }
    }

    fun answer(
        id: MachineId,
        perSide: Boolean,
    ) = mutableQuestions.update { list ->
        list.map { if (it.id == id) it.copy(perSide = perSide) else it }
    }

    /** The answer only tells how the recorded weights were meant, so no set changes. */
    fun save() {
        val answers = mutableQuestions.value
        mutableQuestions.value = emptyList()
        viewModelScope.launch {
            val now = clock.now()
            answers.forEach { answer ->
                val machine = machines.byId(answer.id) ?: return@forEach
                machines.upsert(machine.copy(platformPerSide = answer.perSide, updatedAt = now))
            }
        }
    }

    fun later() {
        mutableQuestions.value = emptyList()
    }
}

// Only a platform beside the name enters the total, so only then does its meaning matter.
private fun unanswered(machine: Machine): Boolean =
    machine.weightMode == WeightMode.PerSide &&
        machine.platformWeight > 0 &&
        !machine.platformIncluded &&
        machine.platformPerSide == null
