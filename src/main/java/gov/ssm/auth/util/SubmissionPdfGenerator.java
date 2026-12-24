package gov.ssm.auth.util;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Builds a neatly aligned, bordered PDF receipt without an external PDF dependency. */
public final class SubmissionPdfGenerator {
    private static final int PAGE_WIDTH = 612;
    private static final int LEFT = 48;
    private static final int TABLE_WIDTH = 516;
    private static final int LABEL_WIDTH = 158;

    private SubmissionPdfGenerator() {}

    public static byte[] generateTabularReport(String userName, String userEmail, int paperCount, int patentCount,
            List<ReportRow> records) {
        int[] widths = {25, 42, 88, 80, 75, 60, 177};
        String[] headings = {"S.No", "Type", "Paper / patent title", "First author / inventor", "Other author", "Submitted date", "Submitted records"};
        List<TableSegment> segments = new ArrayList<>();
        for (ReportRow record : records) {
            List<List<String>> cells = List.of(
                    wrap(Integer.toString(record.serial()), 5), wrap(clean(record.type()), 9),
                    wrap(clean(record.title()), 22), wrap(clean(record.firstAuthor()), 18),
                    wrap(clean(record.otherAuthor()), 17), wrap(clean(record.submittedDate()), 14),
                    wrap(clean(record.details()), 45));
            int lineCount = cells.stream().mapToInt(List::size).max().orElse(1);
            int offset = 0;
            while (offset < lineCount) {
                int take = Math.min(65, lineCount - offset);
                List<List<String>> part = new ArrayList<>();
                for (int column = 0; column < cells.size(); column++) {
                    List<String> source = cells.get(column);
                    if (offset > 0 && column < cells.size() - 1) part.add(List.of());
                    else part.add(source.subList(Math.min(offset, source.size()), Math.min(offset + take, source.size())));
                }
                segments.add(new TableSegment(part, take));
                offset += take;
            }
        }
        List<List<TableSegment>> pages = new ArrayList<>();
        List<TableSegment> currentPage = new ArrayList<>();
        int usedHeight = 0;
        for (TableSegment segment : segments) {
            int height = segment.lines() * 8 + 8;
            if (usedHeight + height > 670 && !currentPage.isEmpty()) {
                pages.add(currentPage);
                currentPage = new ArrayList<>();
                usedHeight = 0;
            }
            currentPage.add(segment);
            usedHeight += height;
        }
        if (!currentPage.isEmpty() || pages.isEmpty()) pages.add(currentPage);

        List<String> streams = new ArrayList<>();
        for (int pageIndex = 0; pageIndex < pages.size(); pageIndex++) {
            StringBuilder stream = new StringBuilder();
            stream.append("0.12 0.32 0.54 rg 24 776 547 42 re f\n");
            text(stream, "F2", 12, 38, 801, "C-DAC | COMPLETE SUBMISSION RECORDS", "1 1 1 rg");
            text(stream, "F1", 7.5, 38, 786, clean(userName) + "  |  " + clean(userEmail)
                    + "  |  Papers: " + paperCount + "  |  Patents: " + patentCount, "0.88 0.94 0.99 rg");
            int x = 24;
            for (int column = 0; column < widths.length; column++) {
                stream.append("0.88 0.93 0.97 rg ").append(x).append(" 736 ").append(widths[column]).append(" 34 re f\n");
                stream.append("0.65 0.74 0.83 RG 0.65 w ").append(x).append(" 736 ").append(widths[column]).append(" 34 re S\n");
                List<String> headingLines = wrap(headings[column], Math.max(7, widths[column] / 4));
                int headingY = 754 + Math.max(0, (2 - headingLines.size()) * 7);
                for (String headingLine : headingLines) {
                    text(stream, "F2", 6.2, x + 4, headingY, headingLine, "0.15 0.27 0.39 rg");
                    headingY -= 8;
                }
                x += widths[column];
            }
            int y = 736;
            for (TableSegment segment : pages.get(pageIndex)) {
                int height = segment.lines() * 8 + 8;
                int xCell = 24;
                for (int column = 0; column < widths.length; column++) {
                    stream.append("1 1 1 rg ").append(xCell).append(' ').append(y - height).append(' ')
                            .append(widths[column]).append(' ').append(height).append(" re f\n");
                    stream.append("0.72 0.79 0.87 RG 0.55 w ").append(xCell).append(' ').append(y - height).append(' ')
                            .append(widths[column]).append(' ').append(height).append(" re S\n");
                    int textY = y - 11;
                    for (String line : segment.cells().get(column)) {
                        text(stream, "F1", 6.2, xCell + 4, textY, line, "0.15 0.20 0.27 rg");
                        textY -= 8;
                    }
                    xCell += widths[column];
                }
                y -= height;
            }
            stream.append("0.72 0.79 0.87 RG 0.5 w 24 38 m 571 38 l S\n");
            text(stream, "F1", 7, 24, 24, "C-DAC Research Management  |  Page " + (pageIndex + 1) + " of " + pages.size(), "0.40 0.48 0.56 rg");
            streams.add(stream.toString());
        }
        return buildPdf(streams, 595, 842);
    }

