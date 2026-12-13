package day.one

import org.junit.Test
import org.junit.Assert.*
import java.time.*

class RulesTest {
    private val z=ZoneId.of("Asia/Hong_Kong")
    private val start=LocalDate.of(2026,12,13)
    private fun time(n:Int=0,m:Int=0)=LogicalDateProvider.boundary(start.plusDays(n.toLong()),m,z)
    private val b=Book(LogicalDateProvider.initial(time(),z), mutableListOf(),mutableListOf(),mutableListOf())
    init { b.advance(time(),z) }
    @Test fun weeklyAndSevenDays() = with(b) {
        save(null,"读书",127)
        save(null,"周日",64)
        val seen=mutableSetOf<String>()
        for(i in 0..7) {
            repeat(5) { advance(time(i),z) }
            assertEquals(if(i%7==0) 2 else 1,open().size)
            assertTrue(seen.add(open().first().id))
            change(open().first(),DONE)
        }
    }
    @Test fun plannedAndOmitted() = with(b) {
        add("读书",tomorrow)
        val id=tasks.single().id
        save(null,"读书",127)
        toggle(rules.single())
        save(rules.single(),"读书",127,PAUSED)
        save(rules.single(),"读书",127)
        advance(time(1),z)
        assertEquals(id,open().single().id)
        assertEquals(SKIP,day().last().status)
        advance(time(2),z)
        assertEquals(1,open().size)
    }
    @Test fun undoAndSnapshots() = with(b) {
        save(null,"A",127)
        add("A",today)
        val ids=open().map { it.id }
        change(open().first(),DONE)
        change(open().single(),DONE)
        assertTrue(open().isEmpty())
        assertEquals(ids.last(),last()!!.id)
        change(last()!!,OPEN)
        change(last()!!,OPEN)
        assertEquals(ids,open().map { it.id })
        edit(open().last(),"B")
        save(rules.single(),"C",127)
        assertEquals("B",open().last().title)
        change(open().last(),SKIP)
        save(rules.single(),"D",127,PAUSED)
        save(rules.single(),"E",127)
        assertEquals(SKIP,day().last().status)
        change(day().last(),OPEN)
        change(open().last(),DONE)
        save(rules.single(),"E",127,DELETED)
        assertNull(last())
        assertThrows(IllegalArgumentException::class.java) { change(day().last(),OPEN) }
        Unit
    }
    @Test fun sorting() = with(b) {
        save(null,"A",127)
        save(null,"B",127)
        add("C",today)
        move(open()[2].id,open()[0].id,today)
        move(rules[1].id,rules[0].id,"rules")
        reconcile()
        add("D",today)
        assertEquals(listOf("B","C","D","A"),open().map { it.title })
    }
    @Test fun carryAndCleanup() = with(b) {
        add("A",today)
        add("B",today)
        advance(time(1),z)
        val ids=setOf(yesterday().first().id)
        repeat(2) { carry(ids) }
        assertEquals(1,open().size)
        assertEquals(1,yesterday().size)
        meta.dismissed=true
        assertTrue(yesterday().isEmpty())
        advance(time(30),z)
        add("C",tomorrow)
        advance(time(31),z)
        assertNull(tasks.first().source)
        assertEquals("C",open().single().title)
        assertEquals(2,tasks.size)
    }
    @Test fun forwardOnly() = with(b) {
        meta.pending=240
        advance(time(1),z)
        assertEquals(time(2,240),meta.end)
        advance(time(),z)
        assertEquals("2026-12-14",today)
        advance(time(2,239),z)
        assertEquals("2026-12-14",today)
        advance(time(70,241),z)
        assertEquals(start.plusDays(70),date)
        advance(time(70,241),ZoneId.of("America/New_York"))
        assertEquals(start.plusDays(70),date)
    }
    @Test fun dst() {
        val ny=ZoneId.of("America/New_York")
        assertEquals(Instant.parse("2026-03-08T07:00:00Z").toEpochMilli(),LogicalDateProvider.boundary(LocalDate.parse("2026-03-08"),150,ny))
        assertEquals(Instant.parse("2026-11-01T05:30:00Z").toEpochMilli(),LogicalDateProvider.boundary(LocalDate.parse("2026-11-01"),90,ny))
    }
    @Test fun unicodeAndBackup() = with(b) {
        assertTrue(valid("🌱".repeat(100)))
        assertFalse(valid("🌱".repeat(101)))
        assertFalse(valid("a\nb"))
        save(null,"A",127)
        change(open().single(),DONE)
        val json=encode(this)
        assertEquals(last(),decode(json).last())
        assertThrows(Exception::class.java) { decode(json.replace("\"version\":1","\"version\":2")) }
        tasks.add(tasks.single().copy(id=uuid()))
        assertThrows(Exception::class.java) { decode(encode(this)) }
        Unit
    }

    @Test fun staleActions() = with(b) {
        add("A",today)
        fun args(op:String,t:Task)=listOf(meta.epoch,today,op,t.id,t.rev.toString())
        val done=args("done",open().single())
        repeat(2) { widgetAction(done) }
        assertEquals(1,meta.stack.size)
        val undo=args("undo",last()!!)
        repeat(2) { widgetAction(undo) }
        widgetAction(done)
        assertEquals(1,open().size)
        val stale=args("done",open().single())
        meta.epoch=uuid()
        widgetAction(stale)
        assertEquals(1,open().size)
        val yesterday=args("done",open().single())
        advance(time(1),z)
        add("A",today)
        widgetAction(yesterday)
        assertEquals(1,open().size)
        assertEquals(1,yesterday().size)
    }
    @Test fun pauseAndSnapshot() = with(b) {
        save(null,"A",127)
        save(rules.single(),"B",127)
        assertEquals("B",open().single().title)
        save(rules.single(),"B",127,PAUSED)
        assertTrue(open().isEmpty())
        save(rules.single(),"C",127)
        change(open().single(),DONE)
        advance(time(1),z)
        save(rules.single(),"D",127)
        assertEquals("C",day(start.toString()).single().title)
        assertEquals("D",open().single().title)
    }
    @Test fun manualAppend() = with(b) {
        save(null,"A",127)
        add("B",today)
        move(open().first().id,open().last().id,today)
        save(null,"C",127)
        assertEquals(listOf("A","C","B"),open().map { it.title })
    }
}
