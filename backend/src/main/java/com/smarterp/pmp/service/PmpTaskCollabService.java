package com.smarterp.pmp.service;

import com.smarterp.audit.AuditLog;
import com.smarterp.common.*;
import com.smarterp.pmp.dto.PmpEnhancementDtos;
import com.smarterp.pmp.entity.*;
import com.smarterp.pmp.mapper.*;
import com.smarterp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * PMP 任务协作详情服务：评论、子任务清单(Checklist)勾选进度、任务附件/文档关联。
 * CRIT-01：修正 sys_users.display_name 列名；
 * HIGH-02：全面补齐 PmpAccessGuard 项目读/写权限校验；
 * MED-01：附件落盘至受控 private/pmp 目录（脱离静态 /uploads/**），删除时同步清理物理文件；
 * MED-04：上传补齐文件头魔数（Magic Bytes）校验。
 */
@Service
@RequiredArgsConstructor
public class PmpTaskCollabService {
    private final PmpTaskMapper taskMapper;
    private final PmpTaskCommentMapper commentMapper;
    private final PmpTaskChecklistMapper checklistMapper;
    private final PmpTaskAttachmentMapper attachmentMapper;
    private final PmpAccessGuard guard;
    private final Db db;

    @Value("${app.upload.dir:./uploads}")
    private String uploadDir;

    private static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
    private static final String PRIVATE_PREFIX = "private/pmp/";
    private static final String LEGACY_PREFIX = "/uploads/pmp/";

    private static final Set<String> ALLOWED_EXTS = Set.of(
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
            "txt", "md", "csv", "png", "jpg", "jpeg", "gif", "webp", "zip"
    );

    public Map<String, Object> getTaskCollab(Integer taskId) {
        PmpTask task = requireTask(taskId);
        guard.requireProjectReadAccess(task.getProjectId());

        List<Map<String, Object>> comments = db.list(
                "SELECT c.id, c.task_id, c.parent_id, c.author_id, " +
                "COALESCE(NULLIF(u.display_name,''), u.username) AS author_name, " +
                "c.content, c.mentions_json, c.created_at " +
                "FROM pmp_task_comments c JOIN sys_users u ON u.id = c.author_id " +
                "WHERE c.task_id = ? ORDER BY c.created_at ASC, c.id ASC", taskId);

        List<Map<String, Object>> checklists = db.list(
                "SELECT cl.id, cl.task_id, cl.title, cl.is_done, cl.assignee_id, " +
                "COALESCE(NULLIF(u.display_name,''), u.username) AS assignee_name, " +
                "cl.sort_order, cl.created_at, cl.updated_at " +
                "FROM pmp_task_checklists cl LEFT JOIN sys_users u ON u.id = cl.assignee_id " +
                "WHERE cl.task_id = ? ORDER BY cl.sort_order ASC, cl.id ASC", taskId);

        long doneCount = checklists.stream().filter(m -> Db.i(m.get("isDone")) == 1).count();
        int totalCount = checklists.size();
        int checklistProgress = totalCount == 0 ? 0 : (int) Math.round(doneCount * 100.0 / totalCount);

        List<Map<String, Object>> attachments = db.list(
                "SELECT a.id, a.task_id, a.file_name, a.file_url, a.file_size, a.file_type, a.link_type, " +
                "a.uploader_id, COALESCE(NULLIF(u.display_name,''), u.username) AS uploader_name, a.created_at " +
                "FROM pmp_task_attachments a LEFT JOIN sys_users u ON u.id = a.uploader_id " +
                "WHERE a.task_id = ? ORDER BY a.created_at DESC, a.id DESC", taskId);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("taskId", task.getId());
        out.put("projectId", task.getProjectId());
        out.put("comments", comments);
        out.put("checklists", checklists);
        out.put("checklistSummary", M.of("done", doneCount, "total", totalCount, "progressPct", checklistProgress));
        out.put("attachments", attachments);
        return out;
    }

    @AuditLog(module = "PMP_TASK_COLLAB", action = "ADD_COMMENT", summary = "发表任务评论")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> addComment(Integer taskId, PmpEnhancementDtos.CommentReq req) {
        PmpTask task = requireTask(taskId);
        guard.requireProjectWriteAccess(task.getProjectId());
        PmpTaskComment c = new PmpTaskComment();
        c.setTaskId(taskId);
        c.setParentId(req.parentId());
        c.setAuthorId(CurrentUser.id());
        c.setContent(req.content().trim());
        c.setMentionsJson(req.mentionsJson());
        commentMapper.insert(c);
        return getTaskCollab(taskId);
    }

