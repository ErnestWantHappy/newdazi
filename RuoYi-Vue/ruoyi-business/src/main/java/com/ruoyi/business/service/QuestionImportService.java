package com.ruoyi.business.service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Semaphore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.business.domain.BizQuestionContext;
import com.ruoyi.business.domain.QuestionMedia;
import com.ruoyi.business.mapper.BizQuestionContextMapper;
import com.ruoyi.business.service.QuestionWorkbookReader.*;
import com.ruoyi.business.utils.QuestionMediaCodec;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;

/** 持久化预览和正式题库分离；只有确认事务成功才出现正式题目与情境。 */
@Service
public class QuestionImportService {
    private static final Semaphore PARSING = new Semaphore(2);
    @Autowired private QuestionMediaStore store;
    @Autowired private QuestionWorkbookReader reader;
    @Autowired private QuestionImageService images;
    @Autowired private IBizQuestionService questions;
    @Autowired private BizQuestionContextMapper contextMapper;

    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> upload(MultipartFile file,String requestId,boolean allowDuplicate) throws IOException {
        requireKey(requestId);
        if(file==null||file.isEmpty()||file.getSize()>QuestionWorkbookReader.MAX_FILE)throw new ServiceException("请选择不超过50MB的Excel文件");
        String name=file.getOriginalFilename()==null?"题库.xlsx":file.getOriginalFilename();
        if(name.length()>255||!name.toLowerCase(Locale.ROOT).matches(".*\\.(xls|xlsx)$"))throw new ServiceException("请选择xls或xlsx文件");
        if(!PARSING.tryAcquire())throw new ServiceException("当前正在识别其他文件，请稍后再试，尚未创建题目");
        try {
            byte[] bytes=file.getBytes();String hash=QuestionMediaCodec.hash(bytes);Long owner=SecurityUtils.getUserId();
            if(!allowDuplicate){Map<String,Object> prior=store.one("select batch_id from biz_question_import_batch where owner_id=? and file_hash=? and state='COMMITTED' order by batch_id desc limit 1",owner,hash);if(prior!=null){Map<String,Object> r=detail(QuestionMediaStore.number(prior.get("batch_id")));r.put("alreadyImported",true);return r;}}
            int inserted=store.jdbc().update("insert ignore into biz_question_import_batch(owner_id,request_id,file_hash,original_name,state) values(?,?,?,?,'PARSING')",owner,requestId,hash,name);
            Map<String,Object> batch=store.one("select * from biz_question_import_batch where owner_id=? and request_id=? for update",owner,requestId);
            if(!hash.equals(batch.get("file_hash")))throw new ServiceException("该上传请求对应其他文件，请重新选择");
            long id=QuestionMediaStore.number(batch.get("batch_id"));
            if(inserted==0)return detail(id);
            Result result=reader.read(bytes);
            Map<String,String> dedup=new HashMap<>();
            for(RowDraft row:result.rows) {
                QuestionMedia media=row.question.getMedia();
                if(row.contextMedia==null)row.contextMedia=new QuestionMedia();
                for(Picture picture:row.pictures) {
                    String key=QuestionMediaCodec.hash(picture.bytes), imageId=dedup.get(key);
                    try {
                        // 可修正的格式错误在进入上传事务代理前识别，避免整批被标成只回滚。
                        QuestionImageService.inspect(picture.bytes);
                        if(imageId==null){imageId=String.valueOf(images.saveBytes(picture.bytes).get("imageId"));dedup.put(key,imageId);}
                        int occupied="context".equals(picture.slot)?row.contextMedia.stem.size():"stem".equals(picture.slot)?media.stem.size():media.options.get(picture.slot).size();
                        int limit=("context".equals(picture.slot)||"stem".equals(picture.slot))?3:1;
                        if(occupied>=limit) picture.reason="该位置图片超过上限，请移到其他位置或不导入此图";
                        if(picture.reason!=null) {
                            // 同一图片字节可能出现在多个位置，pendingId 用于稳定区分每个待确认位置。
                            String pendingId=row.sourceKey+":"+(row.pendingImages.size()+1);
                            row.pendingImages.add(new PendingImage(pendingId,imageId,picture.slot,picture.reason));
                        }
                        else if("context".equals(picture.slot)) row.contextMedia.stem.add(new QuestionMedia.ImageRef(imageId));
                        else addImage(media,picture.slot,imageId);
                    }catch(ServiceException ex){row.issues.add(new Issue(picture.slot,ex.getMessage()));}
                }
                row.question.setMedia(media);
                store.insert("insert into biz_question_import_item(batch_id,source_key,sheet_name,source_row,draft_json,issues_json) values(?,?,?,?,?,?)",id,row.sourceKey,row.sheetName,row.sourceRow,QuestionMediaCodec.write(row),QuestionMediaCodec.write(validation(row)));
            }
            Map<String,Object> global=new LinkedHashMap<>();global.put("messages",new ArrayList<>(new LinkedHashSet<>(result.globalIssues)));global.put("reviewed",result.globalIssues.isEmpty());
            store.jdbc().update("update biz_question_import_batch set state='REVIEW',question_count=?,image_count=?,issues_json=?,update_time=now() where batch_id=?",result.rows.size(),result.imageCount,QuestionMediaCodec.write(global),id);
            return detail(id);
        } finally {PARSING.release();}
    }

