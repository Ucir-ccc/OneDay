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

import android.app.TimePickerDialog
import android.net.Uri
import android.provider.Settings as SystemSettings
import androidx.activity.result.contract.ActivityResultContracts

@Composable fun PinDialog(b:Book,close:()->Unit) {
    val c=LocalContext.current
    val mgr=AppWidgetManager.getInstance(c)
    val provider=ComponentName(c,Today::class.java)
    var manual by remember { mutableStateOf(!mgr.isRequestPinAppWidgetSupported) }
    var requested by remember { mutableStateOf(false) }
    val exists=mgr.getAppWidgetIds(provider).isNotEmpty()
    fun exit() {
        close()
        if(b.meta.intro==1) c.send(b,{meta.intro=2})
    }
    AlertDialog(onDismissRequest=::exit,title={Text("把今日便签放到桌面")},
        text={Text(when {
            requested && exists -> "已检测到桌面上的今日便签。"
            manual || requested -> "长按桌面空白处 → 小部件 → 全部应用 → 滑到底部的安卓小部件 → 一日。若当前页空间不足，长按便签拖到空白页。不同版本入口可能不同。"
            else -> "在桌面点圆圈就能完成任务，也可以直接撤销或添加。"
        })},confirmButton={TextButton({
            if(manual || requested) exit()
            else {
                requested=runCatching { mgr.requestPinAppWidget(provider,null,null) }.getOrDefault(false)
                manual=!requested
            }
        }) {Text(if(manual || requested) "知道了" else "申请添加")}},
        dismissButton={TextButton(::exit) {Text("稍后再说")}})
}

@Composable fun SettingsPage(b:Book,pin:()->Unit) {
    val c=LocalContext.current
    val scope=rememberCoroutineScope()
    var help by remember { mutableStateOf(false) }
    var license by remember { mutableStateOf(false) }
    var restore by remember { mutableStateOf<Book?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if(uri!=null) scope.launch {
            val ok=withContext(Dispatchers.IO) { runCatching {
                val latest=checkNotNull(Store.state.value)
                checkNotNull(c.contentResolver.openOutputStream(uri,"wt")).bufferedWriter().use {it.write(encode(latest))}
            }.isSuccess }
            c.say(if(ok) "备份已保存" else "保存失败，请重试")
        }
    }
    val load=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) scope.launch {
            restore=withContext(Dispatchers.IO) { runCatching {
                checkNotNull(c.contentResolver.openInputStream(uri)).bufferedReader().use { decode(it.readText()) }
            }.getOrNull() }
            if(restore==null) c.say("文件无效或版本不支持，原数据已保留")
        }
    }
    val stamp=Instant.ofEpochMilli(b.meta.end).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
    fun clock(m:Int)="%02d:%02d".format(m/60,m%60)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom=32.dp)) {
        Section("每日安排")
        ActionRow("刷新时间",clock(b.meta.pending ?: b.meta.minute)) {
            val m=b.meta.pending ?: b.meta.minute
            TimePickerDialog(c,{_,h,min-> c.send(b,{meta.pending=(h*60+min).takeIf {it!=meta.minute}})},m/60,m%60,true).show()
        }
        Text("下次刷新  $stamp"+(b.meta.pending?.let { "\n当前 ${clock(b.meta.minute)}，新规则在此次刷新后生效" } ?: ""),color=muted,fontSize=14.sp)
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text("完成时轻振",Modifier.weight(1f))
            Switch(b.meta.haptic,{ c.send(b,{meta.haptic=it}) })
        }
        Section("应用主题")
        Choices(listOf("跟随系统","浅色","深色"),b.meta.theme) {c.send(b,{meta.theme=it})}
        Section("桌面便签")
        Choices(listOf("暖白","浅绿","深色"),b.meta.paper) {c.send(b,{meta.paper=it})}
        ActionRow("添加今日便签","查看引导",tap=pin)
        ActionRow("小组件不刷新？","HyperOS 设置") {help=true}
        Section("本地数据")
        ActionRow("导出 JSON 备份","保存") {runCatching {export.launch("OneDay-${b.today}.json")}.onFailure {c.say("无法打开文件管理器")}}
        ActionRow("覆盖恢复","选择文件") {runCatching {load.launch(arrayOf("*/*"))}.onFailure {c.say("无法打开文件管理器")}}
        Text("保留最近 30 个已结束逻辑日及未来计划。请妥善保存明文备份。",color=muted,fontSize=13.sp)
        ActionRow("一日  0.1.0","开源许可") {license=true}
    }
    if(help) AlertDialog(onDismissRequest={help=false},title={Text("小组件不刷新？")},text={
        Text("在 HyperOS 的应用管理或手机管家中找到「一日」，检查后台自启动。进入应用详情的省电策略，按需选择「无限制」。菜单名称因版本而异。\n\n强行停止后请重新打开一日，也可以点便签右上角的刷新按钮。")
    },confirmButton={TextButton({
        runCatching {c.startActivity(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:${c.packageName}")))}.onFailure {c.say("请手动进入设置 → 应用管理 → 一日")}
    }) {Text("打开应用详情")}},dismissButton={TextButton({help=false}) {Text("关闭")}})
    if(license) AlertDialog(onDismissRequest={license=false},title={Text("开源许可")},text={
        Text("AndroidX、Compose、Material 3、Room、WorkManager、Kotlin 和 Gson\nApache License 2.0\n\n"+c.assets.open("LICENSE.txt").bufferedReader().use {it.readText()},Modifier.verticalScroll(rememberScrollState()))
    },confirmButton={TextButton({license=false}) {Text("关闭")}})
    restore?.let { file ->
        AlertDialog(onDismissRequest={if(!busy) {restore=null;confirm=false}},title={Text(if(confirm) "确认覆盖本机数据？" else "备份摘要")},
            text={Text("逻辑日 ${file.today}\n模板 ${file.rules.size} 条 · 任务记录 ${file.tasks.size} 条\n\n将替换当前全部任务和设置，无法撤销。")},
            confirmButton={TextButton({
                if(!confirm) confirm=true else {
                    busy=true
                    Store.submit(c,restore=file) {
                        busy=false;restore=null;confirm=false
                        c.say(if(it==null) "已恢复" else "恢复失败，原数据已保留")
                    }
                }
            },enabled=!busy) {Text(if(confirm) "确认覆盖" else "继续")}},
            dismissButton={TextButton({restore=null;confirm=false},enabled=!busy) {Text("取消")}})
    }
}
@Composable fun Section(title:String) {
    Text(title,Modifier.padding(top=20.dp,bottom=6.dp),fontWeight=FontWeight.Bold,color=primary)
}
@Composable fun Choices(labels:List<String>,selected:Int,tap:(Int)->Unit) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i,s -> FilterChip(i==selected,{tap(i)},{Text(s)}) }
    }
}
