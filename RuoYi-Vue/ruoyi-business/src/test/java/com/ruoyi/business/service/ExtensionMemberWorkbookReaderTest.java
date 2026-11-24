package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import com.ruoyi.common.exception.ServiceException;

/** 成员导入只接受前端生成的三列表格，并在读取阶段限制文件大小、行数和异常格式。 */
class ExtensionMemberWorkbookReaderTest {
    private final ExtensionMemberWorkbookReader reader = new ExtensionMemberWorkbookReader();

    @Test void readsNameEntryYearAndClassInAnyColumnOrder() throws Exception {
        ExtensionMemberWorkbookReader.Result result = read("成员.xlsx", workbook(
                new String[]{"班级","姓名","入学年份"},
                new String[]{"1","张三","2025"},
                new String[]{"2","李四","2024"}));
        assertEquals("成员", result.getSheetName());
        assertEquals(2, result.getRows().size());
        assertEquals("张三", result.getRows().get(0).getName());
        assertEquals("2025", result.getRows().get(0).getEntryYear());
        assertEquals("1", result.getRows().get(0).getClassCode());
        assertEquals(2, result.getRows().get(0).getSourceRow());
    }

    @Test void supportsHeaderAliasesAndSkipsBlankRows() throws Exception {
        ExtensionMemberWorkbookReader.Result result = read("成员.xlsx", workbook(
                new String[]{"学生姓名","年级","班号"},
                new String[]{"王五","2025","03"},
                new String[]{"","",""},
                new String[]{"赵六","2024","04"}));
        assertEquals(2, result.getRows().size());
        assertEquals("03", result.getRows().get(0).getClassCode());
        assertEquals("赵六", result.getRows().get(1).getName());
    }

    @Test void rejectsMissingHeader() throws Exception {
        ServiceException ex = assertThrows(ServiceException.class, () -> read("成员.xlsx", workbook(
                new String[]{"学号","姓名"}, new String[]{"01","张三"})));
        assertTrue(ex.getMessage().contains("表头"));
    }

    @Test void rejectsDuplicateHeaderColumns() throws Exception {
        ServiceException ex = assertThrows(ServiceException.class, () -> read("成员.xlsx", workbook(
                new String[]{"姓名","入学年份","班级","班级"},
                new String[]{"张三","2025","1","1"})));
        assertTrue(ex.getMessage().contains("重复列"));
    }

    @Test void rejectsNonExcelExtension() {
        MockMultipartFile file = new MockMultipartFile("file", "members.csv", "text/csv", new byte[]{1,2,3});
        ServiceException ex = assertThrows(ServiceException.class, () -> reader.read(file));
        assertTrue(ex.getMessage().contains(".xlsx"));
    }

    @Test void rejectsFileLargerThanTwoMegabytes() {
        byte[] bytes = new byte[(int) ExtensionMemberWorkbookReader.MAX_FILE_BYTES + 1];
        MockMultipartFile file = new MockMultipartFile("file", "members.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes);
        ServiceException ex = assertThrows(ServiceException.class, () -> reader.read(file));
        assertTrue(ex.getMessage().contains("2MB"));
    }

    @Test void rejectsMoreThanFiveHundredDataRows() throws Exception {
        String[][] rows = new String[ExtensionMemberWorkbookReader.MAX_ROWS + 1][];
        for (int i = 0; i < rows.length; i++) rows[i] = new String[]{"学生" + i, "2025", "1"};
        byte[] bytes = workbook(new String[]{"姓名","入学年份","班级"}, rows);
        ServiceException ex = assertThrows(ServiceException.class, () -> read("成员.xlsx", bytes));
        assertTrue(ex.getMessage().contains("500行"));
    }

    @Test void reportsFormulaCellsInsteadOfGuessingTheirValue() throws Exception {
        byte[] bytes;
        try (XSSFWorkbook book = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = book.createSheet("成员");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("姓名");
            header.createCell(1).setCellValue("入学年份");
            header.createCell(2).setCellValue("班级");
            Row row = sheet.createRow(1);
            row.createCell(0).setCellFormula("\"张\"&\"三\"");
            row.createCell(1).setCellValue("2025");
            row.createCell(2).setCellValue("1");
            book.write(out);
            bytes = out.toByteArray();
        }
        ExtensionMemberWorkbookReader.Result result = read("成员.xlsx", bytes);
        assertEquals(1, result.getRows().size());
        assertNotNull(result.getRows().get(0).getIssue());
        assertTrue(result.getRows().get(0).getIssue().contains("公式"));
    }

    @Test void rejectsWorkbookWithoutDataRows() throws Exception {
        ServiceException ex = assertThrows(ServiceException.class, () -> read("成员.xlsx", workbook(
                new String[]{"姓名","入学年份","班级"})));
        assertTrue(ex.getMessage().contains("可导入"));
    }

    private ExtensionMemberWorkbookReader.Result read(String filename, byte[] bytes) {
        MockMultipartFile file = new MockMultipartFile("file", filename,
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes);
        return reader.read(file);
    }

    private byte[] workbook(String[] headers, String[]... rows) throws IOException {
        try (XSSFWorkbook book = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = book.createSheet("成员");
            Row header = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) header.createCell(i).setCellValue(headers[i]);
            for (int r = 0; r < rows.length; r++) {
                Row row = sheet.createRow(r + 1);
                for (int c = 0; c < rows[r].length; c++) row.createCell(c).setCellValue(rows[r][c]);
            }
            book.write(out);
            return out.toByteArray();
        }
    }
}
