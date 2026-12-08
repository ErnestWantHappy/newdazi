package com.ruoyi.business.service;

import java.time.LocalDate;
import java.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.mapper.BizExtensionClassMapper;
import com.ruoyi.business.mapper.BizStudentMapper;
import com.ruoyi.business.util.AcademicYearUtils;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.mapper.SysDeptMapper;
import com.ruoyi.common.core.domain.entity.SysDept;

/** 拓展班独立管理；名单变更与签到使用同一班级锁，历史名单只读快照。 */
@Service
public class ExtensionClassService {
    private static final int CANDIDATE_LIMIT = 200;
    private static final int ADD_BATCH_LIMIT = 200;
    private static final Comparator<String> CLASS_CODE_COMPARATOR = new Comparator<String>() {
        @Override public int compare(String left, String right) {
            Integer a = parseInt(left), b = parseInt(right);
            if (a != null && b != null) {
                int compared = Integer.compare(a, b);
                if (compared != 0) return compared;
            } else if (a != null) return -1;
            else if (b != null) return 1;
            return left.compareTo(right);
        }
    };
    @Autowired private BizExtensionClassMapper mapper;
    @Autowired private BizStudentMapper studentMapper;
    @Autowired private SysDeptMapper deptMapper;
    @Autowired private ExtensionMemberWorkbookReader memberWorkbookReader;
    @Autowired private PasswordSecurityService passwordSecurityService;

