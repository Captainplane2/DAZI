package com.dageban.verify;

import com.dageban.auth.UserMapper;
import com.dageban.common.BusinessException;
import com.dageban.seam.ReportVerifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import static com.dageban.common.ErrorCode.*;

@Service
class StudentVerifyService {
    private final StudentVerifyMapper verifications;
    private final UserMapper users;
    private final ReportVerifier verifier;
    private final Clock clock;
    private final byte[] key;
    private final byte[] hashSalt;
    private final SecureRandom random = new SecureRandom();

    StudentVerifyService(StudentVerifyMapper verifications, UserMapper users, ReportVerifier verifier, Clock clock,
                         @Value("${VERIFY_AES_KEY:}") String aesKey, @Value("${VERIFY_HASH_SALT:}") String hashSalt) {
        this.verifications = verifications;
        this.users = users;
        this.verifier = verifier;
        this.clock = clock;
        this.key = keyBytes(aesKey, 32);
        this.hashSalt = (hashSalt.isBlank() ? "dageban-verify-hash-salt-change-before-production" : hashSalt)
                .getBytes(StandardCharsets.UTF_8);
    }

    private byte[] keyBytes(String value, int length) {
        try {
            byte[] bytes = Base64.getDecoder().decode(value);
            if (bytes.length == length) return bytes;
        } catch (IllegalArgumentException ignored) { }
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return Arrays.copyOf(bytes, length);
        } catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }

    private String digest(String value) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update(hashSalt);
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) { throw new IllegalStateException(ex); }
    }

    private String encrypt(String value) {
        try {
            byte[] nonce = new byte[12];
            random.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
            byte[] encrypted = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
            byte[] combined = Arrays.copyOf(nonce, nonce.length + encrypted.length);
            System.arraycopy(encrypted, 0, combined, nonce.length, encrypted.length);
            return Base64.getEncoder().encodeToString(combined);
        } catch (Exception ex) { throw new IllegalStateException(ex); }
    }

    private String decrypt(String value) {
        try {
            byte[] combined = Base64.getDecoder().decode(value);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, combined, 0, 12));
            return new String(cipher.doFinal(combined, 12, combined.length - 12), StandardCharsets.UTF_8);
        } catch (Exception ex) { throw new IllegalStateException(ex); }
    }

    @Transactional
    Map<String, Object> submit(UserMapper.Account user, boolean consent, String code) {
        if (!consent || code == null || !code.matches("[A-Za-z0-9]{12}|[A-Za-z0-9]{16}")) {
            throw new BusinessException(VALIDATION, "必须同意隐私声明并提交 12 或 16 位验证码");
        }
        String hash = digest(code);
        Long bound = verifications.userByHash(hash);
        if (bound != null && bound != user.id()) throw new BusinessException(DUPLICATE);
        ReportVerifier.VerificationResult result = verifier.verify(code);
        int status;
        String cipher = null;
        String school = null;
        Integer gender = null;
        LocalDate validUntil = null;
        String reason = null;
        if (result.manualReviewRequired()) {
            status = 3;
            cipher = encrypt(code);
        } else if (result.approved() && user.schoolCode().equals(result.schoolCode())
                && (result.gender() != null && (result.gender() == 1 || result.gender() == 2))
                && result.validUntil() != null && !result.validUntil().isBefore(LocalDate.now(clock))) {
            status = 1;
            school = result.schoolCode();
            gender = result.gender();
            validUntil = result.validUntil();
            reason = null;
        } else {
            status = 2;
            reason = result.failureReason() == null ? "学校、在籍状态或报告有效期不符合要求" : result.failureReason();
        }
        try {
            if (verifications.idByUser(user.id()) == null) verifications.insert(user.id(), hash, cipher, status);
            else verifications.replace(user.id(), hash, cipher, status);
        } catch (DuplicateKeyException ex) { throw new BusinessException(DUPLICATE); }
        var record = verifications.byUser(user.id());
        if (status == 1) {
            verifications.approve(record.id(), school, gender, validUntil, 0);
            users.updateVerification(user.id(), gender);
            verifications.notify(user.id(), "学籍核验通过", "学籍核验已通过。", record.id());
        } else if (status == 2) {
            verifications.notify(user.id(), "学籍核验未通过", reason, record.id());
        }
        return recordData(verifications.byUser(user.id()));
    }

    private Map<String, Object> recordData(StudentVerifyMapper.Verification record) {
        return Map.of("id", record.id(), "status", record.status(), "schoolCode", record.schoolCode() == null ? "" : record.schoolCode(),
                "gender", record.gender() == null ? 0 : record.gender(), "validUntil", record.validUntil() == null ? "" : record.validUntil().toString(),
                "failReason", record.failReason() == null ? "" : record.failReason(), "rejectReason", record.rejectReason() == null ? "" : record.rejectReason());
    }

    Map<String, Object> page(int page, int size) {
        int current = Math.max(1, page), limit = Math.min(100, Math.max(1, size));
        return Map.of("records", verifications.page((current - 1) * limit, limit).stream().map(this::recordData).toList(),
                "total", verifications.count(), "page", current, "size", limit);
    }

    String officialUrl(long id) {
        var record = requirePending(id);
        return "https://www.chsi.com.cn/xlcx/bg.do?reportCode=" + java.net.URLEncoder.encode(decrypt(requireCipher(id)), StandardCharsets.UTF_8);
    }

    @Transactional
    Map<String, Object> retry(long id) {
        requirePending(id);
        String code = decrypt(requireCipher(id));
        var result = verifier.verify(code);
        if (result.manualReviewRequired()) return recordData(requirePending(id));
        var user = users.byId(verifications.byId(id).userId());
        int status = result.approved() && user.schoolCode().equals(result.schoolCode())
                && result.gender() != null && (result.gender() == 1 || result.gender() == 2)
                && result.validUntil() != null && !result.validUntil().isBefore(LocalDate.now(clock)) ? 1 : 2;
        if (status == 1) {
            verifications.retry(id, null, 3, null);
            verifications.approve(id, result.schoolCode(), result.gender(), result.validUntil(), 0);
            users.updateVerification(user.id(), result.gender());
            verifications.notify(user.id(), "学籍核验通过", "学籍核验已通过。", id);
        } else {
            String reason = result.failureReason() == null ? "学校、在籍状态或报告有效期不符合要求" : result.failureReason();
            verifications.retry(id, null, status, reason);
            verifications.notify(user.id(), "学籍核验未通过", reason, id);
        }
        return recordData(verifications.byId(id));
    }

    @Transactional
    Map<String, Object> approve(long id, long adminId, int gender) {
        var record = requirePending(id);
        if (gender != 1 && gender != 2) throw new BusinessException(VALIDATION, "gender 必须为 1 或 2");
        var user = users.byId(record.userId());
        if (verifications.approve(id, user.schoolCode(), gender, null, adminId) == 0) throw new BusinessException(INVALID_STATE);
        users.updateVerification(user.id(), gender);
        verifications.notify(user.id(), "学籍核验通过", "学籍核验已通过。", id);
        return recordData(verifications.byId(id));
    }

    @Transactional
    Map<String, Object> reject(long id, long adminId, String reason) {
        requirePending(id);
        if (reason == null || reason.isBlank() || reason.length() > 200) throw new BusinessException(VALIDATION, "rejectReason 必须为 1 至 200 个字符");
        var record = verifications.byId(id);
        if (verifications.reject(id, reason, adminId) == 0) throw new BusinessException(INVALID_STATE);
        verifications.notify(record.userId(), "学籍核验未通过", reason, id);
        return recordData(verifications.byId(id));
    }

    Map<String, Object> notifications(long userId, int page, int size) {
        int current = Math.max(1, page), limit = Math.min(100, Math.max(1, size));
        return Map.of("records", verifications.notifications(userId, (current - 1) * limit, limit),
                "total", verifications.notificationCount(userId), "page", current, "size", limit);
    }

    private String requireCipher(long id) {
        String cipher = verifications.cipher(id);
        if (cipher == null) throw new BusinessException(INVALID_STATE);
        return cipher;
    }

    private StudentVerifyMapper.Verification requirePending(long id) {
        var record = verifications.byId(id);
        if (record == null) throw new BusinessException(NOT_FOUND);
        if (record.status() != 3) throw new BusinessException(INVALID_STATE);
        return record;
    }
}
