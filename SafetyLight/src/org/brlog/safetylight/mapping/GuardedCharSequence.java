package org.brlog.safetylight.mapping;

/**
 * ReDoS guard: a CharSequence that counts {@code charAt} calls made by the regex engine and aborts the match with
 * {@link BudgetExceededException} when the step budget is exhausted. Sub-sequences are guarded views that share the
 * same budget. The wrapped text is also short (host:port).
 */
final class GuardedCharSequence implements CharSequence {
    /** Thrown when the step budget is used up; carries no stack trace. */
    static final class BudgetExceededException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        BudgetExceededException() {
            super("regex step budget exceeded", null, false, false);
        }
    }

    private final String text;
    private final int[] remaining;

    GuardedCharSequence(String text, int budget) {
        this(text, new int[] { budget });
    }

    private GuardedCharSequence(String text, int[] remaining) {
        this.text = text;
        this.remaining = remaining;
    }

    @Override
    public int length() {
        return text.length();
    }

    @Override
    public char charAt(int index) {
        if (--remaining[0] < 0) {
            throw new BudgetExceededException();
        }
        return text.charAt(index);
    }

    @Override
    public CharSequence subSequence(int start, int end) {
        return new GuardedCharSequence(text.substring(start, end), remaining);
    }

    @Override
    public String toString() {
        return text;
    }
}
