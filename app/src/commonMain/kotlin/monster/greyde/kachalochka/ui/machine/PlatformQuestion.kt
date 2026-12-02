package monster.greyde.kachalochka.ui.machine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import monster.greyde.kachalochka.core.domain.identity.UserId
import monster.greyde.kachalochka.ui.strings.strings
import org.koin.compose.viewmodel.koinViewModel

/** Asks [active]'s unanswered platforms when [ready]; another account is asked again. */
@Composable
internal fun PlatformQuestionPrompt(
    active: UserId?,
    ready: Boolean,
) {
    val viewModel: PlatformQuestionViewModel = koinViewModel()
    val questions by viewModel.questions.collectAsState()
    LaunchedEffect(active, ready) { if (ready) viewModel.check() else viewModel.later() }
    if (questions.isEmpty()) return
    AlertDialog(
        onDismissRequest = viewModel::later,
        title = { Text(strings().platformQuestionTitle) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(strings().platformQuestionText)
                questions.forEach { question ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .toggleable(
                                question.perSide,
                                role = Role.Checkbox,
                                onValueChange = { viewModel.answer(question.id, it) },
                            ).testTag("platform-question-${question.id.value}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(question.perSide, onCheckedChange = null)
                        Text("${question.name} (+${question.platform})")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = viewModel::save, Modifier.testTag("platform-question-save")) {
                Text(strings().save)
            }
        },
        dismissButton = {
            TextButton(onClick = viewModel::later, Modifier.testTag("platform-question-later")) {
                Text(strings().later)
            }
        },
    )
}
