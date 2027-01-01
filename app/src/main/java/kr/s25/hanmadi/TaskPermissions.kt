package kr.s25.hanmadi

import android.content.SharedPreferences

/** New grants are opt-in, even if skipping task previews was already enabled. */
internal enum class TaskGrant(val key: String, val title: String, val detail: String) {
    SWITCH("autoSwitchApp","다른 앱으로 이동","지정한 앱으로 이동해 화면을 계속 읽어요."),
    INPUT("autoEnterText","일반 글 입력","비어 있는 입력칸 하나에 요청한 문구를 입력해요. 전송은 별도예요."),
    SEND("autoSendMessage","메시지 전송","받는 사람과 작성된 원문이 확인되면 전송해요. 잘못 보낸 메시지는 되돌리기 어려워요."),
    SAVE("autoSaveItem","저장","저장을 직접 요청한 경우에만 현재 화면의 저장 버튼을 눌러요."),
    DOWNLOAD("autoDownloadItem","다운로드","요청한 다운로드를 시작해요. 데이터와 저장 공간을 사용할 수 있어요."),
    INSTALL("autoStoreInstall","Play 스토어 설치","앱 이름이 일치하면 설치 버튼을 눌러요. 기기 권한과 시스템 확인은 직접 처리해요.")
}

internal data class TaskPermissions(val enabled: Boolean, val grants: Set<TaskGrant> = emptySet()) {
    operator fun contains(grant: TaskGrant) = enabled && grant in grants
    companion object {
        fun read(prefs: SharedPreferences): TaskPermissions {
            if (!prefs.getBoolean(AutoApproval.KEY,false)) return TaskPermissions(false)
            return TaskPermissions(true,TaskGrant.entries.filterTo(mutableSetOf()) { prefs.getBoolean(it.key,false) })
        }
    }
}

/** A toggle never supplies an action, target, text or missing evidence. */
internal object EffectApproval {
    private val stop=Regex("취소|잠깐|중지|그만|하지|말고|말아|마세요|아니|않아|말자|보내지|전송하지|하지않|안보내|안해|하면안|지마(?!켓)|지않|donot|dont|cancel|never")
    private val sensitive=Regex("계좌|인증|비밀번호|암호|보안코드|비번|접근성|권한|결제|주문|구매|이체|송금|탈퇴|로그인|삭제|제거|초기화|구독|공유|업로드|게시|동의|허용|승인|전화걸|https?://|password|passcode|permission|payment|checkout|delete|remove|login|purchase|transfer|subscribe")
    private val indirect=Regex("라고했|라고말|하라고|보냈|만약|예를들|따라해|하는법|하는방법|라고적혀")
    private const val QUOTES="‘’“”'\""
    private const val END="(?:줘|주세요|줄래요?|봐)?$"
    private val verbs=mapOf(
        TaskGrant.INPUT to Regex("(?:입력해|적어|써)"+END),
        TaskGrant.SEND to Regex("(?:전송해|보내)"+END),
        TaskGrant.SAVE to Regex("저장해"+END), TaskGrant.DOWNLOAD to Regex("다운로드해"+END),
        TaskGrant.INSTALL to Regex("설치해"+END)
    )
    fun clear(text: String): Boolean {
        val s=Planner.compact(text)
        return PhoneTools.validAction(text) && !stop.containsMatchIn(s) && !sensitive.containsMatchIn(s) &&
            !indirect.containsMatchIn(s)
    }
    fun kind(text: String): TaskGrant? {
        val s=Planner.compact(text)
        return verbs.entries.firstOrNull { it.value.containsMatchIn(s) }?.key
    }

    fun switchTarget(request: String, current: LauncherApp, apps: AppCatalog): LauncherApp? {
        if (!clear(request) || !apps.addressed(request,current)) return null
        val target=apps.mentioned(request).filterNot { it==current }.singleOrNull() ?: return null
        val clause=request.substringAfter("에서","").trim()
        if (!AppMission.eligible(target) || apps.named(target.title).singleOrNull()!=target ||
            !apps.addressed(clause,target)) return null
        return target.takeIf { apps.matches(Planner.compact(clause)).singleOrNull()==target }
    }

    // Only the app's own name may come before the recipient. A second name or place inside the message,
    // such as "민수에게 학교에서 영희에게 전화해", must never become the recipient.
    private fun target(prefix: String, app: LauncherApp, apps: AppCatalog): String {
        val line=AutoApproval.command(prefix)
        val name=line.substringBefore("에서","").trim()
        val appName=name.removeSuffix("채팅방").trim()
        val candidates=listOf(name,appName,appName.removeSuffix("앱").trim())
            .filter { it.isNotEmpty() }.flatMap(apps::named).distinct()
        return (if (candidates.singleOrNull()==app) line.substringAfter("에서") else line).trim()
    }

