package kr.s25.hanmadi

/** Permission to start this request only. Never authorizes a PhoneCall or a setup action. */
internal object AutoApproval {
    const val KEY = "autoApproveTasks"

    // A name in an ordinary question, a quoted sentence or a negative command isn't an instruction.
    private val action = Regex("(?:열어|열기|켜|실행해|실행|들어가|보여|찾아|찾기|검색해?|요약해?|알려|읽어|이동해|" +
        "내려|올려|스크롤해|정리해|재생해|들려|틀어|눌러|넘겨|보내|전송해|확인해|살펴봐|보여주|읽어주|검색해주|요약해주)(?:줘|주세요|줄래요?|봐|세요|봐줘)?$")
    private val politePrefix=Regex("""^(?:(?:샌즈야?|저기|혹시|지금|먼저|그럼|그러면|이번엔|부탁인데|좀|한\s*번|빨리|바로)[\s,，]+){1,3}""")
    private val ordinary=Regex("""(?:열어|보여|찾아|검색해?|요약해?|정리해|읽어|재생해|틀어|이동해|살펴봐|확인해|스크롤해|올려|내려)(?:줘|주세요|줄래요?|봐|봐줘)?$""")
    private val embedded=Regex("""(?:에게|한테|친구가|라고|라며|말한|말했|하라|하지|누르지|열지|취소|않는|없어|예시|예제|기다려|질문|해석|번역)""")
    fun command(request: String): String = request.trim().replaceFirst(politePrefix,"")
    private val manual = Regex("하지|말아|취소|중지|그만|멈춰|말고|말자|열지|찾지|보이지|아니|안해|마세요|" +
        "권한|인증|암호|비밀번호|설치|결제|구매|삭제|제거|로그인|계좌|송금|주문|탈퇴|가입|구독|저장해|등록해|동의|허용|공유|게시|업로드|다운로드|" +
        "payment|password|install|delete|permission|upload|purchase|login|https?://|[<>|]")

    internal fun hasActionEnding(compact: String) = action.containsMatchIn(compact)

    private fun clearRequest(request: String): Boolean {
        if (!PhoneTools.validAction(request)) return false
        val command = Planner.compact(request)
        return !manual.containsMatchIn(command) && hasActionEnding(command) && EffectApproval.clear(request) &&
            (Planner.allowed(request) || PhoneTools.sendRequested(request))
    }

    /** The selected app must come from the user's picker, never from a previous model proposal. */
    fun targets(request: String, app: LauncherApp, catalog: AppCatalog, picked: LauncherApp?): Boolean {
        if (!clearRequest(request) || app !in catalog.entries || !AppMission.eligible(app) ||
            catalog.named(app.title).singleOrNull() != app) return false
        val names = catalog.mentioned(request)
        if (names.isEmpty()) return app == picked
        if (names.singleOrNull() != app) return false
        return catalog.addressed(request,app) || catalog.addressed(command(request),app)
    }

    private fun unique(app: LauncherApp, catalog: AppCatalog) =
        app in catalog.entries && AppMission.eligible(app) && catalog.named(app.title).singleOrNull()==app

    // Model routing may choose an installed app for a fresh, ordinary task.
    // It cannot provide a missing verb, select between duplicates or authorize a write.
    fun ordinaryTarget(request: String, app: LauncherApp, catalog: AppCatalog, picked: LauncherApp?): Boolean {
        if (!unique(app,catalog) || !clearRequest(request) || EffectApproval.kind(request)!=null) return false
        val s=Planner.compact(request)
        if (!ordinary.containsMatchIn(s) || embedded.containsMatchIn(s) || PhoneTools.sendRequested(request) ||
            PhoneTools.actionLabel(request) || PhoneTools.installRequested(request)) return false
        val names=catalog.mentioned(request)
        if (names.isEmpty()) return (picked==null || picked==app) &&
            ordinary.find(s)!!.range.first>=2 && !AppCatalog.isOpenRequest(request)
        if (names.singleOrNull()!=app) return false
        if (targets(request,app,catalog,picked)) return true
        // Allow object-first instructions like "고양이를 유튜브에서 검색해 줘".
        val words=request.trim().split(Regex("\\s+"))
        return words.indices.drop(1).any { i ->
            (words[i-1].endsWith("을") || words[i-1].endsWith("를")) &&
                catalog.addressed(words.drop(i).joinToString(" "),app)
        }
    }

