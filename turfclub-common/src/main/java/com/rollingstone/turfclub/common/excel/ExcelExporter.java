package com.rollingstone.turfclub.common.excel;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.config.TurfClubProperties;
import com.rollingstone.turfclub.common.security.ActorContext;

import jakarta.servlet.http.HttpServletResponse;

/**
 * Streams a styled .xlsx (SXSSF keeps only 200 rows in memory) straight to the HTTP response.
 * Row 1 is a title, row 2 the "exported by / at" line, row 4 the bold blue header with an
 * auto-filter, and the header row is frozen.
 */
@Component
public class ExcelExporter {

    private static final String CONTENT_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final byte[] BRIGHT_BLUE = {(byte) 0x3B, (byte) 0x5B, (byte) 0xFD};
    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm");

    private final TurfClubProperties properties;

    public ExcelExporter(TurfClubProperties properties) {
        this.properties = properties;
    }

    public <T> void export(HttpServletResponse response, String fileBaseName, String title,
                           List<ExcelColumn<T>> columns, Iterable<T> rows) throws IOException {
        String fileName = fileBaseName + "-" + LocalDateTime.now().format(FILE_STAMP) + ".xlsx";
        response.setContentType(CONTENT_TYPE);
        response.setHeader("Content-Disposition", "attachment; filename=\""
                + fileName + "\"; filename*=UTF-8''" + URLEncoder.encode(fileName, StandardCharsets.UTF_8));
        try (OutputStream out = response.getOutputStream()) {
            write(out, title, columns, rows);
        }
    }

    public <T> void write(OutputStream out, String title, List<ExcelColumn<T>> columns, Iterable<T> rows) throws IOException {
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(200)) {
            workbook.setCompressTempFiles(true);
            Styles styles = new Styles(workbook);
            SXSSFSheet sheet = workbook.createSheet(safeSheetName(title));

            Row titleRow = sheet.createRow(0);
            Cell titleCell = titleRow.createCell(0);
            titleCell.setCellValue(properties.getBrand() + " - " + title);
            titleCell.setCellStyle(styles.title);

            Row infoRow = sheet.createRow(1);
            infoRow.createCell(0).setCellValue("Exported by " + ActorContext.currentActor() + " at "
                    + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));

            int headerRowIndex = 3;
            Row header = sheet.createRow(headerRowIndex);
            for (int c = 0; c < columns.size(); c++) {
                Cell cell = header.createCell(c);
                cell.setCellValue(columns.get(c).header());
                cell.setCellStyle(styles.header);
                sheet.setColumnWidth(c, columns.get(c).widthChars() * 256);
            }

            int rowIndex = headerRowIndex + 1;
            int max = properties.getExportMaxRows();
            for (T item : rows) {
                if (rowIndex - headerRowIndex > max) {
                    Row truncated = sheet.createRow(rowIndex);
                    truncated.createCell(0).setCellValue("Export truncated at " + max + " rows - narrow the filter.");
                    break;
                }
                Row row = sheet.createRow(rowIndex++);
                for (int c = 0; c < columns.size(); c++) {
                    setValue(row.createCell(c), columns.get(c).extractor().apply(item), styles);
                }
            }

            int lastDataRow = Math.max(headerRowIndex, rowIndex - 1);
            if (!columns.isEmpty()) {
                sheet.setAutoFilter(new CellRangeAddress(headerRowIndex, lastDataRow, 0, columns.size() - 1));
            }
            sheet.createFreezePane(0, headerRowIndex + 1);
            workbook.write(out);
        }
    }

    private void setValue(Cell cell, Object value, Styles styles) {
        if (value == null) {
            cell.setBlank();
        } else if (value instanceof BigDecimal decimal) {
            cell.setCellValue(decimal.doubleValue());
            cell.setCellStyle(styles.money);
        } else if (value instanceof Number number) {
            cell.setCellValue(number.doubleValue());
            cell.setCellStyle(styles.integer);
        } else if (value instanceof LocalDateTime dateTime) {
            cell.setCellValue(dateTime);
            cell.setCellStyle(styles.dateTime);
        } else if (value instanceof LocalDate date) {
            cell.setCellValue(date);
            cell.setCellStyle(styles.date);
        } else if (value instanceof Boolean bool) {
            cell.setCellValue(bool ? "Yes" : "No");
        } else {
            String text = value.toString();
            cell.setCellValue(text.length() > 32000 ? text.substring(0, 32000) : text);
        }
    }

    private static String safeSheetName(String title) {
        String cleaned = title.replaceAll("[\\\\/?*\\[\\]:]", " ").trim();
        if (cleaned.isEmpty()) {
            cleaned = "Export";
        }
        return cleaned.length() > 31 ? cleaned.substring(0, 31) : cleaned;
    }

    private static final class Styles {
        final CellStyle title;
        final CellStyle header;
        final CellStyle money;
        final CellStyle integer;
        final CellStyle date;
        final CellStyle dateTime;

        Styles(SXSSFWorkbook workbook) {
            CreationHelper helper = workbook.getCreationHelper();

            Font titleFont = workbook.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 14);
            title = workbook.createCellStyle();
            title.setFont(titleFont);

            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());
            XSSFCellStyle headerStyle = (XSSFCellStyle) workbook.createCellStyle();
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(new XSSFColor(BRIGHT_BLUE, null));
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setAlignment(HorizontalAlignment.CENTER);
            headerStyle.setBorderBottom(BorderStyle.THIN);
            header = headerStyle;

            money = workbook.createCellStyle();
            money.setDataFormat(helper.createDataFormat().getFormat("#,##0.00"));
            integer = workbook.createCellStyle();
            integer.setDataFormat(helper.createDataFormat().getFormat("0"));
            date = workbook.createCellStyle();
            date.setDataFormat(helper.createDataFormat().getFormat("yyyy-mm-dd"));
            dateTime = workbook.createCellStyle();
            dateTime.setDataFormat(helper.createDataFormat().getFormat("yyyy-mm-dd hh:mm:ss"));
        }
    }
}
