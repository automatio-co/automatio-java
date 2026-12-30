package ai.automatio;

/**
 * A task and, once it has ended, its result.
 *
 * @param id           the id of the task, which also continues its conversation
 * @param status       running, awaiting_input, completed, failed or cancelled
 * @param result       the written result, or null
 * @param creditsSpent the credits it cost so far
 */
public record Task(String id, String status, String result, double creditsSpent) {}
