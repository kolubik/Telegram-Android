package org.telegram.ai;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds the models a key can use and picks one. Network and JSON parsing live
 * here (org.json, on the device); the choice itself is AiModelPicker's.
 */
public final class AiModels {

    private AiModels() {
    }

    /** Blocking: call off the main thread. Returns usable models, best first. */
    public static List<String> discover(AiProvider provider) throws AiClient.AiException {
        final String raw = AiClient.listModels(provider);
        final List<AiModelPicker.ModelInfo> listed;
        try {
            listed = parse(provider, raw);
        } catch (Exception e) {
            throw new AiClient.AiException(provider.displayName + " sent a model list this app could not read", e);
        }
        final List<String> ids = new ArrayList<>();
        for (AiModelPicker.ModelInfo m : AiModelPicker.rank(provider, listed)) {
            ids.add(m.id);
        }
        return ids;
    }

    static List<AiModelPicker.ModelInfo> parse(AiProvider provider, String raw) throws Exception {
        final List<AiModelPicker.ModelInfo> out = new ArrayList<>();
        final JSONObject root = new JSONObject(raw);
        if (provider == AiProvider.GEMINI) {
            final JSONArray models = root.optJSONArray("models");
            for (int i = 0; models != null && i < models.length(); i++) {
                final JSONObject m = models.getJSONObject(i);
                String name = m.optString("name");
                if (name.startsWith("models/")) {
                    name = name.substring("models/".length());
                }
                boolean chat = false;
                final JSONArray methods = m.optJSONArray("supportedGenerationMethods");
                for (int j = 0; methods != null && j < methods.length(); j++) {
                    if ("generateContent".equals(methods.optString(j))) {
                        chat = true;
                    }
                }
                out.add(new AiModelPicker.ModelInfo(name, chat, false, m.optInt("inputTokenLimit"), true));
            }
            return out;
        }
        final JSONArray data = root.optJSONArray("data");
        for (int i = 0; data != null && i < data.length(); i++) {
            final JSONObject m = data.getJSONObject(i);
            final String id = m.optString("id");
            boolean free = false;
            boolean structured = false;
            int context = m.optInt("context_length");
            if (provider == AiProvider.OPENROUTER) {
                final JSONObject pricing = m.optJSONObject("pricing");
                free = id.endsWith(":free") || pricing != null
                        && isZero(pricing.optString("prompt")) && isZero(pricing.optString("completion"));
                final JSONArray params = m.optJSONArray("supported_parameters");
                for (int j = 0; params != null && j < params.length(); j++) {
                    final String p = params.optString(j);
                    if ("response_format".equals(p) || "structured_outputs".equals(p)) {
                        structured = true;
                    }
                }
                // Text in, text out only.
                final JSONObject arch = m.optJSONObject("architecture");
                final String modality = arch != null ? arch.optString("modality", "") : "";
                if (!modality.isEmpty() && !modality.endsWith("->text")) {
                    continue;
                }
            }
            out.add(new AiModelPicker.ModelInfo(id, true, free, context, structured));
        }
        return out;
    }

    private static boolean isZero(String price) {
        if (price == null || price.isEmpty()) {
            return false;
        }
        try {
            return Double.parseDouble(price) == 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** The outcome of {@link #findWorking}: the model that answered and everything listed. */
    public static final class Found {
        public final String working;
        public final List<String> ranked;
        public final int tried;

        Found(String working, List<String> ranked, int tried) {
            this.working = working;
            this.ranked = ranked;
            this.tried = tried;
        }
    }

    /**
     * Blocking. Lists the models, then asks the best few a one-word question until
     * one answers: a listed free model can still be rate-limited or switched off,
     * and only a real call shows that. The first one that answers is stored.
     */
    public static Found findWorking(AiProvider provider, int maxTries) throws AiClient.AiException {
        final List<String> ranked = discover(provider);
        if (ranked.isEmpty()) {
            throw new AiClient.AiException("No usable model in the " + provider.displayName + " list");
        }
        AiClient.AiException last = null;
        int tried = 0;
        for (String id : ranked) {
            if (tried >= maxTries) {
                break;
            }
            tried++;
            try {
                AiClient.complete(provider, id, "Answer with one JSON object.", "Reply {\"ok\":true}");
                AiSettings.setModel(provider, id);
                return new Found(id, ranked, tried);
            } catch (AiClient.AiException e) {
                last = e;
            }
        }
        throw new AiClient.AiException("None of the top " + tried + " models answered"
                + (last != null ? ": " + last.getMessage() : ""), last);
    }
}
