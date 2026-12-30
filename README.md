# Automatio for Java

A small client for the [Automatio](https://automatio.ai) API: give an AI agent a task and get its result, search the web, read a page, take a screenshot. It also has tools for [LangChain4j](https://docs.langchain4j.dev).

Java 17 or newer. With Maven, from [JitPack](https://jitpack.io/#automatio-co/automatio-java):

```xml
<repositories>
  <repository><id>jitpack.io</id><url>https://jitpack.io</url></repository>
</repositories>

<dependency>
  <groupId>com.github.automatio-co</groupId>
  <artifactId>automatio-java</artifactId>
  <version>0.1.0</version>
</dependency>
```

With Gradle: `maven { url = uri("https://jitpack.io") }` in the repositories and `implementation("com.github.automatio-co:automatio-java:0.1.0")`.

Create an API key at [automatio.ai/integrations](https://automatio.ai/integrations?tab=api-keys) and set it as `AUTOMATIO_API_KEY`. For tasks, switch on agent runs for the key.

```java
import ai.automatio.*;

var automatio = new Automatio(); // or new Automatio("your key")

Task task = automatio.runTask("Which three heat pump makers led the German market in 2025? Name your sources.");
if (task.status().equals("completed")) System.out.println(task.result());

for (SearchResult page : automatio.search("heat pump sales Germany 2025")) {
    System.out.println(page.title() + ": " + page.url());
}

System.out.println(automatio.readPage("https://example.com").content()); // Markdown
System.out.println(automatio.screenshot("https://example.com").screenshotUrl());
```

| Method | What it does |
|---|---|
| `runTask(goal)` | Gives a goal to an agent and waits for the result |
| `startTask(goal, options)`, `getTask(id)`, `waitForTask(id, maxWait)` | The same in steps |
| `search(query)`, `search(query, country, language)` | Searches the web |
| `readPage(url)` | Reads one page as Markdown |
| `screenshot(url)`, `screenshot(url, device, fullPage)` | Takes a picture of a page. The link works for a limited time, see `expiresAt` |
| `me()` | What the key may do. Free, so it is a good first call |

A task can take several minutes. `runTask` waits up to ten; `TaskOptions.DEFAULT.withMaxWait(Duration.ofMinutes(2))` changes that. A longer task comes back with the status `running` and goes on, and `waitForTask` picks it up again. `withConversationId(task.id())` continues a finished one.

A refused call throws `AutomatioException`, whose message says what fixes it. Too many requests are waited out. A search, a page or a screenshot is not repeated after a failure, because the first call may have been done and paid.

## LangChain4j

```java
interface Researcher {
    String ask(String question);
}

Researcher researcher = AiServices.builder(Researcher.class)
        .chatModel(model)
        .tools(new AutomatioTools())
        .build();
```

The model gets `automatio_run_task`, `automatio_search`, `automatio_read_page` and `automatio_screenshot`. Your project needs `dev.langchain4j:langchain4j` 1.x; the client works without it.

Calls spend credits of the key's owner; prices are in the [API documentation](https://automatio.ai/api-docs). MIT licence. Not made by the makers of LangChain4j. Questions: support@automatio.ai

Tests: `mvn verify`.
