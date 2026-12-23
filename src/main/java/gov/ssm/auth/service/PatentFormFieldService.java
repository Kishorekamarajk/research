package gov.ssm.auth.service;

import gov.ssm.auth.dao.PatentFormField;
import gov.ssm.auth.repository.PatentFormFieldRepository;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PatentFormFieldService {
    private static final int MAX_ACTIVE_FIELDS = 30;
    private static final Set<String> ALLOWED_TYPES = Set.of("TEXT", "TEXTAREA", "EMAIL", "NUMBER", "DATE", "SELECT");
    private static final Pattern NON_KEY_CHARS = Pattern.compile("[^a-z0-9]+");
    private final PatentFormFieldRepository fields;

    public PatentFormFieldService(PatentFormFieldRepository fields) { this.fields = fields; }

    @Transactional(readOnly = true)
    public List<PatentFormField> activeFields() { return fields.findAllByActiveTrueOrderByDisplayOrderAscIdAsc(); }

    @Transactional(readOnly = true)
    public List<PatentFormField> allFields() { return fields.findAllByOrderByDisplayOrderAscIdAsc(); }

    @Transactional
    public PatentFormField add(String label, String inputType, String optionsText, boolean required) {
        String cleanLabel = label == null ? "" : label.trim().replaceAll("\\s+", " ");
        if (cleanLabel.length() < 2 || cleanLabel.length() > 120) throw new IllegalArgumentException("Field label must be between 2 and 120 characters.");
        if (fields.existsByLabelIgnoreCase(cleanLabel)) throw new IllegalArgumentException("A patent field with this label already exists.");
        if (fields.countByActiveTrue() >= MAX_ACTIVE_FIELDS) throw new IllegalArgumentException("A maximum of 30 active patent fields is allowed.");
        String normalizedType = inputType == null ? "TEXT" : inputType.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_TYPES.contains(normalizedType)) throw new IllegalArgumentException("Select a supported field type.");
        String cleanOptions = optionsText == null ? "" : String.join(", ", java.util.Arrays.stream(optionsText.split(",")).map(String::trim).filter(value -> !value.isEmpty()).distinct().toList());
        if (normalizedType.equals("SELECT") && cleanOptions.isBlank()) throw new IllegalArgumentException("Enter comma-separated choices for a dropdown field.");
        if (cleanOptions.length() > 500) throw new IllegalArgumentException("Dropdown choices must be 500 characters or fewer.");
        String slug = NON_KEY_CHARS.matcher(Normalizer.normalize(cleanLabel, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)).replaceAll("_");
        if (slug.isBlank()) slug = "field";
        String baseKey = "custom_" + slug;
        if (baseKey.length() > 80) baseKey = baseKey.substring(0, 80);
        String fieldKey = baseKey;
        int suffix = 2;
        while (fields.existsByFieldKey(fieldKey)) {
            String tail = "_" + suffix++;
            fieldKey = baseKey.substring(0, Math.min(baseKey.length(), 80 - tail.length())) + tail;
        }
        return fields.save(new PatentFormField(cleanLabel, fieldKey, normalizedType, cleanOptions, required, (int) fields.count()));
    }

    @Transactional
    public void remove(long id) {
        if (!fields.existsById(id)) throw new IllegalArgumentException("That patent field no longer exists.");
        fields.deleteById(id);
    }

    @Transactional
    public void setActive(long id, boolean active) {
        PatentFormField field = fields.findById(id).orElseThrow(() -> new IllegalArgumentException("That patent field no longer exists."));
        if (active && !field.isActive() && fields.countByActiveTrue() >= MAX_ACTIVE_FIELDS) throw new IllegalArgumentException("A maximum of 30 active patent fields is allowed.");
        field.setActive(active);
    }
}
