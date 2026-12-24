package io.github.artcraftandroid.capcraft.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The codec-name classification, on the JVM: a label for the report, never a
 * capability. Adapted from snapPlayer's `CodecNameTest` (Apache-2.0).
 */
class DeviceCapabilitiesTest {
    @org.junit.Test fun perFormatCeilings() {
        val hw = DeviceCapabilities.CodecCandidate(
            "hw", "video/avc", true, false, true, DeviceCapabilities.VendorFamily.UNKNOWN,
            3840, 2160, 8,
        )
        val candidates = listOf(hw, hw.copy(mime="video/hevc", instances=2),
            hw.copy(mime="video/av01", softwareOnly=true), hw.copy(mime="video/x-vnd.on2.vp9", instances=0))
        check(DeviceCapabilities.mimeCeilings(candidates, 3) == listOf(3, 2, 1, 1))
        check(DeviceCapabilities.mimeCeilings(emptyList(), 4) == listOf(1, 1, 1, 1))
    }


    @Test
    fun `qualcomm names classify as qualcomm`() {
        for (name in listOf(
            "c2.qti.vdec.avc",
            "c2.qti.vdec.hevc",
            "c2.qti.avc.decoder",
            "OMX.qcom.video.decoder.avc",
        )) {
            assertEquals(name, DeviceCapabilities.VendorFamily.QUALCOMM, DeviceCapabilities.familyOf(name))
            assertFalse(name, DeviceCapabilities.isGoogleAosp(name))
        }
    }

    @Test
    fun `aosp codecs classify as google software`() {
        for (name in listOf(
            "c2.android.avc.decoder",
            "c2.android.hevc.decoder",
            "OMX.google.h264.decoder",
            "c2.google.avc.decoder",
        )) {
            assertEquals(name, DeviceCapabilities.VendorFamily.GOOGLE_SOFTWARE, DeviceCapabilities.familyOf(name))
            assertTrue(name, DeviceCapabilities.isGoogleAosp(name))
        }
    }

    @Test
    fun `other vendors classify distinctly`() {
        assertEquals(DeviceCapabilities.VendorFamily.MEDIATEK, DeviceCapabilities.familyOf("c2.mtk.avc.decoder"))
        assertEquals(DeviceCapabilities.VendorFamily.MEDIATEK, DeviceCapabilities.familyOf("c2.mediatek.avc.decoder"))
        assertEquals(DeviceCapabilities.VendorFamily.EXYNOS, DeviceCapabilities.familyOf("c2.sec.avc.decoder"))
        assertEquals(DeviceCapabilities.VendorFamily.EXYNOS, DeviceCapabilities.familyOf("OMX.Exynos.avc.dec"))
        assertEquals(DeviceCapabilities.VendorFamily.UNKNOWN, DeviceCapabilities.familyOf("vendor.unknown.codec"))
    }

    private data class Machine(
        val mb: Long,
        val lowRam: Boolean,
        val lowMemory: Boolean,
        val essentials: Boolean,
        val fourK60: Boolean,
        val want: DeviceCapabilities.Profile,
    )

    @Test
    fun `the profile is the smallest class the numbers support`() {
        val machines = listOf(
            Machine(3072, false, false, true, true, DeviceCapabilities.Profile.LIGHT),
            Machine(4096, false, false, true, true, DeviceCapabilities.Profile.LIGHT),
            Machine(6144, false, false, true, false, DeviceCapabilities.Profile.NORMAL),
            Machine(8192, false, false, true, false, DeviceCapabilities.Profile.NORMAL),
            Machine(8192, false, false, true, true, DeviceCapabilities.Profile.STRONG),
            // what an 8 GB phone really reports, and a 6 GB one
            Machine(7300, false, false, true, true, DeviceCapabilities.Profile.STRONG),
            Machine(6850, false, false, true, true, DeviceCapabilities.Profile.STRONG),
            Machine(5600, false, false, true, true, DeviceCapabilities.Profile.NORMAL),
            Machine(12288, false, false, true, true, DeviceCapabilities.Profile.STRONG),
            Machine(12288, true, false, true, true, DeviceCapabilities.Profile.LIGHT),
            Machine(12288, false, true, true, true, DeviceCapabilities.Profile.LIGHT),
            Machine(12288, false, false, false, true, DeviceCapabilities.Profile.LIGHT),
            Machine(6144, false, false, true, true, DeviceCapabilities.Profile.NORMAL),
            Machine(3072, false, false, false, false, DeviceCapabilities.Profile.LIGHT),
            Machine(6599, false, false, true, true, DeviceCapabilities.Profile.NORMAL),
        )
        for (m in machines) {
            assertEquals(
                "$m",
                m.want,
                DeviceCapabilities.profileOf(m.mb, m.lowRam, m.lowMemory, m.essentials, m.fourK60),
            )
        }
        assertTrue(machines.none { it.want == DeviceCapabilities.Profile.STRONG && !it.fourK60 })
    }

    @Test
    fun `each profile carries its budget`() {
        val light = DeviceCapabilities.budgetOf(DeviceCapabilities.Profile.LIGHT)
        val normal = DeviceCapabilities.budgetOf(DeviceCapabilities.Profile.NORMAL)
        val strong = DeviceCapabilities.budgetOf(DeviceCapabilities.Profile.STRONG)
        assertEquals(listOf(2, 2, 96), listOf(light.readers, light.prefetch, light.cacheMb))
        assertEquals(listOf(3, 4, 160), listOf(normal.readers, normal.prefetch, normal.cacheMb))
        assertEquals(listOf(4, 6, 224), listOf(strong.readers, strong.prefetch, strong.cacheMb))
    }

    @Test
    fun `a governor needs six good samples to climb`() {
        val governor = DeviceCapabilities.Governor(start = 2)
        governor.pressure(severe = false)
        assertEquals(1, governor.level)
        repeat(3) { assertNull(governor.sample(better = true)) }
        assertNull(governor.sample(better = false))
        repeat(5) { assertNull(governor.sample(better = true)) }
        assertEquals("five good samples are not six", 1, governor.level)
        assertEquals(2, governor.sample(better = true))
        governor.pressure(severe = true)
        assertEquals(0, governor.level)
    }
}
