package com.liquidfloat.app

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.util.TypedValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import rikka.shizuku.Shizuku
import java.util.concurrent.ConcurrentHashMap

// ───────────────────────── Prefs ─────────────────────────
object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("lf", Context.MODE_PRIVATE)

    fun apps(c: Context): List<String> =
        sp(c).getString("apps", "")!!.split(",").filter { it.isNotBlank() }

    fun setApps(c: Context, l: List<String>) = sp(c).edit().putString("apps", l.joinToString(",")).apply()
    fun sizePct(c: Context) = sp(c).getInt("sizePct", 72)
    fun setSizePct(c: Context, v: Int) = sp(c).edit().putInt("sizePct", v).apply()
    fun orbDp(c: Context) = sp(c).getInt("orbDp", 56)
    fun setOrbDp(c: Context, v: Int) = sp(c).edit().putInt("orbDp", v).apply()
    fun orbAlpha(c: Context) = sp(c).getFloat("orbAlpha", 0.95f)
    fun setOrbAlpha(c: Context, v: Float) = sp(c).edit().putFloat("orbAlpha", v).apply()
}

fun Context.dp(v: Number): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

// ───────────────────────── Apps & icons ─────────────────────────
data class AppItem(val pkg: String, val label: String)

object AppRepo {
    private val icons = ConcurrentHashMap<String, ImageBitmap>()

    fun launchable(c: Context): List<AppItem> {
        val pm = c.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(i, 0)
            .map { AppItem(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.pkg != c.packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    fun label(c: Context, pkg: String): String = try {
        val pm = c.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) { pkg }

    fun icon(c: Context, pkg: String): ImageBitmap? = icons[pkg] ?: try {
        c.packageManager.getApplicationIcon(pkg).toBitmap(112, 112).asImageBitmap().also { icons[pkg] = it }
    } catch (e: Exception) { null }
}

// ───────────────────────── Shizuku shell ─────────────────────────
enum class ShizukuState { NOT_INSTALLED, NOT_RUNNING, NEED_PERMISSION, READY }

object Shell {
    fun state(c: Context): ShizukuState {
        val installed = try { c.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0); true } catch (e: Exception) { false }
        val alive = try { Shizuku.pingBinder() } catch (t: Throwable) { false }
        if (!alive) return if (installed) ShizukuState.NOT_RUNNING else ShizukuState.NOT_INSTALLED
        val ok = try { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED } catch (t: Throwable) { false }
        return if (ok) ShizukuState.READY else ShizukuState.NEED_PERMISSION
    }

    fun ready(c: Context) = state(c) == ShizukuState.READY

    fun requestPermission() = try { Shizuku.requestPermission(100) } catch (_: Throwable) {}

    /** Jalankan perintah shell dengan hak ADB (shell uid) lewat Shizuku. */
    fun run(cmd: String): String = try {
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
        ).apply { isAccessible = true }
        val p = m.invoke(null, arrayOf("sh", "-c", "$cmd 2>&1"), null, null) as Process
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        out
    } catch (t: Throwable) { "ERR:${t.message}" }

    fun enableFreeform() {
        run("settings put global enable_freeform_support 1; settings put global force_resizable_activities 1; settings put global freeform_window_management 1")
    }
}

// ───────────────────────── Floating window engine ─────────────────────────
class FloatWin(val pkg: String, val label: String, var taskId: Int, val rect: Rect, var visible: Boolean = true)

object Launcher {
    private fun component(c: Context, pkg: String) =
        c.packageManager.getLaunchIntentForPackage(pkg)?.component?.flattenToShortString()

    fun defaultRect(c: Context, pct: Int, index: Int): Rect {
        val dm = c.resources.displayMetrics
        val w = dm.widthPixels * pct / 100
        val h = (dm.heightPixels * pct / 100 * 0.85f).toInt()
        val off = c.dp(26) * (index % 5)
        val left = (dm.widthPixels - w) / 2 + off - c.dp(40)
        val top = c.dp(96) + off
        return Rect(left.coerceAtLeast(0), top, (left + w).coerceAtMost(dm.widthPixels), top + h)
    }

    /** @return taskId (>0) bila bisa dikontrol penuh, 0 bila hanya dibuka biasa/fallback, -1 gagal. */
    fun start(c: Context, pkg: String, rect: Rect): Int {
        val comp = component(c, pkg) ?: return -1
        if (Shell.ready(c)) {
            Shell.enableFreeform()
            Shell.run("am start --user 0 -n $comp --windowingMode 5")
            var id = -1
            var tries = 0
            while (id <= 0 && tries++ < 12) {
                Thread.sleep(250)
                id = parse(Shell.run("dumpsys activity activities"), pkg)?.first ?: -1
            }
            if (id > 0) { resize(id, rect); return id }
            return 0
        }
        // Fallback tanpa Shizuku: butuh "Force activities to be resizable" + "Enable freeform windows" di Opsi Pengembang
        return try {
            val intent = c.packageManager.getLaunchIntentForPackage(pkg)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val opts = ActivityOptions.makeBasic().setLaunchBounds(rect)
            try {
                ActivityOptions::class.java.getMethod("setLaunchWindowingMode", Int::class.javaPrimitiveType).invoke(opts, 5)
            } catch (_: Throwable) {}
            c.startActivity(intent, opts.toBundle())
            0
        } catch (t: Throwable) { -1 }
    }

    fun focus(c: Context, pkg: String) {
        val comp = component(c, pkg) ?: return
        Shell.run("am start --user 0 -n $comp --windowingMode 5")
    }

    fun resize(id: Int, r: Rect) { Shell.run("am task resize $id ${r.left} ${r.top} ${r.right} ${r.bottom}") }

    fun close(pkg: String) { Shell.run("am force-stop $pkg") }

    /** Cari task untuk paket di keluaran dumpsys. @return (taskId, visible) */
    fun parse(dump: String, pkg: String): Pair<Int, Boolean>? {
        val re = Regex("""Task\{[0-9a-f]+ #(\d+)[^}]*?A=\d+:${Regex.escape(pkg)}[ }][^}]*\}""")
        val m = re.find(dump) ?: return null
        val vis = !m.value.contains("visible=false")
        return m.groupValues[1].toInt() to vis
    }
}
