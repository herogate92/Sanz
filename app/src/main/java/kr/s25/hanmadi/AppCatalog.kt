package kr.s25.hanmadi

/** Identity is the launcher component, including aliases that share a package. */
data class LauncherApp @JvmOverloads constructor(
    override val title: String, val pkg: String, val activity: String,
    internal val source: LabelSource? = null
) : OpenTarget {
    // Only populated by the package manager. A translated string may change
    // between discovery and launch without changing the installed launcher.
    data class LabelSource(val uid: Int, val apk: String, val resource: Int)

    internal fun matchesForLaunch(current: LauncherApp): Boolean {
        if (pkg != current.pkg || activity != current.activity || source != current.source) return false
        if (title == current.title) return true
        val label = source ?: return false
        return label.resource != 0 && label.apk.isNotBlank() && label.uid >= 0 &&
            AppMission.eligible(this) && AppMission.eligible(current)
    }

    override val apps = listOf(pkg)
    override val description get() = "$title 열기 · $pkg\n앱 안에서 누르거나 입력하지 않아요."
}

class AppCatalog(entries: List<LauncherApp>) {
    val entries = entries.filter { it.pkg != Routes.SELF && it.title.isNotBlank() }
        .distinctBy { it.pkg to it.activity }
    private val names = this.entries.associateWith { app ->
        listOf(key(app.title)) + aliases[app.pkg].orEmpty()
    }

    /** Partial matches are for browsing only. A command must identify one whole name. */
    fun search(query: String): List<LauncherApp> {
        val term = key(query)
        return entries.filter { app -> names.getValue(app).any { term in it } }
    }

    /** Hints for the model, never an executable plan. Prefer the longest overlapping app name. */
    internal fun mentioned(request: String): List<LauncherApp> {
        val line = key(request)
        val found = entries.flatMap { app -> names.getValue(app).filter { it.length >= 2 && it in line }.map { app to it } }
        return found.filter { (_,word) -> found.none { (_,longer) -> word.length < longer.length && word in longer } }
            .map { it.first }.distinct()
    }

    internal fun named(label: String) = entries.filter { key(label) in names.getValue(it) }

    /** Automatic execution requires a complete name at the start, not a substring in the goal. */
    internal fun addressed(request: String, app: LauncherApp): Boolean {
        val line = request.trim().lowercase()
        val compact = key(line)
        return names[app].orEmpty().any { name ->
            if (name.length < 2 || !compact.startsWith(name)) return@any false
            val tail = line.afterName(name.length)
            tail.firstOrNull()?.isWhitespace() == true || appSuffix.containsMatchIn(key(tail))
        }
    }

    private fun String.afterName(length: Int): String {
        var count = 0
        for (i in indices) if (!this[i].isWhitespace() && ++count == length) return substring(i + 1)
        return ""
    }

    fun matches(compact: String): List<LauncherApp> {
        val raw = open.matchEntire(compact)?.groupValues?.get(1) ?: return emptyList()
        if (invalid.containsMatchIn(raw)) return emptyList()
        // A label may itself end in 앱 or a particle. Prefer the complete name.
        val noun = particle.replace(raw, "")
        for (name in listOf(raw, noun, suffix.replace(noun, "")).distinct()) {
            if (name.isEmpty()) continue
            val found = entries.filter { name in names.getValue(it) }
            if (found.isNotEmpty()) return found
        }
        return emptyList()
    }

    fun resolve(compact: String): OpenTarget? {
        val fixed = Destination.parse(compact)
        if (fixed?.settings == true || fixed == Destination.CALCULATOR) return fixed
        val candidates = matches(compact)
        if (candidates.isEmpty()) return fixed
        return candidates.singleOrNull()
    }

    companion object {
        private fun key(text: String) = text.lowercase().filterNot(Char::isWhitespace)
        private val appSuffix = Regex("^(?:앱|어플)?(?:에서|으로|로|을|를|열|켜|실행|들어가|보여|검색|찾아)")
        private val open = Regex("(.+?)(?:열어|열기|켜|켜기|실행(?:해|시켜|하기)?|띄워|보여|들어가)(?:줘|주세요|줄래요?|봐|봐줘)?")
        private val particle = Regex("(?:을|를)?(?:좀)?$")
        private val suffix = Regex("(?:어플리케이션|애플리케이션|어플|앱)$")
        private val invalid = Regex("://|[/\\\\]|^[a-z][a-z0-9_]*(?:\\.[a-z][a-z0-9_]*){2,}$|그리고|그다음|열고|켜고|실행하고|하지마|바꿔|꺼줘")
        fun isOpenRequest(input: String) = open.matches(key(input).trimEnd('!', '.', '?'))

        // Localized or spoken names only select among real, visible launcher entries.
        private val aliases = mapOf(
            "com.google.android.youtube" to listOf("유튜브", "유투브", "youtube"),
            "com.google.android.apps.youtube.music" to listOf("유튜브뮤직", "유튜브음악", "youtubemusic"),
            ReadingPosition.FEEDER to listOf("피더","feeder"),
            ReadingPosition.SAVE to listOf("세이브","세이브뉴스","save"),
            ReadingPosition.READEST to listOf("리디스트","리데스트","리드이스트","readest"),
            "com.android.chrome" to listOf("크롬", "구글크롬", "chrome"),
            "com.google.android.googlequicksearchbox" to listOf("구글", "google"),
            "com.android.vending" to listOf("플레이스토어", "구글플레이스토어", "구글플레이", "playstore"),
            "com.google.android.gm" to listOf("지메일", "gmail"),
            "com.google.android.apps.docs" to listOf("구글드라이브", "드라이브", "googledrive"),
            "com.android.settings" to listOf("설정", "휴대폰설정", "settings"),
            "com.android.camera2" to listOf("카메라", "camera"),
            "com.sec.android.app.camera" to listOf("카메라", "camera"),
            "com.google.android.GoogleCamera" to listOf("카메라", "camera"),
            "com.google.android.apps.maps" to listOf("구글맵", "구글지도", "googlemaps"),
            "com.kakao.talk" to listOf("카카오톡", "카톡", "kakaotalk"),
            "net.daum.android.map" to listOf("카카오맵", "카카오지도"),
            "com.nhn.android.search" to listOf("네이버", "naver"),
            "com.nhn.android.nmap" to listOf("네이버지도", "navermap"),
            "com.instagram.android" to listOf("인스타", "인스타그램", "instagram"),
            "com.samsung.android.app.notes" to listOf("삼성노트", "samsungnotes"),
            "com.sec.android.app.sbrowser" to listOf("삼성인터넷", "인터넷"),
            "com.spotify.music" to listOf("스포티파이", "spotify"),
            "com.netflix.mediaclient" to listOf("넷플릭스", "netflix"),
            "com.openai.chatgpt" to listOf("챗지피티", "챗gpt", "chatgpt")
        ) + Routes.clocks.associateWith { listOf("시계","clock") }
        val EMPTY = AppCatalog(emptyList())
    }
}
