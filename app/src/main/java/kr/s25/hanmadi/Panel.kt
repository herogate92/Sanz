package kr.s25.hanmadi

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Small shared native controls for the two local tools. */
class Panel(private val host:Activity) {
    val dark = Palette.link
    val mint = "#E6EEFF"
    val gray = Palette.muted
    val white = Palette.white
    fun dp(n:Int) = (host.resources.displayMetrics.density*n+0.5f).toInt()
    fun bg(hex:String,radius:Int=16)=GradientDrawable().apply {
        setColor(Color.parseColor(hex))
        cornerRadius=dp(radius).toFloat()
    }
    fun stack(card:Boolean=false) = LinearLayout(host).apply {
        orientation=LinearLayout.VERTICAL
        if(card) {
            background=bg(white,21)
            setPadding(dp(16),dp(14),dp(16),dp(16))
        }
    }
    val body=stack().apply { setPadding(dp(18),dp(12),dp(18),dp(24)) }
    val scroll=ScrollView(host).apply { isFillViewport=true; background=SanzSurface(host,SanzSurface.Kind.CHAT); addView(body) }
    fun row()=LinearLayout(host).apply { gravity=Gravity.CENTER_VERTICAL }
    fun LinearLayout.put(child:View,top:Int=0,weight:Float=0f,gap:Int=0,wrap:Boolean=false) {
        val w=if(weight>0f) 0 else if(wrap) -2 else -1
        addView(child,LinearLayout.LayoutParams(w,-2,weight).apply {topMargin=dp(top);marginStart=dp(gap)})
    }
    fun text(line:String,size:Int=15,color:String=gray,bold:Boolean=false)=TextView(host).apply {
        text=line
        textSize=size.toFloat()
        setTextColor(Color.parseColor(color))
        if (bold) setTypeface(typeface,Typeface.BOLD)
        setLineSpacing(dp(3).toFloat(),1f)
        isSaveEnabled=false
        importantForContentCapture=View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
    }
    fun button(line:String,fill:String=mint,color:String=dark,action:()->Unit)=Button(host,null,0).apply {
        text=line
        textSize=15f
        gravity=Gravity.CENTER
        setTextColor(Color.parseColor(color))
        isAllCaps=false
        setTypeface(typeface,Typeface.BOLD)
        minimumHeight=dp(49)
        minimumWidth=dp(48)
        setPadding(dp(9),dp(7),dp(9),dp(7))
        background=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x22235DF3),bg(fill,14),null)
        setOnClickListener { action() }
    }
    fun entry(placeholder:String,limit:Int) = EditText(host).apply {
        hint=placeholder
        textSize=16f
        setTextColor(Color.parseColor("#101A32"))
        setHintTextColor(Color.parseColor("#53698C"))
        gravity=Gravity.CENTER_VERTICAL
        inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        isSingleLine=true
        imeOptions=EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        filters=arrayOf(InputFilter.LengthFilter(limit))
        background=bg("#F7FAFF",13).apply{setStroke(dp(1),Color.parseColor("#C8D8FA"))}
        setPadding(dp(12),dp(10),dp(12),dp(10))
        minHeight=dp(55)
        isSaveEnabled=false
        importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO
        importantForContentCapture=View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
    }
    fun header(title:String, close:String, action:()->Unit) = row().apply {
        setPadding(dp(12),dp(5),dp(14),dp(6))
        addView(host.orb(),LinearLayout.LayoutParams(dp(54),dp(54)))
        put(text(title,19,white,true).apply { isAccessibilityHeading=true },weight=1f,gap=2)
        put(button(close,"#213456",white,action),wrap=true,gap=6)
    }
    fun page(title:String, close:String, footer:View?=null, action:()->Unit) = stack().apply {
        setBackgroundColor(Color.parseColor(Palette.midnight))
        put(header(title,close,action))
        addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        if(footer!=null) put(footer)
    }
    fun Activity.privateScreen() {
        if (android.os.Build.VERSION.SDK_INT>=33) setRecentsScreenshotEnabled(false)
    }
}
