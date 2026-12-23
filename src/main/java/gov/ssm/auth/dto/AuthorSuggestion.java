package gov.ssm.auth.dto;

/** An author name suggestion with an optional email hint for the signed-in user. */
public record AuthorSuggestion(String name, String email) {}
