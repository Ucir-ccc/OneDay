package day.one

import androidx.room.*
import java.time.*
import java.util.UUID

const val OPEN = "open"
const val DONE = "done"
const val SKIP = "skip"
const val REMOVED = "removed"
const val ACTIVE = "active"
const val PAUSED = "paused"
const val DELETED = "deleted"
fun uuid() = UUID.randomUUID().toString()
fun valid(s:String) = s == s.trim() && s.codePointCount(0,s.length) in 1..100 &&
    s.none { it.isISOControl() || it == '\u2028' || it == '\u2029' } &&
    s.codePoints().noneMatch { it in 0xd800..0xdfff }

@Entity
data class Rule(@PrimaryKey val id:String, val title:String, val days:Int, val pos:Int,
    val status:String, val created:Long, val updated:Long) {
    fun applies(d:LocalDate) = status == ACTIVE && (days and (1 shl (d.dayOfWeek.value-1))) != 0
}

@Entity(indices=[Index("date","template", unique=true),Index("date","source",unique=true)])
data class Task(@PrimaryKey val id:String, val date:String, val title:String, val pos:Int,
    val template:String?, val source:String?, val created:Long, val updated:Long,
    val status:String=OPEN, val custom:Boolean=false, val rev:Long=1, val completed:Long?=null)

@Entity(primaryKeys=["date","rule"])
data class Omit(val date:String,val rule:String)

data class Meta(var today:String, var end:Long, var zone:String, var minute:Int=0,
    var pending:Int?=null, var independent:Boolean=false, var dismissed:Boolean=false,
    var stack:MutableList<String> = mutableListOf(), var epoch:String=uuid(),
    var theme:Int=0, var paper:Int=0, var haptic:Boolean=true, var intro:Int=0)

object LogicalDateProvider {
    fun boundary(day:LocalDate, minute:Int, z:ZoneId):Long {
        val at = day.atStartOfDay().plusMinutes(minute.toLong())
        val gap = z.rules.getTransition(at)
        return (if (gap?.isGap == true) gap.instant else at.atZone(z).withEarlierOffsetAtOverlap().toInstant()).toEpochMilli()
    }
    fun initial(now:Long,z:ZoneId):Meta {
        val d = Instant.ofEpochMilli(now).atZone(z).toLocalDate()
        return Meta(d.toString(),boundary(d.plusDays(1),0,z),z.id)
    }
}

class Book(val meta:Meta, val rules:MutableList<Rule>, val tasks:MutableList<Task>, val omissions:MutableList<Omit>) {
    @Transient var now = 0L
    val today get() = meta.today
    val date get() = LocalDate.parse(today)
    val tomorrow get() = date.plusDays(1).toString()
    fun day(d:String=today) = tasks.filter { it.date == d }.sortedBy { it.pos }
    fun open(d:String=today) = day(d).filter { it.status == OPEN }
    fun emptyLabel() = if(day().any { it.status == DONE }) "今天的事情都做完了。" else "今天还没有安排任务。"
    fun preview() = rules.filter { it.applies(date.plusDays(1)) }.sortedBy { it.pos }
    fun excluded(r:Rule) = Omit(tomorrow,r.id) in omissions
    fun toggle(r:Rule) {
        require(r in preview())
        val key = Omit(tomorrow,r.id)
        if(!omissions.remove(key)) omissions.add(key)
    }
    fun allowed(t:Task) = t.template == null || rules.any { it.id == t.template && it.applies(date) }
    fun last() = meta.stack.lastOrNull()?.let { id -> tasks.find { it.id == id } }
    fun yesterday():List<Task> {
        if (meta.dismissed) return emptyList()
        val moved = day().mapNotNull { it.source }.toSet()
        return open(date.minusDays(1).toString()).filter { it.template == null && it.id !in moved }
    }
    fun carry(ids:Set<String>) {
        yesterday().filter { it.id in ids }.forEach { add(it.title,today,it.id) }
    }

    fun advance(time:Long, zone:ZoneId) {
        now = time
        if(meta.zone != zone.id) {
            meta.zone = zone.id
            meta.end = LogicalDateProvider.boundary(date.plusDays(1),meta.minute,zone)
        }
        if(time >= meta.end) {
            meta.minute = meta.pending ?: meta.minute
            meta.pending = null
            var target = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
            if(time < LogicalDateProvider.boundary(target,meta.minute,zone)) target = target.minusDays(1)
            target = maxOf(target,date.plusDays(1))
            meta.today = target.toString()
            meta.end = LogicalDateProvider.boundary(target.plusDays(1),meta.minute,zone)
            meta.stack.clear()
            meta.dismissed = false
            meta.independent = false
            val cutoff = target.minusDays(30).toString()
            tasks.removeAll { it.date < cutoff }
            omissions.removeAll { it.date < cutoff }
            val kept = tasks.map { it.id }.toSet()
            tasks.replaceAll { if(it.source != null && it.source !in kept) it.copy(source=null) else it }
        }
        reconcile()
    }

