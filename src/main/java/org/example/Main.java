package org.example;


public class Main {
    static AudioReceiver audioReceiver = new AudioReceiver();
    static VideoReceiver videoReceiver = new VideoReceiver();
    public static void main(String[] args) throws Exception {
        videoReceiver.receiveVideo();
//        audioReceiver.receiveAudio();
    }
}