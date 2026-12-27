package `in`.abhijithvijayan.opendash.auto

/**
 * What a locked scooter does to Android Auto: the session ends, so calls, voice and guidance are
 * the phone's again, and none starts until the scooter is unlocked. OpenDash says when it is locked
 * (`ProjectionContract.K_LOCKED`, already steadied). Pure, so each case is a unit test; AapService
 * carries out what it answers.
 */
class LockPolicy {

    /** What the lock interrupted, and so what the unlock puts back. Ordered: more wins over less. */
    enum class Resume {
        /** Nothing was up: the rider had ended it, or never asked. */
        NONE,

        /** Nobody was being connected: only the Android Auto Bluetooth record comes back. */
        LISTEN,

        /** A phone was in a session or on its way: it is woken again, in the background. */
        FULL,
    }

    /** What was going on when the lock came. */
    enum class Doing { NOTHING, LISTENING, WAKING, CONNECTING, SESSION }

    sealed class Action {
        object None : Action()

        /** End what runs. [ended] is what that was. */
        data class Hold(val ended: Doing) : Action()

        /** Put [resume] back. */
        data class Release(val resume: Resume) : Action()
    }

    /** True while the scooter is known to be locked: nothing may start, come in or be woken. */
    @Volatile var holds = false
        private set

    /** Kept across a lost link: only a snapshot that says "unlocked" spends it. */
    var owed = Resume.NONE
        private set

    /** A snapshot said [locked]; null is "not known", which starts and ends nothing. */
    fun onSnapshot(locked: Boolean?, doing: () -> Doing): Action = when {
        locked == null -> {
            holds = false
            Action.None
        }
        locked && holds -> Action.None
        locked -> {
            val ended = doing()
            holds = true
            // Locked again after a lost link finds nothing running, and must not forget the first.
            owed = maxOf(owed, resumeFor(ended))
            Action.Hold(ended)
        }
        holds || owed != Resume.NONE -> {
            val resume = owed
            holds = false
            owed = Resume.NONE
            Action.Release(resume)
        }
        else -> Action.None
    }

    /** OpenDash's link went: as if it had never said anything, but what is owed stays owed. */
    fun onLinkLost() {
        holds = false
    }

    /**
     * An automatic start met the lock: a phone arriving before the rider has unlocked is the usual
     * start of a ride. [wakes] is false where that start would only have listened.
     */
    fun onStartRefused(wakes: Boolean) {
        if (holds) owed = maxOf(owed, if (wakes) Resume.FULL else Resume.LISTEN)
    }

    /** The rider connected, cancelled or disconnected by hand: that stands, not what was owed. */
    fun onRiderChoice() {
        if (!holds) owed = Resume.NONE
    }

    fun reset() {
        holds = false
        owed = Resume.NONE
    }

    companion object {
        fun resumeFor(doing: Doing): Resume = when (doing) {
            Doing.NOTHING -> Resume.NONE
            Doing.LISTENING -> Resume.LISTEN
            Doing.WAKING, Doing.CONNECTING, Doing.SESSION -> Resume.FULL
        }

        fun doing(session: Boolean, connecting: Boolean, stackUp: Boolean, wakes: Boolean): Doing = when {
            session -> Doing.SESSION
            connecting -> Doing.CONNECTING
            !stackUp -> Doing.NOTHING
            wakes -> Doing.WAKING
            else -> Doing.LISTENING
        }
    }
}

/** The one [LockPolicy] of the process, asked wherever a connection could start or come in. */
object ScooterLock {
    val policy = LockPolicy()

    val holds: Boolean get() = policy.holds

    /** OpenDash has let the phone go for a lock, seconds before [holds]: see `K_PHONE_HELD`. */
    @Volatile var phoneHeld = false

    /** No phone may be dialled over Bluetooth. */
    val keepsPhoneAway: Boolean get() = holds || phoneHeld

    /**
     * A session the unlock brought back stays behind the dashboard until the rider opens OpenAuto.
     * Cleared by any screen of ours starting.
     */
    @Volatile var staysInBackground = false
}
