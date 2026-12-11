package dev.ehsanfahad.darkchamber.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import dev.ehsanfahad.darkchamber.app.nowEpochMillis
import dev.ehsanfahad.darkchamber.app.root.LockState
import dev.ehsanfahad.darkchamber.app.root.LockStep
import dev.ehsanfahad.darkchamber.app.root.LockedComponent
import dev.ehsanfahad.darkchamber.app.root.RootChild
import dev.ehsanfahad.darkchamber.app.root.RootComponent
import dev.ehsanfahad.darkchamber.app.share.SharedCopiesKeeper
import dev.ehsanfahad.darkchamber.app.share.SharedCopiesState
import dev.ehsanfahad.darkchamber.core.designsystem.resolve
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.storage.SharedCopy
import dev.ehsanfahad.darkchamber.core.storage.VaultStorage
import dev.ehsanfahad.darkchamber.core.testing.UiTest
import dev.ehsanfahad.darkchamber.core.testing.onButton
import kotlinx.coroutines.Dispatchers
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * The countdown on screen: drawn by the root, over the lock screen as over every unlocked one, with Delete now
 * deleting the copies — no key needed — and nothing drawn while no copies are kept.
 */
class SharedCopiesStripUiTest : UiTest() {
    private val testDir = Path(SystemTemporaryDirectory, "ssu-${Random.nextULong()}")
    private val area = VaultStorage(testDir).sharedCopies

    @AfterTest
    fun cleanup() = deleteRecursively(testDir)

    private class FakeLocked : LockedComponent {
        override val state: Value<LockState> = MutableValue(LockState(LockStep.Unlock))

        override fun submitCreate(passphrase: ByteArray) = Unit

        override fun submitPassphraseUnlock(passphrase: ByteArray) = Unit

        override fun startBiometricUnlock() = Unit

        override fun copyRecoveryKey() = Unit

        override fun confirmRecoverySaved() = Unit

        override fun enableBiometric() = Unit

        override fun skipBiometric() = Unit

        override fun dismissError() = Unit
    }

    /** A root on its lock screen, with [keeper]. */
    private class LockedRoot(
        override val sharedCopies: SharedCopiesKeeper,
    ) : RootComponent {
        override val child: Value<RootChild> = MutableValue(RootChild.Locked(FakeLocked()))

        override fun lockIfUnlocked(screenOn: Boolean) = Unit

        override fun onForeground() = Unit
    }

    private fun keeper() = SharedCopiesKeeper(area, ::nowEpochMillis, Dispatchers.Unconfined)

    /** On the lock screen: the time left and Delete now, which deletes the copies without unlocking. */
    @Test
    fun the_lock_screen_shows_the_countdown_and_delete_now_deletes() =
        runComposeUiTest {
            assertIs<Outcome.Ok<SharedCopy>>(area.beginShare().create("photo.jpg")).value.sink().close()
            val deadline = nowEpochMillis() + 10 * 60_000L
            area.setDeadline(deadline)
            val keeper = keeper().also { it.refresh() }
            // RootContent brings its own theme.
            setContent { RootContent(LockedRoot(keeper)) }

            onNodeWithText("Shared copies are deleted in about", substring = true).assertIsDisplayed()
            onButton(SharedCopiesFormat.deleteNow().resolve()).performClick()
            waitForIdle()

            assertEquals(SharedCopiesState.None, keeper.state.value)
            assertEquals(emptyList(), assertIs<Outcome.Ok<List<SharedCopy>>>(area.list()).value)
            onButton(SharedCopiesFormat.deleteNow().resolve()).assertDoesNotExist()
        }

    @Test
    fun no_strip_while_no_copies_are_kept() =
        runComposeUiTest {
            setContent { RootContent(LockedRoot(keeper().also { it.refresh() })) }

            onButton(SharedCopiesFormat.deleteNow().resolve()).assertDoesNotExist()
        }

    private fun deleteRecursively(path: Path) {
        val md = SystemFileSystem.metadataOrNull(path) ?: return
        if (md.isDirectory) for (child in SystemFileSystem.list(path)) deleteRecursively(child)
        SystemFileSystem.delete(path, mustExist = false)
    }
}
