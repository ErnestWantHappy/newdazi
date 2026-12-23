package com.ruoyi.business.service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.business.domain.QuestionMedia;
import com.ruoyi.business.utils.QuestionMediaCodec;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.file.FileUtils;

/** 分题型 Sheet 模板与导出：文字、情境、时长与图片专用列各自独立，兼容导出再导入闭环。 */
@Component
public class QuestionWorkbookWriter {
    private static final int CHOICE_CONTEXT_IMAGE_START = 8;
    private static final int CHOICE_STEM_IMAGE_START = 10;
    private static final int CHOICE_OPTION_IMAGE_START = 13;
    private static final String[] CHOICE_HEADERS = {
        "情境组号(同表分组用)", "情境材料",
        "题目内容", "选项A", "选项B", "选项C", "选项D", "标准答案",
        "情境图片1", "情境图片2",
        "题干图片1", "题干图片2", "题干图片3",
        "选项A图片", "选项B图片", "选项C图片", "选项D图片",
        "第几课", "年级", "学期", "题目解析", "是否公开"
    };

    private static final int JUDGMENT_IMAGE_START = 2;
    private static final String[] JUDGMENT_HEADERS = {
        "题目内容", "标准答案", "图片1", "图片2", "第几课", "年级", "学期", "题目解析", "是否公开"
    };

    private static final String[] TYPING_HEADERS = {
        "题目内容", "打字时长(分钟,留空自动算)", "第几课", "年级", "学期", "是否公开"
    };

    private static final String[] GRADE_OPTIONS = {
        "一年级", "二年级", "三年级", "四年级", "五年级", "六年级", "七年级", "八年级", "九年级"
    };
    private static final String[] SEMESTER_OPTIONS = {"上册", "下册"};
    private static final String[] PUBLIC_OPTIONS = {"是", "否"};

    @Autowired private QuestionImageService images;

    /** 下载模板：按选择、判断、打字分三个工作表，第4个工作表为填写说明。 */
    public void template(HttpServletResponse response) throws IOException {
        try (XSSFWorkbook book = new XSSFWorkbook()) {
            CellStyle head = headerStyle(book);
            CellStyle body = bodyStyle(book);

            Sheet choiceSheet = createChoiceSheet(book, head);
            String[][] choiceExamples = {
                {"", "", "【示例，普通单选，请修改或删除】下列哪个城市是中国的首都？", "北京", "上海", "广州", "深圳", "A", "", "", "", "", "", "", "", "", "", "1", "六年级", "上册", "北京是中华人民共和国的首都。", "是"},
                {"S1", "【示例，情境第1题】小明在机房搭建了智能大棚温湿度监测系统，传感器每隔5秒采集一次环境数据。", "该系统采集数据的核心硬件是（ ）。", "传感器", "打印机", "投影仪", "音箱", "A", "", "", "", "", "", "", "", "", "", "2", "六年级", "上册", "同组第1题填写情境材料，第2题组号同填S1即可。", "是"},
                {"S1", "", "【示例，情境第2题】若要让系统在温度过高时自动开启风扇，这属于信息系统的（ ）环节。", "控制与执行", "数据存储", "外观美化", "文件备份", "A", "", "", "", "", "", "", "", "", "", "2", "六年级", "上册", "同一组号S1会自动绑定到同一情境。", "是"}
            };
            writeExampleRows(choiceSheet, body, choiceExamples, 110);
            addCommonDropdowns(choiceSheet, 1, 200, 18, 19, 21);
            addDropdown(choiceSheet, 1, 200, 7, new String[]{"A", "B", "C", "D"});

            Sheet judgmentSheet = createJudgmentSheet(book, head);
            String[][] judgmentExamples = {
                {"【示例，请修改或删除】计算机病毒可以通过网络传播。", "对", "", "", "1", "五年级", "上册", "病毒常通过网络下载、U盘等方式传播。", "是"},
                {"【示例，含图可选】所有信息科技设备都不需要供电即可工作。", "错", "", "", "2", "五年级", "上册", "如有配图，请放到图片1、图片2列。", "是"}
            };
            writeExampleRows(judgmentSheet, body, judgmentExamples, 100);
            addCommonDropdowns(judgmentSheet, 1, 200, 5, 6, 8);
            addDropdown(judgmentSheet, 1, 200, 1, new String[]{"对", "错"});

            Sheet typingSheet = createTypingSheet(book, head);
            String[][] typingExamples = {
                {"【示例，时长留空自动算】春眠不觉晓，处处闻啼鸟。夜来风雨声，花落知多少。", "", "1", "四年级", "上册", "是"},
                {"【示例，自定义时长3分钟】Practice makes perfect. Keep typing every day.", "3", "2", "四年级", "下册", "是"}
            };
            writeExampleRows(typingSheet, body, typingExamples, 80);
            addCommonDropdowns(typingSheet, 1, 200, 3, 4, 5);

            writeGuideSheet(book, body);

            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            FileUtils.setAttachmentResponseHeader(response, "题库导入模板.xlsx");
            book.write(response.getOutputStream());
        }
    }

