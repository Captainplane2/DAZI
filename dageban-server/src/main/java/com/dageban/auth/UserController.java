package com.dageban.auth;

import com.dageban.common.ApiResponse;
import com.dageban.common.BusinessException;
import com.dageban.common.ErrorCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

import com.dageban.gathering.Tags;
import java.util.List;

import com.dageban.social.ReviewController;
import com.dageban.credit.Reputation;

@RestController
@RequestMapping("/api")
class UserController {
    record Profile(long id, String email, String nickname, String avatar, int role, String schoolCode,
                   int verifyLevel, int gender, int creditScore, int freezeCount,
                   List<String> presetTags, List<String> customTags, String creditLevel, boolean reputationDormant) {}

    record Card(long id, String nickname, String avatar, String schoolCode, int verifyLevel, int gender,
                java.util.Map<String, Long> tagCounts, List<String> presetTags, List<String> customTags,
                String creditLevel, List<ReviewController.Recent> recentGatherings) {}
    record Student(@com.fasterxml.jackson.annotation.JsonUnwrapped UserMapper.Student student, String creditLevel) {}
    record Update(@NotBlank @Size(max = 30) String nickname, @Size(max = 255) String avatar,
                  List<String> presetTags, List<String> customTags) {}
    record Status(@NotNull @Min(1) @Max(2) Integer status) {}

    private final UserMapper users;
    private final AccountStatus status;
    private final Tags tags;
    private final ReviewController reviews;
    private final Reputation reputation;

    UserController(UserMapper users, AccountStatus status, ReviewController reviews, Tags tags, Reputation reputation) {
        this.reputation = reputation;
        this.tags = tags;
        this.reviews = reviews;
        this.users = users;
        this.status = status;
    }

    @GetMapping("/user/profile")
    ApiResponse<Profile> profile(@RequestAttribute UserMapper.Account account) {
        return profileResponse(account);
    }

    ApiResponse<Profile> profileResponse(UserMapper.Account account) {
        var details = users.details(account.id());
        var level = reputation.level(account.id(), account.creditScore());
        return ApiResponse.success(new Profile(account.id(), account.email(), account.nickname(), account.avatar(),
                account.role(), account.schoolCode(), account.verifyLevel(), account.gender(), account.creditScore(),
                details.freezeCount(), Tags.read(details.presets()), Tags.read(details.custom()), level,
                reputation.dormant(account.id(), account.creditScore())));
    }

    @PutMapping("/user/profile")
    ApiResponse<Profile> update(@RequestAttribute UserMapper.Account account, @Valid @RequestBody Update request) {
        users.updateProfile(account.id(), request.nickname().strip(), request.avatar(),
                tags.presets(request.presetTags()), tags.custom(request.customTags()));
        return profile(users.byId(account.id()));
    }

    @GetMapping("/users/{id}")
    ApiResponse<Card> card(@PathVariable long id, @RequestAttribute UserMapper.Account account) {
        var user = users.byId(id);
        if (user == null) throw new BusinessException(ErrorCode.NOT_FOUND);
        var details = users.details(id);
        return ApiResponse.success(new Card(user.id(), user.nickname(), user.avatar(), user.schoolCode(),
                user.verifyLevel(), user.gender(), reviews.tagCounts(id), Tags.read(details.presets()),
                Tags.read(details.custom()), reputation.level(id, user.creditScore()), reviews.recent(id, account.schoolCode())));
    }

    @GetMapping("/admin/users")
    @org.springframework.transaction.annotation.Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ApiResponse<com.dageban.common.Page<Student>> students(
            @RequestParam(required = false) String schoolCode, @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        if (status != null && (status < 1 || status > 2)) throw new BusinessException(ErrorCode.VALIDATION);
        long offset = com.dageban.common.Page.offset(page, size);
        var records = users.students(schoolCode, status, size, offset).stream()
                .map(s -> new Student(s, reputation.level(s.id(), s.creditScore()))).toList();
        return ApiResponse.success(new com.dageban.common.Page<>(records, users.studentCount(schoolCode, status), page, size));
    }

    @PutMapping("/admin/users/{id}/status")
    ApiResponse<Void> changeStatus(@PathVariable long id, @Valid @RequestBody Status request) {
        status.change(id, request.status());
        return ApiResponse.success(null);
    }
}
