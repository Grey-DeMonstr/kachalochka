package monster.greyde.kachalochka.ui.machine

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import monster.greyde.kachalochka.core.domain.gym.CalendarDay
import monster.greyde.kachalochka.core.domain.gym.MachineId
import monster.greyde.kachalochka.core.domain.gym.WeightMode
import monster.greyde.kachalochka.core.domain.gym.WeightUnit
import monster.greyde.kachalochka.core.domain.identity.UserId
import monster.greyde.kachalochka.ui.account.PersonAvatar
import monster.greyde.kachalochka.ui.account.traineeActive
import monster.greyde.kachalochka.ui.components.AccentButton
import monster.greyde.kachalochka.ui.components.Choice
import monster.greyde.kachalochka.ui.components.ChoiceRow
import monster.greyde.kachalochka.ui.components.ConfirmDialog
import monster.greyde.kachalochka.ui.components.ControlShape
import monster.greyde.kachalochka.ui.components.OutlineButton
import monster.greyde.kachalochka.ui.components.Rule
import monster.greyde.kachalochka.ui.components.Screen
import monster.greyde.kachalochka.ui.components.SquareIconButton
import monster.greyde.kachalochka.ui.components.TagChip
import monster.greyde.kachalochka.ui.components.TagChoiceChip
import monster.greyde.kachalochka.ui.components.TagText
import monster.greyde.kachalochka.ui.components.dashedBorder
import monster.greyde.kachalochka.ui.format.unitLabel
import monster.greyde.kachalochka.ui.icons.PhosphorIcons
import monster.greyde.kachalochka.ui.photos.PhotoCapture
import monster.greyde.kachalochka.ui.photos.PhotoStrip
import monster.greyde.kachalochka.ui.photos.PhotoViewer
import monster.greyde.kachalochka.ui.photos.ShownPhoto
import monster.greyde.kachalochka.ui.plans.PlacementNotice
import monster.greyde.kachalochka.ui.plans.PlacementViewModel
import monster.greyde.kachalochka.ui.plans.PlanChooser
import monster.greyde.kachalochka.ui.strings.strings
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun MachineFormScreen(
    args: MachineFormArgs,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onSaved: (MachineId) -> Unit,
    onLink: () -> Unit = {},
    onOpenFriendMachine: (MachineId, UserId) -> Unit = { _, _ -> },
    onOpenMachine: (MachineId) -> Unit = {},
    onOpenStatistics: (MachineId) -> Unit = {},
    onOpenVisit: (CalendarDay) -> Unit = {},
    onNewPlan: (MachineId) -> Unit = {},
    /** A friend's machine whose settings the link chooser handed back. */
    copySettingsFrom: MachineId? = null,
    onCopyConsumed: () -> Unit = {},
) {
    val viewModel: MachineFormViewModel = koinViewModel { parametersOf(args) }
    val placement: PlacementViewModel = koinViewModel()
    val placed = args.machineId?.let(::PlacedMachine)
    val state by viewModel.state.collectAsState()
    val linking by viewModel.linking.collectAsState()
    val photos by viewModel.photos.collectAsState()
    val recalculation by viewModel.recalculation.collectAsState()
    val confirmingLeave by viewModel.confirmingLeave.collectAsState()
    val canDelete by viewModel.canDelete.collectAsState()
    val confirmingDelete by viewModel.confirmingDelete.collectAsState()
    val leave = { if (viewModel.requestLeave()) onBack() }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = true,
        onBackCompleted = leave,
    )
    val capture: PhotoCapture = koinInject()
    // A trainer adds a machine for a trainee without photos, which only the trainee writes, and
    // only looks at the trainee's own machines.
    val traineeActive = traineeActive()
    val readOnly = traineeActive && args.machineId != null
    val launchers = capture.rememberLaunchers(viewModel::addPhoto).takeUnless { traineeActive }
    var opened by remember { mutableStateOf<ShownPhoto?>(null) }
    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(copySettingsFrom) {
        if (copySettingsFrom != null) {
            viewModel.copySettings(copySettingsFrom)
            onCopyConsumed()
        }
    }
    Screen(
        "",
        onBack = leave,
        onOpenSettings = onOpenSettings,
        actions = {
            args.machineId?.let { id ->
                SquareIconButton(
                    PhosphorIcons.ChartLineUp,
                    strings().statistics,
                    { onOpenStatistics(id) },
                    Modifier.testTag("machine-statistics"),
                )
            }
            MachineMenu(
                onToPlan = placed?.let { { placement.choosePlan(it.id.value, listOf(it)) } },
                onToday =
                    placed
                        ?.let {
                            {
                                placement.planToday(
                                    it.id.value,
                                    listOf(it),
                                    onOpen = onOpenVisit,
                                )
                            }
                        }.takeUnless { traineeActive },
                onUnlink = if (linking.canUnlink && !readOnly) viewModel::askToUnlink else null,
                onDelete = if (canDelete) viewModel::askToDelete else null,
            )
        },
    ) {
        placed?.let {
            PlacementNotice(placement, it.id.value, Modifier.padding(horizontal = 16.dp))
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FormField(
                value = state.name,
                placeholder = strings().name,
                onValueChange = { name -> viewModel.update { it.copy(name = name) } },
                tag = "machine-name",
                minHeight = 50.dp,
                fontSize = 18.sp,
                singleLine = true,
                readOnly = readOnly,
            )
            if (photos.isEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PhotoStrip(photos, launchers, onOpen = { opened = it })
                    if (linking.linkedWith.isNotEmpty()) {
                        LinkedWith(linking.linkedWith, onOpenMachine, onOpenFriendMachine)
                    }
                }
            } else {
                PhotoStrip(photos, launchers, { opened = it }, Modifier.fillMaxWidth())
                if (linking.linkedWith.isNotEmpty()) {
                    LinkedWith(linking.linkedWith, onOpenMachine, onOpenFriendMachine)
                }
            }
            FormField(
                value = state.setupNote,
                placeholder = strings().setupNote,
                onValueChange = { note -> viewModel.update { it.copy(setupNote = note) } },
                tag = "machine-note",
                minHeight = 62.dp,
                fontSize = 15.sp,
                singleLine = false,
                readOnly = readOnly,
            )
            TagsSection(state, viewModel, readOnly)
            FieldLabel(strings().howWeightCounts)
            WeightModeRow(state, onSelect = { mode ->
                viewModel.update { it.copy(weightMode = mode) }
            })
            PlatformWeightRow(state, readOnly, onChange = { w ->
                viewModel.update { it.copy(platformWeight = w) }
            })
            PlatformIncludedCard(
                state.platformIncluded,
                onChange =
                    { v: Boolean -> viewModel.update { it.copy(platformIncluded = v) } }
                        .takeUnless { readOnly },
                perSide = state.platformPerSide.takeIf { state.weightMode == WeightMode.PerSide },
                onPerSide =
                    { v: Boolean -> viewModel.update { it.copy(platformPerSide = v) } }
                        .takeUnless { readOnly },
            )
            UnitRow(state.unit, onSelect = viewModel::chooseUnit)
            if (state.unit == WeightUnit.Custom) {
                FieldLabel(strings().unitName)
                FormField(
                    value = state.unitLabel,
                    placeholder = "",
                    onValueChange = { label ->
                        viewModel.update {
                            it.copy(unitLabel = label.take(MachineFormState.UNIT_LABEL_LENGTH))
                        }
                    },
                    tag = "unit-label",
                    minHeight = 50.dp,
                    fontSize = 17.sp,
                    singleLine = true,
                    readOnly = readOnly,
                )
            }
            WeightStepRow(state, readOnly, onChange = { step ->
                viewModel.update { it.copy(weightStep = step) }
            })
            if (linking.canLink && !readOnly) {
                OutlineButton(
                    strings().linkTo,
                    PhosphorIcons.LinkSimple,
                    onLink,
                    Modifier.fillMaxWidth().testTag("link-machine"),
                )
            }
            linking.error?.let {
                Text(
                    it,
                    modifier = Modifier.testTag("machine-link-error"),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        Column(
            Modifier.padding(top = 12.dp, start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!readOnly) {
                Rule()
                AccentButton(
                    strings().save,
                    PhosphorIcons.Check,
                    { viewModel.save(onSaved) },
                    Modifier.testTag("save-machine"),
                    enabled = state.canSave,
                )
            }
        }
    }
    opened?.let {
        PhotoViewer(
            photos,
            it,
            onClose = { opened = null },
            onDelete =
                { photo: ShownPhoto ->
                    viewModel.removePhoto(photo.key)
                    opened = null
                }.takeUnless { readOnly },
            onMakeCover =
                { photo: ShownPhoto ->
                    viewModel.makeCover(photo.key)
                    opened = null
                }.takeUnless { readOnly },
        )
    }
    recalculation?.let {
        AlertDialog(
            onDismissRequest = viewModel::dismissRecalculation,
            title = { Text(strings().recalculateTitle) },
            text = { Text(it.text) },
            confirmButton = {
                TextButton(
                    onClick = viewModel::recalculate,
                    modifier = Modifier.testTag("recalculate-sets"),
                ) { Text(strings().recalculate) }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::keepRecorded,
                    modifier = Modifier.testTag("keep-recorded-sets"),
                ) { Text(strings().keepAsRecorded) }
            },
        )
    }
    if (confirmingLeave) {
        AlertDialog(
            onDismissRequest = viewModel::stay,
            title = { Text(strings().saveChangesTitle) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.stay()
                        viewModel.save(onSaved)
                    },
                    enabled = state.canSave,
                    modifier = Modifier.testTag("leave-save"),
                ) { Text(strings().save) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.stay()
                        onBack()
                    },
                    modifier = Modifier.testTag("leave-dont-save"),
                ) { Text(strings().dontSave) }
            },
        )
    }
    PlanChooser(placement, onNewPlanOfMachines = { onNewPlan(it.single()) })
    if (linking.confirmingUnlink) {
        ConfirmDialog(
            title = strings().unlinkTitle,
            text = strings().unlinkText,
            confirmLabel = strings().unlink,
            confirmTag = "confirm-unlink",
            cancelTag = "cancel-unlink",
            onConfirm = viewModel::confirmUnlink,
            onCancel = viewModel::cancelUnlink,
        )
    }
    if (confirmingDelete) {
        ConfirmDialog(
            title = strings().deleteMachineTitle,
            text = strings().deleteMachineText(state.name.trim()),
            confirmLabel = strings().delete,
            confirmTag = "confirm-delete-machine",
            cancelTag = "cancel-delete-machine",
            onConfirm = { viewModel.confirmDelete(onBack) },
            onCancel = viewModel::cancelDelete,
        )
    }
}