    public void export(HttpServletResponse response, List<BizQuestion> questions) throws IOException {
        List<BizQuestion> choices = new ArrayList<>();
        List<BizQuestion> judgments = new ArrayList<>();
        List<BizQuestion> typings = new ArrayList<>();
        int imageQuestionCount = 0;
        for (BizQuestion q : questions) {
            if ("choice".equals(q.getQuestionType())) choices.add(q);
            else if ("judgment".equals(q.getQuestionType())) judgments.add(q);
            else if ("typing".equals(q.getQuestionType())) typings.add(q);
            if (QuestionMediaCodec.hasImages(q.getMediaJson()) || QuestionMediaCodec.hasImages(q.getContextMediaJson())) {
                imageQuestionCount++;
            }
        }
        if (imageQuestionCount > 200) {
            throw new ServiceException("含图片题目每次最多导出200题，请筛选年级、学期或课次后重试");
        }

        // 将同情境的选择题归组连续输出，并用临时组号 S1、S2... 替代数据库内部 context_id。
        List<BizQuestion> orderedChoices = orderChoicesForExport(choices);

        try (XSSFWorkbook book = new XSSFWorkbook()) {
            CellStyle body = bodyStyle(book);
            CellStyle head = headerStyle(book);
            Map<Long, Integer> imageIndexCache = new HashMap<>();
            Map<Long, QuestionImageService.ImageInfo> dimensions = new HashMap<>();
            long[] totalImageBytes = {0L};

            if (!orderedChoices.isEmpty() || (judgments.isEmpty() && typings.isEmpty())) {
                Sheet choiceSheet = createChoiceSheet(book, head);
                Drawing<?> drawing = choiceSheet.createDrawingPatriarch();
                Map<Long, String> tempContextKeys = new LinkedHashMap<>();
                java.util.Set<Long> emittedContextDetails = new java.util.HashSet<>();
                for (int i = 0; i < orderedChoices.size(); i++) {
                    BizQuestion q = orderedChoices.get(i);
                    Row row = choiceSheet.createRow(i + 1);
                    String ctxKey = "";
                    String ctxContent = "";
                    boolean firstInContext = false;
                    if (q.getContextId() != null) {
                        ctxKey = tempContextKeys.computeIfAbsent(q.getContextId(), k -> "S" + (tempContextKeys.size() + 1));
                        if (emittedContextDetails.add(q.getContextId())) {
                            firstInContext = true;
                            ctxContent = q.getContextContent() == null ? "" : q.getContextContent();
                        }
                    }
                    String[] values = {
                        ctxKey, ctxContent,
                        q.getQuestionContent(), q.getOptionA(), q.getOptionB(), q.getOptionC(), q.getOptionD(), q.getAnswer(),
                        "", "", "", "", "", "", "", "", "",
                        numStr(q.getLessonNum()), gradeLabel(q.getGrade()), semesterLabel(q.getSemester()), q.getAnalysis(), publicLabel(q.getIsPublic())
                    };
                    fillCells(row, values, body);
                    List<ImagePlacement> placements = new ArrayList<>();
                    if (firstInContext) {
                        QuestionMedia ctxMedia = q.getContextMedia();
                        for (int n = 0; n < ctxMedia.stem.size() && n < 2; n++) {
                            placements.add(new ImagePlacement(ctxMedia.stem.get(n), CHOICE_CONTEXT_IMAGE_START + n));
                        }
                    }
                    QuestionMedia media = q.getMedia();
                    for (int n = 0; n < media.stem.size() && n < 3; n++) {
                        placements.add(new ImagePlacement(media.stem.get(n), CHOICE_STEM_IMAGE_START + n));
                    }
                    for (int n = 0; n < 4; n++) {
                        List<QuestionMedia.ImageRef> refs = media.options.get(String.valueOf((char) ('A' + n)));
                        if (refs != null && !refs.isEmpty()) {
                            placements.add(new ImagePlacement(refs.get(0), CHOICE_OPTION_IMAGE_START + n));
                        }
                    }
                    row.setHeightInPoints(placements.isEmpty() ? 42 : 220);
                    placeImages(book, choiceSheet, drawing, row.getRowNum(), q.getQuestionId(), placements, imageIndexCache, dimensions, totalImageBytes);
                }
                if (!orderedChoices.isEmpty()) {
                    choiceSheet.setAutoFilter(new CellRangeAddress(0, orderedChoices.size(), 0, CHOICE_HEADERS.length - 1));
                }
            }

            if (!judgments.isEmpty()) {
                Sheet judgmentSheet = createJudgmentSheet(book, head);
                Drawing<?> drawing = judgmentSheet.createDrawingPatriarch();
                for (int i = 0; i < judgments.size(); i++) {
                    BizQuestion q = judgments.get(i);
                    Row row = judgmentSheet.createRow(i + 1);
                    String ans = "T".equalsIgnoreCase(q.getAnswer()) ? "对" : "F".equalsIgnoreCase(q.getAnswer()) ? "错" : q.getAnswer();
                    String[] values = {
                        q.getQuestionContent(), ans, "", "",
                        numStr(q.getLessonNum()), gradeLabel(q.getGrade()), semesterLabel(q.getSemester()), q.getAnalysis(), publicLabel(q.getIsPublic())
                    };
                    fillCells(row, values, body);
                    QuestionMedia media = q.getMedia();
                    List<ImagePlacement> placements = new ArrayList<>();
                    for (int n = 0; n < media.stem.size() && n < 2; n++) {
                        placements.add(new ImagePlacement(media.stem.get(n), JUDGMENT_IMAGE_START + n));
                    }
                    row.setHeightInPoints(placements.isEmpty() ? 42 : 220);
                    placeImages(book, judgmentSheet, drawing, row.getRowNum(), q.getQuestionId(), placements, imageIndexCache, dimensions, totalImageBytes);
                }
                judgmentSheet.setAutoFilter(new CellRangeAddress(0, judgments.size(), 0, JUDGMENT_HEADERS.length - 1));
            }

            if (!typings.isEmpty()) {
                Sheet typingSheet = createTypingSheet(book, head);
                for (int i = 0; i < typings.size(); i++) {
                    BizQuestion q = typings.get(i);
                    Row row = typingSheet.createRow(i + 1);
                    row.setHeightInPoints(48);
                    String[] values = {
                        q.getQuestionContent(), numStr(q.getTypingDuration()),
                        numStr(q.getLessonNum()), gradeLabel(q.getGrade()), semesterLabel(q.getSemester()), publicLabel(q.getIsPublic())
                    };
                    fillCells(row, values, body);
                }
                typingSheet.setAutoFilter(new CellRangeAddress(0, typings.size(), 0, TYPING_HEADERS.length - 1));
            }

            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            FileUtils.setAttachmentResponseHeader(response, "题库导出数据.xlsx");
            book.write(response.getOutputStream());
        }
    }

