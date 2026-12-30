package ai.automatio;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import java.util.List;

/**
 * The calls as tools for LangChain4j: {@code AiServices.builder(...).tools(new AutomatioTools())}.
 *
 * <p>Needs {@code dev.langchain4j:langchain4j} in your project; the client works without it. A refused call reaches the
 * model as the message of the exception, which says what fixes it.
 */
public final class AutomatioTools {
    private final Automatio automatio;
    private final TaskOptions options;

    /** Reads the key from the environment variable {@code AUTOMATIO_API_KEY}. */
    public AutomatioTools() {
        this(new Automatio(), TaskOptions.DEFAULT);
    }

    /** Uses a client of your own, and runs tasks with these options. */
    public AutomatioTools(Automatio automatio, TaskOptions options) {
        this.automatio = automatio;
        this.options = options;
    }

    /** Gives a task to a separate agent. */
    @Tool(
            name = "automatio_run_task",
            value = "Give a task to a separate agent and get its written result. It searches the web, opens pages and "
                    + "reads them in its own context. Suited to work that takes many searches and pages. It can take "
                    + "several minutes.")
    public Task runTask(
            @P("What should be done, with every fact the agent needs. It does not see this conversation.")
                    String goal) {
        return automatio.runTask(goal, options);
    }

    /** Searches the web. */
    @Tool(name = "automatio_search", value = "Search the web. Returns the title, address, description and date of each page.")
    public List<SearchResult> search(@P("The words to search for") String query) {
        return automatio.search(query);
    }

    /** Reads one page. */
    @Tool(name = "automatio_read_page", value = "Read one web page. Returns its title and main content as Markdown.")
    public Page readPage(@P("The full address of the page") String url) {
        return automatio.readPage(url);
    }

    /** Takes a picture of a page. */
    @Tool(
            name = "automatio_screenshot",
            value = "Take a screenshot of a web page. Returns a link to the picture and when it stops working.")
    public Screenshot screenshot(@P("The full address of the page") String url) {
        return automatio.screenshot(url);
    }
}
