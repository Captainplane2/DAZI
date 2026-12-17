package com.dageban.seam;

import java.time.LocalDate;

public interface ReportVerifier {
    VerificationResult verify(String reportCode);

    record VerificationResult(boolean approved, String schoolCode, Integer gender, LocalDate validUntil,
                              boolean manualReviewRequired, String failureReason) { }
}
