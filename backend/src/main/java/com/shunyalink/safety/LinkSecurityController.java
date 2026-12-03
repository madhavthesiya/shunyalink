package com.shunyalink.safety;

import com.shunyalink.exception.NotFoundException;
import com.shunyalink.rate.RateLimiterService;
import com.shunyalink.safety.job.ScanJobRepository;
import com.shunyalink.safety.job.ScanTrigger;
import com.shunyalink.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A link's safety, for its owner (plan PR 7). Someone else's link answers like one that doesn't exist. */
@RestController
@RequestMapping("/api/v1/url/{shortId}/security")
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "LinkGuard", description = "What the safety checks found")
public class LinkSecurityController {

    private static final int DAY = 86_400;

    private final ScanJobRepository scans;
    private final RateLimiterService limits;

    public LinkSecurityController(ScanJobRepository scans, RateLimiterService limits) {
        this.scans = scans;
        this.limits = limits;
    }

    @Operation(summary = "See a link's safety", description = "Its state, whether a check is running, and the latest checks.")
    @GetMapping
    public LinkSecurity security(@PathVariable String shortId, @CurrentUser Long userId) {
        return scans.securityOf(shortId, userId).orElseThrow(() -> new NotFoundException("URL not found or not owned by you"));
    }

    @Operation(summary = "Check a link again", description = "Up to 5 times a day per link and 20 per account. While a check is waiting or running, this changes nothing.")
    @PostMapping("/recheck")
    public LinkSecurity recheck(@PathVariable String shortId, @CurrentUser Long userId) {
        if (!security(shortId, userId).checking()) {
            limits.checkLimit("rate:recheck:link:" + shortId, 5, DAY);
            limits.checkLimit("rate:recheck:user:" + userId, 20, DAY);
            scans.enqueue(shortId, ScanTrigger.MANUAL);
        }
        return security(shortId, userId);
    }
}
