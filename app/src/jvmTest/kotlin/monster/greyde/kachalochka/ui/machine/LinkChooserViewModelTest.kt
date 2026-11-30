package monster.greyde.kachalochka.ui.machine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import monster.greyde.kachalochka.core.domain.gym.CalendarDay
import monster.greyde.kachalochka.core.domain.gym.Machine
import monster.greyde.kachalochka.core.domain.gym.MachineId
import monster.greyde.kachalochka.core.domain.gym.MachineLink
import monster.greyde.kachalochka.core.domain.gym.MachineLinkId
import monster.greyde.kachalochka.core.domain.gym.MachineLinkRepository
import monster.greyde.kachalochka.core.domain.gym.MachineRepository
import monster.greyde.kachalochka.core.domain.gym.Photo
import monster.greyde.kachalochka.core.domain.gym.VisitId
import monster.greyde.kachalochka.core.domain.gym.WeightMode
import monster.greyde.kachalochka.core.domain.gym.WeightUnit
import monster.greyde.kachalochka.core.domain.gym.WorkoutSet
import monster.greyde.kachalochka.core.domain.gym.WorkoutSetId
import monster.greyde.kachalochka.core.domain.gym.WorkoutSetRepository
import monster.greyde.kachalochka.core.domain.gym.linkedCopy
import monster.greyde.kachalochka.core.domain.identity.UserId
import monster.greyde.kachalochka.core.domain.profile.PreferredWeightUnit
import monster.greyde.kachalochka.core.domain.profile.Profile
import monster.greyde.kachalochka.fakes.FakeGym
import monster.greyde.kachalochka.ui.format.dayMonthLabel
import monster.greyde.kachalochka.ui.format.weightCaption
import monster.greyde.kachalochka.ui.friends.ME
import monster.greyde.kachalochka.ui.friends.OLEG
import monster.greyde.kachalochka.ui.friends.PASHA
import monster.greyde.kachalochka.ui.friends.signedInGym
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class LinkChooserViewModelTest {
    private var gym = signedInGym()
    private val t0 = gym.clock.current
    private val me: UserId? get() = gym.accounts.activeId.value
    private lateinit var press: Machine
    private lateinit var duplicate: Machine
    private lateinit var smith: Machine

    private fun machinesOf(owner: UserId?) {
        press = Machine.new("Leg press", owner, t0)
        duplicate = Machine.new("Leg press 2", owner, t0)
        smith = Machine.new("Smith", owner, t0)
        runBlocking { listOf(press, duplicate, smith).forEach { gym.machines.upsert(it) } }
    }

    private fun set(
        machine: Machine,
        minutes: Int,
    ) = WorkoutSet(
        WorkoutSetId.random(),
        machine.userId,
        VisitId.random(),
        machine.id,
        70.0,
        10,
        0,
        t0 + minutes.minutes,
        t0,
        false,
    )

    private fun viewModel(
        machine: MachineId = press.id,
        machines: MachineRepository = gym.machines,
        sets: WorkoutSetRepository = gym.sets,
        links: MachineLinkRepository = gym.machineLinks,
        /** Replaces the search the chooser starts with; null keeps it. */
        query: String? = "",
        start: String? = null,
    ): LinkChooserViewModel {
        val catalogue = if (links === gym.machineLinks) gym.catalogue else gym.catalogueOver(links)
        return LinkChooserViewModel(
            LinkChooserArgs(machine, start),
            machines,
            sets,
            gym.currentUser,
            gym.accounts,
            gym.deviceClock,
            gym.profiles,
            catalogue,
            if (catalogue === gym.catalogue) gym.machineReads else gym.machineReadsOver(catalogue),
        ).also { vm ->
            vm.load()
            query?.let(vm::onQueryChange)
        }
    }

    /** Oleg's machines: his copy of [press], linked to it, and one of his own. */
    private fun olegsMachines(): Pair<Machine, Machine> {
        gym.friends.group("Forest Street Gym", owner = OLEG, ME)
        val (copy, link) = linkedCopy(press, OLEG.userId, t0)
        val bench = Machine.new("Bench press", OLEG.userId, t0)
        gym.friends.machines += listOf(copy, bench)
        gym.friends.links += link
        return copy to bench
    }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        machinesOf(ME.userId)
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun the_search_starts_with_the_machine_s_name_and_keeps_what_is_typed() {
        val vm = viewModel(query = null)

        assertEquals("Leg press", vm.state.value.query)
        assertEquals(
            listOf(duplicate.id),
            vm.state.value.own
                .map { it.id },
        )

        vm.onQueryChange("smith")
        vm.load()

        assertEquals("smith", vm.state.value.query)
    }

    @Test
    fun a_suggestion_starts_the_search_with_the_suggested_machine_s_name() {
        val vm = viewModel(query = null, start = "Smith")

        assertEquals("Smith", vm.state.value.query)
        assertEquals(
            listOf(smith.id),
            vm.state.value.own
                .map { it.id },
        )
    }

    @Test
    fun a_friend_s_machine_reached_through_another_friend_s_is_linked_and_not_offered() {
        gym.friends.group("Forest Street Gym", owner = OLEG, ME, PASHA)
        val (olegs, link) = linkedCopy(press, OLEG.userId, t0)
        val pashas = Machine.new("Platform", PASHA.userId, t0)
        gym.friends.machines += listOf(olegs, pashas)
        gym.friends.links += link
        gym.friends.links +=
            MachineLink(MachineLinkId.random(), PASHA.userId, pashas.id, olegs.id, t0, false)

        val vm = viewModel(query = null, start = "Platform")

        assertEquals(emptyList(), vm.state.value.friendGroups)
        val written =
            gym.machineLinks.rows.values
                .single()
        assertEquals(press.id to pashas.id, written.machineId to written.linkedMachineId)
    }

    @Test
    fun choosing_a_friend_s_machine_links_this_one_to_its_whole_cluster() {
        val (_, bench) = olegsMachines()
        val (pashas, link) = linkedCopy(bench, PASHA.userId, t0)
        gym.friends.group("Forest Street Gym", owner = OLEG, ME, PASHA)
        gym.friends.machines += pashas
        gym.friends.links += link

        viewModel().chooseFriend(bench.id) {}

        assertEquals(
            setOf(press.id to bench.id, press.id to pashas.id),
            gym.machineLinks.rows.values
                .map { it.machineId to it.linkedMachineId }
                .toSet(),
        )
        assertEquals(1, gym.sync.requests)
    }

    @Test
    fun a_search_finds_an_own_machine_by_the_name_of_a_linked_friend_s_one() {
        gym.friends.group("Forest Street Gym", owner = OLEG, ME)
        val (olegs, link) = linkedCopy(smith, OLEG.userId, t0)
        gym.friends.machines += olegs.copy(name = "Hack machine")
        gym.friends.links += link

        val vm = viewModel(query = "hack")

        assertEquals(
            listOf(smith.id to listOf(LinkedMachineUi(olegs.id, OLEG, "Hack machine"))),
            vm.state.value.own
                .map { it.id to it.linkedWith },
        )
    }

    @Test
    fun copy_settings_hands_the_chosen_friend_s_machine_back() {
        val (_, bench) = olegsMachines()
        val vm = viewModel()
        assertEquals(false, vm.state.value.copySettings)
        var copyFrom: MachineId? = null

        vm.setCopySettings(true)
        vm.chooseFriend(bench.id) { copyFrom = it }

        assertEquals(bench.id, copyFrom)
    }

    @Test
    fun the_own_section_lists_every_other_own_machine() {
        val state = viewModel().state.value

        assertEquals(listOf(duplicate.id, smith.id), state.own.map { it.id })
        assertEquals(
            ChooserRowUi(
                duplicate.id,
                "Leg press 2",
                weightCaption(duplicate, PreferredWeightUnit.Kg),
            ),
            state.own.first(),
        )
    }

    @Test
    fun a_machine_s_step_reads_in_the_unit_chosen_in_the_profile() {
        runBlocking {
            gym.profiles.upsert(Profile.new(me, t0).copy(weightUnit = PreferredWeightUnit.Lb))
        }

        val state = viewModel().state.value

        assertEquals("lb total · ±5.5", state.own.first().detail)
    }

    @Test
    fun the_friends_section_leaves_out_the_machine_s_own_cluster() {
        val (_, bench) = olegsMachines()

        val friends = viewModel().state.value.friends

        assertEquals(
            listOf(
                ChooserRowUi(
                    bench.id,
                    "Bench press",
                    "Oleg · ${weightCaption(bench, PreferredWeightUnit.Kg)}",
                ),
            ),
            friends,
        )
    }

    @Test
    fun linked_friends_machines_are_each_offered_together() {
        val (_, bench) = olegsMachines()
        val pashas = Machine.new("Incline press", PASHA.userId, t0)
        val (olegsBench, link) = linkedCopy(bench, PASHA.userId, t0)
        gym.friends.group("Forest Street Gym", owner = OLEG, ME, PASHA)
        gym.friends.machines += listOf(pashas, olegsBench.copy(name = "Chest station"))
        gym.friends.links += link

        val groups = viewModel().state.value.friendGroups

        assertEquals(
            listOf(listOf(bench.id, olegsBench.id), listOf(pashas.id)),
            groups?.map { group -> group.map { it.id } },
        )
    }

    @Test
    fun a_search_keeps_a_whole_group_when_one_of_it_matches() {
        val (_, bench) = olegsMachines()
        val (pashasBench, link) = linkedCopy(bench, PASHA.userId, t0)
        gym.friends.group("Forest Street Gym", owner = OLEG, ME, PASHA)
        gym.friends.machines += pashasBench.copy(name = "Chest station")
        gym.friends.links += link
        val vm = viewModel()

        vm.onQueryChange("chest")

        assertEquals(
            listOf(bench.id, pashasBench.id),
            vm.state.value.friends
                ?.map { it.id },
        )
    }

    @Test
    fun the_rows_show_the_machines_photos() {
        val (_, bench) = olegsMachines()
        val own = Photo.new(duplicate.id, me, t0)
        val olegs = Photo.new(bench.id, OLEG.userId, t0)
        runBlocking { gym.photos.add(own, byteArrayOf(1)) }
        gym.friends.photos += olegs

        val state = viewModel().state.value

        assertEquals(own, state.own.first().photo)
        assertEquals(
            olegs,
            state.friends
                ?.single()
                ?.photo,
        )
    }

    @Test
    fun friends_machines_read_before_show_at_once() {
        val (_, bench) = olegsMachines()
        runBlocking { gym.catalogue.group(ME.userId) }
        gym.friends.gate = CompletableDeferred()

        val state = viewModel().state.value

        assertEquals(listOf(bench.id), state.friends?.map { it.id })
    }

    @Test
    fun offline_friends_machines_read_before_are_still_offered() {
        val (_, bench) = olegsMachines()
        runBlocking { gym.catalogue.group(ME.userId) }
        gym.friends.offline = true

        val state = viewModel().state.value

        assertEquals(listOf(bench.id), state.friends?.map { it.id })
    }

    @Test
    fun a_machine_the_account_does_not_own_asks_no_group() {
        olegsMachines()
        val before = gym.friends.reads

        viewModel(machine = MachineId.random())

        assertEquals(before, gym.friends.reads)
    }

    @Test
    fun offline_only_own_machines_are_offered() {
        olegsMachines()
        gym.friends.offline = true

        val state = viewModel().state.value

        assertNull(state.friends)
        assertEquals(listOf(duplicate.id, smith.id), state.own.map { it.id })
    }

    @Test
    fun a_search_filters_both_sections() {
        olegsMachines()
        val vm = viewModel()

        vm.onQueryChange("press")

        assertEquals(
            listOf(duplicate.id),
            vm.state.value.own
                .map { it.id },
        )
        assertEquals(
            listOf("Bench press"),
            vm.state.value.friends
                ?.map { it.name },
        )

        vm.onQueryChange("smith")

        assertEquals(
            listOf(smith.id),
            vm.state.value.own
                .map { it.id },
        )
        assertEquals(emptyList(), vm.state.value.friends)
    }

    @Test
    fun choosing_a_friend_s_machine_links_this_one_to_it() {
        val (_, bench) = olegsMachines()
        gym.clock.current += 1.minutes
        var done = false
        var copyFrom: MachineId? = MachineId.random()

        viewModel().chooseFriend(bench.id) {
            done = true
            copyFrom = it
        }
        assertNull(copyFrom)

        val link = runBlocking { gym.machineLinks.all(me) }.single()
        assertEquals(
            MachineLink(link.id, me, press.id, bench.id, gym.clock.current, false),
            link,
        )
        assertTrue(done)
        assertEquals(1, gym.sync.requests)
    }

    @Test
    fun choosing_an_own_machine_asks_which_one_stays_and_suggests_the_one_used_last() {
        runBlocking { gym.sets.upsert(set(duplicate, 0)) }
        val vm = viewModel()

        vm.chooseOwn(duplicate.id)

        val lastDay = dayMonthLabel(CalendarDay.of(t0, Duration.ZERO), gym.today.year)
        assertEquals(
            MergeUi(
                choices =
                    listOf(
                        MergeChoiceUi(press.id, "Leg press", "0 sets", suggested = false),
                        MergeChoiceUi(
                            duplicate.id,
                            "Leg press 2",
                            "1 set · last on $lastDay",
                            suggested = true,
                        ),
                    ),
                kept = duplicate.id,
                text =
                    "\"Leg press 2\" stays and the sets of \"Leg press\" move to it. " +
                        "This cannot be undone.",
            ),
            vm.state.value.merge,
        )
        vm.cancelMerge()
        assertNull(vm.state.value.merge)
    }

    @Test
    fun the_machine_not_suggested_can_be_kept_instead() {
        val moved = set(duplicate, 0)
        runBlocking { gym.sets.upsert(moved) }
        val vm = viewModel()
        var kept: MachineId? = null

        vm.chooseOwn(duplicate.id)
        vm.keep(press.id)
        vm.confirmMerge { kept = it }

        assertEquals(press.id, kept)
        assertEquals(
            press.id,
            gym.sets.rows
                .getValue(moved.id)
                .machineId,
        )
        assertTrue(
            gym.machines.rows
                .getValue(duplicate.id)
                .deleted,
        )
    }

    @Test
    fun keeping_the_other_machine_turns_the_text_around() {
        val vm = viewModel()

        vm.chooseOwn(duplicate.id)
        vm.keep(duplicate.id)

        assertEquals(
            "\"Leg press 2\" stays and the sets of \"Leg press\" move to it. " +
                "This cannot be undone.",
            vm.state.value.merge
                ?.text,
        )
    }

    /** [duplicate] holds imported totals; [press], used last, has its platform beside the name. */
    private fun platformsDiffer(): WorkoutSet {
        val imported = set(duplicate, 0)
        runBlocking {
            gym.machines.upsert(press.copy(platformWeight = 25.0))
            gym.sets.upsert(imported)
            gym.sets.upsert(set(press, 10))
        }
        return imported
    }

    @Test
    fun differing_platforms_offer_to_keep_the_moved_sets_totals() {
        val imported = platformsDiffer()
        gym.clock.current += 1.days
        val vm = viewModel()

        vm.chooseOwn(duplicate.id)

        val merge = vm.state.value.merge!!
        assertEquals(
            "Recalculate the sets of \"Leg press 2\" for the platform of \"Leg press\": −25 kg",
            merge.adjustText,
        )
        assertTrue(merge.adjust)
        vm.confirmMerge {}
        assertEquals(
            45.0,
            gym.sets.rows
                .getValue(imported.id)
                .weight,
        )
    }

    @Test
    fun the_moved_sets_keep_their_weights_when_asked_to() {
        val imported = platformsDiffer()
        val vm = viewModel()

        vm.chooseOwn(duplicate.id)
        vm.setAdjust(false)
        vm.confirmMerge {}

        assertEquals(
            70.0,
            gym.sets.rows
                .getValue(imported.id)
                .weight,
        )
        assertEquals(
            press.id,
            gym.sets.rows
                .getValue(imported.id)
                .machineId,
        )
    }

    /** [duplicate] is in kilograms, with sets; [press], used last, is a 5 lb machine. */
    private fun unitsDiffer(): WorkoutSet {
        val imported = set(duplicate, 0).copy(weight = 22.7)
        runBlocking {
            gym.machines.upsert(press.copy(unit = WeightUnit.Lb, weightStep = 5.0))
            gym.sets.upsert(imported)
            gym.sets.upsert(set(press, 10))
        }
        return imported
    }

    @Test
    fun differing_units_offer_to_convert_the_moved_sets() {
        val imported = unitsDiffer()
        gym.clock.current += 1.days
        val vm = viewModel()

        vm.chooseOwn(duplicate.id)

        val merge = vm.state.value.merge!!
        assertEquals("Convert the sets of \"Leg press 2\" from kg to lb", merge.convertText)
        assertTrue(merge.convert)
        vm.confirmMerge {}
        assertEquals(
            50.0,
            gym.sets.rows
                .getValue(imported.id)
                .weight,
        )
    }

    @Test
    fun the_moved_sets_keep_their_numbers_when_not_converted() {
        val imported = unitsDiffer()
        val vm = viewModel()

        vm.chooseOwn(duplicate.id)
        vm.setConvert(false)
        vm.confirmMerge {}

        assertEquals(
            22.7,
            gym.sets.rows
                .getValue(imported.id)
                .weight,
        )
    }

    /** [duplicate] holds totals; [press], used last, counts per side. */
    private fun sidesDiffer(): WorkoutSet {
        val imported = set(duplicate, 0)
        runBlocking {
            gym.machines.upsert(press.copy(weightMode = WeightMode.PerSide))
            gym.sets.upsert(imported)
            gym.sets.upsert(set(press, 10))
        }
        return imported
    }

    @Test
    fun differing_sides_offer_to_recalculate_the_moved_sets() {
        val imported = sidesDiffer()
        gym.clock.current += 1.days
        val vm = viewModel()

        vm.chooseOwn(duplicate.id)

        val merge = vm.state.value.merge!!
        assertEquals("Halve the sets of \"Leg press 2\" to count per side", merge.sidesText)
        assertTrue(merge.sides)
        vm.confirmMerge {}
        assertEquals(
            imported.weight / 2,
            gym.sets.rows
                .getValue(imported.id)
                .weight,
        )
    }

    @Test
    fun the_moved_sets_keep_their_sides_when_asked_to() {
        val imported = sidesDiffer()
        val vm = viewModel()

        vm.chooseOwn(duplicate.id)
        vm.setSides(false)
        vm.confirmMerge {}

        assertEquals(
            imported.weight,
            gym.sets.rows
                .getValue(imported.id)
                .weight,
        )
    }

    @Test
    fun a_kept_total_machine_offers_to_double_the_moved_sides() {
        sidesDiffer()
        val vm = viewModel()

        vm.chooseOwn(duplicate.id)
        vm.keep(duplicate.id)

        assertEquals(
            "Double the sets of \"Leg press\" to count in total",
            vm.state.value.merge
                ?.sidesText,
        )
    }

    @Test
    fun equal_sides_offer_no_recalculation() {
        val vm = viewModel()

        vm.chooseOwn(duplicate.id)

        assertNull(
            vm.state.value.merge
                ?.sidesText,
        )
    }

    @Test
    fun equal_units_offer_no_conversion() {
        val vm = viewModel()

        vm.chooseOwn(duplicate.id)

        assertNull(
            vm.state.value.merge
                ?.convertText,
        )
    }

    @Test
    fun equal_platforms_offer_no_recalculation() {
        val vm = viewModel()

        vm.chooseOwn(duplicate.id)

        assertNull(
            vm.state.value.merge
                ?.adjustText,
        )
    }

    @Test
    fun a_merge_keeps_the_machine_used_last_and_moves_everything_to_it() {
        val stays = set(duplicate, 10)
        val moved = set(press, 0)
        runBlocking {
            gym.sets.upsert(stays)
            gym.sets.upsert(moved)
        }
        val ownLink =
            MachineLink(MachineLinkId.random(), me, press.id, MachineId.random(), t0, false)
        runBlocking { gym.machineLinks.upsert(ownLink) }
        gym.clock.current += 1.days
        val now = gym.clock.current
        val vm = viewModel()
        var kept: MachineId? = null

        vm.chooseOwn(duplicate.id)
        vm.confirmMerge { kept = it }

        assertEquals(duplicate.id, kept)
        assertEquals(
            moved.copy(machineId = duplicate.id, updatedAt = now),
            gym.sets.rows[moved.id],
        )
        assertEquals(stays, gym.sets.rows[stays.id])
        assertEquals(
            ownLink.copy(machineId = duplicate.id, updatedAt = now),
            gym.machineLinks.rows[ownLink.id],
        )
        assertEquals(press.copy(deleted = true, updatedAt = now), gym.machines.rows[press.id])
        assertEquals(1, gym.sync.requests)
        assertEquals(emptyList(), gym.friends.repointed)
    }

    @Test
    fun a_merge_whose_machine_went_meanwhile_closes_the_dialog() {
        val vm = viewModel()
        vm.chooseOwn(duplicate.id)
        runBlocking { gym.machines.upsert(duplicate.copy(deleted = true)) }
        var done = false

        vm.confirmMerge { done = true }

        assertNull(vm.state.value.merge)
        assertEquals(false, done)
        assertEquals(
            false,
            gym.machines.rows
                .getValue(press.id)
                .deleted,
        )
    }

    @Test
    fun offline_a_merge_says_so_and_writes_nothing() {
        olegsMachines()
        val vm = viewModel()
        gym.friends.offline = true
        var done = false

        vm.chooseOwn(duplicate.id)
        vm.confirmMerge { done = true }

        assertEquals("No connection to the server", vm.state.value.error)
        assertNull(vm.state.value.merge)
        assertEquals(false, done)
        assertEquals(
            false,
            gym.machines.rows
                .getValue(duplicate.id)
                .deleted,
        )
    }

    @Test
    fun without_an_account_a_merge_stays_on_the_device() =
        runTest {
            gym = FakeGym()
            machinesOf(null)
            val vm = viewModel()
            var kept: MachineId? = null

            vm.chooseOwn(duplicate.id)
            vm.confirmMerge { kept = it }

            assertEquals(press.id, kept)
            assertTrue(
                gym.machines.rows
                    .getValue(duplicate.id)
                    .deleted,
            )
            assertNull(vm.state.value.friends)
            assertEquals(0, gym.friends.reads)
        }
}
