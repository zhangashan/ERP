package com.smarterp.pmp.service;

import com.smarterp.common.BizException;
import com.smarterp.common.ErrorCode;
import com.smarterp.pmp.dto.PmpDtos;
import com.smarterp.pmp.entity.PmpTask;
import com.smarterp.pmp.entity.PmpTaskDependency;
import org.springframework.stereotype.Component;

import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * 关键路径法（CPM）核心算法引擎：
 * - DAG 拓扑排序与依赖成环校验（成环抛出 40921）
 * - 支持 FS / SS / FF / SF 四种依赖及提前/滞后天数 lagDays
 * - 前推计算 ES/EF，后推计算 LS/LF，总浮动时间 totalFloat = LS - ES，totalFloat == 0 即关键路径
 */
@Component
public class PmpCpmCalculator {

    /**
     * 校验依赖集合是否存在环路（可用于新增依赖前预检，也可在 CPM 计算前校验）。
     */
    public void validateNoCycle(Collection<Integer> nodeIds, List<PmpTaskDependency> dependencies) {
        Map<Integer, List<Integer>> adj = new LinkedHashMap<>();
        Map<Integer, Integer> inDegree = new LinkedHashMap<>();
        for (Integer id : nodeIds) {
            adj.put(id, new ArrayList<>());
            inDegree.put(id, 0);
        }
        for (PmpTaskDependency d : dependencies) {
            if (Objects.equals(d.getPredecessorTaskId(), d.getSuccessorTaskId())) {
                throw BizException.of(ErrorCode.PMP_CYCLE_DEPENDENCY, "任务不能依赖自身（形成自环）");
            }
            adj.computeIfAbsent(d.getPredecessorTaskId(), k -> new ArrayList<>()).add(d.getSuccessorTaskId());
            inDegree.putIfAbsent(d.getPredecessorTaskId(), 0);
            inDegree.merge(d.getSuccessorTaskId(), 1, Integer::sum);
        }

        Deque<Integer> q = new ArrayDeque<>();
        for (Map.Entry<Integer, Integer> e : inDegree.entrySet()) {
            if (e.getValue() == 0) q.add(e.getKey());
        }
        int visited = 0;
        while (!q.isEmpty()) {
            Integer u = q.poll();
            visited++;
            for (Integer v : adj.getOrDefault(u, List.of())) {
                int deg = inDegree.merge(v, -1, Integer::sum);
                if (deg == 0) q.add(v);
            }
        }
        if (visited < inDegree.size()) {
            throw BizException.of(ErrorCode.PMP_CYCLE_DEPENDENCY, "任务依赖存在循环环路，无法构建 DAG 执行 CPM 计算");
        }
    }

