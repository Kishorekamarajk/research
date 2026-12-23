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
}
