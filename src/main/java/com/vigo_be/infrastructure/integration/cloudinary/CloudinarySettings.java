package com.vigo_be.infrastructure.integration.cloudinary;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class CloudinarySettings {
    private final boolean enabled;
    private final String cloudName;
    private final String apiKey;
    private final String apiSecret;
    private final String uploadFolder;

    public CloudinarySettings(
            @Value("${app.cloudinary.enabled:false}") boolean enabled,
            @Value("${app.cloudinary.cloud-name:}") String cloudName,
            @Value("${app.cloudinary.api-key:}") String apiKey,
            @Value("${app.cloudinary.api-secret:}") String apiSecret,
            @Value("${app.cloudinary.upload-folder:vigo/trip-photos}") String uploadFolder) {
        this.enabled = enabled;
        this.cloudName = cloudName;
        this.apiKey = apiKey;
        this.apiSecret = apiSecret;
        this.uploadFolder = uploadFolder;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String getCloudName() {
        return cloudName;
    }

    public String getApiKey() {
        return apiKey;
    }

    public String getApiSecret() {
        return apiSecret;
    }

    public String getUploadFolder() {
        return uploadFolder;
    }

    public void requireEnabled() {
        if (!enabled) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Album ảnh hiện chưa được bật trên máy chủ.");
        }
        if (isBlank(cloudName) || isBlank(apiKey) || isBlank(apiSecret)) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Cloudinary chưa được cấu hình đầy đủ trên máy chủ.");
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
