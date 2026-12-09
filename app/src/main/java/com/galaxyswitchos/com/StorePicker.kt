package com.galaxyswitchos.com

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun StorePicker(onDismiss: () -> Unit, onPick: (String, String) -> Unit) {
    val context = LocalContext.current
    val apps by produceState<List<Pair<String,String>>?>(null, context) {
        value = withContext(Dispatchers.IO) {
            val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            context.packageManager.queryIntentActivities(query, 0)
                .filter { it.activityInfo.packageName != context.packageName }
                .map { it.activityInfo.packageName to it.loadLabel(context.packageManager).toString() }
                .distinctBy { it.first }.sortedBy { it.second.lowercase() }
        }
    }
    LauncherPrompt(onDismissRequest = onDismiss, title = { Text("Elegir tienda") },
        text = {
            val choices = apps
            when {
                choices == null -> CircularProgressIndicator()
                choices.isEmpty() -> Text("No hay aplicaciones disponibles.")
                else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
                    items(choices, key = { it.first }) { (pkg, label) ->
                        Text(label, Modifier.fillMaxWidth().launcherClickable { onPick(pkg,label) }.padding(12.dp))
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = touchAction(LauncherSound.BACK, onDismiss)) { Text("Cancelar") } })
}
