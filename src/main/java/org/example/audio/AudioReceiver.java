package org.example.audio;

import org.freedesktop.gstreamer.Gst;


import static org.example.audio.NetworkLayer.startGrpcServer;


public class AudioReceiver {
    static AudioPipeline pipeline;
    public static void main(String[] args) {
        Gst.init("AudioReceiver");
        startGrpcServer();
        pipeline = new AudioPipeline();
        pipeline.start();
        InterfaceLayer.audioMenu(pipeline);
    }
}
