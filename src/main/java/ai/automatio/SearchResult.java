package ai.automatio;

/**
 * One page found by a search.
 *
 * @param title       the title
 * @param url         the address
 * @param description a short preview, or null
 * @param date        the date of the page, or null
 */
public record SearchResult(String title, String url, String description, String date) {}
