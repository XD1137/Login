package cn.mits.login;

/** Runtime compatibility policy for the NekoGate extension API. */
final class NekoGateApiCompatibility {
    private NekoGateApiCompatibility() { }

    static void requireVersion(int major, int minor) {
        if (major != 1 || minor < 6) {
            throw new IllegalStateException("NekoGate Extension API 1.6 or newer is required; found "
                    + major + "." + minor);
        }
    }
}
