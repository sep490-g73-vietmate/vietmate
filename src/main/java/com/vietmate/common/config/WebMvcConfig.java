package com.vietmate.common.config;

import org.springframework.beans.factory.annotation.Value;
import com.vietmate.common.web.SignedInRedirectInterceptor;
import com.vietmate.common.web.StaleSavedRequestInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;
import java.nio.file.Paths;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    @Value("${vietmate.upload.avatar-dir:uploads/avatars}")
    private String avatarUploadDir;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SignedInRedirectInterceptor())
                .addPathPatterns("/", "/sign-in", "/register", "/forgot-password");
        // DEF-35: a guest who browses public pages forgets the protected page saved before
        registry.addInterceptor(new StaleSavedRequestInterceptor())
                .addPathPatterns("/", "/discover", "/discover/*", "/trips/explore",
                        "/recommended-trips", "/recommended-trips/**", "/shared-itineraries/*");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path uploadPath = Paths.get(avatarUploadDir).toAbsolutePath().normalize();
        registry.addResourceHandler("/uploads/avatars/**")
                .addResourceLocations(uploadPath.toUri().toString());
    }
}
