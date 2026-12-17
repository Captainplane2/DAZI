package com.dageban.seam;

import org.springframework.stereotype.Component;

@Component
public class NoopEmailSender implements EmailSender {
    @Override
    public void send(String recipient, String subject, String content) {
    }
}
