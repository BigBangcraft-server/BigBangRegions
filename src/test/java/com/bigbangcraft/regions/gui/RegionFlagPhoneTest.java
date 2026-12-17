package com.bigbangcraft.regions.gui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.bigbangcraft.regions.domain.RegionRole;
import com.bigbangcraft.regions.flag.RegionFlagRegistry;
import org.junit.jupiter.api.Test;

class RegionFlagPhoneTest {
    @Test void phoneUsesEachFlagsConfiguredRoles() {
        var build = RegionFlagRegistry.getByCategory(RegionFlagRegistry.CATEGORY_BUILD).stream()
                .filter(flag -> flag.getId().equals("visitor-build")).findFirst().orElseThrow();
        var usage = RegionFlagRegistry.getByCategory(RegionFlagRegistry.CATEGORY_ACCESS).stream()
                .filter(flag -> flag.getId().equals("visitor-usage")).findFirst().orElseThrow();
        assertTrue(RegionFlagPhone.canRoleEdit(RegionRole.OWNER, build.getEditableBy()));
        assertTrue(RegionFlagPhone.canRoleEdit(RegionRole.LEADER, build.getEditableBy()));
        assertFalse(RegionFlagPhone.canRoleEdit(RegionRole.MANAGER, build.getEditableBy()));
        assertTrue(RegionFlagPhone.canRoleEdit(RegionRole.MANAGER, usage.getEditableBy()));
        assertFalse(RegionFlagPhone.canRoleEdit(RegionRole.MEMBER, usage.getEditableBy()));
        assertFalse(RegionFlagPhone.canRoleEdit(null, usage.getEditableBy()));
    }
}
