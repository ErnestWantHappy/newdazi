package com.ruoyi.business.utils;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.apache.poi.hssf.usermodel.HSSFSheet;
import org.apache.poi.ss.usermodel.PrintSetup;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 在转换副本中限制 Excel 的横向页数，避免把宽图表拆成两列页。 */
final class SpreadsheetPreviewNormalizer implements AutoCloseable
{
    private static final Logger log = LoggerFactory.getLogger(SpreadsheetPreviewNormalizer.class);
    private final File file;
    private final Path directory;

    private SpreadsheetPreviewNormalizer(File file, Path directory)
    {
        this.file = file;
        this.directory = directory;
    }

    static boolean supports(File source)
    {
        String name = source.getName().toLowerCase(Locale.ROOT);
        return name.endsWith(".xls") || name.endsWith(".xlsx");
    }

    static SpreadsheetPreviewNormalizer prepare(File source)
    {
        if (!supports(source)) return new SpreadsheetPreviewNormalizer(source, null);
        Path directory = null;
        try
        {
            directory = Files.createTempDirectory("newdazi-excel-preview-");
            File target = directory.resolve(source.getName()).toFile();
            try (InputStream input = Files.newInputStream(source.toPath());
                 Workbook workbook = WorkbookFactory.create(input))
            {
                for (Sheet sheet : workbook)
                {
                    sheet.setFitToPage(true);
                    // POI 4.1.2 的 XLS 工作表标志字节顺序与 Calc 读取顺序不同，需同时开启自动分页。
                    if (sheet instanceof HSSFSheet) sheet.setAutobreaks(true);
                    PrintSetup setup = sheet.getPrintSetup();
                    setup.setFitWidth((short) 1);
                    // 高度为 0 表示不限页数，让长表沿纵向自然分页。
                    setup.setFitHeight((short) 0);
                    for (int column : sheet.getColumnBreaks()) sheet.removeColumnBreak(column);
                }
                try (OutputStream output = Files.newOutputStream(target.toPath()))
                {
                    workbook.write(output);
                }
            }
            return new SpreadsheetPreviewNormalizer(target, directory);
        }
        catch (Exception e)
        {
            if (directory != null)
            {
                new SpreadsheetPreviewNormalizer(directory.resolve(source.getName()).toFile(), directory).close();
            }
            // 保留对可被 LibreOffice 直接打开的特殊工作簿的预览能力。
            log.warn("【Excel预览】分页设置调整失败，使用原工作簿转换: {}", e.getClass().getSimpleName());
            return new SpreadsheetPreviewNormalizer(source, null);
        }
    }

    File getFile()
    {
        return file;
    }

    @Override
    public void close()
    {
        if (directory == null) return;
        try
        {
            Files.deleteIfExists(file.toPath());
            Files.deleteIfExists(directory);
        }
        catch (Exception e)
        {
            log.warn("【Excel预览】临时副本清理失败: {}", e.getClass().getSimpleName());
        }
    }
}
