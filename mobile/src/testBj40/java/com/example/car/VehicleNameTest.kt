package com.yohuadan.bj40launcher

import org.junit.Assert.*
import org.junit.Test

class VehicleNameTest {
    @Test fun rejectsHardwareAndPersonalDeviceNames() {
        assertNull(detectVehicleName("Salvator-X-r8a7795", null, "Alex Phone"))
        assertEquals("BJ40", detectVehicleName("Salvator-X-r8a7795", "bj-40"))
        assertEquals("BJ40 荣耀版", detectVehicleName("北京BJ40荣耀版"))
    }

    @Test fun customOverrideAndBlankFallback() {
        val auto = CabinOptions(customName = "My car")
        assertEquals("BJ40", auto.vehicleLabel(null, "BJ40"))
        assertEquals("BJ60", auto.vehicleLabel("BJ60", "BJ40"))
        assertEquals("My car", auto.copy(autoName = false).vehicleLabel("BJ60", "BJ40"))
        assertEquals("BJ40", CabinOptions(autoName = false, customName = " ").vehicleLabel("BJ60", "BJ40"))
    }
}
