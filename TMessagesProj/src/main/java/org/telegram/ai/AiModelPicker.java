package org.telegram.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Chooses a model for the AI module from what the vendor's /models endpoint lists.
 *
 * Pure Java on purpose, so the choice is unit-tested. The rule: a text chat model
 * that answers in JSON, small and fast (the module asks for short JSON answers),
 * and on OpenRouter, free. Among equals, the newest version wins.
 */
public final class AiModelPicker {

    private AiModelPicker() {
    }

    /** What the picker needs to know about one listed model. */
    public static final class ModelInfo {
        public final String id;
        /** Gemini: supports generateContent. Others: true. */
        public final boolean canChat;
        /** OpenRouter: prompt and completion both cost 0. Others: false. */
        public final boolean free;
        public final int contextLength;
        /** OpenRouter: lists response_format or structured_outputs. */
        public final boolean structuredOutput;

        public ModelInfo(String id, boolean canChat, boolean free, int contextLength, boolean structuredOutput) {
            this.id = id;
            this.canChat = canChat;
            this.free = free;
            this.contextLength = contextLength;
            this.structuredOutput = structuredOutput;
        }
    }

    /** Words that mark a model as not a text chat model, whatever else it is. */
    private static final String[] NOT_CHAT = {
            "embed", "embedding", "tts", "audio", "realtime", "transcribe", "image", "vision-only", "imagen",
            "veo", "live", "search", "moderation", "whisper", "dall-e", "aqa", "guard", "codex", "computer-use",
            "learnlm", "gemma-3n"
    };

    private static final Pattern VERSION = Pattern.compile("(\\d+(?:\\.\\d+)?)");

    /** Usable models, best first. Empty when none qualifies. */
    public static List<ModelInfo> rank(AiProvider provider, List<ModelInfo> listed) {
        final List<ModelInfo> usable = new ArrayList<>();
        for (ModelInfo m : listed) {
            if (m == null || m.id == null || !m.canChat || isNotChat(m.id)) {
                continue;
            }
            if (provider == AiProvider.OPENAI && !m.id.toLowerCase(Locale.US).startsWith("gpt-")) {
                continue;
            }
            if (provider == AiProvider.OPENROUTER && !m.free) {
                continue;
            }
            usable.add(m);
        }
        usable.sort((a, b) -> Double.compare(score(provider, b), score(provider, a)));
        return usable;
    }

    /** The best usable model, or null. */
    public static String pick(AiProvider provider, List<ModelInfo> listed) {
        final List<ModelInfo> ranked = rank(provider, listed);
        return ranked.isEmpty() ? null : ranked.get(0).id;
    }

    static boolean isNotChat(String id) {
        final String lower = id.toLowerCase(Locale.US);
        for (String word : NOT_CHAT) {
            if (lower.contains(word)) {
                return true;
            }
        }
        return false;
    }

    static double score(AiProvider provider, ModelInfo m) {
        final String id = m.id.toLowerCase(Locale.US);
        double s = version(id); // newer first, all else equal
        switch (provider) {
            case GEMINI:
                if (id.contains("flash")) s += 100;      // fast and cheap: the job is short JSON
                if (id.contains("lite")) s -= 5;         // a little weaker at following a schema
                if (id.contains("pro")) s += 10;
                if (id.contains("preview") || id.contains("exp")) s -= 20; // prefer stable
                if (id.contains("thinking")) s -= 30;    // slow for a settings screen
                break;
            case OPENAI:
                if (id.contains("mini")) s += 100;
                if (id.contains("nano")) s += 60;
                if (id.contains("preview")) s -= 20;
                break;
            case OPENROUTER:
                if (m.structuredOutput) s += 100;        // asked for JSON: models that honour it
                s += Math.min(m.contextLength, 200_000) / 10_000.0;
                if (id.contains("instruct") || id.contains("chat")) s += 5;
                break;
        }
        return s;
    }

    /** The first version number in a model id, e.g. 2.5 for gemini-2.5-flash, 0 if none. */
    static double version(String id) {
        final Matcher matcher = VERSION.matcher(id);
        while (matcher.find()) {
            try {
                final double v = Double.parseDouble(matcher.group(1));
                if (v < 100) { // skip dates and sizes like 2024 or 70b's 70 being treated alike
                    return v;
                }
            } catch (NumberFormatException ignore) {
            }
        }
        return 0;
    }
}
