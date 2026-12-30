package ai.automatio;

/**
 * A picture of a page.
 *
 * @param screenshotUrl a link to the picture
 * @param title         the title of the page, or null
 * @param expiresAt     when the link stops working, or null
 */
public record Screenshot(String screenshotUrl, String title, String expiresAt) {}
