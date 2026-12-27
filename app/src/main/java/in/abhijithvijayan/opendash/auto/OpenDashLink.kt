package `in`.abhijithvijayan.opendash.auto

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import androidx.core.content.ContextCompat
import com.andrerinas.openheadunit.BuildConfig
import com.andrerinas.openheadunit.aap.AapNavigationHelper
import com.andrerinas.openheadunit.aap.protocol.messages.SensorEvent
import com.andrerinas.openheadunit.utils.AppLog
import `in`.abhijithvijayan.opendash.applog.AppEventLog
import `in`.abhijithvijayan.opendash.projection.ProjectionContract as C

/**
 * OpenDash Auto's side of the projection link: bound to OpenDash's ProjectionLinkService while
 * AapService lives, session or not (a lock has to be heard with no session), and nothing at all
 * when OpenDash is not installed or not signed like this app. OpenDash decides every value; this only turns them into Android Auto sensors and
 * sends back what the phone shows (session, turn-by-turn). It reads nothing from the scooter.
 */
object OpenDashLink {

    /** Where sensor events go: the AA transport. Set by AapService while it lives. */
    @Volatile var sensorSink: ((SensorEvent) -> Unit)? = null

    /** Called on the main thread when OpenDash's night value changes; AapService re-sends night. */
    @Volatile var onNightChanged: (() -> Unit)? = null

    /** Called on the main thread with every snapshot's lock state, null when it says nothing. */
    @Volatile var onLock: ((Boolean?) -> Unit)? = null

    /** Called on the main thread with every snapshot, before [onLock]: OpenDash keeps the phone off Bluetooth. */
    @Volatile var onPhoneHeld: ((Boolean) -> Unit)? = null

    /** Called on the main thread when the link to OpenDash goes away. */
    @Volatile var onLinkLost: (() -> Unit)? = null

    // Lazy, and nothing touched before the service opens the link: upstream's plain JVM tests reach
    // navigation() through AapNavigation, where android.os is only stubs.
    private val main by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var appContext: Context? = null
    private var remote: Messenger? = null
    private var binding = false
    private var wanted = false
    private var rebinds = 0
    private var session: String = C.SESSION_IDLE
    private var soundOnPhone = false
    private var lastNav: NavUpdate? = null
    private var navActive = false
    private val lastSent = HashMap<Int, Any>()

    @Volatile var vehicle: VehicleState = VehicleState()
        private set

    private val incoming by lazy { Messenger(Handler(Looper.getMainLooper()) { msg -> onMessage(msg); true }) }

    /** OpenDash is installed with its link service, and this app may bind it (same signer). */
    fun canBind(context: Context): Boolean {
        if (ContextCompat.checkSelfPermission(context, C.PERMISSION) != PackageManager.PERMISSION_GRANTED) return false
        return try {
            context.packageManager.resolveService(serviceIntent(), 0) != null
        } catch (e: Exception) {
            false
        }
    }

    /** Whether service discovery should announce OpenDash's sensors. */
    fun available(context: Context): Boolean = remote != null || canBind(context)

    /** Whether the energy model may be announced: OpenDash has sent a capacity, now or in an earlier session. */
    fun energyModelKnown(context: Context): Boolean =
        vehicle.capacityWh != null || prefs(context).getBoolean(KEY_CAPACITY_SEEN, false)

    /** Make, model and year for service discovery, as OpenDash last said them. */
    fun identity(context: Context): Triple<String?, String?, String?> {
        val p = prefs(context)
        return Triple(
            vehicle.make ?: p.getString(KEY_MAKE, null),
            vehicle.model ?: p.getString(KEY_MODEL, null),
            vehicle.year ?: p.getString(KEY_YEAR, null),
        )
    }

    /** AapService is up: bind, and stay bound until [close]. */
    fun open(context: Context) {
        val app = context.applicationContext
        appContext = app
        main.post {
            wanted = true
            rebinds = 0
            if (remote == null && !binding) bind(app)
        }
    }

    /** AapService is going: say the session is over and let go. */
    fun close() {
        if (appContext == null) return
        main.post {
            wanted = false
            main.removeCallbacks(rebind)
            endSession()
            unbind()
        }
    }

    /**
     * The AA session changed: say so, and forget what belonged to the last one when it ends.
     * [soundOnPhone]: this session's music stays on the phone, so OpenDash keeps it off Bluetooth.
     */
    fun session(context: Context, state: String, soundOnPhone: Boolean = false) {
        appContext = context.applicationContext
        main.post { onSession(context, state, soundOnPhone) }
    }

