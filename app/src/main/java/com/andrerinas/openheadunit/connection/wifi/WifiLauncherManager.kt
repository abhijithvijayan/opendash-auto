package com.andrerinas.openheadunit.connection.wifi

import android.os.SystemClock
import com.andrerinas.openheadunit.App
import com.andrerinas.openheadunit.aap.AapService
import com.andrerinas.openheadunit.connection.CommManager
import com.andrerinas.openheadunit.connection.ConnectionArbiter
import com.andrerinas.openheadunit.connection.ConnectionStage
import com.andrerinas.openheadunit.connection.ConnectionStageTracker
import com.andrerinas.openheadunit.connection.wifi.direct.NativeBringUpReentryPolicy
import com.andrerinas.openheadunit.utils.AppLog
import com.andrerinas.openheadunit.utils.ScreenPower
import com.andrerinas.openheadunit.utils.Settings
import com.andrerinas.openheadunit.connection.wifi.modes.WifiLauncherNative
import `in`.abhijithvijayan.opendash.applog.AppEventLog
import `in`.abhijithvijayan.opendash.auto.ListenPolicy
import `in`.abhijithvijayan.opendash.auto.ScooterLock
import `in`.abhijithvijayan.opendash.auto.WakeBudget
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

open class WifiLauncherManager(val service: AapService) {

    private val cleanupGeneration = WirelessCleanupGeneration()

    /** These methods share the main thread with launcher start, stop and explicit re-arm. */
    internal fun cleanupTicket(): Any = cleanupGeneration.capture()
    internal fun isCleanupCurrent(ticket: Any): Boolean = cleanupGeneration.isCurrent(ticket)
    internal fun cleanupTicketFor(state: CommManager.ConnectionState.Disconnected): Any? =
        cleanupGeneration.captureFor(state, state.endedAttempt, state.hadPhysicalConnection)
    internal fun noteRearm() {
        // A Start can run before the queued Disconnected observer. Record the terminal
        // object already published when this arm begins, not just the observer's later epoch.
        // Self Mode is also admitted while another attempt is still Connecting; that attempt's
        // terminal does not exist yet, so record the attempt itself. Read both atomically:
        // the attempt's IO thread can publish its terminal while this runs on Main.
        val (terminal, attempt) = App.provide(service).commManager.rearmSnapshot()
        cleanupGeneration.advance(terminal, attempt)
    }

    val sharedServices: WifiLauncherSharedServices = WifiLauncherSharedServices(service)
    var active: WifiLauncher? = null
        private set

    /**
     * Whether [active] is running. stop() leaves the launcher in place at every sequence but LAST,
     * so this is what separates "this mode is already up" from "stopped, and still here".
     */
    var activeIsStarted: Boolean = false
        private set

    /**
     * When the Native mode was last re-armed, so a second re-arm on its heels can be refused.
     *
     * WifiDirectManager holds the same stamp, but its stop() clears it and setActive() always
     * stops before it starts - so two forced re-arms inside the window could never see each other
     * there, and the second replaced a group the phone had already been told to join.
     */
    private var lastNativeRearmAtMs = 0L

    /**
     * Whether the status pill's X is still holding the stack down. Set by [stopForUser], lifted
     * only by a bring-up the user asks for, and dies with the service rather than persisting.
     */
    var cancelledByUser: Boolean = false
        private set

    /**
     * The stack is up for a phone that comes by itself, and nothing here wakes one or dials one
     * (see [ListenPolicy]). Ended by the rider asking, or by a phone's session.
     */
    @Volatile
    var listeningOnly: Boolean = false
        private set

    /** The rider asked for the running bring-up: by a button, or by having OpenAuto open. */
    @Volatile
    var askedByRider: Boolean = false
        private set

    /** When a Cancel took the whole stack down; 0 when it only ended the wakes. */
    private var cancelledAtMs = 0L
    private var listenAgainJob: Job? = null

    val isActive: Boolean get() = active != null

    val activeMode: WifiLauncherMode? get() = active?.mode

    /**
     * @param userRequested the user asked for a wireless connection by hand, which lifts the
     *   connection-mode refusal below. Not [force], which several automatic paths already pass.
     */
    fun setActiveFromSettings(
        force: Boolean = false,
        noInfoToasts: Boolean = true,
        userRequested: Boolean = false,
        listenOnly: Boolean = false,
        listenFrom: String = "settings_closed",
    ) {
        val settings = App.provide(service).settings

        setActive(settings.wifiConnectionMode, force, noInfoToasts, userRequested, listenOnly, listenFrom)
    }

