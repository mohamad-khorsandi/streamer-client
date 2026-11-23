package org.example.video;


import io.grpc.Server;
import io.grpc.ServerBuilder;
import org.freedesktop.gstreamer.Gst;

class VideoReceiver {
    static VideoPipeline pipeline;
    public static void main(String[] args) {
        Gst.init("VideoReceiver");
        NetworkLayer.startGrpcServer();
        pipeline = new VideoPipeline();
        pipeline.start();
    }


//
//
//    @Override
//    public void changeVideoCodec(CodecRequest request, StreamObserver<CodecResponse> responseObserver) {
//        VideoCodec codec = VideoCodec.fromString(request.getCodec());
//        boolean success = videoPipeline.changeCodec(codec);
//
//        CodecResponse response = CodecResponse.newBuilder().setSuccess(success).build();
//
//        responseObserver.onNext(response);
//        responseObserver.onCompleted();
//    }
}