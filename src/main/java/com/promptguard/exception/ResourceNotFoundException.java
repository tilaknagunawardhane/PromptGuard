package com.promptguard.exception;

/**
 * Thrown when something is looked up by ID and doesn't exist → HTTP 404.
 *
 * <p>Extends {@link RuntimeException} (an UNCHECKED exception), so methods don't need
 * "throws ResourceNotFoundException" in their signatures. It flies up to
 * {@link GlobalExceptionHandler}, which turns it into a JSON error.
 *
 * <p>One general class for every resource (Team, User, Rule...) instead of
 * TeamNotFoundException, UserNotFoundException... keeps the code DRY.
 */
public class ResourceNotFoundException extends RuntimeException {

    /**
     * @param resource what we were looking for, e.g. "Team"
     * @param id       the ID we searched for. {@code Object} so any ID type works (Long, String...)
     */
    public ResourceNotFoundException(String resource, Object id) {
        // super(...) calls the parent (RuntimeException) constructor, which stores the message.
        // Later, getMessage() returns it.
        super(resource + " with id " + id + " not found");
    }
}
