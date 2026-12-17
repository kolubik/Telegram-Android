package org.telegram.ai;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * One blocking text request to a model vendor, over that vendor's documented
 * HTTP API with the user's own API key.
 *
 * Call it off the main thread. The app has no HTTP client dependency, so this
 * uses HttpURLConnection like the rest of the codebase does.
 */
public final class AiClient {

    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 60_000;
    /** Guards against a runaway response filling memory. */
    private static final int MAX_RESPONSE_BYTES = 1 << 20;

    private AiClient() {
    }

    /** A request that could not be completed, with a message fit to show a user. */
    public static class AiException extends Exception {
        public AiException(String message) {
            super(message);
        }

        public AiException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * Sends {@code prompt} and returns the model's text answer.
     *
     * @param systemPrompt instructions the model should follow; may be null.
     * @throws AiException when no key is set, the network fails, or the vendor
     *         rejects the request.
     */
    public static String complete(AiProvider provider, String systemPrompt, String prompt) throws AiException {
        return complete(provider, AiSettings.model(provider), systemPrompt, prompt);
    }

    /** As {@link #complete(AiProvider, String, String)}, with an explicit model id. */
    public static String complete(AiProvider provider, String model, String systemPrompt, String prompt) throws AiException {
        // Gemini can be reached with a Google account token instead of a key.
        final boolean googleAccount = provider == AiProvider.GEMINI && AiSettings.usesGeminiOAuth();
        final String credential = googleAccount ? AiSettings.geminiOAuthToken() : AiSettings.apiKey(provider);
        if (credential == null || credential.isEmpty()) {
            throw new AiException("No API key set for " + provider.displayName);
        }

        final String url;
        final String body;
        if (provider == AiProvider.GEMINI) {
            // The key goes in a header, not the query string, so it does not end
            // up in proxy or crash logs.
            url = provider.endpoint + model + ":generateContent";
            body = geminiBody(systemPrompt, prompt);
        } else {
            url = provider.endpoint;
            body = openAiBody(model, systemPrompt, prompt, provider == AiProvider.OPENAI);
        }

        final String response = post(url, body, provider, credential, googleAccount);
        final String text = provider == AiProvider.GEMINI
                ? extractGeminiText(response)
                : extractOpenAiText(response);
        if (text == null || text.trim().isEmpty()) {
            throw new AiException(provider.displayName + " returned an empty answer");
        }
        return text;
    }

