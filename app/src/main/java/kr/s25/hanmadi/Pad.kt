package kr.s25.hanmadi

/** The built-in pad accepts a single signed integer expression, never arbitrary code. */
class Pad {
    var display = "0"
        private set
    private var answered = false

    fun press(label: String) {
        when {
            label == "C" -> { display="0"; answered=false }
            label == "⌫" -> {
                display=display.dropLast(1).takeUnless { it.isEmpty() || it=="-" } ?: "0"
                answered=false
            }
            label == "=" -> {
                val terms=Regex("(-?[0-9]{1,9})([+×−])([0-9]{1,9})").matchEntire(display)?.groupValues ?: return
                val a=terms[1].toLong()
                val b=terms[3].toLong()
                display=when(terms[2]) { "+" -> a+b; "−" -> a-b; else -> a*b }.toString()
                answered=true
            }
            label in setOf("+","−","×") -> {
                if (!Regex("-?[0-9]{1,9}").matches(display)) return
                display+=label
                answered=false
            }
            label.length==1 && label.first() in '0'..'9' -> {
                if(answered || display=="0") display=""
                if (display.takeLastWhile { it in '0'..'9' }.length >= 9) return
                display+=label
                answered=false
            }
        }
    }
}
