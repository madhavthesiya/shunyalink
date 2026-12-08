package com.shunyalink.usage;

import com.shunyalink.exception.NotFoundException;
import com.shunyalink.safety.LinkReview;
import com.shunyalink.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Usage in totals, for the real-users phase (plan PR 15). Like the review queue, it doesn't exist to anyone but an operator. */
@RestController
@RequestMapping("/api/v1/admin/usage")
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Usage", description = "For operators: how much the site is used, in totals only")
public class UsageController {

    private final UsageNumbers numbers;
    private final LinkReview review;

    public UsageController(UsageNumbers numbers, LinkReview review) {
        this.numbers = numbers;
        this.review = review;
    }

    @Operation(summary = "Read the usage numbers", description = "Totals and the last 7 days. Operators' own accounts and links are left out.")
    @GetMapping
    public UsageNumbers.Usage usage(@CurrentUser Long userId) {
        if (!review.isOperator(userId)) {
            throw new NotFoundException("Not found");
        }
        return numbers.now();
    }
}
