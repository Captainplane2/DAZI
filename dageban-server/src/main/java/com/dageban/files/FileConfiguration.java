package com.dageban.files;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
class FileConfiguration implements WebMvcConfigurer {
    private final String directory;
    FileConfiguration(@Value("${UPLOAD_DIR:var/uploads}") String directory) { this.directory = directory; }
    @Override public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/uploads/**").addResourceLocations(java.nio.file.Path.of(directory).toUri().toASCIIString().replaceFirst("/?$", "/"));
    }
}
