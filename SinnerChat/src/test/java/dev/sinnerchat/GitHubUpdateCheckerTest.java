package dev.sinnerchat;

import dev.sinnermc.update.SinnerUpdateChecker;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GitHubUpdateCheckerTest {
    @Test
    void comparesNumericVersionParts() {
        assertTrue(SinnerUpdateChecker.isNewerVersion("0.10.0", "0.9.9"));
        assertTrue(SinnerUpdateChecker.isNewerVersion("0.1.1", "0.1.0"));
        assertFalse(SinnerUpdateChecker.isNewerVersion("0.1.0", "0.1.0"));
        assertFalse(SinnerUpdateChecker.isNewerVersion("0.1.0", "0.2.0"));
    }

    @Test
    void rejectsMalformedVersions() {
        assertThrows(IllegalArgumentException.class,
            () -> SinnerUpdateChecker.isNewerVersion("latest", "0.1.0"));
        assertThrows(IllegalArgumentException.class,
            () -> SinnerUpdateChecker.isNewerVersion("0.2", "0.1.0"));
    }
}
