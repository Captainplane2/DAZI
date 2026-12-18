package com.dageban.common;

import java.util.List;

public record Page<T>(List<T> records, long total, int page, int size) {
    public static long offset(int page, int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw new BusinessException(ErrorCode.VALIDATION, "page 至少为 1，size 须为 1 到 100");
        }
        return (page - 1L) * size;
    }
}
