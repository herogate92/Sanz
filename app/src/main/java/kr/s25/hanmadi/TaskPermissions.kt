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

    private fun exactText(screen: PhoneScreen, request: String, proof: PhoneEvidence, text: String,
                          intent: TaskGrant): Boolean {
        if (text.isBlank() || text !in request || text!=text.trim()) return false
        val line=request.trimEnd(' ','.','!')
        val verb=line.lastIndexOf(text)
        if (verb<0) return false
        val prefix=line.substring(0,verb).trimEnd().trimEnd('‘','“','\'','"').trimEnd()
        val tail=Planner.compact(line.substring(verb+text.length)).trimStart('’','”','\'','"')
            .removePrefix("이라고").removePrefix("라고")
        if (verbs[intent]?.matches(tail)!=true) return false
        if (intent==TaskGrant.INPUT) return !PhoneTools.sendRequested(request) &&
            (prefix.isEmpty() || prefix.endsWith("에서") || prefix.endsWith("에") ||
             line[verb-1] in "‘“'\"")
        if (intent!=TaskGrant.SEND) return false
        val recipient=Planner.compact(prefix).substringAfterLast("에서")
        if (proof.self) return proof.destinationKnown &&
            recipient in setOf("나에게","나한테","내게","본인에게","나와의채팅에")
        val heading=Planner.compact(screen.heading)
        return heading.length in 2..24 && heading.all(Char::isLetterOrDigit) &&
            (recipient==heading+"에게" || recipient==heading+"한테")
    }

    fun allows(permissions: TaskPermissions, task: PhoneTask, screen: PhoneScreen, call: PhoneCall,
               proof: PhoneEvidence, draft: PhoneDraft?, apps: AppCatalog): Boolean {
        if (!permissions.enabled || screen.redacted || task.app.pkg!=screen.pkg || proof.screen!=screen || proof.goal!=task.request ||
            apps.named(task.app.title).singleOrNull()!=task.app ||
            !clear(task.request) || !AppMission.eligible(task.app) || !proof.permit(call)) return false
        val request=task.request
        if (call is PhoneCall.Open) return TaskGrant.SWITCH in permissions &&
            apps.named(call.name).singleOrNull()?.let { it==switchTarget(request,task.app,apps) }==true
        val intended=kind(request) ?: return false
        return when (call) {
            is PhoneCall.Type -> TaskGrant.INPUT in permissions &&
                screen.items.singleOrNull { it.edit }==call.node && call.node.value.isEmpty() &&
                !call.node.search && !PhoneTools.blocked(call.node) &&
                exactText(screen,request,proof,call.text,intended)
            is PhoneCall.Send -> intended==TaskGrant.SEND && intended in permissions &&
                draft!=null && draft.canSend(screen,request,call.node) &&
                exactText(screen,request,proof,draft.text,intended)
            is PhoneCall.Tap -> {
                if (draft!=null || intended !in permissions || !call.node.tap || call.node.isToggle ||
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
                    call.node.isToggle ||
                    screen.pkg!="com.android.vending" || screen.items.singleOrNull(PhoneTools::isInstall)!=call.node) return false
                // The generic tap policy blocks all installs. This separate typed action
                // only accepts a plain install control in the store's own window.
                if ((call.node.fields + call.node.hint + call.node.description).any {
                    it.isNotBlank() && PhoneTools.clean(it) !in setOf("설치","install")
                } || !Regex("(?:btn|button)?(?:install)?(?:btn|button)?").matches(PhoneTools.clean(call.node.resource)))
                    return false
                val app=Planner.compact(screen.heading)
                val name=verbs.getValue(intended).replace(Planner.compact(request),"").substringAfterLast("에서")
                app.length>=2 && name in setOf(app,app+"을",app+"를") && app.all(Char::isLetterOrDigit) &&
                    screen.items.none { "₩" in it.label || "유료" in it.label || "구매" in it.label }
            }
            else -> false
        }
    }
}
