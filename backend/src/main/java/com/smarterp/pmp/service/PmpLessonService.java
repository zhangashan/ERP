package com.smarterp.pmp.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.smarterp.common.*;
import com.smarterp.entity.SysUser;
import com.smarterp.mapper.SysUserMapper;
import com.smarterp.pmp.dto.PmpDtos;
import com.smarterp.pmp.entity.PmpLessonLearned;
import com.smarterp.pmp.entity.PmpProject;
import com.smarterp.pmp.mapper.PmpLessonLearnedMapper;
import com.smarterp.pmp.mapper.PmpProjectMapper;
import com.smarterp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 项目复盘与经验教训库（组织过程资产 OPA）服务（接口 42~45）。
 */
@Service
@RequiredArgsConstructor
public class PmpLessonService {

    private static final Set<String> PHASES = Set.of("INITIATING", "PLANNING", "EXECUTING", "MONITORING", "CLOSING");
    private static final Set<String> CATEGORIES = Set.of("SUCCESS", "FAILURE", "PROCESS", "TECHNICAL");

    private final PmpLessonLearnedMapper lessonMapper;
    private final PmpProjectMapper projectMapper;
    private final SysUserMapper userMapper;
    private final PmpAccessGuard accessGuard;

    public PageResult<Map<String, Object>> listLessons(
            Integer projectId, String phase, String category, String tag, String keyword, PageQuery q) {
        q.normalize(20);
        Set<Integer> accessible = accessGuard.accessibleProjectIds(accessGuard.me());
        if (projectId != null) {
            accessGuard.requireProjectReadAccess(projectId);
        }
        LambdaQueryWrapper<PmpLessonLearned> w = new LambdaQueryWrapper<PmpLessonLearned>()
                .eq(projectId != null, PmpLessonLearned::getProjectId, projectId)
                .eq(!V.blank(phase), PmpLessonLearned::getPhase, phase)
                .eq(!V.blank(category), PmpLessonLearned::getCategory, category)
                .like(!V.blank(tag), PmpLessonLearned::getTags, tag == null ? null : tag.trim())
                .and(!V.blank(keyword), qw -> {
                    String kw = keyword.trim();
                    qw.like(PmpLessonLearned::getTitle, kw)
                      .or().like(PmpLessonLearned::getSituation, kw)
                      .or().like(PmpLessonLearned::getRecommendation, kw)
                      .or().like(PmpLessonLearned::getTags, kw);
                })
                .orderByDesc(PmpLessonLearned::getId);
        if (projectId == null && accessible != null) {
            if (accessible.isEmpty()) w.eq(PmpLessonLearned::getProjectId, -1);
            else w.in(PmpLessonLearned::getProjectId, accessible);
        }

        Page<PmpLessonLearned> page = lessonMapper.selectPage(new Page<>(q.getPage(), q.getPageSize()), w);
        List<PmpLessonLearned> records = page.getRecords();

        Set<Integer> projIds = records.stream().map(PmpLessonLearned::getProjectId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Integer> userIds = records.stream().map(PmpLessonLearned::getAuthorId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Integer, PmpProject> projMap = projIds.isEmpty() ? Map.of() :
                projectMapper.selectBatchIds(projIds).stream().collect(Collectors.toMap(PmpProject::getId, p -> p, (a, b) -> a));
        Map<Integer, SysUser> userMap = userIds.isEmpty() ? Map.of() :
                userMapper.selectBatchIds(userIds).stream().collect(Collectors.toMap(SysUser::getId, u -> u, (a, b) -> a));

        List<Map<String, Object>> list = records.stream().map(l -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", l.getId());
            m.put("projectId", l.getProjectId());
            PmpProject p = PmpMaps.get(projMap, l.getProjectId());
            m.put("projectCode", p == null ? null : p.getCode());
            m.put("projectName", p == null ? null : p.getName());
            m.put("phase", l.getPhase());
            m.put("category", l.getCategory());
            m.put("title", l.getTitle());
            m.put("situation", l.getSituation());
            m.put("recommendation", l.getRecommendation());
            m.put("tags", l.getTags());
            m.put("authorId", l.getAuthorId());
            SysUser u = l.getAuthorId() == null ? null : userMap.get(l.getAuthorId());
            m.put("authorName", u == null ? null : u.getDisplayName());
            m.put("createdAt", l.getCreatedAt());
            m.put("updatedAt", l.getUpdatedAt());
            return m;
        }).toList();
        return PageResult.of(list, page.getTotal(), q);
    }

    @Transactional
    public PmpLessonLearned createLesson(PmpDtos.LessonReq req) {
        if (req == null) throw BizException.bad("请求体不能为空");
        Integer projectId = V.req(req.projectId(), "项目 ID");
        if (projectMapper.selectById(projectId) == null) throw BizException.notFound("项目不存在");
        accessGuard.requireProjectWriteAccess(projectId);
        String title = V.req(req.title(), "经验标题", 160);
        String phase = V.blank(req.phase()) ? "CLOSING" : req.phase().toUpperCase(Locale.ROOT);
        if (!PHASES.contains(phase)) throw BizException.bad("无效的 PMP 过程组阶段：" + phase);
        String category = V.blank(req.category()) ? "SUCCESS" : req.category().toUpperCase(Locale.ROOT);
        if (!CATEGORIES.contains(category)) throw BizException.bad("无效的经验类别：" + category);

        PmpLessonLearned l = new PmpLessonLearned();
        l.setProjectId(projectId);
        l.setPhase(phase);
        l.setCategory(category);
        l.setTitle(title);
        l.setSituation(req.situation());
        l.setRecommendation(req.recommendation());
        l.setTags(V.opt(req.tags(), "标签", 255));
        l.setAuthorId(CurrentUser.id());
        lessonMapper.insert(l);
        return l;
    }

    @Transactional
    public PmpLessonLearned updateLesson(Integer id, PmpDtos.LessonReq req) {
        PmpLessonLearned l = lessonMapper.selectById(id);
        if (l == null) throw BizException.notFound("经验教训记录不存在");
        accessGuard.requireOwnerOrProjectManager(
                l.getProjectId(), l.getAuthorId(), "仅作者、项目经理或管理员可修改该经验教训");
        if (req == null) throw BizException.bad("请求体不能为空");
        if (!V.blank(req.phase())) {
            String ph = req.phase().toUpperCase(Locale.ROOT);
            if (!PHASES.contains(ph)) throw BizException.bad("无效的 PMP 过程组阶段：" + ph);
            l.setPhase(ph);
        }
        if (!V.blank(req.category())) {
            String cat = req.category().toUpperCase(Locale.ROOT);
            if (!CATEGORIES.contains(cat)) throw BizException.bad("无效的经验类别：" + cat);
            l.setCategory(cat);
        }
        if (!V.blank(req.title())) l.setTitle(V.req(req.title(), "经验标题", 160));
        if (req.situation() != null) l.setSituation(req.situation());
        if (req.recommendation() != null) l.setRecommendation(req.recommendation());
        if (req.tags() != null) l.setTags(V.opt(req.tags(), "标签", 255));
        lessonMapper.updateById(l);
        return l;
    }

    @Transactional
    public void deleteLesson(Integer id) {
        PmpLessonLearned l = lessonMapper.selectById(id);
        if (l == null) throw BizException.notFound("经验教训记录不存在");
        accessGuard.requireOwnerOrProjectManager(
                l.getProjectId(), l.getAuthorId(), "仅作者、项目经理或管理员可删除该经验教训");
        lessonMapper.deleteById(id);
    }
}
