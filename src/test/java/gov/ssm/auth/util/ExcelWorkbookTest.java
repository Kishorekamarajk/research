package gov.ssm.auth.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ExcelWorkbookTest {
    @Test
    void writerAndReaderRoundTripHeadersAndValuesWithXmlCharacters() {
        Map<String, String> row = new LinkedHashMap<>();
        row.put("Paper title", "AI & <Research>");
        row.put("User Email", "person@cdac.in");

        byte[] workbook = ExcelWorkbookWriter.create(List.of("Paper title", "User Email"), List.of(row));
        ExcelWorkbookReader.Workbook parsed = ExcelWorkbookReader.readWorkbook(workbook, "records");

        assertThat(parsed.headers()).containsExactly("Paper title", "User Email");
        assertThat(parsed.headerRowNumber()).isEqualTo(1);
        assertThat(parsed.rows()).singleElement().satisfies(data -> {
            assertThat(data.values()).containsEntry("Paper title", "AI & <Research>")
                    .containsEntry("User Email", "person@cdac.in");
        });
    }

    @Test
    void rejectsEmptyAndNonWorkbookBytes() {
        assertThatIllegalArgumentException().isThrownBy(() -> ExcelWorkbookReader.read(null))
                .withMessageContaining("Choose an Excel workbook");
        assertThatIllegalArgumentException().isThrownBy(() -> ExcelWorkbookReader.read(new byte[] {1, 2, 3}))
                .withMessageContaining(".xlsx Excel workbook");
    }

    @Test
    void rejectsDuplicateHeadersAfterNormalization() {
        byte[] workbook = ExcelWorkbookWriter.create(List.of("Paper title", "Paper-title"),
                List.of(Map.of("Paper title", "One", "Paper-title", "Two")));

        assertThatIllegalArgumentException().isThrownBy(() -> ExcelWorkbookReader.read(workbook))
                .withMessageContaining("Duplicate Excel column heading");
    }

    @Test
    void ignoresBlankRowsButRequiresAtLeastOneDataRow() {
        byte[] workbook = ExcelWorkbookWriter.create(List.of("User Email"), List.of(Map.of("User Email", " ")));

        assertThatIllegalArgumentException().isThrownBy(() -> ExcelWorkbookReader.read(workbook))
                .withMessageContaining("no data rows");
    }
}
