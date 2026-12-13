package day.one

import android.app.*
import android.appwidget.AppWidgetManager
import android.content.*
import android.net.Uri
import android.widget.RemoteViews
import androidx.work.*
import java.util.concurrent.TimeUnit
import java.util.UUID

open class Refresh : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        val pending = goAsync()
        val args = intent.data?.pathSegments.orEmpty()
        Store.submit(c, action = {
            widgetAction(args)
        }) { pending.finish() }
    }
}
class Today : Refresh()
class Tomorrow : Refresh()

class Compensation(c: Context, p: WorkerParameters) : Worker(c,p) {
    override fun doWork(): Result = try {
        Store.sync(applicationContext)
        Result.success()
    } catch (_: Exception) { Result.retry() }
}

object Widgets {
    private var scheduled = false
    fun schedule(c: Context, end: Long) {
        val alarm = c.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(c, 0, Intent(c,Refresh::class.java),PendingIntent.FLAG_IMMUTABLE)
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pi)
        if (!scheduled) {
            WorkManager.getInstance(c).enqueueUniquePeriodicWork("day-check", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequest.Builder(Compensation::class.java,15,TimeUnit.MINUTES).build())
            scheduled = true
        }
    }

    fun render(c: Context, b: Book): Boolean {
        val manager = AppWidgetManager.getInstance(c)
        var ok = true
        for ((n,cls) in listOf(Today::class.java,Tomorrow::class.java).withIndex()) {
            val ids = manager.getAppWidgetIds(ComponentName(c,cls))
            if (ids.isEmpty()) continue
            val next = n == 1
            val d = b.date.plusDays(n.toLong())
            val rows = b.open(d.toString()).filter { !next || it.template == null }
            val tone = b.meta.paper
            val ink = if (tone == 2) 0xffeff7ec.toInt() else 0xff183c31.toInt()
            val accent = if (tone == 2) 0xffb9dec5.toInt() else 0xff356456.toInt()
            val base = "oneday://note/${b.meta.epoch}/${b.today}"
            fun quick(mode: String) = PendingIntent.getActivity(c, n,
                Intent(c, Quick::class.java).setData(Uri.parse("$base/$mode/$n"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                PendingIntent.FLAG_IMMUTABLE)
            fun click(op:String,t:Task?=null) = PendingIntent.getBroadcast(c,0,
                Intent(c,Refresh::class.java).setData(Uri.parse("$base/$op/${t?.id}/${t?.rev}")), PendingIntent.FLAG_IMMUTABLE)
            val v = RemoteViews(c.packageName,R.layout.note)
            v.setInt(R.id.paper,"setBackgroundResource",listOf(R.drawable.paper0,R.drawable.paper1,R.drawable.paper2)[tone])
            listOf(R.id.date,R.id.undo,R.id.carry,R.id.empty,R.id.reload,R.id.add).forEach { v.setTextColor(it,accent) }
            v.setTextColor(R.id.date,ink)
            v.setTextViewText(R.id.date, "${d.monthValue}月${d.dayOfMonth}日  " + if(next) "明日" else "余 ${rows.size} 项")
            v.setOnClickPendingIntent(R.id.date,PendingIntent.getActivity(c,n,
                Intent(c,MainActivity::class.java).setAction("day.one.OPEN.$n").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra("tab",n),PendingIntent.FLAG_IMMUTABLE))
            v.setOnClickPendingIntent(R.id.add,quick("add"))
            v.setOnClickPendingIntent(R.id.reload,click("refresh"))
            v.setEmptyView(R.id.list,R.id.empty)
            v.setTextViewText(R.id.empty,if(next) "明日还没有临时安排" else b.emptyLabel())
            val items = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1)
            if (!next) v.setPendingIntentTemplate(R.id.list,PendingIntent.getBroadcast(c,1,
                Intent(c,Refresh::class.java).setAction("day.one.complete"),PendingIntent.FLAG_MUTABLE))
            rows.forEach { t ->
                val row = RemoteViews(c.packageName,R.layout.line)
                row.setTextColor(R.id.title,ink)
                row.setTextColor(R.id.check,accent)
                row.setTextViewText(R.id.title,t.title)
                row.setTextViewText(R.id.check,if(next) "·" else "○")
                if (!next) {
                    row.setContentDescription(R.id.check,"完成 ${t.title}")
                    row.setOnClickFillInIntent(R.id.check,Intent().setData(Uri.parse("$base/done/${t.id}/${t.rev}")))
                }
                items.addItem(UUID.fromString(t.id).leastSignificantBits,row)
            }
            v.setRemoteAdapter(R.id.list,items.build())
            val last = if(next) null else b.last()
            v.setTextViewText(R.id.undo,when {
                next -> "临时 ${rows.size} 项   ·   固定 ${b.preview().count { !b.excluded(it) }} 项"
                last != null -> "↶  撤销 · ${last.title}"
                else -> "一日   /   ONE DAY"
            })
            v.setOnClickPendingIntent(R.id.undo,last?.let { click("undo",it) })
            val count = b.yesterday().size
            val show = !next && count > 0
            v.setTextViewText(R.id.carry,if(show) "昨日未完成 · $count" else "")
            v.setOnClickPendingIntent(R.id.carry,if(show) quick("carry") else null)
            for (id in ids) runCatching { manager.updateAppWidget(id,v) }.onFailure { ok = false }
        }
        return ok
    }
}

