package day.one

import android.appwidget.AppWidgetManager
import android.content.*
import androidx.activity.compose.*
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import java.time.*
import java.time.format.DateTimeFormatter

data class Editor(val day:String,val task:Task?=null,val rule:Rule?=null,val first:Boolean=false)

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Home(b:Book,start:Int) {
    val c=LocalContext.current
    val view=LocalView.current
    val snack=remember { SnackbarHostState() }
    val scope=rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(start) }
    var settings by remember { mutableStateOf(false) }
    var editor by remember(b.meta.epoch,b.today) { mutableStateOf<Editor?>(if(b.meta.intro==0) Editor("rules",first=true) else null) }
    var pin by remember(b.meta.intro) { mutableStateOf(b.meta.intro==1) }
    var carry by remember(b.today) { mutableStateOf(false) }
    BackHandler(settings || tab!=0) { if(settings) settings=false else tab=0 }
    val pending=b.open()
    val done=b.day().filter { it.status==DONE }
    val skips=b.day().filter { it.status==SKIP }
    fun complete(t:Task) {
        c.send(b,{ change(t,DONE) }) {
            if(b.meta.haptic) view.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
            scope.launch {
                snack.currentSnackbarData?.dismiss()
                if(snack.showSnackbar("已完成","撤销",duration=SnackbarDuration.Short)==SnackbarResult.ActionPerformed)
                    c.send(b,{ require(last()?.id==t.id) { "完成记录已更新" }; change(last()!!,OPEN) })
            }
        }
    }
    Scaffold(Modifier.imePadding(),snackbarHost={ SnackbarHost(snack) },bottomBar={
        if(!settings) NavigationBar(tonalElevation=0.dp) {
            listOf("今日","明日","每日固定").forEachIndexed { i,s ->
                NavigationBarItem(tab==i,{tab=i},{Glyph(i)},label={Text(s)})
            }
        }
    },floatingActionButton={
        if(!settings && tab!=1) ExtendedFloatingActionButton(
            text={Text(if(tab==0) "添加任务" else "新增固定")},icon={Glyph(4)},
            onClick={editor=Editor(if(tab==0) b.today else "rules")},containerColor=primary,contentColor=MaterialTheme.colorScheme.onPrimary)
    }) { inset ->
        Column(Modifier.padding(inset).fillMaxSize().padding(horizontal=20.dp)) {
            Row(Modifier.fillMaxWidth().height(60.dp),verticalAlignment=Alignment.CenterVertically) {
                if(settings) IconButton({settings=false},Modifier.semantics { contentDescription="返回" }) { Glyph(5) }
                Text(if(settings) "设置" else "一日  /  ONE DAY",color=primary,fontSize=15.sp,letterSpacing=2.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
                if(!settings) IconButton({settings=true},Modifier.semantics { contentDescription="设置" }) { Glyph(3) }
            }
            if(settings) SettingsPage(b) { pin=true }
            else AnimatedContent(tab,transitionSpec={fadeIn() togetherWith fadeOut()},label="page") { page ->
                val d=if(page==0) b.date else b.date.plusDays(1)
                val target=if(page==2) "rules" else d.toString()
                val list=rememberLazyListState()
                var expanded by remember(target) { mutableStateOf(false) }
                var skipped by remember(target) { mutableStateOf(false) }
                val rows=when(page) { 0->pending; 1->b.open(target); else->emptyList() }
                val templates=b.rules.filter { it.status!=DELETED }.sortedBy { it.pos }
                val ids=if(page==2) templates.map { it.id } else rows.map { it.id }
                fun reorder(id:String,to:String) = c.send(b,{move(id,to,target)})
                LazyColumn(Modifier.fillMaxSize(),state=list,contentPadding=PaddingValues(bottom=112.dp)) {
                    item {
                        Text(if(page==2) "每日固定" else "${d.monthValue}月${d.dayOfMonth}日",
                            fontSize=36.sp,fontWeight=FontWeight.SemiBold,letterSpacing=(-1).sp)
                        Spacer(Modifier.height(6.dp))
                        val week="星期"+"一二三四五六日"[d.dayOfWeek.value-1]
                        Text(when(page) {
                            0 -> "$week   ·   还剩 ${pending.size} 项"
                            1 -> "$week   ·   明日计划"
                            else -> "已启用 ${templates.count { it.status==ACTIVE }} 项  ·  按星期自动安排"
                        },color=muted)
                        Spacer(Modifier.height(18.dp))
                        if(page==0) {
                            val total=done.size+pending.size
                            if(total>0) LinearProgressIndicator(progress={done.size.toFloat()/total},modifier=Modifier.fillMaxWidth().height(5.dp),trackColor=soft)
                            if(b.yesterday().isNotEmpty()) Row(Modifier.padding(top=12.dp).fillMaxWidth().clip(round).background(soft).clickable { carry=true }.padding(start=16.dp),
                                verticalAlignment=Alignment.CenterVertically) {
                                Text("昨日未完成 ${b.yesterday().size} 项  ·  顺延",Modifier.weight(1f),fontSize=14.sp)
                                IconButton({ c.send(b,{meta.dismissed=true}) },Modifier.semantics { contentDescription="今日忽略" }) {Text("×",fontSize=20.sp)}
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                        if(page==1) {
                            var text by remember(target) { mutableStateOf("") }
                            var saving by remember { mutableStateOf(false) }
                            val add:()->Unit={
                                val s=text
                                if(valid(s.trim()) && !saving) {
                                    saving=true
                                    Store.submit(c,action={
                                        require(tomorrow==target && meta.epoch==b.meta.epoch) { "日期已更新，请重新添加" }
                                        add(s.trim(),target)
                                    }) { saving=false; if(it!=null) c.say(it) else if(text==s) text="" }
                                }
                            }
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) { Entry(text,{text=it},add,placeholder="添加明日任务，回车保存") }
                                IconButton(add,Modifier.padding(bottom=18.dp).semantics { contentDescription="添加明日任务" }) {Glyph(4)}
                            }
                        }
                        if(ids.isEmpty() && page!=1) Box(Modifier.fillMaxWidth().padding(vertical=54.dp),contentAlignment=Alignment.Center) {
                            Text(if(page==0) b.emptyLabel() else "添加一项每天都想做的事。",color=muted)
                        }
                    }
                    if(page==2) items(templates,key={it.id}) { r ->
                        Line(Modifier.animateItem(),r.id,r.title,if(r.status==PAUSED) "已暂停" else weekdays(r.days),list,ids,::reorder,
                            {editor=Editor(target,rule=r)},null)
                    }
                    else items(rows,key={it.id}) { t ->
                        Line(Modifier.animateItem(),t.id,t.title,if(t.template!=null) "固定" else "",list,ids,::reorder,
                            {editor=Editor(target,t)},if(page==0) ({complete(t)}) else null)
                    }
                    if(page==1) item {
                        Fold("每日固定 · 预计 ${b.preview().count { !b.excluded(it) }} 项",expanded) {expanded=!expanded}
                        if(expanded) {
                            Text("根据当前模板自动生成",color=muted,fontSize=13.sp)
                            b.preview().forEach { r ->
                                ActionRow(r.title,if(b.excluded(r)) "恢复" else "明日跳过",b.excluded(r)) { c.send(b,{toggle(r)}) }
                            }
                        }
                    }
                    if(page==0) {
                        if(done.isNotEmpty()) item {
                            Fold("已完成  ${done.size}",expanded) {expanded=!expanded}
                            if(expanded) done.forEach { t -> ActionRow(t.title,"恢复",true) { c.send(b,{change(t,OPEN)}) } }
                        }
                        if(skips.isNotEmpty()) item {
                            Fold("已跳过  ${skips.size}",skipped) {skipped=!skipped}
                            if(skipped) skips.forEach { t -> ActionRow(t.title,"恢复",true) { c.send(b,{change(t,OPEN)}) } }
                        }
                    }
                }
            }
        }
    }
    editor?.let { e -> ModalBottomSheet(sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),onDismissRequest={editor=null}) { Edit(b,e) {editor=null} } }
    if(carry) ModalBottomSheet(onDismissRequest={carry=false}) { Carry(b) {carry=false} }
    if(pin) PinDialog(b) {pin=false}
}

