package com.venomcoeg.dsignal.core

/**
 * Radio access technology band tables.
 *
 * LTE  : 3GPP TS 36.101-1 Table 5.7.3-1 (EARFCN -> band, DL frequency)
 * NR   : 3GPP TS 38.104-1 Table 5.4.2.3-1 (NR-ARFCN -> frequency) + FR1 band DL ranges
 * WCDMA: 3GPP TS 25.101 Table 5.2 (UARFCN -> band, DL frequency)
 * GSM  : 3GPP TS 45.005 (ARFCN -> band, DL frequency)
 */

data class BandInfo(
    val band: String,
    val frequencyMhz: Double,
    val supplementary: String? = null,
)

object LteBands {

    private class Entry(
        val band: Int,
        val earfcnLow: Int,
        val earfcnHigh: Int,
        val dlLowMhz: Double,
        val nOffsDl: Int,
        val sdl: Boolean = false,
    )

    private val table = listOf(
        Entry(1, 0, 599, 2100.0, 0),
        Entry(2, 600, 1199, 1900.0, 600),
        Entry(3, 1200, 1949, 1800.0, 1200),
        Entry(4, 1950, 2399, 2100.0, 1950),
        Entry(5, 2400, 2649, 850.0, 2400),
        Entry(6, 2650, 2749, 800.0, 2650),
        Entry(7, 2750, 3449, 2600.0, 2750),
        Entry(8, 3450, 3799, 900.0, 3450),
        Entry(9, 3800, 4149, 1800.0, 3800),
        Entry(10, 4150, 4749, 1700.0, 4150),
        Entry(11, 4750, 4949, 1432.6, 4750),
        Entry(12, 5010, 5179, 729.0, 5010),
        Entry(13, 5180, 5279, 746.0, 5180),
        Entry(14, 5280, 5379, 758.0, 5280),
        Entry(17, 5730, 5849, 734.0, 5730),
        Entry(18, 5850, 5999, 860.0, 5850),
        Entry(19, 6000, 6149, 875.0, 6000),
        Entry(20, 6150, 6449, 791.0, 6150),
        Entry(21, 6450, 6599, 1475.0, 6450),
        Entry(22, 6600, 7399, 3500.0, 6600),
        Entry(23, 7500, 7699, 2100.0, 7500),
        Entry(24, 7700, 8035, 1626.0, 7700),
        Entry(25, 8040, 8689, 1900.0, 8040),
        Entry(26, 8690, 9039, 850.0, 8690),
        Entry(27, 9040, 9209, 800.0, 9040),
        Entry(28, 9210, 9659, 703.0, 9210),
        Entry(29, 9660, 9769, 717.0, 9660, sdl = true),
        Entry(30, 9770, 9869, 2300.0, 9770),
        Entry(31, 9870, 9919, 452.0, 9870),
        Entry(32, 9920, 10359, 1452.0, 9920, sdl = true),
        Entry(33, 36000, 36199, 1900.0, 36000),
        Entry(34, 36200, 36349, 2010.0, 36200),
        Entry(35, 36350, 36949, 1930.0, 36350),
        Entry(36, 36950, 37549, 1910.0, 36950),
        Entry(37, 37550, 37749, 1930.0, 37550),
        Entry(38, 37750, 38249, 2600.0, 37750),
        Entry(39, 38250, 38649, 1880.0, 38250),
        Entry(40, 38650, 39649, 2300.0, 38650),
        Entry(41, 39650, 41589, 2496.0, 39650),
        Entry(42, 41590, 43589, 3400.0, 41590),
        Entry(43, 43590, 45589, 3700.0, 43590),
        Entry(44, 45590, 46589, 703.0, 45590),
        Entry(45, 46590, 46789, 1475.0, 46590),
        Entry(46, 46790, 54539, 5150.0, 46790),
        Entry(47, 54540, 55239, 5855.0, 54540),
        Entry(48, 55240, 56739, 3600.0, 55240),
        Entry(65, 65536, 66435, 2100.0, 65536),
        Entry(66, 66436, 67335, 2100.0, 66436),
        Entry(67, 67336, 67535, 700.0, 67336, sdl = true),
        Entry(68, 67536, 67835, 800.0, 67536),
        Entry(70, 68336, 68585, 1700.0, 68336),
        Entry(71, 68586, 68935, 617.0, 68586),
        Entry(84, 69436, 70315, 1500.0, 69436),
        Entry(85, 70316, 70365, 700.0, 70316),
        Entry(87, 70546, 70595, 617.0, 70546),
        Entry(88, 70596, 70645, 703.0, 70596),
    )

    /** Resolves an EARFCN to its LTE band and downlink centre frequency. */
    fun lookup(earfcn: Int): BandInfo? {
        if (earfcn < 0) return null
        val entry = table.firstOrNull { earfcn in it.earfcnLow..it.earfcnHigh } ?: return null
        val freq = entry.dlLowMhz + 0.1 * (earfcn - entry.nOffsDl)
        return BandInfo(
            band = "B${entry.band}",
            frequencyMhz = freq,
            supplementary = if (entry.sdl) "SDL" else null,
        )
    }
}

object NrBands {

    /** NR-ARFCN -> frequency in MHz (TS 38.104-1 section 5.4.2.3). */
    fun frequencyMhz(nrarfcn: Int): Double? = when {
        nrarfcn < 0 -> null
        nrarfcn <= 599_999 -> 0.005 * nrarfcn
        nrarfcn <= 2_016_666 -> 3000.0 + 0.015 * (nrarfcn - 600_000)
        nrarfcn <= 3_279_165 -> 24_250.08 + 0.06 * (nrarfcn - 2_016_667)
        else -> null
    }

