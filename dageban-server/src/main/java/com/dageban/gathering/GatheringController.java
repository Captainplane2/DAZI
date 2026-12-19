package com.dageban.gathering;

import com.dageban.auth.UserMapper.Account;
import com.dageban.common.ApiResponse;
import com.dageban.common.Page;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/gatherings")
class GatheringController {
    private final GatheringService service;

    GatheringController(GatheringService service) { this.service = service; }

    @PostMapping
    ApiResponse<GatheringView> publish(@RequestAttribute Account account, @Valid @RequestBody PublishRequest request) {
        return ApiResponse.success(service.publish(account, request));
    }

    @GetMapping(params = "preview=true")
    ApiResponse<Page<GatheringService.PublicCard>> preview(@RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size, @RequestParam(required = false) String category) {
        return ApiResponse.success(service.preview(page, size, category));
    }

    @GetMapping
    ApiResponse<Page<GatheringView>> square(@RequestAttribute Account account,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String category, @RequestParam(defaultValue = "2") int schoolScope,
            @RequestParam(defaultValue = "startTime") String sort,
            @RequestParam(required = false) BigDecimal lat, @RequestParam(required = false) BigDecimal lng) {
        return ApiResponse.success(service.square(account, page, size, category, schoolScope, sort, lat, lng));
    }

    @GetMapping("/mine")
    ApiResponse<Page<GatheringView>> mine(@RequestAttribute Account account,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(service.mine(account, page, size));
    }

    @GetMapping(value = "/{id:[0-9]+}", params = "preview=true")
    ApiResponse<GatheringService.PublicCard> previewDetail(@PathVariable long id) {
        return ApiResponse.success(service.previewDetail(id));
    }

    @GetMapping("/{id}")
    ApiResponse<GatheringView> detail(@RequestAttribute Account account, @PathVariable long id) {
        return ApiResponse.success(service.detail(account, id));
    }

    @PostMapping("/{id}/join")
    ApiResponse<GatheringView> join(@RequestAttribute Account account, @PathVariable long id,
                                    @RequestBody(required = false) JoinRequest request) {
        return ApiResponse.success(service.join(account, id, request != null && request.force()));
    }

    @PostMapping("/{id}/quit")
    ApiResponse<GatheringView> quit(@RequestAttribute Account account, @PathVariable long id) {
        return ApiResponse.success(service.quit(account, id));
    }

    @PostMapping("/{id}/cancel")
    ApiResponse<GatheringView> cancel(@RequestAttribute Account account, @PathVariable long id) {
        return ApiResponse.success(service.cancel(account, id));
    }

    @PutMapping("/{id}/attendance")
    ApiResponse<GatheringView> attendance(@RequestAttribute Account account, @PathVariable long id,
                                         @Valid @RequestBody AttendanceRequest request) {
        return ApiResponse.success(service.attendance(account, id, request.items()));
    }

    record AttendanceRequest(@NotEmpty @Size(max = 8) List<@NotNull @Valid AttendanceItem> items) {}
    record AttendanceItem(@Positive long userId, @Min(1) @Max(2) int attendanceStatus) {}
    record JoinRequest(boolean force) {}
}
