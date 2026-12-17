package com.veritas.reader

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.veritas.reader.VernAlertDialog as AlertDialog
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.screens.menuString

fun isBatteryOptimizationIgnored(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager ?: return false
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

/** Opens a reversible settings screen, even when the exemption is already enabled. */
fun openAppBatterySettings(context: Context) {
    val packageUri = Uri.fromParts("package", context.packageName, null)
    val routes = listOf(
        // Android Settings' app-specific battery detail action; OEMs may not expose it.
        Intent("android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL").setData(packageUri)
            .putExtra(Intent.EXTRA_PACKAGE_NAME, context.packageName),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(packageUri),
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    )
    for (intent in routes) {
        if (runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)) return
    }
    android.widget.Toast.makeText(context, com.veritas.reader.AppText.get(context, com.veritas.reader.R.string.toast_battery_settings), android.widget.Toast.LENGTH_LONG).show()
}

fun requestIgnoreBatteryOptimizations(context: Context) {
    if (!isBatteryOptimizationIgnored(context)) {
        val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Try the intent directly: package visibility can hide a valid system handler from queries.
        if (runCatching { context.startActivity(request); true }.getOrDefault(false)) return
    }
    openAppBatterySettings(context)
}

@Composable
fun rememberBatteryOptimizationIgnored(): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var ignored by androidx.compose.runtime.remember(context) { androidx.compose.runtime.mutableStateOf(isBatteryOptimizationIgnored(context)) }
    androidx.compose.runtime.DisposableEffect(lifecycle, context) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) ignored = isBatteryOptimizationIgnored(context)
        }
        lifecycle.addObserver(observer)
        ignored = isBatteryOptimizationIgnored(context)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return ignored
}

@Composable
fun UnrestrictedBatteryDialog(
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    onNeverAskAgain: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    AlertDialog(onDismissRequest = onDismiss) {
        Surface(modifier = modifier, shape = VeritasPackStyle.cardShape()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(menuString(R.string.ui_unrestricted_battery_playback), style = MaterialTheme.typography.titleLarge)
                Text(menuString(R.string.ui_android_battery_optimizations_will_pause_or_kill_vern_speech_play), style = MaterialTheme.typography.bodyMedium)
                Text(menuString(R.string.ui_tap_turn_on_unrestricted_and_choose_allow_on_the_prompt_or_select), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = {
                    onOpenSettings()
                    onDismiss()
                }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(menuString(R.string.ui_turn_on_unrestricted)) }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    if (onNeverAskAgain != null) TextButton(onClick = {
                        onNeverAskAgain()
                        onDismiss()
                    }) { Text(menuString(R.string.ui_don_t_ask_again)) }
                    TextButton(onClick = onDismiss) { Text(menuString(R.string.ui_not_now)) }
                }
            }
        }
    }
}
