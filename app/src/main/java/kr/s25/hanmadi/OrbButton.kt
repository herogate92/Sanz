package kr.s25.hanmadi

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView

/** Keep the tap target fixed as the orb pulses. The caption belongs to the same button. */
internal class OrbButton(context: Context, motion: OrbMotion, private val compact: Boolean,
                         activate: () -> Unit) : FrameLayout(context) {
    private val orb = OrbView(context,motion).apply {
        scaleX = if (compact) 1.64f else 1.75f
        scaleY = scaleX
    }
    private val caption = TextView(context).apply {
        isSingleLine = true
        gravity = Gravity.CENTER
        textSize = if (compact) 12f else 13f
        setTypeface(typeface,Typeface.BOLD)
        setTextColor(Color.WHITE)
        includeFontPadding = false
        compoundDrawablePadding = context.px(4)
        setPadding(context.px(10),context.px(5),context.px(10),context.px(5))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    init {
        isFocusable = true
        clipChildren = false
        clipToPadding = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        addView(orb,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
        addView(caption,LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        setOnClickListener {
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            activate()
        }
        display(OrbMotion.Mode.IDLE,false)
    }

    fun display(mode: OrbMotion.Mode, conversation: Boolean) {
        val transcribing = mode == OrbMotion.Mode.TRANSCRIBING
        val listening = mode == OrbMotion.Mode.LISTENING
        val active = conversation || listening || transcribing
        contentDescription = when {
            conversation -> "음성 대화 끝내기"
            transcribing -> "받아쓰기 취소"
            listening -> "듣기 중단"
            else -> "음성으로 요청하기"
        }
        caption.text = when {
            conversation -> "대화 끝내기"
            transcribing -> "받아쓰는 중"
            listening -> "듣는 중"
            compact || resources.configuration.fontScale > 1.15f -> "말하기"
            else -> "눌러서 말하기"
        }
        caption.background = when {
            listening -> context.rounded("#FA005C53",18,"#78FFDD")
            transcribing -> context.rounded("#FA503392",18,"#D6BEFF")
            else -> context.rounded("#EC11264B",18,"#789EE7")
        }
        caption.setCompoundDrawablesRelative(context.symbol(
            if (active) R.drawable.ic_sanz_stop else R.drawable.ic_sanz_mic, Palette.white,14),null,null,null)
        orb.restart()
    }
}
