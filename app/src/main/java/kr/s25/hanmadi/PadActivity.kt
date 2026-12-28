package kr.s25.hanmadi

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class PadActivity : Activity() {
    private val pad=Pad()
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val output=TextView(this).apply {
            id=R.id.formula
            text=pad.display
            textSize=44f
            gravity=Gravity.END or Gravity.CENTER_VERTICAL
            setTypeface(typeface,Typeface.BOLD)
            setTextColor(Color.parseColor("#103E3A"))
            setAutoSizeTextTypeUniformWithConfiguration(16,46,2,android.util.TypedValue.COMPLEX_UNIT_SP)
            maxLines=1
            setPadding(dp(12),0,dp(12),0)
        }
        val root=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(18),dp(76),dp(18),dp(20))
            addView(TextView(this@PadActivity).apply {
                text="샌즈    /    내장 계산기"
                setTextColor(Color.parseColor("#0D574D"))
                setTypeface(typeface,Typeface.BOLD)
                textSize=17f
            })
            addView(output,LinearLayout.LayoutParams(-1,0,1.4f))
        }
        for (row in listOf("789×","456−","123+","C0⌫=")) {
            val line=LinearLayout(this)
            for(c in row) {
                val key=c.toString()
                val color=when(c) {
                    '=' -> "#135F54"
                    '⌫','C' -> "#FCEBE9"
                    '×','−','+' -> "#D3EFE6"
                    else -> "#FFFFFF"
                }
                val button=Button(this,null,0).apply {
                    text=key
                    setTypeface(typeface,Typeface.BOLD)
                    textSize=24f
                    gravity=Gravity.CENTER
                    setTextColor(Color.parseColor(if(c=='=') "#FFFFFF" else "#143D3A"))
                    background=GradientDrawable().apply { setColor(Color.parseColor(color)); cornerRadius=dp(23).toFloat() }
                    setOnClickListener { pad.press(key); output.text=pad.display }
                }
                line.addView(button,LinearLayout.LayoutParams(0,-1,1f).apply { setMargins(dp(5),dp(5),dp(5),dp(5)) })
            }
            root.addView(line,LinearLayout.LayoutParams(-1,0,1f))
        }
        setContentView(root)
    }
}
