package org.example.audio;

import org.freedesktop.gstreamer.*;
import java.util.HashMap;
import java.util.Map;

class AudioPipeline {
    private static final int DEFAULT_JITTER_BUFFER_LATENCY_MS = 100;
    private static final int MAX_JITTER_BUFFER_LATENCY_MS = 5000;

    private final Pipeline pipeline;
    private final Element source;
    private final Element rtcpSource;
    private final Element rtcpSink;
    private final Element rtpBin;
    private Element rtpQueue;
    private final Element convert;
    private final Element resample;
    private final Element capsFilter;
    private final Element sink;

    private Bin decoderBin;
    private AudioCodec codec = AudioCodec.OPUS;
    private Pad activeRtpSourcePad;
    private final Map<Integer, Pad> rtpSourcePadsByPayload = new HashMap<>();

    AudioPipeline() {
        pipeline = new Pipeline("audio-receiver");

        source = ElementFactory.make("udpsrc", "rtp-source");
        source.set("port", 5002);
        setAudioCaps(codec);

        rtcpSource = ElementFactory.make("udpsrc", "rtcp-source");
        rtcpSource.set("port", 5006);
        Caps rtcpCaps = Caps.fromString("application/x-rtcp");
        rtcpSource.set("caps", rtcpCaps);
        rtcpCaps.dispose();

        rtcpSink = ElementFactory.make("udpsink", "rtcp-sink");
        rtcpSink.set("host", "127.0.0.1");
        rtcpSink.set("port", 5007);
        rtcpSink.set("sync", false);
        rtcpSink.set("async", false);

        rtpBin = ElementFactory.make("rtpbin", "rtp-session");
        rtpBin.set("latency", DEFAULT_JITTER_BUFFER_LATENCY_MS);
        rtpBin.connect((Element.PAD_ADDED) this::onRtpPadAdded);
        rtpQueue = ElementFactory.make("queue", "rtp-output-queue");

        convert = ElementFactory.make("audioconvert", "convert");
        resample = ElementFactory.make("audioresample", "resample");
        capsFilter = ElementFactory.make("capsfilter", "audio-caps");
        Caps rawCaps = Caps.fromString(
                "audio/x-raw,format=S16LE,rate=48000,channels=2,layout=interleaved"
        );
        capsFilter.set("caps", rawCaps);
        rawCaps.dispose();

        sink = ElementFactory.make("directsoundsink", "sink");
        decoderBin = codec.bin;

        pipeline.addMany(source, rtcpSource, rtcpSink, rtpBin, rtpQueue, decoderBin,
                convert, resample, capsFilter, sink);

        Pad recvRtpSink = rtpBin.getRequestPad("recv_rtp_sink_0");
        Pad recvRtcpSink = rtpBin.getRequestPad("recv_rtcp_sink_0");
        Pad sendRtcpSource = rtpBin.getRequestPad("send_rtcp_src_0");
        linkPads(source.getStaticPad("src"), recvRtpSink);
        linkPads(rtcpSource.getStaticPad("src"), recvRtcpSink);
        linkPads(sendRtcpSource, rtcpSink.getStaticPad("sink"));
        Element.linkMany(rtpQueue, decoderBin, convert, resample, capsFilter, sink);
    }

    private static void linkPads(Pad sourcePad, Pad sinkPad) {
        try {
            sourcePad.link(sinkPad);
        } catch (PadLinkException e) {
            throw new IllegalStateException("Failed to link " + sourcePad.getName()
                    + " to " + sinkPad.getName(), e);
        }
    }

    private static void unlinkPad(Pad pad) {
        Pad peer = pad.getPeer();
        if (peer != null) {
            pad.unlink(peer);
        }
    }

    private synchronized void onRtpPadAdded(Element element, Pad pad) {
        if (!pad.getName().startsWith("recv_rtp_src_0_")) {
            return;
        }

        try {
            int payload = Integer.parseInt(pad.getName().substring(pad.getName().lastIndexOf('_') + 1));
            rtpSourcePadsByPayload.put(payload, pad);
            if (payload == payloadType(codec)) {
                linkActiveRtpPad(pad);
            }
        } catch (RuntimeException e) {
            System.err.println("Could not connect incoming audio RTP stream: " + e.getMessage());
        }
    }

