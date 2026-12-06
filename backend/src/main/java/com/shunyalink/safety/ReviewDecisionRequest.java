package com.shunyalink.safety;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * An operator's decision. {@code securityVersion} is the version the operator was looking at: if the link changed since, the
 * decision is refused, so nobody allows a link on the strength of a check that has since been replaced.
 */
public record ReviewDecisionRequest(
        @NotNull(message = "Choose allow or block") ReviewDecision decision,
        @NotBlank(message = "Say why") @Size(max = 500, message = "Keep the reason under 500 characters") String reason,
        @NotNull(message = "Say which version of the link you looked at") Long securityVersion) {
}
