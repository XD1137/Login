package cn.mits.login;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class NekoGateApiCompatibilityTest {
    @Test
    void acceptsCurrentApi() {
        assertDoesNotThrow(() -> NekoGateApiCompatibility.requireVersion(1, 6));
        assertDoesNotThrow(() -> NekoGateApiCompatibility.requireVersion(1, 7));
    }

    @Test
    void rejectsOlderOrIncompatibleApi() {
        assertThrows(IllegalStateException.class, () -> NekoGateApiCompatibility.requireVersion(1, 5));
        assertThrows(IllegalStateException.class, () -> NekoGateApiCompatibility.requireVersion(2, 0));
    }
}
