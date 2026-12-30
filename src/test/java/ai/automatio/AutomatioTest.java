package ai.automatio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AutomatioTest {
    private static final String NO_RESULTS = "{'success':true,'data':{'results':[]}}";

    private FakeApi api;

    @BeforeEach
    void start() throws IOException {
        api = new FakeApi();
    }

    @AfterEach
    void stop() {
        api.close();
    }

    @Test
    void aTaskIsStartedAndWaitedFor() {
        api.answer(202, "{'jobId':'job/1'}")
                .answer(200, "{'status':'running'}")
                .answer(200, "{'status':'completed','result':'Three makers','creditsSpent':12}");
        Task task = api.client().runTask("Find them", TaskOptions.DEFAULT.withModel("m"));
        assertEquals(new Task("job/1", "completed", "Three makers", 12), task);
        assertEquals(List.of(4L), api.pauses);
        assertEquals(
                List.of("POST /agent", "GET /agent/job%2F1", "GET /agent/job%2F1"),
                api.requests.stream().map(FakeApi.Request::line).toList());
        FakeApi.Request first = api.requests.get(0);
        assertEquals("Bearer aut_test_FAKE_key", first.authorization());
        assertEquals("m", first.body().get("model").getAsString());
        assertTrue(first.body().get("idempotencyKey").getAsString().startsWith("java-"));
        assertFalse(first.body().has("conversationId"));
    }

    @Test
    void aLongTaskComesBackRunning() {
        api.answer(202, "{'jobId':'job'}");
        for (int i = 0; i < 3; i++) {
            api.answer(200, "{'status':'running'}");
        }
        Task task = api.client().runTask("x", TaskOptions.DEFAULT.withMaxWait(Duration.ofSeconds(10)));
        assertEquals("running", task.status());
        assertEquals(List.of(4L, 4L), api.pauses);
    }

    @Test
    void aStartThatFailsOnTheWayIsRepeatedWithTheSameKey() {
        api.answer(503, "busy").answer(502, "").answer(202, "{'jobId':'job'}");
        assertEquals("job", api.client().startTask("x", TaskOptions.DEFAULT));
        assertEquals(1, api.requests.stream().map(r -> r.body().get("idempotencyKey")).distinct().count());
        assertEquals(List.of(1L, 2L), api.pauses);
    }

    @Test
    void searchReturnsThePagesWithAnAddress() {
        api.answer(200, "{'success':true,'data':{'results':[{'title':'A','url':'https://a.example'},{'title':'b'}]}}");
        assertEquals(
                List.of(new SearchResult("A", "https://a.example", null, null)), api.client().search("x", "de", null));
        assertEquals("POST /tools/web_search", api.requests.get(0).line());
        assertEquals("{\"query\":\"x\",\"country\":\"de\"}", api.requests.get(0).body().toString());
    }

    @Test
    void aPageAndAScreenshot() {
        api.answer(200, "{'success':true,'data':{'url':'https://a.example','title':'A','content':'# Ä'}}")
                .answer(200, "{'success':true,'data':{'screenshotUrl':'https://s.example','expiresAt':'soon'}}");
        Automatio client = api.client();
        assertEquals(new Page("https://a.example", "A", "# Ä"), client.readPage("https://a.example"));
        assertEquals(
                new Screenshot("https://s.example", null, "soon"), client.screenshot("https://a.example", null, true));
        assertTrue(api.requests.get(1).body().get("fullPage").getAsBoolean());
    }

    @Test
    void aPaidCallIsNotRepeatedAfterAFailure() {
        api.answer(500, "{'error':'Broken'}").answer(200, NO_RESULTS);
        AutomatioException error = assertThrows(AutomatioException.class, () -> api.client().search("x"));
        assertEquals("Automatio (500): Broken", error.getMessage());
        assertEquals(500, error.status());
        assertEquals(1, api.requests.size());
    }

    @Test
    void aLostConnectionIsNotRepeatedForAPaidCall() {
        api.answer(0, "").answer(200, NO_RESULTS);
        AutomatioException error = assertThrows(AutomatioException.class, () -> api.client().search("x"));
        assertTrue(error.getMessage().startsWith("Could not reach Automatio"), error.getMessage());
        assertEquals(1, api.requests.size());
    }

    @Test
    void tooManyRequestsWaitsAsLongAsAsked() {
        api.answer(429, "{}", "Retry-After", "7").answer(429, "{}", "Retry-After", "900").answer(200, NO_RESULTS);
        assertEquals(List.of(), api.client().search("x"));
        assertEquals(List.of(7L, 60L), api.pauses);
    }

    @Test
    void aRefusalSaysWhatToDo() {
        api.answer(402, "{'error':'Out of credits.','remedy':{'action':'Add credits.','url':'https://automatio.ai/x'}}");
        AutomatioException error = assertThrows(AutomatioException.class, () -> api.client().me());
        assertEquals("Automatio (402): Out of credits. Add credits. https://automatio.ai/x", error.getMessage());
    }

    @Test
    void aFailureInsideAnAnswerThrows() {
        api.answer(200, "{'success':false,'error':'No such page'}");
        assertEquals(
                "No such page",
                assertThrows(AutomatioException.class, () -> api.client().readPage("x")).getMessage());
    }

    @Test
    void aRedirectIsNotFollowed() {
        api.answer(302, "", "Location", "https://elsewhere.example");
        assertEquals(302, assertThrows(AutomatioException.class, () -> api.client().me()).status());
        assertEquals(1, api.requests.size());
    }

    @Test
    void anAnswerThatIsNotJsonThrows() {
        api.answer(200, "<html>");
        assertTrue(assertThrows(AutomatioException.class, () -> api.client().me())
                .getMessage()
                .contains("unexpected shape"));
    }

    @Test
    void aMissingKeySaysWhereToMakeOne() {
        assertTrue(assertThrows(AutomatioException.class, () -> new Automatio(" ").me())
                .getMessage()
                .contains("automatio.ai/integrations"));
    }
}