    public static byte[] generateYearRecords(int year, int paperCount, int patentCount, List<YearRecordRow> records, java.util.Set<String> selectedColumns) {
        List<String> columnIds = List.of("serial", "submitter", "count", "details", "firstAuthor", "otherAuthor").stream()
                .filter(selectedColumns::contains).toList();
        if (columnIds.isEmpty()) columnIds = List.of("serial", "submitter", "count", "details", "firstAuthor", "otherAuthor");
        Map<String, String> headingsById = Map.of("serial", "S.no", "submitter", "Submitted by", "count", "Count",
                "details", "Details", "firstAuthor", "First author", "otherAuthor", "Other author");
        Map<String, Integer> widthsById = Map.of("serial", 34, "submitter", 90, "count", 52,
                "details", 205, "firstAuthor", 78, "otherAuthor", 88);
        int availableWidth = 547;
        int selectedBaseWidth = columnIds.stream().mapToInt(widthsById::get).sum();
        int[] widths = new int[columnIds.size()];
        int assignedWidth = 0;
        for (int index = 0; index < columnIds.size(); index++) {
            widths[index] = index == columnIds.size() - 1 ? availableWidth - assignedWidth
                    : Math.max(28, widthsById.get(columnIds.get(index)) * availableWidth / selectedBaseWidth);
            assignedWidth += widths[index];
        }
        List<TableSegment> segments = new ArrayList<>();
        for (YearRecordRow record : records) {
            List<List<String>> cells = new ArrayList<>();
            for (int index = 0; index < columnIds.size(); index++) {
                int charsPerLine = Math.max(6, (widths[index] - 8) / 3);
                String column = columnIds.get(index);
                cells.add(switch (column) {
                    case "serial" -> wrap(Integer.toString(record.serial()), charsPerLine);
                    case "submitter" -> wrap(clean(record.name()), charsPerLine);
                    case "count" -> wrap(clean(record.count()), charsPerLine);
                    case "details" -> wrapPreservingLines(record.details().replace("|||", "\n\n"), charsPerLine);
                    case "firstAuthor" -> wrap(clean(record.firstAuthor()), charsPerLine);
                    case "otherAuthor" -> wrap(clean(record.otherAuthor()), charsPerLine);
                    default -> List.of("");
                });
            }
            int lineCount = cells.stream().mapToInt(List::size).max().orElse(1);
            for (int offset = 0; offset < lineCount; offset += 65) {
                List<List<String>> part = new ArrayList<>();
                for (List<String> cell : cells) part.add(cell.subList(Math.min(offset, cell.size()), Math.min(offset + 65, cell.size())));
                segments.add(new TableSegment(part, Math.min(65, lineCount - offset)));
            }
        }
        List<List<TableSegment>> pages = new ArrayList<>();
        List<TableSegment> page = new ArrayList<>(); int used = 0;
        for (TableSegment segment : segments) {
            int height = segment.lines() * 8 + 8;
            if (used + height > 670 && !page.isEmpty()) { pages.add(page); page = new ArrayList<>(); used = 0; }
            page.add(segment); used += height;
        }
        if (!page.isEmpty() || pages.isEmpty()) pages.add(page);
        List<String> streams = new ArrayList<>();
        for (int pageIndex = 0; pageIndex < pages.size(); pageIndex++) {
            StringBuilder stream = new StringBuilder();
            stream.append("0.12 0.32 0.54 rg 24 776 547 42 re f\n");
            text(stream, "F2", 12, 38, 801, "C-DAC | YEAR RECORDS" + (year > 0 ? " | " + year : " | ALL YEARS"), "1 1 1 rg");
            text(stream, "F1", 7.5, 38, 786, "Papers: " + paperCount + "  |  Patents: " + patentCount, "0.88 0.94 0.99 rg");
            int x = 24;
            for (int column = 0; column < widths.length; column++) {
                stream.append("0.88 0.93 0.97 rg ").append(x).append(" 736 ").append(widths[column]).append(" 34 re f\n");
                stream.append("0.65 0.74 0.83 RG 0.65 w ").append(x).append(" 736 ").append(widths[column]).append(" 34 re S\n");
                int headingY = 750;
                for (String line : wrap(headingsById.get(columnIds.get(column)), Math.max(5, widths[column] / 3))) { text(stream, "F2", 6.2, x + 3, headingY, line, "0.15 0.27 0.39 rg"); headingY -= 8; }
                x += widths[column];
            }
            int y = 736;
            for (TableSegment segment : pages.get(pageIndex)) {
                int height = segment.lines() * 8 + 8; int cellX = 24;
                for (int column = 0; column < widths.length; column++) {
                    stream.append("1 1 1 rg ").append(cellX).append(' ').append(y - height).append(' ').append(widths[column]).append(' ').append(height).append(" re f\n");
                    stream.append("0.72 0.79 0.87 RG 0.55 w ").append(cellX).append(' ').append(y - height).append(' ').append(widths[column]).append(' ').append(height).append(" re S\n");
                    int textY = y - 11;
                    for (String line : segment.cells().get(column)) { text(stream, "F1", 6.1, cellX + 3, textY, line, "0.15 0.20 0.27 rg"); textY -= 8; }
                    cellX += widths[column];
                }
                y -= height;
            }
            text(stream, "F1", 7, 24, 24, "C-DAC Research Management  |  Page " + (pageIndex + 1) + " of " + pages.size(), "0.40 0.48 0.56 rg");
            streams.add(stream.toString());
        }
        return buildPdf(streams, 595, 842);
    }

