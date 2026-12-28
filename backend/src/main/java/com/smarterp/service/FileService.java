package com.smarterp.service;

import com.smarterp.common.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.UUID;

@Service
public class FileService {
    private final Path root;

    public FileService(@Value("${app.upload.dir}") String dir) { this.root = Path.of(dir).toAbsolutePath().normalize(); }

    public Map<String, Object> upload(MultipartFile file, String bizType) {
        if (file == null || file.isEmpty()) throw BizException.bad("请选择要上传的文件");
        String biz = V.blank(bizType) ? "product" : V.oneOf(bizType, "bizType", "product", "site");
        if (file.getSize() > 5 * 1024 * 1024) throw BizException.bad("文件大小不能超过 5MB");
        try {
            byte[] b = file.getBytes();
            String ext = detect(b);
            if (ext == null) throw BizException.bad("仅支持 PNG/JPG/GIF/WEBP/ICO 格式图片");
            String name = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16) + "." + ext;
            Path dir = root.resolve(biz);
            Files.createDirectories(dir);
            Files.write(dir.resolve(name), b);
            return M.of("url", "/uploads/" + biz + "/" + name);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String detect(byte[] b) {
        if (b.length < 12) return null;
        if ((b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "png";
        if ((b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xD8 && (b[2] & 0xff) == 0xFF) return "jpg";
        if (b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8') return "gif";
        if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "webp";
        if (b[0] == 0 && b[1] == 0 && b[2] == 1 && b[3] == 0) return "ico";
        return null;
    }
}
