package com.liquidfloat.app

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

class FloatService : Service() {

    companion object {
        const val ACTION_STOP = "stop"
        @Volatile var running = false
    }

    private lateinit var wm: WindowManager
    private lateinit var owner: OverlayOwner
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()

    private var orb: View? = null
    private lateinit var orbLp: WindowManager.LayoutParams
    private var switcher: View? = null

    private val wins = mutableStateListOf<FloatWin>()
    private val bars = HashMap<FloatWin, Pair<View, WindowManager.LayoutParams>>()
    private val grips = HashMap<FloatWin, Pair<View, WindowManager.LayoutParams>>()
    private val pending = AtomicReference<Pair<FloatWin, Rect>?>(null)

    private val barH get() = dp(40)
    private val gripSize get() = dp(34)

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        owner = OverlayOwner()
        startAsForeground()
        addOrb()
        main.postDelayed(monitor, 2500)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        main.removeCallbacksAndMessages(null)
        dismissSwitcher()
        wins.toList().forEach { removeOverlays(it) }
        orb?.let { runCatching { wm.removeView(it) } }
        owner.destroy()
        super.onDestroy()
    }

    // ───────────── notification ─────────────
    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("lf", "Liquid Float", NotificationManager.IMPORTANCE_MIN))
        val stop = PendingIntent.getService(
            this, 0, Intent(this, FloatService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = NotificationCompat.Builder(this, "lf")
            .setSmallIcon(android.R.drawable.ic_menu_more)
            .setContentTitle("Liquid Float aktif")
            .setContentText("Ketuk bubble untuk membuka aplikasi melayang")
            .setContentIntent(open)
            .addAction(0, "Matikan", stop)
            .setOngoing(true).build()
        ServiceCompat.startForeground(
            this, 1, n,
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        )
    }

    private fun lp(w: Int, h: Int, focusable: Boolean = false) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            (if (focusable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE),
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    // ───────────── orb / bubble ─────────────
    private fun addOrb() {
        val sizeDp = Prefs.orbDp(this)
        val a = Prefs.orbAlpha(this)
        val px = dp(sizeDp + 20)
        orbLp = lp(px, px).apply { x = 0; y = resources.displayMetrics.heightPixels / 3 }
        val v = owner.compose(this) {
            Orb(
                sizeDp = sizeDp, alpha = a, count = wins.size,
                onTap = { toggleSwitcher() },
                onDrag = { dx, dy ->
                    orbLp.x += dx; orbLp.y += dy
                    runCatching { wm.updateViewLayout(orb, orbLp) }
                },
                onDragEnd = { snapOrb() }
            )
        }
        orb = v
        wm.addView(v, orbLp)
    }

    private fun snapOrb() {
        val sw = resources.displayMetrics.widthPixels
        val target = if (orbLp.x + orbLp.width / 2 < sw / 2) -dp(6) else sw - orbLp.width + dp(6)
        ValueAnimator.ofInt(orbLp.x, target).apply {
            duration = 260
            interpolator = android.view.animation.OvershootInterpolator(0.8f)
            addUpdateListener { orbLp.x = it.animatedValue as Int; runCatching { wm.updateViewLayout(orb, orbLp) } }
            start()
        }
    }

    // ───────────── app switcher (layar penuh, blur latar) ─────────────
    private fun toggleSwitcher() { if (switcher == null) showSwitcher() else dismissSwitcher() }

    private fun showSwitcher() {
        val p = lp(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, focusable = true).apply {
            flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            if (Build.VERSION.SDK_INT >= 31) blurBehindRadius = 70
        }
        val v = owner.compose(this) {
            Switcher(
                apps = Prefs.apps(this).map { AppItem(it, AppRepo.label(this, it)) },
                running = wins,
                onLaunch = { pkg -> dismissSwitcher(); launchApp(pkg) },
                onClose = { w -> closeWin(w) },
                onAdd = {
                    dismissSwitcher()
                    startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                },
                onDismiss = { dismissSwitcher() }
            )
        }
        switcher = v
        wm.addView(v, p)
    }

    private fun dismissSwitcher() {
        switcher?.let { runCatching { wm.removeView(it) } }
        switcher = null
    }

    // ───────────── launch / window management ─────────────
    private fun launchApp(pkg: String) {
        val existing = wins.firstOrNull { it.pkg == pkg }
        io.execute {
            if (existing != null) { Launcher.focus(this, pkg); return@execute }
            val rect = Launcher.defaultRect(this, Prefs.sizePct(this), wins.size)
            val id = Launcher.start(this, pkg, rect)
            if (id > 0) main.post {
                val w = FloatWin(pkg, AppRepo.label(this, pkg), id, rect)
                wins.add(w)
                addOverlays(w)
            }
        }
    }

    private fun closeWin(w: FloatWin) {
        removeOverlays(w)
        wins.remove(w)
        io.execute { Launcher.close(w.pkg) }
    }

    private fun pushBounds(w: FloatWin) {
        pending.set(w to Rect(w.rect))
        io.execute {
            val p = pending.getAndSet(null) ?: return@execute
            Launcher.resize(p.first.taskId, p.second)
        }
    }

    private fun layoutOverlays(w: FloatWin) {
        bars[w]?.let { (v, p) ->
            p.x = w.rect.left; p.y = (w.rect.top - barH).coerceAtLeast(0); p.width = w.rect.width()
            runCatching { wm.updateViewLayout(v, p) }
        }
        grips[w]?.let { (v, p) ->
            p.x = w.rect.right - gripSize / 2; p.y = w.rect.bottom - gripSize / 2
            runCatching { wm.updateViewLayout(v, p) }
        }
    }

    private fun setRect(w: FloatWin, l: Int, t: Int, r: Int, b: Int) {
        w.rect.set(l, t, r, b)
        layoutOverlays(w); pushBounds(w)
    }

    private fun addOverlays(w: FloatWin) {
        val dm = resources.displayMetrics
        val minW = dp(220); val minH = dp(260)

        val barLp = lp(w.rect.width(), barH).apply { x = w.rect.left; y = (w.rect.top - barH).coerceAtLeast(0) }
        val bar = owner.compose(this) {
            TitleBar(
                w = w,
                onMove = { dx, dy ->
                    val nl = (w.rect.left + dx).coerceIn(-w.rect.width() + dp(80), dm.widthPixels - dp(80))
                    val nt = (w.rect.top + dy).coerceIn(barH, dm.heightPixels - dp(80))
                    setRect(w, nl, nt, nl + w.rect.width(), nt + w.rect.height())
                },
                onScale = { f ->
                    val cx = w.rect.centerX(); val cy = w.rect.centerY()
                    val nw = (w.rect.width() * f).toInt().coerceIn(minW, dm.widthPixels)
                    val nh = (w.rect.height() * f).toInt().coerceIn(minH, dm.heightPixels)
                    setRect(w, cx - nw / 2, (cy - nh / 2).coerceAtLeast(barH), cx + nw / 2, (cy - nh / 2).coerceAtLeast(barH) + nh)
                },
                onSnap = { left ->
                    val half = dm.widthPixels / 2
                    setRect(w, if (left) 0 else half, barH + dp(24), if (left) half else dm.widthPixels, dm.heightPixels - dp(40))
                },
                onClose = { closeWin(w) }
            )
        }
        wm.addView(bar, barLp); bars[w] = bar to barLp

        val gLp = lp(gripSize, gripSize).apply { x = w.rect.right - gripSize / 2; y = w.rect.bottom - gripSize / 2 }
        val grip = owner.compose(this) {
            Box(
                Modifier.size(34.dp).glass(CircleShape, 1.4f).pointerInput(Unit) {
                    detectDragGestures { c, d ->
                        c.consume()
                        val nr = (w.rect.right + d.x.toInt()).coerceIn(w.rect.left + minW, dm.widthPixels)
                        val nb = (w.rect.bottom + d.y.toInt()).coerceIn(w.rect.top + minH, dm.heightPixels)
                        setRect(w, w.rect.left, w.rect.top, nr, nb)
                    }
                },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.OpenInFull, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
        }
        wm.addView(grip, gLp); grips[w] = grip to gLp
    }

    private fun removeOverlays(w: FloatWin) {
        bars.remove(w)?.let { runCatching { wm.removeView(it.first) } }
        grips.remove(w)?.let { runCatching { wm.removeView(it.first) } }
    }

    /** Cek berkala: hapus overlay jika task sudah ditutup, sembunyikan jika task tidak terlihat. */
    private val monitor: Runnable = object : Runnable {
        override fun run() {
            if (wins.isNotEmpty() && Shell.ready(this@FloatService)) {
                io.execute {
                    val dump = Shell.run("dumpsys activity activities")
                    main.post {
                        wins.toList().forEach { w ->
                            val r = Launcher.parse(dump, w.pkg)
                            if (r == null) { removeOverlays(w); wins.remove(w) }
                            else {
                                w.taskId = r.first
                                val vis = if (r.second) View.VISIBLE else View.GONE
                                bars[w]?.first?.visibility = vis
                                grips[w]?.first?.visibility = vis
                            }
                        }
                    }
                }
            }
            main.postDelayed(this, 2500)
        }
    }
}

// ═════════════════════════ Compose UI untuk overlay ═════════════════════════

@Composable
private fun Orb(
    sizeDp: Int, alpha: Float, count: Int,
    onTap: () -> Unit, onDrag: (Int, Int) -> Unit, onDragEnd: () -> Unit
) {
    val t = rememberInfiniteTransition(label = "orb")
    val pulse by t.animateFloat(1f, 1.05f, infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p")
    val hue by t.animateFloat(0f, 1f, infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Reverse), label = "h")
    var pressed by remember { mutableStateOf(false) }
    val sc by animateFloatAsState(if (pressed) 0.88f else pulse, spring(dampingRatio = 0.5f), label = "s")

    Box(Modifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(sizeDp.dp).scale(sc).alpha(alpha)
                .glass(CircleShape, 1.5f)
                .background(Brush.radialGradient(listOf(Accent1.copy(0.35f * (1 - hue) + 0.1f), Accent3.copy(0.25f * hue + 0.05f), Color.Transparent)))
                .pointerInput(Unit) {
                    detectTapGestures(onPress = { pressed = true; tryAwaitRelease(); pressed = false }, onTap = { onTap() })
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = { onDragEnd() }, onDragCancel = { onDragEnd() }
                    ) { c, d -> c.consume(); onDrag(d.x.toInt(), d.y.toInt()) }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.BubbleChart, null, tint = Color.White, modifier = Modifier.size((sizeDp * 0.48f).dp))
        }
        if (count > 0) Box(
            Modifier.align(Alignment.TopEnd).size(20.dp).background(Brush.linearGradient(listOf(Accent3, Accent2)), CircleShape),
            contentAlignment = Alignment.Center
        ) { Text("$count", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun TitleBar(
    w: FloatWin,
    onMove: (Int, Int) -> Unit, onScale: (Float) -> Unit, onSnap: (Boolean) -> Unit, onClose: () -> Unit
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Row(
        Modifier.fillMaxSize().padding(horizontal = 2.dp, vertical = 3.dp).glass(RoundedCornerShape(20.dp), 1.3f).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f).fillMaxHeight().pointerInput(Unit) {
                detectDragGestures { c, d -> c.consume(); onMove(d.x.toInt(), d.y.toInt()) }
            },
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppRepo.icon(ctx, w.pkg)?.let {
                Image(it, null, Modifier.size(22.dp).padding(end = 0.dp), contentScale = ContentScale.Fit)
            }
            Spacer(Modifier.width(8.dp))
            Text(w.label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BarBtn(Icons.Rounded.FirstPage) { onSnap(true) }
        BarBtn(Icons.Rounded.LastPage) { onSnap(false) }
        BarBtn(Icons.Rounded.Remove) { onScale(0.9f) }
        BarBtn(Icons.Rounded.Add) { onScale(1.1f) }
        BarBtn(Icons.Rounded.Close, tint = Accent3) { onClose() }
    }
}

@Composable
private fun BarBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp)) }
}

