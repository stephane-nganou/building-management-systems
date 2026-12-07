package com.bms.config;

import com.bms.identity.RegistrationRateLimit;
import com.bms.user.PasswordChangeInterceptor;
import com.bms.user.SuspensionInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerTypePredicate;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final ApiVersion api;
    private final SuspensionInterceptor suspension;
    private final PasswordChangeInterceptor passwordChange;
    private final RegistrationRateLimit registrationRateLimit;

    public WebConfig(ApiVersion api, SuspensionInterceptor suspension, PasswordChangeInterceptor passwordChange,
                     RegistrationRateLimit registrationRateLimit) {
        this.api = api;
        this.suspension = suspension;
        this.passwordChange = passwordChange;
        this.registrationRateLimit = registrationRateLimit;
    }

    /**
     * Every controller of this application is served under the API prefix.
     * Only ours: springdoc's controllers stay at {@code /v3/api-docs}.
     */
    @Override
    public void configurePathMatch(PathMatchConfigurer configurer) {
        configurer.addPathPrefix(api.prefix(), HandlerTypePredicate.forBasePackage("com.bms")
                .and(HandlerTypePredicate.forAnnotation(RestController.class)));
    }

    /**
     * The profile stays readable, so the application can say why nothing else is.
     * An account that has to choose a password may also do exactly that.
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(suspension).addPathPatterns(api.path("/**")).excludePathPatterns(api.path("/me"));
        registry.addInterceptor(passwordChange).addPathPatterns(api.path("/**"))
                .excludePathPatterns(api.path("/me"), api.path("/auth/password"));
        registry.addInterceptor(registrationRateLimit).addPathPatterns(api.path("/auth/register"));
    }
}