    public Map<String,Object> detail(Long id) {
        Map<String,Object> batch=requireBatch(id,false);
        Map<String,Object> r=new LinkedHashMap<>();r.put("batchId",String.valueOf(id));r.put("state",batch.get("state"));r.put("revision",batch.get("revision"));r.put("fileName",batch.get("original_name"));r.put("imageCount",batch.get("image_count"));
        r.put("createTime",batch.get("create_time"));r.put("issues",jsonMap((String)batch.get("issues_json")));
        List<Map<String,Object>> rawItems=store.jdbc().queryForList("select * from biz_question_import_item where batch_id=? order by item_id",id);
        List<RowDraft> drafts=new ArrayList<>(rawItems.size());
        List<Boolean> includedFlags=new ArrayList<>(rawItems.size());
        for(Map<String,Object> item:rawItems) {
            drafts.add(draft(item));
            includedFlags.add(((Number)item.get("included")).intValue()==1);
        }
        Map<Integer,List<String>> contextErrors=validateContextGroups(drafts,includedFlags);

        List<Map<String,Object>> rows=new ArrayList<>();int valid=0,included=0;
        for(int i=0;i<rawItems.size();i++) {
            Map<String,Object> item=rawItems.get(i);
            RowDraft draft=drafts.get(i);
            List<String> errors=validation(draft);
            List<String> ctxErrs=contextErrors.get(i);
            if(ctxErrs!=null)errors.addAll(ctxErrs);
            boolean use=includedFlags.get(i);
            Map<String,Object> row=new LinkedHashMap<>();row.put("itemId",String.valueOf(item.get("item_id")));row.put("draft",draft);row.put("errors",errors);row.put("included",use);row.put("questionId",item.get("question_id"));rows.add(row);
            if(use){included++;if(errors.isEmpty())valid++;}
        }
        r.put("items",rows);r.put("questionCount",rows.size());r.put("includedCount",included);r.put("validCount",valid);r.put("errorCount",included-valid);
        if(batch.get("result_json")!=null)try{r.put("result",QuestionMediaCodec.JSON.readValue((String)batch.get("result_json"),Map.class));}catch(IOException ex){throw new ServiceException("导入结果异常，请联系管理员");}
        return r;
    }

    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> patch(Long id,Long itemId,Patch request) {
        Map<String,Object> batch=requireReview(id,request.expectedRevision);
        Map<String,Object> item=store.one("select * from biz_question_import_item where item_id=? and batch_id=? for update",itemId,id);
        if(item==null)throw new ServiceException("本批次不存在此题目");
        RowDraft row=draft(item);
        if(request.question!=null) {
            if(request.question.getQuestionId()!=null)throw new ServiceException("预览只能创建新题，不能覆盖题库题目");
            row.question=request.question;
            row.question.setMedia(QuestionMediaCodec.normalize(row.question.getMedia()));
            if(request.resolvedFields!=null)row.issues.removeIf(issue->request.resolvedFields.contains(issue.field));
        }
        if(request.contextKey!=null) {
            String normalized=request.contextKey.trim().toUpperCase(Locale.ROOT);
            row.contextKey=normalized.isEmpty()?null:normalized;
        }
        if(request.contextTitle!=null) row.contextTitle=request.contextTitle.trim().isEmpty()?null:request.contextTitle.trim();
        if(request.contextContent!=null) row.contextContent=request.contextContent.trim().isEmpty()?null:request.contextContent.trim();
        if(request.contextMedia!=null) row.contextMedia=QuestionMediaCodec.normalize(request.contextMedia);
        if(row.contextMedia==null) row.contextMedia=new QuestionMedia();

        if(request.placements!=null) for(Placement placement:request.placements) {
            PendingImage pending=pending(row,placement);
            if(pending==null)throw new ServiceException("待分配图片已变化，请刷新本题");
            if(!placement.discard) {
                long targetId=placement.targetItemId==null?itemId:placement.targetItemId;
                if(targetId==itemId){
                    if("context".equals(placement.slot)) addContextImage(row.contextMedia,placement.imageId);
                    else { QuestionMedia m=row.question.getMedia();addImage(m,placement.slot,placement.imageId);row.question.setMedia(m); }
                }
                else {
                    Map<String,Object> target=store.one("select * from biz_question_import_item where item_id=? and batch_id=? for update",targetId,id);
                    if(target==null)throw new ServiceException("目标题目不属于本批次");
                    RowDraft other=draft(target);
                    if("context".equals(placement.slot)) {
                        if(other.contextMedia==null)other.contextMedia=new QuestionMedia();
                        addContextImage(other.contextMedia,placement.imageId);
                    } else {
                        QuestionMedia m=other.question.getMedia();addImage(m,placement.slot,placement.imageId);other.question.setMedia(m);
                    }
                    // 目标题原有图片也重新走一遍授权，避免跨题移动绕过完整草稿校验。
                    for(Long image:QuestionMediaCodec.ids(other.question.getMedia())) images.readable(image,null,null,null,id);
                    if(other.contextMedia!=null) for(Long image:QuestionMediaCodec.ids(other.contextMedia)) images.readable(image,null,null,null,id);
                    writeItem(targetId,other);
                }
            }
            row.pendingImages.remove(pending);
        }
        // 用户提供的图片必须是本人的真实暂存/已保留图，不能借草稿注入他人ID。
        for(Long image:QuestionMediaCodec.ids(row.question.getMedia())) images.readable(image,null,null,null,id);
        for(Long image:QuestionMediaCodec.ids(row.contextMedia)) images.readable(image,null,null,null,id);
        writeItem(itemId,row);
        if(request.included!=null)store.jdbc().update("update biz_question_import_item set included=? where item_id=?",request.included?1:0,itemId);
        store.jdbc().update("update biz_question_import_batch set revision=revision+1,update_time=now() where batch_id=?",id);
        return detail(id);
    }

    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> reviewGlobal(Long id,Long revision) {
        Map<String,Object> batch=requireReview(id,revision);Map<String,Object> global=jsonMap((String)batch.get("issues_json"));global.put("reviewed",true);
        store.jdbc().update("update biz_question_import_batch set issues_json=?,revision=revision+1,update_time=now() where batch_id=?",QuestionMediaCodec.write(global),id);
        return detail(id);
    }

    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> confirm(Long id,Long expectedRevision) {
        Map<String,Object> batch=requireBatch(id,true);
        if("COMMITTED".equals(batch.get("state")))return detail(id);
        if(!"REVIEW".equals(batch.get("state"))||expectedRevision==null||QuestionMediaStore.number(batch.get("revision"))!=expectedRevision)throw new ServiceException("预览已变化或失效，请刷新后确认");
        if(!Boolean.TRUE.equals(jsonMap((String)batch.get("issues_json")).get("reviewed")))throw new ServiceException("请先核对文件中的特殊图片提示");
        List<Map<String,Object>> items=store.jdbc().queryForList("select * from biz_question_import_item where batch_id=? and included=1 order by item_id for update",id);
        if(items.isEmpty())throw new ServiceException("请至少保留一道题目");
        List<RowDraft> checkedList=new ArrayList<>(items.size());
        List<Boolean> includedFlags=new ArrayList<>(items.size());
        for(Map<String,Object> item:items) {
            checkedList.add(draft(item));
            includedFlags.add(Boolean.TRUE);
        }
        Map<Integer,List<String>> contextErrors=validateContextGroups(checkedList,includedFlags);
        for(int i=0;i<items.size();i++){
            List<String> errors=validation(checkedList.get(i));
            if(contextErrors.containsKey(i))errors.addAll(contextErrors.get(i));
            if(!errors.isEmpty())throw new ServiceException("Excel第"+items.get(i).get("source_row")+"行尚未修正："+String.join("；",errors));
        }

        // 先按本批次临时情境组号/独立情境新建全局唯一 context_id，彻底隔离跨老师/跨批次编号。
        Long owner=SecurityUtils.getUserId();
        String username=SecurityUtils.getUsername();
        Map<String,ResolvedContext> groupContexts=resolveContexts(checkedList);
        Map<String,Long> createdContextIds=new HashMap<>();
        Map<String,Integer> groupOrders=new HashMap<>();
        for(Map.Entry<String,ResolvedContext> entry:groupContexts.entrySet()) {
            ResolvedContext rc=entry.getValue();
            BizQuestionContext ctx=new BizQuestionContext();
            ctx.setTitle(rc.title);
            ctx.setContent(rc.content);
            ctx.setMedia(rc.media);
            ctx.setCreatorId(owner);
            ctx.setCreateBy(username);
            images.bindContext(ctx,null);
            contextMapper.insertContext(ctx);
            createdContextIds.put(entry.getKey(),ctx.getContextId());
            groupOrders.put(entry.getKey(),1);
        }

        List<Long> ids=new ArrayList<>();
        for(int i=0;i<items.size();i++) {
            Map<String,Object> item=items.get(i);
            RowDraft checked=checkedList.get(i);
            BizQuestion q=checked.question;q.setQuestionId(null);q.allowMediaSave();
            String token=contextToken(checked,i);
            if(token!=null && createdContextIds.containsKey(token)) {
                q.setContextId(createdContextIds.get(token));
                int order=groupOrders.get(token);
                q.setContextOrder(order);
                groupOrders.put(token,order+1);
            }
            images.bind(q,null);
            if(questions.insertBizQuestion(q)!=1)throw new ServiceException("题目写入失败，整批未导入，可重试");
            ids.add(q.getQuestionId());store.jdbc().update("update biz_question_import_item set question_id=? where item_id=?",q.getQuestionId(),item.get("item_id"));
        }
        Map<String,Object> result=new LinkedHashMap<>();result.put("questionIds",ids);result.put("importedCount",ids.size());result.put("excludedCount",((Number)batch.get("question_count")).intValue()-ids.size());
        result.put("contextCount",createdContextIds.size());
        store.jdbc().update("update biz_question_import_batch set state='COMMITTED',result_json=?,update_time=now() where batch_id=?",QuestionMediaCodec.write(result),id);
        return detail(id);
    }

