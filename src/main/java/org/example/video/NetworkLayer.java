package org.example.video;

import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.stub.StreamObserver;
import org.example.grpc.VideoProto;
import org.example.grpc.VideoStreamingCtrlGrpc;

import java.io.IOException;
import java.util.ArrayList;

public class NetworkLayer extends VideoStreamingCtrlGrpc.VideoStreamingCtrlImplBase {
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
    public void changeVideoCodec(VideoProto.ChangeVideoCodecRequest request, StreamObserver<VideoProto.ChangeVideoCodecResponse> responseObserver) {
        VideoCodec codec = VideoCodec.fromString(request.getCodec());
        VideoReceiver.pipeline.changeCodec(codec);

        VideoProto.ChangeVideoCodecResponse response = VideoProto.ChangeVideoCodecResponse
                .newBuilder().build();

        responseObserver.onNext(response);
        responseObserver.onCompleted();
    }

}
