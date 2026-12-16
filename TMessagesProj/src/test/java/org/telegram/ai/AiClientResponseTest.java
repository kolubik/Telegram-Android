package org.telegram.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

/** Covers reading the two vendors' response envelopes. */
public class AiClientResponseTest {

    @Test
    public void readsGeminiAnswer() throws Exception {
        final String response = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":"
                + "\"{\\\"accent\\\":\\\"#5B6CF5\\\"}\"}],\"role\":\"model\"}}]}";

        assertEquals("{\"accent\":\"#5B6CF5\"}", AiClient.extractGeminiText(response));
    }

    @Test
    public void reportsGeminiRefusal() {
        final String response = "{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}";
        try {
            AiClient.extractGeminiText(response);
            fail("expected AiException");
        } catch (AiClient.AiException expected) {
            assertTrue(expected.getMessage().contains("SAFETY"));
        }
    }

    @Test
    public void readsOpenAiAnswer() throws Exception {
        final String response = "{\"id\":\"chatcmpl-1\",\"choices\":[{\"index\":0,"
                + "\"message\":{\"role\":\"assistant\",\"content\":"
                + "\"{\\\"accent\\\":\\\"#AABBCC\\\"}\"},\"finish_reason\":\"stop\"}]}";

        assertEquals("{\"accent\":\"#AABBCC\"}", AiClient.extractOpenAiText(response));
    }

    @Test
    public void openAiContentIsReadFromTheMessageNotTheRequestEcho() throws Exception {
        // The envelope carries a "content" field inside the echoed prompt too;
        // the answer must come from the message object, not the first match.
        final String response = "{\"request\":{\"content\":\"the prompt\"},"
                + "\"choices\":[{\"message\":{\"content\":\"the answer\"}}]}";

        assertEquals("the answer", AiClient.extractOpenAiText(response));
    }

    @Test
    public void reportsMissingOpenAiMessage() {
        try {
            AiClient.extractOpenAiText("{\"error\":{\"code\":\"invalid_api_key\"}}");
            fail("expected AiException");
        } catch (AiClient.AiException expected) {
            assertTrue(expected.getMessage().contains("no message"));
        }
    }

    @Test
    public void escapesPromptTextForJson() {
        assertEquals("line\\nbreak", JsonLite.escape("line\nbreak"));
        assertEquals("quote\\\"inside", JsonLite.escape("quote\"inside"));
        assertEquals("back\\\\slash", JsonLite.escape("back\\slash"));
        assertEquals("", JsonLite.escape(null));
    }

    @Test
    public void readsScalarsFromJson() {
        final String json = "{\"n\":42.5,\"flag\":true,\"s\":\"text\"}";

        assertEquals(42.5, JsonLite.numberValue(json, "n", 0), 0.0001);
        assertEquals(7.0, JsonLite.numberValue(json, "missing", 7), 0.0001);
        assertTrue(JsonLite.booleanValue(json, "flag", false));
        assertTrue(JsonLite.booleanValue(json, "missing", true));
        assertEquals("text", JsonLite.stringValue(json, "s"));
        assertEquals(null, JsonLite.stringValue(json, "missing"));
    }

    @Test
    public void skipsAKeyWhoseValueIsNotAString() {
        // "name" appears first as an object, then as the string being looked for.
        final String json = "{\"name\":{\"nested\":1},\"other\":2,\"name\":\"real\"}";

        assertEquals("real", JsonLite.stringValue(json, "name"));
    }
}
