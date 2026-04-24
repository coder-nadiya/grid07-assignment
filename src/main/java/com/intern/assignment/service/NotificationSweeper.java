package com.intern.assignment.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

@Service
public class NotificationSweeper {

    @Autowired
    private RedisTemplate<String, String> redisTemplate;

    // Runs every 5 minutes
    @Scheduled(fixedRate = 300000)
    public void sweepPendingNotifications() {
        System.out.println("NotificationSweeper: Running sweep...");

        // Find all pending notification keys
        Set<String> keys = redisTemplate.keys("user:*:pending_notifs");

        if (keys == null || keys.isEmpty()) {
            System.out.println("NotificationSweeper: No pending notifications found.");
            return;
        }

        for (String key : keys) {
            // Extract userId from key e.g. "user:5:pending_notifs"
            String[] parts = key.split(":");
            String userId = parts[1];

            // Pop all messages from the list
            List<String> messages = redisTemplate.opsForList().range(key, 0, -1);

            if (messages != null && !messages.isEmpty()) {
                int count = messages.size();
                String firstMessage = messages.get(0);

                if (count == 1) {
                    System.out.println("Summarized Push Notification to User " + userId + ": " + firstMessage);
                } else {
                    System.out.println("Summarized Push Notification to User " + userId + ": "
                            + firstMessage + " and " + (count - 1) + " others interacted with your posts.");
                }

                // Clear the list
                redisTemplate.delete(key);
            }
        }
    }
}