    /**
     * 执行完整 CPM 前推与后推计算。
     */
    public PmpDtos.CpmResult calculate(Integer projectId, List<PmpTask> allTasks, List<PmpTaskDependency> allDeps) {
        if (allTasks == null || allTasks.isEmpty()) {
            return new PmpDtos.CpmResult(projectId, 0, List.of(), List.of());
        }

        Set<Integer> parentIds = new HashSet<>();
        for (PmpTask t : allTasks) {
            if (t.getParentId() != null) parentIds.add(t.getParentId());
        }
        Set<Integer> referencedInDeps = new HashSet<>();
        for (PmpTaskDependency d : allDeps) {
            referencedInDeps.add(d.getPredecessorTaskId());
            referencedInDeps.add(d.getSuccessorTaskId());
        }

        // 仅纳入叶子任务/里程碑，或显式参与依赖关系的节点（排除纯聚合容器 PHASE）
        Map<Integer, PmpTask> nodeMap = new LinkedHashMap<>();
        for (PmpTask t : allTasks) {
            if (!parentIds.contains(t.getId()) || referencedInDeps.contains(t.getId())) {
                nodeMap.put(t.getId(), t);
            }
        }
        if (nodeMap.isEmpty()) {
            for (PmpTask t : allTasks) nodeMap.put(t.getId(), t);
        }

        // 过滤有效依赖
        List<PmpTaskDependency> deps = allDeps.stream()
                .filter(d -> nodeMap.containsKey(d.getPredecessorTaskId()) && nodeMap.containsKey(d.getSuccessorTaskId()))
                .toList();

        // 1. 拓扑排序 & 环路检测
        Map<Integer, List<PmpTaskDependency>> outEdges = new LinkedHashMap<>();
        Map<Integer, List<PmpTaskDependency>> inEdges = new LinkedHashMap<>();
        Map<Integer, Integer> inDegree = new LinkedHashMap<>();
        for (Integer id : nodeMap.keySet()) {
            outEdges.put(id, new ArrayList<>());
            inEdges.put(id, new ArrayList<>());
            inDegree.put(id, 0);
        }
        for (PmpTaskDependency d : deps) {
            if (Objects.equals(d.getPredecessorTaskId(), d.getSuccessorTaskId())) {
                throw BizException.of(ErrorCode.PMP_CYCLE_DEPENDENCY, "任务存在自环依赖，无法计算关键路径");
            }
            outEdges.get(d.getPredecessorTaskId()).add(d);
            inEdges.get(d.getSuccessorTaskId()).add(d);
            inDegree.merge(d.getSuccessorTaskId(), 1, Integer::sum);
        }

        List<Integer> topo = new ArrayList<>(nodeMap.size());
        Deque<Integer> queue = new ArrayDeque<>();
        for (Map.Entry<Integer, Integer> e : inDegree.entrySet()) {
            if (e.getValue() == 0) queue.add(e.getKey());
        }
        while (!queue.isEmpty()) {
            Integer u = queue.poll();
            topo.add(u);
            for (PmpTaskDependency d : outEdges.get(u)) {
                int rem = inDegree.merge(d.getSuccessorTaskId(), -1, Integer::sum);
                if (rem == 0) queue.add(d.getSuccessorTaskId());
            }
        }
        if (topo.size() != nodeMap.size()) {
            throw BizException.of(ErrorCode.PMP_CYCLE_DEPENDENCY, "任务依赖存在循环环路，无法构建 DAG 执行 CPM 计算");
        }

        // 2. 计算各节点工期（天）
        Map<Integer, Integer> dur = new HashMap<>();
        for (PmpTask t : nodeMap.values()) {
            dur.put(t.getId(), computeDurationDays(t));
        }

        // 3. 前推计算（Forward Pass: ES, EF）
        Map<Integer, Integer> es = new HashMap<>();
        Map<Integer, Integer> ef = new HashMap<>();
        for (Integer v : topo) {
            int earlyStart = 0;
            int dV = dur.get(v);
            for (PmpTaskDependency dep : inEdges.get(v)) {
                int u = dep.getPredecessorTaskId();
                int lag = dep.getLagDays() == null ? 0 : dep.getLagDays();
                String type = dep.getDepType() == null ? "FS" : dep.getDepType();
                int candidate = switch (type) {
                    case "FS" -> ef.get(u) + lag;
                    case "SS" -> es.get(u) + lag;
                    case "FF" -> ef.get(u) + lag - dV;
                    case "SF" -> es.get(u) + lag - dV;
                    default -> ef.get(u) + lag;
                };
                if (candidate > earlyStart) earlyStart = candidate;
            }
            es.put(v, earlyStart);
            ef.put(v, earlyStart + dV);
        }

        int projectDuration = 0;
        for (Integer v : topo) {
            if (ef.get(v) > projectDuration) projectDuration = ef.get(v);
        }

        // 4. 后推计算（Backward Pass: LS, LF）
        Map<Integer, Integer> ls = new HashMap<>();
        Map<Integer, Integer> lf = new HashMap<>();
        for (int i = topo.size() - 1; i >= 0; i--) {
            Integer u = topo.get(i);
            int dU = dur.get(u);
            int lateFinish = projectDuration;
            for (PmpTaskDependency dep : outEdges.get(u)) {
                int v = dep.getSuccessorTaskId();
                int lag = dep.getLagDays() == null ? 0 : dep.getLagDays();
                String type = dep.getDepType() == null ? "FS" : dep.getDepType();
                int candidate = switch (type) {
                    case "FS" -> ls.get(v) - lag;
                    case "SS" -> ls.get(v) - lag + dU;
                    case "FF" -> lf.get(v) - lag;
                    case "SF" -> lf.get(v) - lag + dU;
                    default -> ls.get(v) - lag;
                };
                if (candidate < lateFinish) lateFinish = candidate;
            }
            lf.put(u, lateFinish);
            ls.put(u, lateFinish - dU);
        }

        // 5. 组装结果（按任务原顺序输出）
        List<PmpDtos.CpmNode> nodes = new ArrayList<>(nodeMap.size());
        List<Integer> criticalIds = new ArrayList<>();
        for (PmpTask t : nodeMap.values()) {
            int id = t.getId();
            int totalFloat = ls.get(id) - es.get(id);
            boolean isCritical = totalFloat == 0;
            if (isCritical) criticalIds.add(id);
            nodes.add(new PmpDtos.CpmNode(
                    id,
                    t.getWbsCode(),
                    t.getTitle(),
                    dur.get(id),
                    es.get(id),
                    ef.get(id),
                    ls.get(id),
                    lf.get(id),
                    totalFloat,
                    isCritical
            ));
        }
        return new PmpDtos.CpmResult(projectId, projectDuration, criticalIds, nodes);
    }

    public int computeDurationDays(PmpTask task) {
        if ("MILESTONE".equalsIgnoreCase(task.getTaskType())) {
            return 0;
        }
        if (task.getPlannedStart() != null && task.getPlannedEnd() != null) {
            long days = ChronoUnit.DAYS.between(task.getPlannedStart(), task.getPlannedEnd()) + 1;
            return (int) Math.max(1L, days);
        }
        return 1;
    }
}
