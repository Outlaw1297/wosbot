package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LoggedInElsewhereClassifierTest {

    @Test
    void matchesCanonicalTipsBody() {
        assertTrue(LoggedInElsewhereClassifier.matches(
                "Tips",
                "The account has been logged in on another device. Please sign in again on this device."));
    }

    @Test
    void toleratesOcrNoiseInBody() {
        assertTrue(LoggedInElsewhereClassifier.matchesBody(
                "The account has been logged ln on another device Please sign in again on this device"));
        assertTrue(LoggedInElsewhereClassifier.matchesBody(
                "account logged in on another device"));
    }

    @Test
    void rejectsUnrelatedTipsAndAbnormalDevice() {
        assertFalse(LoggedInElsewhereClassifier.matchesBody(
                "Abnormal device environment. Please change device and reconnect."));
        assertFalse(LoggedInElsewhereClassifier.matchesBody("Welcome back"));
        assertFalse(LoggedInElsewhereClassifier.matchesBody(""));
        assertFalse(LoggedInElsewhereClassifier.matches(null, null));
    }
}
