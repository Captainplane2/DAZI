package com.dageban.files;

import com.dageban.auth.AccountStatus;
import com.dageban.auth.UserMapper;
import com.dageban.common.ApiResponse;
import com.dageban.common.BusinessException;
import com.dageban.common.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/files")
class FileController {
    private final Path root;
    private final Clock clock;
    private final AccountStatus status;

    FileController(@Value("${UPLOAD_DIR:var/uploads}") String root, Clock clock, AccountStatus status) {
        this.root = Path.of(root).toAbsolutePath().normalize();
        this.clock = clock;
        this.status = status;
    }

    @PostMapping(path = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ApiResponse<Map<String, String>> upload(@RequestAttribute UserMapper.Account account,
                                             @RequestPart("file") MultipartFile file) throws Exception {
        if (account.role() != 0) throw new BusinessException(ErrorCode.FORBIDDEN);
        status.requireActive(account);
        if (file.isEmpty() || file.getSize() > 5 * 1024 * 1024) throw new BusinessException(ErrorCode.VALIDATION);
        byte[] bytes = file.getBytes();
        String format = detect(bytes);
        if (format == null) throw new BusinessException(ErrorCode.VALIDATION);
        String name = UUID.randomUUID() + "." + format;
        LocalDate date = LocalDate.now(clock);
        Path directory = root.resolve(date.toString().substring(0, 7).replace('-', '/')).normalize();
        Files.createDirectories(directory);
        Files.write(directory.resolve(name), bytes);
        return ApiResponse.success(Map.of("url", "/uploads/" + date.toString().substring(0, 7).replace('-', '/') + "/" + name));
    }

    private String detect(byte[] bytes) {
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) return null;
            var reader = readers.next();
            try {
                reader.setInput(input);
                if ((long) reader.getWidth(0) * reader.getHeight(0) > 16000000) return null;
                reader.read(0);
                String format = reader.getFormatName().toLowerCase(java.util.Locale.ROOT);
                return format.equals("jpeg") || format.equals("jpg") ? "jpg" : format.equals("png") ? "png" : null;
            } finally { reader.dispose(); }
        } catch (Exception ignored) { return null; }
    }
}
