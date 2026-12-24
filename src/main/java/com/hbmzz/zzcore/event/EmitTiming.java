package com.hbmzz.zzcore.event;

/**
 * EmitTiming — WHEN a session event reaches the bus relative to the kernel
 * command that causes it (zz-core v1, pending decision).
 *
 * <p><b>THIS IS A DECISION POINT, NOT AN IMPLEMENTATION DETAIL.</b> A scram
 * announced before the kernel takes effect and one announced after are two
 * different contracts for every listener: they disagree about what world a
 * listener sees, and about whether an event can be outstanding while the
 * kernel has not accepted the command. That is state-machine semantics. The
 * ruling belongs to Faggy, and until it lands nothing here may be treated
 * as settled.
 *
 * <p>Why an enum instead of leaving the current code order alone: the current
 * order (kernel call, then emit) would otherwise read as a decision that was
 * made. It was not — it is what the code happened to do while the question
 * was still open. Making the choice an explicit type means the open question
 * is visible at every call site and in every test, instead of hiding in a
 * line order that nobody re-read.
 *
 * <p>Deliberately NOT configurable from a config file. {@code ConfigLoaders}
 * reads ORDER-of-events from config because order is data. Timing is not
 * data; it is a ruling. A text file that could flip this would let a config
 * edit resolve a question the director has not answered — the same reason
 * the opening skip policy is not read from config.
 */
public enum EmitTiming {

    /**
     * The question has not been answered yet. This is the DEFAULT and the
     * only state the session is allowed to be in before the ruling lands.
     *
     * <p>A session whose timing is undecided does not pick a side and run:
     * it refuses to emit a scram at all. Silence is recoverable — someone
     * notices the plant is not responding and comes looking. A guessed
     * ordering is not recoverable, because it looks exactly like a decision
     * that was made, on purpose, and reviewed.
     */
    UNDECIDED,

    /**
     * Emit BEFORE the kernel command.
     *
     * <p>A listener hears the decision first and can act before the kernel
     * takes effect. Two consequences come with it: the listener reads the
     * PRE-command world, and the event is already on the bus if the kernel
     * call throws — an announcement of something that did not happen.
     */
    BEFORE_KERNEL,

    /**
     * Emit AFTER the kernel command.
     *
     * <p>A listener reads the POST-command world, so a renderer cannot keep
     * drawing a plant that has already shut down. The cost: a listener that
     * throws can see the command as already applied, and a listener cannot
     * intervene before the kernel acts.
     */
    AFTER_KERNEL
}