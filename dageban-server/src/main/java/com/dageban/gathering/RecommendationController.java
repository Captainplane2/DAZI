package com.dageban.gathering;

import com.dageban.auth.UserMapper.Account;
import com.dageban.common.ApiResponse;
import com.dageban.common.Page;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class RecommendationController {
    private final RecommendationService service;

    RecommendationController(RecommendationService service) { this.service = service; }

    @GetMapping("/api/recommendations/users")
    ApiResponse<Page<RecommendationService.UserCard>> users(@RequestAttribute Account account,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(service.users(account, page, size));
    }
}
