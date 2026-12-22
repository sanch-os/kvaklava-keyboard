// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: every widget on the phone, what it was allowed and what it remembers
package helium314.keyboard.widgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R

/**
 * The place to look when the question is "what can this widget do on my phone". The same answers as the
 * card in the keyboard, for every widget at once, plus what the card has no room for: the widget's memory
 * and removing it.
 */
@Composable
fun WidgetsSettingsPage() {
    val context = LocalContext.current
    // the answers live in the keyboard's storage, not in this screen: each change bumps this to read them again
    var changes by remember { mutableIntStateOf(0) }
    var deleting by remember { mutableStateOf<KeyboardWidget?>(null) }
    var sending by remember { mutableStateOf<KeyboardWidget?>(null) }
    val widgets = remember(changes) { KeyboardWidget.all(context) }

    var ownName by remember { mutableStateOf(WidgetShare.ownName(context)) }

    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // the name goes only into the copies of widgets the person shares themselves
        OutlinedTextField(
            value = ownName,
            onValueChange = { ownName = it.take(WidgetRules.MAX_AUTHOR); WidgetShare.setOwnName(context, ownName) },
            label = { Text("Твоё имя для виджетов") },
            supportingText = { Text("Им подпишутся виджеты от жабки, которыми ты делишься. Имя остаётся на телефоне.") },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleMedium,
            modifier = Modifier.fillMaxWidth(),
        )
        ModulesSection()
        for (widget in widgets) key(widget.isUser, widget.file) {
            // read here, where a change makes this loop run again: the card below is redrawn because these values differ
            val asked = WidgetAccess.asked(widget)
            val answers = asked.associateWith { WidgetAccess.answer(context, widget, it) == true }
            val remembered = WidgetAccess.memoryCount(context, widget)
            val spent = if (WidgetPermission.AI in asked) WidgetAccess.aiBudget(context, widget) else null
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Text("${widget.icon}  ${widget.title}", style = MaterialTheme.typography.titleLarge)
                    if (widget.about.isNotEmpty()) Text(widget.about, style = MaterialTheme.typography.bodyLarge)
                    Text("Откуда: " + WidgetOrigin.label(WidgetOrigin.of(context, widget)),
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // the author is whatever the file says: nobody checked it
                    if (widget.author.isNotEmpty()) Text("Автор (так написано в файле): " + widget.author +
                        if (widget.version.isNotEmpty()) " · версия " + widget.version else "",
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (asked.isEmpty()) Text(stringResource(R.string.widgets_none_asked), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyLarge)
                    for (permission in asked) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(permission.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(
                            checked = answers[permission] == true,
                            onCheckedChange = { WidgetAccess.setAnswer(context, widget, permission, it); changes++ },
                        )
                    }
                    if (spent != null) Text(stringResource(R.string.widgets_ai_usage, spent.today, WidgetRules.ASKS_PER_DAY, spent.total),
                        Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.bodyLarge)
                    if (remembered > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.widgets_memory, remembered), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        TextButton(onClick = { WidgetAccess.clearMemory(context, widget); WidgetHost.onMemoryCleared(widget); changes++ }) { Text(stringResource(R.string.widgets_memory_clear)) }
                    }
                    if (widget.isUser) TextButton(onClick = { WidgetShare.intent(context, widget)?.let { context.startActivity(it) } }) {
                        Text("Поделиться", style = MaterialTheme.typography.titleMedium)
                    }
                    if (Showcase.canSend(context, widget)) TextButton(onClick = { sending = widget }) {
                        Text("📮 В витрину", style = MaterialTheme.typography.titleMedium)
                    }
                    if (widget.isUser) TextButton(onClick = { deleting = widget }) {
                        Text(stringResource(R.string.widgets_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    sending?.let { widget ->
        AlertDialog(
            onDismissRequest = { sending = null },
            title = { Text(Showcase.question(Showcase.authorShown(context, widget))) },
            confirmButton = {
                TextButton(onClick = {
                    sending = null
                    Showcase.send(context, widget) { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show() }
                }) { Text("Отправить") }
            },
            dismissButton = { TextButton(onClick = { sending = null }) { Text("Не надо") } },
        )
    }

    deleting?.let { widget ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.widgets_delete_confirm, widget.title)) },
            confirmButton = {
                TextButton(onClick = { KeyboardWidget.delete(context, widget); deleting = null; changes++ }) {
                    Text(stringResource(R.string.widgets_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

/**
 * Modules that are not pages: the personal dictionary's shortcuts, the frog's commands and the person's own
 * layouts, each with a way to send it as a file. A file sent back comes in through the same card as a widget.
 */
@Composable
private fun ModulesSection() {
    val context = LocalContext.current
    var changes by remember { mutableIntStateOf(0) }
    val shortcuts = remember(changes) { KvaShortcuts.all(context) }
    val commands = remember(changes) { FrogCommands.all(context) }
    val own = remember(changes) { FrogCommands.own(context).map { it.first.lowercase() }.toSet() }
    val layouts = remember(changes) {
        helium314.keyboard.latin.utils.LayoutUtilsCustom.getLayoutFiles(helium314.keyboard.latin.utils.LayoutType.MAIN, context)
    }
    val offers = remember(changes) { AppOffers.refresh(context); AppOffers.known }
    val allowed = remember(changes) { AppOffers.answers(context).first }
    var newName by remember { mutableStateOf("") }
    var newText by remember { mutableStateOf("") }
    val big = MaterialTheme.typography.bodyLarge

    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("✂️  Сокращения", style = MaterialTheme.typography.titleLarge)
            Text(if (shortcuts.isEmpty()) "Их пока нет. Добавь слово с «быстрой клавишей» в личном словаре: «:клавиша» и пробел вставят слово."
                else "В личном словаре ${shortcuts.size}. «:" + shortcuts.first().first + "» и пробел вставят «" + shortcuts.first().second.take(30) + "».", style = big)
            if (shortcuts.isNotEmpty()) TextButton(onClick = {
                context.startActivity(WidgetShare.textIntent(context, "сокращения.txt", KvaShortcuts.format(shortcuts), "Сокращения"))
            }) { Text("Поделиться сокращениями", style = MaterialTheme.typography.titleMedium) }

            Text("🐸  Команды жабки", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleLarge)
            Text("Скажи жабке название, например «сделай как пират».", style = big)
            for ((name, text) in commands) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("«$name»", style = MaterialTheme.typography.titleMedium)
                    Text(text, style = big, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (name.lowercase() in own) TextButton(onClick = { FrogCommands.remove(context, name); changes++ }) {
                    Text(stringResource(R.string.widgets_delete), color = MaterialTheme.colorScheme.error)
                }
            }
            OutlinedTextField(value = newName, onValueChange = { newName = it.take(40) }, label = { Text("Название новой команды") },
                singleLine = true, textStyle = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = newText, onValueChange = { newText = it.take(300) }, label = { Text("Что жабке сделать") },
                textStyle = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
            TextButton(enabled = newName.isNotBlank() && newText.isNotBlank() && '=' !in newName, onClick = {
                FrogCommands.add(context, listOf(newName.trim() to newText.trim().replace('\n', ' ')))
                newName = ""; newText = ""; changes++
            }) { Text("Добавить команду", style = MaterialTheme.typography.titleMedium) }
            if (own.isNotEmpty()) TextButton(onClick = {
                context.startActivity(WidgetShare.textIntent(context, "команды_жабки.txt", FrogCommands.format(FrogCommands.own(context)), "Команды жабки"))
            }) { Text("Поделиться своими командами", style = MaterialTheme.typography.titleMedium) }

            if (layouts.isNotEmpty()) {
                Text("⌨️  Свои раскладки", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleLarge)
                for (file in layouts) Row(verticalAlignment = Alignment.CenterVertically) {
                    val name = helium314.keyboard.latin.utils.LayoutUtilsCustom.getDisplayName(file.name)
                    Text(name, Modifier.weight(1f), style = big)
                    TextButton(onClick = {
                        context.startActivity(WidgetShare.textIntent(context, WidgetShare.fileName(name).removeSuffix(".html") + ".txt",
                            ModuleFile.shareLayout(name, file.readText()), "Раскладка «$name»"))
                    }) { Text("Поделиться", style = MaterialTheme.typography.titleMedium) }
                }
            }

            Text("📲  Кнопки от приложений", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleLarge)
            if (offers.isEmpty()) Text("Приложения могут дать клавиатуре свою кнопку, например «Вставить заметку». Сейчас таких нет.", style = big)
            else Text("Включённая кнопка стоит в меню «+». Приложение ничего не получает от клавиатуры, только отдаёт текст.", style = big)
            for (offer in offers) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(offer.label, style = MaterialTheme.typography.titleMedium)
                    Text(offer.appName, style = big, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = offer.key in allowed, onCheckedChange = { on ->
                    if (on) AppOffers.allow(context, offer.key) else AppOffers.refuse(context, offer.key)
                    changes++
                })
            }
        }
    }
}
