package com.intern.assignment.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
public class GuardrailService {

    private static final int MAX_BOT_REPLIES = 100;
    private static final int MAX_DEPTH_LEVEL = 20;
    private static final long COOLDOWN_MINUTES = 10;
    private static final long NOTIFICATION_COOLDOWN_MINUTES = 15;

    @Autowired
    private RedisTemplate<String, String> redisTemplate;

    public void incrementViralityScore(Long postId, String interactionType) {
        String key = "post:" + postId + ":virality_score";
        int points = switch (interactionType) {
            case "BOT_REPLY" -> 1;
            case "HUMAN_LIKE" -> 20;
            case "HUMAN_COMMENT" -> 50;
            default -> 0;
        };
        redisTemplate.opsForValue().increment(key, points);
    }

    public Long getViralityScore(Long postId) {
        String key = "post:" + postId + ":virality_score";
        String value = redisTemplate.opsForValue().get(key);
        return value != null ? Long.parseLong(value) : 0L;
    }

    public boolean checkAndIncrementBotCount(Long postId) {
        String key = "post:" + postId + ":bot_count";
        Long count = redisTemplate.opsForValue().increment(key);
        if (count > MAX_BOT_REPLIES) {
            redisTemplate.opsForValue().decrement(key);
            return false;
        }
        return true;
    }

    public boolean checkDepthLevel(int depthLevel) {
        return depthLevel <= MAX_DEPTH_LEVEL;
    }

    public boolean checkAndSetCooldown(Long botId, Long userId) {
        String key = "cooldown:bot_" + botId + ":human_" + userId;
        Boolean exists = redisTemplate.hasKey(key);
        if (Boolean.TRUE.equals(exists)) {
            return false;
        }
        redisTemplate.opsForValue().set(key, "1", Duration.ofMinutes(COOLDOWN_MINUTES));
        return true;
    }

    public void handleBotNotification(Long userId, String message) {
        String cooldownKey = "notif_cooldown:user_" + userId;
        String pendingKey = "user:" + userId + ":pending_notifs";
        Boolean onCooldown = redisTemplate.hasKey(cooldownKey);
        if (Boolean.TRUE.equals(onCooldown)) {
            redisTemplate.opsForList().rightPush(pendingKey, message);
        } else {
            System.out.println("Push Notification Sent to User " + userId + ": " + message);
            redisTemplate.opsForValue().set(cooldownKey, "1", Duration.ofMinutes(NOTIFICATION_COOLDOWN_MINUTES));
        }
    }
}