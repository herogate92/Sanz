package kr.s25.hanmadi

/**
 * An event only advances a read. It never supplies a target. A busy app cannot
 * postpone the normal deadline. The standard schedule has up to three reads.
 * Only a known clock tab gets an early launch probe. It needs a fresh menu
 * match and no model latency. Other launches can still resize during inference.
 */
internal class PhonePace(private val start: Long, private val deadline: Long,
                         private val launch: Boolean, private val tab: TabNavigation? = null,
                         private val direct: TabNavigation? = null, private val tappedWindow: Int? = null) {
    private val fallback = if (launch) deadline else minOf(deadline,start+370)
    private var regular = fallback
    private val clock = (if (launch) direct else tab)?.knownClock==true
    private var retried = false
    private var probe = when {
        // The resumed Samsung window can expose a complete but moving tab bar
        // during the launch animation. Keep the fast post-tap check separate.
        clock -> start + if (launch) 170L else 60L
        !launch && tab!=null -> start+90L
        else -> deadline
    }
    private var preview: PhoneScreen? = null
    val confirmingClock = !launch && tab?.knownClock == true
    val next get() = if (confirmingClock) minOf(probe,deadline) else minOf(regular,probe)
    private var samples = 0
    private var first: PhoneScreen? = null
    private var firstAt = 0L

    fun signal(time: Long): Boolean {
        // The bounded clock checks already run sooner than a generic event.
        if (confirmingClock) return false
        if (time < start || time >= deadline || samples>0) return false
        val old=next
        val floor=start + if (launch) 500L else 200L
        regular=minOf(fallback,maxOf(floor,time+80))
        return next<old
    }

    fun stable(screen: PhoneScreen?, time: Long): Boolean {
        if (time>=deadline) return true
        if (time<next) return false
        if (confirmingClock) return confirmClock(screen,time)
        if (time<regular && (tab!=null || direct!=null)) {
            val expected = screen!=null && if (launch) direct?.directTarget(screen)!=null || direct?.reached(screen)==true
                else tab?.reached(screen)==true
            if (expected && preview==screen) return true
            // A cold clock launch may first show a splash. Never reuse that read
            // or a changed window as proof of a stable tab.
            probe = when {
                expected && preview==null -> time + 90
                clock && !retried && preview==null && screen?.redacted!=true -> {
                    retried=true
                    time+75
                }
                else -> deadline
            }
            preview = screen.takeIf { expected }
            return false
        }
        preview=null
        probe=deadline
        samples++
        val gap=if (launch) 130L else 95L
        val usable=screen?.takeIf { it.items.isNotEmpty() }
        if (usable!=null && usable==first && time-firstAt>=gap) return true
        // Even a quiet app can still be animating when the fallback probe runs.
        // A changed or missing view must never count towards the old pair.
        first=usable
        firstAt=time
        regular=when {
            launch && samples>=2 || samples>=3 -> deadline
            launch -> minOf(deadline,time+gap)
            else -> minOf(deadline,maxOf(time+gap,fallback-65))
        }
        return false
    }

    // This branch can only complete a previous, verified clock tap. The timer
    // digits and animation can change even after the selected tab is stable.
    // Never use that narrower comparison to choose or perform an action.
    private fun confirmClock(screen: PhoneScreen?, time: Long): Boolean {
        val selected = screen?.takeIf {
            (tappedWindow == null || it.window == tappedWindow) && tab?.reached(it) == true
        }
        // Enabled alarms can still slide in below the tab that was opened.
        if (selected != null && preview?.sameWindow(selected) == true &&
            tab?.current(selected) == preview?.let { tab?.current(it) }) return true
        preview = selected
        samples++
        probe = when {
            screen?.redacted == true || samples >= 7 -> deadline
            selected != null -> time + 60
            samples <= 3 -> time + 75
            // Keep the normal 370 ms read for a tab bar that appeared late.
            samples == 4 -> maxOf(time + 75, fallback)
            else -> time + 95
        }
        return false
    }
}

/**
 * Permit an early model turn only when the expected change is visible.
 * This never authorizes a tool. The original delay remains the fallback for
 * ambiguous, partial or unchanged screens and for writes and confirmations.
 */
internal class PhoneTransition(private val before: PhoneScreen, private val action: PhoneCall) {
    fun ready(proof: PhoneEvidence, page: DetailPage?): Boolean {
        val screen=proof.screen
        if (screen.items.isEmpty()) return false
        if (before.pkg!=screen.pkg || before.sameWindow(screen) && before.signature==screen.signature) return false
        if (action !is PhoneCall.Tap && action!=PhoneCall.Back) return false
        if (proof.self) {
            if (proof.hasEditor) return !screen.redacted && proof.destinationKnown
            return proof.hasPersonalLink || proof.conversationTabs.isNotEmpty()
        }
        if (screen.redacted) return false
        if (proof.latest) {
            if (proof.article) return page!=null
            if (action is PhoneCall.Tap &&
                action.node in PhoneEvidence(proof.goal,before).candidates) return false
            return proof.candidates.isNotEmpty() || proof.sections.isNotEmpty()
        }
        if (PhoneTools.installRequested(proof.goal) || PhoneTools.sendRequested(proof.goal)) return false
        if (PhoneTools.destination(proof.goal,screen)!=null) return true
        val goal=PhoneTools.clean(proof.goal)
        return screen.items.any { item ->
            if (!item.tap || item.selected || item.edit || PhoneTools.blocked(item) || PhoneTools.review(item)) false
            else PhoneTools.clean(item.description.ifBlank { item.label }).let { it.length>=2 && it in goal }
        }
    }
}
