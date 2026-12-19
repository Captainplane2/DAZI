package com.dageban.credit;

import com.dageban.auth.UserMapper.Account;
import com.dageban.common.ApiResponse;
import com.dageban.common.Page;
import org.springframework.web.bind.annotation.*;

@RestController
class CreditController {
    private final CreditService credit;

    CreditController(CreditService credit) { this.credit = credit; }

    @GetMapping("/api/credit/logs")
    ApiResponse<Page<CreditService.Log>> logs(@RequestAttribute Account account,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(credit.logs(account.id(), page, size));
    }
}
