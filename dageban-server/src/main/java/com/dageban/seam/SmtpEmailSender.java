package com.dageban.seam;

import org.springframework.boot.autoconfigure.mail.MailProperties;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;

@Component
public class SmtpEmailSender implements EmailSender {
    private final JavaMailSender sender;
    private final MailProperties properties;

    public SmtpEmailSender(JavaMailSender sender, MailProperties properties) {
        this.sender = sender;
        this.properties = properties;
    }

    @Override
    public void send(String recipient, String subject, String content) {
        Assert.hasText(properties.getHost(), "未配置 SMTP_HOST");
        Assert.hasText(properties.getUsername(), "未配置 SMTP_USERNAME");
        var mail = new SimpleMailMessage();
        mail.setFrom(properties.getUsername());
        mail.setTo(recipient);
        mail.setSubject(subject);
        mail.setText(content);
        sender.send(mail);
    }
}
