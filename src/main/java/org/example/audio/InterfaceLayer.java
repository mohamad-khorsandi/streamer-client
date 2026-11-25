package org.example.audio;

import java.util.Scanner;

class InterfaceLayer {
    private static final Scanner scanner = new Scanner(System.in);

    static void audioMenu(AudioPipeline pipeline) {
        while (true) {
            System.out.println("\n### AUDIO RECEIVER ###");
            System.out.println("1) Set jitter buffer latency (Current: "
                    + pipeline.getJitterBufferLatency() + " ms)");
            System.out.println("2) Show jitter buffer status");
            System.out.print("\nSelect option: ");

            switch (scanner.nextInt()) {
                case 1 -> {
                    System.out.print("Enter latency in ms (0-5000): ");
                    int latencyMs = scanner.nextInt();
                    if (pipeline.setJitterBufferLatency(latencyMs)) {
                        System.out.println("Audio jitter buffer latency set to "
                                + pipeline.getJitterBufferLatency() + " ms");
                    } else {
                        System.out.println("Latency must be between 0 and 5000 ms.");
                    }
                }
                case 2 -> pipeline.printJitterBufferStatus();
                default -> System.out.println("Invalid option.");
            }
        }
    }
}
