package com.dageban.social;

import com.dageban.auth.UserMapper.Account;
import com.dageban.common.ApiResponse;
import com.dageban.common.Page;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/friends")
class FriendController {
    private final FriendService service;
    FriendController(FriendService service) { this.service = service; }

    record Apply(@Positive long friendId, @Positive long sourceGatheringId) {}
    record Handle(@Min(1) @Max(2) int status) {}
    record Invite(@Positive long friendId, @Positive long gatheringId) {}
    record Created(long id) {}

    @GetMapping
    ApiResponse<Page<FriendMapper.Item>> list(@RequestAttribute Account account,
            @RequestParam(defaultValue="1") int status, @RequestParam(defaultValue="1") int page,
            @RequestParam(defaultValue="20") int size) {
        return ApiResponse.success(service.list(account, status, page, size));
    }

    @PostMapping("/apply")
    ApiResponse<Created> apply(@RequestAttribute Account account, @Valid @RequestBody Apply body) {
        return ApiResponse.success(new Created(service.apply(account, body.friendId(), body.sourceGatheringId())));
    }

    @PutMapping("/{id}/handle")
    ApiResponse<Void> handle(@RequestAttribute Account account, @PathVariable long id, @Valid @RequestBody Handle body) {
        service.handle(account, id, body.status());
        return ApiResponse.success(null);
    }

    @DeleteMapping("/{id}")
    ApiResponse<Void> remove(@RequestAttribute Account account, @PathVariable long id) {
        service.remove(account, id);
        return ApiResponse.success(null);
    }

    @PostMapping("/invite")
    ApiResponse<Void> invite(@RequestAttribute Account account, @Valid @RequestBody Invite body) {
        service.invite(account, body.friendId(), body.gatheringId());
        return ApiResponse.success(null);
    }
}
