package dev.sinnerdupeguard.api;

import java.util.UUID;

public record TokenInfo(
    String tokenId,
    String itemType,
    UUID ownerId,
    TokenStatus status,
    int allowedCopies,
    int remainingUses,
    int observedCopies,
    UUID redeemerId
) {
}
