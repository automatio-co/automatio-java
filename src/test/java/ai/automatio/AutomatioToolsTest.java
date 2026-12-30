package ai.automatio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.service.AiServices;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

class AutomatioToolsTest {
    interface Researcher {
        String ask(String question);
    }

    /** Calls the search tool once, then repeats what came back. */
    static final class Scripted implements ChatModel {
        List<String> seen;

        @Override
        public ChatResponse doChat(ChatRequest request) {
            seen = request.toolSpecifications().stream().map(ToolSpecification::name).sorted().toList();
            boolean answered = request.messages().get(request.messages().size() - 1) instanceof ToolExecutionResultMessage;
            AiMessage message = answered
                    ? AiMessage.from(((ToolExecutionResultMessage) request.messages().get(request.messages().size() - 1)).text())
                    : AiMessage.from(ToolExecutionRequest.builder()
                            .id("1").name("automatio_search").arguments("{\"query\":\"x\"}").build());
            return ChatResponse.builder().aiMessage(message).build();
        }
    }

    private static String ask(FakeApi api, Scripted model) {
        return AiServices.builder(Researcher.class)
                .chatModel(model)
                .tools(new AutomatioTools(api.client(), TaskOptions.DEFAULT))
                .build()
                .ask("go");
    }

    @Test
    void aServiceCallsATool() throws IOException {
        try (FakeApi api = new FakeApi()) {
            api.answer(200, "{'success':true,'data':{'results':[{'title':'A','url':'https://a.example'}]}}");
            Scripted model = new Scripted();
            assertTrue(ask(api, model).contains("https://a.example"));
            assertEquals(
                    List.of("automatio_read_page", "automatio_run_task", "automatio_screenshot", "automatio_search"),
                    model.seen);
            assertEquals("x", api.requests.get(0).body().get("query").getAsString());
        }
    }

    @Test
    void aRefusalReachesTheModel() throws IOException {
        try (FakeApi api = new FakeApi()) {
            api.answer(402, "{'error':'Out of credits.'}");
            assertTrue(ask(api, new Scripted()).contains("Out of credits."));
        }
    }
}
