package gov.ssm.auth.dto;

import java.util.List;

public record AdminImportSummary(int totalRows, int linkedToRegisteredUsers,
        int pendingUserRegistration, int importedWithoutSubmitterEmail, SkippedRows skippedRows) {
    public record SkippedRows(int count, List<SkippedRow> details) {}
    public record SkippedRow(int rowNumber, String reason) {}
}
