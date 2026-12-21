package com.dageban.gathering;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

record PublishRequest(@NotBlank @Size(max = 20) String category, @NotBlank @Size(max = 30) String title,
                      @Size(max = 200) String description, @NotNull LocalDateTime startTime, @NotNull LocalDateTime endTime,
                      @Min(0) Integer freeCancelMinutes, @Min(15) @Max(180) Integer attendanceWindowMinutes,
                      @Min(2) @Max(8) Integer minPeople, @Min(2) @Max(8) Integer maxPeople,
                      @Min(0) @Max(2) Integer genderLimit, @Min(1) @Max(2) Integer schoolScope,
                      @Min(1) @Max(4) Integer costType, @PositiveOrZero @Digits(integer = 6, fraction = 2) BigDecimal budgetPerPerson,
                      @Size(max = 64) String poiId, @NotBlank @Size(max = 100) String locationName,
                      @Size(max = 200) String address, @DecimalMin("28.13") @DecimalMax("28.22") BigDecimal lat,
                      @DecimalMin("112.90") @DecimalMax("112.98") BigDecimal lng,
                      java.util.List<String> presetTags, java.util.List<String> customTags) {
    PublishRequest {
        if (freeCancelMinutes == null) freeCancelMinutes = 120;
        if (attendanceWindowMinutes == null && category != null) {
            attendanceWindowMinutes = switch (category) {
                case "约饭" -> 15;
                case "自习" -> 15;
                case "运动", "桌游" -> 30;
                default -> 90;
            };
        }
        if (minPeople == null) minPeople = 2;
        if (maxPeople == null) maxPeople = 4;
        if (genderLimit == null) genderLimit = 0;
        if (schoolScope == null) schoolScope = 2;
        if (costType == null) costType = 1;
    }
}
