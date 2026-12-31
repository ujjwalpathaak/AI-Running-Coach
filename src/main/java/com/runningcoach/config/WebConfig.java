package com.runningcoach.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.runningcoach.interceptor.SessionAuthenticationInterceptor;
import com.runningcoach.interceptor.AuthOriginInterceptor;

@Configuration
public class WebConfig implements WebMvcConfigurer {
	private final SessionAuthenticationInterceptor authentication;
	private final AuthOriginInterceptor authOrigin;

	public WebConfig(SessionAuthenticationInterceptor authentication, AuthOriginInterceptor authOrigin) {
		this.authentication = authentication;
		this.authOrigin = authOrigin;
	}

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(authOrigin).addPathPatterns("/api/auth/**", "/api/engine/**");
		registry.addInterceptor(authentication);
	}

	@Override
	public void addCorsMappings(CorsRegistry registry) {
		registry.addMapping("/api/garmin/**")
				.allowedOriginPatterns("*")
				.allowCredentials(true)
				.allowedMethods("GET", "HEAD", "PUT", "DELETE")
				.allowedHeaders("*");
		registry.addMapping("/api/auth/**")
				.allowedOrigins(authOrigin.allowedOrigins())
				.allowCredentials(true)
				.allowedMethods("GET", "HEAD", "POST", "DELETE")
				.allowedHeaders("*");
		registry.addMapping("/api/engine/**")
				.allowedOrigins(authOrigin.allowedOrigins())
				.allowCredentials(true)
				.allowedMethods("GET", "HEAD", "POST", "PUT", "DELETE")
				.allowedHeaders("*");
	}
}
