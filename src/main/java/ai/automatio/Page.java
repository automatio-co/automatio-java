package ai.automatio;

/**
 * A web page.
 *
 * @param url     the address that was read
 * @param title   the title, or null
 * @param content the main content as Markdown
 */
public record Page(String url, String title, String content) {}
