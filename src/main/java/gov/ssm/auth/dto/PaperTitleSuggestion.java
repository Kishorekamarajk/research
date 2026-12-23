package gov.ssm.auth.dto;

import java.util.Map;
import java.util.Objects;

/** Public fields used to help a researcher complete a matching paper submission. */
public record PaperTitleSuggestion(String title, String firstAuthor, String otherAuthors, Map<String, String> fields) {
    public PaperTitleSuggestion(String title, String firstAuthor, String otherAuthors) {
        this(title, firstAuthor, otherAuthors, Map.of());
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof PaperTitleSuggestion that)) return false;
        return Objects.equals(title, that.title) && Objects.equals(firstAuthor, that.firstAuthor)
                && Objects.equals(otherAuthors, that.otherAuthors);
    }

    @Override
    public int hashCode() {
        return Objects.hash(title, firstAuthor, otherAuthors);
    }
}