@Composable
private fun LinkedWith(
    linked: List<LinkedMachineUi>,
    onOpenOwn: (MachineId) -> Unit,
    onOpenFriend: (MachineId, UserId) -> Unit,
) = LinkedMachines(linked, "machine-linked-with") {
    if (it.own) onOpenOwn(it.machineId) else onOpenFriend(it.machineId, it.owner.userId)
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.48f),
    )
}

@Composable
private fun FormField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    tag: String,
    minHeight: Dp,
    fontSize: TextUnit,
    singleLine: Boolean,
    readOnly: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(shape)
            .background(colors.surfaceVariant)
            .border(1.dp, colors.onBackground.copy(alpha = 0.16f), shape)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        if (value.isEmpty() && placeholder.isNotEmpty()) {
            Text(
                placeholder,
                modifier = Modifier.testTag("$tag-placeholder"),
                fontSize = fontSize,
                color = colors.onBackground.copy(alpha = 0.48f),
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            readOnly = readOnly,
            singleLine = singleLine,
            textStyle = TextStyle(fontSize = fontSize, color = colors.onBackground),
            cursorBrush = SolidColor(colors.secondary),
            modifier = Modifier.fillMaxWidth().testTag(tag),
        )
    }
}

@Composable
private fun TagsSection(
    state: MachineFormState,
    viewModel: MachineFormViewModel,
    readOnly: Boolean,
) {
    if (readOnly) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.shownTags
                .filter(
                    state::chosen,
                ).forEach { TagChip(it, Modifier.testTag("tag-$it")) }
        }
        return
    }
    val suggested = state.suggestedTags
    if (suggested.isNotEmpty()) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.height(38.dp).testTag("suggested-tags"), Alignment.Center) {
                Icon(
                    PhosphorIcons.LinkSimple,
                    strings().linkedTags,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            suggested.forEach { tag -> SuggestedTagChip(tag) { viewModel.toggleTag(tag) } }
        }
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.shownTags.forEach { tag ->
            TagChoiceChip(tag, state.chosen(tag), "tag-$tag") { viewModel.toggleTag(tag) }
        }
        state.offeredFriendTags.forEach { FriendTagChip(it) { viewModel.toggleTag(it.tag) } }
        NewTagChip(state.newTag, viewModel::typeNewTag, viewModel::addNewTag)
    }
}

