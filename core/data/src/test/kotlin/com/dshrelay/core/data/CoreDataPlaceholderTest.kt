package com.dshrelay.core.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CoreDataPlaceholderTest {
    @Test
    fun moduleNameIsStable() {
        assertEquals("core:data", CoreDataPlaceholder.MODULE_NAME)
    }
}