    private static byte[] buildPdf(List<String> streams, int pageWidth, int pageHeight) {
        int pageCount = streams.size();
        int firstPageObject = 5;
        int firstContentObject = firstPageObject + pageCount;
        List<String> objects = new ArrayList<>();
        objects.add("<< /Type /Catalog /Pages 2 0 R >>");
        StringBuilder kids = new StringBuilder();
        for (int page = 0; page < pageCount; page++) kids.append(firstPageObject + page).append(" 0 R ");
        objects.add("<< /Type /Pages /Kids [" + kids + "] /Count " + pageCount + " >>");
        objects.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>");
        objects.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>");
        for (int page = 0; page < pageCount; page++)
            objects.add("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + pageWidth + " " + pageHeight
                    + "] /Rotate 0 /Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents " + (firstContentObject + page) + " 0 R >>");
        for (String stream : streams)
            objects.add("<< /Length " + stream.getBytes(StandardCharsets.US_ASCII).length + " >>\nstream\n" + stream + "\nendstream");
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        write(pdf, "%PDF-1.4\n");
        List<Integer> offsets = new ArrayList<>();
        offsets.add(0);
        for (int index = 0; index < objects.size(); index++) {
            offsets.add(pdf.size());
            write(pdf, (index + 1) + " 0 obj\n" + objects.get(index) + "\nendobj\n");
        }
        int xref = pdf.size();
        write(pdf, "xref\n0 " + (objects.size() + 1) + "\n0000000000 65535 f \n");
        for (int index = 1; index < offsets.size(); index++) write(pdf, String.format(java.util.Locale.ROOT, "%010d 00000 n \n", offsets.get(index)));
        write(pdf, "trailer\n<< /Size " + (objects.size() + 1) + " /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF");
        return pdf.toByteArray();
    }