    @AuditLog(module = "PMP_TASK_COLLAB", action = "DELETE_COMMENT", summary = "删除任务评论")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> deleteComment(Integer taskId, Long commentId) {
        PmpTask task = requireTask(taskId);
        guard.requireProjectReadAccess(task.getProjectId());
        PmpTaskComment c = commentMapper.selectById(commentId);
        if (c == null || !Objects.equals(c.getTaskId(), taskId)) throw BizException.notFound("评论不存在");
        guard.requireOwnerOrProjectManager(task.getProjectId(), c.getAuthorId(), "仅评论作者、项目经理或管理员可删除评论");
        commentMapper.deleteById(commentId);
        return getTaskCollab(taskId);
    }

    @AuditLog(module = "PMP_TASK_COLLAB", action = "ADD_CHECKLIST", summary = "新增子任务检查项")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> addChecklist(Integer taskId, PmpEnhancementDtos.ChecklistReq req) {
        PmpTask task = requireTask(taskId);
        guard.requireProjectWriteAccess(task.getProjectId());
        PmpTaskChecklist cl = new PmpTaskChecklist();
        cl.setTaskId(taskId);
        cl.setTitle(req.title().trim());
        cl.setIsDone(0);
        cl.setAssigneeId(req.assigneeId());
        cl.setSortOrder(req.sortOrder() != null ? req.sortOrder() : 0);
        checklistMapper.insert(cl);
        return getTaskCollab(taskId);
    }

    @AuditLog(module = "PMP_TASK_COLLAB", action = "TOGGLE_CHECKLIST", summary = "切换子任务完成状态")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> toggleChecklist(Integer taskId, Long checklistId, boolean done) {
        PmpTask task = requireTask(taskId);
        guard.requireProjectWriteAccess(task.getProjectId());
        PmpTaskChecklist cl = checklistMapper.selectById(checklistId);
        if (cl == null || !Objects.equals(cl.getTaskId(), taskId)) throw BizException.notFound("子任务清单项不存在");
        cl.setIsDone(done ? 1 : 0);
        checklistMapper.updateById(cl);
        return getTaskCollab(taskId);
    }

    @AuditLog(module = "PMP_TASK_COLLAB", action = "DELETE_CHECKLIST", summary = "删除子任务检查项")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> deleteChecklist(Integer taskId, Long checklistId) {
        PmpTask task = requireTask(taskId);
        guard.requireProjectWriteAccess(task.getProjectId());
        PmpTaskChecklist cl = checklistMapper.selectById(checklistId);
        if (cl == null || !Objects.equals(cl.getTaskId(), taskId)) throw BizException.notFound("子任务清单项不存在");
        checklistMapper.deleteById(checklistId);
        return getTaskCollab(taskId);
    }

    @AuditLog(module = "PMP_TASK_COLLAB", action = "ADD_ATTACHMENT_LINK", summary = "关联任务文档链接")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> addAttachmentLink(Integer taskId, PmpEnhancementDtos.AttachmentLinkReq req) {
        PmpTask task = requireTask(taskId);
        guard.requireProjectWriteAccess(task.getProjectId());
        String url = req.fileUrl().trim();
        if (!url.startsWith("http://") && !url.startsWith("https://") && !url.startsWith("/")) {
            throw BizException.bad("文档链接必须以 http://、https:// 或 / 开头");
        }
        PmpTaskAttachment att = new PmpTaskAttachment();
        att.setTaskId(taskId);
        att.setFileName(req.fileName().trim());
        att.setFileUrl(url);
        att.setFileSize(0L);
        att.setFileType(V.blank(req.fileType()) ? "link" : req.fileType().trim());
        att.setLinkType("DOCUMENT_URL");
        att.setUploaderId(CurrentUser.id());
        attachmentMapper.insert(att);
        return getTaskCollab(taskId);
    }