/** A linked machine's tag that this one lacks: dashed in the accent colour, added with a tap. */
@Composable
private fun SuggestedTagChip(
    tag: String,
    onAdd: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    DashedChip(accent, "suggested-tag-$tag", onAdd) {
        TagText(tag, fontSize = 13.sp, color = accent)
        Icon(PhosphorIcons.Plus, null, tint = accent, modifier = Modifier.size(14.dp))
    }
}

/** A chip-shaped field adding the tag typed in it, on done or on its "+". */
@Composable
private fun NewTagChip(
    text: String,
    onType: (String) -> Unit,
    onAdd: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier
            .height(38.dp)
            .clip(shape)
            .border(1.dp, colors.onBackground.copy(alpha = 0.18f), shape)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.widthIn(min = 72.dp)) {
            if (text.isEmpty()) {
                Text(
                    strings().newTag,
                    fontSize = 15.sp,
                    color = colors.onBackground.copy(alpha = 0.45f),
                )
            }
            BasicTextField(
                value = text,
                onValueChange = onType,
                singleLine = true,
                textStyle = TextStyle(fontSize = 15.sp, color = colors.onBackground),
                cursorBrush = SolidColor(colors.secondary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onAdd() }),
                modifier =
                    Modifier
                        .width(
                            IntrinsicSize.Min,
                        ).widthIn(min = 72.dp)
                        .testTag("new-tag"),
            )
        }
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(onClick = onAdd)
                .testTag("add-tag"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                PhosphorIcons.Plus,
                strings().add,
                tint = colors.onBackground.copy(alpha = 0.6f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/** A friend's tag the account lacks: dashed, with the friend's avatar, added with a tap. */
@Composable
private fun FriendTagChip(
    offered: FriendTagUi,
    onAdd: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    DashedChip(
        colors.onBackground.copy(alpha = 0.35f),
        "friend-tag-${offered.tag}",
        onAdd,
        start = 6.dp,
    ) {
        PersonAvatar(
            offered.friend.userId,
            offered.friend.displayName,
            offered.friend.avatar,
            size = 24.dp,
        )
        TagText(offered.tag, fontSize = 13.sp, color = colors.onBackground)
        Icon(
            PhosphorIcons.Plus,
            null,
            tint = colors.secondary,
            modifier = Modifier.size(14.dp),
        )
    }
}

/** A chip of something offered rather than chosen: a dashed [outline], tapped to take it. */
@Composable
private fun DashedChip(
    outline: Color,
    tag: String,
    onClick: () -> Unit,
    start: Dp = 14.dp,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier
            .height(38.dp)
            .clip(RoundedCornerShape(20.dp))
            .dashedBorder(outline, 20.dp)
            .clickable(onClick = onClick)
            .padding(start = start, end = 12.dp)
            .testTag(tag),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun WeightModeRow(
    state: MachineFormState,
    onSelect: (WeightMode) -> Unit,
) {
    val modes = WeightMode.entries
    ChoiceRow(
        choices =
            listOf(
                Choice(strings().choiceTotal, "mode-total"),
                Choice(strings().choicePerSide, "mode-per-side"),
                Choice(strings().choiceCounterweight, "mode-counterweight"),
            ),
        selected = modes.indexOf(state.weightMode),
        onSelect = { onSelect(modes[it]) },
    )
    if (state.weightMode == WeightMode.Counterweight) {
        Text(
            strings().counterweightHint,
            modifier = Modifier.testTag("mode-counterweight-hint"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.64f),
        )
    }
}

@Composable
private fun PlatformWeightRow(
    state: MachineFormState,
    readOnly: Boolean,
    onChange: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(strings().platformWeight, fontSize = 15.sp, color = colors.onBackground)
        NumberField(
            state.platformWeight,
            onChange,
            unitLabel(state.unit, state.unitLabel),
            "platform-weight",
            "platform-weight-unit",
            readOnly,
        )
    }
}

@Composable
private fun NumberField(
    value: String,
    onChange: (String) -> Unit,
    unit: String,
    tag: String,
    unitTag: String? = null,
    readOnly: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .heightIn(min = 50.dp)
            .widthIn(min = 104.dp)
            .clip(ControlShape)
            .background(colors.surfaceVariant)
            .border(1.dp, colors.onBackground.copy(alpha = 0.16f), ControlShape)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            readOnly = readOnly,
            singleLine = true,
            textStyle =
                TextStyle(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onBackground,
                ),
            cursorBrush = SolidColor(colors.secondary),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.testTag(tag),
        )
        Text(
            unit,
            fontSize = 13.sp,
            color = colors.onBackground.copy(alpha = 0.55f),
            modifier = if (unitTag != null) Modifier.testTag(unitTag) else Modifier,
        )
    }
}

