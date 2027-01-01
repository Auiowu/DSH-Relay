package com.dshrelay.protocol

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Distinguishes an omitted PATCH field ("Absent") from an explicitly provided value, where
 * [Present.value] may itself be null (explicit JSON null, e.g. reasoning:null clears/resets).
 */
sealed interface PatchField<out T> {
    data object Absent : PatchField<Nothing>
    data class Present<T>(val value: T?) : PatchField<T>
}

/** A partial SessionSettings update (protocol v1 §4.1 / SettingsPatch). At least one field present. */
@Serializable(with = SettingsPatchSerializer::class)
data class SettingsPatch(
    val modelId: PatchField<String> = PatchField.Absent,
    val reasoning: PatchField<String> = PatchField.Absent,
    val teamEnabled: PatchField<Boolean> = PatchField.Absent,
    val teamMaxParallel: PatchField<Int> = PatchField.Absent,
) {
    val isEmpty: Boolean
        get() = modelId is PatchField.Absent && reasoning is PatchField.Absent &&
            teamEnabled is PatchField.Absent && teamMaxParallel is PatchField.Absent

    fun withModelId(value: String): SettingsPatch = copy(modelId = PatchField.Present(value))
    fun withReasoning(value: String?): SettingsPatch = copy(reasoning = PatchField.Present(value))
    fun withTeamEnabled(value: Boolean): SettingsPatch = copy(teamEnabled = PatchField.Present(value))
    fun withTeamMaxParallel(value: Int?): SettingsPatch = copy(teamMaxParallel = PatchField.Present(value))

    companion object {
        fun model(modelId: String): SettingsPatch = SettingsPatch(modelId = PatchField.Present(modelId))
    }
}

object SettingsPatchSerializer : KSerializer<SettingsPatch> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("SettingsPatch")

    override fun serialize(encoder: Encoder, value: SettingsPatch) {
        val jsonEncoder = encoder as? JsonEncoder
            ?: throw SerializationException("SettingsPatch can only be serialized as JSON")
        val out = LinkedHashMap<String, JsonElement>()
        when (val f = value.modelId) {
            is PatchField.Present -> {
                val v = f.value ?: throw SerializationException("modelId cannot be null")
                out["modelId"] = JsonPrimitive(v)
            }
            PatchField.Absent -> Unit
        }
        when (val f = value.reasoning) {
            is PatchField.Present -> out["reasoning"] = f.value?.let { JsonPrimitive(it) } ?: JsonNull
            PatchField.Absent -> Unit
        }
        when (val f = value.teamEnabled) {
            is PatchField.Present -> {
                val v = f.value ?: throw SerializationException("teamEnabled cannot be null")
                out["teamEnabled"] = JsonPrimitive(v)
            }
            PatchField.Absent -> Unit
        }
        when (val f = value.teamMaxParallel) {
            is PatchField.Present -> out["teamMaxParallel"] = f.value?.let { JsonPrimitive(it) } ?: JsonNull
            PatchField.Absent -> Unit
        }
        if (out.isEmpty()) {
            throw SerializationException("SettingsPatch must contain at least one field")
        }
        jsonEncoder.encodeJsonElement(JsonObject(out))
    }

    override fun deserialize(decoder: Decoder): SettingsPatch {
        val jsonDecoder = decoder as? JsonDecoder
            ?: throw SerializationException("SettingsPatch can only be deserialized from JSON")
        val element = jsonDecoder.decodeJsonElement()
        val obj = element as? JsonObject
            ?: throw SerializationException("SettingsPatch must be a JSON object")
        if (obj.isEmpty()) throw SerializationException("SettingsPatch must contain at least one field")

        fun stringField(key: String): PatchField<String> {
            if (key !in obj) return PatchField.Absent
            return when (val el = obj[key]) {
                is JsonNull -> PatchField.Present(null)
                is JsonPrimitive -> {
                    if (!el.isString) throw SerializationException("SettingsPatch.$key must be a string or null")
                    PatchField.Present(el.content)
                }
                else -> throw SerializationException("SettingsPatch.$key must be a string or null")
            }
        }

        fun booleanField(key: String): PatchField<Boolean> {
            if (key !in obj) return PatchField.Absent
            val el = obj[key] as? JsonPrimitive
                ?: throw SerializationException("SettingsPatch.$key must be a boolean")
            if (el.isString) throw SerializationException("SettingsPatch.$key must be a boolean")
            val v = el.booleanOrNull ?: throw SerializationException("SettingsPatch.$key must be a boolean")
            return PatchField.Present(v)
        }

        fun intField(key: String): PatchField<Int> {
            if (key !in obj) return PatchField.Absent
            return when (val el = obj[key]) {
                is JsonNull -> PatchField.Present(null)
                is JsonPrimitive -> {
                    if (el.isString) throw SerializationException("SettingsPatch.$key must be an integer or null")
                    val v = el.intOrNull ?: throw SerializationException("SettingsPatch.$key must be an integer or null")
                    PatchField.Present(v)
                }
                else -> throw SerializationException("SettingsPatch.$key must be an integer or null")
            }
        }

        val patch = SettingsPatch(
            modelId = stringField("modelId").let { f ->
                when (f) {
                    is PatchField.Present -> if (f.value == null) throw SerializationException("modelId cannot be null") else f
                    PatchField.Absent -> f
                }
            },
            reasoning = stringField("reasoning"),
            teamEnabled = booleanField("teamEnabled"),
            teamMaxParallel = intField("teamMaxParallel"),
        )
        if (patch.isEmpty) throw SerializationException("SettingsPatch must contain at least one field")
        return patch
    }
}