    @AuditLog(module = "PMP_TASK_COLLAB", action = "UPLOAD_ATTACHMENT", summary = "上传任务附件")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> uploadAttachment(Integer taskId, MultipartFile file) {
        PmpTask task = requireTask(taskId);
        guard.requireProjectWriteAccess(task.getProjectId());
        if (file == null || file.isEmpty()) throw BizException.bad("请选择要上传的文件");
        if (file.getSize() > MAX_FILE_BYTES) throw BizException.bad("附件大小不能超过 10MB");

        String origName = file.getOriginalFilename() == null ? "attachment" : Path.of(file.getOriginalFilename()).getFileName().toString();
        String ext = "";
        int dot = origName.lastIndexOf('.');
        if (dot >= 0 && dot < origName.length() - 1) {
            ext = origName.substring(dot + 1).toLowerCase(Locale.ROOT);
        }
        if (!ALLOWED_EXTS.contains(ext)) {
            throw BizException.bad("不支持的文件格式：" + ext);
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        FileMagicValidator.validate(ext, bytes);

        String storedName = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + "_"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 16) + "." + ext;
        try {
            Path dir = Path.of(uploadDir).toAbsolutePath().normalize().resolve("private").resolve("pmp").normalize();
            Files.createDirectories(dir);
            Path target = dir.resolve(storedName).normalize();
            if (!target.startsWith(dir)) throw BizException.bad("非法存储路径");
            Files.write(target, bytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        PmpTaskAttachment att = new PmpTaskAttachment();
        att.setTaskId(taskId);
        att.setFileName(origName.length() > 255 ? origName.substring(0, 255) : origName);
        att.setFileUrl(PRIVATE_PREFIX + storedName);
        att.setFileSize(file.getSize());
        att.setFileType(file.getContentType() != null ? file.getContentType() : ext);
        att.setLinkType("UPLOAD");
        att.setUploaderId(CurrentUser.id());
        attachmentMapper.insert(att);
        return getTaskCollab(taskId);
    }

    @AuditLog(module = "PMP_TASK_COLLAB", action = "DELETE_ATTACHMENT", summary = "删除任务附件")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> deleteAttachment(Integer taskId, Long attachmentId) {
        PmpTask task = requireTask(taskId);
        guard.requireProjectReadAccess(task.getProjectId());
        PmpTaskAttachment att = attachmentMapper.selectById(attachmentId);
        if (att == null || !Objects.equals(att.getTaskId(), taskId)) throw BizException.notFound("附件不存在");
        guard.requireOwnerOrProjectManager(task.getProjectId(), att.getUploaderId(), "仅上传人、项目经理或管理员可删除附件");
        attachmentMapper.deleteById(attachmentId);
        if ("UPLOAD".equals(att.getLinkType())) {
            deletePhysicalFileQuietly(att.getFileUrl());
        }
        return getTaskCollab(taskId);
    }

    /**
     * 鉴权下载任务上传附件：所有上传附件均经此接口（需登录 + pmp:task:list + 项目读权限）以 Blob 方式下载，
     * 兼容新受控目录 private/pmp/ 与历史 /uploads/pmp/ 路径。
     */
    public ResponseEntity<byte[]> downloadAttachment(Integer taskId, Long attachmentId) {
        PmpTask task = requireTask(taskId);
        guard.requireProjectReadAccess(task.getProjectId());
        PmpTaskAttachment att = attachmentMapper.selectById(attachmentId);
        if (att == null || !Objects.equals(att.getTaskId(), taskId)) throw BizException.notFound("附件不存在");
        if (!"UPLOAD".equals(att.getLinkType())) {
            throw BizException.bad("该附件为外部链接，请直接打开链接");
        }
        Path file = resolveStoredFile(att.getFileUrl());
        if (file == null || !Files.isRegularFile(file)) {
            throw BizException.notFound("附件文件不存在或已清理");
        }
        try {
            byte[] bytes = Files.readAllBytes(file);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
            String name = att.getFileName() == null || att.getFileName().isBlank() ? file.getFileName().toString() : att.getFileName();
            headers.setContentDisposition(ContentDisposition.attachment().filename(name, StandardCharsets.UTF_8).build());
            headers.add("X-Content-Type-Options", "nosniff");
            return ResponseEntity.ok().headers(headers).body(bytes);
        } catch (IOException e) {
            throw new UncheckedIOException("读取任务附件失败", e);
        }
    }

    private Path resolveStoredFile(String fileUrl) {
        if (fileUrl == null || fileUrl.isBlank()) return null;
        Path base = Path.of(uploadDir).toAbsolutePath().normalize();
        Path root;
        String stored;
        if (fileUrl.startsWith(PRIVATE_PREFIX)) {
            root = base.resolve("private").resolve("pmp").normalize();
            stored = fileUrl.substring(PRIVATE_PREFIX.length());
        } else if (fileUrl.startsWith(LEGACY_PREFIX)) {
            root = base.resolve("pmp").normalize();
            stored = fileUrl.substring(LEGACY_PREFIX.length());
        } else {
            return null;
        }
        if (stored.isEmpty() || stored.contains("/") || stored.contains("\\") || stored.contains("..")) {
            return null;
        }
        Path file = root.resolve(stored).normalize();
        return file.startsWith(root) ? file : null;
    }

    private void deletePhysicalFileQuietly(String fileUrl) {
        try {
            Path file = resolveStoredFile(fileUrl);
            if (file != null) Files.deleteIfExists(file);
        } catch (IOException ignored) {
        }
    }

    private PmpTask requireTask(Integer taskId) {
        PmpTask t = taskMapper.selectById(taskId);
        if (t == null) throw BizException.notFound("任务不存在");
        return t;
    }
}
