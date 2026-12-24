package com.hbmzz.zzcore.event;

/**
 * BusInheritor — a module that takes its {@link EventBus} from the session
 * it is built on, rather than from its own caller.
 *
 * <p>Why this exists: before it, every module carried its own
 * {@code setEventBus} and the caller had to remember to call it on the
 * session AND the opening script AND the backup-power controller. Forgetting
 * one call did not throw — that module simply went silent on the bus, and
 * the renderer would keep drawing a state the game had already left. A
 * missed wire that fails silently is the worst kind.
 *
 * <p>The session now pushes the bus to every registered inheritor when it
 * is attached. An explicit {@code setEventBus} on a module withdraws the
 * registration, so a deliberate override is not overwritten later.
 *
 * <p>Implemented by the modules in {@code opening} and {@code power}. The
 * interface lives here, next to the bus, because the modules that implement
 * it are in different packages from the session that calls it.
 */
public interface BusInheritor {

    /**
     * Hand this module the bus to emit through. Called by the session when
     * its own bus is attached, and once at module construction when the
     * session already has one.
     *
     * @param bus the bus to emit through, never null
     */
    void adoptBus(EventBus bus);
}