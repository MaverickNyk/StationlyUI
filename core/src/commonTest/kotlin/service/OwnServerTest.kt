package com.stationly.core.service

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OwnServerTest {
    private val base = "https://staging-api.stationly.co.uk"

    @Test
    fun aLogoOnOurServerIsFetched() {
        assertTrue(isOwnServer("https://staging-api.stationly.co.uk/icons/operators/GN.png?v=4", base))
        assertTrue(isOwnServer("https://STAGING-API.stationly.co.uk/icons/operators/GN.png", base))
    }

    @Test
    fun anyOtherHostIsNot() {
        assertFalse(isOwnServer("https://example.com/icons/operators/GN.png", base))
        assertFalse(isOwnServer("https://staging-api.stationly.co.uk.example.com/x.png", base))
        assertFalse(isOwnServer("https://api.stationly.co.uk/icons/operators/GN.png", base))
    }

    @Test
    fun plainHttpOrAnotherPortIsNot() {
        assertFalse(isOwnServer("http://staging-api.stationly.co.uk/icons/operators/GN.png", base))
        assertFalse(isOwnServer("https://staging-api.stationly.co.uk:8443/icons/operators/GN.png", base))
    }

    @Test
    fun somethingThatIsNotALinkIsNot() {
        assertFalse(isOwnServer("", base))
        assertFalse(isOwnServer("not a link", base))
        assertFalse(isOwnServer("/icons/operators/GN.png", base))
    }

    @Test
    fun aLocalDevServerStillWorks() {
        assertTrue(isOwnServer("http://10.0.2.2:3000/icons/operators/GN.png", "http://10.0.2.2:3000"))
    }
}
