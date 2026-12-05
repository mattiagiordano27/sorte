package mattiagiordano.sorte.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import mattiagiordano.sorte.R
import mattiagiordano.sorte.logic.Rng
import mattiagiordano.sorte.matrix.DiceArt
import mattiagiordano.sorte.matrix.Frame
import mattiagiordano.sorte.matrix.Haptic
import mattiagiordano.sorte.matrix.Scripts
import mattiagiordano.sorte.matrix.Step
import mattiagiordano.sorte.matrix.diceSettle

/**
 * Set di dadi: i sei dadi più usati (d4 d6 d8 / d10 d12 d20) in un solo widget.
 * Ogni dado si lancia da solo toccandolo e ricorda il suo ultimo risultato.
 * Sembrano sei widget tondi separati, grandi come il widget singolo, ma si aggiungono con un tocco solo.
 * Per stare nei limiti di Android le immagini sono solo trasparenza (puntini), sopra un disco nero.
 */
class DiceSetWidget : AppWidgetProvider() {
    private companion object {
        val SIDES = intArrayOf(4, 6, 8, 10, 12, 20)
        val VIEWS = intArrayOf(R.id.die0, R.id.die1, R.id.die2, R.id.die3, R.id.die4, R.id.die5)
        const val FILE = "widget_set_dadi"
        const val ACTION = "mattiagiordano.sorte.ROLL_SET"
        const val SIZE = 300
        val running: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())
    }

    private fun sp(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun bmp(f: Frame): Bitmap = MatrixBitmap.renderAlpha(f, SIZE)

    private fun rest(ctx: Context, id: Int, k: Int): Frame {
        val s = SIDES[k]; val last = sp(ctx).getInt("r_${id}_$k", 0)
        return if (last in 1..s) Scripts.diceSettle(s, last).last().frame else DiceArt.idle(s)
    }

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { id ->
            val v = RemoteViews(ctx.packageName, R.layout.widget_dice_set)
            for (k in SIDES.indices) {
                v.setImageViewBitmap(VIEWS[k], bmp(rest(ctx, id, k)))
                val i = Intent(ctx, javaClass).setAction(ACTION).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra("k", k)
                v.setOnClickPendingIntent(VIEWS[k], PendingIntent.getBroadcast(ctx, 20_000 + id * 8 + k, i,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            }
            mgr.updateAppWidget(id, v)
        }
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action != ACTION) return
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val k = intent.getIntExtra("k", -1)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID || k !in SIDES.indices) return
        val key = "${id}_$k"
        if (!running.add(key)) return
        Thread { try { roll(ctx, id, k) } finally { running.remove(key) } }.start()
    }

    /** Lancia un solo dado: aggiorna solo la sua immagine (gli altri restano fermi). */
    private fun roll(ctx: Context, id: Int, k: Int) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val s = SIDES[k]; val r = Rng.die(s); val t = DiceArt.Tumbler()
        sp(ctx).edit().putInt("r_${id}_$k", r).apply()
        val steps = List(12) { Step(55, DiceArt.tumble(s, t.next())) } + Scripts.diceSettle(s, r)
        var wait = 0L
        steps.forEachIndexed { i, st ->
            wait += st.wait
            if (i % 4 == 0 || i == steps.lastIndex || st.haptic != Haptic.NONE) {
                Thread.sleep(if (wait > 600) 700 else wait.coerceAtMost(160)); wait = 0
                val v = RemoteViews(ctx.packageName, R.layout.widget_dice_set)
                v.setImageViewBitmap(VIEWS[k], bmp(st.frame))
                mgr.partiallyUpdateAppWidget(id, v)
            }
        }
    }

    override fun onDeleted(ctx: Context, ids: IntArray) {
        val e = sp(ctx).edit(); ids.forEach { id -> SIDES.indices.forEach { e.remove("r_${id}_$it") } }; e.apply()
    }
}