    public List<Map<String,Object>> recent() {
        return store.jdbc().queryForList("select batch_id as batchId,original_name as fileName,state,question_count as questionCount,create_time as createTime from biz_question_import_batch where owner_id=? order by batch_id desc limit 20",SecurityUtils.getUserId());
    }
    public List<Long> resultIds(Long id) {
        Map<String,Object> b=requireBatch(id,false);if(!"COMMITTED".equals(b.get("state")))throw new ServiceException("本批题目尚未正式导入");
        List<Long> ids=new ArrayList<>();for(Map<String,Object> r:store.jdbc().queryForList("select question_id from biz_question_import_item where batch_id=? and question_id is not null order by item_id",id))ids.add(QuestionMediaStore.number(r.get("question_id")));return ids;
    }

    /**
     * 校验同一批次内情境组号与情境材料的一致性，防止复制题目时漏改组号导致串组。
     */
    public static Map<Integer,List<String>> validateContextGroups(List<RowDraft> drafts, List<Boolean> includedFlags) {
        Map<Integer,List<String>> errors=new HashMap<>();
        Map<String,List<Integer>> byKey=new LinkedHashMap<>();
        for(int i=0;i<drafts.size();i++) {
            if(includedFlags!=null && !Boolean.TRUE.equals(includedFlags.get(i)))continue;
            RowDraft row=drafts.get(i);
            String key=normalizeContextKey(row.contextKey);
            if(key!=null) {
                if(!"choice".equals(row.question.getQuestionType())) {
                    errors.computeIfAbsent(i,k->new ArrayList<>()).add("目前仅选择题支持情境分组绑定");
                    continue;
                }
                byKey.computeIfAbsent(key,k->new ArrayList<>()).add(i);
            }
        }
        for(Map.Entry<String,List<Integer>> entry:byKey.entrySet()) {
            String key=entry.getKey();
            List<Integer> indices=entry.getValue();
            String firstContent=null;
            String firstMediaSig=null;
            boolean hasAnyBody=false;
            for(int idx:indices) {
                RowDraft row=drafts.get(idx);
                String content=QuestionMediaCodec.empty(row.contextContent).trim();
                String mediaSig=contextMediaSignature(row.contextMedia);
                if(!content.isEmpty() || !mediaSig.isEmpty()) hasAnyBody=true;
                if(!content.isEmpty()) {
                    if(firstContent==null) firstContent=content;
                    else if(!firstContent.equals(content)) {
                        errors.computeIfAbsent(idx,k->new ArrayList<>()).add("同组号「"+key+"」下存在不一致的情境材料，请核对是否漏改组号");
                    }
                }
                if(!mediaSig.isEmpty()) {
                    if(firstMediaSig==null) firstMediaSig=mediaSig;
                    else if(!firstMediaSig.equals(mediaSig)) {
                        errors.computeIfAbsent(idx,k->new ArrayList<>()).add("同组号「"+key+"」下存在不一致的情境图片，请核对是否漏改组号");
                    }
                }
            }
            if(!hasAnyBody) {
                for(int idx:indices) {
                    errors.computeIfAbsent(idx,k->new ArrayList<>()).add("情境组「"+key+"」缺少情境材料或情境图片");
                }
            }
        }
        return errors;
    }

