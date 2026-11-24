package com.ruoyi.business.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.exception.ServiceException;

/**
 * 拓展班成员 Excel 读取器。
 *
 * <p>模板由前端生成，后端只认“姓名、入学年份、班级”三类列，并保留常用别名。
 * 读取阶段只做文件级限制和单元格格式校验，不猜姓名，也不在本地生成模板。</p>
 */
@Component
public class ExtensionMemberWorkbookReader {
    public static final long MAX_FILE_BYTES = 2L * 1024 * 1024;
    public static final int MAX_ROWS = 500;
    private static final int MAX_PHYSICAL_ROWS = 5000;
    private static final int HEADER_SCAN_ROWS = 10;
    private static final Map<String,String> HEADERS = new HashMap<>();

    static {
        for (String name : new String[]{"姓名","学生姓名","真实姓名","学生","名字"}) HEADERS.put(name, "name");
        for (String year : new String[]{"入学年份","实际入学年份","年级","入学年"}) HEADERS.put(year, "entryYear");
        for (String code : new String[]{"班级","班级编号","班级号","班号","行政班"}) HEADERS.put(code, "classCode");
    }

    public Result read(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new ServiceException("请选择要导入的Excel文件");
        String filename = file.getOriginalFilename();
        String lower = filename == null ? "" : filename.trim().toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".xlsx") && !lower.endsWith(".xls")) {
            throw new ServiceException("仅支持 .xlsx 或 .xls 格式的Excel文件");
        }
        if (file.getSize() > MAX_FILE_BYTES) throw new ServiceException("Excel文件不能超过2MB");
        byte[] data;
        try {
            data = file.getBytes();
        } catch (IOException ex) {
            throw new ServiceException("Excel文件读取失败，请重试");
        }
        if (data.length == 0) throw new ServiceException("Excel文件为空，请重新选择");
        if (data.length > MAX_FILE_BYTES) throw new ServiceException("Excel文件不能超过2MB");

        Result result = new Result();
        try (Workbook book = WorkbookFactory.create(new ByteArrayInputStream(data))) {
            DataFormatter formatter = new DataFormatter(Locale.CHINA);
            for (int sheetNo = 0; sheetNo < book.getNumberOfSheets(); sheetNo++) {
                if (book.isSheetHidden(sheetNo) || book.isSheetVeryHidden(sheetNo)) continue;
                Sheet sheet = book.getSheetAt(sheetNo);
                Header header = findHeader(sheet, formatter);
                if (header == null) continue;
                result.sheetName = sheet.getSheetName();
                parseSheet(sheet, header, formatter, result);
                return result;
            }
            throw new ServiceException("未找到表头，请使用包含「姓名」「入学年份」「班级」的模板");
        } catch (ServiceException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ServiceException("Excel无法读取，请取消加密或另存为 .xlsx 后重试");
        }
    }

    private Header findHeader(Sheet sheet, DataFormatter formatter) {
        int last = Math.min(sheet.getLastRowNum(), HEADER_SCAN_ROWS - 1);
        for (int rowNo = 0; rowNo <= last; rowNo++) {
            Row row = sheet.getRow(rowNo);
            if (row == null) continue;
            Map<String,Integer> columns = new HashMap<>();
            String duplicate = null;
            for (Cell cell : row) {
                String label = headerText(cell, formatter);
                String field = HEADERS.get(label);
                if (field == null) continue;
                if (columns.containsKey(field)) duplicate = label;
                else columns.put(field, cell.getColumnIndex());
            }
            if (columns.containsKey("name") && columns.containsKey("entryYear") && columns.containsKey("classCode")) {
                if (duplicate != null) throw new ServiceException("表头存在重复列：" + duplicate + "，请只保留一列");
                Header header = new Header();
                header.rowNo = rowNo;
                header.nameColumn = columns.get("name");
                header.entryYearColumn = columns.get("entryYear");
                header.classCodeColumn = columns.get("classCode");
                return header;
            }
        }
        return null;
    }

    private void parseSheet(Sheet sheet, Header header, DataFormatter formatter, Result result) {
        int dataRows = 0;
        int physicalRows = 0;
        for (Row row : sheet) {
            if (row.getRowNum() <= header.rowNo) continue;
            // 空白格式行不带业务数据，但数量异常时仍应拒绝，避免伪装成小文件的大表。
            if (++physicalRows > MAX_PHYSICAL_ROWS) {
                throw new ServiceException("表格空白格式行过多，请另存为精简文件后重试");
            }
            CellValue name = readCell(row.getCell(header.nameColumn), formatter);
            CellValue entryYear = readCell(row.getCell(header.entryYearColumn), formatter);
            CellValue classCode = readCell(row.getCell(header.classCodeColumn), formatter);
            String issue = null;
            if (name.invalid || entryYear.invalid || classCode.invalid) {
                issue = "姓名、入学年份或班级列含有公式/错误值，请改为纯文本";
            }
            if (issue == null && name.value.isEmpty() && entryYear.value.isEmpty() && classCode.value.isEmpty()) continue;
            if (++dataRows > MAX_ROWS) throw new ServiceException("单次最多导入" + MAX_ROWS + "行学生数据，请分批导入");
            RowValue value = new RowValue();
            value.sourceRow = row.getRowNum() + 1;
            value.name = name.value;
            value.entryYear = entryYear.value;
            value.classCode = classCode.value;
            value.issue = issue;
            result.rows.add(value);
        }
        if (result.rows.isEmpty()) {
            throw new ServiceException("未找到可导入的学生数据，请填写姓名、入学年份和班级");
        }
    }

    private CellValue readCell(Cell cell, DataFormatter formatter) {
        CellValue value = new CellValue();
        if (cell == null) return value;
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA || type == CellType.ERROR) {
            value.invalid = true;
            return value;
        }
        value.value = clean(formatter.formatCellValue(cell));
        return value;
    }

    private String headerText(Cell cell, DataFormatter formatter) {
        if (cell == null || cell.getCellType() == CellType.FORMULA || cell.getCellType() == CellType.ERROR) return "";
        return clean(formatter.formatCellValue(cell)).replaceAll("[\\s\\u3000]+", "");
    }

    private static String clean(String value) {
        if (value == null) return "";
        return value.replace('\u00A0', ' ').replace('\u3000', ' ').replace("\uFEFF", "").trim();
    }

    private static final class Header {
        private int rowNo;
        private int nameColumn;
        private int entryYearColumn;
        private int classCodeColumn;
    }

    private static final class CellValue {
        private String value = "";
        private boolean invalid;
    }

    public static class Result {
        private String sheetName;
        private final List<RowValue> rows = new ArrayList<>();

        public String getSheetName() { return sheetName; }
        public List<RowValue> getRows() { return rows; }
    }

    public static class RowValue {
        private int sourceRow;
        private String name = "";
        private String entryYear = "";
        private String classCode = "";
        private String issue;

        public int getSourceRow() { return sourceRow; }
        public String getName() { return name; }
        public String getEntryYear() { return entryYear; }
        public String getClassCode() { return classCode; }
        public String getIssue() { return issue; }
    }
}
