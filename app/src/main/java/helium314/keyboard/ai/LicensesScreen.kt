// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.PreferenceCategory
import java.io.IOException

/** Whose work the keyboard stands on and under which licences, with the full texts one tap away. */
@Composable
fun LicensesScreen(onClickBack: () -> Unit) {
    // the file of the text being read, if one is open
    var reading by rememberSaveable { mutableStateOf<String?>(null) }
    val notices = stringResource(R.string.kva_licenses_notices)

    SearchSettingsScreen(onClickBack = onClickBack, title = stringResource(R.string.kva_licenses_title), settings = emptyList()) {
        Scaffold(contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) { innerPadding ->
            Column(Modifier.verticalScroll(rememberScrollState()).padding(innerPadding)) {
                Text(stringResource(R.string.kva_licenses_intro), Modifier.padding(start = 20.dp, end = 16.dp, top = 12.dp), style = MaterialTheme.typography.bodyLarge)
                CREDITS.forEach { group ->
                    PreferenceCategory(stringResource(group.title))
                    group.credits.forEach { CreditLine(it) }
                }
                Note(R.string.kva_licenses_inside, Modifier.padding(top = 20.dp))

                PreferenceCategory(stringResource(R.string.kva_licenses_texts))
                Note(R.string.kva_licenses_texts_note, Modifier.padding(bottom = 8.dp))
                Licence.entries.forEach { licence -> Preference(name = licence.title, onClick = { reading = licence.asset }) }
                Preference(name = notices, onClick = { reading = NOTICES_ASSET }, modifier = Modifier.padding(bottom = 16.dp))
            }
        }
    }
    reading?.let { file ->
        LicenceText(title = Licence.entries.firstOrNull { it.asset == file }?.title ?: notices, file = file) { reading = null }
    }
}

@Composable
private fun CreditLine(credit: Credit) {
    val terms = if (credit.licences.isEmpty()) stringResource(R.string.kva_licenses_author_terms)
        else credit.licences.joinToString(" · ") { it.title }
    // read out as one thing: what, whose, on which terms
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(credit.name, style = MaterialTheme.typography.titleMedium)
        Text(credit.by + " · " + terms, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Note(text: Int, modifier: Modifier = Modifier) = Text(
    stringResource(text), modifier.padding(horizontal = 20.dp),
    style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun LicenceText(title: String, file: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val paragraphs = remember(file) {
        try {
            licenceParagraphs(context.assets.open(file).bufferedReader().use { it.readText() })
        } catch (e: IOException) {
            emptyList()
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.dialog_close)) } },
        title = { Text(title) },
        text = {
            // legal English whatever the language of the phone, so it reads from the left; and a long text is
            // laid out a screenful at a time
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                LazyColumn {
                    items(paragraphs) { Text(it, Modifier.fillMaxWidth().padding(bottom = 14.dp), style = MaterialTheme.typography.bodyLarge) }
                }
            }
        },
    )
}
