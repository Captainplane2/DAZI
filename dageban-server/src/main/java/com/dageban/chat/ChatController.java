package com.dageban.chat;

import com.dageban.auth.UserMapper;
import com.dageban.common.ApiResponse;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/gatherings/{id}/messages")
class ChatController {
    private final ChatService service;

    ChatController(ChatService service) { this.service = service; }

    @GetMapping
    ApiResponse<List<ChatMapper.Message>> history(@PathVariable long id,
            @RequestAttribute UserMapper.Account account,
            @RequestParam(required = false) @Min(1) Long beforeId,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return ApiResponse.success(service.history(id, account, beforeId, limit));
    }
}
