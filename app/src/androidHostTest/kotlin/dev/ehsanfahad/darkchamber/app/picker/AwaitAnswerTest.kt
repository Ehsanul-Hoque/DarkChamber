package dev.ehsanfahad.darkchamber.app.picker

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * [awaitAnswer]: a picker's answer reaches the caller, or — when the caller stopped waiting first — the
 * `onAbandoned` hook, never nowhere. Android's save dialog creates its file the moment the user picks, so an answer
 * dropped after a lock is an empty file left in the user's folder under an item's name.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AwaitAnswerTest {
    /** A registry holding one registration; an answer reaches it only while it is registered. */
    private class FakeRegistry {
        private var onAnswer: ((String) -> Unit)? = null
        var registered = false
            private set

        fun register(onAnswer: (String) -> Unit): Registration {
            this.onAnswer = onAnswer
            registered = true
            return Registration { registered = false }
        }

        fun answer(result: String) {
            if (registered) onAnswer?.invoke(result)
        }
    }

    @Test
    fun an_answer_while_waiting_is_returned_and_the_registration_released() =
        runTest {
            val registry = FakeRegistry()
            val abandoned = mutableListOf<String>()
            val waiting =
                async(start = CoroutineStart.UNDISPATCHED) {
                    awaitAnswer({ abandoned += it }, registry::register)
                }

            registry.answer("content://picked")

            assertEquals("content://picked", waiting.await())
            assertFalse(registry.registered)
            assertEquals(emptyList(), abandoned)
        }

    @Test
    fun an_answer_after_the_wait_was_cancelled_goes_to_the_abandoned_hook() =
        runTest {
            val registry = FakeRegistry()
            val abandoned = mutableListOf<String>()
            val waiting =
                async(start = CoroutineStart.UNDISPATCHED) {
                    awaitAnswer({ abandoned += it }, registry::register)
                }

            waiting.cancel()
            advanceUntilIdle()
            registry.answer("content://created")

            assertEquals(listOf("content://created"), abandoned)
            assertFalse(registry.registered)
        }

    @Test
    fun a_cancelled_wait_keeps_listening_until_the_answer_comes() =
        runTest {
            val registry = FakeRegistry()
            val waiting = async(start = CoroutineStart.UNDISPATCHED) { awaitAnswer({}, registry::register) }

            waiting.cancel()
            advanceUntilIdle()

            assertTrue(registry.registered)
        }

    @Test
    fun an_answer_the_caller_was_cancelled_before_receiving_goes_to_the_abandoned_hook() =
        runTest {
            val registry = FakeRegistry()
            val abandoned = mutableListOf<String>()
            // The caller on a dispatcher of its own: the answer resumes it, but it has not run yet when the
            // cancellation lands — a lock straight after the user picked.
            val waiting =
                async(StandardTestDispatcher(testScheduler)) { awaitAnswer({ abandoned += it }, registry::register) }
            advanceUntilIdle()

            registry.answer("content://created")
            waiting.cancel()
            advanceUntilIdle()

            assertEquals(listOf("content://created"), abandoned)
        }
}
