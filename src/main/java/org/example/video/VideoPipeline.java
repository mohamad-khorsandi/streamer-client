package org.example.video;

import org.freedesktop.gstreamer.*;
import java.util.HashMap;
import java.util.Map;

public class VideoPipeline {
   private static final int DEFAULT_JITTER_BUFFER_LATENCY_MS = 100;
   private static final int MAX_JITTER_BUFFER_LATENCY_MS = 5000;

   private final Pipeline pipeline;
   private final Element rtpSource;
   private final Element rtcpSource;
   private final Element rtcpSink;
   private final Element rtpBin;
   private Element rtpQueue;
   private final Element convert;
   private final Element sink;

   private VideoCodec codec = VideoCodec.H264;
   private Pad activeRtpSourcePad;
   private final Map<Integer, Pad> rtpSourcePadsByPayload = new HashMap<>();

   public VideoPipeline() {
      pipeline = new Pipeline("video-receiver");

      rtpSource = ElementFactory.make("udpsrc", "rtp-source");
      rtpSource.set("port", 5000);
      setRtpCaps(codec);

      rtcpSource = ElementFactory.make("udpsrc", "rtcp-source");
      rtcpSource.set("port", 5004);
      Caps rtcpCaps = Caps.fromString("application/x-rtcp");
      rtcpSource.set("caps", rtcpCaps);
      rtcpCaps.dispose();

      rtcpSink = ElementFactory.make("udpsink", "rtcp-sink");
      rtcpSink.set("host", "127.0.0.1");
      rtcpSink.set("port", 5005);
      rtcpSink.set("sync", false);
      rtcpSink.set("async", false);

      rtpBin = ElementFactory.make("rtpbin", "rtp-session");
      rtpBin.set("latency", DEFAULT_JITTER_BUFFER_LATENCY_MS);
      rtpBin.connect((Element.PAD_ADDED) this::onRtpPadAdded);
      rtpQueue = ElementFactory.make("queue", "rtp-output-queue");

      convert = ElementFactory.make("videoconvert", "convert");
      sink = ElementFactory.make("autovideosink", "sink");

      pipeline.addMany(rtpSource, rtcpSource, rtcpSink, rtpBin, rtpQueue, codec.bin, convert, sink);

      Pad recvRtpSink = rtpBin.getRequestPad("recv_rtp_sink_0");
      Pad recvRtcpSink = rtpBin.getRequestPad("recv_rtcp_sink_0");
      Pad sendRtcpSource = rtpBin.getRequestPad("send_rtcp_src_0");
      linkPads(rtpSource.getStaticPad("src"), recvRtpSink);
      linkPads(rtcpSource.getStaticPad("src"), recvRtcpSink);
      linkPads(sendRtcpSource, rtcpSink.getStaticPad("sink"));
      Element.linkMany(rtpQueue, codec.bin, convert, sink);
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

   private Caps createRtpCaps(VideoCodec videoCodec) {
      return Caps.fromString("application/x-rtp,media=video,encoding-name="
              + videoCodec + ",payload=" + payloadType(videoCodec) + ",clock-rate=90000");
   }

   private static int payloadType(VideoCodec videoCodec) {
      return videoCodec == VideoCodec.VP8 ? 97 : 96;
   }

   private void setRtpCaps(VideoCodec videoCodec) {
      Caps caps = createRtpCaps(videoCodec);
      try {
         rtpSource.set("caps", caps);
      } finally {
         caps.dispose();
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
         System.err.println("Could not connect incoming video RTP stream: " + e.getMessage());
      }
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

   public void start() {
      pipeline.play();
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
      System.out.println("Video RTP session:");
      System.out.println("  jitter buffer latency: " + getJitterBufferLatency() + " ms");
      System.out.println("  session state: " + rtpBin.getState());
      try {
         Object stats = rtpBin.get("stats");
         System.out.println("  RTP/RTCP stats: " + (stats == null ? "unavailable" : stats));
      } catch (RuntimeException e) {
         System.out.println("  RTP/RTCP stats unavailable: " + e.getMessage());
      }
   }

   public synchronized void changeCodec(VideoCodec newCodec) {
      if (newCodec == codec) {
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
         unlinkPad(codec.bin.getStaticPad("sink"));
         unlinkPad(codec.bin.getStaticPad("src"));
         unlinkPad(convert.getStaticPad("sink"));
         codec.bin.setState(State.NULL);
         if (!pipeline.remove(codec.bin)) {
            throw new IllegalStateException("Failed to remove old decoder from video pipeline");
         }
         if (!pipeline.remove(rtpQueue)) {
            throw new IllegalStateException("Failed to replace video RTP queue");
         }

         setRtpCaps(newCodec);
         rtpQueue = ElementFactory.make("queue", "rtp-output-queue-" + payloadType(newCodec));
         if (!pipeline.add(rtpQueue)) {
            throw new IllegalStateException("Failed to add video RTP queue");
         }
         if (!pipeline.add(newCodec.bin)) {
            throw new IllegalStateException("Failed to add decoder to video pipeline");
         }
         linkPads(rtpQueue.getStaticPad("src"), newCodec.bin.getStaticPad("sink"));
         linkPads(newCodec.bin.getStaticPad("src"), convert.getStaticPad("sink"));
         activeRtpSourcePad = null;

         if (!newCodec.bin.syncStateWithParent()) {
            throw new IllegalStateException("Failed to synchronize decoder state");
         }

         result = pipeline.setState(State.PLAYING);
         if (result == StateChangeReturn.FAILURE) {
            throw new IllegalStateException("Pipeline rejected the PLAYING state");
         }

         codec = newCodec;
         Pad cachedPad = rtpSourcePadsByPayload.get(payloadType(newCodec));
         if (cachedPad != null) {
            linkActiveRtpPad(cachedPad);
         }
         System.out.println("Video codec changed successfully to " + codec);
      } catch (Exception e) {
         throw new RuntimeException("Failed to change video codec", e);
      }
   }
}
