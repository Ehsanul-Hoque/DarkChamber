package dev.ehsanfahad.darkchamber.konsist

import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import dev.ehsanfahad.darkchamber.konsist.ProjectSources.codeOf
import dev.ehsanfahad.darkchamber.konsist.ProjectSources.inModule
import dev.ehsanfahad.darkchamber.konsist.ProjectSources.productionFiles
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The fences around sharing. A share hands plaintext copies to another app, keeps them on the phone for a while, wakes
 * the app to delete them and tells the user so — each of those is a way for content, or the fact of it, to leave or to
 * linger, so each has exactly one place it may happen. Matched on source text, comments aside: every spelling of the
 * platform's API — constant, spelled-out action, class — since a rule on one spelling guards nothing.
 */
class SharingRulesTest {
    @Test
    fun `only the share sheets hand files to another app`() {
        // A file goes to another app only through the share: after the export dialog, as a cleaned copy, through the
        // platform's own sheet. A second send intent, chooser, provider address or share sheet anywhere else would be
        // a way out that skips the dialog, the cleaning and the copies' deadline.
        assertOnlyIn(
            HANDS_A_FILE_TO_ANOTHER_APP,
            HAND_FILES_TO_OTHER_APPS_ON_PURPOSE,
            "A source hands a file to another app (ACTION_SEND, ACTION_SEND_MULTIPLE, createChooser, ACTION_CHOOSER, " +
                "EXTRA_STREAM, FileProvider, getUriForFile, grantUriPermission, a FLAG_GRANT_*_URI_PERMISSION flag, " +
                "ShareCompat, UIActivityViewController, UIDocumentInteractionController) outside the share sheets. " +
                "Files leave the vault for another app only through the share, after the export dialog.",
        )
    }

    @Test
    fun `only the deletion wake runs the app in the background`() {
        // The one thing the app runs in the background is the deletion of shared copies at their deadline. Any other
        // alarm, job or background task would be work done while nobody sees the app — and the docs say there is
        // none but that one.
        assertOnlyIn(
            RUNS_IN_THE_BACKGROUND,
            RUN_IN_THE_BACKGROUND_ON_PURPOSE,
            "A source schedules or keeps up work in the background (AlarmManager, JobScheduler, WorkManager, " +
                "BGTaskScheduler, beginBackgroundTask, a foreground service) outside the shared copies' deletion " +
                "wake. The only background work is deleting shared copies.",
        )
    }

    @Test
    fun `only the shared copies' notice posts a notification`() {
        // A notification shows on the lock screen, to anyone holding the phone. The only one says when shared copies
        // are deleted, naming nothing; any other could carry a name or a count.
        assertOnlyIn(
            POSTS_A_NOTIFICATION,
            POST_NOTIFICATIONS_ON_PURPOSE,
            "A source posts a notification (NotificationManager, NotificationManagerCompat, NotificationCompat, " +
                "NotificationChannel, Notification.Builder, UNUserNotificationCenter) outside the shared copies' " +
                "notice. It is the only notification, and it names nothing.",
        )
    }

    @Test
    fun `only the share's destination creates a shared copy`() {
        // A shared copy is plaintext kept outside the encrypted vault. It is made only by the share's destination,
        // which the export's verified, cleaning write fills — never written by anything else that can reach the area.
        val violations =
            productionFiles.filter { file ->
                val code = codeOf(file)
                !file.inModule(STORAGE_MODULE) &&
                    NAMES_THE_SHARED_COPIES.containsMatchIn(code) &&
                    CREATES.containsMatchIn(code) &&
                    !file.projectPath.endsWith(THE_SHARES_DESTINATION)
            }

        assertTrue(
            violations.isEmpty(),
            buildString {
                appendLine(
                    "A source creates a shared copy (names SharedCopies, sharedCopies, SharedShare or SharedCopy, " +
                        "and calls create) outside the share's destination. Shared copies are written only by the " +
                        "export's write, through the share's destination.",
                )
                violations.forEach { appendLine("  ${it.projectPath}") }
            },
        )
    }

