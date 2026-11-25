package org.example.audio;

import org.freedesktop.gstreamer.*;

class AudioPipeline {
    private static final int DEFAULT_JITTER_BUFFER_LATENCY_MS = 100;
    private static final int MAX_JITTER_BUFFER_LATENCY_MS = 5000;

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
        caps.dispose();

        jitterBuffer = ElementFactory.make("rtpjitterbuffer", "jitter-buffer");
        jitterBuffer.set("latency", DEFAULT_JITTER_BUFFER_LATENCY_MS);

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

    public boolean setJitterBufferLatency(int latencyMs) {
        if (latencyMs < 0 || latencyMs > MAX_JITTER_BUFFER_LATENCY_MS) {
            return false;
        }
        jitterBuffer.set("latency", latencyMs);
        return true;
    }

    public int getJitterBufferLatency() {
        return ((Number) jitterBuffer.get("latency")).intValue();
    }

    public void printJitterBufferStatus() {
        System.out.println("Audio jitter buffer:");
        System.out.println("  latency: " + jitterBuffer.get("latency") + " ms");
        System.out.println("  state: " + jitterBuffer.getState());
        try {
            Object stats = jitterBuffer.get("stats");
            System.out.println("  RTP stats: " + (stats == null ? "unavailable" : stats));
        } catch (RuntimeException e) {
            System.out.println("  RTP stats unavailable: " + e.getMessage());
        }
    }

    public void changeCodec(AudioCodec newCodec) {

        if (newCodec == codec) {
            System.out.println("Codec is already selected.");
            return;
        }

        try {
            // The sender blocks its RTP output before calling this RPC, so there
            // may be no buffer to trigger a downstream blocking probe here.
            // Pause the receiver directly instead of waiting for another buffer.
            StateChangeReturn result = pipeline.setState(State.PAUSED);

            System.out.println("Pause result: " + result);

            State currentState = pipeline.getState(ClockTime.fromMillis(3000));

            System.out.println("Pause state: " + currentState);

            if (currentState != State.PAUSED) {
                throw new IllegalStateException("Pipeline failed to reach PAUSED");
            }

            // Reset the jitter buffer's cached RTP payload mapping (for example
            // OPUS PT 97) before it receives the new stream's caps and PT.
            jitterBuffer.setState(State.READY);
            jitterBuffer.getState(ClockTime.fromMillis(1000));

            // Unlink old decoder
            jitterBuffer.unlink(decoderBin);
            decoderBin.unlink(convert);

            // Stop old decoder
            decoderBin.setState(State.NULL);
            decoderBin.getState(ClockTime.fromMillis(1000));

            // Remove old decoder
            pipeline.remove(decoderBin);

            // Update RTP caps
            setAudioCaps(newCodec);

            // Add new decoder
            decoderBin = newCodec.bin;
            pipeline.add(decoderBin);

            // Link new decoder
            if (!jitterBuffer.link(decoderBin)) {
                throw new IllegalStateException("Failed to link jitter buffer to decoder");
            }

            if (!decoderBin.link(convert)) {
                throw new IllegalStateException("Failed to link decoder to convert");
            }

            if (!jitterBuffer.syncStateWithParent()) {
                throw new IllegalStateException("Failed to synchronize jitter buffer state");
            }

            // Synchronize new decoder
            boolean synced = decoderBin.syncStateWithParent();

            System.out.println("Decoder synced: " + synced);

            if (!synced) {
                throw new IllegalStateException("Failed to synchronize decoder state");
            }

            // Resume pipeline. The sender resumes its output after this RPC
            // returns and its local encoder has changed.
            result = pipeline.setState(State.PLAYING);

            System.out.println("Playing result: " + result);

            if (result == StateChangeReturn.FAILURE) {
                throw new IllegalStateException("Pipeline rejected the PLAYING state");
            }

            // This is a live UDP source. While the sender is blocked waiting for
            // this RPC, the pipeline can remain PAUSED until the first new packet
            // arrives. ASYNC is therefore a successful state transition here.

            // Update current codec
            codec = newCodec;

            System.out.println("Audio codec changed successfully to " + codec);

        } catch (Exception e) {

            throw new RuntimeException("Failed to change audio codec", e);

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

        try {
            source.set("caps", caps);
        } finally {
            caps.dispose();
        }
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
