package ai.automatio;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

/** A real HTTP server on this machine that gives prepared answers, one per request, and keeps what it was sent. */
final class FakeApi implements AutoCloseable, Automatio.Clock {
    record Request(String line, String authorization, JsonObject body) {}

    private record Answer(int status, String body, String header, String value) {}

    final List<Request> requests = Collections.synchronizedList(new ArrayList<>());
    final List<Long> pauses = new ArrayList<>();
    private final Deque<Answer> answers = new ArrayDeque<>();
    private final HttpServer server;
    private long nanos;

    FakeApi() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String sent = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(new Request(
                    exchange.getRequestMethod() + " " + exchange.getRequestURI().getRawPath(),
                    exchange.getRequestHeaders().getFirst("Authorization"),
                    sent.isEmpty() ? null : JsonParser.parseString(sent).getAsJsonObject()));
            Answer answer = answers.remove();
            if (answer.header() != null) {
                exchange.getResponseHeaders().set(answer.header(), answer.value());
            }
            byte[] body = answer.body().getBytes(StandardCharsets.UTF_8);
            // Status 0 closes the connection without an answer.
            if (answer.status() != 0) {
                exchange.sendResponseHeaders(answer.status(), body.length == 0 ? -1 : body.length);
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        server.start();
    }

    FakeApi answer(int status, String body) {
        return answer(status, body, null, null);
    }

    FakeApi answer(int status, String body, String header, String value) {
        answers.add(new Answer(status, body.replace('\'', '"'), header, value));
        return this;
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    Automatio client() {
        return new Automatio("aut_test_FAKE_key", url(), this);
    }

    @Override
    public void sleep(Duration time) {
        pauses.add(time.toSeconds());
        nanos += time.toNanos();
    }

    @Override
    public long nanos() {
        return nanos;
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
