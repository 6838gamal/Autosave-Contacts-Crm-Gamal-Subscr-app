package gamalsolutions.gamalprojects.autosavecontactscrm

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import gamalsolutions.gamalprojects.autosavecontactscrm.database.AppDatabase
import gamalsolutions.gamalprojects.autosavecontactscrm.managers.NativeContactsGateway
import gamalsolutions.gamalprojects.autosavecontactscrm.managers.NativePhoneContact
import gamalsolutions.gamalprojects.autosavecontactscrm.managers.PhoneNumberUtils
import gamalsolutions.gamalprojects.autosavecontactscrm.managers.SubscriptionConstants
import gamalsolutions.gamalprojects.autosavecontactscrm.repositories.ContactsRepository
import gamalsolutions.gamalprojects.autosavecontactscrm.services.NotificationListenerServiceImpl
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class RecordingNativeContactsGateway : NativeContactsGateway {
    val saved = mutableListOf<Pair<String, String>>()

    override fun hasContactsPermissions(context: Context): Boolean = true

    override fun findNativeContactsByNumber(context: Context, phoneNumber: String): List<NativePhoneContact> =
        emptyList()

    override fun getAllNativePhoneContacts(context: Context): List<NativePhoneContact> = emptyList()

    override fun saveToNativeContacts(context: Context, name: String, phoneNumber: String): Boolean {
        saved.add(name to phoneNumber)
        return true
    }

    override fun saveToGoogleContacts(context: Context, name: String, phoneNumber: String, gmailAccount: String): Boolean {
        saved.add(name to phoneNumber)
        return true
    }

    override fun renameNativeContact(context: Context, rawContactId: Long, newName: String): Boolean = true
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SaudiPhoneNumberHandlingTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var fakeNative: RecordingNativeContactsGateway
    private lateinit var repo: ContactsRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        fakeNative = RecordingNativeContactsGateway()
        repo = ContactsRepository(db, fakeNative)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun saudiNumbers_normalizeAndConvertToE164WithoutYemenPrefix() {
        assertEquals("966" to "501234567", PhoneNumberUtils.extractCountryCodeAndNational("+966 50 123 4567"))
        assertEquals("966" to "501234567", PhoneNumberUtils.extractCountryCodeAndNational("\u2066+966\u00A050\u00A0123\u00A04567\u2069"))
        assertEquals("966" to "501234567", PhoneNumberUtils.extractCountryCodeAndNational("+9660501234567"))
        assertEquals("966" to "501234567", PhoneNumberUtils.extractCountryCodeAndNational("00966501234567"))
        assertEquals("966" to "501234567", PhoneNumberUtils.extractCountryCodeAndNational("966501234567"))
        assertEquals("966" to "112345678", PhoneNumberUtils.extractCountryCodeAndNational("966112345678"))

        // Local Saudi mobile (05x) and landline (01x) must resolve to +966, not +967
        assertEquals("+966501234567", PhoneNumberUtils.toE164("0501234567"))
        assertEquals("+966551234567", PhoneNumberUtils.toE164("551234567"))
        assertEquals("+966112345678", PhoneNumberUtils.toE164("0112345678"))

        // Yemen local mobile still resolves to +967
        assertEquals("+967777123456", PhoneNumberUtils.toE164("0777123456"))

        // All Saudi mobile variants compare equal
        assertTrue(PhoneNumberUtils.areNumbersEqual("+966 50 123 4567", "0501234567"))
        assertTrue(PhoneNumberUtils.areNumbersEqual("966501234567", "00966501234567"))
        assertTrue(PhoneNumberUtils.areNumbersEqual("+9660501234567", "+٩٦٦ ٥٠ ١٢٣ ٤٥٦٧"))
        assertFalse(PhoneNumberUtils.areNumbersEqual("+966501234567", "+967501234567"))
    }

    @Test
    fun notificationExtractor_handlesSaudiRtlNbspAndArabicIndicFormats() {
        val rtlNbsp = NotificationListenerServiceImpl.extractPhoneAndPushName(
            title = "\u2066+966\u00A050\u00A0123\u00A04567\u2069",
            text = "السلام عليكم"
        )
        assertNotNull(rtlNbsp)
        assertEquals("+966501234567", rtlNbsp?.phoneNumber)

        val arabicIndic = NotificationListenerServiceImpl.extractPhoneAndPushName(
            title = "\u2066+٩٦٦\u202F٥٥\u202F٩٨٧\u202F٦٥٤٣\u2069",
            text = "~ فهد: بكم السعر؟"
        )
        assertNotNull(arabicIndic)
        assertEquals("+966559876543", arabicIndic?.phoneNumber)
        assertEquals("فهد", arabicIndic?.pushName)

        val embeddedWithNbsp = NotificationListenerServiceImpl.extractPhoneAndPushName(
            title = "~ أبو خالد (\u2066+966\u00A054\u00A0321\u00A09876\u2069)"
        )
        assertNotNull(embeddedWithNbsp)
        assertEquals("+966543219876", embeddedWithNbsp?.phoneNumber)
        assertEquals("أبو خالد", embeddedWithNbsp?.pushName)

        val fallbackArabicDigits = NotificationListenerServiceImpl.extractPhoneAndPushName(
            title = "~ متجر الرياض",
            senderHint = "\u2066+٩٦٦ ٥٣ ١١١ ٢٢٢٢\u2069"
        )
        assertNotNull(fallbackArabicDigits)
        assertEquals("+966531112222", fallbackArabicDigits?.phoneNumber)
        assertEquals("متجر الرياض", fallbackArabicDigits?.pushName)
    }

    @Test
    fun repository_savesSaudiNumbersWithInternationalPlusFormat() = runTest {
        assertTrue(repo.processNewConnection(context, "\u2066+966\u00A050\u00A0123\u00A04567\u2069", "واتساب", "مرحبا"))
        assertTrue(repo.processNewConnection(context, "966559876543", "مكالمة واردة", ""))
        assertTrue(repo.processNewConnection(context, "+9660531112222", "واتساب أعمال", "استفسار"))
        assertTrue(repo.processNewConnection(context, "00966112345678", "مكالمة واردة", ""))

        val savedNumbers = fakeNative.saved.map { it.second }
        assertEquals(
            listOf("+966501234567", "+966559876543", "+966531112222", "+966112345678"),
            savedNumbers
        )

        // Duplicate Saudi number in another format must not save twice
        assertFalse(repo.processNewConnection(context, "0501234567", "واتساب", "تكرار"))
        assertEquals(4, db.contactDao().getAllContactsSync().size)
    }

    @Test
    fun subscriptionConstants_deduplicatesPastedSaudiCountryCode() {
        assertEquals(
            "+966501234567",
            SubscriptionConstants.normalizePhoneWithCountryCodeOrNull("+966", "966501234567")
        )
        assertEquals(
            "+966501234567",
            SubscriptionConstants.normalizePhoneWithCountryCodeOrNull("+966", "\u2066+966 50 123 4567\u2069")
        )
        assertEquals(
            "+966501234567",
            SubscriptionConstants.normalizePhoneWithCountryCodeOrNull("+966", "0501234567")
        )
    }
}
