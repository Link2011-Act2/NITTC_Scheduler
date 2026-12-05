package jp.linkserver.nittcsc.data

import org.junit.Assert.assertEquals
import org.junit.Test

class UiDesignModeTest {

    @Test
    fun defaultDesignIsMaterial3Expressive() {
        assertEquals(UiDesignMode.MATERIAL_3_EXPRESSIVE, UiDesignMode.DEFAULT)
    }

    @Test
    fun missingStoredValueDefaultsToMaterial3Expressive() {
        assertEquals(UiDesignMode.MATERIAL_3_EXPRESSIVE, UiDesignMode.fromStoredValue(null))
    }

    @Test
    fun invalidStoredValueDefaultsToMaterial3Expressive() {
        assertEquals(
            UiDesignMode.MATERIAL_3_EXPRESSIVE,
            UiDesignMode.fromStoredValue("NOT_A_DESIGN_MODE")
        )
    }

    @Test
    fun explicitlyStoredValuesAreRestored() {
        assertEquals(UiDesignMode.MATERIAL_3, UiDesignMode.fromStoredValue(UiDesignMode.MATERIAL_3.name))
        assertEquals(
            UiDesignMode.MATERIAL_3_EXPRESSIVE,
            UiDesignMode.fromStoredValue(UiDesignMode.MATERIAL_3_EXPRESSIVE.name)
        )
    }
}
