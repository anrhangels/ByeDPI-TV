package io.github.dovecoteescapee.byedpi

import io.github.dovecoteescapee.byedpi.activities.newerVersion
import org.junit.Assert.*
import org.junit.Test

class ReleaseVersionTest {
    @Test fun comparesNumerically() {
        assertEquals(100, newerVersion("v100", 99))
        assertNull(newerVersion("v11", 11))
        assertNull(newerVersion("v9", 11))
    }

    @Test fun rejectsUnexpectedTags() {
        listOf("v0", "v01", "v12-beta", "12", "v2147483648", "v12/other").forEach {
            assertThrows(IllegalArgumentException::class.java) { newerVersion(it, 11) }
        }
    }
}
