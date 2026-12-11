package dev.ehsanfahad.darkchamber.app.share

import dev.ehsanfahad.darkchamber.app.export.ShareCopy
import dev.ehsanfahad.darkchamber.app.export.ShareDestination
import dev.ehsanfahad.darkchamber.core.storage.SharedCopies
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportDestination
import dev.ehsanfahad.darkchamber.feature.vault.api.Handoff
import dev.ehsanfahad.darkchamber.feature.vault.api.PendingShare
import dev.ehsanfahad.darkchamber.feature.vault.api.ShareHandoff
import kotlin.time.Duration

/**
 * The platform's half of a share: its share sheet or app chooser, offering a share's written copies to other apps.
 * Each platform binds one; everything else about a share — where its copies live, how long they are kept, what a
 * lock does to them — is the keeper's, the same on both.
 */
internal interface ShareSheet {
    /**
     * Whether copies are kept after the pick for a time the user chooses (Android; see
     * [ShareHandoff.offersKeepChoice]). Where not (iOS), the sheet's closing ends the share: its copies are deleted as
     * soon as [offer] answers.
     */
    val offersKeepChoice: Boolean

    /**
     * Offer [copies] to the apps that take them — for [openIn], the one copy to the apps that open it, read-only — and
     * answer whether one was picked. At the moment of the pick, before anything else can run, call [onPicked]: it
     * hands the copies over and answers `false` when the share was given up meanwhile (a lock came first), and then
     * nothing may be handed over.
     */
    suspend fun offer(
        copies: List<ShareCopy>,
        openIn: Boolean,
        onPicked: () -> Boolean,
    ): Handoff
}

/**
 * The app's [ShareHandoff]: copies kept by [keeper] in its area, offered by the platform's [sheet]. Built only over an
 * area ([SharedCopiesKeeper.handoff]), so every share has somewhere to put its copies.
 */
internal class KeptShares(
    private val keeper: SharedCopiesKeeper,
    private val area: SharedCopies,
    private val sheet: ShareSheet,
) : ShareHandoff {
    override val offersKeepChoice: Boolean get() = sheet.offersKeepChoice

    override val earlierCopiesKept: Boolean get() = keeper.state.value is SharedCopiesState.Kept

    override fun hasRoomFor(sizes: List<Long>): Boolean = area.hasRoomFor(sizes)

    // Built only over the keeper's area, so a share always has one.
    override fun newShare(): PendingShare = KeptShare(checkNotNull(keeper.newShare()), keeper, sheet)
}

/** One share: its copies written into [destination], handed over through [sheet], kept or given up by [keeper]. */
private class KeptShare(
    private val destination: ShareDestination,
    private val keeper: SharedCopiesKeeper,
    private val sheet: ShareSheet,
) : PendingShare,
    ExportDestination by destination {
    override suspend fun share(keepFor: Duration): Handoff = offer(openIn = false, keepFor = keepFor)

    override suspend fun openIn(keepFor: Duration): Handoff = offer(openIn = true, keepFor = keepFor)

    /**
     * Offers the copies; picked only when the keeper took them at the pick. A sheet answering "picked" without the pick
     * reaching the keeper — or after a lock gave the share up — hands nothing over.
     */
    private suspend fun offer(
        openIn: Boolean,
        keepFor: Duration,
    ): Handoff {
        val copies = destination.copies()
        if (copies.isEmpty() || (openIn && copies.size != 1)) return Handoff.NotPicked
        var handedOver = false
        val answer =
            sheet.offer(copies, openIn) {
                handedOver = keeper.handedOver(destination, keepFor)
                // Where the sheet keeps nothing after it closes (no time to choose), the share ends with it — here, as
                // it answers: a lock landing before this wait resumes must not keep the copies.
                if (handedOver && !sheet.offersKeepChoice) keeper.released(destination)
                handedOver
            }
        return if (answer == Handoff.Picked && handedOver) Handoff.Picked else Handoff.NotPicked
    }

    override fun discard() = keeper.giveUp(destination)
}
