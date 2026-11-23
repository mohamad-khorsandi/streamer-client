package org.example;

import org.freedesktop.gstreamer.Pad;
import org.freedesktop.gstreamer.PadProbeReturn;
import org.freedesktop.gstreamer.PadProbeType;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class PadBlocker {

    public static Pad.PROBE block(Pad pad) throws InterruptedException {

        CountDownLatch latch = new CountDownLatch(1);

        Pad.PROBE probe = (p, info) -> {
            System.out.println("Pad blocked!");
            latch.countDown();
            return PadProbeReturn.OK;
        };

        pad.addProbe(PadProbeType.BLOCK_DOWNSTREAM, probe);

        if (!latch.await(3, TimeUnit.SECONDS)) {
            pad.removeProbe(probe);
            throw new RuntimeException("Failed to block pad.");
        }

        return probe;
    }

    public static void unblock(Pad pad, Pad.PROBE probe) {
        pad.removeProbe(probe);
    }
}