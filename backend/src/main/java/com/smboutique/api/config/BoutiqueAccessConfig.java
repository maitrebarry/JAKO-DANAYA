package com.smboutique.api.config;

import com.smboutique.api.security.BoutiqueAccessInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class BoutiqueAccessConfig implements WebMvcConfigurer {

    private final BoutiqueAccessInterceptor interceptor;

    public BoutiqueAccessConfig(BoutiqueAccessInterceptor interceptor) {
        this.interceptor = interceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(interceptor).addPathPatterns("/api/**").excludePathPatterns("/api/auth/**", "/api/uploads/**", "/api/public/**");
    }
}