    private List<BizQuestion> orderChoicesForExport(List<BizQuestion> choices) {
        Map<Long, List<BizQuestion>> grouped = new LinkedHashMap<>();
        for (BizQuestion q : choices) {
            if (q.getContextId() != null) {
                grouped.computeIfAbsent(q.getContextId(), k -> new ArrayList<>()).add(q);
            }
        }
        Comparator<BizQuestion> inGroup = Comparator
                .comparing((BizQuestion q) -> q.getContextOrder() == null ? Integer.MAX_VALUE : q.getContextOrder())
                .thenComparing(q -> q.getQuestionId() == null ? Long.MAX_VALUE : q.getQuestionId());
        for (List<BizQuestion> list : grouped.values()) {
            list.sort(inGroup);
        }
        List<BizQuestion> ordered = new ArrayList<>();
        java.util.Set<Long> emitted = new java.util.HashSet<>();
        for (BizQuestion q : choices) {
            if (q.getContextId() == null) {
                ordered.add(q);
            } else if (emitted.add(q.getContextId())) {
                ordered.addAll(grouped.get(q.getContextId()));
            }
        }
        return ordered;
    }

    private Sheet createChoiceSheet(XSSFWorkbook book, CellStyle head) {
        Sheet sheet = book.createSheet("选择");
        Row header = sheet.createRow(0);
        header.setHeightInPoints(28);
        for (int c = 0; c < CHOICE_HEADERS.length; c++) {
            header.createCell(c).setCellValue(CHOICE_HEADERS[c]);
            header.getCell(c).setCellStyle(head);
            int width = c == 0 ? 18 : c == 1 ? 42 : c == 2 ? 48 : (c >= 3 && c <= 6) ? 24 : (c >= CHOICE_CONTEXT_IMAGE_START && c <= 16) ? 26 : c == 20 ? 32 : 14;
            sheet.setColumnWidth(c, width * 256);
        }
        sheet.createFreezePane(1, 1);
        return sheet;
    }

