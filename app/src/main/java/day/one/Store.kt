package day.one

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.room.*
import com.google.gson.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.*
import java.util.UUID
import java.util.concurrent.Executors

@Entity data class Settings(@PrimaryKey val id:Int=1,val json:String)
@Dao interface Data {
    @Query("SELECT * FROM Rule ORDER BY pos") fun rules():List<Rule>
    @Query("SELECT * FROM Task ORDER BY date,pos") fun tasks():List<Task>
    @Query("SELECT * FROM Omit") fun omissions():List<Omit>
    @Query("SELECT json FROM Settings WHERE id=1") fun settings():String?
    @Upsert fun putRules(rows:List<Rule>)
    @Insert fun putTasks(rows:List<Task>)
    @Update fun updateTasks(rows:List<Task>)
    @Upsert fun putOmissions(rows:List<Omit>)
    @Upsert fun putSettings(row:Settings)
    @Delete fun removeTasks(rows:List<Task>)
    @Delete fun removeOmissions(rows:List<Omit>)
    @Query("DELETE FROM Rule") fun clearRules()
    @Query("DELETE FROM Task") fun clearTasks()
    @Query("DELETE FROM Omit") fun clearOmissions()
}
@Database(entities=[Rule::class,Task::class,Omit::class,Settings::class],version=1,exportSchema=false)
abstract class Local:RoomDatabase() { abstract fun data():Data }

data class Backup(val version:Int,val exported:Long,val book:Book)
val gson:Gson = GsonBuilder().serializeNulls().setStrictness(Strictness.STRICT).create()
fun encode(b:Book) = gson.toJson(Backup(1,System.currentTimeMillis(),b))
fun decode(json:String):Book {
    val raw = gson.fromJson(json,JsonObject::class.java)
    val file = gson.fromJson(raw,Backup::class.java)
    require(file.version == 1 && file.exported > 0 && gson.toJsonTree(file)==raw)
    val b = file.book
    with(b) {
        fun id(v:String) = UUID.fromString(v).toString() == v
        fun dateOk(s:String) = LocalDate.parse(s).let { it.year in 1..9998 && it.toString()==s }
        require(dateOk(today) && id(meta.epoch))
        require(meta.minute in 0..1439 && (meta.pending ?: 0) in 0..1439)
        require(meta.end == LogicalDateProvider.boundary(date.plusDays(1),meta.minute,ZoneId.of(meta.zone)))
        require(meta.paper in 0..2 && meta.theme in 0..2 && meta.intro in 0..2)
        val templates = rules.associateBy { it.id }
        val instances = tasks.associateBy { it.id }
        require(templates.size==rules.size && instances.size==tasks.size && omissions.distinct().size==omissions.size)
        rules.forEach {
            require(id(it.id) && valid(it.title) && it.days in 1..127 && it.pos>=0 && it.status in listOf(ACTIVE,PAUSED,DELETED))
        }
        val unique = hashSetOf<Pair<String,String>>()
        val sources = hashSetOf<Pair<String,String>>()
        tasks.forEach { t ->
            require(id(t.id) && dateOk(t.date) && valid(t.title) && t.pos>=0 && t.rev in 1 until Long.MAX_VALUE)
            require(t.status in listOf(OPEN,DONE,SKIP,REMOVED) && (t.completed!=null)==(t.status==DONE))
            if(t.date>today) require(t.template==null && t.status in listOf(OPEN,REMOVED))
            if(t.template!=null) require(t.template in templates && unique.add(t.date to t.template) && t.source==null)
            else require(!t.custom && t.status!=SKIP)
            t.source?.let { s ->
                val parent = requireNotNull(instances[s])
                require(parent.template==null && parent.status==OPEN && parent.date==LocalDate.parse(t.date).minusDays(1).toString() && sources.add(t.date to s))
            }
        }
        omissions.forEach { require(dateOk(it.date) && it.rule in templates) }
        require(meta.stack.distinct()==meta.stack)
        meta.stack.forEach {
            val t = requireNotNull(instances[it])
            require(t.date==today && t.status==DONE && allowed(t))
        }
    }
    return b
}

fun Local.transact(time:Long, zone:ZoneId, restore:Book?=null, action:Book.()->Unit={}):Book {
    lateinit var result:Book
    runInTransaction {
        val dao = data()
        if(restore!=null) {
            dao.clearTasks()
            dao.clearRules()
            dao.clearOmissions()
            restore.meta.epoch=uuid()
        }
        val oldTasks = dao.tasks().toSet()
        val oldRules = dao.rules().toSet()
        val oldOmit = dao.omissions().toSet()
        val settings = dao.settings()
        val b = restore ?: Book(settings?.let { gson.fromJson(it,Meta::class.java) }
            ?: LogicalDateProvider.initial(time,zone), oldRules.toMutableList(),oldTasks.toMutableList(),oldOmit.toMutableList())
        b.advance(time,zone)
        b.action()
        b.reconcile()
        val ids = b.tasks.map { it.id }.toSet()
        dao.removeTasks(oldTasks.filter { it.id !in ids })
        dao.removeOmissions(oldOmit.filter { it !in b.omissions })
        dao.putRules(b.rules.filter { it !in oldRules })
        val known = oldTasks.map { it.id }.toSet()
        dao.putTasks(b.tasks.filter { it.id !in known })
        dao.updateTasks(b.tasks.filter { it.id in known && it !in oldTasks })
        dao.putOmissions(b.omissions.filter { it !in oldOmit })
        val json = gson.toJson(b.meta)
        if(json != settings) dao.putSettings(Settings(json=json))
        result=b
    }
    return result
}

object Store {
    val state = MutableStateFlow<Book?>(null)
    val warning = MutableStateFlow<String?>(null)
    private var db:Local?=null
    private val queue = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    @Synchronized fun sync(c:Context,restore:Book?=null,action:Book.()->Unit={}) {
        val room = db ?: Room.databaseBuilder(c.applicationContext,Local::class.java,"one.db").build().also { db=it }
        val b = room.transact(System.currentTimeMillis(),ZoneId.systemDefault(),restore,action)
        state.value=b
        val scheduled = runCatching { Widgets.schedule(c,b.meta.end) }.isSuccess
        val rendered = runCatching { Widgets.render(c,b) }.getOrDefault(false)
        warning.value=when {
            !rendered -> "桌面更新失败，请重试"
            !scheduled -> "后台刷新安排失败，请重试"
            else -> null
        }
    }
    fun submit(c:Context,restore:Book?=null,action:Book.()->Unit={},after:(String?)->Unit={}) {
        val app=c.applicationContext
        queue.execute {
            val e = runCatching { sync(app,restore,action) }.exceptionOrNull()
            if(e!=null) runCatching { sync(app) }.onFailure { warning.value="读取失败，请重试" }
            main.post { after(if(e==null) null else if(e is IllegalArgumentException && e.message?.any { it.code>127 }==true) e.message else "操作失败，请重试") }
        }
    }
}

