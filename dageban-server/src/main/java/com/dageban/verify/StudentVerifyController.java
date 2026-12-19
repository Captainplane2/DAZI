package com.dageban.verify;

import com.dageban.auth.UserMapper;
import com.dageban.common.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api")
class StudentVerifyController {
    record Submission(@NotNull Boolean consent, @NotBlank @Size(min = 12, max = 16) String code) { }
    record Approval(@NotNull @Min(1) @Max(2) Integer gender) { }
    record Rejection(@NotBlank @Size(max = 200) String rejectReason) { }

    private final StudentVerifyService service;
    private final NotificationRestService notifications;

    StudentVerifyController(StudentVerifyService service, NotificationRestService notifications) {
        this.service = service; this.notifications = notifications;
    }

    @PostMapping("/verify/chsi")
    ApiResponse<Map<String, Object>> submit(@RequestAttribute UserMapper.Account account, @Valid @RequestBody Submission request) {
        return ApiResponse.success(service.submit(account, request.consent(), request.code()));
    }

    @GetMapping("/notifications")
    ApiResponse<Map<String, Object>> notifications(@RequestAttribute UserMapper.Account account,
                                                    @RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "20") int size) {
        if (account.role() != 0) throw new com.dageban.common.BusinessException(com.dageban.common.ErrorCode.FORBIDDEN);
        return ApiResponse.success(notifications.page(account.id(), page, size));
    }

    record ReadRequest(@NotNull @Size(min = 1) java.util.List<@NotNull @Min(1) Long> ids) {}

    @PutMapping("/notifications/read")
    ApiResponse<Void> read(@RequestAttribute UserMapper.Account account, @Valid @RequestBody ReadRequest request) {
        if (account.role() != 0) throw new com.dageban.common.BusinessException(com.dageban.common.ErrorCode.FORBIDDEN);
        notifications.read(account.id(), request.ids());
        return ApiResponse.success(null);
    }

    @GetMapping("/admin/verifies")
    ApiResponse<Map<String, Object>> verifies(@RequestParam(defaultValue = "1") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(service.page(page, size));
    }

    @GetMapping("/admin/verifies/{id}/official-url")
    ApiResponse<Map<String, String>> officialUrl(@PathVariable long id) {
        return ApiResponse.success(Map.of("url", service.officialUrl(id)));
    }

    @PostMapping("/admin/verifies/{id}/retry")
    ApiResponse<Map<String, String>> retry(@PathVariable long id) {
        return officialUrl(id);
    }

    @PostMapping("/admin/verifies/{id}/approve")
    ApiResponse<Map<String, Object>> approve(@PathVariable long id, @RequestAttribute UserMapper.Account account,
                                              @Valid @RequestBody Approval request) {
        return ApiResponse.success(service.approve(id, account.id(), request.gender()));
    }

    @PostMapping("/admin/verifies/{id}/reject")
    ApiResponse<Map<String, Object>> reject(@PathVariable long id, @RequestAttribute UserMapper.Account account,
                                             @Valid @RequestBody Rejection request) {
        return ApiResponse.success(service.reject(id, account.id(), request.rejectReason().strip()));
    }
}
