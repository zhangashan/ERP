package com.smarterp.controller;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.*;
import com.smarterp.security.RequirePerm;
import com.smarterp.service.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.*;

import com.smarterp.ai.AiService;
import com.smarterp.ai.CardEngine;

@RestController
@RequestMapping("/api/v1/ai")
@RequiredArgsConstructor
public class AiController {
    private final AiService ai;
    private final CardEngine cards;

    @GetMapping("/sessions")
    public ApiResponse<List<Map<String, Object>>> sessions(@RequestParam(required = false) String keyword) { return ApiResponse.ok(ai.sessions(keyword)); }

    @PostMapping("/sessions")
    public ApiResponse<Map<String, Object>> create(@RequestBody(required = false) @Valid SessionReq r) { return ApiResponse.ok(ai.createSession(r == null ? null : r.title())); }

    @PatchMapping("/sessions/{sessionId}")
    public ApiResponse<Map<String, Object>> rename(@PathVariable Integer sessionId, @RequestBody @Valid SessionReq r) { return ApiResponse.ok(ai.rename(sessionId, r.title())); }

    @DeleteMapping("/sessions/{sessionId}")
    public ApiResponse<Void> delete(@PathVariable Integer sessionId) { ai.delete(sessionId); return ApiResponse.ok(); }

    @GetMapping("/sessions/{sessionId}/messages")
    public ApiResponse<List<Map<String, Object>>> messages(@PathVariable Integer sessionId) { return ApiResponse.ok(ai.messages(sessionId)); }

    @PostMapping("/sessions/{sessionId}/chat")
    public ApiResponse<Map<String, Object>> chat(@PathVariable Integer sessionId, @RequestBody @Valid ChatReq r) { return ApiResponse.ok(ai.chat(sessionId, r.content())); }

    @PatchMapping("/cards/{cardId}")
    public ApiResponse<Map<String, Object>> updateCard(@PathVariable Long cardId, @RequestBody @Valid CardPayloadReq r) { return ApiResponse.ok(cards.update(cardId, r.payload())); }

    @PostMapping("/cards/{cardId}/confirm")
    public ApiResponse<Map<String, Object>> confirm(@PathVariable Long cardId, @RequestBody(required = false) @Valid CardPayloadReq r) {
        return ApiResponse.ok(cards.confirm(cardId, r == null ? null : r.payload()));
    }

    @PostMapping("/messages/{messageId}/confirm-all")
    public ApiResponse<Map<String, Object>> confirmAll(@PathVariable Long messageId, @RequestBody(required = false) @Valid ConfirmAllReq r) {
        return ApiResponse.ok(cards.confirmAll(messageId, r == null ? null : r.cardOverrides()));
    }

    @PostMapping("/cards/{cardId}/cancel")
    public ApiResponse<Map<String, Object>> cancel(@PathVariable Long cardId) { return ApiResponse.ok(cards.cancel(cardId)); }
}
