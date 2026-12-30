package ai.automatio;

import java.time.Duration;

/**
 * How to run a task. Start with {@link #DEFAULT} and change what you need.
 *
 * @param conversationId the id of an earlier task, to continue its conversation, or null
 * @param model          the model of the agent, or null for the one the key's owner uses
 * @param idempotencyKey the same key again returns the same task; null makes a new one for each call
 * @param maxWait        how long to wait for the result; after that the task is returned as it is and keeps running
 */
public record TaskOptions(String conversationId, String model, String idempotencyKey, Duration maxWait) {
    /** A new conversation, the owner's model, and up to ten minutes of waiting. */
    public static final TaskOptions DEFAULT = new TaskOptions(null, null, null, Duration.ofMinutes(10));

    /** Continues the conversation of an earlier task. */
    public TaskOptions withConversationId(String id) {
        return new TaskOptions(id, model, idempotencyKey, maxWait);
    }

    /** Uses another model. */
    public TaskOptions withModel(String id) {
        return new TaskOptions(conversationId, id, idempotencyKey, maxWait);
    }

    /** Names the call, so that a repeat of it returns the same task. */
    public TaskOptions withIdempotencyKey(String key) {
        return new TaskOptions(conversationId, model, key, maxWait);
    }

    /** Waits shorter or longer. */
    public TaskOptions withMaxWait(Duration time) {
        return new TaskOptions(conversationId, model, idempotencyKey, time);
    }
}
