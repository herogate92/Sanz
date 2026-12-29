package kr.s25.hanmadi

/** A built-in destination or a launcher entry returned by Android. Neither accepts a URI. */
sealed interface OpenTarget {
    val title: String
    val apps: List<String>
    val settings: Boolean get() = false
    val description: String get() = if (settings) "$title 화면을 열어요. 값은 바꾸지 않아요."
        else "$title 앱을 열어요. 앱 안에서 조작하지 않아요."
}

enum class Destination(override val title: String, val words: List<String>, override val apps: List<String> = listOf(Routes.SETTINGS)) : OpenTarget {
    DISPLAY("디스플레이 설정", listOf("화면밝기","디스플레이","화면")),
    WIFI("Wi-Fi 설정",listOf("와이파이","wi-fi","wifi")),
    SOUND("소리 설정",listOf("소리","사운드","소리및진동")),
    STORAGE("저장 공간 설정",listOf("저장공간","저장소","기기저장공간")),
    BLUETOOTH("블루투스 설정",listOf("블루투스","bluetooth")),
    BATTERY("절전 모드 설정",listOf("절전모드","배터리절약","배터리세이버")),
    DATE("날짜와 시간 설정", listOf("날짜와시간","날짜및시간","시간")),
    CLOCK("시계",listOf("시계"), Routes.clocks),
    CALCULATOR("계산기",listOf("계산기"),Routes.calculator + Routes.SELF),
    CALENDAR("캘린더",listOf("캘린더","달력","일정표"),listOf("com.samsung.android.calendar","com.google.android.calendar","com.android.calendar")),
    FILES("파일",listOf("내파일","파일","파일관리자"),listOf("com.sec.android.app.myfiles","com.google.android.apps.nbu.files","com.google.android.documentsui","com.android.documentsui")),
    MAPS("지도",listOf("지도","구글지도"),listOf("com.google.android.apps.maps")),
    GALLERY("갤러리",listOf("갤러리","사진첩","포토"),listOf("com.sec.android.gallery3d","com.google.android.apps.photos","com.android.gallery3d"));

    override val settings get() = apps.singleOrNull() == Routes.SETTINGS
    companion object {
        private val open = Regex("(.+?)(?:설정|앱)?(?:화면|메뉴)?(?:을|를)?(?:열어|실행해|띄워|보여)(?:줘|주세요|줄래)?")
        fun parse(compact: String): Destination? {
            val term = open.matchEntire(compact.lowercase())?.groupValues?.get(1) ?: return null
            return entries.firstOrNull { term in it.words }
        }
    }
}
