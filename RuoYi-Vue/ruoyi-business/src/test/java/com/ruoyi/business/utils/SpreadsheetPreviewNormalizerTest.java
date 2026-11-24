package com.ruoyi.business.utils;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.hssf.usermodel.HSSFSheet;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class SpreadsheetPreviewNormalizerTest
{
    @TempDir
    Path directory;

    @Test
    void fitsEveryXlsxSheetWithoutChangingOriginal()
            throws Exception
    {
        try (Workbook workbook = new XSSFWorkbook())
        {
            checkWorkbook("sample.xlsx", workbook);
        }
    }

    @Test
    void fitsLegacyXls()
            throws Exception
    {
        try (Workbook workbook = new HSSFWorkbook())
        {
            checkWorkbook("sample.xls", workbook);
        }
    }

    @Test
    void fallsBackToOriginalWhenWorkbookCannotBePrepared() throws Exception
    {
        Path invalid = Files.createFile(directory.resolve("invalid.xlsx"));
        try (SpreadsheetPreviewNormalizer prepared = SpreadsheetPreviewNormalizer.prepare(invalid.toFile()))
        {
            assertEquals(invalid.toFile(), prepared.getFile());
        }
        assertTrue(Files.exists(invalid));
    }

    private void checkWorkbook(String filename, Workbook workbook) throws Exception
    {
        Path source = directory.resolve(filename);
        Sheet visible = workbook.createSheet("数据");
        visible.createRow(0).createCell(12).setCellValue("最右列");
        visible.createRow(80).createCell(0).setCellValue("最末行");
        visible.setColumnBreak(4);
        visible.getPrintSetup().setLandscape(true);
        workbook.setPrintArea(0, 0, 12, 0, 80);
        workbook.createSheet("补充数据");
        workbook.createSheet("隐藏数据");
        workbook.setSheetHidden(2, true);
        try (OutputStream output = Files.newOutputStream(source))
        {
            workbook.write(output);
        }
        byte[] original = Files.readAllBytes(source);

        File target;
        try (SpreadsheetPreviewNormalizer prepared = SpreadsheetPreviewNormalizer.prepare(source.toFile()))
        {
            target = prepared.getFile();
            assertNotEquals(source.toFile(), target);
            assertEquals(filename, target.getName());
            try (InputStream input = Files.newInputStream(target.toPath());
                 Workbook copy = WorkbookFactory.create(input))
            {
                assertEquals(3, copy.getNumberOfSheets());
                assertTrue(copy.isSheetHidden(2));
                assertEquals(workbook.getPrintArea(0), copy.getPrintArea(0));
                Sheet sheet = copy.getSheetAt(0);
                assertEquals("最右列", sheet.getRow(0).getCell(12).getStringCellValue());
                assertEquals("最末行", sheet.getRow(80).getCell(0).getStringCellValue());
                assertTrue(sheet.getPrintSetup().getLandscape());
                assertEquals(0, sheet.getColumnBreaks().length);
                for (Sheet item : copy)
                {
                    assertTrue(item.getFitToPage());
                    if (item instanceof HSSFSheet) assertTrue(item.getAutobreaks());
                    assertEquals(1, item.getPrintSetup().getFitWidth());
                    assertEquals(0, item.getPrintSetup().getFitHeight());
                }
            }
        }
        assertFalse(target.exists());
        assertArrayEquals(original, Files.readAllBytes(source));
    }
}
