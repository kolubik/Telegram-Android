package org.telegram.ai;

/**
 * The model vendors the AI module can talk to, each over its documented HTTP API
 * with the user's own key. No vendor's consumer web session stands in for its API.
 */
public enum AiProvider {

    GEMINI(
            "gemini",
            "Google Gemini",
            "gemini-2.0-flash",
            "https://generativelanguage.googleapis.com/v1beta/models/",
            "https://generativelanguage.googleapis.com/v1beta/models?pageSize=200",
            "https://aistudio.google.com/apikey"
    ),
    OPENAI(
            "openai",
            "OpenAI",
            "gpt-4o-mini",
            "https://api.openai.com/v1/chat/completions",
            "https://api.openai.com/v1/models",
            "https://platform.openai.com/api-keys"
    ),
    /** One key for many vendors' models, including free ones. OpenAI-compatible API. */
    OPENROUTER(
            "openrouter",
            "OpenRouter",
            "openrouter/auto",
            "https://openrouter.ai/api/v1/chat/completions",
            "https://openrouter.ai/api/v1/models",
            "https://openrouter.ai/keys"
    );

    /** Stable id used as the preferences key; never localise or renumber it. */
    public final String id;
    public final String displayName;
    /** Used until a model is picked; model discovery replaces it. */
    public final String defaultModel;
    public final String endpoint;
    public final String modelsUrl;
    public final String keyPage;

    AiProvider(String id, String displayName, String defaultModel, String endpoint, String modelsUrl, String keyPage) {
        this.id = id;
        this.displayName = displayName;
        this.defaultModel = defaultModel;
        this.endpoint = endpoint;
        this.modelsUrl = modelsUrl;
        this.keyPage = keyPage;
    }

    public static AiProvider byId(String id) {
        for (AiProvider provider : values()) {
            if (provider.id.equals(id)) {
                return provider;
            }
        }
        return GEMINI;
    }

    /** Where the user gets a key, shown next to the key field. */
    public String keyPageUrl() {
        return keyPage;
    }

    /** OpenAI's chat format: OpenAI itself and OpenRouter. */
    public boolean usesOpenAiFormat() {
        return this != GEMINI;
    }
}
