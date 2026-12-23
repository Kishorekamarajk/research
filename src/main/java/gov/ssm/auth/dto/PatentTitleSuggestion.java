package gov.ssm.auth.dto;

import java.util.Map;

/** Saved patent values used to fill a matching patent submission. */
public record PatentTitleSuggestion(String title, Map<String, String> fields) {}