    private fun update(old:Task, new:Task) {
        if (old == new) return
        val i = tasks.indexOf(old)
        require(i >= 0) { "任务已更新，请重试" }
        tasks[i] = new.copy(updated=now,rev=old.rev+1)
    }
    private fun order(rows:List<Task>) {
        rows.forEachIndexed { i,t -> if(t.pos != i) update(t,t.copy(pos=i)) }
    }
    fun move(id:String, to:String, d:String) {
        if(id == to) return
        if(d == "rules") {
            val list = rules.filter { it.status != DELETED }.sortedBy { it.pos }.toMutableList()
            val i = list.indexOfFirst { it.id == to }
            list.add(i,list.removeAt(list.indexOfFirst { it.id == id }))
            list.forEachIndexed { j,r -> rules[rules.indexOf(r)] = r.copy(pos=j,updated=now) }
        } else {
            require(d == today || d == tomorrow)
            val list = day(d).toMutableList()
            val i = list.indexOfFirst { it.id == to }
            list.add(i,list.removeAt(list.indexOfFirst { it.id == id }))
            order(list)
            if(d == today) meta.independent=true
        }
    }
    fun add(title:String,d:String,source:String?=null) {
        require(valid(title) && d in listOf(today,tomorrow))
        val list = day(d).toMutableList()
        val t = Task(uuid(),d,title,list.size,null,source,now,now)
        tasks.add(t)
        list.add(list.indexOfLast { it.template == null }+1,t)
        order(list)
    }
    fun edit(t:Task,title:String) {
        require(valid(title) && t.status == OPEN && t.date in listOf(today,tomorrow))
        update(t,t.copy(title=title,custom=t.template!=null))
    }
    fun change(t:Task,state:String) {
        require(t in tasks && (t.date == today || (t.date == tomorrow && state == REMOVED))) { "任务已更新" }
        if(state == OPEN) {
            require(t.status == DONE || t.status == SKIP)
            require(allowed(t)) { "固定任务已暂停、删除或今天不执行，无法恢复" }
            meta.stack.remove(t.id)
        } else {
            require(t.status == OPEN && (state == DONE || (state == SKIP && t.template!=null) ||
                (state == REMOVED && t.template==null)))
            if(state == DONE) meta.stack.add(t.id)
        }
        update(t,t.copy(status=state, completed=if(state==DONE) now else null))
    }
    fun save(r:Rule?,title:String,days:Int,state:String=ACTIVE) {
        require(valid(title) && days in 1..127)
        if(r == null) {
            rules.add(Rule(uuid(),title,days,(rules.maxOfOrNull { it.pos } ?: -1)+1,state,now,now))
            if(meta.intro == 0) meta.intro=1
        } else {
            require(r in rules && r.status != DELETED)
            rules[rules.indexOf(r)] = r.copy(title=title,days=days,status=state,updated=now)
        }
        reconcile()
    }
    fun reconcile() {
        val current = day()
        val fixed = current.associateBy { it.template }
        var pos = (current.maxOfOrNull { it.pos } ?: -1)+1
        for(r in rules.sortedBy { it.pos }) {
            val t = if(meta.independent) tasks.find { it.date==today && it.template==r.id } else fixed[r.id]
            if(!r.applies(date)) {
                if(t?.status == OPEN) update(t,t.copy(status=REMOVED))
            } else if(t == null) {
                val added = Task(uuid(),today,r.title,pos++,r.id,null,now,now,
                    if(Omit(today,r.id) in omissions) SKIP else OPEN)
                tasks.add(added)
                if(meta.independent) {
                    val rows = day().filter { it.id!=added.id }.toMutableList()
                    val lastFixed = rows.indexOfLast { it.template!=null }
                    rows.add(if(lastFixed<0) rows.size else lastFixed+1,added)
                    order(rows)
                }
            } else if(t.status == OPEN || t.status == REMOVED) {
                update(t,t.copy(title=if(t.custom) t.title else r.title,status=OPEN))
            }
        }
        if(!meta.independent) {
            val positions = rules.associate { it.id to it.pos }
            order(day().sortedBy { positions[it.template] ?: -1 })
        }
        val validIds = day().filter { it.status==DONE && allowed(it) }.map { it.id }.toSet()
        meta.stack.retainAll(validIds)
    }

    fun widgetAction(args:List<String>) {
        if (args.size == 5 && args[0] == meta.epoch && args[1] == today) {
            val task = tasks.find { it.id == args[3] && it.rev.toString() == args[4] && it.date == today }
            if (task != null) when (args[2]) {
                "done" -> if (task.status == OPEN) change(task, DONE)
                "undo" -> if (task == last()) change(task, OPEN)
            }
        }
    }
}
