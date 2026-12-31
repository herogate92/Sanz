package kr.s25.hanmadi

/** Permission to start this request only. Never authorizes a PhoneCall or a setup action. */
internal object AutoApproval {
    const val KEY = "autoApproveTasks"

    // A name in an ordinary question, a quoted sentence or a negative command isn't an instruction.
    private val action = Regex("(?:열어|열기|켜|실행해|실행|들어가|보여|찾아|찾기|검색해?|요약해?|알려|읽어|이동해|" +
        "내려|올려|스크롤해|정리해|재생해|들려|틀어|눌러|넘겨|보내|전송해)(?:줘|주세요|줄래요?|봐)?$")
    private val manual = Regex("하지|말아|취소|중지|그만|멈춰|말고|말자|열지|찾지|보이지|아니|안해|마세요|" +
        "권한|인증|암호|비밀번호|설치|결제|구매|삭제|제거|로그인|계좌|송금|주문|탈퇴|가입|구독|저장해|등록해|동의|허용|공유|게시|업로드|다운로드|" +
        "payment|password|install|delete|permission|upload|purchase|login|https?://|[<>|]")

    internal fun hasActionEnding(compact: String) = action.containsMatchIn(compact)

    private fun clearRequest(request: String): Boolean {
        if (!PhoneTools.validAction(request)) return false
        val command = Planner.compact(request)
        return !manual.containsMatchIn(command) && hasActionEnding(command) &&
            (Planner.allowed(request) || PhoneTools.sendRequested(request))
    }

    /** The selected app must come from the user's picker, never from a previous model proposal. */
    fun targets(request: String, app: LauncherApp, catalog: AppCatalog, picked: LauncherApp?): Boolean {
        if (!clearRequest(request) || app !in catalog.entries || !AppMission.eligible(app) ||
            catalog.named(app.title).singleOrNull() != app) return false
        val names = catalog.mentioned(request)
        if (names.isEmpty()) return app == picked
        if (names.singleOrNull() != app) return false
        return catalog.addressed(request,app)
    }

    /** Resolve a user-specified app before routing. Never turn an uncertain model reply into permission. */
    fun explicitPlan(request: String, catalog: AppCatalog, picked: LauncherApp?, ready: ControlSetup): Plan? {
        val names = catalog.mentioned(request)
        val app = if (names.isEmpty()) picked else names.singleOrNull()
        if (app == null || !targets(request,app,catalog,picked)) return null
        if (catalog.matches(Planner.compact(request)).singleOrNull() == app) return Plan.Direct(app)
        if (ready != ControlSetup.READY) return null
        return Plan.Phone(PhoneTask(app,request),ready)
    }

    fun allows(enabled: Boolean, request: String, plan: Plan, catalog: AppCatalog, picked: LauncherApp?,
               ready: ControlSetup, connected: Boolean): Boolean {
        if (!enabled || request.isBlank() || QuestionIntent.isQuestion(request)) return false
        return when (plan) {
            is Plan.Phone -> connected && ready == ControlSetup.READY && plan.setup == ready &&
                plan.task.request == request && targets(request,plan.task.app,catalog,picked)
            is Plan.Control -> connected && plan.mayStart(ready) &&
                targets(request,plan.mission.app,catalog,picked) &&
                (request.trimEnd('!','.') == plan.mission.goal ||
                    AppMission.split(request,catalog)?.second?.trimEnd('!','.') == plan.mission.goal)
            is Plan.Direct -> {
                val app = plan.target as? LauncherApp ?: return false
                targets(request,app,catalog,picked) && catalog.matches(Planner.compact(request)).singleOrNull() == app
            }
            Plan.Calculator -> Planner.example(request,catalog) == plan
            is Plan.Route -> connected && plan.goals.singleOrNull().let {
                it is Goal.Tab || it is Goal.Math || it is Goal.Find
            } && Planner.example(request,catalog) == plan
            else -> false
        }
    }
}
