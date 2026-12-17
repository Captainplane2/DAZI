package com.dageban.seam;

public interface EmailSender {
    void send(String recipient, String subject, String content);
}