@Composable fun Line(mod:Modifier,id:String,title:String,sub:String,list:LazyListState,ids:List<String>,
    move:(String,String)->Unit,edit:()->Unit,complete:(()->Unit)?) {
    var offset by remember { mutableFloatStateOf(0f) }
    var drag by remember { mutableFloatStateOf(0f) }
    val action by rememberUpdatedState(complete)
    val scope=rememberCoroutineScope()
    val swipe=if(complete==null) Modifier else Modifier.pointerInput(id) {
        detectHorizontalDragGestures(onDragEnd={if(offset>72.dp.toPx()) action?.invoke();offset=0f},
            onDragCancel={offset=0f}) { _,dx->offset=(offset+dx).coerceIn(0f,120.dp.toPx()) }
    }
    Row(mod.fillMaxWidth().graphicsLayer { translationX=offset;translationY=drag }.then(swipe)
        .background(if(drag!=0f) soft else Color.Transparent,round),verticalAlignment=Alignment.CenterVertically) {
        if(complete!=null) IconButton(complete,Modifier.semantics {contentDescription="完成 $title"}) {
            Box(Modifier.size(22.dp).border(1.7.dp,primary,CircleShape))
        }
        Column(Modifier.weight(1f).clickable(onClick=edit).padding(vertical=14.dp)) {
            Text(title,fontSize=18.sp,lineHeight=26.sp)
            if(sub!="") Text(sub,fontSize=12.sp,color=muted)
        }
        val ink=muted
        Canvas(Modifier.size(44.dp,52.dp).semantics { contentDescription="拖动排序" }.pointerInput(ids) {
            var start=0f
            var scrolled=0f
            detectDragGestures(onDragStart={
                start=list.layoutInfo.visibleItemsInfo.firstOrNull { it.key==id }?.let { it.offset+it.size/2f } ?: 0f
                scrolled=0f
            },onDragCancel={drag=0f},onDragEnd={
                val y=start+drag-scrolled
                val to=list.layoutInfo.visibleItemsInfo.filter { it.key in ids }.minByOrNull { kotlin.math.abs(it.offset+it.size/2f-y) }
                drag=0f
                if(to!=null && to.key!=id) move(id,to.key as String)
            }) { change,delta ->
                change.consume()
                drag+=delta.y
                val y=start+drag-scrolled
                if(y>list.layoutInfo.viewportEndOffset-60 || y<60) scope.launch { scrolled+=list.scrollBy(delta.y) }
            }
        }) {
            for(i in -1..1) for(j in 0..1) drawCircle(ink,1.5.dp.toPx(),center+androidx.compose.ui.geometry.Offset((j*6-3).dp.toPx(),(i*6).dp.toPx()))
        }
    }
}

