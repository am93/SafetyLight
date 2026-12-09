package org.brlog.safetylight.model;

/** Where the information shown by the indicator came from. */
public enum Source {
    /** Tooltip (or editor input tooltip) of the active editor. */
    EDITOR("editor"),
    /** Window title; secondary, unverified source used only when no editor is active. */
    TITLE("window title"),
    /** User selected the environment manually. */
    MANUAL("manual"),
    /** Nothing detected. */
    NONE("none");

    private final String text;

    Source(String text) {
        this.text = text;
    }

    public String text() {
        return text;
    }
}
