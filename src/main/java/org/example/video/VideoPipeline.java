package org.example.video;

import org.example.PadBlocker;
import org.freedesktop.gstreamer.*;

public class VideoPipeline {

   private final Pipeline pipeline;
   private final Element jitterBuffer;
   private final Element source;
   private final Element convert;
   private final Element sink;

   private VideoCodec codec = VideoCodec.H264;

   public VideoPipeline() {
      pipeline = new Pipeline("video-receiver");

      source = ElementFactory.make("udpsrc", "source");
      source.set("port", 5000);

      Caps caps = createRtpCaps(codec);
      source.set("caps", caps);
      caps.dispose();

      jitterBuffer = ElementFactory.make("rtpjitterbuffer", "jitter-buffer");
      jitterBuffer.set("latency", 100);

      convert = ElementFactory.make("videoconvert", "convert");
      sink = ElementFactory.make("autovideosink", "sink");

      pipeline.addMany(source, jitterBuffer, codec.bin, convert, sink);

      Element.linkMany(source, jitterBuffer, codec.bin, convert, sink);
   }

   private Caps createRtpCaps(VideoCodec codec) {

      String encodingName = codec.toString();

      return Caps.fromString(
              "application/x-rtp," +
                      "media=video," +
                      "encoding-name=" + encodingName + "," +
                      "payload=96," +
                      "clock-rate=90000"
      );
   }

   public void start() {
      pipeline.play();
   }

   public void changeCodec(VideoCodec newCodec) {
      Pad pad = source.getStaticPad("src");
      Pad.PROBE probe = null;

      try {
         probe = PadBlocker.block(pad);

         jitterBuffer.setState(State.READY);

         jitterBuffer.unlink(codec.bin);
         codec.bin.unlink(convert);

         codec.bin.setState(State.NULL);
         pipeline.remove(codec.bin);

         Caps caps = createRtpCaps(newCodec);
         source.set("caps", caps);
         caps.dispose();

         pipeline.add(newCodec.bin);

         if (!Element.linkMany(jitterBuffer, newCodec.bin, convert))
            throw new IllegalStateException("Failed to link decoder.");

         if (!jitterBuffer.syncStateWithParent())
            throw new IllegalStateException("Failed to synchronize jitter buffer.");

         if (!newCodec.bin.syncStateWithParent())
            throw new IllegalStateException("Failed to synchronize decoder.");

         this.codec = newCodec;

      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         System.out.println("Codec change interrupted: " + e.getMessage());

      } catch (Exception e) {
         System.out.println("Codec change failed: " + e.getMessage());

      } finally {
         if (probe != null)
            PadBlocker.unblock(pad, probe);
      }
   }
}