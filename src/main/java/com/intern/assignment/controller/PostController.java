package com.intern.assignment.controller;

import com.intern.assignment.entity.Comment;
import com.intern.assignment.entity.Post;
import com.intern.assignment.repository.CommentRepository;
import com.intern.assignment.repository.PostRepository;
import com.intern.assignment.service.GuardrailService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/posts")
public class PostController {

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private CommentRepository commentRepository;

    @Autowired
    private GuardrailService guardrailService;

    // ─── POST /api/posts ──────────────────────────────────────────
    // Create a new post
    @PostMapping
    public ResponseEntity<Post> createPost(@RequestBody Post post) {
        Post saved = postRepository.save(post);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    // ─── POST /api/posts/{postId}/comments ───────────────────────
    // Add a comment to a post (supports both human and bot comments)
    @PostMapping("/{postId}/comments")
    public ResponseEntity<?> addComment(@PathVariable Long postId,
                                        @RequestBody Comment comment,
                                        @RequestParam(required = false) Long botId,
                                        @RequestParam(required = false) Long userId) {

        // Check if post exists
        if (!postRepository.existsById(postId)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Post not found");
        }

        comment.setPostId(postId);

        // Set default depth if not provided
        if (comment.getDepthLevel() == null) {
            comment.setDepthLevel(1);
        }

        // ── Bot comment guardrails ──
        if (botId != null) {

            // 1. Vertical Cap - check depth level
            if (!guardrailService.checkDepthLevel(comment.getDepthLevel())) {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .body("Rejected: Comment thread exceeds maximum depth of 20.");
            }

            // 2. Horizontal Cap - check bot count
            if (!guardrailService.checkAndIncrementBotCount(postId)) {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .body("Rejected: Post has reached maximum bot replies (100).");
            }

            // 3. Cooldown Cap - check bot-user cooldown
            if (userId != null && !guardrailService.checkAndSetCooldown(botId, userId)) {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .body("Rejected: Bot is on cooldown for this user (10 min).");
            }

            // Update virality score
            guardrailService.incrementViralityScore(postId, "BOT_REPLY");

            // Send notification to user
            if (userId != null) {
                guardrailService.handleBotNotification(userId, "Bot " + botId + " replied to your post");
            }

            comment.setAuthorId(botId);

        } else {
            // Human comment
            guardrailService.incrementViralityScore(postId, "HUMAN_COMMENT");
            if (userId != null) {
                comment.setAuthorId(userId);
            }
        }

        Comment saved = commentRepository.save(comment);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    // ─── POST /api/posts/{postId}/like ────────────────────────────
    // Like a post (human only)
    @PostMapping("/{postId}/like")
    public ResponseEntity<?> likePost(@PathVariable Long postId,
                                      @RequestParam Long userId) {

        // Check if post exists
        if (!postRepository.existsById(postId)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Post not found");
        }

        // Update virality score
        guardrailService.incrementViralityScore(postId, "HUMAN_LIKE");

        return ResponseEntity.ok("Post liked! Virality Score: "
                + guardrailService.getViralityScore(postId));
    }
}