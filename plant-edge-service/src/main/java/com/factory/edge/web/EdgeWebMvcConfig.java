package com.factory.edge.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class EdgeWebMvcConfig implements WebMvcConfigurer {

    private final EdgeLocalActionInterceptor localActionInterceptor;

    public EdgeWebMvcConfig(EdgeLocalActionInterceptor localActionInterceptor) {
        this.localActionInterceptor = localActionInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(localActionInterceptor);
    }
}