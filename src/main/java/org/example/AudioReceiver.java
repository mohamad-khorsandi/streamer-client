package org.example;

import org.freedesktop.gstreamer.Gst;
import org.freedesktop.gstreamer.Pipeline;

public class AudioReceiver {
    public void receiveAudio() throws Exception {
        Gst.init("AudioReceiver");

        String pipelineDescription =
                "udpsrc port=5002 " +
                        "caps=\"application/x-rtp,media=audio,encoding-name=OPUS,payload=97,clock-rate=48000,encoding-params=2\" " +
                        "! rtpjitterbuffer latency=100 " +
                        "! rtpopusdepay " +
                        "! opusdec " +
                        "! audioconvert " +
                        "! audioresample " +
                        "! autoaudiosink";

        Pipeline pipeline =
                (Pipeline) Gst.parseLaunch(pipelineDescription);

        System.out.println("Audio Receiver Started...");

        pipeline.play();

        Thread.currentThread().join();
    }

    private void commandLineInteraction() {

    }
}
