package org.example.audio;

import org.freedesktop.gstreamer.Element;
import org.freedesktop.gstreamer.ElementFactory;
import org.freedesktop.gstreamer.Gst;
import org.freedesktop.gstreamer.Pipeline;


import static org.example.audio.NetworkLayer.startGrpcServer;


public class AudioReceiver {
    static AudioPipeline pipeline;
    public static void main(String[] args) {
        Gst.init("AudioReceiver");
        startGrpcServer();
        pipeline = new AudioPipeline();
        pipeline.start();
    }
}