package gov.ssm.auth.util;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/** Reads worksheets from a standard .xlsx workbook using only JDK ZIP/XML support. */
public final class ExcelWorkbookReader {
    private static final int MAX_UNCOMPRESSED_BYTES = 12 * 1024 * 1024;
    private static final int MAX_ROWS = 500;

    private ExcelWorkbookReader() {}

    public static List<Map<String, String>> read(byte[] workbook) {
        return readWorkbook(workbook).rows().stream().map(Row::values).toList();
    }

    public static Workbook readWorkbook(byte[] workbook) {
        return readWorkbook(workbook, null);
    }

    /** Reads the requested worksheet by its tab name, or the first sheet when no name is supplied. */
    public static Workbook readWorkbook(byte[] workbook, String requestedSheetName) {
        if (workbook == null || workbook.length == 0) throw new IllegalArgumentException("Choose an Excel workbook to import.");
        Map<String, byte[]> entries = unzip(workbook);
        List<String> sharedStrings = readSharedStrings(entries.get("xl/sharedStrings.xml"));
        String sheetPath = firstSheetPath(entries, requestedSheetName);
        byte[] sheet = entries.get(sheetPath);
        if (sheet == null) throw new IllegalArgumentException("The workbook does not contain a readable worksheet.");

        Document document = parseXml(sheet);
        NodeList rowNodes = document.getElementsByTagNameNS("*", "row");
        List<Map<Integer, String>> rows = new ArrayList<>();
        List<Integer> rowNumbers = new ArrayList<>();
        for (int i = 0; i < rowNodes.getLength(); i++) {
            Node rowNode = rowNodes.item(i);
            if (!(rowNode instanceof Element rowElement)) continue;
            Map<Integer, String> cells = new HashMap<>();
            NodeList cellNodes = rowElement.getElementsByTagNameNS("*", "c");
            int nextColumn = 0;
            for (int c = 0; c < cellNodes.getLength(); c++) {
                Node cellNode = cellNodes.item(c);
                if (!(cellNode instanceof Element cell)) continue;
                int column = columnIndex(cell.getAttribute("r"), nextColumn);
                nextColumn = column + 1;
                cells.put(column, cellValue(cell, sharedStrings));
            }
            rows.add(cells);
            String rowNumber = rowElement.getAttribute("r");
            try { rowNumbers.add(rowNumber.isBlank() ? i + 1 : Integer.parseInt(rowNumber)); }
            catch (NumberFormatException exception) { throw new IllegalArgumentException("The worksheet contains an invalid row number.", exception); }
        }

        int headerRowIndex = -1;
        Map<Integer, String> headerCells = Map.of();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).values().stream().anyMatch(value -> !value.isBlank())) {
                headerRowIndex = i;
                headerCells = rows.get(i);
                break;
            }
        }
        if (headerRowIndex < 0) throw new IllegalArgumentException("The worksheet is empty.");

        Map<Integer, String> headers = new java.util.TreeMap<>();
        for (Map.Entry<Integer, String> cell : headerCells.entrySet()) {
            String header = cell.getValue().trim();
            if (!header.isEmpty()) headers.put(cell.getKey(), header);
        }
        if (headers.isEmpty()) throw new IllegalArgumentException("The first non-empty row must contain column headers.");
        Map<String, String> normalizedHeaders = new HashMap<>();
        for (String header : headers.values()) {
            String normalized = header.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
            String existing = normalizedHeaders.putIfAbsent(normalized, header);
            if (existing != null) {
                throw new IllegalArgumentException("Duplicate Excel column heading: '" + header
                        + "' matches '" + existing + "'. Rename or remove the duplicate column.");
            }
        }

        List<Row> records = new ArrayList<>();
        for (int i = headerRowIndex + 1; i < rows.size(); i++) {
            Map<Integer, String> values = rows.get(i);
            LinkedHashMap<String, String> record = new LinkedHashMap<>();
            boolean hasData = false;
            for (Map.Entry<Integer, String> header : headers.entrySet()) {
                String value = values.getOrDefault(header.getKey(), "").trim();
                record.put(header.getValue(), value);
                hasData |= !value.isEmpty();
            }
            if (hasData) {
                records.add(new Row(rowNumbers.get(i), record));
                if (records.size() > MAX_ROWS) {
                    throw new IllegalArgumentException("Excel import is limited to 500 data rows per file.");
                }
            }
        }
        if (records.isEmpty()) throw new IllegalArgumentException("The worksheet has headers but no data rows.");
        return new Workbook(List.copyOf(headers.values()), rowNumbers.get(headerRowIndex), records);
    }

    public record Workbook(List<String> headers, int headerRowNumber, List<Row> rows) {}
    public record Row(int rowNumber, Map<String, String> values) {}

    private static Map<String, byte[]> unzip(byte[] workbook) {
        Map<String, byte[]> entries = new HashMap<>();
        int totalBytes = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(workbook), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            int count = 0;
            while ((entry = zip.getNextEntry()) != null) {
                if (++count > 1000) throw new IllegalArgumentException("The Excel workbook contains too many parts.");
                if (entry.isDirectory()) continue;
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                while ((read = zip.read(buffer)) != -1) {
                    totalBytes += read;
                    if (totalBytes > MAX_UNCOMPRESSED_BYTES) throw new IllegalArgumentException("The Excel workbook is too large to process.");
                    output.write(buffer, 0, read);
                }
                entries.put(entry.getName(), output.toByteArray());
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("This file is not a valid .xlsx workbook.", exception);
        }
        if (!entries.containsKey("[Content_Types].xml")) throw new IllegalArgumentException("Choose an .xlsx Excel workbook.");
        return entries;
    }

    private static List<String> readSharedStrings(byte[] data) {
        if (data == null) return List.of();
        Document document = parseXml(data);
        NodeList items = document.getElementsByTagNameNS("*", "si");
        List<String> strings = new ArrayList<>(items.getLength());
        for (int i = 0; i < items.getLength(); i++) strings.add(textContent(items.item(i), "t"));
        return strings;
    }

    private static String firstSheetPath(Map<String, byte[]> entries, String requestedSheetName) {
        byte[] workbookBytes = entries.get("xl/workbook.xml");
        if (workbookBytes == null) return "xl/worksheets/sheet1.xml";
        Document workbook = parseXml(workbookBytes);
        NodeList sheets = workbook.getElementsByTagNameNS("*", "sheet");
        if (sheets.getLength() == 0) return "xl/worksheets/sheet1.xml";
        Element selectedSheet = null;
        for (int i = 0; i < sheets.getLength(); i++) {
            Element candidate = (Element) sheets.item(i);
            if (requestedSheetName == null || requestedSheetName.isBlank()
                    || candidate.getAttribute("name").trim().equalsIgnoreCase(requestedSheetName.trim())) {
                selectedSheet = candidate;
                break;
            }
        }
        if (selectedSheet == null && sheets.getLength() == 1) selectedSheet = (Element) sheets.item(0);
        if (selectedSheet == null) {
            throw new IllegalArgumentException("The workbook does not contain a '" + requestedSheetName
                    + "' worksheet. Choose the correct Excel workbook or use the matching sheet tab.");
        }
        String relationshipId = selectedSheet.getAttributeNS("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id");
        byte[] relationshipBytes = entries.get("xl/_rels/workbook.xml.rels");
        if (relationshipBytes == null || relationshipId.isBlank()) return "xl/worksheets/sheet1.xml";
        NodeList relationships = parseXml(relationshipBytes).getElementsByTagNameNS("*", "Relationship");
        for (int i = 0; i < relationships.getLength(); i++) {
            Element relationship = (Element) relationships.item(i);
            if (relationshipId.equals(relationship.getAttribute("Id"))) {
                String target = relationship.getAttribute("Target").replace('\\', '/');
                String resolved = target.startsWith("/") ? target.substring(1) : Path.of("xl").resolve(target).normalize().toString().replace('\\', '/');
                if (!resolved.startsWith("xl/worksheets/") || resolved.contains("..")) throw new IllegalArgumentException("The selected worksheet path is invalid.");
                return resolved;
            }
        }
        return "xl/worksheets/sheet1.xml";
    }

    private static String cellValue(Element cell, List<String> sharedStrings) {
        String type = cell.getAttribute("t");
        if ("inlineStr".equals(type)) return textContent(cell, "t");
        String value = textContent(cell, "v");
        if ("s".equals(type)) {
            try { return sharedStrings.get(Integer.parseInt(value)); }
            catch (RuntimeException exception) { throw new IllegalArgumentException("The workbook contains an invalid shared string reference.", exception); }
        }
        return value;
    }

    private static String textContent(Node parent, String localName) {
        if (!(parent instanceof Element element)) return "";
        NodeList nodes = element.getElementsByTagNameNS("*", localName);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < nodes.getLength(); i++) text.append(nodes.item(i).getTextContent());
        return text.toString();
    }

    private static int columnIndex(String reference, int fallback) {
        int index = 0;
        int chars = 0;
        while (chars < reference.length() && Character.isLetter(reference.charAt(chars))) {
            index = index * 26 + Character.toUpperCase(reference.charAt(chars)) - 'A' + 1;
            chars++;
        }
        return chars == 0 ? fallback : index - 1;
    }

    private static Document parseXml(byte[] bytes) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            return factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
        } catch (Exception exception) {
            throw new IllegalArgumentException("The Excel workbook contains invalid worksheet data.", exception);
        }
    }
}
