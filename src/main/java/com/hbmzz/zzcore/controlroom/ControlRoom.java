package com.hbmzz.zzcore.controlroom;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * ControlRoom — control-room node registry (zz-core v1, step 3 skeleton).
 *
 * <p>Nodes are CONFIG-DRIVEN: the registry is built from a node-name list
 * supplied by configuration, never from a hardcoded layout. The node list
 * itself is a PENDING DECISION (awaiting director), so this class carries
 * no built-in names and no built-in count.
 *
 * <p>Requirement "node count no fewer than DFC basic control count" is
 * enforced by {@link #validateAgainstBaseline(int)} — but the baseline is
 * a CALLER-SUPPLIED number, not a constant baked in here.
 */
public final class ControlRoom {

    private final List<String> nodeNames;

    /**
     * Build a registry from a config-supplied node-name list. An empty
     * list is legal (means "config not yet delivered"), but will fail
     * baseline validation — it is not a shipped state.
     */
    public ControlRoom(List<String> nodeNames) {
        if (nodeNames == null) {
            throw new IllegalArgumentException("nodeNames must not be null");
        }
        this.nodeNames = Collections.unmodifiableList(new ArrayList<>(nodeNames));
    }

    public List<String> nodeNames() {
        return nodeNames;
    }

    public int nodeCount() {
        return nodeNames.size();
    }

    public boolean hasNode(String name) {
        return nodeNames.contains(name);
    }

    /**
     * Enforce "no fewer than DFC basic control count". The baseline count
     * comes from the caller (config / director's list), NOT from a constant
     * in this class.
     *
     * @throws IllegalArgumentException if the registry has fewer nodes
     *         than the supplied baseline.
     */
    public void validateAgainstBaseline(int dfcBaselineCount) {
        if (dfcBaselineCount < 0) {
            throw new IllegalArgumentException("baseline count must be >= 0");
        }
        if (nodeNames.size() < dfcBaselineCount) {
            throw new IllegalArgumentException(
                    "control room has " + nodeNames.size()
                            + " nodes, below DFC baseline " + dfcBaselineCount);
        }
    }
}