@Composable
private fun Switcher(
    apps: List<AppItem>, running: List<FloatWin>,
    onLaunch: (String) -> Unit, onClose: (FloatWin) -> Unit, onAdd: () -> Unit, onDismiss: () -> Unit
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var query by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val appear by animateFloatAsState(if (shown) 1f else 0f, spring(dampingRatio = 0.75f, stiffness = 300f), label = "ap")

    Box(
        Modifier.fillMaxSize().background(Color(0x66050510))
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.padding(20.dp).fillMaxWidth().heightIn(max = 560.dp)
                .scale(0.92f + 0.08f * appear).alpha(appear)
                .glass(RoundedCornerShape(36.dp), 1.2f)
                .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {}
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Aplikasi Melayang", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Box(Modifier.size(38.dp).glass(CircleShape).clickable { onAdd() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Add, null, tint = Color.White)
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.8f).padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, null, tint = Color.White.copy(0.7f), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Box {
                    if (query.isEmpty()) Text("Cari aplikasi…", color = Color.White.copy(0.45f), fontSize = 15.sp)
                    BasicTextField(
                        query, { query = it }, singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                        cursorBrush = SolidColor(Accent1)
                    )
                }
            }

            if (running.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text("SEDANG BERJALAN", color = Color.White.copy(0.55f), fontSize = 11.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    running.forEach { w ->
                        Row(
                            Modifier.glass(RoundedCornerShape(50), 0.9f).padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppRepo.icon(ctx, w.pkg)?.let { Image(it, null, Modifier.size(22.dp)) }
                            Spacer(Modifier.width(8.dp))
                            Text(w.label, color = Color.White, fontSize = 13.sp, maxLines = 1,
                                modifier = Modifier.clickable { onLaunch(w.pkg) })
                            Box(Modifier.size(26.dp).clip(CircleShape).clickable { onClose(w) }, contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Close, null, tint = Accent3, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            val list = apps.filter { it.label.contains(query, true) }
            if (apps.isEmpty()) {
                Text("Belum ada aplikasi. Ketuk + untuk memilih.", color = Color.White.copy(0.7f), fontSize = 14.sp)
            } else LazyVerticalGrid(
                GridCells.Fixed(4), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(list, key = { it.pkg }) { a ->
                    Column(
                        Modifier.clip(RoundedCornerShape(16.dp)).clickable { onLaunch(a.pkg) }.padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(Modifier.size(56.dp).glass(RoundedCornerShape(18.dp), 0.8f), contentAlignment = Alignment.Center) {
                            AppRepo.icon(ctx, a.pkg)?.let { Image(it, null, Modifier.size(38.dp)) }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(a.label, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