    fun setActive(
        mode: WifiLauncherMode,
        force: Boolean = false,
        noInfoToasts: Boolean = true,
        userRequested: Boolean = false,
        listenOnly: Boolean = false,
        listenFrom: String = "settings_closed",
    ) {
        setActive(mode.factory(this), force, noInfoToasts, userRequested, listenOnly, listenFrom)
    }

    fun setActive(
        newLauncher: WifiLauncher,
        force: Boolean = false,
        noInfoToasts: Boolean = true,
        userRequested: Boolean = false,
        listenOnly: Boolean = false,
        listenFrom: String = "settings_closed",
    ) {
        if (newLauncher.manager != this)
            throw IllegalArgumentException("newLauncher.manager is different instance")
        if (active == newLauncher)
            throw IllegalArgumentException("newLauncher is already active")

        // Every way up lands here. The unlock puts back what the lock ended.
        if (ScooterLock.holds) {
            AppLog.i("WifiLauncher: wireless bring-up requested while the scooter is locked. Not arming it.")
            ScooterLock.policy.onStartRefused(wakes = !listenOnly && !cancelledByUser)
            refused("locked")
            return
        }

        // Informational rather than debug: this refusal is why a documented re-arm could do
        // nothing at all, and a reporter's log is at INFO.
        if (WifiLauncherRestartPolicy.refusesRestart(
                activeIsStarted = activeIsStarted,
                sameConfiguration = active?.hasSameStartConfiguration(newLauncher) ?: false,
                force = force,
            )
        ) {
            AppLog.i("WifiLauncher: WiFi Mode ${newLauncher.mode}.mode with same start-configuration is already initialized.")
            refused("already_up")
            return
        }

        // Every automatic entry point lands here, including the Bluetooth auto-start that fires
        // when the phone comes into range — which on a looping unit would walk straight back into
        // the crash the guard was set to avoid. Explicit user actions release the pause first, so
        // this only ever blocks a start nobody asked for.
        if (Settings.isWirelessPausedByBootLoop(service)) {
            AppLog.w("AapService: Wireless bring-up requested, but it is paused by the boot-loop guard. Open the app to re-enable it.")
            refused("boot_loop")
            return
        }

        // A wired session is live and we took the wireless stack down for it. Every automatic entry
        // point lands here, including the Bluetooth auto-start a poke can raise on the unit itself,
        // so without this the stack walks straight back up underneath a session that has no use for
        // it. AapService.rearmWirelessAfterWiredSession() is what lets it back in.
        val commManager = App.provide(service).commManager
        if (UsbSessionQuiescePolicy.shouldRefuseBringUp(
                quiescedForThisSession = service.wirelessQuiescedForWiredSession,
                sessionIsLive = commManager.isConnected,
                sessionIsWireless = commManager.isWirelessSession
            )
        ) {
            AppLog.i("AapService: wireless bring-up requested while a USB session is live — not arming it")
            refused("usb_session")
            return
        }

        // The user connects by cable or Self Mode only, so nothing automatic creates a network or
        // pokes a phone. The WiFi button passes, which is what keeps the manual route working.
        if (WirelessSelectionPolicy.refusesBringUp(
                wirelessSelected = App.provide(service).settings.showsWifi(),
                userRequested = userRequested,
            )
        ) {
            AppLog.i("WifiLauncher: wireless bring-up requested, but WiFi is not one of the chosen " +
                "connection modes. Not arming it; the WiFi button still works.")
            refused("wifi_not_chosen")
            return
        }

        // The settings screen took the stack down so a wake poke cannot raise the projection over
        // it. This is the backstop for the automatic paths; a Save behind the screen is held by
        // AapService and re-armed when the screen closes.
        if (service.wirelessPausedForSettings) {
            AppLog.i("AapService: wireless bring-up requested while the settings screen is open. " +
                "Not arming it until the screen closes.")
            refused("settings_open")
            return
        }

        // The status pill's X. Every automatic re-arm lands here too, the Bluetooth auto-start
        // included, and its ACL is often the cancelled bring-up's own. Only the user lifts it; the
        // rest may at most put the Android Auto record back up, for a phone paired meanwhile.
        val start = ListenPolicy.automaticStart(
            cancelledByUser = cancelledByUser,
            userRequested = userRequested,
            native = newLauncher.mode == WifiLauncherMode.NATIVE,
            running = activeIsStarted,
            force = force,
            sinceCancelMs = SystemClock.elapsedRealtime() - cancelledAtMs,
        )
        if (start == ListenPolicy.Start.REFUSED) {
            AppLog.i("WifiLauncher: wireless bring-up requested, but the user stopped it from the " +
                "status pill. Not arming it; the WiFi button still works.")
            refused("cancelled")
            return
        }
        val asked = userRequested || App.hasStartedActivity
        val mayWake = WakeBudget.mayWake(asked, App.provide(service).settings.nativeProvenPhones.isNotEmpty())
        val quiet = newLauncher.mode == WifiLauncherMode.NATIVE && !userRequested &&
            (listenOnly || start == ListenPolicy.Start.LISTEN_ONLY || !mayWake)
        // A relaunch during the unit's sleep armed the radios within seconds. The wake replays it.
        val screen = ScreenPower.isInteractive(service)
        val asleep = WirelessSleepHold.isAsleep(screen)
        if (WirelessSleepHold.refusesBringUp(asleep, userRequested, newLauncher.mode == WifiLauncherMode.MANUAL)) {
            if (WirelessSleepHold.hold(force)) {
                AppLog.i("WifiLauncher: wireless bring-up held while the screen is off. " +
                    "The screen coming on re-arms it.")
            }
            refused("asleep")
            return
        }
        // A USB or user connection attempt in flight outranks the background stack; it is re-armed
        // when that attempt ends. A bring-up the user asked for ends that attempt instead.
        if (ConnectionArbiter.refusesBackground(userRequested)) {
            refused("other_attempt")
            return
        }
        if (userRequested) ConnectionArbiter.yieldToUser("a wireless bring-up the user asked for")
        if (userRequested) liftUserCancel("the user asked for a wireless connection")

        // A forced re-arm gets past the restart policy by design, and the teardown below then wipes
        // the claim WifiDirectManager holds, so two of them raced and the loser's group replaced a
        // group the phone was already joining. Only a same-configuration re-arm is refused; a
        // setting the user just changed still restarts the mode.
        val now = SystemClock.elapsedRealtime()
        if (newLauncher.mode == WifiLauncherMode.NATIVE &&
            active?.hasSameStartConfiguration(newLauncher) == true &&
            NativeBringUpReentryPolicy.isDuplicate(now, lastNativeRearmAtMs)
        ) {
            AppLog.i(
                "WifiLauncher: a Native AA bring-up was re-armed ${now - lastNativeRearmAtMs}ms ago, " +
                    "so this one is not started on top of it."
            )
            refused("just_started")
            return
        }
        if (newLauncher.mode == WifiLauncherMode.NATIVE) lastNativeRearmAtMs = now

        AppLog.i("WifiLauncher: Initializing WiFi Mode: ${newLauncher.mode}")
        // The stack is coming up, so the status pill appears here and is cleared in stop().
        // Manual mode has no background discovery or server waiting for connections, so it must not arm the pill.
        if (newLauncher.mode == WifiLauncherMode.MANUAL) {
            ConnectionStageTracker.clear()
        } else if (quiet) {
            ConnectionStageTracker.beginListeningOnly()
        } else {
            ConnectionStageTracker.beginAttempt(ConnectionStage.ARMED)
        }
        listenAgainJob?.cancel()
        // Before the start, which reads it.
        listeningOnly = quiet
        askedByRider = asked
        if (quiet) AppEventLog.event("wireless/listen", "from=${if (listenOnly) listenFrom else if (start == ListenPolicy.Start.LISTEN_ONLY) "after_cancel" else "never_worked"}", forward = false)

        WirelessSleepHold.started(userRequested)

        noteRearm()
        // stop old launcher
        active?.stop(WifiLauncherStopSequence.ANY)

        if (newLauncher.mode != WifiLauncherMode.NATIVE) service.closeRetainedHct()
        // replace it with new one
        active = newLauncher
        sharedServices.update(newLauncher)
        active?.start(noInfoToasts)
        activeIsStarted = true
    }

