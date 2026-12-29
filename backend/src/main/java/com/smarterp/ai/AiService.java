package com.smarterp.ai;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smarterp.common.*;
import com.smarterp.entity.AiActionCard;
import com.smarterp.entity.AiMessage;
import com.smarterp.entity.AiSession;
import com.smarterp.mapper.AiActionCardMapper;
import com.smarterp.mapper.AiMessageMapper;
import com.smarterp.mapper.AiSessionMapper;
import com.smarterp.security.CurrentUser;
import com.smarterp.service.SettingService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AiService {
    private static final int MAX_CARDS = 100;
    private static final int MAX_ROUNDS = 6;

    private final AiSessionMapper sessionMapper;
    private final AiMessageMapper messageMapper;
    private final AiActionCardMapper cardMapper;
    private final SettingService settings;
    private final LlmClient llm;
    private final AiTools tools;
    private final CardEngine cards;
    private final Db db;
    private final TransactionTemplate tx;
    private final Set<Integer> busy = ConcurrentHashMap.newKeySet();

    public AiService(AiSessionMapper sessionMapper, AiMessageMapper messageMapper, AiActionCardMapper cardMapper, SettingService settings,
                     LlmClient llm, AiTools tools, CardEngine cards, Db db, PlatformTransactionManager tm) {
        this.sessionMapper = sessionMapper; this.messageMapper = messageMapper; this.cardMapper = cardMapper; this.settings = settings;
        this.llm = llm; this.tools = tools; this.cards = cards; this.db = db; this.tx = new TransactionTemplate(tm);
    }

    private static Map<String, Object> view(AiSession s) {
        LocalDate d = s.getLastMessageAt().toLocalDate();
        LocalDate today = LocalDate.now();
        String group = !d.isBefore(today) ? "TODAY" : d.isAfter(today.minusDays(7)) ? "LAST_7_DAYS" : "EARLIER";
        return M.of("id", s.getId(), "title", s.getTitle(), "group", group, "lastMessageAt", s.getLastMessageAt(), "createdAt", s.getCreatedAt());
    }

    private AiSession owned(Integer id) {
        AiSession s = sessionMapper.selectById(id);
        if (s == null || !s.getUserId().equals(CurrentUser.id())) throw BizException.notFound("会话不存在");
        return s;
    }

    public List<Map<String, Object>> sessions(String keyword) {
        QueryWrapper<AiSession> q = new QueryWrapper<AiSession>().eq("user_id", CurrentUser.id());
        if (!V.blank(keyword)) q.like("title", keyword.trim());
        q.orderByDesc("last_message_at", "id").last("LIMIT 500");
        return sessionMapper.selectList(q).stream().map(AiService::view).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createSession(String title) {
        AiSession s = new AiSession();
        s.setUserId(CurrentUser.id());
        s.setTitle(V.blank(title) ? "新对话" : V.req(title, "会话标题", 128));
        s.setLastMessageAt(LocalDateTime.now());
        sessionMapper.insert(s);
        return view(s);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> rename(Integer id, String title) {
        owned(id);
        db.update("UPDATE ai_sessions SET title = ? WHERE id = ?", V.req(title, "会话标题", 128), id);
        return view(sessionMapper.selectById(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        owned(id);
        db.update("DELETE FROM ai_action_cards WHERE session_id = ?", id);
        db.update("DELETE FROM ai_messages WHERE session_id = ?", id);
        sessionMapper.deleteById(id);
    }

    private Map<String, Object> msgView(AiMessage m, List<AiActionCard> cs) {
        Map<String, Object> v = M.of("id", m.getId(), "role", m.getRole(), "content", m.getContent(), "createdAt", m.getCreatedAt());
        if ("ASSISTANT".equals(m.getRole())) v.put("actionCards", cs.stream().map(cards::view).toList());
        return v;
    }

    public List<Map<String, Object>> messages(Integer id) {
        owned(id);
        List<AiMessage> ms = messageMapper.selectList(new QueryWrapper<AiMessage>().eq("session_id", id).in("role", "USER", "ASSISTANT").orderByAsc("id"));
        Map<Long, List<AiActionCard>> byMsg = new HashMap<>();
        for (AiActionCard c : cardMapper.selectList(new QueryWrapper<AiActionCard>().eq("session_id", id).orderByAsc("id")))
            byMsg.computeIfAbsent(c.getMessageId(), k -> new ArrayList<>()).add(c);
        return ms.stream().map(m -> msgView(m, byMsg.getOrDefault(m.getId(), List.of()))).toList();
    }

    private record Proposal(String type, Map<String, Object> payload) {}

    private String systemPrompt(SettingService.AiConfig cfg) {
        var u = CurrentUser.get();
        String base = """
                你是 Smart ERP 智能进销存系统的 AI 助手。今天是 %s，当前用户：%s（%s）。
                规则：
                1. 使用简体中文和 Markdown 回答，查询结果优先用表格展示。
                2. 查询库存、商品、BOM、单据时必须调用对应查询工具，不要编造数据。
                3. 用户要求创建采购单、执行组装、新增商品、创建销售单、创建退货单时，调用对应的 propose_* 工具生成待确认卡片。
                   卡片不会自动执行，需用户在界面上点击确认。参数不确定时可以留空，系统会提示用户补全。
                4. 批量新增商品时在 propose_products 的 products 数组中逐个列出。
                5. 生成卡片后，简要告知用户已生成待确认卡片并请其核对。
                """.formatted(LocalDate.now(), u.displayName(), u.roleName());
        String custom = cfg == null || cfg.systemPrompt() == null ? "" : cfg.systemPrompt().trim();
        return custom.isEmpty() ? base : base + "\n\n附加系统提示词：\n" + custom;
    }

    public Map<String, Object> chat(Integer sessionId, String content) {
        AiSession session = owned(sessionId);
        if (content == null || content.isBlank()) throw BizException.bad("消息内容不能为空");
        if (content.length() > 30000) throw BizException.bad("消息内容不能超过 30000 字");
        if (!busy.add(sessionId)) throw BizException.state("该会话正在处理上一条消息，请稍候");
        try {
            SettingService.AiConfig cfg = settings.aiConfig();
            LlmClient.Conversation conv = llm.conversation(cfg, systemPrompt(cfg), tools.definitions());
            List<AiMessage> history = new ArrayList<>(messageMapper.selectList(new QueryWrapper<AiMessage>().eq("session_id", sessionId)
                    .in("role", "USER", "ASSISTANT").orderByDesc("id").last("LIMIT 20")));
            Collections.reverse(history);
            for (AiMessage h : history) {
                String text = h.getContent();
                if ("ASSISTANT".equals(h.getRole())) {
                    List<Map<String, Object>> cs = db.list("SELECT title, summary, status, result_ref_no FROM ai_action_cards WHERE message_id = ? ORDER BY id", h.getId());
                    if (!cs.isEmpty()) {
                        StringBuilder sb = new StringBuilder(text).append("\n\n[卡片状态]");
                        for (Map<String, Object> c : cs) sb.append("\n- ").append(c.get("title")).append("：").append(c.get("summary")).append("（").append(c.get("status"))
                                .append(c.get("resultRefNo") == null ? "" : " " + c.get("resultRefNo")).append("）");
                        text = sb.toString();
                    }
                }
                conv.add("USER".equals(h.getRole()) ? "user" : "assistant", V.cut(text, 8000));
            }
            conv.add("user", content);

            List<Proposal> proposals = new ArrayList<>();
            List<String> used = new ArrayList<>();
            String answer = "";
            for (int round = 0; round < MAX_ROUNDS; round++) {
                if (round == MAX_ROUNDS - 1) conv.disableTools();
                LlmClient.Reply reply = conv.next();
                if (reply.calls().isEmpty()) { answer = reply.content(); break; }
                if (!reply.content().isBlank()) answer = reply.content();
                for (LlmClient.ToolCall call : reply.calls()) {
                    used.add(call.name());
                    Map<String, Object> args = tools.parse(call.arguments());
                    String type = AiTools.WRITE_TOOLS.get(call.name());
                    Object result;
                    if (type != null) {
                        List<Map<String, Object>> list = "CREATE_PRODUCT".equals(type) && args.get("products") instanceof List<?> ? CardEngine.rows(args.get("products")) : List.of(args);
                        if (list.isEmpty()) list = List.of(new LinkedHashMap<>());
                        List<Object> made = new ArrayList<>();
                        for (Map<String, Object> pl : list) {
                            if (proposals.size() >= MAX_CARDS) break;
                            proposals.add(new Proposal(type, pl));
                            CardEngine.Normalized n = cards.normalize(type, pl);
                            made.add(M.of("summary", n.summary(), "missingFields", n.missing().stream().map(x -> x.get("label")).toList()));
                        }
                        result = M.of("status", "已生成待确认卡片，尚未执行", "cards", made);
                    } else {
                        result = tools.read(call.name(), args);
                    }
                    conv.toolResult(call, V.cut(cards.json(result), 20000));
                }
            }
            if (answer.isBlank()) answer = proposals.isEmpty() ? "抱歉，我暂时无法回答这个问题。" : "已生成 " + proposals.size() + " 张待确认卡片，请核对后点击「确认执行」。";
            final String finalAnswer = answer;
            return tx.execute(st -> {
                if (sessionMapper.lockById(sessionId) == null) throw BizException.notFound("会话不存在");
                AiMessage um = save(sessionId, "USER", content, null);
                AiMessage am = save(sessionId, "ASSISTANT", finalAnswer, cards.json(M.of("model", cfg.model(), "protocol", cfg.protocol(), "tools", used)));
                List<AiActionCard> created = new ArrayList<>();
                for (Proposal p : proposals) created.add(cards.create(sessionId, am.getId(), p.type(), p.payload()));
                String title = "新对话".equals(session.getTitle()) && history.isEmpty() ? V.cut(content.strip().replaceAll("\\s+", " "), 30) : null;
                if (title != null) db.update("UPDATE ai_sessions SET title = ?, last_message_at = NOW(3) WHERE id = ?", title, sessionId);
                else db.update("UPDATE ai_sessions SET last_message_at = NOW(3) WHERE id = ?", sessionId);
                return M.of("userMessage", msgView(um, List.of()), "assistantMessage", msgView(am, created));
            });
        } finally {
            busy.remove(sessionId);
        }
    }

    private AiMessage save(Integer sid, String role, String content, String meta) {
        AiMessage m = new AiMessage();
        m.setSessionId(sid);
        m.setRole(role);
        m.setContent(content);
        m.setMetadata(meta);
        messageMapper.insert(m);
        return m;
    }
}

