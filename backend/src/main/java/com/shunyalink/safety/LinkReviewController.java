package com.shunyalink.safety;

import com.shunyalink.cache.RedirectCache;
import com.shunyalink.exception.NotFoundException;
import com.shunyalink.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The operator's review queue (plan PR 10, ADR 0050). To anyone who isn't an operator, it doesn't exist. */
@RestController
@RequestMapping("/api/v1/admin/review")
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "LinkGuard review", description = "For operators: what the checks couldn't settle, and what visitors reported")
public class LinkReviewController {

    private final LinkReview review;
    private final RedirectCache redirectCache;

    public LinkReviewController(LinkReview review, RedirectCache redirectCache) {
        this.review = review;
        this.redirectCache = redirectCache;
    }

    @Operation(summary = "See what needs a decision")
    @GetMapping
    public List<ReviewItem> queue(@CurrentUser Long userId) {
        operator(userId);
        return review.queue();
    }

    @Operation(summary = "Allow or block a link", description = "Refused with 409 if the link changed since the version you looked at.")
    @PostMapping("/{shortId}")
    public ReviewOutcome decide(@PathVariable String shortId, @Valid @RequestBody ReviewDecisionRequest request,
                                @CurrentUser Long userId) {
        operator(userId);
        ReviewOutcome outcome = review.decide(shortId, userId, request);
        // Here, not in decide(): its transaction has committed by now, so a visitor can't cache the old answer again
        redirectCache.forgetQuietly(shortId);
        return outcome;
    }

    private void operator(long userId) {
        if (!review.isOperator(userId)) {
            throw new NotFoundException("Not found");
        }
    }
}
