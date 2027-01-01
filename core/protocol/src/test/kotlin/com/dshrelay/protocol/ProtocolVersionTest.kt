package com.dshrelay.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class ProtocolVersionTest {
    @Test
    fun currentVersionIsOne() {
        assertEquals(1, ProtocolVersion.CURRENT)
    }

    @Serializable
    private data class VersionProbe(val protocolVersion: Int)

    @Test
    fun kotlinxSerializationJsonWorksOnTestClasspath() {
        val encoded = Json.encodeToString(
            VersionProbe.serializer(),
            VersionProbe(ProtocolVersion.CURRENT),
        )
        assertEquals("{\"protocolVersion\":1}", encoded)
        assertEquals(
            VersionProbe(ProtocolVersion.CURRENT),
            Json.decodeFromString(VersionProbe.serializer(), encoded),
        )
    }
}
