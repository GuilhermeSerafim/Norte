package br.com.norte.android;

import android.content.pm.PackageManager;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OfferAlertPermissionTest {
    @Test public void grantedPermissionDoesNotDeferChannelRepair() {
        assertFalse(TestActivity.shouldRequestOfferAlerts(33, PackageManager.PERMISSION_GRANTED, false));
    }

    @Test public void deniedPermissionIsRequestedOnTheFirstStartOnAndroid13() {
        assertTrue(TestActivity.shouldRequestOfferAlerts(33, PackageManager.PERMISSION_DENIED, false));
    }

    @Test public void deniedPermissionIsNotRequestedAgain() {
        assertFalse(TestActivity.shouldRequestOfferAlerts(33, PackageManager.PERMISSION_DENIED, true));
    }

    @Test public void android12DoesNotRequestNotificationPermission() {
        assertFalse(TestActivity.shouldRequestOfferAlerts(32, PackageManager.PERMISSION_DENIED, false));
    }
}
