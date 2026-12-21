package ch.pontius.kiar

import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.Test

/** Throwaway: shows that a failing test stops the release workflow before the image build (#61). Reverted. */
class ThrowawayFailingTest {
    @Test
    fun fails() = fail<Unit>("deliberately failing")
}
