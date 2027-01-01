package com.dshrelay.app

import com.dshrelay.app.util.PairingCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards the pairing help copy against regressing to the rejected "open the local URL" hint. */
class PairingCopyTest {

    private val allCopy = listOf(
        PairingCopy.INTRO,
        PairingCopy.HELP_TITLE,
        PairingCopy.HELP_STEP_1,
        PairingCopy.HELP_STEP_2,
        PairingCopy.HELP_STEP_3,
        PairingCopy.HELP_DOC_URL,
        PairingCopy.HELP_TIP,
    )

    @Test
    fun helpDoesNotTellUsersToOpenTheLocalEndpointDirectly() {
        for (text in allCopy) {
            assertFalse("must not embed a local endpoint URL: $text", text.contains("127.0.0.1"))
            assertFalse("must not embed a local endpoint URL: $text", text.contains("localhost"))
            assertFalse("must not embed a hard-coded port: $text", text.contains("48765"))
            assertFalse("must not embed a local API path: $text", text.contains("/v1/local"))
            assertFalse("must not embed a local filesystem path: $text", text.contains("local-control.secret"))
        }
        assertFalse(PairingCopy.HELP_STEP_2.contains("在电脑浏览器打开"))
        assertFalse(PairingCopy.INTRO.contains("打开 DSH 的 Relay 插件完成配对"))
    }

    @Test
    fun helpDescribesTheLocalControlHeaderAndDocs() {
        assertTrue(PairingCopy.HELP_STEP_2.contains("local-control"))
        assertTrue(PairingCopy.HELP_STEP_2.contains("X-DSH-Relay-Local-Token"))
        assertTrue(PairingCopy.HELP_STEP_2.contains("PLUGIN_DEV.md"))
        assertTrue(PairingCopy.HELP_STEP_2.contains("不要只在浏览器直接打开"))
        assertEquals(
            "https://github.com/Auiowu/dsh-plugin-relay/blob/main/docs/PLUGIN_DEV.md",
            PairingCopy.HELP_DOC_URL,
        )
    }

    @Test
    fun stepsAndTipRemainInOrder() {
        assertEquals("1.", PairingCopy.HELP_STEP_1.take(2))
        assertEquals("2.", PairingCopy.HELP_STEP_2.take(2))
        assertEquals("3.", PairingCopy.HELP_STEP_3.take(2))
        assertEquals("如何获取配对链接", PairingCopy.HELP_TITLE)
        assertEquals("配对链接包含一次性配对码，请勿分享给他人。", PairingCopy.HELP_TIP)
        assertEquals("在电脑上完成 Relay 插件的配对准备，然后把配对链接粘贴到这里。", PairingCopy.INTRO)
    }
}