    public boolean admin() { return SecurityUtils.isAdmin(SecurityUtils.getUserId()) || SecurityUtils.hasRole("admin"); }
    /** 只要有教师角色即可管理：同时兼任教研员的教师也要能管自己的班；纯教研员仍拒绝。负责人候选仍只列纯教师。 */
    public void requireTeacher() {
        if (!admin() && !SecurityUtils.hasRole("teacher"))
            throw denied("仅教师和管理员可以管理拓展班");
    }
    public List<Map<String,Object>> classes() {
        requireTeacher();
        List<Map<String,Object>> rows = mapper.classes(SecurityUtils.getDeptId(), admin() ? null : SecurityUtils.getUserId());
        for (Map<String,Object> row : rows) row.put("dashboard", dashboard(number(row.get("extension_class_id"))));
        return rows;
    }
    public List<Map<String,Object>> teachers() { requireTeacher(); return mapper.teachers(SecurityUtils.getDeptId()); }
    public Map<String,Object> authorized(Long id, boolean writable) {
        requireTeacher();
        Map<String,Object> row = mapper.find(id);
        if (row == null || !SecurityUtils.getDeptId().equals(number(row.get("dept_id"))) ||
            (!admin() && !SecurityUtils.getUserId().equals(number(row.get("owner_user_id")))))
            throw denied("无权管理该拓展班");
        if (writable && (!"ACTIVE".equals(row.get("status")) || number(row.get("legacy_flag")) == 1L))
            throw new ServiceException("历史或已归档拓展班仅可查看");
        return row;
    }
    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> create(Map<String,Object> request) {
        requireTeacher();
        Long deptId=SecurityUtils.getDeptId();
        mapper.lockSchool(deptId);
        String year=String.valueOf(LocalDate.now().getYear());
        int code=51;
        while (code<=99 && mapper.occupied(deptId,year,String.valueOf(code))>0) code++;
        if (code>99) throw new ServiceException("本校拓展班载体已用完，请联系管理员");
        Long owner=admin() ? number(request.get("ownerUserId")) : SecurityUtils.getUserId();
        // 候选下拉只列纯教师；双角色教师本人建班不经过下拉，这里放行本人，避免建出自己管不了的班
        boolean validOwner = owner != null && (mapper.teacher(deptId,owner)>0
                || (!admin() && SecurityUtils.hasRole("teacher") && owner.equals(SecurityUtils.getUserId())));
        if (!validOwner) throw new ServiceException("请选择本校有效的负责人教师");
        Map<String,Object> row=new HashMap<>();
        row.put("deptId",deptId); row.put("entryYear",year); row.put("classCode",String.valueOf(code));
        row.put("ownerUserId",owner); row.put("className",text(request,"className",100,true));
        row.put("remark",text(request,"remark",500,false)); row.put("createBy",SecurityUtils.getUsername());
        try { mapper.insert(row); } catch (DuplicateKeyException ex) { throw new ServiceException("本校已有同名拓展班"); }
        return mapper.find(number(row.get("extensionClassId")));
    }
    @Transactional(rollbackFor=Exception.class)
    public void update(Long id,Map<String,Object> request) {
        mapper.lock(id); authorized(id,true);
        Map<String,Object> row=new HashMap<>(); row.put("extensionClassId",id);
        row.put("className",text(request,"className",100,true)); row.put("remark",text(request,"remark",500,false));
        try { mapper.rename(row); } catch (DuplicateKeyException ex) { throw new ServiceException("本校已有同名拓展班"); }
    }
    @Transactional(rollbackFor=Exception.class)
    public void archive(Long id) {
        mapper.lock(id); authorized(id,true);
        for (Map<String,Object> member : mapper.members(id)) mapper.resetSpace(number(member.get("student_id")));
        mapper.archive(id); mapper.clearMembers(id);
    }
    public List<Map<String,Object>> members(Long id) {
        Map<String,Object> group=authorized(id,false);
        List<Map<String,Object>> rows=mapper.members(id);
        decorateMemberRows(rows,schoolTypeOf(number(group.get("dept_id"))));
        return rows;
    }
    /** 兼容旧调用；年级筛选使用实际入学年份，所有条件必须在 SQL 的 LIMIT 前执行。 */
    public Map<String,Object> candidates(String keyword) { return candidates(keyword, null, null); }
    public Map<String,Object> candidates(String keyword, String entryYear, String classCode) {
        requireTeacher();
        Long deptId = SecurityUtils.getDeptId();
        String schoolType = requireSchoolType(deptId);
        String year = optionalEntryYear(entryYear), code = optionalClassCode(classCode);
        List<String> validYears = validEntryYears(schoolType, AcademicYearUtils.resolveAcademicStartYear(LocalDate.now()));
        List<Map<String,Object>> rows = new ArrayList<>(mapper.candidates(deptId,
                keyword == null ? "" : keyword.trim(), year, code, validYears));
        boolean truncated = rows.size() > CANDIDATE_LIMIT;
        if (truncated) rows = new ArrayList<>(rows.subList(0, CANDIDATE_LIMIT));
        // 候选 SQL 已带 school_type，可直接换算年级，避免逐行查询 sys_dept。
        for (Map<String,Object> row : rows) decorateMemberRow(row,value(row.get("school_type")));
        Map<String,Object> result = new HashMap<>();
        result.put("items", rows); result.put("truncated", truncated);
        return result;
    }
    /** 筛选选项只统计本校当前学段在读、且不是历史拓展载体的班级，口径与候选列表一致。 */
    public Map<String,Object> candidateFilters() {
        requireTeacher();
        Long deptId = SecurityUtils.getDeptId();
        LocalDate today = LocalDate.now();
        int academicStartYear = AcademicYearUtils.resolveAcademicStartYear(today);
        SysDept dept = deptMapper.selectDeptById(deptId);
        String schoolType = dept == null ? null : trim(dept.getSchoolType());
        List<String> validYears = validEntryYears(schoolType, academicStartYear);
        List<Map<String,Object>> entryYears = new ArrayList<>();
        List<String> classCodes = new ArrayList<>();
        Map<String,List<String>> classesByEntryYear = new LinkedHashMap<>();
        if (!validYears.isEmpty()) {
            Map<String,Set<String>> grouped = new HashMap<>();
            for (Map<String,Object> row : mapper.enrolledClasses(deptId, validYears)) {
                String year = value(row.get("entry_year")), code = value(row.get("class_code"));
                if (!validYears.contains(year) || code.isEmpty()) continue;
                grouped.computeIfAbsent(year, key -> new TreeSet<>(CLASS_CODE_COMPARATOR)).add(code);
            }
            TreeSet<String> allCodes = new TreeSet<>(CLASS_CODE_COMPARATOR);
            // 新入学的年级排在前面，与候选列表“入学年份倒序”保持一致。
            for (int i = validYears.size() - 1; i >= 0; i--) {
                String year = validYears.get(i);
                Set<String> codes = grouped.get(year);
                if (codes == null || codes.isEmpty()) continue;
                String gradeName;
                int grade;
                try {
                    gradeName = AcademicYearUtils.resolveGradeName(year, schoolType, today);
                    grade = AcademicYearUtils.resolveAbsoluteGrade(year, schoolType, today);
                } catch (RuntimeException ex) {
                    continue;
                }
                Map<String,Object> option = new LinkedHashMap<>();
                option.put("value", year); option.put("label", year + "级（" + gradeName + "）");
                option.put("grade", grade); option.put("gradeName", gradeName);
                entryYears.add(option);
                classesByEntryYear.put(year, new ArrayList<>(codes));
                allCodes.addAll(codes);
            }
            classCodes.addAll(allCodes);
        }
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("valid", !validYears.isEmpty());
        result.put("schoolType", schoolType);
        result.put("schoolTypeName", schoolTypeName(schoolType));
        result.put("academicStartYear", academicStartYear);
        result.put("entryYears", entryYears);
        result.put("classCodes", classCodes);
        result.put("classesByEntryYear", classesByEntryYear);
        if (validYears.isEmpty()) result.put("message", "当前学校未设置有效学段，无法筛选在读学生");
        return result;
    }
    private boolean enrolled(Map<String,Object> row,Object schoolType) {
        if (schoolType==null) return false;
        try {
            int grade=AcademicYearUtils.resolveAbsoluteGrade(String.valueOf(row.get("entry_year")),String.valueOf(schoolType),LocalDate.now());
            return grade>0 && grade<=12;
        } catch (RuntimeException ex) { return false; }
    }
    @Transactional(rollbackFor=Exception.class)
    public void add(Long id,List<Long> studentIds) {
        mapper.lock(id); Map<String,Object> group=authorized(id,true);
        if (studentIds==null || studentIds.isEmpty() || studentIds.size()>200) throw new ServiceException("请选择1至200名学生");
        mapper.clearInactiveMembers();
        // 成员只能来自本班同一学校，学校类型取一次即可，避免逐人查 sys_dept。
        SysDept addDept=deptMapper.selectDeptById(number(group.get("dept_id")));
        String schoolType=addDept==null ? null : addDept.getSchoolType();
        List<Long> sorted=new ArrayList<>(new TreeSet<>(studentIds));
        // 班级锁内计算起始座位号；已存在的成员不占号，批量添加按顺序连续分配。
        Integer maxSeat=mapper.maxSeatNo(id);
        int nextSeat=(maxSeat==null?0:maxSeat)+1;
        for (Long sid: sorted) {
            Map<String,Object> student=mapper.lockStudent(sid);
            if (student==null || !group.get("dept_id").equals(student.get("dept_id")) ||
                !"0".equals(student.get("status")) || !"0".equals(student.get("del_flag")) || !enrolled(student,schoolType))
                throw denied("只能加入本校在读的有效学生");
            if (mapper.carrier(number(group.get("dept_id")),String.valueOf(student.get("entry_year")),String.valueOf(student.get("class_code")))!=null)
                throw new ServiceException("历史拓展账号不能加入，请使用原行政班账号");
            Map<String,Object> existing=mapper.membership(sid);
            if (existing!=null) {
                if (id.equals(number(existing.get("extension_class_id")))) continue;
                throw new ServiceException("所选学生已在其他拓展班，请先移出");
            }
            Map<String,Object> row=new HashMap<>(); row.put("id",id); row.put("studentId",sid);
            row.put("deptId",group.get("dept_id")); row.put("createBy",SecurityUtils.getUsername());
            row.put("seatNo",nextSeat++);
            try { mapper.addMember(row); } catch (DuplicateKeyException ex) { throw new ServiceException("学生已在其他拓展班，请刷新后重试"); }
            // 新成员立即获得已发布题单，学情也要补记投放名单；签到仍只认建课时的快照。
            mapper.joinPublishedPlans(id,sid);
            mapper.resetSpace(sid);
        }
    }
    /**
     * Excel 导入只做“姓名+入学年份+班级”的本校精确匹配；匹配成功的成员统一复用 add，
     * 因而授权、班级锁、题单投放和空间重置与原手动添加完全一致。
     */
    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> importMembers(Long id, MultipartFile file) {
        mapper.lock(id); Map<String,Object> group=authorized(id,true);
        Long deptId=number(group.get("dept_id"));
        String schoolType=requireSchoolType(deptId);
        List<String> validYears=validEntryYears(schoolType,AcademicYearUtils.resolveAcademicStartYear(LocalDate.now()));
        ExtensionMemberWorkbookReader.Result workbook=memberWorkbookReader.read(file);
        List<Map<String,Object>> success=new ArrayList<>(), skipped=new ArrayList<>(), errors=new ArrayList<>();
        Map<String,Integer> firstRows=new HashMap<>();
        List<ImportRow> pending=new ArrayList<>();
        for (ExtensionMemberWorkbookReader.RowValue row : workbook.getRows()) {
            String name=trim(row.getName()), year=normalizeEntryYear(row.getEntryYear()), code=normalizeClassCode(row.getClassCode());
            if (row.getIssue()!=null) {
                errors.add(importItem(row.getSourceRow(),name,year,code,"ERROR",row.getIssue(),null));
                continue;
            }
            String problem=null;
            if (name.isEmpty() || year.isEmpty() || code.isEmpty()) problem="姓名、入学年份、班级不能为空";
            else if (name.length()>30) problem="姓名不能超过30个字符";
            else if (!year.matches("\\d{4}")) problem="入学年份需填写四位数字，例如 2025";
            else if (code.length()>30) problem="班级编号不能超过30个字符";
            if (problem!=null) {
                errors.add(importItem(row.getSourceRow(),name,year,code,"ERROR",problem,null));
                continue;
            }
            String key=rowKey(normalizeName(name),year,code);
            Integer first=firstRows.get(key);
            if (first!=null) {
                skipped.add(importItem(row.getSourceRow(),name,year,code,"SKIPPED","文件内重复，与第"+first+"行相同",null));
                continue;
            }
            firstRows.put(key,row.getSourceRow());
            pending.add(new ImportRow(row.getSourceRow(),name,year,code));
        }
        if (!pending.isEmpty()) classifyImportRows(deptId,id,validYears,pending,success,skipped,errors);
        if (!success.isEmpty()) {
            List<Long> studentIds=new ArrayList<>();
            for (Map<String,Object> item : success) studentIds.add((Long)item.get("studentId"));
            for (int from=0;from<studentIds.size();from+=ADD_BATCH_LIMIT) {
                int to=Math.min(from+ADD_BATCH_LIMIT,studentIds.size());
                add(id,new ArrayList<>(studentIds.subList(from,to)));
            }
        }
        int successCount=success.size(), skippedCount=skipped.size(), errorCount=errors.size();
        String message;
        if (successCount==0 && errorCount==0) message="没有新增成员：跳过"+skippedCount+"人（均已在当前拓展班或文件内重复）";
        else if (successCount==0) message="没有学生加入：跳过"+skippedCount+"人，错误"+errorCount+"人；请按错误原因修正后重试";
        else if (errorCount==0 && skippedCount==0) message="导入完成：成功加入"+successCount+"名学生";
        else message="导入完成：成功"+successCount+"人，跳过"+skippedCount+"人，错误"+errorCount+"人"
                +(errorCount>0?"；请按错误原因修正后重新导入未成功的学生":"");
        Map<String,Object> result=new LinkedHashMap<>();
        result.put("sheetName",workbook.getSheetName());
        result.put("total",workbook.getRows().size());
        result.put("successCount",successCount); result.put("skippedCount",skippedCount); result.put("errorCount",errorCount);
        result.put("success",success); result.put("skipped",skipped); result.put("errors",errors);
        result.put("message",message);
        return result;
    }
    private void classifyImportRows(Long deptId,Long id,List<String> validYears,List<ImportRow> pending,
            List<Map<String,Object>> success,List<Map<String,Object>> skipped,List<Map<String,Object>> errors) {
        Set<String> years=new LinkedHashSet<>(), codes=new LinkedHashSet<>();
        for (ImportRow row : pending) { years.add(row.entryYear); codes.add(row.classCode); }
        // SQL 只缩小到本校同年级同班，姓名归一化放在服务层，兼容昵称带序号前缀的学校。
        List<Map<String,Object>> matches=mapper.matchStudents(deptId,years,codes);
        Map<String,List<Map<String,Object>>> grouped=new HashMap<>();
        Set<Long> studentIds=new LinkedHashSet<>();
        for (Map<String,Object> student : matches) {
            // SQL 使用数据库排序规则可能忽略大小写/尾空格，这里再按归一化姓名精确分组，避免近似匹配。
            String name=normalizeName(value(student.get("student_name"))), year=value(student.get("entry_year")), code=value(student.get("class_code"));
            grouped.computeIfAbsent(rowKey(name,year,code), key -> new ArrayList<>()).add(student);
            Long sid=number(student.get("student_id")); if (sid!=null) studentIds.add(sid);
        }
        Map<Long,List<Map<String,Object>>> memberships=new HashMap<>();
        if (!studentIds.isEmpty()) for (Map<String,Object> membership : mapper.memberships(studentIds)) {
            Long sid=number(membership.get("student_id"));
            if (sid!=null) memberships.computeIfAbsent(sid, key -> new ArrayList<>()).add(membership);
        }
        Map<String,Map<String,Object>> carriers=new HashMap<>();
        Set<Long> successStudentIds=new HashSet<>();
        for (ImportRow row : pending) {
            List<Map<String,Object>> matched=grouped.get(rowKey(normalizeName(row.name),row.entryYear,row.classCode));
            if (matched==null || matched.isEmpty()) {
                errors.add(importItem(row.sourceRow,row.name,row.entryYear,row.classCode,"ERROR",
                        "未在本校找到姓名、入学年份和班级完全匹配的学生",null));
                continue;
            }
            if (matched.size()>1) {
                errors.add(importItem(row.sourceRow,row.name,row.entryYear,row.classCode,"ERROR",
                        "匹配到"+matched.size()+"名学生（姓名、入学年份和班级相同），无法唯一确定，请使用手动搜索添加",null));
                continue;
            }
            Map<String,Object> student=matched.get(0);
            Long sid=number(student.get("student_id"));
            // SQL 已按本校过滤，这里再校验一次，避免任何跨校记录进入 add。
            if (!deptId.equals(number(student.get("dept_id")))) {
                errors.add(importItem(row.sourceRow,row.name,row.entryYear,row.classCode,"ERROR",
                        "未在本校找到姓名、入学年份和班级完全匹配的学生",null));
                continue;
            }
            if (!"0".equals(value(student.get("status"))) || !"0".equals(value(student.get("del_flag")))) {
                errors.add(importItem(row.sourceRow,row.name,row.entryYear,row.classCode,"ERROR",
                        "学生账号已停用或删除，无法加入",student));
                continue;
            }
            if (!validYears.contains(row.entryYear)) {
                errors.add(importItem(row.sourceRow,row.name,row.entryYear,row.classCode,"ERROR",
                        "该学生已毕业或入学年份与学校学段不匹配，不能加入",student));
                continue;
            }
            if (successStudentIds.contains(sid)) {
                skipped.add(importItem(row.sourceRow,row.name,row.entryYear,row.classCode,"SKIPPED",
                        "文件内重复（同一学生），已忽略",student));
                continue;
            }
            List<Map<String,Object>> owns=memberships.get(sid);
            if (owns!=null && owns.size()>1) {
                errors.add(importItem(row.sourceRow,row.name,row.entryYear,row.classCode,"ERROR",
                        "该学生存在多条拓展班归属，请联系管理员处理",student));
                continue;
            }
            if (owns!=null && owns.size()==1) {
                Map<String,Object> membership=owns.get(0);
                if (id.equals(number(membership.get("extension_class_id")))) {
                    skipped.add(importItem(row.sourceRow,row.name,row.entryYear,row.classCode,"SKIPPED",
                            "已在当前拓展班",student));
                } else {
                    String className=value(membership.get("class_name"));
                    String suffix="ARCHIVED".equals(value(membership.get("status")))?"（已归档）":"";
                    errors.add(importItem(row.sourceRow,row.name,row.entryYear,row.classCode,"ERROR",
                            "已在其他拓展班"+(className.isEmpty()?"":"「"+className+"」")+suffix+"，请先移出",student));
                }
                continue;
            }
            String carrierKey=row.entryYear+"\u0000"+row.classCode;
            if (!carriers.containsKey(carrierKey)) carriers.put(carrierKey,mapper.carrier(deptId,row.entryYear,row.classCode));
            if (carriers.get(carrierKey)!=null) {
                errors.add(importItem(row.sourceRow,row.name,row.entryYear,row.classCode,"ERROR",
                        "历史拓展账号不能加入，请使用原行政班账号",student));
                continue;
            }
            // add 会再次在班级锁内校验，并完成题单投放与空间重置。
            successStudentIds.add(sid);
            success.add(importItem(row.sourceRow,row.name,row.entryYear,row.classCode,"SUCCESS","已加入拓展班",student));
        }
    }
    private static Map<String,Object> importItem(int sourceRow,String name,String entryYear,String classCode,
            String status,String message,Map<String,Object> student) {
        Map<String,Object> item=new LinkedHashMap<>();
        item.put("row",sourceRow); item.put("name",name); item.put("entryYear",entryYear); item.put("classCode",classCode);
        if (student!=null) { item.put("studentId",number(student.get("student_id"))); item.put("studentNo",value(student.get("student_no"))); }
        item.put("status",status); item.put("message",message);
        return item;
    }
    private static final class ImportRow {
        private final int sourceRow;
        private final String name, entryYear, classCode;
        private ImportRow(int sourceRow,String name,String entryYear,String classCode) {
            this.sourceRow=sourceRow; this.name=name; this.entryYear=entryYear; this.classCode=classCode;
        }
    }
    @Transactional(rollbackFor=Exception.class)
    public void remove(Long id,Long sid) {
        mapper.lock(id); authorized(id,true); mapper.lockStudent(sid);
        if (mapper.removeMember(id,sid)>0) mapper.resetSpace(sid);
    }
    /** 负责人维护本班显示名；只影响拓展班展示，空串清除后回退全局昵称。 */
    @Transactional(rollbackFor=Exception.class)
    public void renameMember(Long id,Long sid,String displayName) {
        mapper.lock(id); authorized(id,true); mapper.lockStudent(sid);
        String name=trim(displayName);
        if (name.length()>30) throw new ServiceException("拓展班内显示名不能超过30个字符");
        if (mapper.updateDisplayName(id,sid,name.isEmpty()?null:name)!=1)
            throw new ServiceException("该学生不在当前拓展班");
    }
    /**
     * 拓展班成员可能来自不同行政班，负责人按本班有效成员名单重置初始密码。
     * 行政班的“学生自助改密锁”只限制学生本人，不影响本入口；仍由密码安全服务写审计并踢旧会话。
     */
    @Transactional(rollbackFor=Exception.class)
    public void resetMemberPassword(Long id,Long sid) {
        mapper.lock(id); authorized(id,true); mapper.lockStudent(sid);
        Map<String,Object> member=null;
        for (Map<String,Object> row : mapper.members(id)) {
            if (sid.equals(number(row.get("student_id")))) { member=row; break; }
        }
        if (member==null) throw new ServiceException("该学生不在当前拓展班");
        Long userId=number(member.get("user_id"));
        if (userId==null) throw new ServiceException("该成员没有可用的登录账号");
        passwordSecurityService.resetStudentPassword(userId,"EXTENSION_RESET","拓展班负责人重置成员密码");
    }
    /** 座位号只在拓展班内使用；班级锁内校验唯一，避免两人对调到同一号。 */
    @Transactional(rollbackFor=Exception.class)
    public void renameSeat(Long id,Long sid,Integer seatNo) {
        mapper.lock(id); authorized(id,true); mapper.lockStudent(sid);
        if (seatNo==null || seatNo<1 || seatNo>999) throw new ServiceException("座位号需为1至999的整数");
        if (mapper.countSeatNo(id,sid,seatNo)>0)
            throw new ServiceException("座位号"+seatNo+"已被本班其他学生占用，请先调整对方座位号");
        if (mapper.updateSeatNo(id,sid,seatNo)!=1)
            throw new ServiceException("该学生不在当前拓展班");
    }
    /** 只允许把本班活跃成员补进当前课；历史课名单已冻结，不能被改写。 */
    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> addLessonMembers(Long id,Long lessonId,List<Long> studentIds) {
        mapper.lock(id); authorized(id,true);
        if (studentIds==null || studentIds.isEmpty() || studentIds.size()>200)
            throw new ServiceException("请选择1至200名学生");
        Map<String,Object> lesson=mapper.lesson(lessonId);
        if (lesson==null || !id.equals(number(lesson.get("extension_class_id"))) || !"extension".equals(lesson.get("lesson_scope")))
            throw denied("课程不属于该拓展班");
        Map<String,Object> current=mapper.currentLesson(id);
        if (current==null || !lessonId.equals(number(current.get("lesson_id"))))
            throw new ServiceException("只能给当前拓展课补充学生");
        mapper.clearInactiveMembers();
        // 成员行已经过滤停用/删除账号，这里用一次查询构建“活跃成员 -> 学校”映射，避免逐个查库。
        Map<Long,Long> active=new LinkedHashMap<>();
        List<Map<String,Object>> members=mapper.members(id);
        if (members!=null) for (Map<String,Object> member : members) {
            Long memberId=number(member.get("student_id"));
            if (memberId!=null) active.put(memberId,number(member.get("dept_id")));
        }
        Set<Long> unique=new LinkedHashSet<>();
        for (Long sid : studentIds) if (sid!=null) unique.add(sid);
        if (unique.isEmpty()) throw new ServiceException("请选择1至200名学生");
        int added=0;
        for (Long sid : unique) {
            Long deptId=active.get(sid);
            if (deptId==null) throw new ServiceException("只能补充当前拓展班的活跃成员");
            // INSERT IGNORE 让重复点击保持幂等，只统计真正新增的名单行。
            added+=mapper.addLessonMember(lessonId,sid,deptId);
        }
        Map<String,Object> result=new HashMap<>(); result.put("added",added); return result;
    }
    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> createLesson(Long id,Map<String,Object> request) {
        mapper.lock(id); Map<String,Object> group=authorized(id,true);
        Map<String,Object> row=new HashMap<>(); row.put("id",id); row.put("entryYear",group.get("entry_year"));
        row.put("classCode",group.get("class_code")); row.put("ownerId",group.get("owner_user_id"));
        row.put("deptId",group.get("dept_id")); row.put("createBy",SecurityUtils.getUsername());
        row.put("lessonTitle",text(request,"lessonTitle",100,true)); row.put("remark",text(request,"remark",500,false));
        try { row.put("lessonDate",LocalDate.parse(text(request,"lessonDate",10,true)).toString()); }
        catch (RuntimeException ex) { throw new ServiceException("请选择有效课程日期"); }
        mapper.insertLesson(row); mapper.snapshot(id,number(row.get("lessonId"))); mapper.assign(row);
        return mapper.currentLesson(id);
    }
    public Map<String,Object> dashboard(Long id) {
        Map<String,Object> group=authorized(id,false); Map<String,Object> result=new HashMap<>();
        Map<String,Object> lesson=mapper.currentLesson(id);
        List<Map<String,Object>> roster=lesson==null ? Collections.emptyList() : mapper.roster(number(lesson.get("lesson_id")));
        String schoolType=schoolTypeOf(number(group.get("dept_id")));
        decorateMemberRows(roster,schoolType);
        result.put("currentLesson",lesson); result.put("roster",roster); result.put("total",roster.size());
        result.put("checkedIn",roster.stream().filter(row -> row.get("checkin_time")!=null).count());
        // 当前课快照创建后新加入/未进快照的活跃成员，教师可在签到页直接补进当前课。
        List<Map<String,Object>> absent=new ArrayList<>();
        if (lesson!=null) {
            Set<Long> present=new HashSet<>();
            for (Map<String,Object> row : roster) { Long sid=number(row.get("student_id")); if (sid!=null) present.add(sid); }
            List<Map<String,Object>> members=mapper.members(id);
            if (members!=null) {
                decorateMemberRows(members,schoolType);
                for (Map<String,Object> row : members) {
                    Long sid=number(row.get("student_id"));
                    if (sid!=null && present.contains(sid)) continue;
                    row.put("checkin_time",null);
                    absent.add(row);
                }
            }
        }
        result.put("absentMembers",absent);
        result.put("lessons",mapper.lessons(id));
        return result;
    }
    public Map<String,Object> legacy(Long id) {
        authorized(id,false); Map<String,Object> result=new HashMap<>();
        result.put("lessons",mapper.lessons(id)); result.put("plans",mapper.plans(id)); return result;
    }
    public List<Map<String,Object>> roster(Long id,Long lessonId) {
        Map<String,Object> group=authorized(id,false);
        Map<String,Object> lesson=mapper.lesson(lessonId);
        if (lesson==null || !id.equals(number(lesson.get("extension_class_id")))) throw denied("课程不属于该拓展班");
        List<Map<String,Object>> rows=mapper.roster(lessonId);
        decorateMemberRows(rows,schoolTypeOf(number(group.get("dept_id"))));
        return rows;
    }
    public BizStudent student() {
        BizStudent student=studentMapper.selectBizStudentByUserId(SecurityUtils.getUserId());
        if (student==null) throw denied("当前账号不是学生");
        return student;
    }
    public Map<String,Object> membership(BizStudent student) {
        Map<String,Object> row=mapper.membership(student.getStudentId());
        if (row!=null && !student.getDeptId().equals(number(row.get("dept_id")))) throw denied("拓展班学校不匹配");
        return row;
    }
    public Map<String,Object> context() {
        BizStudent student=student(); Map<String,Object> result=new HashMap<>();
        result.put("regularLabel",student.getEntryYear()+"级"+student.getClassCode()+"班");
        SysDept dept=deptMapper.selectDeptById(student.getDeptId());
        if (dept!=null && dept.getSchoolType()!=null) {
            try { result.put("regularLabel",AcademicYearUtils.resolveGradeName(student.getEntryYear(),dept.getSchoolType(),LocalDate.now())+"（"+student.getClassCode()+"）班"); } catch (RuntimeException ignored) { }
        }
        Map<String,Object> group=membership(student); result.put("extensionClass",group);
        result.putAll(mapper.preference(student.getStudentId()));
        if (group==null) result.put("space_pref","regular");
        return result;
    }
    @Transactional(rollbackFor=Exception.class)
    public void saveSpace(String space) {
        if (!"regular".equals(space) && !"extension".equals(space)) throw new ServiceException("学习空间无效");
        BizStudent student=student(); Map<String,Object> group=membership(student);
        if (group!=null) mapper.lock(number(group.get("extension_class_id")));
        if ("extension".equals(space) && mapper.lockMembership(student.getStudentId())==null) throw denied("你已不在该拓展班");
        mapper.saveSpace(student.getStudentId(),space);
    }
    public Map<String,Object> home() {
        BizStudent student=student(); Map<String,Object> group=membership(student);
        if (group==null) throw denied("你已不在该拓展班");
        Long id=number(group.get("extension_class_id")); Map<String,Object> result=new HashMap<>();
        Map<String,Object> lesson=mapper.currentLesson(id);
        result.put("extensionClass",group); result.put("currentLesson",lesson);
        result.put("eligible",lesson!=null && mapper.inSnapshot(number(lesson.get("lesson_id")),student.getStudentId())>0);
        List<Map<String,Object>> history=mapper.history(student.getStudentId(),id); result.put("history",history);
        if (lesson!=null) for (Map<String,Object> row:mapper.roster(number(lesson.get("lesson_id")))) {
            if (student.getStudentId().equals(number(row.get("student_id")))) result.put("checkinTime",row.get("checkin_time"));
        }
        return result;
    }
    /** 在签到事务内持有班级锁；成员移出或新课替换不能与鉴权穿插。 */
    public boolean extensionCheckin(BizStudent student,Long lessonId) {
        Map<String,Object> lesson=mapper.lesson(lessonId);
        if (lesson==null || "regular".equals(lesson.get("lesson_scope"))) return false;
        if (!"extension".equals(lesson.get("lesson_scope"))) throw denied("历史拓展课不能签到");
        Long id=number(lesson.get("extension_class_id")); mapper.lock(id);
        Map<String,Object> group=mapper.lockMembership(student.getStudentId()),current=mapper.currentLessonForUpdate(id);
        if (group==null || !id.equals(number(group.get("extension_class_id"))) || current==null ||
            !lessonId.equals(number(current.get("lesson_id"))) || mapper.inSnapshot(lessonId,student.getStudentId())==0)
            throw denied("只能由本课名单中的在班学生签到当前拓展课");
        return true;
    }
    private String requireSchoolType(Long deptId) {
        SysDept dept=deptMapper.selectDeptById(deptId);
        String schoolType=dept==null?null:trim(dept.getSchoolType());
        if (!validSchoolType(schoolType)) throw new ServiceException("当前学校未设置有效学段，无法校验在读学生");
        return schoolType;
    }
    private static boolean validSchoolType(String schoolType) {
        return AcademicYearUtils.PRIMARY_SCHOOL.equals(schoolType)
                || AcademicYearUtils.JUNIOR_HIGH_SCHOOL.equals(schoolType)
                || AcademicYearUtils.SENIOR_HIGH_SCHOOL.equals(schoolType);
    }
    /** 当前学年仍在读的入学年份；小学 6 届、初中和高中各 3 届。 */
    private static List<String> validEntryYears(String schoolType,int academicStartYear) {
        int duration;
        if (AcademicYearUtils.PRIMARY_SCHOOL.equals(schoolType)) duration=6;
        else if (AcademicYearUtils.JUNIOR_HIGH_SCHOOL.equals(schoolType)) duration=3;
        else if (AcademicYearUtils.SENIOR_HIGH_SCHOOL.equals(schoolType)) duration=3;
        else return Collections.emptyList();
        List<String> years=new ArrayList<>(duration);
        for (int year=academicStartYear-duration+1;year<=academicStartYear;year++) years.add(String.valueOf(year));
        return years;
    }
    private static String schoolTypeName(String schoolType) {
        if (AcademicYearUtils.PRIMARY_SCHOOL.equals(schoolType)) return "小学";
        if (AcademicYearUtils.JUNIOR_HIGH_SCHOOL.equals(schoolType)) return "初中";
        if (AcademicYearUtils.SENIOR_HIGH_SCHOOL.equals(schoolType)) return "高中";
        return null;
    }
    private String schoolTypeOf(Long deptId) {
        if (deptId==null) return null;
        SysDept dept=deptMapper.selectDeptById(deptId);
        return dept==null?null:trim(dept.getSchoolType());
    }
    /** 年级名称按当前学年换算；解析失败时回退原始“入学年份+班号”，名单仍可正常展示。 */
    private static void decorateMemberRows(List<Map<String,Object>> rows,String schoolType) {
        if (rows==null) return;
        for (Map<String,Object> row : rows) decorateMemberRow(row,schoolType);
    }
    private static void decorateMemberRow(Map<String,Object> row,String schoolType) {
        String entryYear=value(row.get("entry_year")), classCode=value(row.get("class_code"));
        String gradeName="";
        if (schoolType!=null && !schoolType.isEmpty()) {
            try { gradeName=value(AcademicYearUtils.resolveGradeName(entryYear,schoolType,LocalDate.now())); }
            catch (RuntimeException ignored) { }
        }
        // “未知年级”表示入学年份本身无效，与解析失败同样回退，避免页面出现“未知年级1班”。
        if ("未知年级".equals(gradeName)) gradeName="";
        row.put("grade_name",gradeName);
        row.put("class_label",gradeName.isEmpty()?entryYear+"级"+classCode+"班":gradeName+classCode+"班");
    }
    /** 学校昵称常带“21刘洋”“12 赖林乐”这类序号前缀；导入比对前统一去掉前导数字和空白。 */
    private static String normalizeName(String name) {
        return name==null?"":name.replaceFirst("^[\\d\\s]+","").trim();
    }
    private static String optionalEntryYear(String value) {
        String year=trim(value);
        if (year.isEmpty()) return null;
        if (!year.matches("\\d{4}")) throw new ServiceException("入学年份需填写四位数字");
        return year;
    }
    private static String optionalClassCode(String value) {
        String code=trim(value);
        if (code.isEmpty()) return null;
        if (code.length()>30) throw new ServiceException("班级编号不能超过30个字符");
        return code;
    }
    private static String normalizeEntryYear(String value) {
        String year=trim(value);
        return year.matches("\\d{4}\\.0+")?year.substring(0,4):year;
    }
    private static String normalizeClassCode(String value) {
        String code=trim(value); int dot=code.indexOf('.');
        if (dot>0 && code.substring(0,dot).matches("\\d+") && code.substring(dot).matches("\\.0+")) return code.substring(0,dot);
        return code;
    }
    private static String trim(String value) { return value==null?"":value.trim(); }
    private static String value(Object value) { return value==null?"":String.valueOf(value).trim(); }
    private static String rowKey(String name,String entryYear,String classCode) {
        return name+"\u0000"+entryYear+"\u0000"+classCode;
    }
    private static Integer parseInt(String value) {
        if (value==null || !value.matches("\\d{1,9}")) return null;
        return Integer.valueOf(value);
    }
    public static Long number(Object value) { return value==null ? null : Long.valueOf(String.valueOf(value)); }
    private static String text(Map<String,Object> row,String key,int max,boolean required) {
        String value=row.get(key)==null ? "" : String.valueOf(row.get(key)).trim();
        if ((required && value.isEmpty()) || value.length()>max) throw new ServiceException("请填写有效的"+("className".equals(key)?"班级名称":key));
        return value;
    }
    private static ServiceException denied(String message) { return new ServiceException(message,403); }
}