    public static byte[] generate(String title, String type, String submittedBy, String submittedDate,
            Map<String, String> fields) {
        List<Row> rows = new ArrayList<>();
        rows.add(new Row("Submission title", clean(title)));
        rows.add(new Row("Submitted by", clean(submittedBy)));
        rows.add(new Row("Submitted on", clean(submittedDate)));
        fields.forEach((name, value) -> {
            if (value != null && !value.isBlank() && !name.equalsIgnoreCase("title"))
                rows.add(new Row(clean(name), clean(value)));
        });

        List<List<Row>> pages = paginate(rows);
        int pageCount = pages.size();
        int firstPageObject = 5;
        int firstContentObject = firstPageObject + pageCount;
        List<String> objects = new ArrayList<>();
        objects.add("<< /Type /Catalog /Pages 2 0 R >>");
        StringBuilder kids = new StringBuilder();
        for (int page = 0; page < pageCount; page++) kids.append(firstPageObject + page).append(" 0 R ");
        objects.add("<< /Type /Pages /Kids [" + kids + "] /Count " + pageCount + " >>");
        objects.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>");
        objects.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>");
        for (int page = 0; page < pageCount; page++) {
            objects.add("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + PAGE_WIDTH
                    + " 792] /Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents "
                    + (firstContentObject + page) + " 0 R >>");
        }
        for (int page = 0; page < pageCount; page++) {
            String stream = renderPage(pages.get(page), title, type, page + 1, pageCount);
            objects.add("<< /Length " + stream.getBytes(StandardCharsets.US_ASCII).length
                    + " >>\nstream\n" + stream + "\nendstream");
        }

        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        write(pdf, "%PDF-1.4\n");
        List<Integer> offsets = new ArrayList<>();
        offsets.add(0);
        for (int index = 0; index < objects.size(); index++) {
            offsets.add(pdf.size());
            write(pdf, (index + 1) + " 0 obj\n" + objects.get(index) + "\nendobj\n");
        }
        int xref = pdf.size();
        write(pdf, "xref\n0 " + (objects.size() + 1) + "\n0000000000 65535 f \n");
        for (int index = 1; index < offsets.size(); index++)
            write(pdf, String.format(java.util.Locale.ROOT, "%010d 00000 n \n", offsets.get(index)));
        write(pdf, "trailer\n<< /Size " + (objects.size() + 1) + " /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF");
        return pdf.toByteArray();
    }

    private static List<List<Row>> paginate(List<Row> rows) {
        List<List<Row>> pages = new ArrayList<>();
        List<Row> page = new ArrayList<>();
        int used = 0;
        for (Row row : rows) {
            int valueLines = Math.max(1, (int) Math.ceil(row.value().length() / 56.0));
            int labelLines = Math.max(1, (int) Math.ceil(row.label().length() / 24.0));
            int height = Math.max(28, Math.max(valueLines, labelLines) * 13 + 12);
            if (used + height > 575 && !page.isEmpty()) {
                pages.add(page);
                page = new ArrayList<>();
                used = 0;
            }
            page.add(row);
            used += height;
        }
        if (!page.isEmpty()) pages.add(page);
        if (pages.isEmpty()) pages.add(List.of());
        return pages;
    }

