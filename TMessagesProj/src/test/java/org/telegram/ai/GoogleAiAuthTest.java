package org.telegram.ai;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GoogleAiAuthTest {

    @Test
    public void tokenIsFreshBeforeItsExpiry() {
        assertTrue(GoogleAiAuth.isFresh(1_000L, 999L));
    }

    @Test
    public void tokenIsStaleAtAndAfterItsExpiry() {
        assertFalse(GoogleAiAuth.isFresh(1_000L, 1_000L));
        assertFalse(GoogleAiAuth.isFresh(1_000L, 5_000L));
    }

    @Test
    public void refreshHappensBeforeTheHourIsUp() {
        // Google tokens last an hour; the app should refresh earlier than that.
        assertTrue(GoogleAiAuth.TOKEN_LIFETIME_MS < 60L * 60L * 1000L);
    }
}
