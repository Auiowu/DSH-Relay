package com.dshrelay.protocol

import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsPatchTest {
    private val json = RelayJson.protocolJson

    @Test fun modelOnlyOmitsEverythingElse() {
        val out = json.encodeToString(SettingsPatch.model("model-beta"))
        assertEquals("{\"modelId\":\"model-beta\"}", out)
    }

    @Test fun explicitNullsAreSerialized() {
        val patch = SettingsPatch()
            .withReasoning(null)
            .withTeamMaxParallel(null)
        val out = json.encodeToString(patch)
        val obj = Json.parseToJsonElement(out).jsonObject
        assertEquals(setOf("reasoning", "teamMaxParallel"), obj.keys)
        assertTrue(obj["reasoning"]!!.jsonPrimitive.isString.not())
        assertEquals("null", obj["reasoning"].toString())
        assertEquals("null", obj["teamMaxParallel"].toString())
    }

    @Test fun omittedFieldsAreNotSerialized() {
        val patch = SettingsPatch()
            .withModelId("model-alpha")
            .withReasoning("high")
            .withTeamEnabled(true)
            .withTeamMaxParallel(3)
        val obj = Json.parseToJsonElement(json.encodeToString(patch)).jsonObject
        assertEquals(setOf("modelId", "reasoning", "teamEnabled", "teamMaxParallel"), obj.keys)
        assertEquals("model-alpha", obj["modelId"]!!.jsonPrimitive.content)
        assertEquals("high", obj["reasoning"]!!.jsonPrimitive.content)
        assertEquals("true", obj["teamEnabled"]!!.jsonPrimitive.content)
        assertEquals("3", obj["teamMaxParallel"]!!.jsonPrimitive.content)
    }

    @Test fun reasoningNullAloneIsValidAndExplicit() {
        assertEquals("{\"reasoning\":null}", json.encodeToString(SettingsPatch().withReasoning(null)))
    }

    @Test fun emptyPatchCannotBeSerialized() {
        val ex = runCatching { json.encodeToString(SettingsPatch()) }.exceptionOrNull()
        assertTrue(ex is SerializationException || ex is IllegalArgumentException)
    }

    @Test fun decodeFixtureAndEmptyInvalid() {
        val text = javaClass.classLoader!!.getResource("protocol-fixtures/v1/settings-patch.json")!!.readText()
        val patch = json.decodeFromString<SettingsPatch>(text)
        assertEquals("model-beta", patch.modelId.let { (it as PatchField.Present).value })
        assertEquals(true, patch.teamEnabled.let { (it as PatchField.Present).value })
        assertTrue(patch.reasoning is PatchField.Absent)
        assertTrue(patch.teamMaxParallel is PatchField.Absent)

        val empty = javaClass.classLoader!!.getResource("protocol-fixtures/v1/invalid/settings-patch-empty.json")!!.readText()
        assertTrue(runCatching { json.decodeFromString<SettingsPatch>(empty) }.isFailure)
    }

    @Test fun decodeUnknownFieldsIgnoredAndExplicitNullPreserved() {
        val patch = json.decodeFromString<SettingsPatch>("{\"reasoning\":null,\"future\":1}")
        assertTrue(patch.modelId is PatchField.Absent)
        assertTrue(patch.reasoning is PatchField.Present)
        assertNull((patch.reasoning as PatchField.Present).value)
        assertTrue(patch.teamEnabled is PatchField.Absent)
        assertEquals("{\"reasoning\":null}", json.encodeToString(patch))
    }

    @Test fun invalidFieldTypesFail() {
        assertTrue(runCatching { json.decodeFromString<SettingsPatch>("{\"modelId\":null}") }.isFailure)
        assertTrue(runCatching { json.decodeFromString<SettingsPatch>("{\"teamEnabled\":\"true\"}") }.isFailure)
        assertTrue(runCatching { json.decodeFromString<SettingsPatch>("{\"teamMaxParallel\":1.5}") }.isFailure)
        assertTrue(runCatching { json.decodeFromString<SettingsPatch>("{\"future\":true}") }.isFailure)
    }

    @Test fun explicitNullsInProtocolJsonStillOmitDefaultOptionals() {
        val hello = HelloFrame(client = null)
        val out = Json.parseToJsonElement(json.encodeToString<ClientFrame>(hello)).jsonObject
        assertEquals(setOf("type", "protocolVersion"), out.keys)
        assertEquals("1", out["protocolVersion"].toString())
        val sub = SubscribeFrame("ses_01")
        val subObj = Json.parseToJsonElement(json.encodeToString<ClientFrame>(sub)).jsonObject
        assertFalse(subObj.containsKey("afterSeq"))
        val sub2 = Json.parseToJsonElement(json.encodeToString<ClientFrame>(SubscribeFrame("ses_01", 12))).jsonObject
        assertEquals("12", sub2["afterSeq"].toString())
    }
}