    /** Exact, re-parsed plans only. A saved string cannot inject a PhoneTask or a model response. */
    fun localPlan(command: String, plan: Plan, catalog: AppCatalog, connected: Boolean): Boolean {
        if (QuestionIntent.isQuestion(command) || !Planner.allowed(command) ||
            Planner.example(command,catalog)!=plan) return false
        fun launch(target: OpenTarget) = when (target) {
            is LauncherApp -> unique(target,catalog)
            is Destination -> true
        }
        return when (plan) {
            is Plan.Route -> connected && plan.goals.all { it !is Goal.Open || launch(it.target) }
            is Plan.Direct -> launch(plan.target)
            Plan.Calculator, Plan.Wifi, Plan.Display -> true
            is Plan.Digit -> connected
            else -> false
        }
    }

    private fun grantedTarget(request: String, app: LauncherApp, catalog: AppCatalog,
                              picked: LauncherApp?, permissions: TaskPermissions): Boolean {
        if (!unique(app,catalog) || !EffectApproval.clear(request)) return false
        if (TaskGrant.SWITCH in permissions && EffectApproval.switchTarget(request,app,catalog)!=null) return true
        val grant=EffectApproval.kind(request) ?: return false
        if (grant !in permissions) return false
        val names=catalog.mentioned(request)
        return if (names.isEmpty()) picked==app else names.singleOrNull()==app && catalog.addressed(command(request),app)
    }

    /** Resolve a user-specified app before routing. Never turn an uncertain model reply into permission. */
    fun explicitPlan(request: String, catalog: AppCatalog, picked: LauncherApp?, ready: ControlSetup,
                     permissions: TaskPermissions = TaskPermissions(false)): Plan? {
        val names = catalog.mentioned(request)
        val app = when {
            names.isEmpty() -> picked
            names.size==1 -> names.single()
            TaskGrant.SWITCH in permissions -> names.singleOrNull { EffectApproval.switchTarget(request,it,catalog)!=null }
            else -> null
        } ?: return null
        if (!targets(request,app,catalog,picked) && !grantedTarget(request,app,catalog,picked,permissions)) return null
        if (catalog.matches(Planner.compact(command(request))).singleOrNull() == app) return Plan.Direct(app)
        if (ready != ControlSetup.READY) return null
        return Plan.Phone(PhoneTask(app,request),ready)
    }

    fun allows(enabled: Boolean, request: String, plan: Plan, catalog: AppCatalog, picked: LauncherApp?,
               ready: ControlSetup, connected: Boolean, permissions: TaskPermissions=TaskPermissions(enabled),
               routed: Boolean=false): Boolean {
        if (!enabled || request.isBlank() || QuestionIntent.isQuestion(request)) return false
        return when (plan) {
            is Plan.Phone -> connected && ready == ControlSetup.READY && plan.setup == ready &&
                plan.task.request == request && (targets(request,plan.task.app,catalog,picked) ||
                    routed && ordinaryTarget(request,plan.task.app,catalog,picked) ||
                    grantedTarget(request,plan.task.app,catalog,picked,permissions))
            is Plan.Control -> connected && plan.mayStart(ready) &&
                targets(request,plan.mission.app,catalog,picked) &&
                (request.trimEnd('!','.') == plan.mission.goal ||
                    AppMission.split(request,catalog)?.second?.trimEnd('!','.') == plan.mission.goal)
            is Plan.Direct -> {
                val app = plan.target as? LauncherApp ?: return false
                targets(request,app,catalog,picked) && catalog.matches(Planner.compact(command(request))).singleOrNull() == app
            }
            Plan.Calculator -> Planner.example(request,catalog) == plan
            is Plan.Route -> connected && plan.goals.singleOrNull().let {
                it is Goal.Tab || it is Goal.Math || it is Goal.Find
            } && Planner.example(request,catalog) == plan
            else -> false
        }
    }
}
