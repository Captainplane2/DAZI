package com.dageban.auth;

import com.dageban.common.ApiResponse;
import com.dageban.common.BusinessException;
import com.dageban.common.ErrorCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class UserController {
    record Profile(long id, String email, String nickname, String avatar, int role, String schoolCode,
                   int verifyLevel, int gender, int creditScore) {
        static Profile from(UserMapper.Account user) {
            return new Profile(user.id(), user.email(), user.nickname(), user.avatar(), user.role(),
                    user.schoolCode(), user.verifyLevel(), user.gender(), user.creditScore());
        }
    }

    record Card(long id, String nickname, String avatar, String schoolCode, int verifyLevel, int gender, java.util.Map<String, Long> tagCounts) {}
    record Update(@NotBlank @Size(max = 30) String nickname, @Size(max = 255) String avatar) {}
    record Status(@NotNull @Min(1) @Max(2) Integer status) {}

    private final UserMapper users;
    private final AccountStatus status;

    private final com.dageban.social.ReviewController reviews;

    UserController(UserMapper users, AccountStatus status, com.dageban.social.ReviewController reviews) {
        this.reviews = reviews;
        this.users = users;
        this.status = status;
    }

    @GetMapping("/user/profile")
    ApiResponse<Profile> profile(@RequestAttribute UserMapper.Account account) {
        return ApiResponse.success(Profile.from(account));
    }

    @PutMapping("/user/profile")
    ApiResponse<Profile> update(@RequestAttribute UserMapper.Account account, @Valid @RequestBody Update request) {
        users.updateProfile(account.id(), request.nickname().strip(), request.avatar());
        return ApiResponse.success(Profile.from(users.byId(account.id())));
    }

    @GetMapping("/users/{id}")
    ApiResponse<Card> card(@PathVariable long id) {
        var user = users.byId(id);
        if (user == null) throw new BusinessException(ErrorCode.NOT_FOUND);
        return ApiResponse.success(new Card(user.id(), user.nickname(), user.avatar(), user.schoolCode(),
                user.verifyLevel(), user.gender(), reviews.tagCounts(id)));
    }

    @GetMapping("/admin/users")
    @org.springframework.transaction.annotation.Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ApiResponse<com.dageban.common.Page<UserMapper.Student>> students(
            @RequestParam(required = false) String schoolCode, @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        if (status != null && (status < 1 || status > 2)) throw new BusinessException(ErrorCode.VALIDATION);
        long offset = com.dageban.common.Page.offset(page, size);
        return ApiResponse.success(new com.dageban.common.Page<>(users.students(schoolCode, status, size, offset),
                users.studentCount(schoolCode, status), page, size));
    }

    @PutMapping("/admin/users/{id}/status")
    ApiResponse<Void> changeStatus(@PathVariable long id, @Valid @RequestBody Status request) {
        status.change(id, request.status());
        return ApiResponse.success(null);
    }
}
