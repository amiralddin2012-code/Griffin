package com.xcleaner.app
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.foundation.Image
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xcleaner.app.core.engine.SystemCleanerEngine
import com.xcleaner.app.core.model.AppThemePreset
import com.xcleaner.app.ui.theme.GriffinTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private fun allowed() = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun askAccess() {
        if (Build.VERSION.SDK_INT >= 30) startActivity(Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
        else requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 1)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var theme by remember { mutableStateOf(AppThemePreset.OCEAN_DARK) }
            var result by remember { mutableStateOf("") }
            var busy by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            GriffinTheme(theme) {
                Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name)) }) }) { pad ->
                    Column(Modifier.padding(pad).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Image(painter = painterResource(R.drawable.griffin_logo), contentDescription = "Griffin falcon logo",
                            modifier = Modifier.size(220.dp), contentScale = ContentScale.Fit)
                        Text("Griffin", style = MaterialTheme.typography.headlineLarge)
                        Text("CLEANING APP", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        val st = StatFs(Environment.getExternalStorageDirectory().path)
                        Text(stringResource(R.string.storage_analyzer), style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.align(Alignment.Start))
                        Text(Formatter.formatFileSize(this@MainActivity, st.availableBytes) + " / " +
                            Formatter.formatFileSize(this@MainActivity, st.totalBytes))
                        LinearProgressIndicator(progress = { 1f - st.availableBytes.toFloat() / st.totalBytes },
                            modifier = Modifier.fillMaxWidth())
                        Button(enabled = !busy, onClick = {
                            if (!allowed()) askAccess() else scope.launch {
                                busy = true
                                val items = SystemCleanerEngine().scan(Environment.getExternalStorageDirectory(),
                                    System.currentTimeMillis() - 30L * 86_400_000)
                                result = "${items.size} • " + Formatter.formatFileSize(this@MainActivity, items.sumOf { it.sizeBytes })
                                busy = false
                            }
                        }) { Text(stringResource(R.string.system_cleaner)) }
                        if (busy) CircularProgressIndicator()
                        Text(result)
                        Text(stringResource(R.string.theme_picker))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppThemePreset.entries.forEach { p ->
                                FilterChip(selected = theme == p, onClick = { theme = p },
                                    label = { Text(p.name.substringBefore("_")) }, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}
