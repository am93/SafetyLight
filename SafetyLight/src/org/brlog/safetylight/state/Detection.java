package org.brlog.safetylight.state;

import org.brlog.safetylight.model.ServerRef;
import org.brlog.safetylight.model.Source;

/**
 * Result of looking at the active editor.
 *
 * @param server the server found, or null when the active editor (or window title) names none
 * @param source where it was found ({@link Source#NONE} when {@code server} is null and not unparseable)
 * @param unparseable true when the active editor looks like a server asset (its tooltip contains '@') but the
 *        reference could not be parsed: the environment is then unknown, never "last known"
 */
public record Detection(ServerRef server, Source source, boolean unparseable) {
    public static final Detection NONE = new Detection(null, Source.NONE, false);
    /** Server-asset-like editor whose tooltip could not be parsed. */
    public static final Detection UNPARSEABLE = new Detection(null, Source.EDITOR, true);

    public Detection(ServerRef server, Source source) {
        this(server, source, false);
    }

    public static Detection of(ServerRef server, Source source) {
        return server == null ? NONE : new Detection(server, source, false);
    }
}