    /**
     * The raw /models listing of a vendor. Gemini and OpenAI need the key;
     * OpenRouter's listing is public, the key is sent anyway when there is one.
     */
    public static String listModels(AiProvider provider) throws AiException {
        final boolean googleAccount = provider == AiProvider.GEMINI && AiSettings.usesGeminiOAuth();
        final String credential = googleAccount ? AiSettings.geminiOAuthToken() : AiSettings.apiKey(provider);
        if ((credential == null || credential.isEmpty()) && provider != AiProvider.OPENROUTER) {
            throw new AiException("No API key set for " + provider.displayName);
        }
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(provider.modelsUrl).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            if (credential != null && !credential.isEmpty()) {
                if (provider == AiProvider.GEMINI && !googleAccount) {
                    connection.setRequestProperty("x-goog-api-key", credential);
                } else {
                    connection.setRequestProperty("Authorization", "Bearer " + credential);
                }
            }
            final int status = connection.getResponseCode();
            final String response = read(status >= 400 ? connection.getErrorStream() : connection.getInputStream());
            if (status >= 400) {
                throw new AiException(describeHttpError(provider, status, response));
            }
            return response;
        } catch (AiException e) {
            throw e;
        } catch (IOException e) {
            throw new AiException("Could not reach " + provider.displayName + ": " + e.getMessage(), e);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String geminiBody(String systemPrompt, String prompt) {
        final StringBuilder sb = new StringBuilder();
        sb.append('{');
        if (systemPrompt != null && !systemPrompt.isEmpty()) {
            sb.append("\"system_instruction\":{\"parts\":[{\"text\":\"")
              .append(JsonLite.escape(systemPrompt))
              .append("\"}]},");
        }
        sb.append("\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":\"")
          .append(JsonLite.escape(prompt))
          .append("\"}]}],");
        sb.append("\"generationConfig\":{\"temperature\":0.7,\"responseMimeType\":\"application/json\"}");
        sb.append('}');
        return sb.toString();
    }

    private static String openAiBody(String model, String systemPrompt, String prompt, boolean jsonMode) {
        final StringBuilder sb = new StringBuilder();
        sb.append("{\"model\":\"").append(JsonLite.escape(model)).append("\",");
        sb.append("\"messages\":[");
        if (systemPrompt != null && !systemPrompt.isEmpty()) {
            sb.append("{\"role\":\"system\",\"content\":\"")
              .append(JsonLite.escape(systemPrompt))
              .append("\"},");
        }
        sb.append("{\"role\":\"user\",\"content\":\"")
          .append(JsonLite.escape(prompt))
          .append("\"}],");
        // Many free OpenRouter models reject response_format; the prompt asks for JSON instead.
        if (jsonMode) {
            sb.append("\"response_format\":{\"type\":\"json_object\"},");
        }
        sb.append("\"temperature\":0.7}");
        return sb.toString();
    }

    private static String post(String url, String body, AiProvider provider, String credential, boolean googleAccount)
            throws AiException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            if (googleAccount) {
                // OAuth access token from Google sign-in; billed to the user's Cloud project.
                connection.setRequestProperty("Authorization", "Bearer " + credential);
            } else if (provider == AiProvider.GEMINI) {
                connection.setRequestProperty("x-goog-api-key", credential);
            } else {
                connection.setRequestProperty("Authorization", "Bearer " + credential);
            }
            if (provider == AiProvider.OPENROUTER) {
                // OpenRouter's optional app attribution headers.
                connection.setRequestProperty("X-Title", "AyuGram fork");
            }

            final byte[] payload = body.getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(payload.length);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(payload);
            }

            final int status = connection.getResponseCode();
            final InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            final String response = read(stream);
            if (status >= 400) {
                throw new AiException(describeHttpError(provider, status, response));
            }
            return response;
        } catch (AiException e) {
            throw e;
        } catch (IOException e) {
            throw new AiException("Could not reach " + provider.displayName + ": " + e.getMessage(), e);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /**
     * Turns a vendor error into something a user can act on. The vendor's own
     * message is included, but never the API key.
     */
    private static String describeHttpError(AiProvider provider, int status, String response) {
        final String vendorMessage = JsonLite.stringValue(response, "message");
        final String detail = vendorMessage != null ? ": " + vendorMessage : "";
        switch (status) {
            case 401:
            case 403:
                return provider.displayName + " rejected the API key" + detail;
            case 404:
                return provider.displayName + " has no such model" + detail;
            case 429:
                return provider.displayName + " rate limit reached, try again later" + detail;
            default:
                return provider.displayName + " error " + status + detail;
        }
    }

    private static String read(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        final StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            final char[] buffer = new char[8192];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                if (sb.length() + read > MAX_RESPONSE_BYTES) {
                    sb.append(buffer, 0, Math.max(0, MAX_RESPONSE_BYTES - sb.length()));
                    break;
                }
                sb.append(buffer, 0, read);
            }
        }
        return sb.toString();
    }

    /**
     * Pulls the answer text out of a Gemini {@code generateContent} response.
     * Visible for testing.
     */
    static String extractGeminiText(String response) throws AiException {
        final String blockReason = JsonLite.stringValue(response, "blockReason");
        if (blockReason != null) {
            throw new AiException("Gemini refused the prompt (" + blockReason + ")");
        }
        // "text" is the first string field inside candidates[0].content.parts[0].
        return JsonLite.stringValue(response, "text");
    }

    /**
     * Pulls the answer text out of an OpenAI chat completion response.
     * Visible for testing.
     */
    static String extractOpenAiText(String response) throws AiException {
        final int messageAt = response.indexOf("\"message\"");
        if (messageAt < 0) {
            throw new AiException("OpenAI returned no message");
        }
        return JsonLite.stringValue(response.substring(messageAt), "content");
    }
}
