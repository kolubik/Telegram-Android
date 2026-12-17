package org.telegram.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class AiModelPickerTest {

    private static AiModelPicker.ModelInfo chat(String id) {
        return new AiModelPicker.ModelInfo(id, true, false, 0, false);
    }

    @Test
    public void geminiPrefersStableFlashOverProPreviewAndNonChat() {
        final List<AiModelPicker.ModelInfo> listed = Arrays.asList(
                new AiModelPicker.ModelInfo("text-embedding-004", false, false, 0, false),
                chat("gemini-2.5-pro"),
                chat("gemini-2.5-flash-preview-tts"),
                chat("gemini-2.0-flash"),
                chat("gemini-2.5-flash"),
                chat("gemini-2.5-flash-lite"),
                chat("gemini-2.0-flash-thinking-exp"),
                chat("imagen-3.0-generate-002"));
        assertEquals("gemini-2.5-flash", AiModelPicker.pick(AiProvider.GEMINI, listed));
    }

    @Test
    public void geminiSkipsModelsThatCannotChat() {
        final List<AiModelPicker.ModelInfo> listed = Arrays.asList(
                new AiModelPicker.ModelInfo("gemini-9-flash", false, false, 0, false),
                chat("gemini-1.5-flash"));
        assertEquals("gemini-1.5-flash", AiModelPicker.pick(AiProvider.GEMINI, listed));
    }

    @Test
    public void openAiPrefersNewestMiniAndSkipsAudioAndNonGpt() {
        final List<AiModelPicker.ModelInfo> listed = Arrays.asList(
                chat("whisper-1"), chat("dall-e-3"), chat("o3"), chat("gpt-4o"),
                chat("gpt-4o-mini"), chat("gpt-4.1-mini"), chat("gpt-4o-mini-audio-preview"),
                chat("gpt-4o-realtime-preview"), chat("text-embedding-3-small"));
        assertEquals("gpt-4.1-mini", AiModelPicker.pick(AiProvider.OPENAI, listed));
    }

    @Test
    public void openRouterOnlyPicksFreeModelsPreferringStructuredOutput() {
        final List<AiModelPicker.ModelInfo> listed = Arrays.asList(
                new AiModelPicker.ModelInfo("openai/gpt-4o", true, false, 128000, true),
                new AiModelPicker.ModelInfo("some/model:free", true, true, 32000, false),
                new AiModelPicker.ModelInfo("other/model-instruct:free", true, true, 128000, true),
                new AiModelPicker.ModelInfo("vendor/embed-free", true, true, 8000, true));
        assertEquals("other/model-instruct:free", AiModelPicker.pick(AiProvider.OPENROUTER, listed));
    }

    @Test
    public void noUsableModelGivesNull() {
        assertNull(AiModelPicker.pick(AiProvider.OPENROUTER,
                Arrays.asList(new AiModelPicker.ModelInfo("paid/model", true, false, 1000, true))));
        assertTrue(AiModelPicker.rank(AiProvider.GEMINI, Arrays.asList()).isEmpty());
    }

    @Test
    public void readsVersionNumbers() {
        assertEquals(2.5, AiModelPicker.version("gemini-2.5-flash"), 0.0001);
        assertEquals(4.1, AiModelPicker.version("gpt-4.1-mini"), 0.0001);
        assertEquals(0, AiModelPicker.version("openrouter/auto"), 0.0001);
    }

    @Test
    public void extractsJsonAroundChatter() {
        assertEquals("{\"a\":1}", JsonLite.extractJsonObject("Sure! Here it is:\n{\"a\":1}\nEnjoy."));
        assertEquals("{\"a\":{\"b\":2}}", JsonLite.extractJsonObject("```json\n{\"a\":{\"b\":2}}\n```"));
    }
}
