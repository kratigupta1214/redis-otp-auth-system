package com.otpauth.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;

@Configuration
public class RedisConfig {

    @Bean
    public RedisTemplate<String, String> redisTemplate(RedisConnectionFactory connectionFactory) {
        RedisTemplate<String, String> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        template.setKeySerializer(new StringRedisSerializer());
        template.setValueSerializer(new StringRedisSerializer());
        template.setHashKeySerializer(new StringRedisSerializer());
        template.setHashValueSerializer(new StringRedisSerializer());
        template.afterPropertiesSet();
        return template;
    }

    @Bean
    public OtpProperties otpProperties(
            @Value("${otp.length:6}") int length,
            @Value("${otp.ttl-minutes:5}") int ttlMinutes,
            @Value("${otp.max-attempts:3}") int maxAttempts) {
        return new OtpProperties(length, ttlMinutes, maxAttempts);
    }

    public record OtpProperties(int length, int ttlMinutes, int maxAttempts) {
    }
}