    private class Entry(val band: Int, val dlLow: Double, val dlHigh: Double)

    private val table = listOf(
        Entry(1, 2110.0, 2170.0),
        Entry(2, 1930.0, 1990.0),
        Entry(3, 1805.0, 1880.0),
        Entry(5, 869.0, 894.0),
        Entry(7, 2620.0, 2690.0),
        Entry(8, 925.0, 960.0),
        Entry(12, 729.0, 746.0),
        Entry(13, 746.0, 756.0),
        Entry(14, 758.0, 768.0),
        Entry(18, 860.0, 875.0),
        Entry(20, 791.0, 821.0),
        Entry(25, 1930.0, 1995.0),
        Entry(26, 859.0, 894.0),
        Entry(28, 758.0, 803.0),
        Entry(29, 717.0, 728.0),
        Entry(30, 2305.0, 2315.0),
        Entry(34, 2010.0, 2025.0),
        Entry(38, 2570.0, 2620.0),
        Entry(39, 1880.0, 1920.0),
        Entry(40, 2300.0, 2400.0),
        Entry(41, 2496.0, 2690.0),
        Entry(46, 5150.0, 5925.0),
        Entry(48, 3550.0, 3700.0),
        Entry(50, 1432.0, 1517.0),
        Entry(51, 1427.0, 1470.0),
        Entry(53, 1452.0, 1492.0),
        Entry(65, 2110.0, 2200.0),
        Entry(66, 2110.0, 2200.0),
        Entry(70, 1695.0, 1710.0),
        Entry(71, 617.0, 652.0),
        Entry(74, 1475.0, 1496.0),
        Entry(75, 1432.0, 1517.0),
        Entry(76, 1427.0, 1432.0),
        Entry(77, 3300.0, 4200.0),
        Entry(78, 3300.0, 3800.0),
        Entry(79, 4400.0, 5000.0),
        Entry(80, 1710.0, 1780.0),
        Entry(81, 791.0, 862.0),
        Entry(82, 832.0, 862.0),
        Entry(83, 1475.0, 1518.0),
        Entry(84, 1475.0, 1518.0),
        Entry(86, 1427.0, 1470.0),
        Entry(89, 1626.0, 1660.0),
        Entry(90, 1710.0, 1780.0),
        Entry(91, 1432.0, 1517.0),
        Entry(92, 1432.0, 1517.0),
        Entry(93, 1427.0, 1470.0),
        Entry(94, 1427.0, 1470.0),
        Entry(95, 2010.0, 2025.0),
        Entry(96, 2570.0, 2690.0),
        Entry(257, 26500.0, 29500.0),
        Entry(258, 24250.0, 27500.0),
        Entry(260, 37000.0, 40000.0),
        Entry(261, 27500.0, 28350.0),
    )

    /**
     * Resolves an NR-ARFCN to band + frequency.
     * [reportedBands] comes from [android.telephony.CellIdentityNr.getBands] when available (API 30+).
     */
    fun lookup(nrarfcn: Int, reportedBands: IntArray?): BandInfo? {
        val freq = frequencyMhz(nrarfcn)
        val reported = reportedBands?.firstOrNull()?.takeIf { it > 0 }
        if (reported != null && freq != null) {
            return BandInfo("n$reported", freq)
        }
        if (freq == null) {
            return reported?.let { BandInfo("n$it", Double.NaN) }
        }
        // Pick the narrowest band range that contains the frequency (handles n77/n78 overlap).
        val match = table
            .filter { freq >= it.dlLow && freq <= it.dlHigh }
            .minByOrNull { it.dlHigh - it.dlLow }
            ?: return BandInfo("n?", freq)
        return BandInfo("n${match.band}", freq)
    }
}

object WcdmaBands {

    private class Entry(val band: String, val uarfcnLow: Int, val uarfcnHigh: Int, val dlLow: Double, val nOffs: Int)

    private val table = listOf(
        Entry("I", 10562, 10838, 2110.0, 10562),
        Entry("II", 9662, 9938, 1930.0, 9662),
        Entry("III", 1162, 1537, 1805.0, 1162),
        Entry("IV", 1538, 1762, 2110.0, 1537),
        Entry("V", 4357, 4482, 869.0, 4357),
        Entry("VI", 4387, 4437, 875.0, 4387),
        Entry("VIII", 3488, 3663, 925.0, 3488),
    )

    fun lookup(uarfcn: Int): BandInfo? {
        if (uarfcn < 0) return null
        val entry = table.firstOrNull { uarfcn in it.uarfcnLow..it.uarfcnHigh } ?: return null
        return BandInfo("W${entry.band}", entry.dlLow + 0.2 * (uarfcn - entry.nOffs))
    }
}

object GsmBands {

    /** Resolves a GSM ARFCN to band label + downlink frequency in MHz. */
    fun lookup(arfcn: Int): BandInfo? {
        if (arfcn < 0) return null
        return when {
            arfcn in 0..124 -> BandInfo("GSM900", 935.0 + 0.2 * arfcn)
            arfcn in 975..1023 -> BandInfo("EGSM900", 935.0 + 0.2 * (arfcn - 1024))
            // 512..885 covers both DCS1800 and PCS1900; the ARFCN alone cannot tell them apart.
            arfcn in 512..885 -> BandInfo("DCS1800", 1805.0 + 0.2 * (arfcn - 512))
            else -> BandInfo("GSM", Double.NaN)
        }
    }
}
