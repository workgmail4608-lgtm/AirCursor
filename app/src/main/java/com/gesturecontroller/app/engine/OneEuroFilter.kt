package com.gesturecontroller.app.engine

import kotlin.math.PI
import kotlin.math.abs

class OneEuroFilter(
    private val minCutoff: Float = 1.2f,
    private val beta: Float = 0.08f,
    private val dCutoff: Float = 1.0f
) {
    private var prevTimeSec: Double? = null
    private var prevRaw: Float = 0f
    private var prevFiltered: Float = 0f
    private var prevDerivative: Float = 0f

    fun filter(value: Float, timestampMs: Long): Float {
        val t = timestampMs / 1000.0
        val lastT = prevTimeSec
        if (lastT == null || t <= lastT) {
            prevTimeSec = t
            prevRaw = value
            prevFiltered = value
            prevDerivative = 0f
            return value
        }
        val dt = (t - lastT).toFloat().coerceAtLeast(1e-4f)
        val rate = 1f / dt
        val dValue = (value - prevRaw) * rate
        val alphaD = alpha(rate, dCutoff)
        val filteredD = smooth(dValue, prevDerivative, alphaD)
        val cutoff = minCutoff + beta * abs(filteredD)
        val alphaVal = alpha(rate, cutoff)
        val filtered = smooth(value, prevFiltered, alphaVal)
        prevTimeSec = t
        prevRaw = value
        prevFiltered = filtered
        prevDerivative = filteredD
        return filtered
    }

    fun reset() {
        prevTimeSec = null
    }

    private fun alpha(rate: Float, cutoff: Float): Float {
        val tau = 1f / (2f * PI.toFloat() * cutoff)
        val te = 1f / rate
        return 1f / (1f + tau / te)
    }

    private fun smooth(current: Float, previous: Float, a: Float): Float =
        a * current + (1f - a) * previous
}
