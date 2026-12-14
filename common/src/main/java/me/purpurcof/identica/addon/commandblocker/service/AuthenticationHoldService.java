package me.purpurcof.identica.addon.commandblocker.service;

import java.util.UUID;

/**
 * Tells whether a connection is still inside the login flow.
 */
public interface AuthenticationHoldService {

    /**
     * @param connectionUniqueId connection unique id
     * @return {@code true} while the connection has not reached the server it plays on
     */
    boolean isHeld(UUID connectionUniqueId);
}
