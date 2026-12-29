package com.smarterp.common;

import java.util.Locale;

/**
 * 上传附件文件头魔数（Magic Bytes）校验工具（MED-04），防止伪造扩展名绕过白名单。
 */
public final class FileMagicValidator {
    private FileMagicValidator() {}

    public static void validate(String ext, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw BizException.bad("文件内容为空");
        }
        String e = ext == null ? "" : ext.toLowerCase(Locale.ROOT);
        boolean ok = switch (e) {
            case "pdf" -> startsWith(bytes, 0x25, 0x50, 0x44, 0x46, 0x2D); // %PDF-
            case "png" -> startsWith(bytes, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A);
            case "jpg", "jpeg" -> startsWith(bytes, 0xFF, 0xD8, 0xFF);
            case "gif" -> startsWith(bytes, 'G', 'I', 'F', '8', '7', 'a')
                    || startsWith(bytes, 'G', 'I', 'F', '8', '9', 'a');
            case "webp" -> bytes.length >= 12
                    && startsWith(bytes, 'R', 'I', 'F', 'F')
                    && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
            case "zip", "docx", "xlsx", "pptx" -> startsWith(bytes, 0x50, 0x4B, 0x03, 0x04)
                    || startsWith(bytes, 0x50, 0x4B, 0x05, 0x06)
                    || startsWith(bytes, 0x50, 0x4B, 0x07, 0x08);
            case "doc", "xls", "ppt" -> startsWith(bytes, 0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1);
            case "txt", "md", "csv" -> isPlainText(bytes);
            default -> false;
        };
        if (!ok) {
            throw BizException.bad("文件内容与扩展名（." + e + "）不匹配，疑似伪造文件类型");
        }
    }

    private static boolean startsWith(byte[] data, int... sig) {
        if (data.length < sig.length) return false;
        for (int i = 0; i < sig.length; i++) {
            if ((data[i] & 0xFF) != sig[i]) return false;
        }
        return true;
    }

    private static boolean isPlainText(byte[] data) {
        int checkLen = Math.min(data.length, 4096);
        int controlCount = 0;
        for (int i = 0; i < checkLen; i++) {
            int b = data[i] & 0xFF;
            if (b == 0x00) return false; // binary NUL byte
            if (b < 0x09 || (b > 0x0D && b < 0x20 && b != 0x1B)) {
                controlCount++;
            }
        }
        return controlCount * 20 <= checkLen;
    }
}