    private fun onSession(context: Context, state: String, onPhone: Boolean) {
        val changed = state != session || onPhone != soundOnPhone
        session = state
        soundOnPhone = onPhone
        if (state == C.SESSION_IDLE) {
            if (changed) send(C.MSG_SESSION, sessionBundle())
            endNav()
            lastSent.clear()
            return
        }
        // OpenDash can have been installed or updated since the service opened the link.
        if (wanted && remote == null && !binding) bind(context.applicationContext)
        if (changed) send(C.MSG_SESSION, sessionBundle())
    }

    private fun endSession() {
        if (session != C.SESSION_IDLE) {
            session = C.SESSION_IDLE
            soundOnPhone = false
            send(C.MSG_SESSION, sessionBundle())
        }
        endNav()
    }

    /** Called with every navigation update the phone sent (on the presentation executor). */
    fun navigation(snapshot: AapNavigationHelper.NavigationSnapshot?, stopped: Boolean) {
        if (appContext == null) return
        val ended = stopped || snapshot == null || !OpenDashNav.guiding(snapshot.clusterStatus?.payload?.status)
        val update = if (ended || snapshot == null) null else OpenDashNav.update(snapshot, System.currentTimeMillis() / 1000)
        main.post {
            if (update == null) {
                if (ended) endNav()
                return@post
            }
            if (update == lastNav) return@post
            lastNav = update
            navActive = true
            send(C.MSG_NAV, navBundle(update))
        }
    }

    /** The event for a sensor the phone just started, so it does not wait for the next change. */
    fun latestEvent(type: Int): SensorEvent? = eventFor(type, vehicle)

    /** The driving status to answer DRIVING_STATUS with: upstream's unrestricted unless OpenDash says riding. */
    fun drivingStatus(): Int = OpenDashSensors.drivingStatus(vehicle) ?: OpenDashSensors.UNRESTRICTED

    /** OpenDash's night value, or null to leave night to the app's own setting. */
    fun night(): Boolean? = if (remote != null) vehicle.night else null

    private fun eventFor(type: Int, v: VehicleState): SensorEvent? = OpenDashSensors.batchFor(type, v)?.let { SensorEvent(type, it) }

    private fun onMessage(msg: Message) {
        when (msg.what) {
            C.MSG_WELCOME -> {
                val version = msg.data?.getInt(C.K_VERSION, 0)
                AppLog.i("OpenDashLink: OpenDash link version $version")
                AppEventLog.event("link/welcome", "version=$version", forward = false)
            }
            C.MSG_VEHICLE -> {
                val data = msg.data ?: return
                @Suppress("DEPRECATION")
                onVehicle(VehicleState.from { data.get(it) })
            }
        }
    }

    private fun onVehicle(v: VehicleState) {
        val before = vehicle
        vehicle = v
        appContext?.let { remember(it, v) }
        // Only into a session: a value noted as sent to nobody would be missing from the next one.
        val sink = sensorSink
        if (sink != null && session != C.SESSION_IDLE) {
            for (type in OpenDashSensors.SENT_ON_CHANGE) {
                val batch = OpenDashSensors.batchFor(type, v) ?: continue
                if (lastSent[type] == batch) continue
                lastSent[type] = batch
                sink(SensorEvent(type, batch))
            }
        }
        if (before.night != v.night) onNightChanged?.invoke()
        onPhoneHeld?.invoke(v.phoneHeld == true)
        onLock?.invoke(v.locked)
    }

    private fun remember(context: Context, v: VehicleState) {
        val p = prefs(context)
        val edit = p.edit()
        var dirty = false
        if (v.capacityWh != null && !p.getBoolean(KEY_CAPACITY_SEEN, false)) { edit.putBoolean(KEY_CAPACITY_SEEN, true); dirty = true }
        if (v.make != null && v.make != p.getString(KEY_MAKE, null)) { edit.putString(KEY_MAKE, v.make); dirty = true }
        if (v.model != null && v.model != p.getString(KEY_MODEL, null)) { edit.putString(KEY_MODEL, v.model); dirty = true }
        if (v.year != null && v.year != p.getString(KEY_YEAR, null)) { edit.putString(KEY_YEAR, v.year); dirty = true }
        if (dirty) edit.apply()
    }

    private fun bind(context: Context) {
        if (!canBind(context)) return
        binding = try {
            context.bindService(serviceIntent(), connection, Context.BIND_AUTO_CREATE)
        } catch (e: SecurityException) {
            AppLog.w("OpenDashLink: OpenDash refused the bind: ${e.message}")
            AppEventLog.event("link/refused", e.javaClass.simpleName)
            false
        }
        AppLog.i("OpenDashLink: binding OpenDash's link: $binding")
        AppEventLog.event("link/bind", if (binding) "requested" else "not_possible")
    }

