package com.runningcoach.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.runningcoach.interceptor.SessionAuthenticationInterceptor;

@Configuration
public class WebConfig implements WebMvcConfigurer {
	private final SessionAuthenticationInterceptor authentication;

	public WebConfig(SessionAuthenticationInterceptor authentication) {
		this.authentication = authentication;
	}

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(authentication);
	}

	@Override
	public void addCorsMappings(CorsRegistry registry) {
		registry.addMapping("/api/garmin/**")
				.allowedOriginPatterns("*")
				.allowCredentials(true)
				.allowedMethods("GET", "HEAD", "PUT", "DELETE")
				.allowedHeaders("*");
	}
}
