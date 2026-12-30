package ai.automatio;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Client for the Automatio API: give an AI agent a task, search the web, read a page, take a screenshot.
 *
 * <p>One instance can be shared between threads. Every method throws {@link AutomatioException} when a call is refused.
 */
public final class Automatio {
    private static final String BASE_URL = "https://automatio.ai/api/v1";
    private static final String KEYS_URL = "https://automatio.ai/integrations?tab=api-keys";
    private static final Duration TIMEOUT = Duration.ofSeconds(90);
    private static final Duration POLL = Duration.ofSeconds(4);
    private static final int MAX_TRIES = 3;

    /** Waits. The tests put in one that only writes down for how long. */
    interface Clock {
        void sleep(Duration time) throws InterruptedException;

        long nanos();
    }

    private static final Clock SYSTEM = new Clock() {
        @Override
        public void sleep(Duration time) throws InterruptedException {
            Thread.sleep(time.toMillis());
        }

        @Override
        public long nanos() {
            return System.nanoTime();
        }
    };

    private final Gson gson = new Gson();
    // Redirects are not followed, so the key goes to automatio.ai only.
    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(TIMEOUT).followRedirects(HttpClient.Redirect.NEVER).build();
    private final String apiKey;
    private final String baseUrl;
    private final Clock clock;

    /** Reads the key from the environment variable {@code AUTOMATIO_API_KEY}. */
    public Automatio() {
        this(System.getenv("AUTOMATIO_API_KEY"));
    }

    /**
     * Uses the given key.
     *
     * @param apiKey a key made at automatio.ai/integrations
     */
    public Automatio(String apiKey) {
        this(apiKey, BASE_URL, SYSTEM);
    }

    Automatio(String apiKey, String baseUrl, Clock clock) {
        this.apiKey = apiKey == null ? "" : apiKey.strip();
        this.baseUrl = baseUrl;
        this.clock = clock;
    }

    /** Gives a task to an agent and waits up to ten minutes. Look at the status: a long task can come back running. */
    public Task runTask(String goal) {
        return runTask(goal, TaskOptions.DEFAULT);
    }

    /** Gives a task to an agent and waits for the result as long as the options say. */
    public Task runTask(String goal, TaskOptions options) {
        return waitForTask(startTask(goal, options), options.maxWait());
    }

    /** Starts a task and returns its id at once. Read it with {@link #getTask} or {@link #waitForTask}. */
    public String startTask(String goal, TaskOptions options) {
        // One key for this call, so a repeat after a network failure returns the same task.
        String key = options.idempotencyKey() == null ? "java-" + UUID.randomUUID() : options.idempotencyKey();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("goal", goal);
        body.put("idempotencyKey", key);
        body.put("conversationId", options.conversationId());
        body.put("model", options.model());
        String id = text(send("POST", "/agent", body, true), "jobId");
        if (id == null || id.isEmpty()) {
            throw new AutomatioException("Automatio returned an answer without a task id.", 0, null);
        }
        return id;
    }

    /** The status of a task and, once it has ended, its result. */
    public Task getTask(String id) {
        JsonObject body = send("GET", "/agent/" + URLEncoder.encode(id, StandardCharsets.UTF_8), null, true);
        JsonElement credits = body.get("creditsSpent");
        double spent = credits != null && credits.isJsonPrimitive() ? credits.getAsDouble() : 0;
        return new Task(id, text(body, "status"), text(body, "result"), spent);
    }

    /** Waits until a task stops running. After {@code maxWait} it is returned as it is and keeps running. */
    public Task waitForTask(String id, Duration maxWait) {
        long start = clock.nanos();
        while (true) {
            Task task = getTask(id);
            if (!"running".equals(task.status()) || clock.nanos() - start + POLL.toNanos() > maxWait.toNanos()) {
                return task;
            }
            pause(POLL);
        }
    }

    /** Searches the web. */
    public List<SearchResult> search(String query) {
        return search(query, null, null);
    }

