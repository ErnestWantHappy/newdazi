package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFDrawing;
import org.apache.poi.xssf.usermodel.XSSFPicture;
import org.apache.poi.xssf.usermodel.XSSFShape;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.business.domain.QuestionMedia;

class QuestionWorkbookWriterTest {
    @Test
    void templateContainsThreeTypeSheetsAndGuide() throws Exception {
        QuestionWorkbookWriter writer=new QuestionWorkbookWriter();
        MockHttpServletResponse response=new MockHttpServletResponse();
        writer.template(response);
        byte[] data=response.getContentAsByteArray();
        try(Workbook book=new XSSFWorkbook(new ByteArrayInputStream(data))) {
            Sheet choice=book.getSheet("选择");
            assertNotNull(choice);
            assertEquals("情境组号(同表分组用)",choice.getRow(0).getCell(0).getStringCellValue());
            assertEquals("题干图片1",choice.getRow(0).getCell(10).getStringCellValue());
            assertEquals("选项D图片",choice.getRow(0).getCell(16).getStringCellValue());
            Sheet judgment=book.getSheet("判断");
            assertNotNull(judgment);
            assertEquals("图片1",judgment.getRow(0).getCell(2).getStringCellValue());
            Sheet typing=book.getSheet("打字");
            assertNotNull(typing);
            assertEquals("打字时长(分钟,留空自动算)",typing.getRow(0).getCell(1).getStringCellValue());
            assertNotNull(book.getSheet("填写说明"));
        }
        QuestionWorkbookReader reader=new QuestionWorkbookReader();
        QuestionWorkbookReader.Result result=reader.read(data);
        assertEquals(7,result.rows.size());
        assertEquals(3,result.rows.stream().filter(r->"choice".equals(r.question.getQuestionType())).count());
        assertEquals(2,result.rows.stream().filter(r->"judgment".equals(r.question.getQuestionType())).count());
        assertEquals(2,result.rows.stream().filter(r->"typing".equals(r.question.getQuestionType())).count());
        assertEquals("S1",result.rows.get(1).contextKey);
        assertEquals("S1",result.rows.get(2).contextKey);
    }

    @Test
    void exportPlacesImagesInDedicatedColumnsAcrossSheets() throws Exception {
        QuestionImageService images=mock(QuestionImageService.class);
        byte[] png=png();
        when(images.bytesForExport(anyLong(),nullable(Long.class))).thenReturn(png);
        QuestionWorkbookWriter writer=new QuestionWorkbookWriter();
        ReflectionTestUtils.setField(writer,"images",images);

        BizQuestion choice=new BizQuestion();
        choice.setQuestionType("choice");choice.setQuestionContent("图文题");
        choice.setGrade(6L);choice.setSemester("0");choice.setAnswer("A");
        choice.setOptionA("甲");choice.setOptionB("乙");choice.setOptionC("丙");choice.setOptionD("丁");
        choice.setIsPublic("Y");
        choice.setContextId(999L);choice.setContextOrder(1);choice.setContextContent("导出情境材料");
        QuestionMedia media=new QuestionMedia();
        media.stem.add(new QuestionMedia.ImageRef("11"));
        media.options.get("B").add(new QuestionMedia.ImageRef("12"));
        choice.setMedia(media);

        BizQuestion judgment=new BizQuestion();
        judgment.setQuestionType("judgment");judgment.setQuestionContent("看图判断");
        judgment.setGrade(5L);judgment.setSemester("0");judgment.setAnswer("T");judgment.setIsPublic("Y");
        QuestionMedia jMedia=new QuestionMedia();
        jMedia.stem.add(new QuestionMedia.ImageRef("13"));
        judgment.setMedia(jMedia);

        BizQuestion typing=new BizQuestion();
        typing.setQuestionType("typing");typing.setQuestionContent("Hello world");
        typing.setGrade(4L);typing.setSemester("0");typing.setTypingDuration(3);typing.setIsPublic("Y");

        MockHttpServletResponse response=new MockHttpServletResponse();
        writer.export(response,Arrays.asList(choice,judgment,typing));
        byte[] exported=response.getContentAsByteArray();
        try(Workbook book=new XSSFWorkbook(new ByteArrayInputStream(exported))) {
            Sheet sheet=book.getSheet("选择");
            assertEquals("S1",sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("导出情境材料",sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals("题干图片1",sheet.getRow(0).getCell(10).getStringCellValue());
            assertEquals("选项B图片",sheet.getRow(0).getCell(14).getStringCellValue());
            XSSFDrawing drawing=(XSSFDrawing)sheet.getDrawingPatriarch();
            boolean stem=false,optionB=false;
            for(XSSFShape shape:drawing.getShapes()) {
                if(!(shape instanceof XSSFPicture))continue;
                int col=((XSSFPicture)shape).getClientAnchor().getCol1();
                int row=((XSSFPicture)shape).getClientAnchor().getRow1();
                if(row==1&&col==10)stem=true;
                if(row==1&&col==14)optionB=true;
            }
            assertTrue(stem);
            assertTrue(optionB);
            assertNotNull(book.getSheet("判断"));
            assertNotNull(book.getSheet("打字"));
        }
        QuestionWorkbookReader reader=new QuestionWorkbookReader();
        QuestionWorkbookReader.Result result=reader.read(exported);
        assertEquals(3,result.rows.size());
        assertEquals(1,result.rows.get(0).pictures.stream().filter(p->"stem".equals(p.slot)).count());
        assertEquals(1,result.rows.get(0).pictures.stream().filter(p->"B".equals(p.slot)).count());
        assertEquals("judgment",result.rows.get(1).question.getQuestionType());
        assertEquals(1,result.rows.get(1).pictures.size());
        assertEquals("typing",result.rows.get(2).question.getQuestionType());
        assertEquals(3,result.rows.get(2).question.getTypingDuration());
        assertTrue(result.rows.stream().flatMap(r->r.pictures.stream()).allMatch(p->p.reason==null));
    }

    private byte[] png() throws Exception {
        ByteArrayOutputStream output=new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(100,60,BufferedImage.TYPE_INT_RGB),"png",output);
        return output.toByteArray();
    }
}
