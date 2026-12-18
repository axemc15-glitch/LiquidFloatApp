package com.liquidfloat.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent1, secondary = Accent2, surface = Color.Transparent)) {
                Box(Modifier.fillMaxSize()) {
                    GlassBackdrop()
                    Home()
                }
            }
        }
    }
}

@Composable
private fun Home() {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(900); tick++ } }

    val overlayOk = remember(tick) { Settings.canDrawOverlays(ctx) }
    val shizuku = remember(tick) { Shell.state(ctx) }
    val active = remember(tick) { FloatService.running }

    var selected by remember { mutableStateOf(Prefs.apps(ctx)) }
    var all by remember { mutableStateOf<List<AppItem>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var sizePct by remember { mutableFloatStateOf(Prefs.sizePct(ctx).toFloat()) }
    var orbDp by remember { mutableFloatStateOf(Prefs.orbDp(ctx).toFloat()) }
    var orbAlpha by remember { mutableFloatStateOf(Prefs.orbAlpha(ctx)) }

    LaunchedEffect(Unit) {
        all = withContext(Dispatchers.Default) {
            AppRepo.launchable(ctx).also { l -> l.forEach { AppRepo.icon(ctx, it.pkg) } }
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    fun toggleService() {
        val i = Intent(ctx, FloatService::class.java)
        if (FloatService.running) ctx.stopService(i)
        else {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != 0
            ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            ContextCompat.startForegroundService(ctx, i)
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(18.dp, 12.dp, 18.dp, 40.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Liquid Float", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text("Jalankan aplikasi apa pun dalam jendela melayang.", color = Color.White.copy(0.65f), fontSize = 14.sp)
        }

        // tombol utama
        item {
            Box(
                Modifier.fillMaxWidth().height(84.dp)
                    .glass(RoundedCornerShape(30.dp), 1.4f)
                    .background(Brush.horizontalGradient(if (active) listOf(Accent3.copy(0.35f), Accent2.copy(0.3f)) else listOf(Accent1.copy(0.35f), Accent2.copy(0.3f))))
                    .clickable(enabled = overlayOk) { toggleService() },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (active) Icons.Rounded.PowerSettingsNew else Icons.Rounded.BubbleChart, null, tint = Color.White, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (!overlayOk) "Beri izin overlay dulu" else if (active) "Matikan bubble" else "Aktifkan bubble",
                        color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // setup
        item {
            GlassCard {
                Text("Persiapan", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Step("Tampil di atas aplikasi lain", overlayOk, if (overlayOk) null else "Izinkan") {
                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                }
                val (txt, btn) = when (shizuku) {
                    ShizukuState.NOT_INSTALLED -> "Shizuku belum terpasang" to "Pasang"
                    ShizukuState.NOT_RUNNING -> "Shizuku belum dijalankan" to "Buka"
                    ShizukuState.NEED_PERMISSION -> "Shizuku butuh izin" to "Izinkan"
                    ShizukuState.READY -> "Shizuku siap (kontrol penuh)" to null
                }
                Step(txt, shizuku == ShizukuState.READY, btn) {
                    when (shizuku) {
                        ShizukuState.NOT_INSTALLED -> ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")))
                        ShizukuState.NOT_RUNNING -> ctx.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let { ctx.startActivity(it) }
                        ShizukuState.NEED_PERMISSION -> Shell.requestPermission()
                        else -> {}
                    }
                }
                if (shizuku == ShizukuState.READY) {
                    var done by remember { mutableStateOf(false) }
                    Step("Aktifkan mode freeform (sekali saja)", done, "Aktifkan") {
                        Thread { Shell.enableFreeform() }.start(); done = true
                    }
                }
                Text(
                    "Tanpa Shizuku, aplikasi tetap bisa dicoba dibuka melayang jika Opsi Pengembang → \"Aktifkan jendela freeform\" dan \"Paksa aktivitas dapat diubah ukurannya\" menyala, tapi tanpa bar kontrol.",
                    color = Color.White.copy(0.5f), fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 8.dp)
                )
            }
        }

        // tampilan
        item {
            GlassCard {
                Text("Tampilan", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                LabeledSlider("Ukuran jendela ${sizePct.toInt()}%", sizePct, 40f..95f) { sizePct = it; Prefs.setSizePct(ctx, it.toInt()) }
                LabeledSlider("Ukuran bubble ${orbDp.toInt()}dp", orbDp, 40f..80f) { orbDp = it; Prefs.setOrbDp(ctx, it.toInt()) }
                LabeledSlider("Transparansi bubble ${(orbAlpha * 100).toInt()}%", orbAlpha, 0.3f..1f) { orbAlpha = it; Prefs.setOrbAlpha(ctx, it) }
                Text("Ukuran bubble berlaku setelah bubble dimatikan lalu diaktifkan lagi.", color = Color.White.copy(0.45f), fontSize = 11.sp)
            }
        }

        // pilih aplikasi
        item {
            Text("Aplikasi di bubble (${selected.size})", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.8f).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, null, tint = Color.White.copy(0.7f), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Box {
                    if (query.isEmpty()) Text("Cari aplikasi…", color = Color.White.copy(0.45f), fontSize = 15.sp)
                    BasicTextField(query, { query = it }, singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = SolidColor(Accent1))
                }
            }
        }
        items(all.filter { it.label.contains(query, true) }, key = { it.pkg }) { a ->
            val on = a.pkg in selected
            Row(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp), if (on) 1.5f else 0.7f)
                    .clickable {
                        selected = if (on) selected - a.pkg else selected + a.pkg
                        Prefs.setApps(ctx, selected)
                    }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppRepo.icon(ctx, a.pkg)?.let { Image(it, null, Modifier.size(40.dp)) }
                Spacer(Modifier.width(14.dp))
                Text(a.label, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (on) Icon(Icons.Rounded.CheckCircle, null, tint = Accent1) else Icon(Icons.Rounded.RadioButtonUnchecked, null, tint = Color.White.copy(0.4f))
            }
        }
    }
}

@Composable
private fun GlassCard(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp)).padding(18.dp), content = content)
}

@Composable
private fun Step(text: String, ok: Boolean, button: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline, null,
            tint = if (ok) Color(0xFF7CFFB2) else Accent3, modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(text, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
        if (button != null) Box(
            Modifier.clip(RoundedCornerShape(50)).glass(RoundedCornerShape(50), 1.4f).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp)
        ) { Text(button, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
    }
}

@Composable
private fun LabeledSlider(label: String, v: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Text(label, color = Color.White.copy(0.8f), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
    Slider(
        v, onChange, valueRange = range,
        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Accent1, inactiveTrackColor = Color.White.copy(0.2f))
    )
}
