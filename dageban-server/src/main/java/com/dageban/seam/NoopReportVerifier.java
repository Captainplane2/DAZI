package com.dageban.seam;

import org.springframework.stereotype.Component;
import java.time.LocalDate;

@Component
public class NoopReportVerifier implements ReportVerifier {
    @Override
    public VerificationResult verify(String reportCode) {
        return new VerificationResult(false, null, null, null, true, "需人工核验");
    }
}
