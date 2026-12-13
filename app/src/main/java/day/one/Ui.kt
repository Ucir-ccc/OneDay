package day.one

import android.appwidget.AppWidgetManager
import android.content.*
import android.os.Bundle

import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import java.time.*
import java.time.format.DateTimeFormatter

val primary @Composable get()=MaterialTheme.colorScheme.primary
val muted @Composable get()=MaterialTheme.colorScheme.onSurfaceVariant
val soft @Composable get()=MaterialTheme.colorScheme.primaryContainer
val round=RoundedCornerShape(24.dp)
fun Context.say(s:String) = Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
fun Context.send(b:Book, op:Book.()->Unit, success:()->Unit={}) {
    Store.submit(this,action={
        require(today==b.today && meta.epoch==b.meta.epoch) { "日期或数据已变更，请重新确认" }
        op()
    }) { if(it==null) success() else say(it) }
}

@Composable fun Paper(b:Book?, content:@Composable ()->Unit) {
    val dark=when(b?.meta?.theme) { 1->false; 2->true; else->isSystemInDarkTheme() }
    val bg=if(dark) Color(0xff14211e) else Color(0xfffbfaf5)
    val main=if(dark) Color(0xffa3dfbe) else Color(0xff23654e)
    val tint=if(dark) Color(0xff27463a) else Color(0xffdfefe2)
    val ink=if(dark) Color(0xffedf4ed) else Color(0xff1b3028)
    val scheme=(if(dark) darkColorScheme() else lightColorScheme()).copy(
        primary=main,background=bg,surface=bg,onBackground=ink,onSurface=ink,
        surfaceContainer=bg,surfaceContainerHigh=bg,surfaceContainerLow=bg,surfaceContainerLowest=bg,primaryContainer=tint,onPrimaryContainer=ink,
        secondaryContainer=tint,onSecondaryContainer=ink,onPrimary=bg,
        onSurfaceVariant=if(dark) Color(0xffc1cfc6) else Color(0xff57685e))
    MaterialTheme(colorScheme=scheme,content=content)
}

open class Screen:ComponentActivity() {
    override fun onResume() { super.onResume(); Store.submit(this) }
    @Composable fun Root(quick:Boolean=false, body:@Composable (Book)->Unit) {
        val book by Store.state.collectAsState()
        val warning by Store.warning.collectAsState()
        val b=book
        LaunchedEffect(b?.meta?.end) {
            if(b!=null) {
                delay((b.meta.end-System.currentTimeMillis()).coerceAtLeast(500))
                Store.submit(this@Screen)
            }
        }
        Paper(b) {
            Surface(shape=if(quick) round else RectangleShape) {
                if(b!=null) body(b)
                else Box(Modifier.fillMaxWidth().height(180.dp),contentAlignment=Alignment.Center) {
                    CircularProgressIndicator()
                }
                if(warning!=null) AlertDialog(onDismissRequest={ Store.warning.value=null },
                    text={Text(warning!!)},confirmButton={TextButton({Store.submit(this@Screen)}) { Text("重试") }})
            }
        }
    }
}
class MainActivity:Screen() {
    private var request by mutableIntStateOf(0)
    override fun onNewIntent(next: Intent) {
        super.onNewIntent(next)
        setIntent(next)
        request++
    }
    override fun onCreate(s:Bundle?) {
        super.onCreate(s)
        enableEdgeToEdge()
        setContent { Root { b -> key(request) { Home(b,intent.getIntExtra("tab",0).coerceIn(0,2)) } } }
    }
}
class Quick:Screen() {
    override fun onCreate(s:Bundle?) {
        super.onCreate(s)
        val p=intent.data?.pathSegments.orEmpty()
        if(p.size!=4) { finish(); return }
        setFinishOnTouchOutside(true)
        setContent { Root(true) { b ->
            val next=p.last()=="1"
            val original=p[1]
            var title by remember { mutableStateOf("") }
            var busy by remember { mutableStateOf(false) }
            val target=if(next) b.tomorrow else b.today
            val shifted=original!=b.today || p[0]!=b.meta.epoch
            if(p[2]=="carry") {
                if(shifted || b.yesterday().isEmpty()) LaunchedEffect(Unit){ finish() }
                else Carry(b) { finish() }
            } else Column(Modifier.padding(22.dp)) {
                Text(if(next) "添加到明日" else "添加到今日",fontSize=22.sp,fontWeight=FontWeight.Bold)
                Text(target,color=muted,modifier=Modifier.padding(vertical=8.dp))
                val save:()->Unit={
                    if(!busy && valid(title.trim())) {
                        busy=true
                        sendQuick(b,target,title.trim()) { busy=false }
                    }
                }
                Entry(title,{title=it},{if(!shifted) save() else say("请确认新的目标日期")},true)
                if(shifted) Text("日期或数据已变化，确认添加至 $target？",color=primary)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
                    TextButton({finish()}) { Text("取消") }
                    Button(onClick=save,enabled=!busy && valid(title.trim())) { Text(if(shifted) "确认添加" else "保存") }
                }
            }
        } }
    }
    private fun sendQuick(b:Book,d:String,title:String,failed:()->Unit) {
        Store.submit(this,action={
            require(today==b.today && meta.epoch==b.meta.epoch) { "日期已更新，请重新确认" }
            add(title,d)
        }) { if(it==null) finish() else { failed(); say(it) } }
    }
}

