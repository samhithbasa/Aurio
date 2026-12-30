package com.samhith.aurio.data.voice

/**
 * Turns the model's score, which arrives every 80 ms, into a decision. Two scores in a row must agree,
 * so a single click or cymbal cannot wake the assistant.
 */
class WakeDecision(private val heardAt: Float = HEARD_AT, private val maybeAt: Float = MAYBE_AT) {
    enum class Step { NOTHING, MAYBE, HEARD }

    private var before = 0f
    private var rest = 0

    fun reset() {
        before = 0f
        rest = 0
    }

    fun next(score: Float): Step {
        val average = (before + score) / 2
        before = score
        if (rest > 0) {
            rest--
            return Step.NOTHING
        }
        if (average >= heardAt) {
            rest = REST_STEPS
            return Step.HEARD
        }
        return if (score >= maybeAt) Step.MAYBE else Step.NOTHING
    }

    companion object {
        /** Chosen by measuring: the lowest score that kept false alarms rare. */
        const val HEARD_AT = 0.65f
        const val MAYBE_AT = 0.4f
        private const val REST_STEPS = 25 // 2 seconds
    }
}
