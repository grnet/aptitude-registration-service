package dev.grnet.wrpregistration.domain.registration

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ApplicationStateTest {
    @Test
    fun `pending can transition to every final state`() {
        val finalStates =
            setOf(
                ApplicationState.ACCEPTED,
                ApplicationState.REJECTED,
                ApplicationState.WITHDRAWN,
            )

        finalStates.forEach { target ->
            val result = ApplicationState.PENDING.transitionTo(target)

            assertEquals(target, result)
        }
    }

    @Test
    fun `pending cannot transition to itself`() {
        val exception =
            assertFailsWith<InvalidApplicationStateTransition> {
                ApplicationState.PENDING.transitionTo(
                    ApplicationState.PENDING,
                )
            }

        assertEquals(ApplicationState.PENDING, exception.from)
        assertEquals(ApplicationState.PENDING, exception.to)
    }

    @Test
    fun `final states cannot transition again`() {
        val finalStates =
            setOf(
                ApplicationState.ACCEPTED,
                ApplicationState.REJECTED,
                ApplicationState.WITHDRAWN,
            )

        finalStates.forEach { current ->
            ApplicationState.entries.forEach { target ->
                val exception =
                    assertFailsWith<InvalidApplicationStateTransition> {
                        current.transitionTo(target)
                    }

                assertEquals(current, exception.from)
                assertEquals(target, exception.to)
            }
        }
    }
}
