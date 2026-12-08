package io.github.pozii.uru.core;

import java.net.InetAddress;

public final class LocalGuard {

    private LocalGuard() {}

    public static boolean isLocal(String bindAddress) {
        try {
            return !bindAddress.isBlank() && InetAddress.getByName(bindAddress).isLoopbackAddress();
        } catch (Exception e) {
            return false;
        }
    }
}