    private static int payloadType(AudioCodec audioCodec) {
        return audioCodec == AudioCodec.OPUS ? 97 : 0;
    }

    private void linkActiveRtpPad(Pad pad) {
        if (activeRtpSourcePad != null && activeRtpSourcePad != pad
                && activeRtpSourcePad.isLinked()) {
            activeRtpSourcePad.unlink(activeRtpSourcePad.getPeer());
        }
        activeRtpSourcePad = pad;
        if (!pad.isLinked()) {
            linkPads(pad, rtpQueue.getStaticPad("sink"));
        }
    }

    private void setAudioCaps(AudioCodec audioCodec) {
        String capsString = audioCodec == AudioCodec.OPUS
                ? "application/x-rtp,media=audio,encoding-name=OPUS,payload=97,clock-rate=48000,encoding-params=2"
                : "application/x-rtp,media=audio,encoding-name=PCMU,payload=0,clock-rate=8000";
        Caps caps = Caps.fromString(capsString);
        try {
            source.set("caps", caps);
        } finally {
            caps.dispose();
        }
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
        rtpBin.set("latency", latencyMs);
        return true;
    }

    public int getJitterBufferLatency() {
        return ((Number) rtpBin.get("latency")).intValue();
    }

    public void printJitterBufferStatus() {
        System.out.println("Audio RTP session:");
        System.out.println("  jitter buffer latency: " + getJitterBufferLatency() + " ms");
        System.out.println("  session state: " + rtpBin.getState());
        try {
            Object stats = rtpBin.get("stats");
            System.out.println("  RTP/RTCP stats: " + (stats == null ? "unavailable" : stats));
        } catch (RuntimeException e) {
            System.out.println("  RTP/RTCP stats unavailable: " + e.getMessage());
        }
    }

    public synchronized void changeCodec(AudioCodec newCodec) {
        if (newCodec == codec) {
            System.out.println("Codec is already selected.");
            return;
        }

        try {
            StateChangeReturn result = pipeline.setState(State.PAUSED);
            State currentState = pipeline.getState(ClockTime.fromMillis(3000));
            if (currentState != State.PAUSED) {
                throw new IllegalStateException("Pipeline failed to reach PAUSED: " + result);
            }

            if (activeRtpSourcePad != null && activeRtpSourcePad.isLinked()) {
                activeRtpSourcePad.unlink(activeRtpSourcePad.getPeer());
            }
            unlinkPad(rtpQueue.getStaticPad("src"));
            unlinkPad(decoderBin.getStaticPad("src"));
            decoderBin.setState(State.NULL);
            if (!pipeline.remove(decoderBin) || !pipeline.remove(rtpQueue)) {
                throw new IllegalStateException("Failed to remove old audio decoder path");
            }

            setAudioCaps(newCodec);
            decoderBin = newCodec.bin;
            rtpQueue = ElementFactory.make("queue", "rtp-output-queue-" + payloadType(newCodec));
            if (!pipeline.add(rtpQueue)) {
                throw new IllegalStateException("Failed to add audio RTP queue");
            }
            if (!pipeline.add(decoderBin)) {
                throw new IllegalStateException("Failed to add audio decoder to pipeline");
            }
            linkPads(rtpQueue.getStaticPad("src"), decoderBin.getStaticPad("sink"));
            linkPads(decoderBin.getStaticPad("src"), convert.getStaticPad("sink"));

            if (!decoderBin.syncStateWithParent()) {
                throw new IllegalStateException("Failed to synchronize decoder state");
            }

            result = pipeline.setState(State.PLAYING);
            if (result == StateChangeReturn.FAILURE) {
                throw new IllegalStateException("Pipeline rejected the PLAYING state");
            }

            codec = newCodec;
            activeRtpSourcePad = null;
            Pad cachedPad = rtpSourcePadsByPayload.get(payloadType(newCodec));
            if (cachedPad != null) {
                linkActiveRtpPad(cachedPad);
            }
            System.out.println("Audio codec changed successfully to " + codec);
        } catch (Exception e) {
            throw new RuntimeException("Failed to change audio codec", e);
        }
    }
}
