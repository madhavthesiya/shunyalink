package com.shunyalink.safety;

import com.shunyalink.exception.NotFoundException;
import com.shunyalink.rate.RateLimiterService;
import com.shunyalink.security.ClientIpResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Anyone can report a link (plan PR 10, ADR 0049). No account, so the limits count by network address. */
@RestController
@Tag(name = "LinkGuard", description = "What the safety checks found")
public class LinkReportController {

    private static final int DAY = 86_400;
    private static final int MAX_SHORT_ID = 64;

    private final LinkReports reports;
    private final RateLimiterService limits;
    private final ClientIpResolver ips;

    public LinkReportController(LinkReports reports, RateLimiterService limits, ClientIpResolver ips) {
        this.reports = reports;
        this.limits = limits;
        this.ips = ips;
    }

    @Operation(summary = "Report a link", description = "Asks for a check now; a report never blocks a link by itself. "
            + "One report a link a day, and 10 a day in all, from each network address.")
    @PostMapping("/api/v1/report/{shortId}")
    public ResponseEntity<Void> report(@PathVariable String shortId, @Valid @RequestBody LinkReportRequest request,
                                       HttpServletRequest http) {
        if (shortId.length() > MAX_SHORT_ID) {
            throw new NotFoundException("Link not found");
        }
        String who = ips.rateLimitSubject(http);
        limits.checkLimit("rate:report:ip:" + who, 10, DAY);
        limits.checkLimit("rate:report:link:" + shortId + ":" + who, 1, DAY);
        if (!reports.report(shortId, request.reason(), request.cleanNote())) {
            throw new NotFoundException("Link not found");
        }
        return ResponseEntity.accepted().build();
    }
}