    private Sheet createJudgmentSheet(XSSFWorkbook book, CellStyle head) {
        Sheet sheet = book.createSheet("判断");
        Row header = sheet.createRow(0);
        header.setHeightInPoints(28);
        for (int c = 0; c < JUDGMENT_HEADERS.length; c++) {
            header.createCell(c).setCellValue(JUDGMENT_HEADERS[c]);
            header.getCell(c).setCellStyle(head);
            int width = c == 0 ? 56 : (c == 2 || c == 3) ? 28 : c == 7 ? 34 : 14;
            sheet.setColumnWidth(c, width * 256);
        }
        sheet.createFreezePane(1, 1);
        return sheet;
    }

    private Sheet createTypingSheet(XSSFWorkbook book, CellStyle head) {
        Sheet sheet = book.createSheet("打字");
        Row header = sheet.createRow(0);
        header.setHeightInPoints(28);
        for (int c = 0; c < TYPING_HEADERS.length; c++) {
            header.createCell(c).setCellValue(TYPING_HEADERS[c]);
            header.getCell(c).setCellStyle(head);
            int width = c == 0 ? 64 : c == 1 ? 26 : 14;
            sheet.setColumnWidth(c, width * 256);
        }
        sheet.createFreezePane(1, 1);
        return sheet;
    }

    private void writeGuideSheet(XSSFWorkbook book, CellStyle body) {
        Sheet guide = book.createSheet("填写说明");
        guide.setColumnWidth(0, 112 * 256);
        String[] notes = {
            "Excel 分题型题库导入说明",
            "1. 请按题型分别填入「选择」「判断」「打字」三个工作表，无需再填“题目类型”；模板里的示例行请修改或删除后再导入。",
            "2. 普通选择题：前两列「情境组号」「情境材料」留空即可；文字填在“题目内容、选项A-D”列，图片放在右侧“题干图片1-3、选项A-D图片”列。",
            "3. 情境选择题（一情境多题）：同组第1题填「情境组号」(如S1)和「情境材料」(及可选情境图片1-2)，同组第2、3题只需填相同组号S1，材料留空；该组号仅在本表内配对，入库时系统自动生成唯一编号，绝不会与其他老师撞车。",
            "4. 判断题：标准答案支持填“对/错”“正确/错误”或“T/F”；如需题干配图，请放入“图片1、图片2”列（不支持选项图）。",
            "5. 打字题：“打字时长(分钟,留空自动算)”留空时系统按字数与年级自动估算，填 1~120 的整数则按指定时长导入。",
            "6. 图片推荐使用浮动图片（浮在单元格上方），左上角放在对应图片列且不要跨到下一题行；跨行图片会进入预览待确认，不会自动猜。",
            "7. 年级支持“六年级”或“6”，学期支持“上册/下册”或“0/1”，是否公开支持“是/否”或“Y/N”；旧单表模板仍向下兼容可导入。"
        };
        CellStyle guideTitle = bodyStyle(book);
        guideTitle.setFont(titleFont(book));
        for (int i = 0; i < notes.length; i++) {
            Row row = guide.createRow(i);
            row.setHeightInPoints(i == 0 ? 28 : 42);
            Cell cell = row.createCell(0);
            cell.setCellValue(notes[i]);
            cell.setCellStyle(i == 0 ? guideTitle : body);
        }
    }

    private void writeExampleRows(Sheet sheet, CellStyle body, String[][] examples, float height) {
        for (int i = 0; i < examples.length; i++) {
            Row row = sheet.createRow(i + 1);
            row.setHeightInPoints(height);
            fillCells(row, examples[i], body);
        }
    }

    private void fillCells(Row row, String[] values, CellStyle style) {
        for (int c = 0; c < values.length; c++) {
            Cell cell = row.createCell(c, CellType.STRING);
            cell.setCellValue(values[c] == null ? "" : values[c]);
            cell.setCellStyle(style);
        }
    }

