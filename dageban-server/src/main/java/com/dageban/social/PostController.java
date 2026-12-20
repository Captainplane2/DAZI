package com.dageban.social;

import com.dageban.auth.UserMapper.Account;
import com.dageban.common.ApiResponse;
import com.dageban.common.Page;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/posts")
class PostController {
    private final PostService service;
    PostController(PostService service) { this.service = service; }

    record Draft(@NotBlank String content,
                 @Size(max=4) List<@NotNull @Pattern(regexp="/uploads/\\d{4}/(?:0[1-9]|1[012])/[a-f0-9-]{36}\\.(?:jpg|jpeg|png|webp)") String> images,
                 @Positive Long gatheringId) {}
    record Created(long id) {}

    @PostMapping
    ApiResponse<Created> publish(@RequestAttribute Account account, @Valid @RequestBody Draft draft) {
        return ApiResponse.success(new Created(service.publish(account, draft)));
    }

    @GetMapping
    ApiResponse<Page<PostService.View>> list(@RequestAttribute Account account,
            @RequestParam(required=false) String schoolCode, @RequestParam(required=false) Long gatheringId,
            @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int size) {
        return ApiResponse.success(service.list(account, schoolCode, gatheringId, page, size));
    }

    @GetMapping("/{id}")
    ApiResponse<PostService.View> detail(@RequestAttribute Account account, @PathVariable long id) {
        return ApiResponse.success(service.detail(account, id));
    }

    @DeleteMapping("/{id}")
    ApiResponse<Void> remove(@RequestAttribute Account account, @PathVariable long id) {
        service.remove(account, id);
        return ApiResponse.success(null);
    }
}