    private val rebind = Runnable {
        val context = appContext
        if (wanted && remote == null && !binding && context != null) {
            bind(context)
            if (!binding) bindAgainLater()
        }
    }

    /** OpenDash being updated cannot be bound for a while: a few tries, further and further apart. */
    private fun bindAgainLater() {
        if (!wanted || rebinds >= MAX_REBINDS) return
        main.removeCallbacks(rebind)
        main.postDelayed(rebind, (REBIND_MS shl rebinds).coerceAtMost(REBIND_MAX_MS))
        rebinds++
    }

    private fun unbind() {
        val context = appContext
        if (binding && context != null) {
            try {
                context.unbindService(connection)
            } catch (e: IllegalArgumentException) {
                AppLog.w("OpenDashLink: was not bound: ${e.message}")
            }
        }
        if (binding) AppEventLog.event("link/unbind", "session=$session")
        binding = false
        remote = null
        AppEventLog.forward = null
        lastSent.clear()
        val hadNight = vehicle.night != null
        vehicle = VehicleState()
        if (hadNight) onNightChanged?.invoke()
    }

    private fun endNav() {
        if (!navActive) return
        navActive = false
        lastNav = null
        send(C.MSG_NAV_END, Bundle())
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service == null) return
            remote = Messenger(service)
            rebinds = 0
            AppLog.i("OpenDashLink: connected to OpenDash")
            AppEventLog.event("link/connected", "session=$session")
            AppEventLog.forward = { event, detail -> main.post { sendEvent(event, detail) } }
            send(C.MSG_HELLO, Bundle().apply {
                putInt(C.K_VERSION, C.VERSION)
                putString(C.K_APP, C.APP_ANDROID_AUTO)
                putInt(C.K_BUILD, BuildConfig.VERSION_CODE)
            })
            send(C.MSG_SESSION, sessionBundle())
            lastNav?.let { send(C.MSG_NAV, navBundle(it)) }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            // OpenDash died; Android rebinds by itself when it comes back.
            AppLog.w("OpenDashLink: OpenDash's link went away")
            AppEventLog.forward = null
            remote = null
            AppEventLog.event("link/disconnected", "session=$session")
            onLinkLost?.invoke()
        }

        override fun onBindingDied(name: ComponentName?) {
            AppLog.w("OpenDashLink: OpenDash's link died")
            AppEventLog.event("link/died", "session=$session")
            unbind()
            onLinkLost?.invoke()
            bindAgainLater()
        }
    }

    private fun send(what: Int, data: Bundle) {
        val to = remote ?: return
        try {
            to.send(Message.obtain(null, what).apply { this.data = data; replyTo = incoming })
        } catch (e: RemoteException) {
            AppLog.w("OpenDashLink: send $what failed: ${e.message}")
            if (what != C.MSG_EVENT) AppEventLog.event("link/send_failed", "what=$what ${e.javaClass.simpleName}", forward = false)
        }
    }

    /** One line of this app's log for OpenDash's ([C.MSG_EVENT]); already masked by [AppEventLog]. */
    private fun sendEvent(event: String, detail: String) =
        send(C.MSG_EVENT, Bundle().apply { putString(C.K_EVENT, event); putString(C.K_DETAIL, detail) })

    private fun sessionBundle() = Bundle().apply {
        putString(C.K_SESSION, session)
        putBoolean(C.K_SOUND_ON_PHONE, soundOnPhone)
    }

    private fun navBundle(u: NavUpdate) = Bundle().apply {
        putString(C.K_NAV_MANEUVER, u.maneuver)
        u.instruction?.let { putString(C.K_NAV_INSTRUCTION, it) }
        u.turnDistanceM?.let { putInt(C.K_NAV_TURN_DISTANCE_M, it) }
        u.road?.let { putString(C.K_NAV_ROAD, it) }
        u.remainingM?.let { putInt(C.K_NAV_REMAINING_M, it) }
        u.remainingS?.let { putInt(C.K_NAV_REMAINING_S, it) }
        u.etaEpochS?.let { putLong(C.K_NAV_ETA_EPOCH_S, it) }
    }

    private fun serviceIntent() = Intent().setClassName(C.OPENDASH, C.SERVICE)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private const val MAX_REBINDS = 10
    private const val REBIND_MS = 1_000L
    private const val REBIND_MAX_MS = 60_000L
    private const val PREFS = "opendash_link"
    private const val KEY_CAPACITY_SEEN = "capacity-seen"
    private const val KEY_MAKE = "make"
    private const val KEY_MODEL = "model"
    private const val KEY_YEAR = "year"
}