@Composable
private fun PlatformIncludedCard(
    included: Boolean,
    onChange: ((Boolean) -> Unit)?,
    perSide: Boolean?,
    onPerSide: ((Boolean) -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(ControlShape)
            .background(colors.surface)
            .border(1.dp, colors.onBackground.copy(alpha = 0.12f), ControlShape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Checkbox(
                checked = included,
                onCheckedChange = onChange,
                modifier = Modifier.testTag("platform-included"),
            )
            Text(strings().addToRecord, fontSize = 15.sp, color = colors.onBackground)
        }
        Text(
            if (included) {
                strings().platformIncludedHint
            } else {
                strings().platformApartHint
            },
            fontSize = 12.sp,
            color = colors.onBackground.copy(alpha = 0.50f),
        )
        if (perSide != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Checkbox(
                    checked = perSide,
                    onCheckedChange = onPerSide,
                    modifier = Modifier.testTag("platform-per-side"),
                )
                Text(strings().choicePerSide, fontSize = 15.sp, color = colors.onBackground)
            }
        }
    }
}

@Composable
private fun UnitRow(
    unit: WeightUnit,
    onSelect: (WeightUnit) -> Unit,
) {
    val units = WeightUnit.entries
    ChoiceRow(
        choices =
            listOf(
                Choice(strings().kg, "unit-kg"),
                Choice("lb", "unit-lb"),
                Choice(strings().customUnit, "unit-custom", weight = 2f),
            ),
        selected = units.indexOf(unit),
        onSelect = { onSelect(units[it]) },
    )
}

@Composable
private fun WeightStepRow(
    state: MachineFormState,
    readOnly: Boolean,
    onChange: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            strings().weightStep,
            modifier = Modifier.width(82.dp),
            fontSize = 14.sp,
            color = colors.onBackground.copy(alpha = 0.72f),
        )
        Spacer(Modifier.weight(1f))
        NumberField(
            state.weightStep,
            onChange,
            unitLabel(state.unit, state.unitLabel),
            "weight-step",
            readOnly = readOnly,
        )
    }
}
