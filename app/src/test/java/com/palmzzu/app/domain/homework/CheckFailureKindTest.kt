package com.palmzzu.app.domain.homework

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckFailureKindTest {

    @Test
    fun `settings failures stay retryable after user fixes config`() {
        assertTrue(CheckFailureKind.NOT_CONFIGURED.fixedInSettings)
        assertTrue(CheckFailureKind.INVALID_URL.fixedInSettings)
        assertTrue(CheckFailureKind.AUTH.fixedInSettings)
        assertTrue(CheckFailureKind.QUOTA.fixedInSettings)

        assertFalse(CheckFailureKind.INPUT_INVALID.fixedInSettings)
        assertFalse(CheckFailureKind.NETWORK.fixedInSettings)
        assertFalse(CheckFailureKind.TIMEOUT.fixedInSettings)
        assertFalse(CheckFailureKind.INVALID_OUTPUT.fixedInSettings)
        assertFalse(CheckFailureKind.INTERRUPTED.fixedInSettings)
    }
}