    private fun exactText(screen: PhoneScreen, request: String, proof: PhoneEvidence, text: String,
                          intent: TaskGrant, app: LauncherApp, apps: AppCatalog): Boolean {
        if (text.isBlank() || text !in request || text!=text.trim() ||
            text.first() in QUOTES || text.last() in QUOTES) return false
        val line=request.trimEnd(' ','.','!')
        val verb=line.lastIndexOf(text)
        if (verb<0) return false
        val prefix=line.substring(0,verb).trimEnd().trimEnd('‘','“','\'','"').trimEnd()
        val tail=Planner.compact(line.substring(verb+text.length)).trimStart('’','”','\'','"')
            .removePrefix("이라고").removePrefix("라고")
        if (verbs[intent]?.matches(tail)!=true) return false
        // 특정 방에 쓰라는 지시를 일반 입력 권한만으로 다른 창에 적용하지 않는다.
        if (intent==TaskGrant.INPUT) return !PhoneTools.sendRequested(request) && when (target(prefix,app,apps)) {
            "" -> true
            "메모에","새 메모에" -> screen.roomTitle?.label in setOf("메모","새 메모")
            else -> false
        }
        if (intent!=TaskGrant.SEND) return false
        val recipient=target(prefix,app,apps)
        val title=screen.roomTitle ?: return false
        if (proof.self) return proof.destinationKnown &&
            Planner.compact(recipient) in setOf("나에게","나한테","내게","본인에게","나와의채팅에")
        // 이름 안 공백은 보존하고 이름과 조사 사이 공백만 허용한다.
        val name=title.label.trim()
        return name.count(Char::isLetterOrDigit) in 2..24 && name.all { it.isLetterOrDigit() || it==' ' } &&
            "에게" !in name && "한테" !in name &&
            listOf("에게","한테").any { recipient.endsWith(it) && recipient.dropLast(it.length).trimEnd()==name }
    }

    // 메시지 작성 중에는 일반 검색의 무확인 입력 경로에 본문을 넘기지 않는다.
    fun recipientSearch(task:PhoneTask,apps:AppCatalog,screen:PhoneScreen,text:String):Boolean {
        if (!PhoneTools.sendRequested(task.request)) return kind(task.request)!=TaskGrant.INPUT
        if (screen.items.any { it.tap && PhoneTools.isSend(it) } ||
            screen.items.singleOrNull { it.edit }?.search!=true) return false
        val request=target(task.request,task.app,apps)
        val suffix=request.indexOfAny(listOf("에게","한테"))
        return suffix>0 && text.isNotBlank() && text.all { it.isLetterOrDigit() || it==' ' } &&
            request.take(suffix).trimEnd()==text
    }

    fun allows(permissions: TaskPermissions, task: PhoneTask, screen: PhoneScreen, call: PhoneCall,
               proof: PhoneEvidence, draft: PhoneDraft?, apps: AppCatalog): Boolean {
        if (!permissions.enabled || screen.redacted || task.app.pkg!=screen.pkg || proof.screen!=screen || proof.goal!=task.request ||
            // Permission to send, save or install never covers changing an on/off state.
            call.pressed?.let { it.isToggle || it.innerSwitch }==true || apps.named(task.app.title).singleOrNull()!=task.app ||
            !clear(task.request) || !AppMission.eligible(task.app) || !proof.permit(call)) return false
        val request=task.request
        if (call is PhoneCall.Open) return TaskGrant.SWITCH in permissions &&
            apps.named(call.name).singleOrNull()?.let { it==switchTarget(request,task.app,apps) }==true
        val intended=kind(request) ?: return false
        return when (call) {
            is PhoneCall.Type -> TaskGrant.INPUT in permissions &&
                screen.items.singleOrNull { it.edit }==call.node && call.node.value.isEmpty() &&
                !call.node.search && !PhoneTools.blocked(call.node) &&
                exactText(screen,request,proof,call.text,intended,task.app,apps)
            is PhoneCall.Send -> intended==TaskGrant.SEND && intended in permissions &&
                draft!=null && draft.screen.roomTitle!=null && draft.canSend(screen,request,call.node) &&
                !call.node.inContent && screen.items.singleOrNull { it.edit }?.let {
                    it.top<call.node.bottom && call.node.top<it.bottom
                }==true &&
                exactText(screen,request,proof,draft.text,intended,task.app,apps)
            is PhoneCall.Tap -> {
                if (draft!=null || intended !in permissions || !call.node.tap ||
                    call.node.edit || PhoneTools.blocked(call.node) || PhoneTools.isSend(call.node)) return false
                val expected=when (intended) {
                    TaskGrant.SAVE -> setOf("저장","save")
                    TaskGrant.DOWNLOAD -> setOf("다운로드","download")
                    else -> return false
                }
                screen.items.singleOrNull { it.tap && PhoneTools.clean(it.label) in expected }==call.node &&
                    listOf(call.node.description,call.node.hint).all { it.isBlank() || PhoneTools.clean(it) in expected }
            }
            is PhoneCall.Install -> {
                if (intended!=TaskGrant.INSTALL || intended !in permissions ||
                    screen.pkg!="com.android.vending" || screen.items.singleOrNull(PhoneTools::isInstall)!=call.node) return false
                // The generic tap policy blocks all installs. This separate typed action
                // only accepts a plain install control in the store's own window.
                if ((call.node.fields + call.node.hint + call.node.description).any {
                    it.isNotBlank() && PhoneTools.clean(it) !in setOf("설치","install")
                } || !Regex("(?:btn|button)?(?:install)?(?:btn|button)?").matches(PhoneTools.clean(call.node.resource)))
                    return false
                val app=screen.storeTitleFor(call.node) ?: return false
                val command=verbs.getValue(intended).replace(Planner.compact(request),"")
                val name=Planner.compact(target(command,task.app,apps))
                app.length>=2 && name in setOf(app,app+"을",app+"를") && app.all(Char::isLetterOrDigit) &&
                    screen.items.none { "₩" in it.label || "유료" in it.label || "구매" in it.label }
            }
            else -> false
        }
    }
}
