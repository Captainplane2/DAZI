package com.dageban.gathering;

import com.dageban.common.ApiResponse;
import com.dageban.common.Page;
import com.dageban.gathering.SensitiveWordMapper.Word;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/sensitive-words")
class SensitiveWordsController {
    record Input(@NotBlank @Size(max = 50) String word) {}
    private final SensitiveWords service;

    SensitiveWordsController(SensitiveWords service) { this.service = service; }

    @GetMapping
    ApiResponse<Page<Word>> words(@RequestParam(defaultValue = "1") int page,
                                  @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(service.words(page, size));
    }

    @PostMapping
    ApiResponse<Word> add(@Valid @RequestBody Input input) {
        return ApiResponse.success(service.add(input.word()));
    }

    @DeleteMapping("/{id}")
    ApiResponse<Void> remove(@PathVariable long id) {
        service.remove(id);
        return ApiResponse.success(null);
    }
}
