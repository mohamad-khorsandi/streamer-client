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
        if (codec == newCodec)
            return;

        Pad pad = jitterBuffer.getStaticPad("src");
        Pad.PROBE probe = null;

        try {
            probe = PadBlocker.block(pad);

            pipeline.setState(State.PAUSED);
            pipeline.getState(ClockTime.NONE);

            jitterBuffer.unlink(decoderBin);
            decoderBin.unlink(convert);

            pipeline.remove(decoderBin);

            decoderBin = newCodec.bin;
            pipeline.add(decoderBin);

            setAudioCaps(newCodec);

            Element.linkMany(
                    jitterBuffer, decoderBin,
                    convert, resample, capsFilter, sink
            );

            decoderBin.syncStateWithParent();

            pipeline.setState(State.PLAYING);
            pipeline.getState(ClockTime.NONE);

            codec = newCodec;

        } catch (Exception e) {
            throw new RuntimeException("Failed to change audio codec", e);
        } finally {
            if (probe != null)
                PadBlocker.unblock(pad, probe);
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
}
