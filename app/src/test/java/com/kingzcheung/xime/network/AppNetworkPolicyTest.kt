package com.kingzcheung.xime.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNetworkPolicyTest {
    @Test fun `offline stays blocked even when INTERNET is granted`() {
        assertFalse(AppNetworkPolicy.isAllowed(offline = true, hasInternetPermission = true))
        assertFalse(AppNetworkPolicy.isAllowed(offline = true, hasInternetPermission = false))
    }

    @Test fun `online builds require INTERNET permission`() {
        assertFalse(AppNetworkPolicy.isAllowed(offline = false, hasInternetPermission = false))
        assertTrue(AppNetworkPolicy.isAllowed(offline = false, hasInternetPermission = true))
    }
}
