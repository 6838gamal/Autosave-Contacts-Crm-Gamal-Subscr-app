package gamalsolutions.gamalprojects.autosavecontactscrm

import android.content.Context
import android.provider.Settings
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.squareup.moshi.Moshi
import gamalsolutions.gamalprojects.autosavecontactscrm.database.AppDatabase
import gamalsolutions.gamalprojects.autosavecontactscrm.database.Contact
import gamalsolutions.gamalprojects.autosavecontactscrm.managers.AppPreferences
import gamalsolutions.gamalprojects.autosavecontactscrm.managers.SubscriptionConstants
import gamalsolutions.gamalprojects.autosavecontactscrm.managers.UserIdentityManager
import gamalsolutions.gamalprojects.autosavecontactscrm.network.ClientSyncBatchRequest
import gamalsolutions.gamalprojects.autosavecontactscrm.network.ConfirmRecoverIdentityRequest
import gamalsolutions.gamalprojects.autosavecontactscrm.network.ConfirmRecoverIdentityResponse
import gamalsolutions.gamalprojects.autosavecontactscrm.network.FlexibleBooleanAdapterFactory
import gamalsolutions.gamalprojects.autosavecontactscrm.network.FlexibleIntAdapterFactory
import gamalsolutions.gamalprojects.autosavecontactscrm.network.FlexibleLongAdapterFactory
import gamalsolutions.gamalprojects.autosavecontactscrm.network.NullSafeStringAdapterFactory
import gamalsolutions.gamalprojects.autosavecontactscrm.network.RecoverIdentityRequest
import gamalsolutions.gamalprojects.autosavecontactscrm.network.RecoverIdentityResponse
import gamalsolutions.gamalprojects.autosavecontactscrm.network.ResilientSubscriptionResponseAdapterFactory
import gamalsolutions.gamalprojects.autosavecontactscrm.network.SubscriptionActivateRequest
import gamalsolutions.gamalprojects.autosavecontactscrm.network.SubscriptionApiResponse
import gamalsolutions.gamalprojects.autosavecontactscrm.network.SubscriptionApiService
import gamalsolutions.gamalprojects.autosavecontactscrm.network.SubscriptionConnectRequest
import gamalsolutions.gamalprojects.autosavecontactscrm.network.SubscriptionReviewRequest
import gamalsolutions.gamalprojects.autosavecontactscrm.network.SubscriptionUsageRequest
import gamalsolutions.gamalprojects.autosavecontactscrm.network.SubscriptionVerifyRequest
import gamalsolutions.gamalprojects.autosavecontactscrm.repositories.StartupAccountBindingResult
import gamalsolutions.gamalprojects.autosavecontactscrm.repositories.SubscriptionRepository
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MobileApiV3AndPhoneOnlyTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var moshi: Moshi

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("subscription_identity_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        Settings.Secure.putString(context.contentResolver, Settings.Secure.ANDROID_ID, "api_v3_test_android_id")
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        moshi = Moshi.Builder()
            .add(ResilientSubscriptionResponseAdapterFactory())
            .add(NullSafeStringAdapterFactory())
            .add(FlexibleIntAdapterFactory())
            .add(FlexibleBooleanAdapterFactory())
            .add(FlexibleLongAdapterFactory())
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun parseAndNormalizeAccount_rejectsEmail_acceptsPhoneOnly() {
        assertNull(SubscriptionConstants.parseAndNormalizeAccount("user@example.com"))
        assertNull(SubscriptionConstants.parseRecoveryContactWithCountryCode(true, "user@example.com", "", ""))

        val phoneParsed = SubscriptionConstants.parseAndNormalizeAccount("+967771234567")
        assertNotNull(phoneParsed)
        assertEquals(SubscriptionConstants.ACCOUNT_TYPE_PHONE, phoneParsed?.accountType)
        assertEquals("771234567", phoneParsed?.accountId)

        val withCode = SubscriptionConstants.parseRecoveryContactWithCountryCode(false, "", "+967", "771234567")
        assertNotNull(withCode)
        assertEquals(SubscriptionConstants.ACCOUNT_TYPE_PHONE, withCode?.accountType)
        assertEquals("+967771234567", withCode?.accountId)
    }

    @Test
    fun resilientAdapter_parsesFastApiDetail_andWarningConflict_andFiltersDevPlaceholder() {
        val adapter = moshi.adapter(SubscriptionApiResponse::class.java)

        val detailParsed = adapter.fromJson("""{"detail":"تعارض في البيانات: رقم الجوال مرتبط بكود آخر"}""")
        assertNotNull(detailParsed)
        assertEquals("تعارض في البيانات: رقم الجوال مرتبط بكود آخر", detailParsed?.resolvedErrorMessage())

        val warningJson = """
            {
              "valid": false,
              "is_subscribed": true,
              "is_active": false,
              "status": "connected",
              "message": "تم الاتصال بنجاح",
              "code": "DEV-ABC123DEF456",
              "plan_label": "FREE",
              "warning": "bound_phone_or_email_conflict",
              "warning_message": "الرقم/البريد مرتبط بكود آخر. تم الاتصال بالكود الحالي دون ربط الرقم."
            }
        """.trimIndent()
        val warningResp = adapter.fromJson(warningJson)
        assertNotNull(warningResp)
        assertTrue(warningResp!!.isFreePlaceholderCode())
        assertFalse(warningResp.hasActiveSubscriptionIndicators())
        assertTrue(warningResp.hasBoundPhoneConflictWarning())
        assertEquals(
            "الرقم/البريد مرتبط بكود آخر. تم الاتصال بالكود الحالي دون ربط الرقم.",
            warningResp.resolvedWarningMessage()
        )
    }

    @Test
    fun bindStartupRecoveryAccount_handlesHttp200ConflictWarning_withoutSavingLocally() = runTest {
        val adapter = moshi.adapter(SubscriptionApiResponse::class.java)
        val conflictBody = adapter.fromJson(
            """
            {
              "valid": false,
              "is_subscribed": true,
              "is_active": false,
              "status": "connected",
              "message": "تم الاتصال بنجاح",
              "code": "DEV-ABC123DEF456",
              "plan_label": "FREE",
              "warning": "bound_phone_or_email_conflict",
              "warning_message": "الرقم مرتبط بكود آخر. تم الاتصال بالكود الحالي دون ربط الرقم."
            }
            """.trimIndent()
        )!!
        val api = object : SubscriptionApiService {
            override suspend fun connectAndSyncUser(authorization: String?, apiKey: String?, request: SubscriptionConnectRequest): Response<SubscriptionApiResponse> {
                assertNull(request.email)
                assertEquals("+967772920748", request.phone)
                return Response.success(conflictBody)
            }
            override suspend fun activateCode(authorization: String?, apiKey: String?, request: SubscriptionActivateRequest) = Response.success(SubscriptionApiResponse())
            override suspend fun verifySession(authorization: String?, apiKey: String?, request: SubscriptionVerifyRequest) = Response.success(SubscriptionApiResponse())
            override suspend fun reportUsage(authorization: String?, apiKey: String?, request: SubscriptionUsageRequest) = Response.success(SubscriptionApiResponse())
            override suspend fun submitReviewRequest(authorization: String?, apiKey: String?, request: SubscriptionReviewRequest) = Response.success(SubscriptionApiResponse())
            override suspend fun syncClients(authorization: String?, apiKey: String?, request: ClientSyncBatchRequest) = Response.success(SubscriptionApiResponse())
            override suspend fun recoverIdentity(authorization: String?, apiKey: String?, request: RecoverIdentityRequest) = Response.success(RecoverIdentityResponse())
            override suspend fun confirmRecoverIdentity(authorization: String?, apiKey: String?, request: ConfirmRecoverIdentityRequest) = Response.success(ConfirmRecoverIdentityResponse())
        }

        val repo = SubscriptionRepository(db, apiServiceOverride = api)
        val result = repo.bindStartupRecoveryAccount(context, isEmailMode = false, emailInput = "", countryCodeInput = "+967", phoneInput = "772920748")
        assertTrue(result is StartupAccountBindingResult.AccountAlreadyExists)
        assertNull(AppPreferences.getBoundRecoveryContact(context))
    }

    @Test
    fun syncSingleClientToDatabase_respectsOptInAndSendsContactsArrayWithNotes() = runTest {
        var capturedRequest: ClientSyncBatchRequest? = null
        val api = object : SubscriptionApiService {
            override suspend fun connectAndSyncUser(authorization: String?, apiKey: String?, request: SubscriptionConnectRequest) = Response.success(SubscriptionApiResponse())
            override suspend fun activateCode(authorization: String?, apiKey: String?, request: SubscriptionActivateRequest) = Response.success(SubscriptionApiResponse())
            override suspend fun verifySession(authorization: String?, apiKey: String?, request: SubscriptionVerifyRequest) = Response.success(SubscriptionApiResponse())
            override suspend fun reportUsage(authorization: String?, apiKey: String?, request: SubscriptionUsageRequest) = Response.success(SubscriptionApiResponse())
            override suspend fun submitReviewRequest(authorization: String?, apiKey: String?, request: SubscriptionReviewRequest) = Response.success(SubscriptionApiResponse())
            override suspend fun syncClients(authorization: String?, apiKey: String?, request: ClientSyncBatchRequest): Response<SubscriptionApiResponse> {
                capturedRequest = request
                return Response.success(SubscriptionApiResponse(success = true))
            }
            override suspend fun recoverIdentity(authorization: String?, apiKey: String?, request: RecoverIdentityRequest) = Response.success(RecoverIdentityResponse())
            override suspend fun confirmRecoverIdentity(authorization: String?, apiKey: String?, request: ConfirmRecoverIdentityRequest) = Response.success(ConfirmRecoverIdentityResponse())
        }

        val repo = SubscriptionRepository(db, apiServiceOverride = api)
        val contact = Contact(
            phone = "+967771234567",
            originalPhone = "771234567",
            name = "عميل 1",
            source = "CALL",
            timestamp = 1000L,
            lastActivity = 2000L,
            interactionCount = 3,
            isSyncedToPhone = true
        )

        // Default OFF -> never uploads
        assertFalse(AppPreferences.isCloudContactsSyncEnabled(context))
        assertFalse(repo.syncSingleClientToDatabase(context, contact))
        assertNull(capturedRequest)

        // Explicitly enabled -> sends `contacts` array with `notes` and `device_id`
        AppPreferences.setCloudContactsSyncEnabled(context, true)
        assertTrue(repo.syncSingleClientToDatabase(context, contact))
        assertNotNull(capturedRequest)
        assertEquals(1, capturedRequest!!.contacts.size)
        assertEquals("+967771234567", capturedRequest!!.contacts.first().phone)
        assertTrue(capturedRequest!!.contacts.first().notes.orEmpty().contains("source=CALL"))
        assertTrue(capturedRequest!!.deviceId.isNotBlank())
    }
}
