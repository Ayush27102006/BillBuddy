package com.billbuddy.util;

/**
 * Request-scoped holder for the signed-in user id.
 *
 * <p><b>Why a ThreadLocal?</b> Every DAO query must be limited to the owner of
 * the record. Doing that in one place (here) instead of threading a
 * {@code userId} through 40 method signatures keeps the existing Service and
 * console code unchanged while making cross-user data leaks impossible.</p>
 *
 * <p>The web layer sets the value from the HTTP session in a filter and always
 * clears it in a {@code finally} block. The console application sets it once to
 * the default account id.</p>
 *
 * <p>Syllabus: static members, ThreadLocal (concurrency), encapsulation.</p>
 */
public final class AppContext {

    /** Account used by the console application (the original single-user app). */
    public static final int DEFAULT_USER_ID = 1;

    private static final ThreadLocal<Integer> CURRENT_USER = new ThreadLocal<>();

    private AppContext() {
    }

    /** Sets the current user for this thread. */
    public static void setUserId(Integer userId) {
        if (userId == null) {
            CURRENT_USER.remove();
        } else {
            CURRENT_USER.set(userId);
        }
    }

    /**
     * Returns the current user id, falling back to the default account so the
     * console application keeps working without any login step.
     */
    public static int getUserId() {
        Integer userId = CURRENT_USER.get();
        return userId == null ? DEFAULT_USER_ID : userId;
    }

    public static boolean hasUser() {
        return CURRENT_USER.get() != null;
    }

    /** Must be called in a finally block after each request. */
    public static void clear() {
        CURRENT_USER.remove();
    }
}
