package day.one

import androidx.room.Room
import org.robolectric.*
import org.robolectric.annotation.Config
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class RoomTest {
    @Test fun transactionAndRestore() {
        val db=Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(),Local::class.java).allowMainThreadQueries().build()
        val now=System.currentTimeMillis()
        val z=ZoneId.systemDefault()
        val b=db.transact(now,z) { save(null,"任务",127) }
        val t=b.tasks.single()
        assertThrows(Exception::class.java) { db.data().putTasks(listOf(t.copy(id=uuid()))) }
        assertThrows(Exception::class.java) { db.transact(now,z,decode(encode(b))) { error("rollback") } }
        assertEquals(b.meta.epoch,db.transact(now,z).meta.epoch)
        db.transact(now,z) { change(t,DONE) }
        assertEquals(DONE,db.transact(now,z).last()?.status)
        assertThrows(Exception::class.java) { db.transact(now,z) { change(t,DONE) } }
        val restored=db.transact(now,z,decode(encode(b)))
        assertNotEquals(b.meta.epoch,restored.meta.epoch)
        assertEquals(t,restored.open().single())
        db.close()
    }
}
