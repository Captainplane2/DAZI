package com.dageban.auth;

import com.dageban.common.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
class AuthController {
    record SendCode(@NotBlank @Email @Size(max = 100) String email, @NotBlank String schoolCode) {}
    record Registration(@NotBlank @Email @Size(max = 100) String email, @NotBlank String schoolCode,
                        @NotBlank @Pattern(regexp = "[0-9]{6}") String code, @NotBlank String password) {}
    record Login(@NotBlank @Email @Size(max = 100) String email, @NotBlank String password) {}
    record Token(String token) {}

    private final AuthService auth;

    AuthController(AuthService auth) { this.auth = auth; }

    @PostMapping("/email-code")
    ApiResponse<Void> send(@Valid @RequestBody SendCode request) {
        auth.sendCode(request.email(), request.schoolCode());
        return ApiResponse.success(null);
    }

    @PostMapping("/register")
    ApiResponse<UserController.Profile> register(@Valid @RequestBody Registration request) {
        var account = auth.register(request.email(), request.schoolCode(), request.code(), request.password());
        return ApiResponse.success(UserController.Profile.from(account));
    }

    @PostMapping("/login")
    ApiResponse<Token> login(@Valid @RequestBody Login request) {
        return ApiResponse.success(new Token(auth.login(request.email(), request.password())));
    }
}
