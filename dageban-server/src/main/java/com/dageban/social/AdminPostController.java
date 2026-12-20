package com.dageban.social;

import com.dageban.common.ApiResponse;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/posts")
class AdminPostController {
    private final PostService service;

    AdminPostController(PostService service) { this.service = service; }

    @DeleteMapping("/{id}")
    ApiResponse<Void> takeDown(@PathVariable long id) {
        service.takeDown(id);
        return ApiResponse.success(null);
    }
}
