package com.xcleaner.app

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import com.xcleaner.app.core.engine.AutomaticCleanup
import com.xcleaner.app.core.engine.ScanMode
import com.xcleaner.app.core.engine.SystemCleanerEngine
import com.xcleaner.app.core.model.AppThemePreset
import com.xcleaner.app.core.model.ScanItem
import com.xcleaner.app.ui.theme.GriffinTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    private var accessGranted by mutableStateOf(false)

    private fun hasStorageAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
            (Build.VERSION.SDK_INT > 28 || checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        accessGranted = hasStorageAccess()
        setContent { GriffinApp() }
    }

    override fun onResume() {
        super.onResume()
        accessGranted = hasStorageAccess()
    }

    private fun requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + packageName)))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
                501
            )
        }
    }

    private fun openExternal(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:pointtech91@gmail.com")))
        }
    }

    private fun donate() {
        // Replace this with the creator's verified donation URL when one is available.
        val donationUrl = ""
        if (donationUrl.isNotBlank()) openExternal(donationUrl)
        else openExternal("mailto:pointtech91@gmail.com?subject=Support%20Griffin%20Donation")
    }

    private fun shareApp() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Griffin — تطبيق مجاني لتنظيف وإدارة الملفات، بدون إعلانات أو مشتريات.")
        }
        startActivity(Intent.createChooser(send, "مشاركة Griffin"))
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun GriffinApp() {
        val prefs = remember { getSharedPreferences("griffin_settings", MODE_PRIVATE) }
        var language by remember { mutableStateOf(prefs.getString("language", "ar") ?: "ar") }
        var theme by remember {
            mutableStateOf(
                runCatching { AppThemePreset.valueOf(prefs.getString("theme", AppThemePreset.OCEAN_DARK.name)!!) }
                    .getOrDefault(AppThemePreset.OCEAN_DARK)
            )
        }
        var showSplash by remember { mutableStateOf(true) }
        var page by remember { mutableIntStateOf(0) }
        var scanning by remember { mutableStateOf(false) }
        var scanMode by remember { mutableStateOf(ScanMode.ALL) }
        var scanItems by remember { mutableStateOf<List<ScanItem>>(emptyList()) }
        var trashItems by remember { mutableStateOf<List<File>>(emptyList()) }
        var selected by remember { mutableStateOf<Set<File>>(emptySet()) }
        var selectedCategory by remember { mutableStateOf("الكل") }
        var message by remember { mutableStateOf("") }
        var showDeleteDialog by remember { mutableStateOf(false) }
        var permanent by remember { mutableStateOf(false) }
        var showLanguageDialog by remember { mutableStateOf(false) }
        var showThemeDialog by remember { mutableStateOf(false) }
        val ar = language == "ar"
        fun t(arabic: String, english: String) = if (ar) arabic else english
        val scope = rememberCoroutineScope()
        val root = remember { Environment.getExternalStorageDirectory() }
        val engine = remember { SystemCleanerEngine() }
        val stats = remember(page, accessGranted) { android.os.StatFs(root.path) }
        val total = stats.totalBytes.coerceAtLeast(1L)
        val used = (total - stats.availableBytes).coerceAtLeast(0L)
        val categories = listOf("الكل", "مؤقت", "غير مهم محتمل", "صور", "فيديو", "صوت وموسيقى", "مستندات", "أرشيفات", "تطبيقات")
        val shown = scanItems.filter { selectedCategory == "الكل" || it.reason == selectedCategory }

        LaunchedEffect(Unit) {
            delay(1400)
            showSplash = false
            if (!hasStorageAccess()) requestStorageAccess()
        }

        GriffinTheme(theme) {
            if (showSplash) {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.surface))
                    ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Image(painterResource(R.drawable.griffin_logo), null, Modifier.size(132.dp))
                        Text("Griffin", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                        Text(
                            t("دعمك يساعدنا على إبقائه مجانياً وبدون إعلانات أو خيارات شراء", "Your support helps keep Griffin free, ad-free and without in-app purchases"),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(t("صُنع هذا التطبيق بحب ♥️", "This app was made with love ♥️"))
                        Text("جميع الحقوق محفوظة للمطور ©pointtech", style = MaterialTheme.typography.bodySmall)
                        Text("pointtech91@gmail.com", style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = { donate() }, modifier = Modifier.fillMaxWidth()) {
                            Text(t("تبرع لنا ❤️", "Support us ❤️"))
                        }
                        TextButton(onClick = { showSplash = false; if (!hasStorageAccess()) requestStorageAccess() }) {
                            Text(t("متابعة إلى التطبيق", "Continue to Griffin"))
                        }
                    }
                }
            } else {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = {
                                Column {
                                    Text("Griffin", fontWeight = FontWeight.Bold)
                                    Text(t("منظف وإدارة الملفات", "Cleaner & file manager"), style = MaterialTheme.typography.labelSmall)
                                }
                            },
                            actions = { TextButton(onClick = { page = 2 }) { Text(t("الإعدادات", "Settings")) } }
                        )
                    },
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(page == 0, { page = 0 }, { Text("⌂") }, label = { Text(t("الرئيسية", "Home")) })
                            NavigationBarItem(page == 1, {
                                page = 1
                                scope.launch { trashItems = engine.listTrash(root) }
                            }, { Text("▦") }, label = { Text(t("النتائج", "Results")) })
                            NavigationBarItem(page == 2, { page = 2 }, { Text("⚙") }, label = { Text(t("الإعدادات", "Settings")) })
                        }
                    }
                ) { padding ->
                    when (page) {
                        0 -> LazyColumn(
                            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item {
                                Card(
                                    Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(24.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                                ) {
                                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(t("مساحة جهازك", "Your device storage"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                        Text(t("المستخدم: ", "Used: ") + Formatter.formatFileSize(this@MainActivity, used))
                                        Text(t("المتاح: ", "Available: ") + Formatter.formatFileSize(this@MainActivity, stats.availableBytes))
                                        LinearProgressIndicator(
                                            progress = { (used.toFloat() / total).coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                            item {
                                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(t("البحث والاكتشاف الذكي", "Smart search & discovery"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                        Text(t("افحص الملفات وصنّفها قبل اتخاذ قرار الحذف. لن يحذف Griffin ملفاتك تلقائياً.", "Scan and classify files before deleting. Griffin never removes your files automatically."))
                                        val modes = listOf(
                                            ScanMode.ALL to t("شامل", "All"),
                                            ScanMode.TEMP to t("مؤقتة", "Temporary"),
                                            ScanMode.UNIMPORTANT to t("غير مهمة", "Junk candidates"),
                                            ScanMode.MEDIA to t("وسائط", "Media"),
                                            ScanMode.DOCUMENTS to t("مستندات", "Documents"),
                                            ScanMode.INSTALLERS to "APK",
                                            ScanMode.LARGE to t("كبيرة", "Large"),
                                            ScanMode.OLD to t("قديمة", "Old"),
                                            ScanMode.EMPTY to t("فارغة", "Empty"),
                                            ScanMode.CHAT_APPS to t("واتساب/تلجرام", "WhatsApp/Telegram"),
                                            ScanMode.RISKY to t("مؤشرات خطورة", "Risk indicators")
                                        )
                                        modes.chunked(3).forEach { group ->
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                group.forEach { pair ->
                                                    FilterChip(
                                                        selected = scanMode == pair.first,
                                                        onClick = { scanMode = pair.first },
                                                        label = { Text(pair.second) },
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                                repeat(3 - group.size) { Spacer(Modifier.weight(1f)) }
                                            }
                                        }
                                        Button(
                                            enabled = !scanning,
                                            onClick = {
                                                if (!accessGranted) requestStorageAccess()
                                                else scope.launch {
                                                    scanning = true
                                                    message = ""
                                                    selected = emptySet()
                                                    try {
                                                        scanItems = engine.scan(root, mode = scanMode)
                                                        message = t("اكتمل الفحص: ", "Scan complete: ") + scanItems.size + t(" نتيجة.", " results.")
                                                        page = 1
                                                    } catch (e: Exception) {
                                                        message = t("تعذر الفحص: ", "Scan failed: ") + (e.localizedMessage ?: "Unknown error")
                                                    } finally {
                                                        scanning = false
                                                    }
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) { Text(if (scanning) t("جارٍ البحث والفحص…", "Scanning…") else t("ابدأ البحث والفحص", "Start scan")) }
                                        if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
                                        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall)
                                        if (!accessGranted) OutlinedButton(onClick = { requestStorageAccess() }, modifier = Modifier.fillMaxWidth()) {
                                            Text(t("منح صلاحية الوصول للملفات", "Grant file access"))
                                        }
                                    }
                                }
                            }
                            item {
                                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(t("Griffin مجاني دائماً", "Griffin stays free"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text(t("بدون إعلانات، وبدون اشتراكات أو مشتريات داخل التطبيق. دعمك اختياري ويساعد في التطوير.", "No ads, subscriptions or in-app purchases. Donations are optional and help development."))
                                        Button(onClick = { donate() }, modifier = Modifier.fillMaxWidth()) { Text(t("تبرع لنا ❤️", "Donate ❤️")) }
                                    }
                                }
                            }
                            item {
                                OutlinedButton(
                                    onClick = { page = 1; scope.launch { trashItems = engine.listTrash(root) } },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(t("فتح سلة محذوفات Griffin", "Open Griffin Trash")) }
                            }
                        }

                        1 -> LazyColumn(
                            Modifier.fillMaxSize().padding(padding).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item { Text(t("نتائج البحث والاكتشاف", "Search & discovery results"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
                            categories.chunked(3).forEach { group ->
                                item {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        group.forEach { category ->
                                            val label = if (ar) category else when (category) {
                                                "الكل" -> "All"
                                                "مؤقت" -> "Temporary"
                                                "غير مهم محتمل" -> "Possible junk"
                                                "صور" -> "Images"
                                                "فيديو" -> "Videos"
                                                "صوت وموسيقى" -> "Audio"
                                                "مستندات" -> "Documents"
                                                "أرشيفات" -> "Archives"
                                                else -> "Apps"
                                            }
                                            FilterChip(
                                                selectedCategory == category,
                                                { selectedCategory = category },
                                                label = { Text(label) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        repeat(3 - group.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                            item { Text(t("النتائج: ", "Results: ") + shown.size, style = MaterialTheme.typography.titleMedium) }
                            items(shown.take(3000), key = { it.file.absolutePath }) { item ->
                                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(selected.contains(item.file), { checked ->
                                            selected = if (checked) selected + item.file else selected - item.file
                                        })
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            MediaThumbnail(item.file)
                                            Text(item.file.name, maxLines = 1, fontWeight = FontWeight.SemiBold)
                                            Text(item.reason + " • " + Formatter.formatFileSize(this@MainActivity, item.sizeBytes), style = MaterialTheme.typography.labelSmall)
                                            Text(item.file.parent ?: "", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                            item {
                                Button(
                                    enabled = selected.isNotEmpty(),
                                    onClick = { permanent = false; showDeleteDialog = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(t("نقل المحدد إلى السلة (", "Move selected to Trash (") + selected.size + ")") }
                                OutlinedButton(
                                    enabled = selected.isNotEmpty(),
                                    onClick = { permanent = true; showDeleteDialog = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(t("حذف نهائي للمحدد", "Permanently delete selected")) }
                            }
                            item { Divider(); Text(t("سلة Griffin", "Griffin Trash"), style = MaterialTheme.typography.titleLarge) }
                            if (trashItems.isEmpty()) item { Text(t("السلة فارغة", "Trash is empty")) }
                            items(trashItems, key = { it.absolutePath }) { file ->
                                ListItem(
                                    headlineContent = { Text(file.name.substringAfter("_", file.name), maxLines = 1) },
                                    supportingContent = { Text(Formatter.formatFileSize(this@MainActivity, file.length())) },
                                    trailingContent = {
                                        Row {
                                            TextButton(onClick = {
                                                scope.launch {
                                                    if (engine.restoreFromTrash(root, file)) trashItems = engine.listTrash(root)
                                                }
                                            }) { Text(t("استعادة", "Restore")) }
                                            TextButton(onClick = {
                                                scope.launch {
                                                    engine.deletePermanently(file)
                                                    trashItems = engine.listTrash(root)
                                                }
                                            }) { Text(t("نهائي", "Delete")) }
                                        }
                                    }
                                )
                            }
                        }

                        else -> LazyColumn(
                            Modifier.fillMaxSize().padding(padding).padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item { Text(t("الإعدادات", "Settings"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
                            item {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(onClick = { showLanguageDialog = true }, modifier = Modifier.weight(1f)) {
                                        Text(t("🌐 اللغة", "🌐 Language"))
                                    }
                                    OutlinedButton(onClick = { showThemeDialog = true }, modifier = Modifier.weight(1f)) {
                                        Text(t("🎨 الثيمات", "🎨 Themes"))
                                    }
                                }
                            }
                            item { Text(if (accessGranted) t("صلاحية الوصول للملفات: مفعّلة", "File access: granted") else t("صلاحية الوصول للملفات: غير مفعّلة", "File access: not granted")) }
                            item { Button(onClick = { requestStorageAccess() }, modifier = Modifier.fillMaxWidth()) { Text(t("إدارة صلاحيات الوصول", "Manage access permissions")) } }
                            item { Text(t("صلاحية بيانات الاستخدام اختيارية وتُمنح من إعدادات أندرويد. لا يستطيع التطبيق الحصول على صلاحيات مدير مطلقة.", "Usage access is optional and must be granted in Android Settings. Ordinary apps cannot obtain unrestricted administrator privileges."), style = MaterialTheme.typography.bodySmall) }
                            item { OutlinedButton(onClick = { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }, modifier = Modifier.fillMaxWidth()) { Text(t("فتح صلاحية بيانات الاستخدام", "Open usage access settings")) } }
                            item { Divider(); Text(t("التنظيف المجدول", "Scheduled cleaning"), style = MaterialTheme.typography.titleLarge) }
                            item { Text(t("يحذف التنظيف المجدول الملفات المؤقتة القديمة التي يمكن الوصول إليها فقط. لا يحذف الصور أو الفيديوهات أو بيانات التطبيقات الخاصة تلقائياً.", "Scheduled cleaning only removes old temporary files it can access. It never automatically deletes media or private app data."), style = MaterialTheme.typography.bodySmall) }
                            item {
                                Button(onClick = {
                                    TimePickerDialog(
                                        this@MainActivity,
                                        { _, hour, minute ->
                                            AutomaticCleanup.schedule(this@MainActivity, hour, minute)
                                            message = t("تم ضبط التنظيف اليومي على ", "Daily cleanup set for ") + "%02d:%02d".format(hour, minute)
                                        },
                                        3, 0, true
                                    ).show()
                                }, modifier = Modifier.fillMaxWidth()) { Text(t("تحديد وقت التنظيف اليومي", "Set daily cleanup time")) }
                            }
                            item { OutlinedButton(onClick = { AutomaticCleanup.cancel(this@MainActivity); message = t("تم إلغاء الجدولة", "Schedule cancelled") }, modifier = Modifier.fillMaxWidth()) { Text(t("إلغاء التنظيف المجدول", "Cancel scheduled cleaning")) } }
                            item { Text(message) }
                            item { Divider(); Text(t("إدارة التطبيقات", "App management"), style = MaterialTheme.typography.titleLarge) }
                            item { Text(t("لا يسمح Android بمسح بيانات التطبيقات الأخرى بصمت. يمكنك فتح صفحة معلومات التطبيق وإدارة التخزين يدوياً.", "Android does not allow silently clearing another app's data. Open its app info page to manage storage manually."), style = MaterialTheme.typography.bodySmall) }
                            item { OutlinedButton(onClick = { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:com.whatsapp"))) }, modifier = Modifier.fillMaxWidth()) { Text(t("إدارة مساحة WhatsApp", "Manage WhatsApp storage")) } }
                            item { OutlinedButton(onClick = { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:org.telegram.messenger"))) }, modifier = Modifier.fillMaxWidth()) { Text(t("إدارة مساحة Telegram", "Manage Telegram storage")) } }
                            item { OutlinedButton(onClick = { startActivity(Intent(Settings.ACTION_APPLICATION_SETTINGS)) }, modifier = Modifier.fillMaxWidth()) { Text(t("عرض جميع التطبيقات", "View all apps")) } }
                            item { Divider(); Text(t("حول Griffin", "About Griffin"), style = MaterialTheme.typography.titleLarge) }
                            item { Text(t("دعمك يساعدنا على إبقاء التطبيق مجانياً وبدون إعلانات أو خيارات شراء.", "Your support helps keep the app free, ad-free and without in-app purchases.")) }
                            item { Text(t("صُنع هذا التطبيق بحب ♥️", "Made with love ♥️")) }
                            item { Text("جميع الحقوق محفوظة للمطور ©pointtech") }
                            item { Text("pointtech91@gmail.com") }
                            item { Button(onClick = { donate() }, modifier = Modifier.fillMaxWidth()) { Text(t("تبرع لنا ❤️", "Donate ❤️")) } }
                            item { OutlinedButton(onClick = { shareApp() }, modifier = Modifier.fillMaxWidth()) { Text(t("مشاركة التطبيق", "Share app")) } }
                            item { OutlinedButton(onClick = { openExternal("mailto:pointtech91@gmail.com?subject=Griffin%20Support") }, modifier = Modifier.fillMaxWidth()) { Text(t("اتصل بنا", "Contact us")) } }
                        }
                    }
                }
            }

            if (showLanguageDialog) {
                AlertDialog(
                    onDismissRequest = { showLanguageDialog = false },
                    title = { Text(t("اختر اللغة", "Choose language")) },
                    text = {
                        Column {
                            TextButton(onClick = {
                                language = "ar"
                                prefs.edit().putString("language", "ar").apply()
                                showLanguageDialog = false
                            }) { Text("العربية") }
                            TextButton(onClick = {
                                language = "en"
                                prefs.edit().putString("language", "en").apply()
                                showLanguageDialog = false
                            }) { Text("English") }
                        }
                    },
                    confirmButton = { TextButton(onClick = { showLanguageDialog = false }) { Text(t("إغلاق", "Close")) } }
                )
            }

            if (showThemeDialog) {
                AlertDialog(
                    onDismissRequest = { showThemeDialog = false },
                    title = { Text(t("اختر المظهر", "Choose appearance")) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AppThemePreset.entries.forEach { preset ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(selected = theme == preset, onClick = {
                                        theme = preset
                                        prefs.edit().putString("theme", preset.name).apply()
                                    })
                                    Text(when (preset) {
                                        AppThemePreset.EMERALD_LIGHT -> t("أخضر فاتح", "Emerald light")
                                        AppThemePreset.OCEAN_DARK -> t("أزرق داكن", "Ocean dark")
                                        AppThemePreset.AMBER_WARM -> t("كهرماني دافئ", "Amber warm")
                                        AppThemePreset.CRIMSON_CONTRAST -> t("أحمر متباين", "Crimson contrast")
                                    })
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { showThemeDialog = false }) { Text(t("تم", "Done")) } }
                )
            }

            if (showDeleteDialog) {
                AlertDialog(
                    onDismissRequest = { showDeleteDialog = false },
                    title = { Text(if (permanent) t("تأكيد الحذف النهائي", "Confirm permanent deletion") else t("نقل إلى السلة", "Move to Trash")) },
                    text = {
                        Text(
                            if (permanent) t("سيتم حذف ", "Permanently delete ") + selected.size + t(" ملفاً نهائياً ولا يمكن استعادتها.", " files. This cannot be undone.")
                            else t("سيتم نقل ", "Move ") + selected.size + t(" ملفاً إلى سلة Griffin ويمكن استعادتها.", " files to Griffin Trash for restoration.")
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            showDeleteDialog = false
                            scope.launch {
                                val targets = selected.toList()
                                val done = if (permanent) targets.count { engine.deletePermanently(it) } else targets.count { engine.moveToTrash(root, it) }
                                scanItems = scanItems.filterNot { selected.contains(it.file) }
                                selected = emptySet()
                                trashItems = engine.listTrash(root)
                                message = t("تم تنفيذ العملية على ", "Operation completed for ") + done + t(" ملفاً.", " files.")
                            }
                        }) { Text(t("تأكيد", "Confirm")) }
                    },
                    dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text(t("إلغاء", "Cancel")) } }
                )
            }
        }
    }
}