    private static String renderPage(List<Row> rows, String title, String type, int pageNumber, int pageCount) {
        StringBuilder out = new StringBuilder();
        // Brand header and title band.
        out.append("0.12 0.32 0.54 rg ").append(LEFT).append(" 704 ").append(TABLE_WIDTH).append(" 54 re f\n");
        text(out, "F2", 13, LEFT + 18, 735, "C-DAC  |  SENIOR RESEARCH ACTIVITY PORTAL", "1 1 1 rg");
        text(out, "F1", 10, LEFT + 18, 716, clean(type) + " SUBMISSION RECORD", "0.87 0.93 0.99 rg");
        text(out, "F2", 14, LEFT, 675, clean(title), "0.12 0.22 0.34 rg");
        text(out, "F1", 9, LEFT, 656, "Submission details", "0.35 0.43 0.52 rg");

        int y = 632;
        for (Row row : rows) {
            List<String> wrapped = wrap(row.value(), 56);
            List<String> wrappedLabel = wrap(row.label(), 24);
            int height = Math.max(28, Math.max(wrapped.size(), wrappedLabel.size()) * 13 + 12);
            y -= height;
            out.append("0.78 0.84 0.90 RG 0.7 w ").append(LEFT).append(' ').append(y).append(' ')
                    .append(TABLE_WIDTH).append(' ').append(height).append(" re S\n");
            out.append("0.91 0.95 0.98 rg ").append(LEFT).append(' ').append(y).append(' ')
                    .append(LABEL_WIDTH).append(' ').append(height).append(" re f\n");
            out.append("0.78 0.84 0.90 RG ").append(LEFT + LABEL_WIDTH).append(' ').append(y).append(" m ")
                    .append(LEFT + LABEL_WIDTH).append(' ').append(y + height).append(" l S\n");
            int labelY = y + height - 18;
            for (String line : wrappedLabel) {
                text(out, "F2", 8.5, LEFT + 9, labelY, line, "0.20 0.30 0.40 rg");
                labelY -= 13;
            }
            int valueY = y + height - 18;
            for (String line : wrapped) {
                text(out, "F1", 9, LEFT + LABEL_WIDTH + 10, valueY, line, "0.16 0.22 0.29 rg");
                valueY -= 13;
            }
        }
        out.append("0.78 0.84 0.90 RG 0.6 w ").append(LEFT).append(" 38 m ").append(LEFT + TABLE_WIDTH).append(" 38 l S\n");
        text(out, "F1", 8, LEFT, 24, "C-DAC Research Management  |  Page " + pageNumber + " of " + pageCount, "0.42 0.49 0.57 rg");
        return out.toString();
    }

    private static List<String> wrap(String value, int maxLength) {
        List<String> lines = new ArrayList<>();
        String remaining = value == null ? "" : value;
        while (remaining.length() > maxLength) {
            int split = remaining.lastIndexOf(' ', maxLength);
            if (split < maxLength / 2) split = maxLength;
            lines.add(remaining.substring(0, split).trim());
            remaining = remaining.substring(split).trim();
        }
        lines.add(remaining);
        return lines;
    }

    private static List<String> wrapPreservingLines(String value, int maxLength) {
        List<String> lines = new ArrayList<>();
        String source = value == null ? "" : value;
        for (String line : source.split("\\R", -1)) lines.addAll(wrap(clean(line), maxLength));
        return lines;
    }

    private static void text(StringBuilder out, String font, double size, int x, int y, String value, String color) {
        out.append(color).append(" BT /").append(font).append(' ').append(size).append(" Tf ")
                .append(x).append(' ').append(y).append(" Td (").append(pdfEscape(value)).append(") Tj ET\n");
    }

    private static String clean(String value) {
        if (value == null) return "";
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKD).replaceAll("\\p{M}+", "");
        return normalized.replaceAll("[^\\x20-\\x7E]", "?").replaceAll("\\s+", " ").trim();
    }

    private static String pdfEscape(String value) { return value.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)"); }
    private static void write(ByteArrayOutputStream output, String value) { output.writeBytes(value.getBytes(StandardCharsets.US_ASCII)); }
    private record Row(String label, String value) {}
    public record ReportRow(int serial, String type, String title, String firstAuthor, String otherAuthor,
            String submittedDate, String details) {}
    public record YearRecordRow(int serial, String name, String count, String details, String firstAuthor, String otherAuthor) {}
    private record TableSegment(List<List<String>> cells, int lines) {}
}