    private static Map<String,ResolvedContext> resolveContexts(List<RowDraft> drafts) {
        Map<String,ResolvedContext> map=new LinkedHashMap<>();
        for(int i=0;i<drafts.size();i++) {
            RowDraft row=drafts.get(i);
            String token=contextToken(row,i);
            if(token==null)continue;
            ResolvedContext rc=map.computeIfAbsent(token,k->new ResolvedContext());
            if(rc.title==null && row.contextTitle!=null && !row.contextTitle.trim().isEmpty()) rc.title=row.contextTitle.trim();
            if(rc.content==null && row.contextContent!=null && !row.contextContent.trim().isEmpty()) rc.content=row.contextContent.trim();
            if((rc.media==null || rc.media.stem.isEmpty()) && row.contextMedia!=null && !row.contextMedia.stem.isEmpty()) rc.media=QuestionMediaCodec.normalize(row.contextMedia);
        }
        for(ResolvedContext rc:map.values()) {
            if(rc.content==null)rc.content="";
            if(rc.media==null)rc.media=new QuestionMedia();
        }
        return map;
    }

    private static String contextToken(RowDraft row, int index) {
        if(!"choice".equals(row.question.getQuestionType()))return null;
        String key=normalizeContextKey(row.contextKey);
        if(key!=null)return "KEY:"+key;
        String content=QuestionMediaCodec.empty(row.contextContent).trim();
        String mediaSig=contextMediaSignature(row.contextMedia);
        if(!content.isEmpty() || !mediaSig.isEmpty())return "SINGLE:"+index;
        return null;
    }

