package monster.greyde.kachalochka.ui.machine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import monster.greyde.kachalochka.core.domain.gym.Machine
import monster.greyde.kachalochka.core.domain.gym.MachineId
import monster.greyde.kachalochka.core.domain.gym.WeightMode
import monster.greyde.kachalochka.fakes.FakeGym
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class PlatformQuestionViewModelTest {
    private val gym = FakeGym()
    private val t0 = gym.clock.current

    /** A per-side machine with a platform beside the name that nobody has answered for. */
    private val row =
        Machine.new("Low row", null, t0).copy(
            weightMode = WeightMode.PerSide,
            platformWeight = 5.0,
            platformPerSide = null,
        )

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = PlatformQuestionViewModel(gym.machines, gym.currentUser, gym.clock)

    @Test
    fun only_an_unanswered_platform_beside_a_per_side_weight_is_asked_about() =
        runTest {
            gym.machines.upsert(row)
            gym.machines.upsert(
                row.copy(id = MachineId.random(), name = "Answered", platformPerSide = false),
            )
            gym.machines.upsert(
                Machine.new("Total", null, t0).copy(platformWeight = 20.0, platformPerSide = null),
            )
            gym.machines.upsert(
                row.copy(id = MachineId.random(), name = "No platform", platformWeight = 0.0),
            )
            gym.machines.upsert(
                row.copy(id = MachineId.random(), name = "Added", platformIncluded = true),
            )

            val vm = viewModel().also { it.check() }

            assertEquals(
                listOf(PlatformAnswerUi(row.id, "Low row", "5 kg", perSide = false)),
                vm.questions.value,
            )
        }

    @Test
    fun saved_answers_are_written_and_asked_no_more() =
        runTest {
            gym.machines.upsert(row)
            gym.clock.current += 1.minutes
            val vm = viewModel().also { it.check() }

            vm.answer(row.id, perSide = true)
            vm.save()

            assertEquals(
                row.copy(platformPerSide = true, updatedAt = gym.clock.current),
                gym.machines.byId(row.id),
            )
            assertEquals(emptyList(), vm.questions.value)
            vm.check()
            assertEquals(emptyList(), vm.questions.value)
        }

    @Test
    fun a_question_put_off_writes_nothing() =
        runTest {
            gym.machines.upsert(row)
            val vm = viewModel().also { it.check() }

            vm.later()

            assertEquals(emptyList(), vm.questions.value)
            assertEquals(row, gym.machines.byId(row.id))
        }
}
