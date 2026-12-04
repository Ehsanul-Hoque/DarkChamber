package dev.ehsanfahad.darkchamber.app.export

import dev.ehsanfahad.darkchamber.core.model.VaultError
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import kotlinx.io.IOException
import platform.posix.ENOSPC
import platform.posix.strerror
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * On iOS a full disk reaches us only as the platform's own words for it, inside the failed write's
 * message — so the test builds that message from the platform, never from typed text, and an export
 * write failing that way is out of space.
 */
@OptIn(ExperimentalForeignApi::class)
class ExportFailureIosTest {
    @Test
    fun a_write_the_platform_said_ran_out_of_space_is_full() {
        val noSpace = strerror(ENOSPC)!!.toKString()
        val failure = IOException("write failed with errno $ENOSPC ($noSpace)")

        assertEquals(VaultError.Storage.Full, exportFailure(failure))
        assertEquals(VaultError.Storage.Full, exportFailure(IllegalStateException("export", failure)))
    }
}
