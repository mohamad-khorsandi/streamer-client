package org.example.audio;

import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.stub.StreamObserver;
import org.example.grpc.AudioProto;
import org.example.grpc.AudioStreamingCtrlGrpc;

import java.io.IOException;

import static org.example.audio.AudioReceiver.pipeline;


class NetworkLayer extends AudioStreamingCtrlGrpc.AudioStreamingCtrlImplBase {
    static void startGrpcServer() {
        new Thread(() -> {
            try {
                Server server = ServerBuilder.forPort(5001)
                        .addService(new NetworkLayer())
                        .build();

                server.start();
                System.out.println("gRPC Server started on port 5001");

                server.awaitTermination();
            } catch (IOException | InterruptedException e) {
                System.out.println("problem with grpc server");
            }
        }).start();
    }

    @Override
    public void changeAudioCodec(AudioProto.ChangeAudioCodecRequest request, StreamObserver<AudioProto.ChangeAudioCodecResponse> responseObserver) {
        AudioCodec codec = AudioCodec.fromString(request.getCodec());
        pipeline.changeCodec(codec);

        AudioProto.ChangeAudioCodecResponse response = AudioProto.ChangeAudioCodecResponse
                .newBuilder().build();

        responseObserver.onNext(response);
        responseObserver.onCompleted();
    }

}
