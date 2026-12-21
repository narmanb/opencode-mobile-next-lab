package io.github.eslamasabry.opencode_mobile.lab

import org.junit.Test

class LabStatsTest {
    private val sample =
        Trial("Codex", 300, "Balanced", 1, 3601, 100, 97, 7200, 7200, false, true, 4)

    @Test
    fun `B-LAB-005 reset and missing data invalidate readings`() {
        check(sample.copy(end = 7200).points == null)
        check(sample.copy(nextReset = 8100).points == null)
        check(sample.copy(after = null).points == null)
        check(sample.copy(before = 96).points == null)
        check(sample.copy(mixed = true).points == null)
        check(sample.copy(after = 100).points == 0)
    }

    @Test
    fun `B-LAB-006 include failed work and keep windows separate`() {
        val report =
            compareTrials(
                listOf(
                    sample,
                    sample.copy(success = false),
                    sample.copy(minutes = 10080),
                    sample.copy(mixed = true),
                )
            )
        check("3 tasks · 1 excluded · 1 measured wins" in report)
        check("%.2f pp/win".format(6.0) in report)
        check("%.2f pp/win".format(3.0) in report)
        check("— pp/win" in compareTrials(listOf(sample.copy(success = false))))
    }
}
