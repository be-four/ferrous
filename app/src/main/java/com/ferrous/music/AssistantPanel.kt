package com.ferrous.music

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.InputFilter
import android.view.*
import android.view.inputmethod.EditorInfo
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

internal class AssistantPanel(
    private val host: Activity, private val ui: Design, private val greeting: String,
    private val privateMode: Boolean, private val history: MutableList<String>,
    private val snapshot: () -> JSONObject, private val perform: (AssistantAction) -> Unit,
    private val lookup: (List<AssistantAction>, (List<Track>,String) -> Unit) -> Unit,
    private val store: (String,List<Track>) -> Unit,
    private val remember:(List<Track>)->Unit,
    private val trackAction: (String, Track) -> Unit
) {
    private val c = ui.colors
    private val dialog = Dialog(host)
    private val chat = ui.column()
    private val scroll = ScrollView(host)
    private val field = EditText(host)
    private var busy = false
    private var request = 0
    private var active: HttpURLConnection? = null
    private var shared = false
    private fun dp(n:Int) = host.dp(n)
    private fun bottom() { scroll.post { scroll.fullScroll(View.FOCUS_DOWN) } }
    private fun pill(label:String, callback:()->Unit) = ui.button(label, action=callback).apply { minimumHeight=dp(44) }
    private val send = ui.text("↑",24,c.onAccent,true).apply {
        gravity=Gravity.CENTER
        background=ui.shape(c.accent,24)
        contentDescription="Send"
        ui.tap(this,24) { if(busy) stop() else submit(field.text.toString()) }
    }
    private fun setBusy(value:Boolean) {
        busy=value
        send.text=if(value) "■" else "↑"
        send.contentDescription=if(value) "Stop" else "Send"
    }
    private fun stop() {
        request++
        val conn=active
        active=null
        if(conn!=null)thread { runCatching { conn.disconnect() } }
        if(busy && dialog.isShowing) message("Stopped.")
        setBusy(false)
    }
    fun close() { dialog.dismiss() }
    fun show() {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root=ui.column().apply { background=ui.shape(c.bg,26); ui.pad(this,14,12) }
        val head=ui.row()
        head.addView(ImageView(host).apply { setImageResource(R.drawable.brand); clipToOutline=true; background=ui.shape(c.accent,17) },dp(34),dp(34))
        head.addView(ui.gap(9))
        head.addView(ui.text("Ferrous Assistant",16,c.ink,true),LinearLayout.LayoutParams(0,WRAP,1f))
        fun icon(glyph:String, desc:String, action:()->Unit) {
            head.addView(ui.text(glyph,23).apply { gravity=Gravity.CENTER; contentDescription=desc; ui.tap(this,22,action) },dp(44),dp(44))
        }
        icon("↺","New chat") { stop(); history.clear(); remember(emptyList()); chat.removeAllViews(); welcome() }
        icon("×","Close") { close() }
        root.addView(head)
        val consent=CheckBox(host).apply {
            text=if(privateMode) "Private listening · context off" else "Include listening context"
            textSize=13f; setTextColor(c.muted); isEnabled=!privateMode
            buttonTintList=android.content.res.ColorStateList.valueOf(c.accent)
            setOnCheckedChangeListener { _, enabled ->
                stop(); shared=enabled; history.clear(); remember(emptyList()); chat.removeAllViews(); welcome()
            }
        }
        root.addView(consent)
        scroll.addView(chat,FrameLayout.LayoutParams(MATCH,WRAP))
        root.addView(scroll,LinearLayout.LayoutParams(MATCH,0,1f))
        val quick=ui.row()
        for((label,value) in listOf("Made for me" to "list picks","Liked" to "list liked","History" to "list recent","Top songs" to "list top","Queue" to "list queue","Audio" to "open Audio studio","Cloud status" to "status")){
            quick.addView(pill(label) {
                if(!busy) {
                    if(value=="status") submit("Check Ferrous Cloud status and uptime")
                    else present(AssistantAction.parse("@fe $value"))
                }
            })
            quick.addView(ui.gap(6))
        }
        root.addView(HorizontalScrollView(host).apply { isHorizontalScrollBarEnabled=false; addView(quick) })
        root.addView(ui.gap(9))
        val bar=ui.row().apply { background=ui.shape(c.panel,26,c.line); ui.pad(this,5,4) }
        field.apply {
            background=null; hint="Ask or find music…"; setTextColor(c.ink); setHintTextColor(c.muted)
            textSize=16f; setSingleLine(true); filters=arrayOf(InputFilter.LengthFilter(700))
            imeOptions=EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            ui.pad(this,12,6)
            setOnEditorActionListener { _,id,_ -> if(id==EditorInfo.IME_ACTION_SEND&&!busy){submit(text.toString());true}else false }
        }
        bar.addView(field,LinearLayout.LayoutParams(0,WRAP,1f)); bar.addView(send,dp(44),dp(44))
        root.addView(bar)
        dialog.setContentView(root)
        dialog.setOnDismissListener { stop(); if(shared||privateMode)history.clear() }
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setDimAmount(.44f)
        }
        dialog.show()
        val metrics=host.resources.displayMetrics
        dialog.window?.setLayout(minOf(dp(530),metrics.widthPixels-dp(16)),(metrics.heightPixels*.86).toInt())
        if(ui.motion){root.alpha=0f;root.translationY=dp(28).toFloat();root.animate().alpha(1f).translationY(0f).setDuration(210).start()}
        if(history.isEmpty()) welcome() else history.forEachIndexed { i,s->message(s,i%2==0) }
        bottom()
    }
    private fun welcome(){
        message("$greeting. What would you like to hear?")
        message("Try “Make a playlist of KK and Shreya Ghoshal” or “Sort my likes by artist”. Tap a cover to play it.")
        message(if(shared) "Chat and a summary of your profile, songs, playlists and settings go to the online assistant. Turn context off to clear this chat."
            else "Chat goes to the online assistant. Listening context optionally adds profile, songs, playlists and settings. Never send keys or passwords.")
    }
    private fun message(s:String,mine:Boolean=false):TextView {
        val view=ui.text(s,14,if(mine)c.onAccent else c.ink).apply {
            setLineSpacing(0f,1.16f); setTextIsSelectable(true)
            if(mine)background=ui.shape(c.accent,18)
            ui.pad(this,if(mine)14 else 5,10)
        }
        chat.addView(view,LinearLayout.LayoutParams(WRAP,WRAP).apply { gravity=if(mine)Gravity.END else Gravity.START; topMargin=dp(5) })
        bottom()
        return view
    }
    private fun submit(input:String){
        val question=input.trim()
        if(question.isEmpty()||busy)return
        if(Regex("(?:AQ\\.|AIza)[\\w-]{25,}|sk-[\\w-]{18,}").containsMatchIn(question)){
            message("Remove the private key before sending.");return
        }
        field.setText("")
        message(question,true)
        val data=JSONObject().put("client","android-1.25").put("messages",JSONArray(history.takeLast(10)+question))
        if(shared&&!privateMode)data.put("snapshot",snapshot())
        val target=message("Thinking…")
        val id=++request
        setBusy(true)
        val conn=URL("https://ferrous-music.vercel.app/api/ferrous-support").openConnection() as HttpURLConnection
        active=conn
        thread(name="FerrousAssistant"){
            val result=runCatching {
                conn.requestMethod="POST";conn.doOutput=true;conn.instanceFollowRedirects=false
                conn.connectTimeout=8000;conn.readTimeout=33000
                conn.setRequestProperty("Content-Type","application/json")
                conn.setRequestProperty("Origin","https://ferrous-music.vercel.app")
                conn.outputStream.use { it.write(data.toString().toByteArray()) }
                if(conn.responseCode!=200)error(conn.responseCode.toString())
                val text=StringBuilder()
                conn.inputStream.bufferedReader().use { reader ->
                    val buf=CharArray(512)
                    while(true){
                        val n=reader.read(buf)
                        if(n<0)break
                        text.append(buf,0,n)
                        check(text.length<=16000)
                        val partial=text.toString().substringBefore("@").trim()
                        host.runOnUiThread { if(id==request&&partial.isNotEmpty())target.text=partial }
                    }
                }
                text.toString().trim().also { check(it.isNotEmpty()) }
            }
            conn.disconnect()
            host.runOnUiThread {
                if(id!=request||!dialog.isShowing||host.isDestroyed)return@runOnUiThread
                active=null;setBusy(false)
                val answer=result.getOrNull()
                if(answer==null){
                    target.text=if(result.exceptionOrNull()?.message=="429")"Please wait a minute and try again." else "Connection interrupted. Your music controls still work."
                    chat.addView(pill("Retry") { submit(question) });bottom()
                }else{
                    val actions=AssistantAction.parse(answer)
                    val body=answer.substringBefore("@fe ").trim().ifEmpty { "Review below." }
                    target.text=body
                    history.add(question);history.add(body.take(3000))
                    while(history.size>12)repeat(2){history.removeAt(0)}
                    present(actions);bottom()
                }
            }
        }
    }
    private fun present(actions:List<AssistantAction>){
        actions.filter { it.kind in listOf("open","do","set","taste") }.forEach { a ->
            chat.addView(pill(a.label) { if(!busy){ close();perform(a) } })
        }
        if(actions.none { it.kind in listOf("list","find","sort","save","filter") })return
        val loading=message("Finding tracks…")
        val id=++request
        setBusy(true)
        lookup(actions) { songs,label ->
            if(id==request&&dialog.isShowing&&!host.isDestroyed){
                setBusy(false);loading.text=label
                remember(songs)
                if(songs.isNotEmpty())cards(songs,actions.firstOrNull { it.kind=="save" }?.value)
            }
        }
    }
    private fun cards(tracks:List<Track>,name:String?){
        val selected=tracks.toMutableList()
        val toolbar=ui.row()
        fun applySelected(block:(List<Track>)->Unit){
            if(selected.isEmpty())message("Select at least one song.") else if(!busy){close();block(tracks.filter { it in selected })}
        }
        toolbar.addView(pill("Play") { applySelected { store("",it) } })
        toolbar.addView(ui.gap(6))
        toolbar.addView(pill(if(name==null)"Save playlist" else "Save · $name") { applySelected { store(name.orEmpty().ifEmpty { "New mix" },it) } },
            LinearLayout.LayoutParams(0,WRAP,1f))
        chat.addView(toolbar)
        val group=ui.column();chat.addView(group)
        var start=0
        fun page(){
            tracks.drop(start).take(8).forEach { track ->
                val row=ui.row().apply { ui.pad(this,0,5) }
                val tick=CheckBox(host).apply {
                    isChecked=track in selected;contentDescription="Include ${track.title}"
                    buttonTintList=android.content.res.ColorStateList.valueOf(c.accent)
                    setOnCheckedChangeListener { _,on->if(on) selected.add(track) else selected.remove(track) }
                }
                row.addView(tick,dp(38),dp(48))
                row.addView(ui.art(track.art,11),dp(50),dp(50))
                row.addView(ui.gap(9))
                val info=ui.column()
                info.addView(ui.text(track.title,13,c.ink,true).apply { maxLines=2 })
                info.addView(ui.text(listOf(track.artist,track.album).filter { it.isNotBlank() }.joinToString(" · "),12,c.muted).apply { maxLines=2 })
                row.addView(info,LinearLayout.LayoutParams(0,WRAP,1f))
                ui.tap(row,12){ if(!busy){ close();trackAction("play",track) } }
                row.addView(ui.text("•••",14,c.accent,true).apply {
                    gravity=Gravity.CENTER;contentDescription="Options for ${track.title}"
                    ui.tap(this,20){ if(!busy){close();trackAction("options",track)} }
                },dp(44),dp(48))
                group.addView(row)
            }
            start+=8
            if(start<tracks.size){
                val more=pill("Show more") { group.removeViewAt(group.childCount-1);page() }
                group.addView(more)
            }
        }
        page()
        scroll.post { scroll.scrollTo(0,(toolbar.top-dp(70)).coerceAtLeast(0)) }
    }
}
