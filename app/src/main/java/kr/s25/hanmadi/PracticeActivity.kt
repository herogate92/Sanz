package kr.s25.hanmadi

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*

/** Deliberately offline, empty on each launch. The same accessibility loop drives this and other apps. */
class PracticeActivity : Activity() {
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun surface(hex: String) = GradientDrawable().apply {
        cornerRadius = dp(16).toFloat()
        setColor(Color.parseColor(hex))
    }
    private fun LinearLayout.add(view: View, gap: Int = 10, grow: Boolean = false) {
        addView(view, LinearLayout.LayoutParams(MATCH_PARENT, if (grow) 0 else WRAP_CONTENT, if (grow) 1f else 0f)
            .apply { topMargin = dp(gap) })
    }
    private fun textView(line: String, size: Int, bold: Boolean = false) = TextView(this).apply {
        text = line
        textSize = size.toFloat()
        setTextColor(Color.parseColor(if (bold) "#121F3E" else "#475D7E"))
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }
    private fun pane(title: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background=SanzSurface(this@PracticeActivity,SanzSurface.Kind.CHAT,false)
        setPadding(dp(22), dp(76), dp(22), dp(14))
        add(textView("SANZ    ·    도시 연습장", 14, true))
        add(textView(title, 26, true))
    }
    private fun button(label: String, onPress: () -> Unit) = Button(this, null, 0).apply {
        text = label
        isAllCaps = false
        textSize = 17f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setTypeface(typeface, Typeface.BOLD)
        minHeight = dp(54)
        background = surface("#235DF3")
        setOnClickListener { onPress() }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val query = EditText(this).apply {
            id = R.id.practice_query
            hint = "도시 이름"
            setSingleLine(true)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            background = surface("#FFFFFF")
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            isSaveEnabled = false
        }
        setContentView(pane("어디로 떠날까요?").apply {
            add(textView("목록에서 도시 카드를 찾아 열어 보세요.", 16).apply { id = R.id.practice_form })
            add(query, 22)
            add(button("목록에서 찾기") {
                val city = query.text.toString().trim()
                if (city in Routes.cities) results(city)
                else Toast.makeText(this@PracticeActivity, "목록의 도시 이름을 입력하세요.", Toast.LENGTH_SHORT).show()
            }.apply { id = R.id.practice_search })
            add(textView(Routes.cities.joinToString("  ·  "), 15), 18)
        })
    }
    private fun results(city: String) {
        val cards = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            Routes.cities.forEachIndexed { i, name ->
                add(button(name) { detail(name) }.apply {
                    id = R.id.practice_card
                    minHeight = dp(124)
                    gravity = Gravity.CENTER_VERTICAL or Gravity.START
                    setPadding(dp(26), 0, dp(26), 0)
                    textSize = 22f
                    background = surface(listOf("#235DF3", "#204793", "#5150AA")[i % 3])
                })
            }
        }
        setContentView(pane("도시 목록").apply {
            add(textView(city, 17, true).apply { id = R.id.practice_results })
            add(ScrollView(this@PracticeActivity).apply {
                id = R.id.practice_list
                addView(cards)
            }, 12, true)
        })
    }

    private fun detail(name: String) {
        val sights = listOf("한강과 북촌", "광안리와 영도", "경포호와 안목해변", "대릉원과 월정교",
            "오동도와 돌산", "한옥마을과 경기전", "오름과 바닷길", "영금정과 청초호",
            "개항장과 송도", "한밭수목원과 유성", "무등산과 양림동", "태화강과 간절곶")
        setContentView(pane("선택한 도시").apply {
            add(textView(name, 34, true).apply {
                id = R.id.practice_detail
                setPadding(dp(24), dp(38), dp(24), dp(38))
                background = surface("#CFDFFF")
            }, 22)
            add(textView(sights[Routes.cities.indexOf(name)], 21, true), 20)
            add(textView("도시 카드를 열었습니다. 입력한 내용은 저장하지 않아요.", 16))
            add(button("샌즈로 돌아가기") { finish() }, 26)
        })
    }
}
