package com.vigo_be.infrastructure.integration.cloudinary;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CloudinaryConfig {

    @Bean
    Cloudinary cloudinary(CloudinarySettings settings) {
        return new Cloudinary(ObjectUtils.asMap(
                "cloud_name", settings.getCloudName(),
                "api_key", settings.getApiKey(),
                "api_secret", settings.getApiSecret(),
                "secure", true));
    }
}
