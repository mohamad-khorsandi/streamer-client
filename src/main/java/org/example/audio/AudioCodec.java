package org.example.audio;

import org.freedesktop.gstreamer.Bin;
import org.freedesktop.gstreamer.Element;
import org.freedesktop.gstreamer.ElementFactory;
import org.freedesktop.gstreamer.GhostPad;

enum AudioCodec {

    OPUS(createOpusDecoder()),
    PCMU(createPcmuDecoder());

    final Bin bin;
    final Element decoder;

    AudioCodec(DecoderBlock decoderBlock) {
        this.bin = decoderBlock.bin;
        this.decoder = decoderBlock.decoder;
    }

    private static DecoderBlock createOpusDecoder() {

        Bin bin = new Bin("opus-decoder");

        Element depayloader = ElementFactory.make("rtpopusdepay", "depayloader");
        Element decoder = ElementFactory.make("opusdec", "decoder");

        bin.addMany(depayloader, decoder);
        Element.linkMany(depayloader, decoder);

        GhostPad sinkPad = new GhostPad("sink", depayloader.getStaticPad("sink"));
        GhostPad srcPad = new GhostPad("src", decoder.getStaticPad("src"));

        bin.addPad(sinkPad);
        bin.addPad(srcPad);

        return new DecoderBlock(bin, decoder);
    }

    private static DecoderBlock createPcmuDecoder() {

        Bin bin = new Bin("pcmu-decoder");

        Element depayloader = ElementFactory.make("rtppcmudepay", "depayloader");
        Element decoder = ElementFactory.make("mulawdec", "decoder");

        bin.addMany(depayloader, decoder);
        Element.linkMany(depayloader, decoder);

        GhostPad sinkPad = new GhostPad("sink", depayloader.getStaticPad("sink"));
        GhostPad srcPad = new GhostPad("src", decoder.getStaticPad("src"));

        bin.addPad(sinkPad);
        bin.addPad(srcPad);

        return new DecoderBlock(bin, decoder);
    }

    private static class DecoderBlock {

        Bin bin;
        Element decoder;

        DecoderBlock(Bin bin, Element decoder) {
            this.bin = bin;
            this.decoder = decoder;
        }
    }

    public static AudioCodec fromString(String input) {

        switch (input) {
            case "OPUS":
                return OPUS;

            case "PCMU":
                return PCMU;
        }

        throw new IllegalStateException("Unknown audio codec: " + input);
    }
}