    private fun assertOnlyIn(
        spelling: Regex,
        allowed: List<String>,
        message: String,
    ) {
        val violations: List<KoFileDeclaration> =
            productionFiles.filter { file ->
                spelling.containsMatchIn(codeOf(file)) && allowed.none { file.projectPath.endsWith(it) }
            }

        assertTrue(
            violations.isEmpty(),
            buildString {
                appendLine(message)
                violations.forEach { appendLine("  ${it.projectPath}") }
            },
        )
    }

    private companion object {
        /**
         * Handing a file to another app: Android's send actions by constant or spelled out, the chooser by its factory
         * or its action, the stream extra, the file provider and its addresses, a URI grant by call or by flag, the
         * share helper; iOS's share sheet and document interaction.
         */
        val HANDS_A_FILE_TO_ANOTHER_APP =
            Regex(
                """(?<![A-Za-z0-9_])(ACTION_SEND_MULTIPLE|ACTION_SEND|""" +
                    """android\.intent\.action\.(SEND_MULTIPLE|SEND|CHOOSER)|createChooser|ACTION_CHOOSER|""" +
                    """EXTRA_STREAM|FileProvider|getUriForFile|grantUriPermission|""" +
                    """FLAG_GRANT_(READ|WRITE|PERSISTABLE|PREFIX)_URI_PERMISSION|ShareCompat|""" +
                    """UIActivityViewController|UIDocumentInteractionController)(?![A-Za-z0-9_])""",
            )

        /** Android's chooser and iOS's share sheet. */
        val HAND_FILES_TO_OTHER_APPS_ON_PURPOSE =
            listOf(
                "/app/share/AndroidShareSheet.kt",
                "/app/share/IosShareSheet.kt",
            )

        /**
         * Work scheduled to run later, or kept running once the app is left: alarms, jobs, WorkManager, iOS background
         * tasks scheduled or begun, Android's foreground services.
         */
        val RUNS_IN_THE_BACKGROUND =
            Regex(
                """(?<![A-Za-z0-9_])(AlarmManager|JobScheduler|WorkManager|BGTaskScheduler|""" +
                    """beginBackgroundTask\w*|startForegroundService|startForeground|""" +
                    """FOREGROUND_SERVICE\w*)(?![A-Za-z0-9_])""",
            )

        /** The shared copies' deletion at their deadline. */
        val RUN_IN_THE_BACKGROUND_ON_PURPOSE = listOf("/app/share/AndroidDeletionWake.kt")

        /** Posting a notification: Android's own or androidx's classes, iOS's user notification center. */
        val POSTS_A_NOTIFICATION =
            Regex(
                """(?<![A-Za-z0-9_])(NotificationManagerCompat|NotificationManager|NotificationCompat|""" +
                    """NotificationChannelCompat|NotificationChannel|UNUserNotificationCenter)(?![A-Za-z0-9_])|""" +
                    """(?<![A-Za-z0-9_])Notification\s*\.\s*Builder(?![A-Za-z0-9_])""",
            )

        /** The shared copies' notice. */
        val POST_NOTIFICATIONS_ON_PURPOSE = listOf("/app/share/AndroidSharedCopiesNotice.kt")

        /** The shared copies' area, as a type or as the storage's property, one share's copies, or one copy. */
        val NAMES_THE_SHARED_COPIES =
            Regex("""(?<![A-Za-z0-9_])(SharedCopies|sharedCopies|SharedShare|SharedCopy)(?![A-Za-z0-9_])""")

        /**
         * A call to `create`, or a reference to it handed on — on a receiver, or bare (inside `with(…)` or an `apply`
         * over the area or a share), but not a function of that name being declared.
         */
        val CREATES = Regex("""(\.|::)\s*create(?![A-Za-z0-9_])|(?<![A-Za-z0-9_.])(?<!fun )create\s*\(""")

        /** The share's destination: the one maker of shared copies outside the area itself. */
        const val THE_SHARES_DESTINATION = "/app/export/ShareDestination.kt"

        /** The area's own module, where `create` is defined. */
        const val STORAGE_MODULE = "core/storage"
    }
}
