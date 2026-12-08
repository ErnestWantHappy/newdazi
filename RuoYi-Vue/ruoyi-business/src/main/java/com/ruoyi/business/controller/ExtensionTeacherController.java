package com.ruoyi.business.controller;

import java.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.business.service.ExtensionClassService;
import com.ruoyi.common.core.domain.AjaxResult;

@RestController
@RequestMapping("/business/extension/teacher")
@PreAuthorize("@ss.hasAnyRoles('admin,teacher')")
public class ExtensionTeacherController {
    @Autowired private ExtensionClassService service;
    @GetMapping("/classes") public AjaxResult classes() { return AjaxResult.success(service.classes()); }
    @GetMapping("/teachers") public AjaxResult teachers() { return AjaxResult.success(service.teachers()); }
    @PostMapping("/classes") public AjaxResult create(@RequestBody Map<String,Object> row) { return AjaxResult.success(service.create(row)); }
    @PutMapping("/classes/{id}") public AjaxResult update(@PathVariable Long id,@RequestBody Map<String,Object> row) { service.update(id,row); return AjaxResult.success(); }
    @PostMapping("/classes/{id}/archive") public AjaxResult archive(@PathVariable Long id) { service.archive(id); return AjaxResult.success(); }
    @GetMapping("/classes/{id}/members") public AjaxResult members(@PathVariable Long id) { return AjaxResult.success(service.members(id)); }
    @GetMapping("/candidate-filters") public AjaxResult candidateFilters() { return AjaxResult.success(service.candidateFilters()); }
    @GetMapping("/candidates") public AjaxResult candidates(@RequestParam(defaultValue="") String keyword,
            @RequestParam(required=false) String entryYear,@RequestParam(required=false) String classCode) {
        return AjaxResult.success(service.candidates(keyword,entryYear,classCode));
    }
    @PostMapping("/classes/{id}/members") public AjaxResult add(@PathVariable Long id,@RequestBody Map<String,List<Long>> body) { service.add(id,body.get("studentIds")); return AjaxResult.success(); }
    @PostMapping("/classes/{id}/members/import")
    public AjaxResult importMembers(@PathVariable Long id,@RequestParam("file") MultipartFile file) {
        Map<String,Object> result=service.importMembers(id,file);
        return AjaxResult.success(String.valueOf(result.get("message")),result);
    }
    @DeleteMapping("/classes/{id}/members/{sid}") public AjaxResult remove(@PathVariable Long id,@PathVariable Long sid) { service.remove(id,sid); return AjaxResult.success(); }
    @PutMapping("/classes/{id}/members/{sid}/name")
    public AjaxResult renameMember(@PathVariable Long id,@PathVariable Long sid,@RequestBody(required=false) Map<String,Object> body) {
        Object value=body==null?null:body.get("displayName");
        service.renameMember(id,sid,value==null?null:String.valueOf(value));
        return AjaxResult.success();
    }
    @PutMapping("/classes/{id}/members/{sid}/seat")
    public AjaxResult renameSeat(@PathVariable Long id,@PathVariable Long sid,@RequestBody(required=false) Map<String,Object> body) {
        Object value=body==null?null:body.get("seatNo");
        Integer seatNo=null;
        if (value!=null && !String.valueOf(value).trim().isEmpty()) {
            try { seatNo=Integer.valueOf(String.valueOf(value).trim()); }
            catch (NumberFormatException ex) { return AjaxResult.error("座位号需为1至999的整数"); }
        }
        service.renameSeat(id,sid,seatNo);
        return AjaxResult.success();
    }
    @PutMapping("/classes/{id}/members/{sid}/reset-password")
    public AjaxResult resetMemberPassword(@PathVariable Long id,@PathVariable Long sid) {
        service.resetMemberPassword(id,sid);
        return AjaxResult.success("已重置为初始密码");
    }
    @PostMapping("/classes/{id}/lessons/{lessonId}/members")
    public AjaxResult addLessonMembers(@PathVariable Long id,@PathVariable Long lessonId,@RequestBody Map<String,List<Long>> body) {
        return AjaxResult.success(service.addLessonMembers(id,lessonId,body==null?null:body.get("studentIds")));
    }
    @PostMapping("/classes/{id}/lessons") public AjaxResult lesson(@PathVariable Long id,@RequestBody Map<String,Object> row) { return AjaxResult.success(service.createLesson(id,row)); }
    @GetMapping("/classes/{id}/dashboard") public AjaxResult dashboard(@PathVariable Long id) { return AjaxResult.success(service.dashboard(id)); }
    @GetMapping("/classes/{id}/legacy") public AjaxResult legacy(@PathVariable Long id) { return AjaxResult.success(service.legacy(id)); }
    @GetMapping("/classes/{id}/lessons/{lessonId}/roster") public AjaxResult roster(@PathVariable Long id,@PathVariable Long lessonId) { return AjaxResult.success(service.roster(id,lessonId)); }
}
