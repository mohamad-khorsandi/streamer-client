package org.example;

import org.freedesktop.gstreamer.Gst;
import org.freedesktop.gstreamer.Pipeline;

import java.net.URISyntaxException;

public class VideoReceiver {
     void receiveVideo() throws InterruptedException, URISyntaxException {
        Gst.init("VideoReceiver");

        String pipelineDescription =
                "udpsrc port=5000 " +
                        "caps=\"application/x-rtp,media=video,encoding-name=H264,payload=96,clock-rate=90000\" " +
                        "! rtpjitterbuffer latency=100 " +
                        "! rtph264depay " +
                        "! h264parse " +
                        "! avdec_h264 " +
                        "! videoconvert " +
                        "! autovideosink";

        Pipeline pipeline = (Pipeline) Gst.parseLaunch(pipelineDescription);

        System.out.println("Receiver started...");

        pipeline.play();

        Thread.currentThread().join();

        pipeline.stop();
        pipeline.dispose();

        System.out.println("Receiver stopped.");
    }
}
