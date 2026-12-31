package gamalsolutions.gamalprojects.autosavecontactscrm.services

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log
import gamalsolutions.gamalprojects.autosavecontactscrm.database.AppDatabase
import gamalsolutions.gamalprojects.autosavecontactscrm.managers.PhoneNumberUtils
import gamalsolutions.gamalprojects.autosavecontactscrm.repositories.ContactsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Policy-compliant CallScreeningService replacing legacy READ_CALL_LOG / READ_PHONE_STATE receivers.
 *
 * Strictly observes incoming/outgoing caller handles to auto-save unknown numbers to Contacts CRM.
 * Never blocks, rejects, silences, or modifies call delivery.
 */
class CrmCallScreeningService : CallScreeningService() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val recentlyProcessed = ConcurrentHashMap<String, Long>()
    internal lateinit var repo: ContactsRepository

    override fun onCreate() {
        super.onCreate()
        if (!::repo.isInitialized) {
            repo = ContactsRepository(AppDatabase.getDatabase(this))
        }
        Log.d(TAG, "CrmCallScreeningService created")
    }

    override fun onScreenCall(callDetails: Call.Details) {
        // Always allow the call immediately without blocking, rejecting, or silencing it.
        respondToCall(callDetails, CallResponse.Builder().build())

        val rawNumber = callDetails.handle?.schemeSpecificPart
        val sourceLabel = resolveCallSourceLabel(callDetails)
        if (rawNumber.isNullOrBlank()) {
            Log.d(TAG, "Call handle is empty; skipping auto-save.")
            return
        }

        serviceScope.launch {
            handleCallScreeningSync(rawNumber, sourceLabel)
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        Log.d(TAG, "CrmCallScreeningService destroyed")
        super.onDestroy()
    }

    internal suspend fun handleCallScreeningSync(
        phoneNumber: String?,
        sourceLabel: String = SOURCE_CALL
    ): Boolean {
        val raw = phoneNumber?.trim().orEmpty()
        if (raw.isEmpty()) return false

        val normalized = PhoneNumberUtils.normalize(raw)
        if (normalized.length < 7) {
            Log.d(TAG, "Ignoring short/invalid call handle: $raw")
            return false
        }

        val (cc, _) = PhoneNumberUtils.extractCountryCodeAndNational(raw)
        val dedupKey = "${cc.orEmpty()}:$normalized"
        val now = System.currentTimeMillis()
        val lastSeen = recentlyProcessed[dedupKey]
        if (lastSeen != null && (now - lastSeen) < DEDUP_WINDOW_MS) {
            return false
        }
        recentlyProcessed[dedupKey] = now
        if (recentlyProcessed.size > 500) {
            recentlyProcessed.entries.removeIf { (now - it.value) > DEDUP_CLEANUP_MS }
        }

        if (!::repo.isInitialized) {
            repo = ContactsRepository(AppDatabase.getDatabase(applicationContext))
        }

        Log.i(TAG, "Processing $sourceLabel number via CallScreeningService: $raw")
        return repo.processNewConnection(
            applicationContext,
            raw,
            sourceLabel,
            "$sourceLabel عبر خدمة فرز المكالمات"
        )
    }

    internal fun resolveCallSourceLabel(callDetails: Call.Details): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            when (callDetails.callDirection) {
                Call.Details.DIRECTION_INCOMING -> SOURCE_INCOMING_CALL
                Call.Details.DIRECTION_OUTGOING -> SOURCE_OUTGOING_CALL
                else -> SOURCE_CALL
            }
        } else {
            SOURCE_CALL
        }
    }

    companion object {
        private const val TAG = "CrmCallScreeningService"
        const val SOURCE_CALL = "مكالمة"
        const val SOURCE_INCOMING_CALL = "مكالمة واردة"
        const val SOURCE_OUTGOING_CALL = "مكالمة صادرة"
        private const val DEDUP_WINDOW_MS = 60_000L
        private const val DEDUP_CLEANUP_MS = 120_000L
    }
}
