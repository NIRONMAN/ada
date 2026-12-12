package dev.ada.mobile

import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingPermissionsTest {
    @Test fun setupProgressCountsOnlyApplicablePermissions() {
        val older = permissions(Build.VERSION_CODES.TIRAMISU).copy(fullScreenAllowed = true)
        assertEquals(2, older.requiredCount)
        assertEquals(2, older.grantedCount)
        assertEquals(0, older.copy(usageAccessAllowed = false, notificationsAllowed = false).grantedCount)

        val newer = permissions(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        assertEquals(3, newer.requiredCount)
        assertEquals(2, newer.grantedCount)
        assertEquals(3, newer.copy(fullScreenAllowed = true).grantedCount)
    }

    @Test fun olderAndroidUsesSettingsOnlyIfNotificationsAreOff() {
        val allowed = permissions(Build.VERSION_CODES.S_V2)
        assertTrue(allowed.canContinue)
        assertFalse(allowed.requiresFullScreenAccess)
        assertNull(allowed.notificationAction)

        val blocked = allowed.copy(notificationsAllowed = false)
        assertFalse(blocked.canContinue)
        assertEquals(NotificationPermissionAction.SETTINGS, blocked.notificationAction)
    }

    @Test fun android13RequiresNotificationsAndOffersRecoveryAfterDenial() {
        val blocked = permissions(Build.VERSION_CODES.TIRAMISU).copy(notificationsAllowed = false)
        assertFalse(blocked.canContinue)
        assertEquals(NotificationPermissionAction.REQUEST, blocked.notificationAction)
        assertFalse(blocked.showNotificationSettingsShortcut)

        val denied = blocked.copy(notificationRequested = true, showNotificationRationale = true)
        assertFalse(denied.canContinue)
        assertEquals(NotificationPermissionAction.REQUEST, denied.notificationAction)
        assertTrue(denied.showNotificationSettingsShortcut)

        val settingsOnly = denied.copy(showNotificationRationale = false)
        assertFalse(settingsOnly.canContinue)
        assertEquals(NotificationPermissionAction.SETTINGS, settingsOnly.notificationAction)

        val grantedInSettings = settingsOnly.copy(notificationsAllowed = true)
        assertTrue(grantedInSettings.canContinue)
        assertNull(grantedInSettings.notificationAction)
    }

    @Test fun android14RequiresAllThreeGrants() {
        val blocked = permissions(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        assertTrue(blocked.requiresFullScreenAccess)
        assertFalse(blocked.canContinue)
        assertFalse(blocked.copy(notificationsAllowed = false, fullScreenAllowed = true).canContinue)
        assertTrue(blocked.copy(fullScreenAllowed = true).canContinue)
    }

    @Test fun usageAccessIsRequiredBeforeContinueOnSupportedVersions() {
        for (sdk in listOf(Build.VERSION_CODES.O, Build.VERSION_CODES.TIRAMISU, Build.VERSION_CODES.UPSIDE_DOWN_CAKE)) {
            val allowed = permissions(sdk).copy(fullScreenAllowed = true)
            assertTrue(allowed.canContinue)
            assertFalse(allowed.copy(usageAccessAllowed = false).canContinue)
        }
    }

    private fun permissions(sdk: Int) = OnboardingPermissions(
        sdk = sdk,
        notificationsAllowed = true,
        fullScreenAllowed = false,
        usageAccessAllowed = true,
        notificationRequested = false,
        showNotificationRationale = false,
    )
}