    private void addCommonDropdowns(Sheet sheet, int firstRow, int lastRow, int gradeCol, int semesterCol, int publicCol) {
        addDropdown(sheet, firstRow, lastRow, gradeCol, GRADE_OPTIONS);
        addDropdown(sheet, firstRow, lastRow, semesterCol, SEMESTER_OPTIONS);
        addDropdown(sheet, firstRow, lastRow, publicCol, PUBLIC_OPTIONS);
    }

    private void addDropdown(Sheet sheet, int firstRow, int lastRow, int col, String[] options) {
        DataValidationHelper helper = sheet.getDataValidationHelper();
        DataValidationConstraint constraint = helper.createExplicitListConstraint(options);
        CellRangeAddressList regions = new CellRangeAddressList(firstRow, lastRow, col, col);
        DataValidation validation = helper.createValidation(constraint, regions);
        validation.setShowErrorBox(false);
        sheet.addValidationData(validation);
    }

    private void placeImages(XSSFWorkbook book, Sheet sheet, Drawing<?> drawing, int rowIndex, Long questionId,
            List<ImagePlacement> placements, Map<Long, Integer> cache,
            Map<Long, QuestionImageService.ImageInfo> dimensions, long[] totalImageBytes) throws IOException {
        for (ImagePlacement placement : placements) {
            long id = Long.parseLong(placement.ref.imageId);
            Integer index = cache.get(id);
            if (index == null) {
                byte[] bytes = images.bytesForExport(id, questionId);
                totalImageBytes[0] += bytes.length;
                if (totalImageBytes[0] > 100L * 1024 * 1024) {
                    throw new ServiceException("图片总量超过100MB，请减少每次导出题目数量");
                }
                QuestionImageService.ImageInfo info = QuestionImageService.inspect(bytes);
                dimensions.put(id, info);
                index = book.addPicture(bytes, "png".equals(info.extension) ? Workbook.PICTURE_TYPE_PNG : Workbook.PICTURE_TYPE_JPEG);
                cache.put(id, index);
            }
            ClientAnchor anchor = book.getCreationHelper().createClientAnchor();
            anchor.setCol1(placement.col);
            anchor.setCol2(placement.col);
            anchor.setRow1(rowIndex);
            anchor.setRow2(rowIndex);
            QuestionImageService.ImageInfo size = dimensions.get(id);
            double width = sheet.getColumnWidthInPixels(placement.col);
            double slotWidth = Math.max(1, width - 12);
            double scale = Math.min((slotWidth - 5) / size.width, 223.0 / size.height);
            double x = 6;
            anchor.setDx1((int) (x * 9525));
            anchor.setDx2((int) ((x + size.width * scale) * 9525));
            anchor.setDy1(55 * 9525);
            anchor.setDy2((int) ((55 + size.height * scale) * 9525));
            anchor.setAnchorType(ClientAnchor.AnchorType.MOVE_AND_RESIZE);
            drawing.createPicture(anchor, index);
        }
    }

    private String numStr(Integer value) {
        return value == null ? "" : String.valueOf(value);
    }

    private String gradeLabel(Long grade) {
        if (grade == null) return "";
        int idx = grade.intValue() - 1;
        return idx >= 0 && idx < GRADE_OPTIONS.length ? GRADE_OPTIONS[idx] : String.valueOf(grade);
    }

    private String semesterLabel(String semester) {
        if ("0".equals(semester)) return "上册";
        if ("1".equals(semester)) return "下册";
        return semester == null ? "" : semester;
    }

    private String publicLabel(String isPublic) {
        return "N".equalsIgnoreCase(isPublic) || "0".equals(isPublic) ? "否" : "是";
    }

    private CellStyle headerStyle(XSSFWorkbook book) {
        CellStyle style = book.createCellStyle();
        style.setFillForegroundColor(IndexedColors.PALE_BLUE.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);
        return style;
    }

    private CellStyle bodyStyle(XSSFWorkbook book) {
        CellStyle style = book.createCellStyle();
        style.setWrapText(true);
        style.setVerticalAlignment(VerticalAlignment.TOP);
        return style;
    }

    private Font titleFont(XSSFWorkbook book) {
        Font font = book.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 14);
        return font;
    }

    private static class ImagePlacement {
        final QuestionMedia.ImageRef ref;
        final int col;
        ImagePlacement(QuestionMedia.ImageRef ref, int col) {
            this.ref = ref;
            this.col = col;
        }
    }
}