    /**
     * Searches the web.
     *
     * @param query    the words to search for
     * @param country  a two-letter country code for local results, for example de, or null
     * @param language a two-letter language code, or null
     */
    public List<SearchResult> search(String query, String country, String language) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("query", query);
        params.put("country", country);
        params.put("language", language);
        List<SearchResult> found = new ArrayList<>();
        JsonElement rows = tool("web_search", params).get("results");
        if (rows != null && rows.isJsonArray()) {
            for (JsonElement element : rows.getAsJsonArray()) {
                JsonObject row = element.isJsonObject() ? element.getAsJsonObject() : new JsonObject();
                if (text(row, "url") != null) {
                    String title = text(row, "title");
                    found.add(new SearchResult(
                            title == null ? "" : title, text(row, "url"), text(row, "description"), text(row, "date")));
                }
            }
        }
        return List.copyOf(found);
    }

    /** Reads one page as Markdown. */
    public Page readPage(String url) {
        JsonObject data = tool("web_read_url", Map.of("url", url));
        String content = text(data, "content");
        return new Page(text(data, "url"), text(data, "title"), content == null ? "" : content);
    }

    /** Takes a picture of the first screen of a page. */
    public Screenshot screenshot(String url) {
        return screenshot(url, null, false);
    }

    /**
     * Takes a picture of a page.
     *
     * @param url      the address
     * @param device   desktop, tablet or mobile, or null for desktop
     * @param fullPage the whole page and not only the first screen
     */
    public Screenshot screenshot(String url, String device, boolean fullPage) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("url", url);
        params.put("device", device);
        params.put("fullPage", fullPage);
        JsonObject data = tool("web_screenshot", params);
        return new Screenshot(text(data, "screenshotUrl"), text(data, "title"), text(data, "expiresAt"));
    }

    /** What the key may do and its limits, as JSON. Free, so it is the call that tests a key. */
    public String me() {
        return send("GET", "/me", null, true).toString();
    }

    private JsonObject tool(String name, Map<String, Object> params) {
        // Not repeated after a failure: the first call may have been done and paid.
        JsonObject body = send("POST", "/tools/" + name, params, false);
        JsonElement success = body.get("success");
        boolean refused = success != null && success.isJsonPrimitive() && !success.getAsBoolean();
        JsonElement data = body.get("data");
        if (refused || data == null || !data.isJsonObject()) {
            String said = text(body, "error");
            throw new AutomatioException(said == null ? "Automatio returned an answer without data." : said, 200, null);
        }
        return data.getAsJsonObject();
    }

    private JsonObject send(String method, String path, Map<String, Object> body, boolean repeatable) {
        HttpRequest request = request(method, path, body);
        for (int attempt = 1; ; attempt++) {
            HttpResponse<String> response = null;
            IOException failure = null;
            try {
                response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            } catch (IOException e) {
                failure = e;
            } catch (InterruptedException e) {
                throw interrupted(e);
            }
            if (response != null && response.statusCode() / 100 == 2) {
                JsonObject answer = json(response.body());
                if (answer == null) {
                    throw new AutomatioException(
                            "Automatio returned an answer in an unexpected shape.", response.statusCode(), null);
                }
                return answer;
            }
            Duration pause = pauseBeforeNext(response, attempt, repeatable);
            if (pause == null) {
                throw refusal(response, failure);
            }
            pause(pause);
        }
    }

    private HttpRequest request(String method, String path, Map<String, Object> body) {
        if (apiKey.isEmpty()) {
            throw new AutomatioException(
                    "No Automatio API key. Create one at " + KEYS_URL + " and set AUTOMATIO_API_KEY.", 0, null);
        }
        // Gson leaves out entries that are null.
        HttpRequest.BodyPublisher content = body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(gson.toJson(body), StandardCharsets.UTF_8);
        return HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(TIMEOUT)
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("User-Agent", "automatio-java")
                .method(method, content)
                .build();
    }

    /** How long to wait before the next try, or null when there is none. */
    private static Duration pauseBeforeNext(HttpResponse<String> response, int attempt, boolean repeatable) {
        if (attempt == MAX_TRIES) {
            return null;
        }
        if (response == null || response.statusCode() >= 500) {
            return repeatable ? Duration.ofSeconds(attempt) : null;
        }
        if (response.statusCode() != 429) {
            return null;
        }
        try {
            long asked = Long.parseLong(response.headers().firstValue("retry-after").orElse("").strip());
            return Duration.ofSeconds(Math.min(Math.max(asked, 0), 60));
        } catch (NumberFormatException e) {
            return Duration.ofSeconds(attempt);
        }
    }

    private static AutomatioException refusal(HttpResponse<String> response, IOException failure) {
        if (response == null) {
            String kind = failure.getClass().getSimpleName();
            return new AutomatioException("Could not reach Automatio: " + kind, 0, failure);
        }
        JsonObject body = json(response.body());
        String said = body == null ? null : text(body, "error");
        StringBuilder message = new StringBuilder("Automatio (" + response.statusCode() + "): ");
        message.append(said == null ? "The call was refused." : said);
        if (body != null && body.get("remedy") != null && body.get("remedy").isJsonObject()) {
            JsonObject remedy = body.getAsJsonObject("remedy");
            for (String part : new String[] {text(remedy, "action"), text(remedy, "url")}) {
                message.append(part == null ? "" : " " + part);
            }
        }
        return new AutomatioException(message.toString(), response.statusCode(), null);
    }

    private static JsonObject json(String body) {
        try {
            JsonElement parsed = JsonParser.parseString(body);
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (JsonParseException e) {
            return null;
        }
    }

    private static String text(JsonObject object, String name) {
        JsonElement value = object.get(name);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
    }

    private void pause(Duration time) {
        try {
            clock.sleep(time);
        } catch (InterruptedException e) {
            throw interrupted(e);
        }
    }

    private static AutomatioException interrupted(InterruptedException e) {
        Thread.currentThread().interrupt();
        return new AutomatioException("Interrupted while waiting for Automatio.", 0, e);
    }
}