    private static String normalizeContextKey(String key) {
        if(key==null)return null;
        String t=key.trim().toUpperCase(Locale.ROOT);
        return t.isEmpty()?null:t;
    }

    private static String contextMediaSignature(QuestionMedia media) {
        if(media==null || media.stem==null || media.stem.isEmpty())return "";
        List<String> ids=new ArrayList<>();
        for(QuestionMedia.ImageRef ref:media.stem) if(ref!=null && ref.imageId!=null) ids.add(ref.imageId);
        return String.join(",",ids);
    }

    private static class ResolvedContext {
        String title;
        String content;
        QuestionMedia media;
    }

    private Map<String,Object> requireReview(Long id,Long revision) {
        Map<String,Object> b=requireBatch(id,true);
        if(!"REVIEW".equals(b.get("state")))throw new ServiceException("本批次已完成或失效，不能继续修改");
        if(revision==null||QuestionMediaStore.number(b.get("revision"))!=revision)throw new ServiceException("预览已在其他窗口变化，请刷新后再修正");return b;
    }
    private Map<String,Object> requireBatch(Long id,boolean lock) {
        Map<String,Object> b=store.one("select * from biz_question_import_batch where batch_id=?"+(lock?" for update":""),id);
        if(b==null||!SecurityUtils.getUserId().equals(QuestionMediaStore.number(b.get("owner_id"))))throw new ServiceException("无权读取该导入批次",403);
        if(!"COMMITTED".equals(b.get("state"))&&store.count("select count(*) from biz_question_import_batch where batch_id=? and create_time < date_sub(now(),interval 7 day)",id)>0)throw new ServiceException("导入预览已过期，请重新上传Excel");return b;
    }
    private RowDraft draft(Map<String,Object> item) {
        try{return QuestionMediaCodec.JSON.readValue((String)item.get("draft_json"),RowDraft.class);}catch(IOException ex){throw new ServiceException("预览内容异常，请重新上传");}
    }
    private void writeItem(long id,RowDraft row){store.jdbc().update("update biz_question_import_item set draft_json=?,issues_json=? where item_id=?",QuestionMediaCodec.write(row),QuestionMediaCodec.write(validation(row)),id);}
    public static List<String> validation(RowDraft row) {
        List<String> result=new ArrayList<>();for(Issue issue:row.issues)result.add(issue.message);
        if(!row.pendingImages.isEmpty())result.add("还有"+row.pendingImages.size()+"张图片需要确认所属位置");
        BizQuestion q=row.question;
        if("choice".equals(q.getQuestionType()))result.addAll(QuestionMediaCodec.validate(q,false));
        else if("judgment".equals(q.getQuestionType())) {
            String a=QuestionMediaCodec.empty(q.getAnswer()).trim();
            if(java.util.Arrays.asList("正确","对","1","TRUE","T","true","t").contains(a))q.setAnswer("T");
            else if(java.util.Arrays.asList("错误","错","0","FALSE","F","false","f").contains(a))q.setAnswer("F");
            result.addAll(QuestionMediaCodec.validate(q,false));
        } else {
            if(QuestionMediaCodec.empty(q.getQuestionContent()).trim().isEmpty())result.add("题目内容不能为空");
            if(QuestionMediaCodec.hasImages(q.getMediaJson()))result.add("仅支持选择题和判断题配图");
            if("typing".equals(q.getQuestionType())) {
                if(q.getTypingDuration()!=null && (q.getTypingDuration()<1 || q.getTypingDuration()>120)) {
                    result.add("打字时长请填写1到120之间的整数，或留空自动计算");
                }
            } else {
                result.add("仅支持选择/判断/打字题，操作题请在题库新增");
            }
        }
        return result;
    }
    private static void addImage(QuestionMedia media,String slot,String id) {
        List<QuestionMedia.ImageRef> refs="stem".equals(slot)?media.stem:media.options.get(slot);
        if(refs==null)throw new ServiceException("请选择题干或选项A、B、C、D");
        if(refs.size()>=("stem".equals(slot)?3:1))throw new ServiceException("该位置图片已满，请先移除原图");
        refs.add(new QuestionMedia.ImageRef(id));
    }
    private static void addContextImage(QuestionMedia media,String id) {
        if(media.stem.size()>=3)throw new ServiceException("情境图片最多3张，请先移除原图");
        media.stem.add(new QuestionMedia.ImageRef(id));
    }
    private static PendingImage pending(RowDraft row,Placement placement) {
        if(placement.pendingId!=null && !placement.pendingId.isEmpty()) {
            PendingImage exact=row.pendingImages.stream().filter(p->placement.pendingId.equals(p.pendingId)).findFirst().orElse(null);
            return exact!=null && Objects.equals(exact.imageId,placement.imageId)?exact:null;
        }
        // 旧预览没有 pendingId：图片唯一时兼容；同图重复时只接受原位置唯一匹配，歧义则要求刷新。
        List<PendingImage> same=new ArrayList<>();
        for(PendingImage p:row.pendingImages) if(Objects.equals(p.imageId,placement.imageId)) same.add(p);
        if(same.size()==1) return same.get(0);
        if(same.size()>1 && placement.slot!=null) {
            List<PendingImage> bySlot=new ArrayList<>();
            for(PendingImage p:same) if(placement.slot.equals(p.slot)) bySlot.add(p);
            if(bySlot.size()==1) return bySlot.get(0);
        }
        return null;
    }
    @SuppressWarnings("unchecked") private Map<String,Object> jsonMap(String json) {
        if(json==null)return new LinkedHashMap<>();try{return QuestionMediaCodec.JSON.readValue(json,Map.class);}catch(IOException ex){throw new ServiceException("导入状态异常，请重新打开");}
    }
    private void requireKey(String key){if(key==null||!key.matches("[A-Za-z0-9_-]{8,64}"))throw new ServiceException("上传请求无效，请重新打开导入窗口");}
    public static class Patch {
        public Long expectedRevision;public BizQuestion question;public List<String> resolvedFields;public List<Placement> placements;public Boolean included;
        public String contextKey,contextTitle,contextContent;
        public QuestionMedia contextMedia;
    }
    public static class Placement {public String pendingId,imageId,slot;public Long targetItemId;public boolean discard;}
}
