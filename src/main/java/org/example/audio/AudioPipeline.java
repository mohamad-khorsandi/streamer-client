package org.example.audio;

import org.example.PadBlocker;
import org.example.video.VideoCodec;
import org.freedesktop.gstreamer.*;

import java.io.Closeable;
import java.io.Serializable;
import java.util.*;

class AudioPipeline {
    private final Pipeline pipeline;
    private final Element source;
    private final Element jitterBuffer;
    private final Element convert;
    private final Element resample;
    private final Element capsFilter;
    private final Element sink;

    private Bin decoderBin;

    private AudioCodec codec;

    public AudioPipeline() {
        pipeline = new Pipeline("audio-receiver");
        source = ElementFactory.make("udpsrc", "source");
        source.set("port", 5002);

        Caps caps = Caps.fromString(
                "application/x-rtp," +
                        "media=audio," +
                        "encoding-name=OPUS," +
                        "payload=97," +
                        "clock-rate=48000," +
                        "encoding-params=2"
        );

        source.set("caps", caps);

        jitterBuffer = ElementFactory.make("rtpjitterbuffer", "jitter-buffer");
        jitterBuffer.set("latency", 100);

        convert = ElementFactory.make("audioconvert", "convert");

        resample = ElementFactory.make("audioresample", "resample");

        capsFilter = ElementFactory.make("capsfilter", "audio-caps");

        capsFilter.set("caps", Caps.fromString(
                "audio/x-raw," +
                        "format=S16LE," +
                        "rate=48000," +
                        "channels=2," +
                        "layout=interleaved"
        ));

        sink = ElementFactory.make("directsoundsink", "sink");

        codec = AudioCodec.OPUS;
        decoderBin = codec.bin;

        pipeline.addMany(
                source, jitterBuffer, decoderBin,
                convert, resample, capsFilter, sink
        );

        Element.linkMany(
                source, jitterBuffer, decoderBin,
                convert, resample, capsFilter, sink
        );
    }

    public void start() {
        pipeline.play();
    }

    public void stop() {
        pipeline.stop();
        pipeline.dispose();
    }

    public void changeCodec(AudioCodec newCodec) {

        if (newCodec == codec) {
            System.out.println("Codec is already selected.");
            return;
        }

        Pad pad = jitterBuffer.getStaticPad("src");
        Pad.PROBE probe = null;

        try {

            // 1. Block incoming data
            probe = PadBlocker.block(pad);

            // 2. Pause pipeline
            StateChangeReturn result = pipeline.setState(State.PAUSED);

            System.out.println("Pause result: " + result);

            State currentState = pipeline.getState(ClockTime.fromMillis(3000));

            System.out.println("Pause state: " + currentState);

            if (currentState != State.PAUSED) {
                throw new IllegalStateException("Pipeline failed to reach PAUSED");
            }

            // 3. Unlink old decoder
            jitterBuffer.unlink(decoderBin);
            decoderBin.unlink(convert);

            // 4. Stop old decoder
            decoderBin.setState(State.NULL);
            decoderBin.getState(ClockTime.fromMillis(1000));

            // 5. Remove old decoder
            pipeline.remove(decoderBin);

            // 6. Update RTP caps
            setAudioCaps(newCodec);

            // 7. Add new decoder
            decoderBin = newCodec.bin;
            pipeline.add(decoderBin);

            // 8. Link new decoder
            if (!jitterBuffer.link(decoderBin)) {
                throw new IllegalStateException("Failed to link jitter buffer to decoder");
            }

            if (!decoderBin.link(convert)) {
                throw new IllegalStateException("Failed to link decoder to convert");
            }

            if (!jitterBuffer.link(decoderBin)) {
                throw new IllegalStateException("Failed to link jitter buffer to decoder");
            }

            if (!decoderBin.link(convert)) {
                throw new IllegalStateException("Failed to link decoder to convert");
            }
            // 9. Synchronize new decoder
            boolean synced = decoderBin.syncStateWithParent();

            System.out.println("Decoder synced: " + synced);

            if (!synced) {
                throw new IllegalStateException("Failed to synchronize decoder state");
            }

            // 10. Unblock pad
            PadBlocker.unblock(pad, probe);
            probe = null;

            // 11. Resume pipeline
            result = pipeline.setState(State.PLAYING);

            System.out.println("Playing result: " + result);

            currentState = pipeline.getState(ClockTime.fromMillis(3000));

            System.out.println("Playing state: " + currentState);

            if (currentState != State.PLAYING) {
                throw new IllegalStateException("Pipeline failed to reach PLAYING");
            }

            // 12. Update current codec
            codec = newCodec;

            System.out.println("Audio codec changed successfully to " + codec);

        } catch (Exception e) {

            throw new RuntimeException("Failed to change audio codec", e);

        } finally {

            if (probe != null) {
                PadBlocker.unblock(pad, probe);
            }

            pad.dispose();
        }
    }

    private void setAudioCaps(AudioCodec codec) {

        Caps caps;

        if (codec == AudioCodec.OPUS) {
            caps = Caps.fromString(
                    "application/x-rtp," +
                            "media=audio," +
                            "encoding-name=OPUS," +
                            "payload=97," +
                            "clock-rate=48000," +
                            "encoding-params=2"
            );
        } else {
            caps = Caps.fromString(
                    "application/x-rtp," +
                            "media=audio," +
                            "encoding-name=PCMU," +
                            "payload=0," +
                            "clock-rate=8000"
            );
        }

        source.set("caps", caps);
    }

    private void printState() {
        System.out.println("Pipeline: " + pipeline.getState());
        System.out.println("Source: " + source.getState());
        System.out.println("JitterBuffer: " + jitterBuffer.getState());
        System.out.println("Decoder: " + codec.bin.getState());
        System.out.println("Convert: " + convert.getState());
        System.out.println("Sink: " + sink.getState());
    }
}
