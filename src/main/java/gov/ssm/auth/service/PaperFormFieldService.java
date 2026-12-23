package gov.ssm.auth.service;

import gov.ssm.auth.dao.PaperFormField;
import gov.ssm.auth.repository.PaperFormFieldRepository;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaperFormFieldService {
    private static final int MAX_ACTIVE_FIELDS = 30;
    private static final Set<String> ALLOWED_TYPES = Set.of("TEXT", "TEXTAREA", "EMAIL", "NUMBER", "DATE", "MONTH", "SELECT");
    private static final Pattern NON_KEY_CHARS = Pattern.compile("[^a-z0-9]+");

    private final PaperFormFieldRepository fields;

    public PaperFormFieldService(PaperFormFieldRepository fields) {
        this.fields = fields;
    }

    @Transactional(readOnly = true)
    public List<PaperFormField> activeFields() {
        return fields.findAllByActiveTrueOrderByDisplayOrderAscIdAsc();
    }

    @Transactional(readOnly = true)
    public List<PaperFormField> allFields() {
        return fields.findAllByOrderByDisplayOrderAscIdAsc();
    }

    @Transactional
    public PaperFormField add(String label, String inputType, String optionsText, boolean required, int displayOrder) {
        String cleanLabel = label == null ? "" : label.trim().replaceAll("\\s+", " ");
        if (cleanLabel.length() < 2 || cleanLabel.length() > 120) {
            throw new IllegalArgumentException("Field label must be between 2 and 120 characters.");
        }
        if (fields.existsByLabelIgnoreCase(cleanLabel)) {
            throw new IllegalArgumentException("A paper field with this label already exists.");
        }
        if (fields.countByActiveTrue() >= MAX_ACTIVE_FIELDS) {
            throw new IllegalArgumentException("A maximum of 30 active paper fields is allowed.");
        }
        String normalizedType = inputType == null ? "TEXT" : inputType.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_TYPES.contains(normalizedType)) {
            throw new IllegalArgumentException("Select a supported field type.");
        }
        String cleanOptions = cleanOptions(optionsText, normalizedType);
        String slug = NON_KEY_CHARS.matcher(Normalizer.normalize(cleanLabel, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)).replaceAll("_");
        if (slug.isBlank()) slug = "field";
        String fieldKey = "custom_" + slug;
        if (fieldKey.length() > 80) fieldKey = fieldKey.substring(0, 80);
        String baseKey = fieldKey;
        int suffix = 2;
        while (fields.existsByFieldKey(fieldKey)) {
            String tail = "_" + suffix++;
            fieldKey = baseKey.substring(0, Math.min(baseKey.length(), 80 - tail.length())) + tail;
        }
        validateDisplayOrder(displayOrder);
        return fields.save(new PaperFormField(cleanLabel, fieldKey, normalizedType, cleanOptions, required, displayOrder));
    }

    @Transactional
    public PaperFormField update(long id, String label, String inputType, String optionsText, boolean required, int displayOrder) {
        PaperFormField field = fields.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("That paper field no longer exists."));
        String cleanLabel = label == null ? "" : label.trim().replaceAll("\\s+", " ");
        if (cleanLabel.length() < 2 || cleanLabel.length() > 120) {
            throw new IllegalArgumentException("Field label must be between 2 and 120 characters.");
        }
        if (!field.getLabel().equalsIgnoreCase(cleanLabel) && fields.existsByLabelIgnoreCase(cleanLabel)) {
            throw new IllegalArgumentException("A paper field with this label already exists.");
        }
        String normalizedType = inputType == null ? "TEXT" : inputType.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_TYPES.contains(normalizedType)) {
            throw new IllegalArgumentException("Select a supported field type.");
        }
        String cleanOptions = cleanOptions(optionsText, normalizedType);
        validateDisplayOrder(displayOrder);
        field.update(cleanLabel, normalizedType, cleanOptions, required, displayOrder);
        return fields.save(field);
    }

    private String cleanOptions(String optionsText, String inputType) {
        String clean = optionsText == null ? "" : String.join(", ", java.util.Arrays.stream(optionsText.split(","))
                .map(String::trim).filter(value -> !value.isEmpty()).distinct().toList());
        if (inputType.equals("SELECT") && clean.isBlank()) {
            throw new IllegalArgumentException("Enter comma-separated choices for a dropdown field.");
        }
        if (clean.length() > 500) throw new IllegalArgumentException("Dropdown choices must be 500 characters or fewer.");
        return clean;
    }

    private void validateDisplayOrder(int displayOrder) {
        if (displayOrder < 0 || displayOrder > 10_000) {
            throw new IllegalArgumentException("Field order must be between 0 and 10000.");
        }
    }

    @Transactional
    public void remove(long id) {
        if (!fields.existsById(id)) throw new IllegalArgumentException("That paper field no longer exists.");
        fields.deleteById(id);
    }

    @Transactional
    public void setActive(long id, boolean active) {
        PaperFormField field = fields.findById(id).orElseThrow(() -> new IllegalArgumentException("That paper field no longer exists."));
        if (active && !field.isActive() && fields.countByActiveTrue() >= MAX_ACTIVE_FIELDS) throw new IllegalArgumentException("A maximum of 30 active paper fields is allowed.");
        field.setActive(active);
    }
}
