package com.fundanalysis.application.service;

import com.fundanalysis.api.web.BusinessException;
import com.fundanalysis.config.FundAnalysisProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class FileStorageService {

    private static final long MAX_SIZE = 5 * 1024 * 1024; // 5MB

    private final FundAnalysisProperties fundAnalysisProperties;

    @Value("${file.upload.base-dir:./uploads}")
    private String baseDir;

    @Value("${file.upload.url-prefix:/uploads}")
    private String urlPrefix;

    /**
     * 允许上传的文件类型白名单（来自外部配置 fund.analysis.file-storage.allowed-types），
     * 代码不写死具体类型
     */
    private Set<String> allowedTypes() {
        return new HashSet<>(fundAnalysisProperties.getFileStorage().getAllowedTypes());
    }

    /**
     * 存储上传的图片，返回可访问的 URL 路径
     */
    public String store(MultipartFile file, String subDir) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("请选择要上传的文件");
        }

        // 校验 subDir 防止路径穿越
        if (subDir == null || subDir.contains("..") || subDir.contains("/") || subDir.contains("\\")) {
            throw new BusinessException("非法的目录名");
        }

        // 校验文件类型
        String contentType = file.getContentType();
        if (contentType == null || !allowedTypes().contains(contentType)) {
            throw new BusinessException("仅支持 JPG、PNG、GIF、WebP 格式的图片");
        }

        // 校验文件大小
        if (file.getSize() > MAX_SIZE) {
            throw new BusinessException("图片大小不能超过 5MB");
        }

        // 生成唯一文件名
        String extension = getExtension(contentType);
        String fileName = UUID.randomUUID().toString().replace("-", "") + extension;

        // 创建存储目录
        Path uploadPath = Paths.get(baseDir, subDir);
        try {
            Files.createDirectories(uploadPath);
        } catch (IOException e) {
            log.error("创建上传目录失败: {}", uploadPath, e);
            throw new BusinessException("服务器存储异常");
        }

        // 保存文件
        Path target = uploadPath.resolve(fileName);
        try {
            Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log.error("保存文件失败: {}", target, e);
            throw new BusinessException("文件保存失败");
        }

        String url = urlPrefix + "/" + subDir + "/" + fileName;
        log.info("文件上传成功: {}", url);
        return url;
    }

    private String getExtension(String contentType) {
        return switch (contentType) {
            case "image/png" -> ".png";
            case "image/gif" -> ".gif";
            case "image/webp" -> ".webp";
            default -> ".jpg";
        };
    }
}