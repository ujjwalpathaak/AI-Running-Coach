package com.runningcoach.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class CacheService {
	private final StringRedisTemplate redis;

	public CacheService(StringRedisTemplate redis) {
		this.redis = redis;
	}

	public void delete(String key) {
		redis.delete(key);
	}

}
