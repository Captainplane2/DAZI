package com.dageban.chat;

import com.dageban.auth.UserMapper;
import com.dageban.common.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/gatherings/{id}")
class ChatController {
    private final ChatService service;

    ChatController(ChatService service) { this.service = service; }

    @GetMapping("/messages")
    ApiResponse<List<ChatMapper.History>> history(@PathVariable long id,
            @RequestAttribute UserMapper.Account account,
            @RequestParam(required = false) @Min(1) Long beforeId,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return ApiResponse.success(service.history(id, account, beforeId, limit));
    }

    @PostMapping("/messages/{messageId}/recall")
    ApiResponse<Void> recall(@PathVariable long id, @PathVariable long messageId,
                             @RequestAttribute UserMapper.Account account) {
        service.recall(id, messageId, account);
        return ApiResponse.success(null);
    }

    record BlockRequest(@Min(1) long userId) {}

    @PostMapping("/blocks")
    ApiResponse<Void> block(@PathVariable long id, @Valid @RequestBody BlockRequest body,
                            @RequestAttribute UserMapper.Account account) {
        service.block(id, body.userId(), account);
        return ApiResponse.success(null);
    }
}