@Composable fun Fold(label:String,expanded:Boolean,toggle:()->Unit) {
    HorizontalDivider(color=muted.copy(alpha=.15f))
    Row(Modifier.fillMaxWidth().clickable(onClick=toggle).padding(vertical=17.dp)) {
        Text(label,Modifier.weight(1f),color=muted,fontWeight=FontWeight.Medium)
        Text(if(expanded) "−" else "＋",color=muted)
    }
}
@Composable fun ActionRow(label:String,action:String,faint:Boolean=false,tap:()->Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical=3.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f),color=if(faint) muted else LocalContentColor.current,
            textDecoration=if(faint) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
        TextButton(tap) { Text(action) }
    }
}
fun weekdays(days:Int)=if(days==127) "每天" else "周"+"一二三四五六日".filterIndexed { i,_->days and (1 shl i)!=0 }.toList().joinToString("、")

@Composable fun Edit(b:Book,e:Editor,close:()->Unit) {
    val c=LocalContext.current
    val r=e.rule
    val t=e.task
    val fixed=e.day=="rules"
    var title by remember { mutableStateOf(r?.title ?: t?.title ?: "") }
    var days by remember { mutableIntStateOf(r?.days ?: 127) }
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val save:()->Unit={
        if(!busy && valid(title.trim()) && days!=0) {
            busy=true
            Store.submit(c,action={
                require(b.meta.epoch==meta.epoch && (fixed || today==b.today && e.day in listOf(today,tomorrow))) { "日期已更新，请重新打开" }
                when {
                    fixed -> save(r,title.trim(),days,r?.status ?: ACTIVE)
                    t!=null -> edit(t,title.trim())
                    else -> add(title.trim(),e.day)
                }
            }) { busy=false; if(it==null) close() else c.say(it) }
        }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=20.dp,vertical=12.dp).navigationBarsPadding()) {
        Text(when {e.first->"第一件每天要做的事";fixed->"每日固定";t?.template!=null->"仅修改今日";e.day==b.today->"今日任务";else->"明日任务"},fontSize=23.sp,fontWeight=FontWeight.Bold)
        if(t!=null && t.title.length>18) Text(t.title,color=muted,modifier=Modifier.padding(top=8.dp))
        Spacer(Modifier.height(8.dp))
        Entry(title,{title=it},save,true)
        if(fixed) {
            Text("重复  ·  "+weekdays(days),color=muted)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                "一二三四五六日".forEachIndexed { i,ch ->
                    val mask=1 shl i
                    Box(Modifier.weight(1f).padding(2.dp).height(46.dp).clip(round).background(if(days and mask!=0) soft else Color.Transparent)
                        .clickable {days=days xor mask},contentAlignment=Alignment.Center) {Text(ch.toString())}
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
            if(r!=null || t!=null) TextButton({ confirm=true }) {Text(if(t?.template!=null) "今日跳过" else "删除",color=MaterialTheme.colorScheme.error)}
            else TextButton(close) { Text(if(e.first) "稍后设置" else "取消") }
            if(r!=null) TextButton({c.send(b,{save(r,r.title,r.days,if(r.status==ACTIVE) PAUSED else ACTIVE)},close)}) {Text(if(r.status==ACTIVE) "暂停" else "恢复")}
            Spacer(Modifier.weight(1f))
            Button(save,enabled=!busy && valid(title.trim()) && days>0) {Text("保存")}
        }
    }
    if(confirm) AlertDialog(onDismissRequest={confirm=false},text={Text(when {
        r!=null -> "删除此固定任务？今天尚未完成的对应任务也会移除。"
        t?.template!=null -> "仅今天跳过这项任务？"
        else -> "删除这项临时任务？"
    })},confirmButton={TextButton({ c.send(b,{
        if(r!=null) save(r,r.title,r.days,DELETED) else change(t!!,if(t.template==null) REMOVED else SKIP)
    },close) }) { Text("确认") }},dismissButton={TextButton({confirm=false}) {Text("取消")}})
}