@Composable fun Entry(s:String,set:(String)->Unit,save:()->Unit,focus:Boolean=false,placeholder:String="写下任务…") {
    val req=remember { FocusRequester() }
    val keyboard=LocalSoftwareKeyboardController.current
    OutlinedTextField(s,{set(it)},Modifier.fillMaxWidth().focusRequester(req),singleLine=true,
        shape=RoundedCornerShape(18.dp),placeholder={Text(placeholder)},
        isError=s.isNotEmpty() && !valid(s.trim()),
        supportingText={if(s.isNotEmpty() && !valid(s.trim())) Text("请输入 1 至 100 个字符，不含换行")},
        keyboardOptions=KeyboardOptions(imeAction=ImeAction.Done),
        keyboardActions=KeyboardActions(onDone={ if(valid(s.trim())) save() }))
    LaunchedEffect(Unit) { if(focus) { req.requestFocus(); delay(150); keyboard?.show() } }
}

@Composable fun Carry(b:Book,close:()->Unit) {
    val c=LocalContext.current
    val items=b.yesterday()
    var ids by remember { mutableStateOf(items.map { it.id }.toSet()) }
    Column(Modifier.padding(20.dp).navigationBarsPadding()) {
        Text("昨日未完成",fontSize=22.sp,fontWeight=FontWeight.Bold)
        LazyColumn(Modifier.heightIn(max=320.dp)) {
            items(items) { t ->
                Row(Modifier.fillMaxWidth().clickable { ids=if(t.id in ids) ids-t.id else ids+t.id },
                    verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(t.id in ids,null,Modifier.padding(12.dp))
                    Text(t.title)
                }
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            TextButton({ c.send(b,{meta.dismissed=true},close) }) { Text("全部忽略") }
            Button({ c.send(b,{carry(ids)},close) },enabled=ids.isNotEmpty()) { Text("顺延 ${ids.size} 项") }
        }
    }
}

@Composable fun Glyph(index:Int) {
    val color=LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        val w=size.width
        val p=w/12
        fun line(x:Float,y:Float,a:Float,b:Float) = drawLine(color,Offset(x*w,y*w),Offset(a*w,b*w),p,StrokeCap.Round)
        when(index) {
            0 -> {
                drawRoundRect(color,Offset(w*.1f,w*.1f),Size(w*.8f,w*.8f),CornerRadius(w*.22f),style=Stroke(p))
                line(.3f,.49f,.44f,.64f); line(.44f,.64f,.71f,.35f)
            }
            1 -> {
                line(.08f,.75f,.92f,.75f);line(.23f,.92f,.77f,.92f)
                drawArc(color,180f,180f,false,Offset(w*.24f,w*.43f),Size(w*.52f,w*.52f),style=Stroke(p))
                line(.5f,.1f,.5f,.23f);line(.1f,.26f,.2f,.36f);line(.9f,.26f,.8f,.36f)
            }
            2 -> {
                drawArc(color,45f,275f,false,Offset(w*.12f,w*.12f),Size(w*.76f,w*.76f),style=Stroke(p))
                line(.79f,.08f,.79f,.3f);line(.79f,.3f,.57f,.3f)
                line(.5f,.36f,.5f,.53f);line(.5f,.53f,.62f,.61f)
            }
            3 -> for(i in 0..2) {
                val y=.2f+i*.3f
                line(.1f,y,.9f,y)
                drawCircle(color,w*.11f,Offset(w*if(i==1) .68f else .32f,w*y))
            }
            4 -> {line(.1f,.5f,.9f,.5f);line(.5f,.1f,.5f,.9f)}
            else -> { line(.12f,.5f,.85f,.5f);line(.12f,.5f,.44f,.2f);line(.12f,.5f,.44f,.8f) }
        }
    }
}
