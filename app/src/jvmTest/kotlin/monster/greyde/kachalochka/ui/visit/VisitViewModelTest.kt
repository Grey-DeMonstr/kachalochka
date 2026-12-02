package monster.greyde.kachalochka.ui.visit

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import monster.greyde.kachalochka.core.data.identity.Account
import monster.greyde.kachalochka.core.data.identity.AccountSession
import monster.greyde.kachalochka.core.domain.friends.Friend
import monster.greyde.kachalochka.core.domain.friends.FriendsRepository
import monster.greyde.kachalochka.core.domain.gym.CalendarDay
import monster.greyde.kachalochka.core.domain.gym.Machine
import monster.greyde.kachalochka.core.domain.gym.MachineId
import monster.greyde.kachalochka.core.domain.gym.MachineLink
import monster.greyde.kachalochka.core.domain.gym.MachineLinkId
import monster.greyde.kachalochka.core.domain.gym.Photo
import monster.greyde.kachalochka.core.domain.gym.Visit
import monster.greyde.kachalochka.core.domain.gym.VisitId
import monster.greyde.kachalochka.core.domain.gym.WeightMode
import monster.greyde.kachalochka.core.domain.gym.WeightUnit
import monster.greyde.kachalochka.core.domain.gym.WorkoutSet
import monster.greyde.kachalochka.core.domain.gym.WorkoutSetId
import monster.greyde.kachalochka.core.domain.gym.linkedCopy
import monster.greyde.kachalochka.core.domain.identity.UserId
import monster.greyde.kachalochka.core.domain.profile.PreferredWeightUnit
import monster.greyde.kachalochka.core.domain.profile.Profile
import monster.greyde.kachalochka.fakes.FakeGym
import monster.greyde.kachalochka.ui.account.AccountAvatars
import monster.greyde.kachalochka.ui.account.Nickname
import monster.greyde.kachalochka.ui.family.SASHA
import monster.greyde.kachalochka.ui.family.childAccount
import monster.greyde.kachalochka.ui.family.traineeAccount
import monster.greyde.kachalochka.ui.friends.OLEG
import monster.greyde.kachalochka.ui.friends.PASHA
import monster.greyde.kachalochka.ui.friends.olegTrainedOn
import monster.greyde.kachalochka.ui.machine.MachineCatalogue
import monster.greyde.kachalochka.ui.machine.MachineReads
import monster.greyde.kachalochka.ui.strings.RuStrings
import monster.greyde.kachalochka.ui.strings.inRussian
import monster.greyde.kachalochka.ui.timer.RestTimer
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class VisitViewModelTest {
    private val gym = FakeGym()
    private val t0 = gym.clock.current
    private val today = CalendarDay(2023, 11, 14)
    private val seventh = CalendarDay(2023, 11, 7)
    private val visit = Visit(VisitId.random(), null, today, t0, t0, false)
    private val yesterday = VisitId.random()
    private val press =
        Machine
            .new(
                "Leg press",
                null,
                t0,
            ).copy(platformWeight = 20.0, setupNote = "Seat at 4")
    private val row = Machine.new("Pulldown", null, t0)
    private val timer = RestTimer(gym.clock)
    private val lastWeek = Visit(VisitId.random(), null, seventh, t0 - 7.days, t0, false)
    private val ivan = session("11111111-1111-4111-8111-111111111111", "Ivan")
    private val misha = session("22222222-2222-4222-8222-222222222222", "Misha")
    private val ivanVisit = Visit(VisitId.random(), ivan.account.userId, today, t0, t0, false)
    private val ivanPress =
        Machine
            .new("Leg press", ivan.account.userId, t0)
            .copy(weightStep = 5.0, setupNote = "Seat at 4")
    private val ivanFriend = Friend(ivan.account.userId, "Ivan")

    private fun session(
        id: String,
        name: String,
    ) = AccountSession(Account(UserId(id), "$name@example.test", name), "access", "refresh", t0)

    /** Ivan and Misha signed in, Ivan active on his own visit and his own machine. */
    private fun twoAccountGym(): FakeGym =
        FakeGym().withAccounts(ivan, misha, active = ivan).also {
            runBlocking {
                it.visits.upsert(ivanVisit)
                it.machines.upsert(ivanPress)
            }
        }

    private fun set(
        visitId: VisitId,
        machine: Machine,
        weight: Double,
        reps: Int,
        minutes: Int,
        owner: UserId? = null,
    ) = WorkoutSet(
        WorkoutSetId.random(),
        owner,
        visitId,
        machine.id,
        weight,
        reps,
        0,
        t0 + minutes.minutes,
        t0,
        false,
    )

    private fun todaySets() =
        gym.sets.rows.values
            .filter { it.visitId == visit.id }

    private fun viewModel(
        gym: FakeGym = this.gym,
        day: CalendarDay = today,
    ) = viewModelOver(gym, day, gym.friends, gym.catalogue, gym.machineReads)

    private fun viewModelOver(
        gym: FakeGym,
        day: CalendarDay,
        friends: FriendsRepository,
        catalogue: MachineCatalogue = gym.catalogueOver(gym.machineLinks, friends = friends),
        reads: MachineReads = gym.machineReadsOver(catalogue, friends),
    ) = VisitViewModel(
        day,
        gym.visits,
        gym.machines,
        gym.sets,
        gym.currentUser,
        gym.accounts,
        timer,
        gym.deviceClock,
        gym.sync,
        friends,
        Nickname(gym.profiles, gym.accounts),
        catalogue,
        reads,
        gym.profiles,
        AccountAvatars(gym.accounts, gym.profiles),
        gym.placement,
        gym.gymWrites,
        gym.unsaved,
        gym.setComments,
        gym.everyone,
    )

    @BeforeTest
    fun setUp() =
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher())
            gym.visits.upsert(visit)
            gym.machines.upsert(press)
            gym.machines.upsert(row)
            listOf(70.0 to 10, 70.0 to 10, 75.0 to 8).forEachIndexed { i, (w, r) ->
                gym.sets.upsert(set(yesterday, press, w, r, -(1.days.inWholeMinutes.toInt()) + i))
            }
        }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun the_visit_speaks_russian_when_entered_again() {
        val vm = viewModel().also { it.selectMachine(press.id) }

        inRussian {
            vm.refresh()
            val state = assertNotNull(vm.state.value)
            assertEquals("${RuStrings.weekday(2)}, ${RuStrings.dayMonth(14, 11)}", state.title)
            val form = assertNotNull(state.page?.form)
            assertEquals(RuStrings.newSet, form.title)
            assertEquals(RuStrings.saveSet, form.saveLabel)
            assertEquals(RuStrings.kg, form.weightUnit)
        }
    }

    /** The text the share popup hands over for the visit as shown. */
    private fun VisitViewModel.sharedText(groupByTag: Boolean = false): String =
        assertNotNull(state.value?.card?.shared).text(groupByTag)

    @Test
    fun a_visit_without_sets_cannot_be_shared() {
        val vm = viewModel().also { it.refresh() }

        assertNull(assertNotNull(vm.state.value).card)
    }

    @Test
    fun the_visit_is_shared_as_text_under_the_stored_nickname() =
        runTest {
            val gym = twoAccountGym()
            val owner = ivan.account.userId
            gym.profiles.upsert(Profile.new(owner, t0).copy(displayName = "Vanya"))
            gym.sets.upsert(set(ivanVisit.id, ivanPress, 80.0, 8, 0, owner))
            gym.sets.upsert(set(ivanVisit.id, ivanPress, 85.0, 8, 1, owner))
            val vm = viewModel(gym)

            assertEquals("Vanya, Tue\n\nLeg press 80-85kg 2x8", vm.sharedText())
        }

    @Test
    fun the_visit_is_shared_as_the_card_the_calendar_draws_for_it() =
        runTest {
            val gym = twoAccountGym()
            val owner = ivan.account.userId
            gym.sets.upsert(set(ivanVisit.id, ivanPress, 80.0, 8, 0, owner))
            val vm = viewModel(gym)

            val card = assertNotNull(vm.state.value?.card)
            assertEquals("Ivan", card.person.name)
            assertEquals(listOf("Leg press"), card.exercises?.map { it.name })
            assertEquals(ivanVisit.id, card.own?.id)
            assertEquals("Tuesday, 14 November", card.date)
        }

    @Test
    fun a_nickname_saved_while_the_visit_is_open_is_shared_after_a_refresh() =
        runTest {
            val gym = twoAccountGym()
            val owner = ivan.account.userId
            gym.sets.upsert(set(ivanVisit.id, ivanPress, 80.0, 8, 0, owner))
            val vm = viewModel(gym)

            gym.profiles.upsert(Profile.new(owner, t0).copy(displayName = "Vanya"))
            vm.refresh()

            assertEquals("Vanya, Tue", vm.sharedText().substringBefore("\n"))
        }

    @Test
    fun a_finished_sync_shows_the_sets_it_pulled() =
        runTest {
            val vm = viewModel()

            gym.sets.upsert(set(visit.id, press, 80.0, 8, 0))
            gym.sync.completePass()

            assertEquals(
                listOf(press.id),
                assertNotNull(vm.state.value).groups.map { it.machineId },
            )
        }

    @Test
    fun before_a_machine_is_chosen_the_sheet_is_empty() {
        val vm = viewModel().also { it.refresh() }

        val state = assertNotNull(vm.state.value)
        assertNull(state.page)
        assertEquals(0, state.groups.sumOf { it.sets.size })
    }

    @Test
    fun choosing_a_machine_seeds_the_steppers_from_the_best_set_of_the_previous_visit() {
        val vm = viewModel().also { it.selectMachine(press.id) }

        val page = assertNotNull(vm.state.value?.page)
        assertEquals("Leg press", page.name)
        assertEquals("(+20 kg)", page.platformSuffix)
        assertEquals("Seat at 4", page.setupNote)
        assertEquals("Yesterday", page.previousAgo)
        assertEquals("70-70-75kg 10-10-8", page.previous)
        val form = assertNotNull(page.form)
        assertEquals("#1", form.number)
        assertEquals("75", form.weight)
        assertEquals("kg", form.weightUnit)
        assertNull(form.converted)
        assertEquals("8", form.reps)
    }

    @Test
    fun the_steppers_move_by_the_machine_step_and_by_one_rep() {
        val vm = viewModel().also { it.selectMachine(press.id) }

        vm.changeWeight(+1)
        vm.changeReps(-1)

        val sheet =
            assertNotNull(
                vm.state.value
                    ?.page
                    ?.form,
            )
        assertEquals("77.5", sheet.weight)
        assertEquals("7", sheet.reps)
    }

    @Test
    fun a_typed_weight_takes_a_comma_or_a_point_and_the_steppers_go_on_from_it() {
        val vm = viewModel().also { it.selectMachine(press.id) }

        vm.typeWeight("22,5")
        assertEquals(
            "22,5",
            vm.state.value
                ?.page
                ?.form
                ?.weight,
        )
        vm.changeWeight(+1)
        assertEquals(
            "25",
            vm.state.value
                ?.page
                ?.form
                ?.weight,
        )

        vm.typeWeight("22.75")
        vm.changeWeight(-1)
        assertEquals(
            "20.25",
            vm.state.value
                ?.page
                ?.form
                ?.weight,
        )
    }

    @Test
    fun a_weight_that_is_not_a_number_is_not_saved() =
        runTest {
            val vm = viewModel().also { it.selectMachine(press.id) }

            listOf("7,,5", "", "-5").forEach {
                vm.typeWeight(it)
                assertEquals(
                    false,
                    vm.state.value
                        ?.page
                        ?.form
                        ?.canSave,
                    it,
                )
            }
            vm.save()

            assertEquals(emptyList(), gym.sets.forVisit(visit.id))
        }

    @Test
    fun the_typed_weight_is_saved_and_carries_on_to_the_next_set() =
        runTest {
            val vm = viewModel().also { it.selectMachine(press.id) }
            vm.typeWeight("22,5")

            vm.save()

            assertEquals(
                22.5,
                gym.sets
                    .forVisit(visit.id)
                    .single()
                    .weight,
            )
            val sheet =
                assertNotNull(
                    vm.state.value
                        ?.page
                        ?.form,
                )
            assertEquals("22.5", sheet.weight)
            assertEquals(true, sheet.canSave)
        }

    @Test
    fun typed_reps_are_saved_and_the_steppers_go_on_from_them() =
        runTest {
            val vm = viewModel().also { it.selectMachine(press.id) }

            vm.typeReps("12")
            vm.changeReps(+1)
            vm.save()

            assertEquals(13, todaySets().single().reps)
        }

    @Test
    fun reps_that_are_not_a_whole_number_above_zero_are_not_saved() =
        runTest {
            val vm = viewModel().also { it.selectMachine(press.id) }

            listOf("", "0", "1.5", "abc", "-3").forEach {
                vm.typeReps(it)
                assertEquals(
                    false,
                    vm.state.value
                        ?.page
                        ?.form
                        ?.canSave,
                    it,
                )
            }
            vm.save()

            assertEquals(emptyList(), todaySets())
        }

    @Test
    fun the_page_shows_the_machine_s_record_and_the_day_s_sets() =
        runTest {
            gym.sets.upsert(set(visit.id, press, 80.0, 6, 0))
            gym.sets.upsert(set(visit.id, press, 80.0, 8, 1).copy(comment = "Heavy"))
            val vm = viewModel().also { it.openMachine(press.id) }

            val page = assertNotNull(vm.state.value?.page)
            assertEquals("80 kg × 8", page.record)
            assertEquals("Today · 2 sets", page.daySets)
            assertEquals(
                listOf(Triple("#1", "80 kg × 6", ""), Triple("#2", "80 kg × 8", "Heavy")),
                page.sets.map { Triple(it.title, it.value, it.comment) },
            )
        }

    @Test
    fun a_gravitron_s_record_is_its_lightest_set_and_its_weight_is_signed() =
        runTest {
            val gravitron =
                Machine.new("Pull-up", null, t0).copy(weightMode = WeightMode.Counterweight)
            gym.machines.upsert(gravitron)
            gym.sets.upsert(set(yesterday, gravitron, 30.0, 10, -100))
            gym.sets.upsert(set(yesterday, gravitron, 25.0, 8, -99))
            gym.sets.upsert(set(yesterday, gravitron, 25.0, 6, -98))

            val vm = viewModel().also { it.selectMachine(gravitron.id) }

            val page = assertNotNull(vm.state.value?.page)
            assertEquals("(-)25 kg × 8", page.record)
            assertEquals("−", page.form?.weightSign)
        }

    @Test
    fun a_machine_without_sets_has_no_record_nor_day_s_sets() {
        val vm = viewModel().also { it.openMachine(row.id) }

        val page = assertNotNull(vm.state.value?.page)
        assertNull(page.record)
        assertNull(page.previous)
        assertNull(page.daySets)
    }

    @Test
    fun a_planned_machine_without_sets_is_taken_out_from_its_page() =
        runTest {
            gym.visits.upsert(visit.copy(planned = listOf(row.id)))
            val vm = viewModel().also { it.openMachine(row.id) }
            assertTrue(assertNotNull(vm.state.value?.page).canUnplan)

            vm.unplan(row.id)

            assertNull(vm.state.value?.page)
            assertEquals(
                emptyList(),
                gym.visits.rows
                    .getValue(visit.id)
                    .planned,
            )
        }

    @Test
    fun a_picked_machine_left_without_a_set_stays_in_the_visit_as_planned() =
        runTest {
            val vm = viewModel().also { it.selectMachine(row.id) }

            vm.cancelForm()
            vm.closeSheet()

            assertEquals(listOf(row.id), gym.visits.byId(visit.id)?.planned)
            val group = assertNotNull(vm.state.value).groups.single()
            assertEquals(row.id, group.machineId)
            assertTrue(group.planned)
        }

    @Test
    fun a_machine_picked_on_a_day_without_a_visit_starts_it_as_planned() =
        runTest {
            val vm = viewModel(day = seventh)
            val before = gym.sync.requests

            vm.selectMachine(row.id)

            assertEquals(listOf(row.id), gym.visits.onDay(null, seventh)?.planned)
            assertEquals(before + 1, gym.sync.requests)
        }

    @Test
    fun a_picked_machine_with_sets_in_the_visit_is_not_planned() =
        runTest {
            gym.sets.upsert(set(visit.id, press, 80.0, 6, 0))

            viewModel().selectMachine(press.id)

            assertEquals(emptyList(), gym.visits.byId(visit.id)?.planned)
        }

    @Test
    fun a_machine_picked_while_another_account_s_is_shown_is_planned_as_the_active_one_s() =
        runTest {
            val two = twoAccountGym()
            two.accounts.switchTo(misha.account.userId)

            viewModel(two).selectMachine(ivanPress.id)

            val mishaPress = assertNotNull(two.machines.named(misha.account.userId, "Leg press"))
            assertEquals(
                listOf(mishaPress.id),
                two.visits.onDay(misha.account.userId, today)?.planned,
            )
        }

    @Test
    fun a_trainee_s_visit_gets_no_planned_machine_from_a_pick() =
        runTest {
            val coached =
                FakeGym().withAccounts(ivan, active = ivan).withChild(traineeAccount(SASHA, ivan))
            val sashaPress = Machine.new("Leg press", SASHA.userId, t0)
            coached.machines.upsert(sashaPress)
            coached.accounts.switchTo(SASHA.userId)

            viewModel(coached).selectMachine(sashaPress.id)

            assertTrue(coached.visits.rows.isEmpty())
        }

    @Test
    fun adding_a_set_keeps_the_form_open_for_the_next_one() =
        runTest {
            val vm = viewModel().also { it.selectMachine(press.id) }

            vm.save()

            assertEquals(
                "#2",
                vm.state.value
                    ?.page
                    ?.form
                    ?.number,
            )
            assertEquals(
                "New set",
                vm.state.value
                    ?.page
                    ?.form
                    ?.title,
            )
        }

    @Test
    fun a_typed_weight_survives_a_sync_reload() {
        val vm = viewModel().also { it.selectMachine(press.id) }
        vm.typeWeight("22,5")

        gym.sync.completePass()

        assertEquals(
            "22,5",
            vm.state.value
                ?.page
                ?.form
                ?.weight,
        )
    }

    @Test
    fun a_refresh_keeps_the_stepper_values() {
        val vm = viewModel().also { it.selectMachine(press.id) }
        vm.changeWeight(+1)
        vm.changeReps(-1)

        vm.refresh()

        val sheet =
            assertNotNull(
                vm.state.value
                    ?.page
                    ?.form,
            )
        assertEquals("77.5", sheet.weight)
        assertEquals("7", sheet.reps)
    }

    @Test
    fun saving_records_the_set_starts_the_rest_and_moves_to_the_next_set() =
        runTest {
            val vm = viewModel().also { it.selectMachine(press.id) }
            vm.changeWeight(-1)

            vm.save()

            val saved = gym.sets.forVisit(visit.id).single()
            assertEquals(72.5 to 8, saved.weight to saved.reps)
            assertEquals(t0, timer.startedAt.value)
            val state = assertNotNull(vm.state.value)
            assertEquals(1, state.groups.sumOf { it.sets.size })
            assertEquals("#2", state.page?.form?.number)
            assertEquals("72.5", state.page?.form?.weight)
            assertEquals(
                listOf("Leg press (+20 kg)" to listOf("72.5kg", "1x8")),
                state.groups.map { it.title to it.summary },
            )
        }

    @Test
    fun a_second_tap_while_saving_records_one_set() =
        runTest {
            val vm = viewModel().also { it.selectMachine(press.id) }
            val gate = CompletableDeferred<Unit>().also { gym.sets.gate = it }

            vm.save()
            vm.save()
            gate.complete(Unit)

            assertEquals(1, gym.sets.forVisit(visit.id).size)
        }

    @Test
    fun the_sheet_takes_no_save_until_the_set_is_written() =
        runTest {
            val vm = viewModel().also { it.selectMachine(press.id) }
            val gate = CompletableDeferred<Unit>().also { gym.sets.gate = it }

            vm.save()

            val saving = assertNotNull(assertNotNull(vm.state.value).page?.form)
            assertTrue(saving.saving)
            assertFalse(saving.canSave)
            gate.complete(Unit)
            val saved = assertNotNull(assertNotNull(vm.state.value).page?.form)
            assertFalse(saved.saving)
            assertTrue(saved.canSave)
            assertEquals("#2", saved.number)
        }

    @Test
    fun a_group_sums_up_its_sets() =
        runTest {
            gym.sets.upsert(set(visit.id, row, 45.0, 12, 1))
            gym.sets.upsert(set(visit.id, row, 45.0, 10, 2))
            val vm = viewModel().also { it.refresh() }

            val group = assertNotNull(vm.state.value).groups.single()
            assertEquals(listOf("45kg", "12-10"), group.summary)
            assertEquals(
                listOf(
                    "#1" to "45 kg × 12",
                    "#2" to "45 kg × 10",
                ),
                group.sets.map { it.title to it.value },
            )
        }

    @Test
    fun a_comment_is_saved_with_the_set_and_the_next_set_starts_without_one() =
        runTest {
            val vm = viewModel().also { it.selectMachine(press.id) }
            assertEquals(
                "",
                vm.state.value
                    ?.page
                    ?.form
                    ?.comment,
            )
            vm.typeComment("  Heavy ")
            vm.save()

            assertEquals("Heavy", todaySets().single().comment)
            assertEquals(
                "",
                vm.state.value
                    ?.page
                    ?.form
                    ?.comment,
            )
        }

    @Test
    fun an_edit_keeps_the_comment_it_did_not_touch() =
        runTest {
            val recorded = set(visit.id, press, 80.0, 8, 0).copy(comment = "Heavy")
            gym.sets.upsert(recorded)
            val vm = viewModel().also { it.editSet(recorded.id) }

            vm.save()

            assertEquals("Heavy", gym.sets.rows[recorded.id]?.comment)
        }

    @Test
    fun a_slow_save_records_the_values_it_started_with() =
        runTest {
            val vm = viewModel(day = seventh).also { it.selectMachine(press.id) }
            vm.typeWeight("50")
            val gate = CompletableDeferred<Unit>().also { gym.visits.gate = it }
            vm.save()

            vm.closeSheet()
            vm.selectMachine(row.id)
            vm.typeWeight("33")
            gate.complete(Unit)

            val saved =
                gym.sets.rows.values.single {
                    it.machineId == press.id &&
                        it.visitId != yesterday
                }
            assertEquals(50.0, saved.weight)
        }

    @Test
    fun a_save_landing_later_leaves_the_next_machine_s_sheet_alone() =
        runTest {
            val vm = viewModel().also { it.selectMachine(press.id) }
            val gate = CompletableDeferred<Unit>().also { gym.sets.gate = it }
            vm.save()

            vm.closeSheet()
            vm.selectMachine(row.id)
            vm.typeWeight("33")
            vm.typeComment("Typing")
            gate.complete(Unit)

            val page = assertNotNull(vm.state.value?.page)
            assertEquals(row.name, page.name)
            assertEquals("33", page.form?.weight)
            assertEquals("Typing", page.form?.comment)
        }

    @Test
    fun a_long_comment_is_cut_and_a_blank_one_stays_empty() =
        runTest {
            val vm = viewModel().also { it.selectMachine(press.id) }
            vm.typeComment("a".repeat(250))
            vm.save()
            vm.typeComment("   ")
            vm.save()

            assertEquals(
                listOf(COMMENT_LENGTH, 0),
                todaySets().sortedBy { it.recordedAt }.map { it.comment.length },
            )
        }

    @Test
    fun an_edited_set_shows_its_comment_and_keeps_a_changed_one() =
        runTest {
            val recorded = set(visit.id, press, 80.0, 8, 0).copy(comment = "Heavy")
            gym.sets.upsert(recorded)
            val vm = viewModel().also { it.editSet(recorded.id) }

            assertEquals(
                "Heavy",
                vm.state.value
                    ?.page
                    ?.form
                    ?.comment,
            )
            vm.typeComment("Easy")
            vm.save()

            assertEquals("Easy", gym.sets.rows[recorded.id]?.comment)
        }

    @Test
    fun a_set_row_shows_its_comment() =
        runTest {
            gym.sets.upsert(set(visit.id, press, 80.0, 8, 0).copy(comment = "Heavy"))
            val vm = viewModel().also { it.refresh() }

            assertEquals(
                "Heavy",
                assertNotNull(vm.state.value)
                    .groups
                    .single()
                    .sets
                    .single()
                    .comment,
            )
        }

    private val curl = Machine.new("Biceps", null, t0).copy(tags = setOf("Arms"))

    /** Pulldown untagged first, then Leg press under Legs and Biceps under Arms. */
    private suspend fun taggedVisit(grouped: Boolean) {
        gym.machines.upsert(press.copy(tags = setOf("Legs", "Press")))
        gym.machines.upsert(curl)
        gym.sets.upsert(set(visit.id, row, 45.0, 12, 0))
        gym.sets.upsert(set(visit.id, press, 80.0, 8, 1))
        gym.sets.upsert(set(visit.id, curl, 14.0, 12, 2))
        gym.profiles.upsert(Profile.new(null, t0).copy(groupByTag = grouped))
    }

    private fun VisitUiState.sectionIds() =
        sections.map { section -> section.title to section.groups.map { it.machineId } }

    @Test
    fun a_machine_row_lists_its_tags_sorted() =
        runTest {
            taggedVisit(grouped = false)
            val vm = viewModel().also { it.refresh() }

            val tags = assertNotNull(vm.state.value).groups.map { it.tags }

            assertEquals(listOf(emptyList(), listOf("legs", "press"), listOf("arms")), tags)
        }

    @Test
    fun ungrouped_the_visit_is_one_untitled_section() =
        runTest {
            taggedVisit(grouped = false)
            val vm = viewModel().also { it.refresh() }

            val state = assertNotNull(vm.state.value)
            assertEquals(listOf(null to listOf(row.id, press.id, curl.id)), state.sectionIds())
            assertTrue(state.canGroupByTag)
            assertFalse(state.groupByTag)
        }

    @Test
    fun grouped_the_visit_splits_by_tag_set_with_untagged_machines_last_under_other() =
        runTest {
            taggedVisit(grouped = true)
            val vm = viewModel().also { it.refresh() }

            assertEquals(
                listOf(
                    "LEGS, PRESS" to listOf(press.id),
                    "ARMS" to listOf(curl.id),
                    "Other" to listOf(row.id),
                ),
                assertNotNull(vm.state.value).sectionIds(),
            )
        }

    @Test
    fun switching_grouping_keeps_it_in_the_profile_and_syncs_it() =
        runTest {
            taggedVisit(grouped = false)
            val vm = viewModel().also { it.refresh() }
            val before = gym.sync.requests

            vm.toggleGroupByTag()

            assertEquals(true, gym.profiles.forOwner(null)?.groupByTag)
            assertEquals(before + 1, gym.sync.requests)
            assertTrue(assertNotNull(vm.state.value).groupByTag)
        }

    @Test
    fun a_reload_that_read_the_profile_before_a_switch_keeps_the_switch() =
        runTest {
            taggedVisit(grouped = false)
            val vm = viewModel().also { it.refresh() }
            val gate = CompletableDeferred<Unit>().also { gym.profiles.readGate = it }
            vm.refresh()
            gym.profiles.readGate = null

            vm.toggleGroupByTag()
            gate.complete(Unit)

            assertTrue(assertNotNull(vm.state.value).groupByTag)
            assertEquals(true, gym.profiles.forOwner(null)?.groupByTag)
        }

    @Test
    fun ordering_shows_the_plain_list_even_when_grouped() =
        runTest {
            taggedVisit(grouped = true)
            val vm = viewModel().also { it.refresh() }

            vm.toggleOrdering()

            assertEquals(
                listOf(null to listOf(row.id, press.id, curl.id)),
                assertNotNull(vm.state.value).sectionIds(),
            )
        }

    @Test
    fun a_visit_without_tags_offers_no_grouping() =
        runTest {
            gym.sets.upsert(set(visit.id, row, 45.0, 12, 0))
            val vm = viewModel().also { it.refresh() }

            assertFalse(assertNotNull(vm.state.value).canGroupByTag)
        }

    @Test
    fun a_swipe_goes_through_the_machines_in_the_list_s_order_with_the_planned_ones() =
        runTest {
            taggedVisit(grouped = true)
            val squat = Machine.new("Squat", null, t0)
            gym.machines.upsert(squat)
            gym.visits.upsert(visit.copy(planned = listOf(squat.id)))
            val vm = viewModel().also { it.openMachine(curl.id) }

            assertEquals(
                listOf(press.id, curl.id, row.id, squat.id),
                assertNotNull(vm.state.value?.page).swipeOrder.map { it.machineId },
            )
        }

    @Test
    fun a_machine_outside_the_visit_has_no_machines_to_swipe_to() =
        runTest {
            gym.sets.upsert(set(visit.id, press, 80.0, 8, 0))
            val vm = viewModel().also { it.openMachine(row.id) }

            assertEquals(emptyList(), assertNotNull(vm.state.value?.page).swipeOrder)
        }

    @Test
    fun a_visit_shared_grouped_by_tag_is_in_sections() =
        runTest {
            taggedVisit(grouped = false)
            val vm = viewModel().also { it.refresh() }

            assertEquals(
                "Tue\n\nLEGS, PRESS\nLeg press (+20kg) 80kg 1x8\n\nARMS\nBiceps 14kg 1x12\n\n" +
                    "Other\nPulldown 45kg 1x12",
                vm.sharedText(groupByTag = true),
            )
        }

    @Test
    fun a_machine_row_carries_the_machine_s_setup_note() =
        runTest {
            gym.sets.upsert(set(visit.id, press, 80.0, 8, 0))
            val vm = viewModel().also { it.refresh() }

            assertEquals("Seat at 4", assertNotNull(vm.state.value).groups.single().setupNote)
        }

    @Test
    fun every_machine_row_reads_like_its_line_in_the_shared_visit() =
        runTest {
            val cable = Machine.new("Cable crossover", null, t0).copy(unit = WeightUnit.Lb)
            gym.machines.upsert(cable)
            gym.sets.upsert(set(visit.id, press, 60.0, 10, 0))
            gym.sets.upsert(set(visit.id, press, 70.0, 10, 1))
            gym.sets.upsert(set(visit.id, cable, 45.0, 10, 2))
            gym.sets.upsert(set(visit.id, cable, 45.0, 8, 3))
            val vm = viewModel().also { it.refresh() }

            val summaries =
                assertNotNull(vm.state.value).groups.map { it.summary.joinToString(" ") }
            assertEquals(listOf("60-70kg 2x10", "20.5kg 10-8"), summaries)
            assertEquals(
                listOf("Leg press (+20kg) 60-70kg 2x10", "Cable crossover 20.5kg 10-8"),
                vm.sharedText().lines().drop(2),
            )
        }

    @Test
    fun a_machine_with_an_own_unit_shows_it_in_the_list_and_the_sheet() =
        runTest {
            val gravitron =
                Machine
                    .new("Gravitron", null, t0)
                    .copy(unit = WeightUnit.Custom, unitLabel = "plate", weightStep = 1.0)
            gym.machines.upsert(gravitron)
            gym.sets.upsert(set(visit.id, gravitron, 7.0, 10, 0))

            val vm = viewModel().also { it.selectMachine(gravitron.id) }

            val state = assertNotNull(vm.state.value)
            assertEquals(listOf("7 plate", "1x10"), state.groups.single().summary)
            assertEquals("plate", state.page?.form?.weightUnit)
            assertNull(state.page?.form?.converted)
        }

    private val cable =
        Machine.new("Cable crossover", null, t0).copy(unit = WeightUnit.Lb, weightStep = 5.0)

    private suspend fun prefer(
        unit: PreferredWeightUnit,
        on: FakeGym = gym,
        owner: UserId? = null,
    ) = on.profiles.upsert(Profile.new(owner, t0).copy(weightUnit = unit))

    /** Cable crossover in pounds: 90×8 yesterday and today. */
    private suspend fun cableSets() {
        gym.machines.upsert(cable)
        gym.sets.upsert(set(yesterday, cable, 90.0, 8, -(1.days.inWholeMinutes.toInt())))
        gym.sets.upsert(set(visit.id, cable, 90.0, 8, 0))
    }

    @Test
    fun a_pound_machine_reads_in_kilograms_but_records_in_pounds() =
        runTest {
            cableSets()
            val vm = viewModel().also { it.selectMachine(cable.id) }

            val state = assertNotNull(vm.state.value)
            val page = assertNotNull(state.page)
            assertEquals(
                "41 kg × 8",
                state.groups
                    .single()
                    .sets
                    .single()
                    .value,
            )
            assertEquals("41kg 1x8", page.previous)
            assertEquals("90", page.form?.weight)
            assertEquals("lb", page.form?.weightUnit)
            assertEquals("41 kg", page.form?.converted)

            vm.typeWeight("100")
            assertEquals(
                "45.5 kg",
                vm.state.value
                    ?.page
                    ?.form
                    ?.converted,
            )
            vm.save()

            assertEquals(
                listOf(90.0, 100.0),
                gym.sets.forVisit(visit.id).map { it.weight },
            )
        }

    @Test
    fun with_mixed_units_a_pound_machine_reads_in_pounds_everywhere() =
        runTest {
            prefer(PreferredWeightUnit.Mixed)
            cableSets()
            val vm = viewModel().also { it.selectMachine(cable.id) }

            val state = assertNotNull(vm.state.value)
            val page = assertNotNull(state.page)
            assertEquals(
                "90 lb × 8",
                state.groups
                    .single()
                    .sets
                    .single()
                    .value,
            )
            assertEquals(listOf("90lb", "1x8"), state.groups.single().summary)
            assertEquals("90lb 1x8", page.previous)
            assertNull(page.form?.converted)
        }

    @Test
    fun with_pounds_chosen_a_kilogram_machine_records_with_pounds_in_brackets() =
        runTest {
            prefer(PreferredWeightUnit.Lb)
            gym.sets.upsert(set(visit.id, row, 45.0, 12, 0))
            val vm = viewModel().also { it.selectMachine(press.id) }

            val state = assertNotNull(vm.state.value)
            val page = assertNotNull(state.page)
            assertEquals(listOf("99lb", "1x12"), state.groups.first().summary)
            assertEquals(
                "99 lb × 12",
                state.groups
                    .first()
                    .sets
                    .single()
                    .value,
            )
            assertEquals("(+44 lb)", page.platformSuffix)
            assertEquals("154.5-154.5-165.5lb 10-10-8", page.previous)
            assertEquals("75", page.form?.weight)
            assertEquals("kg", page.form?.weightUnit)
            assertEquals("165.5 lb", page.form?.converted)
            assertEquals("Pulldown 99lb 1x12", vm.sharedText().lines().last())
        }

    @Test
    fun a_unit_chosen_on_another_screen_shows_after_a_sync() =
        runTest {
            cableSets()
            val vm = viewModel().also { it.selectMachine(cable.id) }

            prefer(PreferredWeightUnit.Lb)
            gym.sync.completePass()

            assertNull(
                vm.state.value
                    ?.page
                    ?.form
                    ?.converted,
            )
        }

    @Test
    fun editing_a_set_shows_what_was_recorded_and_when() =
        runTest {
            val first = set(visit.id, press, 60.0, 10, 0)
            val second = set(visit.id, press, 70.0, 10, 1)
            gym.sets.upsert(first)
            gym.sets.upsert(second)
            val vm = viewModel().also { it.refresh() }

            vm.editSet(second.id)

            val state = assertNotNull(vm.state.value)
            val form = assertNotNull(state.page?.form)
            assertEquals(true, form.editing)
            assertEquals("#2", form.number)
            assertEquals("Edit: 70 kg × 10", form.title)
            assertEquals("70", form.weight)
            assertEquals("Save", form.saveLabel)
            assertEquals(
                listOf(false, true),
                state.groups
                    .single()
                    .sets
                    .map { it.selected },
            )
        }

    @Test
    fun saving_an_edit_rewrites_the_set_without_restarting_the_rest() =
        runTest {
            val recorded = set(visit.id, press, 70.0, 10, 0)
            gym.sets.upsert(recorded)
            val vm = viewModel().also { it.refresh() }
            vm.editSet(recorded.id)

            vm.changeWeight(+1)
            vm.save()

            val saved = gym.sets.forVisit(visit.id).single()
            assertEquals(recorded.id, saved.id)
            assertEquals(72.5, saved.weight)
            assertNull(timer.startedAt.value)
            assertNull(
                vm.state.value
                    ?.page
                    ?.form,
            )
        }

    @Test
    fun deleting_the_edited_set_removes_it_from_the_visit() =
        runTest {
            val recorded = set(visit.id, press, 70.0, 10, 0)
            gym.sets.upsert(recorded)
            val vm = viewModel().also { it.refresh() }
            vm.editSet(recorded.id)

            vm.deleteEditedSet()

            assertEquals(emptyList(), gym.sets.forVisit(visit.id))
            assertEquals(true, gym.sets.rows[recorded.id]?.deleted)
            assertEquals(
                0,
                vm.state.value
                    ?.groups
                    ?.sumOf { it.sets.size },
            )
        }

    @Test
    fun back_closes_the_form_then_the_page() {
        val vm = viewModel().also { it.selectMachine(press.id) }

        assertTrue(vm.closeSheet())
        assertNull(
            vm.state.value
                ?.page
                ?.form,
        )
        assertNotNull(vm.state.value?.page)

        assertTrue(vm.closeSheet())
        assertNull(vm.state.value?.page)
        assertEquals(press.id, vm.selectedMachineId)
        assertFalse(vm.closeSheet())
    }

    @Test
    fun a_machine_opened_from_the_list_shows_its_page_without_the_form() {
        val vm = viewModel().also { it.openMachine(press.id) }

        val page = assertNotNull(vm.state.value?.page)
        assertNull(page.form)

        vm.openForm()

        assertEquals(
            "#1",
            vm.state.value
                ?.page
                ?.form
                ?.number,
        )
    }

    @Test
    fun cancelling_the_form_keeps_the_page() {
        val vm = viewModel().also { it.selectMachine(press.id) }

        vm.cancelForm()

        assertNull(
            vm.state.value
                ?.page
                ?.form,
        )
        assertEquals(
            press.id,
            vm.state.value
                ?.page
                ?.machineId,
        )
    }

    @Test
    fun without_a_machine_there_is_nothing_to_close() {
        val vm = viewModel().also { it.refresh() }

        assertFalse(vm.closeSheet())
    }

    @Test
    fun a_set_opens_the_closed_sheet_on_itself() =
        runTest {
            val recorded = set(visit.id, press, 70.0, 10, 0)
            gym.sets.upsert(recorded)
            val vm = viewModel().also { it.selectMachine(row.id) }
            vm.closeSheet()

            vm.editSet(recorded.id)

            assertEquals(
                true,
                vm.state.value
                    ?.page
                    ?.form
                    ?.editing,
            )
        }

    @Test
    fun closing_the_sheet_leaves_an_edit() =
        runTest {
            val recorded = set(visit.id, press, 70.0, 10, 0)
            gym.sets.upsert(recorded)
            val vm = viewModel().also { it.refresh() }
            vm.editSet(recorded.id)

            assertTrue(vm.closeSheet())
            vm.selectMachine(press.id)

            val sheet =
                assertNotNull(
                    vm.state.value
                        ?.page
                        ?.form,
                )
            assertEquals(false, sheet.editing)
            assertEquals("#2", sheet.number)
        }

    @Test
    fun closing_during_a_save_records_the_set_and_keeps_the_sheet_closed() =
        runTest {
            val gate = CompletableDeferred<Unit>().also { gym.sets.gate = it }
            val vm = viewModel().also { it.selectMachine(press.id) }

            vm.save()
            vm.closeSheet()
            gate.complete(Unit)

            assertEquals(1, todaySets().size)
            assertNull(
                vm.state.value
                    ?.page
                    ?.form,
            )
        }

    @Test
    fun saving_as_another_account_records_into_that_account_s_own_visit() =
        runTest {
            val two = twoAccountGym()
            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

            vm.switchTo(misha.account.userId)
            vm.save()

            val saved =
                two.sets.rows.values
                    .single()
            assertEquals(misha.account.userId, saved.userId)
            assertEquals(two.visits.onDay(misha.account.userId, today)?.id, saved.visitId)
            assertNotEquals(ivanVisit.id, saved.visitId)
        }

    @Test
    fun switching_from_the_set_form_writes_the_held_edits_while_the_old_account_is_active() =
        runTest {
            val two = twoAccountGym()
            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }
            val activeAtWrite = mutableListOf<UserId?>()
            two.held.hold { activeAtWrite += two.accounts.activeId.value }

            vm.switchTo(misha.account.userId)

            assertEquals(listOf<UserId?>(ivan.account.userId), activeAtWrite)
            assertEquals(misha.account.userId, two.accounts.activeId.value)
        }

    @Test
    fun switching_shows_the_other_account_s_visit_without_creating_one() =
        runTest {
            val two = twoAccountGym()
            two.sets.upsert(set(ivanVisit.id, ivanPress, 70.0, 10, 0, ivan.account.userId))
            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }
            assertEquals(
                1,
                vm.state.value
                    ?.groups
                    ?.sumOf { it.sets.size },
            )

            vm.switchTo(misha.account.userId)

            assertEquals(
                0,
                vm.state.value
                    ?.groups
                    ?.sumOf { it.sets.size },
            )
            assertEquals(
                listOf(ivanVisit.id),
                two.visits.rows.keys
                    .toList(),
            )
        }

    @Test
    fun the_day_s_workout_shows_over_a_later_empty_visit_and_keeps_taking_its_sets() =
        runTest {
            val early = set(visit.id, press, 70.0, 10, 0)
            gym.sets.upsert(early)
            val laterEmpty = visit.copy(id = VisitId.random(), recordedAt = t0 + 30.minutes)
            gym.visits.upsert(laterEmpty)
            val vm = viewModel().also { it.refresh() }

            assertEquals(
                1,
                vm.state.value
                    ?.groups
                    ?.sumOf { it.sets.size },
            )

            vm.selectMachine(press.id)
            vm.save()

            assertEquals(2, gym.sets.forVisit(visit.id).size)
            assertEquals(0, gym.sets.forVisit(laterEmpty.id).size)
        }

    @Test
    fun the_visit_a_save_lands_in_is_the_one_on_screen() =
        runTest {
            val two = twoAccountGym()
            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }
            vm.switchTo(misha.account.userId)

            vm.save()

            val saved =
                two.sets.rows.values
                    .single()
            val state = assertNotNull(vm.state.value)
            assertEquals(1, state.groups.sumOf { it.sets.size })
            assertEquals(
                listOf(saved.id),
                state.groups
                    .single()
                    .sets
                    .map { it.id },
            )
            assertEquals(emptyList(), two.sets.forVisit(ivanVisit.id))
        }

    @Test
    fun the_sheet_saves_as_the_chosen_account_without_naming_it_on_the_button() =
        runTest {
            val two = twoAccountGym()
            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }
            assertEquals(
                "Add",
                vm.state.value
                    ?.page
                    ?.form
                    ?.saveLabel,
            )

            vm.switchTo(misha.account.userId)

            val sheet =
                assertNotNull(
                    vm.state.value
                        ?.page
                        ?.form,
                )
            assertEquals("Add", sheet.saveLabel)
            assertEquals(
                listOf("Ivan" to false, "Misha" to true),
                sheet.people.map {
                    it.displayName to it.active
                },
            )
        }

    @Test
    fun saving_as_another_account_mirrors_the_machine_to_them() =
        runTest {
            val two = twoAccountGym()
            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

            vm.switchTo(misha.account.userId)
            vm.save()

            val mishaPress = assertNotNull(two.machines.named(misha.account.userId, "Leg press"))
            assertNotEquals(ivanPress.id, mishaPress.id)
            assertEquals(ivanPress.weightStep, mishaPress.weightStep)
            assertEquals(
                mishaPress.id,
                two.sets.rows.values
                    .single()
                    .machineId,
            )
        }

    @Test
    fun a_second_set_as_the_same_account_reuses_the_mirrored_machine() =
        runTest {
            val two = twoAccountGym()
            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }
            vm.switchTo(misha.account.userId)

            vm.save()
            vm.save()

            assertEquals(2, two.sets.rows.size)
            assertEquals(
                1,
                two.machines.rows.values
                    .count { it.userId == misha.account.userId },
            )
        }

    @Test
    fun a_switch_while_a_save_mirrors_the_machine_records_nothing() =
        runTest {
            val two = twoAccountGym()
            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }
            vm.switchTo(misha.account.userId)
            val gate = CompletableDeferred<Unit>().also { two.machines.readGate = it }

            vm.save()
            two.accounts.switchTo(ivan.account.userId)
            gate.complete(Unit)

            assertEquals(emptyList(), two.machines.all(misha.account.userId))
            assertEquals(emptyMap(), two.sets.rows)
        }

    @Test
    fun opening_machine_settings_after_a_switch_mirrors_the_machine_first() =
        runTest {
            val two = twoAccountGym()
            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }
            vm.switchTo(misha.account.userId)
            var opened: MachineId? = null

            vm.openMachineSettings(ivanPress.id) { opened = it }

            val mishaPress = assertNotNull(two.machines.named(misha.account.userId, "Leg press"))
            assertEquals(mishaPress.id, opened)
            assertNotEquals(ivanPress.id, opened)
            assertEquals(ivanPress.setupNote, mishaPress.setupNote)
        }

    @Test
    fun any_machine_of_the_visit_opens_its_settings() =
        runTest {
            gym.sets.upsert(set(visit.id, row, 45.0, 12, 0))
            val vm = viewModel().also { it.selectMachine(press.id) }
            var opened: MachineId? = null

            vm.openMachineSettings(row.id) { opened = it }

            assertEquals(row.id, opened)
        }

    @Test
    fun a_machine_merged_away_opens_no_settings() =
        runTest {
            gym.sets.upsert(set(visit.id, row, 45.0, 12, 0))
            val vm = viewModel().also { it.refresh() }
            gym.machines.upsert(row.copy(deleted = true))
            var opened: MachineId? = null

            vm.openMachineSettings(row.id) { opened = it }

            assertNull(opened)
        }

    @Test
    fun a_machine_shows_its_first_photo_in_the_list_and_the_sheet() =
        runTest {
            val first = Photo.new(press.id, null, t0)
            gym.photos.upsert(first)
            gym.photos.upsert(Photo.new(press.id, null, t0 + 1.minutes))
            gym.sets.upsert(set(visit.id, press, 80.0, 8, 0))

            val vm = viewModel().also { it.selectMachine(press.id) }

            val state = assertNotNull(vm.state.value)
            assertEquals(first, state.groups.single().photo)
            assertEquals(first, state.page?.photo)
        }

    @Test
    fun a_linked_friend_s_photo_stands_in_for_a_machine_without_one() =
        runTest {
            val two = twoAccountGym()
            two.olegTrainedOn(ivanPress, ivanFriend)
            val olegPress = two.friends.machines.single { it.userId == OLEG.userId }
            val olegs = Photo.new(olegPress.id, olegPress.userId, t0)
            two.friends.photos += olegs
            two.sets.upsert(set(ivanVisit.id, ivanPress, 80.0, 8, 0, ivan.account.userId))

            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

            assertEquals(
                olegs,
                vm.state.value
                    ?.groups
                    ?.single()
                    ?.photo,
            )
        }

    @Test
    fun a_linked_friend_s_photo_read_before_shows_at_once() =
        runTest {
            val two = twoAccountGym()
            two.olegTrainedOn(ivanPress, ivanFriend)
            val olegPress = two.friends.machines.single { it.userId == OLEG.userId }
            val olegs = Photo.new(olegPress.id, olegPress.userId, t0)
            two.friends.photos += olegs
            two.sets.upsert(set(ivanVisit.id, ivanPress, 80.0, 8, 0, ivan.account.userId))
            two.catalogue.group(ivan.account.userId)
            two.friends.gate = CompletableDeferred()

            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

            assertEquals(
                olegs,
                vm.state.value
                    ?.groups
                    ?.single()
                    ?.photo,
            )
        }

    @Test
    fun an_edit_keeps_the_set_with_its_own_owner_and_visit() =
        runTest {
            val two = twoAccountGym()
            val recorded = set(ivanVisit.id, ivanPress, 70.0, 10, 0, ivan.account.userId)
            two.sets.upsert(recorded)
            val vm = viewModel(two).also { it.refresh() }
            vm.editSet(recorded.id)

            two.accounts.switchTo(misha.account.userId)
            vm.changeWeight(+1)
            vm.save()

            val saved = two.sets.rows.getValue(recorded.id)
            assertEquals(75.0, saved.weight)
            assertEquals(ivan.account.userId, saved.userId)
            assertEquals(ivanVisit.id, saved.visitId)
            assertEquals(ivanPress.id, saved.machineId)
            assertEquals(
                listOf(ivanVisit.id),
                two.visits.rows.keys
                    .toList(),
            )
        }

    @Test
    fun today_s_visit_is_titled_with_its_weekday_and_date() {
        val state = assertNotNull(viewModel().also { it.refresh() }.state.value)

        assertEquals("Tuesday, 14 November", state.title)
    }

    @Test
    fun another_day_s_visit_is_titled_with_its_date() =
        runTest {
            gym.visits.upsert(lastWeek)

            val vm = viewModel(day = seventh).also { it.refresh() }

            val state = assertNotNull(vm.state.value)
            assertEquals("Tuesday, 7 November", state.title)
        }

    @Test
    fun a_set_added_to_another_day_s_visit_lands_after_its_last_set_without_a_rest() =
        runTest {
            gym.visits.upsert(lastWeek)
            val last = set(lastWeek.id, press, 70.0, 10, -(7.days.inWholeMinutes.toInt()) + 5)
            gym.sets.upsert(last)
            val vm = viewModel(day = seventh).also { it.selectMachine(press.id) }

            vm.save()

            val added = gym.sets.forVisit(lastWeek.id).last()
            assertNotEquals(last.id, added.id)
            assertEquals(last.recordedAt + 1.seconds, added.recordedAt)
            assertNull(timer.startedAt.value)
            assertEquals(1, gym.sync.requests)
        }

    @Test
    fun a_visit_no_client_has_dated_opens_on_its_day_and_takes_the_day_s_new_sets() =
        runTest {
            val undated = lastWeek.copy(day = null)
            gym.visits.upsert(undated)
            gym.sets.upsert(set(undated.id, press, 70.0, 10, -(7.days.inWholeMinutes.toInt())))
            val vm = viewModel(day = seventh).also { it.selectMachine(press.id) }

            assertEquals(
                listOf(press.id),
                assertNotNull(vm.state.value).groups.map { it.machineId },
            )

            vm.save()

            assertEquals(2, gym.sets.forVisit(undated.id).size)
            assertNull(gym.visits.onDay(null, seventh))
        }

    @Test
    fun another_day_s_visit_suggests_from_the_visit_before_it() =
        runTest {
            gym.visits.upsert(lastWeek)
            val nineDaysAgo = -(9.days.inWholeMinutes.toInt())
            gym.sets.upsert(set(VisitId.random(), press, 50.0, 8, nineDaysAgo))
            val vm = viewModel(day = seventh).also { it.selectMachine(press.id) }

            val page = assertNotNull(vm.state.value?.page)
            assertEquals("2 days ago", page.previousAgo)
            assertEquals("50kg 1x8", page.previous)
            assertEquals("50", page.form?.weight)
        }

    @Test
    fun another_day_offers_only_the_active_chip() =
        runTest {
            val two = twoAccountGym()
            val thirteenth = CalendarDay(2023, 11, 13)
            two.visits.upsert(ivanVisit.copy(id = VisitId.random(), day = thirteenth))
            val vm = viewModel(two, thirteenth).also { it.selectMachine(ivanPress.id) }

            val sheet =
                assertNotNull(
                    vm.state.value
                        ?.page
                        ?.form,
                )
            assertEquals(listOf("Ivan"), sheet.people.map { it.displayName })
            assertNull(sheet.everyone)
            assertEquals("Add", sheet.saveLabel)
        }

    private fun VisitViewModel.form(): SetFormUi = assertNotNull(state.value?.page?.form)

    private fun SetFormUi.names() = people.map { it.displayName }

    @Test
    fun an_account_without_a_visit_today_has_no_chip() =
        runTest {
            val vm = viewModel(twoAccountGym()).also { it.selectMachine(ivanPress.id) }

            assertEquals(listOf("Ivan"), vm.form().names())
        }

    @Test
    fun an_account_with_a_visit_today_has_a_chip_even_with_planned_machines_only() =
        runTest {
            val two = twoAccountGym()
            val planned = Visit(VisitId.random(), misha.account.userId, today, t0, t0, false)
            two.visits.upsert(planned.copy(planned = listOf(ivanPress.id)))
            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

            assertEquals(listOf("Ivan", "Misha"), vm.form().names())
        }

    @Test
    fun a_trainee_has_no_chip_even_with_a_visit_today() =
        runTest {
            val family =
                FakeGym().withAccounts(ivan, active = ivan).withChild(traineeAccount(SASHA, ivan))
            family.visits.upsert(ivanVisit)
            family.visits.upsert(ivanVisit.copy(id = VisitId.random(), userId = SASHA.userId))
            family.machines.upsert(ivanPress)
            family.everyone.checked = true
            val vm = viewModel(family).also { it.selectMachine(ivanPress.id) }

            assertEquals(listOf("Ivan"), vm.form().names())
            assertNull(vm.form().everyone)
        }

    @Test
    fun show_everyone_adds_the_accounts_without_a_visit_and_clearing_it_takes_them_away() =
        runTest {
            val vm = viewModel(twoAccountGym()).also { it.selectMachine(ivanPress.id) }
            assertEquals(false, vm.form().everyone)

            vm.toggleEveryone()

            assertEquals(true, vm.form().everyone)
            assertEquals(listOf("Ivan", "Misha"), vm.form().names())

            vm.toggleEveryone()

            assertEquals(listOf("Ivan"), vm.form().names())
        }

    @Test
    fun show_everyone_is_one_value_for_every_visit_view_model() =
        runTest {
            val two = twoAccountGym()
            viewModel(two).toggleEveryone()

            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

            assertEquals(listOf("Ivan", "Misha"), vm.form().names())
        }

    @Test
    fun show_everyone_is_absent_with_one_account_on_an_edit_and_without_an_account() =
        runTest {
            val vm = viewModel().also { it.selectMachine(press.id) }
            assertEquals(emptyList(), vm.form().people)
            assertNull(vm.form().everyone)

            val two = twoAccountGym()
            val recorded = set(ivanVisit.id, ivanPress, 80.0, 8, 0, ivan.account.userId)
            two.sets.upsert(recorded)
            val edit = viewModel(two).also { it.selectMachine(ivanPress.id) }
            edit.toggleEveryone()
            edit.editSet(recorded.id)

            assertNull(edit.form().everyone)
            assertEquals(listOf("Ivan"), edit.form().names())
        }

    @Test
    fun the_comment_field_is_hidden_until_the_comment_setting_is_checked() =
        runTest {
            val vm = viewModel().also { it.selectMachine(press.id) }
            assertEquals(false to false, vm.form().let { it.commentShown to it.commentChecked })

            vm.toggleComment()

            assertEquals(true to true, vm.form().let { it.commentShown to it.commentChecked })
            assertTrue(gym.setComments.shown.value)

            vm.toggleComment()

            assertEquals(false to false, vm.form().let { it.commentShown to it.commentChecked })
        }

    @Test
    fun the_comment_setting_is_still_there_in_a_new_form() =
        runTest {
            val vm = viewModel().also { it.selectMachine(press.id) }
            vm.toggleComment()

            vm.cancelForm()
            vm.openForm()

            assertTrue(vm.form().commentShown)
        }

    @Test
    fun a_set_with_a_comment_shows_the_field_while_the_comment_setting_is_clear() =
        runTest {
            val recorded = set(visit.id, press, 80.0, 8, 0).copy(comment = "Tight seat")
            gym.sets.upsert(recorded)
            val vm = viewModel().also { it.selectMachine(press.id) }
            vm.editSet(recorded.id)

            val form = vm.form()

            assertEquals(
                Triple(true, false, "Tight seat"),
                Triple(form.commentShown, form.commentChecked, form.comment),
            )
        }

    @Test
    fun deleting_a_set_of_another_day_asks_for_a_sync_pass() =
        runTest {
            gym.visits.upsert(lastWeek)
            val recorded = set(lastWeek.id, press, 70.0, 10, -(7.days.inWholeMinutes.toInt()))
            gym.sets.upsert(recorded)
            val vm = viewModel(day = seventh).also { it.refresh() }
            vm.editSet(recorded.id)

            vm.deleteEditedSet()

            assertEquals(1, gym.sync.requests)
        }

    @Test
    fun an_edit_of_another_day_asks_for_a_sync_pass() =
        runTest {
            gym.visits.upsert(lastWeek)
            val recorded = set(lastWeek.id, press, 70.0, 10, -(7.days.inWholeMinutes.toInt()))
            gym.sets.upsert(recorded)
            val vm = viewModel(day = seventh).also { it.refresh() }
            vm.editSet(recorded.id)

            vm.save()

            assertEquals(1, gym.sync.requests)
        }

    @Test
    fun a_finished_sync_pass_on_another_day_asks_for_no_other() =
        runTest {
            gym.visits.upsert(lastWeek)
            viewModel(day = seventh).also { it.selectMachine(press.id) }
            val before = gym.sync.requests

            gym.sync.completePass()

            assertEquals(before, gym.sync.requests)
        }

    @Test
    fun a_set_added_today_asks_for_no_sync_pass() =
        runTest {
            val vm = viewModel().also { it.selectMachine(press.id) }

            vm.save()

            assertEquals(0, gym.sync.requests)
        }

    @Test
    fun another_day_s_visit_starts_at_local_noon_and_its_first_set_a_second_later() =
        runTest {
            val tenth = CalendarDay(2023, 11, 10)
            val vm = viewModel(day = tenth).also { it.selectMachine(press.id) }

            vm.save()

            val created = assertNotNull(gym.visits.onDay(null, tenth))
            assertEquals(Instant.parse("2023-11-10T12:00:00Z"), created.recordedAt)
            assertEquals(
                created.recordedAt + 1.seconds,
                gym.sets
                    .forVisit(created.id)
                    .single()
                    .recordedAt,
            )
            assertNull(timer.startedAt.value)
            // One for the picked machine's plan, one for the set.
            assertEquals(2, gym.sync.requests)
        }

    @Test
    fun the_first_set_of_today_creates_today_s_visit_now() =
        runTest {
            val fresh = FakeGym()
            fresh.machines.upsert(press)
            val vm = viewModel(fresh).also { it.selectMachine(press.id) }

            vm.save()

            val created = assertNotNull(fresh.visits.onDay(null, today))
            assertEquals(t0, created.recordedAt)
            assertEquals(
                t0,
                fresh.sets
                    .forVisit(created.id)
                    .single()
                    .recordedAt,
            )
            assertEquals(t0, timer.startedAt.value)
        }

    @Test
    fun order_mode_closes_the_sheet_and_opens_every_group() =
        runTest {
            gym.sets.upsert(set(visit.id, press, 70.0, 10, 0))
            gym.sets.upsert(set(visit.id, row, 45.0, 12, 1))
            val vm = viewModel().also { it.selectMachine(press.id) }

            vm.toggleOrdering()

            val state = assertNotNull(vm.state.value)
            assertEquals(true, state.ordering)
            assertNull(state.page)
            assertEquals(listOf(1, 1), state.groups.map { it.sets.size })
        }

    @Test
    fun the_last_machine_dragged_to_the_top_goes_first_and_order_mode_stays() =
        runTest {
            val curl = Machine.new("Biceps curl", null, t0)
            gym.machines.upsert(curl)
            gym.sets.upsert(set(visit.id, press, 70.0, 10, 0))
            gym.sets.upsert(set(visit.id, row, 45.0, 12, 1))
            gym.sets.upsert(set(visit.id, curl, 20.0, 12, 2))
            val vm = viewModel().also { it.refresh() }
            vm.toggleOrdering()

            vm.moveMachine(curl.id, 0)

            val state = assertNotNull(vm.state.value)
            assertEquals(listOf(curl.id, press.id, row.id), state.groups.map { it.machineId })
            assertEquals(true, state.ordering)
            assertEquals(0, gym.sync.requests)
            val reopened = viewModel().also { it.refresh() }
            assertEquals(
                listOf(curl.id, press.id, row.id),
                assertNotNull(reopened.state.value).groups.map { it.machineId },
            )
        }

    @Test
    fun a_dropped_machine_shows_in_its_new_place_before_the_write_finishes() =
        runTest {
            gym.sets.upsert(set(visit.id, press, 70.0, 10, 0))
            gym.sets.upsert(set(visit.id, row, 45.0, 12, 1))
            val vm = viewModel().also { it.refresh() }
            vm.toggleOrdering()
            val gate = CompletableDeferred<Unit>().also { gym.sets.gate = it }

            vm.moveMachine(row.id, 0)

            val shown = assertNotNull(vm.state.value).groups.map { it.machineId }
            assertEquals(listOf(row.id, press.id), shown)
            assertEquals(listOf(0, 0), todaySets().map { it.position })
            gate.complete(Unit)
            assertEquals(
                mapOf(row.id to 1, press.id to 2),
                todaySets().associate { it.machineId to it.position },
            )
            assertEquals(
                listOf(row.id, press.id),
                assertNotNull(vm.state.value).groups.map { it.machineId },
            )
        }

    @Test
    fun repeating_another_day_today_plans_its_machines_in_today_s_visit() =
        runTest {
            gym.visits.upsert(lastWeek)
            val base = -(7.days.inWholeMinutes.toInt())
            gym.sets.upsert(set(lastWeek.id, row, 45.0, 12, base))
            gym.sets.upsert(set(lastWeek.id, press, 70.0, 10, base + 1))
            val vm = viewModel(day = seventh).also { it.refresh() }
            var opened: CalendarDay? = null

            vm.repeatToday { opened = it }

            assertEquals(today, opened)
            assertEquals(listOf(row.id, press.id), gym.visits.byId(visit.id)?.planned)
            assertEquals(2, gym.sets.forVisit(lastWeek.id).size)
        }

    @Test
    fun a_switch_while_a_day_repeats_today_opens_nothing() =
        runTest {
            val two = twoAccountGym()
            val vm = viewModel(two, day = seventh).also { it.refresh() }
            val gate = CompletableDeferred<Unit>().also { two.visits.gate = it }
            var opened: CalendarDay? = null

            vm.repeatToday { opened = it }
            two.accounts.switchTo(misha.account.userId)
            gate.complete(Unit)

            assertNull(opened)
        }

    @Test
    fun only_a_visit_of_another_day_with_machines_can_be_repeated_today() =
        runTest {
            val emptyDay = CalendarDay(2023, 11, 6)
            gym.visits.upsert(lastWeek)
            gym.visits.upsert(Visit(VisitId.random(), null, emptyDay, t0 - 8.days, t0, false))
            gym.sets.upsert(set(lastWeek.id, press, 70.0, 10, -(7.days.inWholeMinutes.toInt())))
            gym.sets.upsert(set(visit.id, press, 70.0, 10, 0))

            val past = viewModel(day = seventh).also { it.refresh() }
            val current = viewModel().also { it.refresh() }
            val empty = viewModel(day = emptyDay).also { it.refresh() }

            assertTrue(assertNotNull(past.state.value).canRepeatToday)
            assertFalse(assertNotNull(current.state.value).canRepeatToday)
            assertFalse(assertNotNull(empty.state.value).canRepeatToday)
        }

    @Test
    fun a_reorder_on_another_day_asks_for_a_sync_pass() =
        runTest {
            gym.visits.upsert(lastWeek)
            val base = -(7.days.inWholeMinutes.toInt())
            gym.sets.upsert(set(lastWeek.id, press, 70.0, 10, base))
            gym.sets.upsert(set(lastWeek.id, row, 45.0, 12, base + 1))
            val vm = viewModel(day = seventh).also { it.refresh() }
            vm.toggleOrdering()

            vm.moveMachine(row.id, 0)

            assertEquals(1, gym.sync.requests)
        }

    @Test
    fun a_machine_dropped_where_it_started_writes_nothing() =
        runTest {
            gym.visits.upsert(lastWeek)
            val base = -(7.days.inWholeMinutes.toInt())
            gym.sets.upsert(set(lastWeek.id, press, 70.0, 10, base))
            gym.sets.upsert(set(lastWeek.id, row, 45.0, 12, base + 1))
            val before = gym.sets.rows.toMap()
            val vm = viewModel(day = seventh).also { it.refresh() }
            vm.toggleOrdering()

            vm.moveMachine(press.id, 0)

            assertEquals(before, gym.sets.rows.toMap())
            assertEquals(0, gym.sync.requests)
        }

    @Test
    fun a_set_does_not_open_while_ordering() =
        runTest {
            val recorded = set(visit.id, press, 70.0, 10, 0)
            gym.sets.upsert(recorded)
            val vm = viewModel().also { it.refresh() }
            vm.toggleOrdering()

            vm.editSet(recorded.id)

            assertNull(vm.state.value?.page)
        }

    @Test
    fun choosing_a_machine_ends_order_mode() {
        val vm = viewModel().also { it.refresh() }
        vm.toggleOrdering()

        vm.selectMachine(press.id)

        val state = assertNotNull(vm.state.value)
        assertEquals(false, state.ordering)
        assertNotNull(state.page)
    }

    @Test
    fun back_ends_order_mode_and_stays_on_the_list() =
        runTest {
            gym.sets.upsert(set(visit.id, press, 70.0, 10, 0))
            val vm = viewModel().also { it.refresh() }
            vm.toggleOrdering()

            assertTrue(vm.closeSheet())

            assertFalse(assertNotNull(vm.state.value).ordering)
            assertFalse(vm.closeSheet())
        }

    @Test
    fun back_ends_the_order_of_a_page_s_sets_and_keeps_the_page() =
        runTest {
            gym.sets.upsert(set(visit.id, press, 70.0, 10, 0))
            gym.sets.upsert(set(visit.id, press, 75.0, 8, 1))
            val vm = viewModel().also { it.openMachine(press.id) }
            vm.toggleSetOrdering()

            assertTrue(vm.closeSheet())

            assertFalse(assertNotNull(vm.state.value?.page).ordering)
        }

    @Test
    fun only_a_page_with_two_sets_or_more_can_order_its_sets() =
        runTest {
            gym.sets.upsert(set(visit.id, press, 70.0, 10, 0))
            gym.sets.upsert(set(visit.id, row, 45.0, 12, 1))
            gym.sets.upsert(set(visit.id, row, 50.0, 10, 2))
            val vm = viewModel().also { it.openMachine(press.id) }

            assertFalse(assertNotNull(vm.state.value?.page).canOrder)
            vm.openMachine(row.id)
            assertTrue(assertNotNull(vm.state.value?.page).canOrder)
        }

    @Test
    fun ordering_a_page_s_sets_closes_its_form_and_done_ends_it() =
        runTest {
            gym.sets.upsert(set(visit.id, press, 70.0, 10, 0))
            gym.sets.upsert(set(visit.id, press, 75.0, 8, 1))
            val vm = viewModel().also { it.selectMachine(press.id) }

            vm.toggleSetOrdering()

            val page = assertNotNull(vm.state.value?.page)
            assertTrue(page.ordering)
            assertNull(page.form)
            vm.toggleSetOrdering()
            assertFalse(assertNotNull(vm.state.value?.page).ordering)
        }

    @Test
    fun a_set_dragged_to_the_top_of_its_page_goes_first_and_takes_number_one() =
        runTest {
            val first = set(visit.id, press, 70.0, 10, 0)
            val pulled = set(visit.id, row, 45.0, 12, 1)
            val second = set(visit.id, press, 75.0, 8, 2)
            val third = set(visit.id, press, 80.0, 6, 3)
            listOf(first, pulled, second, third).forEach { gym.sets.upsert(it) }
            val vm = viewModel().also { it.openMachine(press.id) }
            vm.toggleSetOrdering()

            vm.moveSet(third.id, 0)

            val page = assertNotNull(vm.state.value?.page)
            assertEquals(listOf(third.id, first.id, second.id), page.sets.map { it.id })
            assertEquals(listOf("#1", "#2", "#3"), page.sets.map { it.title })
            assertTrue(page.ordering)
            val reopened = viewModel().also { it.openMachine(press.id) }
            assertEquals(
                listOf(third.id, first.id, second.id),
                assertNotNull(reopened.state.value?.page).sets.map { it.id },
            )
            assertEquals(
                listOf(press.id, row.id),
                assertNotNull(reopened.state.value).groups.map { it.machineId },
            )
        }

    @Test
    fun a_dropped_set_shows_in_its_new_place_before_the_write_finishes() =
        runTest {
            val first = set(visit.id, press, 70.0, 10, 0)
            val second = set(visit.id, press, 75.0, 8, 1)
            listOf(first, second).forEach { gym.sets.upsert(it) }
            val vm = viewModel().also { it.openMachine(press.id) }
            vm.toggleSetOrdering()
            val gate = CompletableDeferred<Unit>().also { gym.sets.gate = it }

            vm.moveSet(second.id, 0)

            val page = assertNotNull(vm.state.value?.page)
            assertEquals(listOf(second.id, first.id), page.sets.map { it.id })
            gate.complete(Unit)
        }

    @Test
    fun no_set_opens_in_the_form_while_its_page_orders_sets() =
        runTest {
            val recorded = set(visit.id, press, 70.0, 10, 0)
            gym.sets.upsert(recorded)
            gym.sets.upsert(set(visit.id, press, 75.0, 8, 1))
            val vm = viewModel().also { it.openMachine(press.id) }
            vm.toggleSetOrdering()

            vm.editSet(recorded.id)
            vm.openForm()

            assertNull(assertNotNull(vm.state.value?.page).form)
        }

    @Test
    fun a_new_set_goes_after_every_set_of_the_visit() =
        runTest {
            gym.sets.upsert(set(visit.id, row, 45.0, 12, 0))
            val vm = viewModel().also { it.selectMachine(press.id) }

            vm.save()

            val saved = gym.sets.forVisit(visit.id).single { it.machineId == press.id }
            assertEquals(1, saved.position)
        }

    @Test
    fun a_new_set_takes_the_position_after_the_visit_s_highest() =
        runTest {
            gym.sets.upsert(set(visit.id, row, 45.0, 12, 0).copy(position = 3))
            val vm = viewModel().also { it.selectMachine(press.id) }

            vm.save()

            val saved = gym.sets.forVisit(visit.id).single { it.machineId == press.id }
            assertEquals(4, saved.position)
        }

    @Test
    fun a_new_set_on_another_day_takes_the_position_after_its_visit_s_highest() =
        runTest {
            gym.visits.upsert(lastWeek)
            val base = -(7.days.inWholeMinutes.toInt())
            gym.sets.upsert(set(lastWeek.id, row, 45.0, 12, base).copy(position = 3))
            val vm = viewModel(day = seventh).also { it.selectMachine(press.id) }

            vm.save()

            val saved = gym.sets.forVisit(lastWeek.id).single { it.machineId == press.id }
            assertEquals(4, saved.position)
        }

    @Test
    fun two_saves_on_an_empty_past_day_record_into_one_visit() =
        runTest {
            val tenth = CalendarDay(2023, 11, 10)
            val vm = viewModel(day = tenth).also { it.selectMachine(press.id) }

            vm.save()
            vm.save()

            val created = assertNotNull(gym.visits.onDay(null, tenth))
            assertEquals(
                listOf(visit.id, created.id),
                gym.visits.rows.keys
                    .toList(),
            )
            assertEquals(2, gym.sets.forVisit(created.id).size)
        }

    @Test
    fun a_finished_sync_while_ordering_keeps_order_mode_and_the_new_order() =
        runTest {
            gym.sets.upsert(set(visit.id, press, 70.0, 10, 0))
            gym.sets.upsert(set(visit.id, row, 45.0, 12, 1))
            val vm = viewModel().also { it.refresh() }
            vm.toggleOrdering()
            vm.moveMachine(row.id, 0)

            gym.sync.completePass()

            val state = assertNotNull(vm.state.value)
            assertEquals(true, state.ordering)
            assertEquals(listOf(row.id, press.id), state.groups.map { it.machineId })
        }

    @Test
    fun opening_a_day_without_a_visit_writes_nothing() {
        viewModel(day = CalendarDay(2023, 11, 10)).also { it.refresh() }

        assertEquals(
            listOf(visit.id),
            gym.visits.rows.keys
                .toList(),
        )
    }

    @Test
    fun friends_records_on_a_linked_machine_show_in_the_sheet() {
        val two = twoAccountGym()
        two.olegTrainedOn(ivanPress, ivanFriend)

        val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

        assertEquals(
            listOf("Oleg · 85 kg × 6"),
            vm.state.value
                ?.page
                ?.friends
                ?.map { "${it.name} · ${it.text}" },
        )
    }

    @Test
    fun friends_records_read_in_the_viewer_s_unit() =
        runTest {
            val two = twoAccountGym()
            two.olegTrainedOn(ivanPress, ivanFriend)
            prefer(PreferredWeightUnit.Lb, two, ivan.account.userId)

            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

            assertEquals(
                listOf("Oleg · 187.5 lb × 6"),
                vm.state.value
                    ?.page
                    ?.friends
                    ?.map { "${it.name} · ${it.text}" },
            )
        }

    @Test
    fun friends_records_count_on_the_viewer_s_platform() =
        runTest {
            val two = twoAccountGym()
            two.machines.upsert(ivanPress.copy(platformWeight = 20.0))
            two.olegTrainedOn(ivanPress, ivanFriend)
            two.friends.machines[0] = two.friends.machines[0].copy(platformWeight = 10.0)

            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

            assertEquals(
                listOf("Oleg · 75 kg × 6"),
                vm.state.value
                    ?.page
                    ?.friends
                    ?.map { "${it.name} · ${it.text}" },
            )
        }

    @Test
    fun a_friend_s_total_reads_per_side_on_the_viewer_s_per_side_machine() =
        runTest {
            val two = twoAccountGym()
            two.machines.upsert(ivanPress.copy(weightMode = WeightMode.PerSide))
            two.olegTrainedOn(ivanPress, ivanFriend)

            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

            assertEquals(
                listOf("Oleg · 42.5 kg × 6"),
                vm.state.value
                    ?.page
                    ?.friends
                    ?.map { "${it.name} · ${it.text}" },
            )
        }

    @Test
    fun a_friend_s_side_reads_in_total_on_the_viewer_s_total_machine() =
        runTest {
            val two = twoAccountGym()
            two.machines.upsert(ivanPress.copy(platformWeight = 20.0))
            two.olegTrainedOn(ivanPress, ivanFriend)
            two.friends.machines[0] =
                two.friends.machines
                    .single()
                    .copy(weightMode = WeightMode.PerSide, platformWeight = 10.0)

            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

            // 2 × 85 on a 10 kg platform is 180 in all, which is 160 on a 20 kg platform.
            assertEquals(
                listOf("Oleg · 160 kg × 6"),
                vm.state.value
                    ?.page
                    ?.friends
                    ?.map { "${it.name} · ${it.text}" },
            )
        }

    @Test
    fun a_friend_s_bar_splits_between_the_sides_of_the_viewer_s_machine() =
        runTest {
            val two = twoAccountGym()
            two.machines.upsert(ivanPress.copy(weightMode = WeightMode.PerSide))
            two.olegTrainedOn(ivanPress, ivanFriend)
            two.friends.machines[0] = two.friends.machines[0].copy(platformWeight = 20.0)

            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

            // 85 on a 20 kg bar is 105 in all: 52.5 on each side.
            assertEquals(
                listOf("Oleg · 52.5 kg × 6"),
                vm.state.value
                    ?.page
                    ?.friends
                    ?.map { "${it.name} · ${it.text}" },
            )
        }

    @Test
    fun a_friend_s_record_reads_in_the_unit_of_the_viewer() {
        val two = twoAccountGym()
        two.olegTrainedOn(ivanPress, ivanFriend)
        two.friends.machines[0] =
            two.friends.machines
                .single()
                .copy(unit = WeightUnit.Lb)

        val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

        assertEquals(
            listOf("Oleg · 38.6 kg × 6"),
            vm.state.value
                ?.page
                ?.friends
                ?.map { "${it.name} · ${it.text}" },
        )
    }

    @Test
    fun the_sheet_shows_every_friends_machine_linked_to_the_open_one_through_any_hops() {
        val two = twoAccountGym()
        two.olegTrainedOn(ivanPress, ivanFriend)
        two.friends.group("Gym", owner = PASHA, ivanFriend)
        val (pashaCopy, pashaLink) =
            linkedCopy(
                two.friends.machines.single(),
                PASHA.userId,
                t0,
            )
        two.friends.machines += pashaCopy
        two.friends.links += pashaLink
        two.friends.sets +=
            two.friends.sets.first().copy(
                id = WorkoutSetId.random(),
                userId = PASHA.userId,
                machineId = pashaCopy.id,
                weight = 60.0,
            )

        val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

        assertEquals(
            listOf("Oleg · 85 kg × 6", "Pasha · 60 kg × 8"),
            vm.state.value
                ?.page
                ?.friends
                ?.map { "${it.name} · ${it.text}" },
        )
    }

    @Test
    fun the_sheet_shows_the_record_of_each_of_more_than_three_friends() {
        val two = twoAccountGym()
        two.olegTrainedOn(ivanPress, ivanFriend)
        val olegSet = two.friends.sets.first()
        val others =
            listOf("Anna", "Boris", "Vera", "Zoe").mapIndexed { i, name ->
                Friend(UserId("5555555$i-5555-4555-8555-555555555555"), name)
            }
        others.forEach { friend ->
            two.friends.members.values
                .single()
                .add(friend)
            val (copy, link) = linkedCopy(ivanPress, friend.userId, t0)
            two.friends.machines += copy
            two.friends.links += link
            two.friends.sets +=
                olegSet.copy(
                    id = WorkoutSetId.random(),
                    userId = friend.userId,
                    machineId = copy.id,
                )
        }

        val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

        assertEquals(
            listOf("Anna", "Boris", "Oleg", "Vera", "Zoe"),
            vm.state.value
                ?.page
                ?.friends
                ?.map { it.name },
        )
    }

    @Test
    fun a_selected_machine_deleted_elsewhere_closes_the_sheet_and_takes_no_set() =
        runTest {
            val vm = viewModel().also { it.selectMachine(press.id) }
            val before = gym.sets.rows.size

            gym.machines.upsert(press.copy(deleted = true))
            vm.refresh()
            vm.save()

            assertNull(vm.state.value?.page)
            assertEquals(before, gym.sets.rows.size)
        }

    @Test
    fun a_failed_re_read_keeps_the_friends_already_shown() {
        val two = twoAccountGym()
        two.olegTrainedOn(ivanPress, ivanFriend)
        val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

        two.friends.offline = true
        vm.refresh()

        assertEquals(
            listOf("Oleg · 85 kg × 6"),
            vm.state.value
                ?.page
                ?.friends
                ?.map { "${it.name} · ${it.text}" },
        )
    }

    @Test
    fun a_link_made_elsewhere_shows_its_friends_when_the_visit_is_shown_again() {
        val two = twoAccountGym()
        two.olegTrainedOn(ivanPress, ivanFriend)
        val link = two.friends.links.removeAt(0)
        val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }
        assertEquals(
            emptyList(),
            vm.state.value
                ?.page
                ?.friends
                ?.map { "${it.name} · ${it.text}" },
        )

        two.friends.links += link
        vm.refresh()

        assertEquals(
            listOf("Oleg · 85 kg × 6"),
            vm.state.value
                ?.page
                ?.friends
                ?.map { "${it.name} · ${it.text}" },
        )
    }

    @Test
    fun a_finished_sync_reads_the_friends_again() {
        val two = twoAccountGym()
        two.olegTrainedOn(ivanPress, ivanFriend)
        val link = two.friends.links.removeAt(0)
        val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

        two.friends.links += link
        two.sync.completePass()

        assertEquals(
            listOf("Oleg · 85 kg × 6"),
            vm.state.value
                ?.page
                ?.friends
                ?.map { "${it.name} · ${it.text}" },
        )
    }

    @Test
    fun without_a_network_the_sheet_shows_the_friends_records_the_last_read_kept() {
        val two = twoAccountGym()
        two.olegTrainedOn(ivanPress, ivanFriend)
        viewModelOver(two, today, two.keptFriends).selectMachine(ivanPress.id)
        two.friends.offline = true

        val vm = viewModelOver(two, today, two.keptFriends).also { it.selectMachine(ivanPress.id) }

        assertEquals(
            listOf("Oleg · 85 kg × 6"),
            vm.state.value
                ?.page
                ?.friends
                ?.map { "${it.name} · ${it.text}" },
        )
    }

    @Test
    fun offline_the_sheet_shows_no_friends() {
        val two = twoAccountGym()
        two.olegTrainedOn(ivanPress, ivanFriend)
        two.friends.offline = true

        val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

        assertEquals(
            emptyList(),
            vm.state.value
                ?.page
                ?.friends
                ?.map { "${it.name} · ${it.text}" },
        )
    }

    @Test
    fun friends_records_read_for_the_previous_account_never_show() =
        runTest {
            val two = twoAccountGym()
            two.olegTrainedOn(ivanPress, ivanFriend)
            val ivansRead = CompletableDeferred<Unit>()
            two.friends.gate = ivansRead
            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

            two.friends.gate = null
            two.accounts.switchTo(misha.account.userId)
            ivansRead.complete(Unit)

            assertEquals(
                emptyList(),
                vm.state.value
                    ?.page
                    ?.friends
                    ?.map { "${it.name} · ${it.text}" },
            )
        }

    @Test
    fun an_anonymous_sheet_asks_no_friends() {
        val vm = viewModel().also { it.selectMachine(press.id) }

        assertEquals(
            emptyList(),
            vm.state.value
                ?.page
                ?.friends
                ?.map { "${it.name} · ${it.text}" },
        )
        assertEquals(0, gym.friends.reads)
    }

    @Test
    fun an_edit_shows_no_friends() =
        runTest {
            val two = twoAccountGym()
            two.olegTrainedOn(ivanPress, ivanFriend)
            val recorded = set(ivanVisit.id, ivanPress, 70.0, 10, 0, ivan.account.userId)
            two.sets.upsert(recorded)
            val vm = viewModel(two).also { it.selectMachine(ivanPress.id) }

            vm.editSet(recorded.id)

            assertEquals(
                emptyList(),
                vm.state.value
                    ?.page
                    ?.friends
                    ?.map { "${it.name} · ${it.text}" },
            )
        }

    @Test
    fun a_managed_child_is_a_chip_and_a_set_saved_as_it_is_the_child_s() =
        runTest {
            val family =
                FakeGym().withAccounts(ivan, active = ivan).withChild(childAccount(SASHA, ivan))
            family.visits.upsert(ivanVisit)
            family.machines.upsert(ivanPress)
            val vm = viewModel(family).also { it.selectMachine(ivanPress.id) }

            vm.switchTo(SASHA.userId)
            val sheet =
                assertNotNull(
                    vm.state.value
                        ?.page
                        ?.form,
                )
            vm.save()

            assertEquals(
                listOf("Ivan" to false, "Sasha" to true),
                sheet.people.map { it.displayName to it.active },
            )
            val saved =
                family.sets.rows.values
                    .single()
            assertEquals(SASHA.userId, saved.userId)
            assertEquals(family.visits.onDay(SASHA.userId, today)?.id, saved.visitId)
            assertEquals(
                assertNotNull(family.machines.named(SASHA.userId, "Leg press")).id,
                saved.machineId,
            )
        }

    /** Ivan active on his press, with his child Sasha, who trained yesterday on [trained]. */
    private fun familyTrainedOn(
        trained: Machine,
        vararg others: Machine,
        links: List<MachineLink> = emptyList(),
    ): FakeGym {
        val family =
            FakeGym().withAccounts(ivan, active = ivan).withChild(childAccount(SASHA, ivan))
        val dayBefore = -(1.days.inWholeMinutes.toInt())
        runBlocking {
            family.visits.upsert(ivanVisit)
            family.machines.upsert(ivanPress)
            (listOf(trained) + others).forEach { family.machines.upsert(it) }
            links.forEach { family.machineLinks.upsert(it) }
            family.sets.upsert(set(VisitId.random(), trained, 60.0, 10, dayBefore, SASHA.userId))
        }
        return family
    }

    private fun assertShowsSashasHistory(vm: VisitViewModel) {
        val page = assertNotNull(vm.state.value?.page)
        assertEquals("60kg 1x10", page.previous)
        assertEquals("60", page.form?.weight)
    }

    @Test
    fun after_a_switch_the_child_s_machine_linked_with_the_shown_one_stands_in_for_it() =
        runTest {
            val platform = Machine.new("Platform", SASHA.userId, t0)
            val namesake = Machine.new("Leg press", SASHA.userId, t0)
            val link =
                MachineLink(
                    MachineLinkId.random(),
                    SASHA.userId,
                    platform.id,
                    ivanPress.id,
                    t0,
                    false,
                )
            val family = familyTrainedOn(platform, namesake, links = listOf(link))
            val vm = viewModel(family).also { it.selectMachine(ivanPress.id) }

            vm.switchTo(SASHA.userId)

            assertEquals(
                "Platform",
                vm.state.value
                    ?.page
                    ?.name,
            )
            assertShowsSashasHistory(vm)
        }

    @Test
    fun after_a_switch_the_child_s_machine_of_the_name_in_another_case_stands_in_for_it() =
        runTest {
            val family = familyTrainedOn(Machine.new("LEG PRESS", SASHA.userId, t0))
            val vm = viewModel(family).also { it.selectMachine(ivanPress.id) }

            vm.switchTo(SASHA.userId)

            assertEquals(
                "LEG PRESS",
                vm.state.value
                    ?.page
                    ?.name,
            )
            assertShowsSashasHistory(vm)
        }

    @Test
    fun grouping_while_a_managed_child_is_active_writes_no_profile() =
        runTest {
            val family =
                FakeGym().withAccounts(ivan, active = ivan).withChild(childAccount(SASHA, ivan))
            family.accounts.switchTo(SASHA.userId)
            val vm = viewModel(family).also { it.refresh() }
            val before = family.sync.requests

            vm.toggleGroupByTag()

            assertNull(family.profiles.forOwner(SASHA.userId))
            assertEquals(before, family.sync.requests)
        }

    private fun pyramidOf(vararg weights: Double): List<WorkoutSet> =
        weights.mapIndexed { i, weight ->
            set(visit.id, press, weight, 12 - i, todaySets().size + i).copy(pyramid = i == 0)
        }

    @Test
    fun a_new_set_starts_a_pyramid_when_ticked() =
        runTest {
            val vm = viewModel().also { it.selectMachine(press.id) }
            val form =
                assertNotNull(
                    vm.state.value
                        ?.page
                        ?.form,
                )
            assertEquals("Start a pyramid" to false, form.pyramidLabel to form.pyramid)

            vm.togglePyramidStart()
            vm.save()

            assertEquals(
                true,
                gym.sets
                    .forVisit(visit.id)
                    .single()
                    .pyramid,
            )
            val next =
                assertNotNull(
                    vm.state.value
                        ?.page
                        ?.form,
                )
            assertEquals("Start a new pyramid" to false, next.pyramidLabel to next.pyramid)
        }

    @Test
    fun a_new_pyramid_starts_from_the_first_step_of_the_last_one() =
        runTest {
            pyramidOf(40.0, 31.0, 22.0).forEach { gym.sets.upsert(it) }
            val vm = viewModel().also { it.selectMachine(press.id) }
            assertEquals(
                "22",
                vm.state.value
                    ?.page
                    ?.form
                    ?.weight,
            )

            vm.togglePyramidStart()

            val form =
                assertNotNull(
                    vm.state.value
                        ?.page
                        ?.form,
                )
            assertEquals(Triple("40", "12", true), Triple(form.weight, form.reps, form.pyramid))
        }

    @Test
    fun an_edit_shows_and_changes_whether_the_set_starts_a_pyramid() =
        runTest {
            val recorded = set(visit.id, press, 70.0, 10, 0)
            gym.sets.upsert(recorded)
            val vm = viewModel().also { it.refresh() }
            vm.editSet(recorded.id)
            val form =
                assertNotNull(
                    vm.state.value
                        ?.page
                        ?.form,
                )
            assertEquals("Start a pyramid" to false, form.pyramidLabel to form.pyramid)

            vm.togglePyramidStart()
            vm.save()

            val saved = gym.sets.forVisit(visit.id).single()
            assertEquals(70.0 to true, saved.weight to saved.pyramid)
        }

    @Test
    fun the_page_shows_a_pyramid_as_one_row_and_only_the_last_one_open() =
        runTest {
            gym.sets.upsert(set(visit.id, press, 50.0, 10, 0))
            val first = pyramidOf(40.0, 31.0)
            first.forEach { gym.sets.upsert(it) }
            pyramidOf(36.0, 27.0).forEach { gym.sets.upsert(it) }
            val vm = viewModel().also { it.openMachine(press.id) }

            fun blocks() =
                assertNotNull(vm.state.value?.page)
                    .blocks
                    .map { block ->
                        block.pyramid?.let { listOf(it.numbers, it.best, it.expanded) } to
                            block.sets.map { it.title }
                    }

            assertEquals(
                listOf(
                    null to listOf("#1"),
                    listOf("#2–3", "40 kg × 12", false) to listOf("#2", "#3"),
                    listOf("#4–5", "36 kg × 12", true) to listOf("#4", "#5"),
                ),
                blocks(),
            )

            vm.togglePyramidOpen(first.first().id)

            assertEquals(true, blocks()[1].first?.get(2))
        }

    @Test
    fun ordering_lists_the_sets_flat_and_marks_a_pyramid_start() =
        runTest {
            gym.sets.upsert(set(visit.id, press, 50.0, 10, 0))
            pyramidOf(40.0, 31.0).forEach { gym.sets.upsert(it) }
            val vm = viewModel().also { it.openMachine(press.id) }

            vm.toggleSetOrdering()

            val page = assertNotNull(vm.state.value?.page)
            assertEquals(listOf(false, true, false), page.sets.map { it.pyramid })
        }
}
