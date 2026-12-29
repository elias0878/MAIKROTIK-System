package com.example

import com.agon.app.model.Voucher
import com.agon.app.model.VoucherStatus
import com.agon.app.root.IptablesController
import com.agon.app.root.TetheringController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoucherAndFirewallTest {

    @Test
    fun voucherExpiresOnExactByteLimit() {
        val v = Voucher(
            code = "TEST-10MB",
            timeLimitMinutes = 0,
            dataLimitMb = 10L,
            status = VoucherStatus.ACTIVE,
            usedBytesDown = 9L * 1024L * 1024L,
            usedBytesUp = 1024L * 1024L - 1L
        )
        assertFalse(v.isExpiredAt(1000L))
        assertEquals(1L, v.remainingDataBytes)

        val exhausted = v.copy(usedBytesUp = 1024L * 1024L)
        assertTrue(exhausted.isExpiredAt(1000L))
        assertEquals(0L, exhausted.remainingDataBytes)
        assertEquals(100, exhausted.usagePercent)
    }

    @Test
    fun voucherExpiresOnTimeLimitAndWallClock() {
        val v = Voucher(
            code = "TIME-5M",
            timeLimitMinutes = 5,
            dataLimitMb = 0L,
            status = VoucherStatus.ACTIVE,
            usedTimeSeconds = 299L
        )
        assertFalse(v.isExpiredAt(1000L))
        assertTrue(v.copy(usedTimeSeconds = 300L).isExpiredAt(1000L))
        assertTrue(v.copy(expiryTimestamp = 5000L).isExpiredAt(5000L))
    }

    @Test
    fun iptablesAccountingParserHandlesLegacyAndNftFormats() {
        val legacyOutput = """
            Chain MT_ACCT_UP (1 references)
             pkts      bytes target     prot opt in     out     source               destination
              120     524288 RETURN     all  --  *      *       192.168.43.10        0.0.0.0/0
               45     102400 RETURN     all  --  *      *       192.168.43.25        0.0.0.0/0
        """.trimIndent()
        val parsedUp = IptablesController.parseAccountingOutput(legacyOutput, matchSource = true)
        assertEquals(524288L, parsedUp["192.168.43.10"])
        assertEquals(102400L, parsedUp["192.168.43.25"])

        val nftOutput = """
            Chain MT_ACCT_DOWN (1 references)
                pkts      bytes target     prot opt in     out     source               destination
                 340    2097152 RETURN     0    --  *      *       0.0.0.0/0            192.168.43.10
        """.trimIndent()
        val parsedDown = IptablesController.parseAccountingOutput(nftOutput, matchSource = false)
        assertEquals(2097152L, parsedDown["192.168.43.10"])
    }

    @Test
    fun neighborAndArpParserHandlesAndroid10PlusFormats() {
        val combined = """
            192.168.43.15 dev ap0 lladdr aa:bb:cc:dd:ee:01 REACHABLE
            192.168.43.99 dev ap0  FAILED
            192.168.43.20 dev ap0  INCOMPLETE
            ---ARP---
            IP address       HW type     Flags       HW address            Mask     Device
            192.168.43.30    0x1         0x2         11:22:33:44:55:66     *        ap0
        """.trimIndent()
        val clients = TetheringController.parseNeighborAndArpOutput(combined).toMap()
        assertEquals(2, clients.size)
        assertEquals("AA:BB:CC:DD:EE:01", clients["192.168.43.15"])
        assertEquals("11:22:33:44:55:66", clients["192.168.43.30"])
    }
}
