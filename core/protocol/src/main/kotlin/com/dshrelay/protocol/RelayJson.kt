package com.dshrelay.protocol

import kotlinx.serialization.json.Json

/**
 * JSON configuration for protocol payloads.
 *
 * - unknown fields / unknown frame types are tolerated (ignored, or preserved by tolerant models);
 * - required fields have no defaults so they are always encoded, while optional fields keep their
 *   defaults and are omitted when unset (encodeDefaults = false);
 * - explicit nulls are preserved when a property is explicitly set to null (SettingsPatch uses its
 *   own serializer because "absent" and "null" are semantically different);
 * - unknown enum values are represented as raw strings in the DTOs and mapped to "unknown" by the
 *   data layer, so no coercion is needed.
 */
object RelayJson {
    val protocolJson: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = true
        encodeDefaults = false
        isLenient = false
        coerceInputValues = false
    }
}
