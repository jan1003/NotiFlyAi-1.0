package com.example.notifly;

import android.util.Log;
import okhttp3.*;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

public class NotiFlyAI {

    private static final String TAG = "NotiFlyAI";
    // Ключ больше не хранится в исходниках: он приходит из BuildConfig,
    // который Gradle собирает из local.properties (см. app/build.gradle.kts).
    private static final String OPENAI_API_KEY = BuildConfig.OPENAI_API_KEY;
    private static final String OPENAI_URL = "https://api.openai.com/v1/chat/completions";

    /**
     * Ключ может отсутствовать (пустая заглушка OPENAI_API_KEY= в local.properties).
     * В этом случае AI-функции отключены и запросы в OpenAI делать бессмысленно.
     */
    private static boolean isApiKeyMissing() {
        return OPENAI_API_KEY == null || OPENAI_API_KEY.trim().isEmpty();
    }

    private static final OkHttpClient client = new OkHttpClient();

    public interface AICallback {
        void onResult(String text);
    }

    public interface AIResultCallback {
        void onSuccess(String text);
        void onError(String errorMessage);
    }

    public interface ReminderCallback {
        void onReminderDecision(boolean setReminder, String title, long eventTimeMillis);
    }

    public static void shouldNotifyBusyUser(int senderPriority, String messageText, AICallback callback) {
        if (isApiKeyMissing()) {
            Log.w(TAG, "OPENAI_API_KEY не задан — пропускаю AI-решение о уведомлении, возвращаю NO");
            callback.onResult("NO");
            return;
        }
        String safeMessage = messageText != null ? messageText : "";
        String prompt = "The user is in Busy Mode. The sender's priority is " + senderPriority + " (1=lowest, 5=highest). "
                + "Message: \"" + safeMessage + "\". "
                + "Should the user be notified? Return only YES or NO. "
                + "If priority >= 3 or the message seems urgent, return YES. Otherwise, return NO.";

        JSONObject requestBodyJson = new JSONObject();
        try {
            requestBodyJson.put("model", "gpt-3.5-turbo");

            JSONArray messages = new JSONArray();
            JSONObject userMessage = new JSONObject();
            userMessage.put("role", "user");
            userMessage.put("content", prompt);
            messages.put(userMessage);

            requestBodyJson.put("messages", messages);
            requestBodyJson.put("temperature", 0.0);
        } catch (JSONException e) {
            callback.onResult("NO");
            return;
        }

        Request request = buildRequest(requestBodyJson);

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                callback.onResult("NO");
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                try (Response r = response) {
                    if (!r.isSuccessful() || r.body() == null) {
                        callback.onResult("NO");
                        return;
                    }
                    String content = extractMessageContent(r.body().string());
                    callback.onResult(content != null ? content.trim() : "NO");
                } catch (Exception e) {
                    callback.onResult("NO");
                }
            }
        });
    }

    public static void generateExpandedReply(String shortDraft, final AICallback callback) {
        generateExpandedReply(shortDraft, new AIResultCallback() {
            @Override
            public void onSuccess(String text) {
                callback.onResult(text);
            }

            @Override
            public void onError(String errorMessage) {
                callback.onResult("AI Error: " + errorMessage);
            }
        });
    }

    public static void generateExpandedReply(String shortDraft, final AIResultCallback callback) {
        if (shortDraft == null || shortDraft.trim().isEmpty()) {
            callback.onError("Сообщение пустое");
            return;
        }
        if (isApiKeyMissing()) {
            Log.w(TAG, "OPENAI_API_KEY не задан — генерация расширенного ответа пропущена");
            callback.onError("Ключ OpenAI API не настроен (задайте OPENAI_API_KEY в local.properties)");
            return;
        }

        Log.d(TAG, "ShortDraft: [" + shortDraft + "]");

        JSONObject requestBodyJson = new JSONObject();
        try {
            requestBodyJson.put("model", "gpt-3.5-turbo");

            JSONArray messages = new JSONArray();

            JSONObject systemMessage = new JSONObject();
            systemMessage.put("role", "system");
            systemMessage.put("content", "You are a helpful assistant. Rephrase the user's message in a more polite and thoughtful way, without changing its meaning. Respond in the same language as the message. At the end, add '(written by AI)' or the equivalent translation.");
            messages.put(systemMessage);

            JSONObject userMessage = new JSONObject();
            userMessage.put("role", "user");
            userMessage.put("content", shortDraft);
            messages.put(userMessage);

            requestBodyJson.put("messages", messages);
            requestBodyJson.put("temperature", 0.5);
        } catch (JSONException e) {
            callback.onError(e.getMessage() != null ? e.getMessage() : "JSON error");
            return;
        }

        Request request = buildRequest(requestBodyJson);

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                callback.onError(e.getMessage() != null ? e.getMessage() : "Network error");
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                try (Response r = response) {
                    if (!r.isSuccessful() || r.body() == null) {
                        callback.onError("HTTP " + r.code());
                        return;
                    }
                    String content = extractMessageContent(r.body().string());
                    if (content != null && !content.trim().isEmpty()) {
                        callback.onSuccess(content.trim());
                    } else {
                        callback.onError("Empty AI response");
                    }
                } catch (Exception e) {
                    callback.onError(e.getMessage() != null ? e.getMessage() : "Parse error");
                }
            }
        });
    }

    public static void shouldSetReminder(String conversationContext, String senderId, String receiverId, final ReminderCallback callback) {
        if (isApiKeyMissing()) {
            Log.w(TAG, "OPENAI_API_KEY не задан — AI-решение о напоминании пропущено");
            callback.onReminderDecision(false, null, 0);
            return;
        }
        SimpleDateFormat refDateFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        refDateFormat.setTimeZone(TimeZone.getTimeZone("UTC"));
        String currentUtcDate = refDateFormat.format(new Date());

        String prompt = "You are analyzing a conversation to determine if a reminder should be set for a meeting or event. "
                + "Here is the conversation context:\n"
                + conversationContext + "\n"
                + "Sender ID: " + senderId + ", Receiver ID: " + receiverId + "\n"
                + "Determine if a reminder should be set based on whether a meeting proposal has been made and explicitly agreed upon by both parties. "
                + "A proposal might look like 'Let's meet tomorrow at 14:30' or 'Can we meet today at 15:00?'. "
                + "Agreement might include 'yes', 'sure', 'ok', or similar affirmations in English, Russian, or Armenian. "
                + "If a reminder should be set, return ONLY a JSON object in the format:\n"
                + "{\"set_reminder\": true, \"title\": \"Meeting reminder\", \"time\": \"" + currentUtcDate + "\"}\n"
                + "The time should be in ISO 8601 format (UTC). Use the current UTC date and time (" + currentUtcDate + ") as a reference for relative times like 'today' or 'tomorrow'. "
                + "If no reminder is needed, return ONLY:\n"
                + "{\"set_reminder\": false}";

        JSONObject requestBodyJson = new JSONObject();
        try {
            requestBodyJson.put("model", "gpt-3.5-turbo");

            JSONArray messages = new JSONArray();

            JSONObject systemMessage = new JSONObject();
            systemMessage.put("role", "system");
            systemMessage.put("content", "You are a helpful assistant analyzing conversations for reminders. Output valid JSON only.");
            messages.put(systemMessage);

            JSONObject userMessage = new JSONObject();
            userMessage.put("role", "user");
            userMessage.put("content", prompt);
            messages.put(userMessage);

            requestBodyJson.put("messages", messages);
            requestBodyJson.put("temperature", 0.0);
        } catch (JSONException e) {
            callback.onReminderDecision(false, null, 0);
            return;
        }

        Request request = buildRequest(requestBodyJson);

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                callback.onReminderDecision(false, null, 0);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                try (Response r = response) {
                    if (!r.isSuccessful() || r.body() == null) {
                        callback.onReminderDecision(false, null, 0);
                        return;
                    }
                    String content = extractMessageContent(r.body().string());
                    if (content == null || content.trim().isEmpty()) {
                        callback.onReminderDecision(false, null, 0);
                        return;
                    }

                    String cleaned = stripCodeFences(content.trim());
                    JSONObject result = new JSONObject(cleaned);
                    boolean setReminder = result.optBoolean("set_reminder", false);
                    if (setReminder) {
                        String title = result.optString("title", "Встреча").replace(";", ",");
                        String timeStr = result.optString("time", "");
                        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
                        sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
                        Date date = sdf.parse(timeStr);
                        long eventTimeMillis = date != null ? date.getTime() : 0;
                        if (eventTimeMillis > System.currentTimeMillis()) {
                            callback.onReminderDecision(true, title, eventTimeMillis);
                        } else {
                            callback.onReminderDecision(false, null, 0);
                        }
                    } else {
                        callback.onReminderDecision(false, null, 0);
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Failed to parse reminder AI decision", e);
                    callback.onReminderDecision(false, null, 0);
                }
            }
        });
    }

    private static Request buildRequest(JSONObject bodyJson) {
        RequestBody body = RequestBody.create(
                bodyJson.toString(),
                MediaType.parse("application/json; charset=utf-8")
        );
        return new Request.Builder()
                .url(OPENAI_URL)
                .header("Authorization", "Bearer " + OPENAI_API_KEY)
                .header("Content-Type", "application/json")
                .post(body)
                .build();
    }

    private static String extractMessageContent(String responseBody) throws JSONException {
        JSONObject json = new JSONObject(responseBody);
        JSONArray choices = json.optJSONArray("choices");
        if (choices == null || choices.length() == 0) return null;
        JSONObject msgObj = choices.getJSONObject(0).optJSONObject("message");
        return msgObj != null ? msgObj.optString("content", "") : null;
    }

    private static String stripCodeFences(String text) {
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            if (firstNewline != -1) {
                text = text.substring(firstNewline + 1);
            }
            if (text.endsWith("```")) {
                text = text.substring(0, text.length() - 3);
            }
        }
        return text.trim();
    }
}