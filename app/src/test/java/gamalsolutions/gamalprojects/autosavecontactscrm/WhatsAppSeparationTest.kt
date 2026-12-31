package gamalsolutions.gamalprojects.autosavecontactscrm

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import gamalsolutions.gamalprojects.autosavecontactscrm.database.AppDatabase
import gamalsolutions.gamalprojects.autosavecontactscrm.database.Contact
import gamalsolutions.gamalprojects.autosavecontactscrm.managers.PermissionManager
import gamalsolutions.gamalprojects.autosavecontactscrm.managers.WhatsAppMonitoringConfig
import gamalsolutions.gamalprojects.autosavecontactscrm.presentation.matchesContactFilter
import gamalsolutions.gamalprojects.autosavecontactscrm.repositories.ContactsRepository
import gamalsolutions.gamalprojects.autosavecontactscrm.services.CrmCallScreeningService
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WhatsAppSeparationTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("whatsapp_monitoring_prefs", Context.MODE_PRIVATE).edit().clear().apply()
        context.getSharedPreferences("free_quota_prefs", Context.MODE_PRIVATE).edit().clear().apply()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `runtime permissions contain only safe contacts and notification permissions`() {
        val perms = PermissionManager.RUNTIME_PERMISSIONS
        assertTrue(perms.contains(android.Manifest.permission.READ_CONTACTS))
        assertTrue(perms.contains(android.Manifest.permission.WRITE_CONTACTS))
        assertFalse(perms.contains(android.Manifest.permission.READ_CALL_LOG))
        assertFalse(perms.contains(android.Manifest.permission.READ_PHONE_STATE))
        assertFalse(perms.contains(android.Manifest.permission.RECEIVE_SMS))
        assertFalse(perms.contains(android.Manifest.permission.READ_SMS))
    }

    @Test
    fun `notification monitoring toggles operate independently for whatsapp and whatsapp business`() = runTest {
        val repo = ContactsRepository(db)
        val listener = Robolectric.buildService(NotificationListenerServiceImpl::class.java).get()
        listener.repo = repo

        // Disable regular WhatsApp notification monitoring; keep WhatsApp Business enabled
        WhatsAppMonitoringConfig.setWhatsAppNotificationMonitoringEnabled(context, false)
        WhatsAppMonitoringConfig.setWhatsAppBusinessNotificationMonitoringEnabled(context, true)

        val savedFromWa = listener.processNotificationContentSync(
            packageName = WhatsAppMonitoringConfig.PKG_WHATSAPP,
            title = "+967 777 111 222",
            text = "مرحبا من واتساب"
        )
        assertFalse(savedFromWa)

        val savedFromW4b = listener.processNotificationContentSync(
            packageName = WhatsAppMonitoringConfig.PKG_WHATSAPP_BUSINESS,
            title = "+967 777 333 444",
            text = "مرحبا من واتساب الأعمال"
        )
        assertTrue(savedFromW4b)

        val contacts = db.contactDao().getAllContactsSync()
        assertEquals(1, contacts.size)
        assertEquals(WhatsAppMonitoringConfig.SOURCE_WHATSAPP_BUSINESS, contacts[0].source)

        // Now reverse: enable regular WhatsApp and disable WhatsApp Business
        WhatsAppMonitoringConfig.setWhatsAppNotificationMonitoringEnabled(context, true)
        WhatsAppMonitoringConfig.setWhatsAppBusinessNotificationMonitoringEnabled(context, false)

        val blockedW4b = listener.processNotificationContentSync(
            packageName = WhatsAppMonitoringConfig.PKG_WHATSAPP_BUSINESS,
            title = "+967 777 555 666",
            text = "رسالة أعمال جديدة"
        )
        assertFalse(blockedW4b)

        val allowedWa = listener.processNotificationContentSync(
            packageName = WhatsAppMonitoringConfig.PKG_WHATSAPP,
            title = "+967 777 111 222",
            text = "مرحبا مجدداً"
        )
        assertTrue(allowedWa)

        val allContacts = db.contactDao().getAllContactsSync()
        assertEquals(2, allContacts.size)
        assertNotNull(allContacts.find { it.source == WhatsAppMonitoringConfig.SOURCE_WHATSAPP })
        assertNotNull(allContacts.find { it.source == WhatsAppMonitoringConfig.SOURCE_WHATSAPP_BUSINESS })
    }

    @Test
    fun `call screening service saves incoming and outgoing numbers and deduplicates repeats`() = runTest {
        val repo = ContactsRepository(db)
        val screeningService = Robolectric.buildService(CrmCallScreeningService::class.java).get()
        screeningService.repo = repo

        val savedIncoming = screeningService.handleCallScreeningSync(
            phoneNumber = "+966 50 123 4567",
            sourceLabel = CrmCallScreeningService.SOURCE_INCOMING_CALL
        )
        assertTrue(savedIncoming)

        // Duplicate within 60 seconds should be ignored
        val duplicateIncoming = screeningService.handleCallScreeningSync(
            phoneNumber = "+966501234567",
            sourceLabel = CrmCallScreeningService.SOURCE_INCOMING_CALL
        )
        assertFalse(duplicateIncoming)

        val savedOutgoing = screeningService.handleCallScreeningSync(
            phoneNumber = "+967 777 888 999",
            sourceLabel = CrmCallScreeningService.SOURCE_OUTGOING_CALL
        )
        assertTrue(savedOutgoing)

        // Invalid/short handles must be ignored
        assertFalse(screeningService.handleCallScreeningSync("123", CrmCallScreeningService.SOURCE_CALL))
        assertFalse(screeningService.handleCallScreeningSync("", CrmCallScreeningService.SOURCE_CALL))

        val contacts = db.contactDao().getAllContactsSync()
        assertEquals(2, contacts.size)
        assertNotNull(contacts.find { it.source == CrmCallScreeningService.SOURCE_INCOMING_CALL })
        assertNotNull(contacts.find { it.source == CrmCallScreeningService.SOURCE_OUTGOING_CALL })
    }

    @Test
    fun `contacts source filter separates whatsapp and whatsapp business contacts cleanly`() {
        val waContact = Contact(
            name = "عميل 1",
            phone = "967777100100",
            originalPhone = "+967777100100",
            source = WhatsAppMonitoringConfig.SOURCE_WHATSAPP,
            isSyncedToPhone = true
        )
        val w4bContact = Contact(
            name = "عميل 2",
            phone = "967777200200",
            originalPhone = "+967777200200",
            source = WhatsAppMonitoringConfig.SOURCE_WHATSAPP_BUSINESS,
            isSyncedToPhone = true
        )
        val callContact = Contact(
            name = "عميل 3",
            phone = "967777300300",
            originalPhone = "+967777300300",
            source = CrmCallScreeningService.SOURCE_INCOMING_CALL,
            isSyncedToPhone = true
        )

        val list = listOf(waContact, w4bContact, callContact)
        assertEquals(3, list.filter { matchesContactFilter(it, "الكل") }.size)
        assertEquals(listOf(waContact), list.filter { matchesContactFilter(it, "واتساب") })
        assertEquals(listOf(w4bContact), list.filter { matchesContactFilter(it, "واتساب الأعمال") })
        assertEquals(listOf(callContact), list.filter { matchesContactFilter(it, CrmCallScreeningService.SOURCE_INCOMING_CALL) })
    }
}
