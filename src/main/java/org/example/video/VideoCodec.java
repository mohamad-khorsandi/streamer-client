package org.example.video;

import org.freedesktop.gstreamer.Bin;
import org.freedesktop.gstreamer.Element;
import org.freedesktop.gstreamer.ElementFactory;
import org.freedesktop.gstreamer.GhostPad;

public enum VideoCodec {

    VP8(createVP8Decoder()),
    H264(createH264Decoder());

    final Bin bin;
    final Element decoder;

    VideoCodec(DecoderBlock decoderBlock) {
        this.bin = decoderBlock.bin;
        this.decoder = decoderBlock.decoder;
    }

    static DecoderBlock createVP8Decoder() {

        Bin bin = new Bin("vp8-decoder");

        Element depayloader = ElementFactory.make("rtpvp8depay", "depayloader");
        Element decoder = ElementFactory.make("vp8dec", "decoder");

        bin.addMany(depayloader, decoder);
        Element.linkMany(depayloader, decoder);

        GhostPad sinkPad = new GhostPad("sink", depayloader.getStaticPad("sink"));
        GhostPad srcPad = new GhostPad("src", decoder.getStaticPad("src"));

        bin.addPad(sinkPad);
        bin.addPad(srcPad);

        return new DecoderBlock(bin, decoder);
    }

    static DecoderBlock createH264Decoder() {

        Bin bin = new Bin("h264-decoder");

        Element depayloader = ElementFactory.make("rtph264depay", "depayloader");
        Element parser = ElementFactory.make("h264parse", "parser");
        Element decoder = ElementFactory.make("avdec_h264", "decoder");

        bin.addMany(depayloader, parser, decoder);
        Element.linkMany(depayloader, parser, decoder);

        GhostPad sinkPad = new GhostPad("sink", depayloader.getStaticPad("sink"));
        GhostPad srcPad = new GhostPad("src", decoder.getStaticPad("src"));

        bin.addPad(sinkPad);
        bin.addPad(srcPad);

        return new DecoderBlock(bin, decoder);
    }

    static class DecoderBlock {
        Bin bin;
        Element decoder;

        DecoderBlock(Bin bin, Element decoder) {
            this.bin = bin;
            this.decoder = decoder;
        }
    }

    static VideoCodec fromString(String input) {
        if (VideoCodec.VP8.toString().equals(input)) return VP8;
        else if (VideoCodec.H264.toString().equals(input)) return H264;
        else throw new IllegalStateException();
    }
}