    /**
     * Tears down the active launcher and, at [WifiLauncherStopSequence.LAST], everything shared.
     *
     * Not gated on there being an active launcher. Self Mode binds the wireless server directly,
     * without arming a mode, so an early return here left the port bound after the session ended
     * and after onDestroy. Each of the shared stops already handles being called with nothing
     * running.
     */
    fun stop(
        seq: WifiLauncherStopSequence = WifiLauncherStopSequence.ANY,
        keepNativeGroup: Boolean = false,
        why: String = "other",
    ) {
        if (activeIsStarted) AppEventLog.event("wireless/stop", "reason=$why", forward = false)
        active?.stop(seq)
        activeIsStarted = false
        WirelessSleepHold.stopped()
        // A stop asked for on its own ends the mode, so the re-arm that follows it is not a
        // duplicate of anything. Only setActive()'s own internal teardown keeps the stamp.
        lastNativeRearmAtMs = 0L

        if (seq.handledAt(WifiLauncherStopSequence.LAST)) {
            sharedServices.stopAll(keepNativeGroup)
            active = null
            listeningOnly = false
            ConnectionStageTracker.clear()
        }
    }

    /** Which refusal kept the stack from starting, in the log the companion shares. */
    private fun refused(why: String) = AppEventLog.event("wireless/refused", "reason=$why", forward = false)

