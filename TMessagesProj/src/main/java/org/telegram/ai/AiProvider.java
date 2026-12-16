package org.telegram.ai;

/**
 * The model vendors the AI designer can talk to.
 *
 * Each vendor is reached with an API key the user supplies, over the vendor's
 * documented HTTP API. No vendor's consumer web session is used as a stand-in
 * for its API.
 */
public enum AiProvider {

    GEMINI(
            "gemini",
            "Google Gemini",
            "gemini-2.0-flash",
            "https://generativelanguage.googleapis.com/v1beta/models/"
    ),
    OPENAI(
            "openai",
            "OpenAI",
            "gpt-4o-mini",
            "https://api.openai.com/v1/chat/completions"
    );

    /** Stable id used as the preferences key; never localise or renumber it. */
    public final String id;
    public final String displayName;
    public final String defaultModel;
    public final String endpoint;

    AiProvider(String id, String displayName, String defaultModel, String endpoint) {
        this.id = id;
        this.displayName = displayName;
        this.defaultModel = defaultModel;
        this.endpoint = endpoint;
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
        return this == GEMINI
                ? "https://aistudio.google.com/apikey"
                : "https://platform.openai.com/api-keys";
    }
}
