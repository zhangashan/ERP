package com.smarterp.pmp.controller;

import com.smarterp.common.ApiResponse;
import com.smarterp.common.PageQuery;
import com.smarterp.common.PageResult;
import com.smarterp.pmp.dto.PmpDtos;
import com.smarterp.pmp.entity.PmpLessonLearned;
import com.smarterp.pmp.service.PmpLessonService;
import com.smarterp.security.RequirePerm;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 项目复盘与经验教训库（OPA）控制器（接口 42~45）。
 */
@RestController
@RequestMapping("/api/v1/pmp")
@RequiredArgsConstructor
public class PmpLessonController {

    private final PmpLessonService lessonService;

    // 42. 跨项目经验教训检索
    @GetMapping("/lessons")
    @RequirePerm("pmp:lesson:list")
    public ApiResponse<PageResult<Map<String, Object>>> listLessons(
            @RequestParam(required = false) Integer projectId,
            @RequestParam(required = false) String phase,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) String keyword,
            PageQuery q) {
        return ApiResponse.ok(lessonService.listLessons(projectId, phase, category, tag, keyword, q));
    }

    // 43. 新增经验教训
    @PostMapping("/lessons")
    @RequirePerm("pmp:lesson:add")
    public ApiResponse<PmpLessonLearned> createLesson(@Valid @RequestBody PmpDtos.LessonReq req) {
        return ApiResponse.ok(lessonService.createLesson(req));
    }

    // 44. 更新经验教训
    @PutMapping("/lessons/{id}")
    @RequirePerm("pmp:lesson:edit")
    public ApiResponse<PmpLessonLearned> updateLesson(@PathVariable Integer id, @Valid @RequestBody PmpDtos.LessonReq req) {
        return ApiResponse.ok(lessonService.updateLesson(id, req));
    }

    // 45. 删除经验教训
    @DeleteMapping("/lessons/{id}")
    @RequirePerm("pmp:lesson:remove")
    public ApiResponse<Void> deleteLesson(@PathVariable Integer id) {
        lessonService.deleteLesson(id);
        return ApiResponse.ok();
    }
}