    /**
     * The status pill's X: the wakes end and no automatic re-arm brings them back. The Android Auto
     * record stays up, or a phone paired next would never start (see [ListenPolicy]).
     *
     * @param phoneAnswered the phone was already on its way in, so the stack goes down with it and
     *   the record comes back a little later.
     */
    fun stopForUser(phoneAnswered: Boolean = false) {
        service.releaseParkedHct()
        ScooterLock.policy.onRiderChoice()
        cancelledByUser = true
        cancelledAtMs = 0L
        val handshake = (active as? WifiLauncherNative)?.handshakeManager
        val answered = phoneAnswered || ListenPolicy.phoneAnswered(ConnectionStageTracker.stage.value)
        if (ListenPolicy.cancelKeepsRecord(activeIsStarted && handshake?.isActive() == true, answered)) {
            AppLog.i("WifiLauncher: stopped waking the phone; still listening for one that connects by itself.")
            listeningOnly = true
            ConnectionStageTracker.beginListeningOnly()
            handshake?.cancelPoke()
            AppEventLog.event("wireless/listen", "from=cancel", forward = false)
            return
        }
        cancelledAtMs = SystemClock.elapsedRealtime()
        active?.noteUserExit()
        stop(WifiLauncherStopSequence.LAST, why = "cancel")
        listenAgainJob?.cancel()
        listenAgainJob = service.serviceScope.launch {
            delay(ListenPolicy.AFTER_CANCEL_MS + 500)
            if (cancelledByUser && !activeIsStarted) setActiveFromSettings()
        }
    }

    /** Arms again now that a permission it needs is there. A refusal leaves what runs running. */
    fun rearmWithPermission() {
        lastNativeRearmAtMs = 0L
        setActiveFromSettings(force = true)
    }

    /** The wakes had their time ([WakeBudget]): from here a phone comes by itself or is asked for again. */
    fun wakesSpent(connectedButSilent: Boolean) {
        if (listeningOnly || !activeIsStarted) return
        AppLog.i("WifiLauncher: no phone started Android Auto, so the wakes end; still listening.")
        listeningOnly = true
        ConnectionStageTracker.wakesSpent(connectedButSilent)
        AppEventLog.event("wireless/listen", "from=no_answer asked=$askedByRider silent=$connectedButSilent", forward = false)
    }

    /** An explicit ask retires old cleanup and lifts the status pill's X hold, if any. */
    fun liftUserCancel(reason: String) {
        ScooterLock.policy.onRiderChoice()
        // Even an already-running launcher can be explicitly chosen while old Exit awaits IO.
        noteRearm()
        askedByRider = true
        if (cancelledByUser) AppLog.i("WifiLauncher: $reason, so the stop from the status pill is lifted.")
        endListeningOnly()
    }

    /** A phone came in or is asked for again: wakes and automatic starts work as usual. */
    fun endListeningOnly() {
        cancelledByUser = false
        listenAgainJob?.cancel()
        if (!listeningOnly) return
        listeningOnly = false
        ConnectionStageTracker.endListeningOnly()
    }

    /**
     * Starts a sweep on the discovery instance that is already there.
     *
     * Deliberately does not stop the running scan first. stop() is cooperative, so the pair started
     * a second sweep beside the first, and two sweeps probing the head unit server's port at once
     * is how it ends up bound to a connection nobody owns. startScan() is a no-op while a healthy
     * scan is in flight and says so in its return value.
     *
     * @return true if a sweep started, false if one was already in flight, and null if there is no
     *   discovery loop to kick at all. The last two are different situations and only one of them
     *   is worth reacting to, so they are not folded together.
     */
    fun forceStartDiscoveryScan(): Boolean? {
        val discovery = sharedServices.localDiscovery ?: return null

        return discovery.startScan()
    }

    fun startDiscovery(oneShot: Boolean = false) {
        // Allow discovery for Strategy 0 (NSD), 3 (Phone Hotspot) and 4 (Headunit Hotspot)
        if (active == null || active?.hasLocalDiscovery() == false)
            return

        sharedServices.startLocalDiscovery(oneShot)
    }

    fun restartDiscovery() {
        active?.restartDiscovery()
    }
}
