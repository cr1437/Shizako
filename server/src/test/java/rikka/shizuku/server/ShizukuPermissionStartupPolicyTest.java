package rikka.shizuku.server;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ShizukuPermissionStartupPolicyTest {

    @Test
    public void persistedAllowedSurvivesMissingRuntimePermission() {
        assertEquals(
                ConfigManager.FLAG_ALLOWED,
                ShizukuPermissionStartupPolicy.permissionFlagsForStartup(
                        ConfigManager.FLAG_ALLOWED, false));
    }

    @Test
    public void persistedDeniedSurvivesStillGrantedRuntimePermission() {
        assertEquals(
                ConfigManager.FLAG_DENIED,
                ShizukuPermissionStartupPolicy.permissionFlagsForStartup(
                        ConfigManager.FLAG_DENIED, true));
    }

    @Test
    public void runtimePermissionIsUsedOnlyWithoutPersistedChoice() {
        assertEquals(
                ConfigManager.FLAG_ALLOWED,
                ShizukuPermissionStartupPolicy.permissionFlagsForStartup(0, true));
        assertEquals(
                0,
                ShizukuPermissionStartupPolicy.permissionFlagsForStartup(0, false));
    }

    @Test
    public void storageProxyFlagIsNotAPermissionChoice() {
        assertEquals(
                ConfigManager.FLAG_ALLOWED,
                ShizukuPermissionStartupPolicy.permissionFlagsForStartup(
                        ConfigManager.FLAG_STORAGE_PROXY, true));
        assertEquals(
                0,
                ShizukuPermissionStartupPolicy.permissionFlagsForStartup(
                        ConfigManager.FLAG_STORAGE_PROXY, false));
    }

    @Test
    public void corruptedAllowedAndDeniedFailsClosed() {
        assertEquals(
                ConfigManager.FLAG_DENIED,
                ShizukuPermissionStartupPolicy.permissionFlagsForStartup(
                        ConfigManager.FLAG_ALLOWED | ConfigManager.FLAG_DENIED, true));
    }
}
