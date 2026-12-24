package com.hbmzz.zzcore.session;

import com.hbmzz.zzcore.kernel.KernelBridge;

/**
 * Recording stub kernel for headless tests: remembers every command the
 * session issued and advances a fake clock. No physics, no rbmk-sim
 * dependency — session tests must pass without the kernel jar.
 */
public final class StubKernel implements KernelBridge {

    public double lastPumpDemand = Double.NaN;
    public double lastAuxDemand = Double.NaN;
    int scramCount = 0;
    int stepCount = 0;
    double elapsed = 0.0;

    @Override
    public void step() {
        stepCount++;
        elapsed += 1.0;
    }

    @Override
    public void setPumpDemand(double v) {
        lastPumpDemand = v;
    }

    @Override
    public void setAuxPumpDemand(double v) {
        lastAuxDemand = v;
    }

    @Override
    public void scram() {
        scramCount++;
    }

    @Override
    public double powerMw() {
        return 0.0;
    }

    @Override
    public double elapsedSeconds() {
        return elapsed;
    }
}