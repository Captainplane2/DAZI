package com.dageban.gathering;

import com.dageban.common.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class TagsController {
    @GetMapping("/api/tags")
    ApiResponse<Tags.Catalog> catalog() {
        return ApiResponse.success(Tags.CATALOG);
    }
}
