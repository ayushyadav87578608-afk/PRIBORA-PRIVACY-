package com.example.webrtc

import android.content.Context
import android.media.AudioManager
import android.util.Log
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack

/**
 * Production WebRTC media & PeerConnection engine using io.getstream:stream-webrtc-android.
 * Coordinates STUN ICE servers, local audio/video capture, remote video rendering, and SDP Offer/Answer.
 */
class WebRtcCallManager(
    private val context: Context,
    private val onLocalIceCandidate: (IceCandidate) -> Unit,
    private val onConnectionStateChanged: (PeerConnection.PeerConnectionState) -> Unit
) {
    companion object {
        private const val TAG = "PrivoraWebRTC"
        private val ICE_SERVERS = listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer()
        )
    }

    val eglBase: EglBase = EglBase.create()
    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null

    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null

    private var videoCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var videoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var remoteVideoTrack: VideoTrack? = null

    private var localRenderer: SurfaceViewRenderer? = null
    private var remoteRenderer: SurfaceViewRenderer? = null

    private val audioManager = context.getSystemService(AudioManager::class.java)

    fun initialize(isVideoCall: Boolean) {
        if (factory == null) {
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
            )
            val encoderFactory = DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true)
            val decoderFactory = DefaultVideoDecoderFactory(eglBase.eglBaseContext)
            factory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(encoderFactory)
                .setVideoDecoderFactory(decoderFactory)
                .createPeerConnectionFactory()
        }

        createPeerConnection()
        startLocalMedia(isVideoCall)
    }

    private fun createPeerConnection() {
        val rtcConfig = PeerConnection.RTCConfiguration(ICE_SERVERS).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }

        peerConnection = factory?.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState?) {}
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {}
            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
            override fun onAddStream(stream: MediaStream?) {}
            override fun onRemoveStream(stream: MediaStream?) {}
            override fun onDataChannel(channel: DataChannel?) {}
            override fun onRenegotiationNeeded() {}

            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate != null) {
                    onLocalIceCandidate(candidate)
                }
            }

            override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) {
                if (newState != null) {
                    onConnectionStateChanged(newState)
                }
            }

            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                val track = receiver?.track()
                if (track is VideoTrack) {
                    remoteVideoTrack = track
                    remoteRenderer?.let { renderer ->
                        track.addSink(renderer)
                    }
                }
            }
        })
    }

    private fun startLocalMedia(isVideoCall: Boolean) {
        val pcFactory = factory ?: return
        val pc = peerConnection ?: return

        val audioConstraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
        }
        audioSource = pcFactory.createAudioSource(audioConstraints)
        localAudioTrack = pcFactory.createAudioTrack("PRIVORA_AUDIO", audioSource).apply {
            setEnabled(true)
        }
        pc.addTrack(localAudioTrack, listOf("PRIVORA_STREAM"))

        if (isVideoCall) {
            val enumerator = Camera2Enumerator(context)
            val frontCamera = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
                ?: enumerator.deviceNames.firstOrNull()
            if (frontCamera != null) {
                videoCapturer = enumerator.createCapturer(frontCamera, null)
                surfaceTextureHelper = SurfaceTextureHelper.create("CaptureThread", eglBase.eglBaseContext)
                videoSource = pcFactory.createVideoSource(videoCapturer?.isScreencast ?: false)
                videoCapturer?.initialize(surfaceTextureHelper, context, videoSource?.capturerObserver)
                try {
                    videoCapturer?.startCapture(720, 1280, 30)
                } catch (e: Exception) {
                    Log.w(TAG, "Camera capture start failed: ${e.message}")
                }
                localVideoTrack = pcFactory.createVideoTrack("PRIVORA_VIDEO", videoSource).apply {
                    setEnabled(true)
                }
                pc.addTrack(localVideoTrack, listOf("PRIVORA_STREAM"))
                localRenderer?.let { localVideoTrack?.addSink(it) }
            }
        }
    }

    fun attachRenderers(local: SurfaceViewRenderer?, remote: SurfaceViewRenderer?) {
        localRenderer = local
        remoteRenderer = remote
        local?.let { renderer ->
            runCatching {
                renderer.init(eglBase.eglBaseContext, null)
                renderer.setMirror(true)
                localVideoTrack?.addSink(renderer)
            }
        }
        remote?.let { renderer ->
            runCatching {
                renderer.init(eglBase.eglBaseContext, null)
                remoteVideoTrack?.addSink(renderer)
            }
        }
    }

    fun createOffer(onOfferCreated: (SessionDescription) -> Unit, onError: (String) -> Unit) {
        val pc = peerConnection ?: run {
            onError("PeerConnection not initialized")
            return
        }
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
        }
        pc.createOffer(object : SdpObserverAdapter("CreateOffer", onError) {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp == null) {
                    onError("Offer SDP was null")
                    return
                }
                pc.setLocalDescription(object : SdpObserverAdapter("SetLocalOffer", onError) {
                    override fun onSetSuccess() {
                        onOfferCreated(sdp)
                    }
                }, sdp)
            }
        }, constraints)
    }

    fun setRemoteOfferAndCreateAnswer(
        remoteOfferSdp: String,
        onAnswerCreated: (SessionDescription) -> Unit,
        onError: (String) -> Unit
    ) {
        val pc = peerConnection ?: run {
            onError("PeerConnection not initialized")
            return
        }
        val offer = SessionDescription(SessionDescription.Type.OFFER, remoteOfferSdp)
        pc.setRemoteDescription(object : SdpObserverAdapter("SetRemoteOffer", onError) {
            override fun onSetSuccess() {
                val constraints = MediaConstraints().apply {
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
                }
                pc.createAnswer(object : SdpObserverAdapter("CreateAnswer", onError) {
                    override fun onCreateSuccess(sdp: SessionDescription?) {
                        if (sdp == null) {
                            onError("Answer SDP was null")
                            return
                        }
                        pc.setLocalDescription(object : SdpObserverAdapter("SetLocalAnswer", onError) {
                            override fun onSetSuccess() {
                                onAnswerCreated(sdp)
                            }
                        }, sdp)
                    }
                }, constraints)
            }
        }, offer)
    }

    fun setRemoteAnswer(remoteAnswerSdp: String, onError: (String) -> Unit) {
        val pc = peerConnection ?: return
        val answer = SessionDescription(SessionDescription.Type.ANSWER, remoteAnswerSdp)
        pc.setRemoteDescription(object : SdpObserverAdapter("SetRemoteAnswer", onError) {}, answer)
    }

    fun addRemoteIceCandidate(sdpMid: String, sdpMLineIndex: Int, candidate: String) {
        peerConnection?.addIceCandidate(IceCandidate(sdpMid, sdpMLineIndex, candidate))
    }

    fun setMuted(muted: Boolean) {
        localAudioTrack?.setEnabled(!muted)
    }

    fun setCameraEnabled(enabled: Boolean) {
        localVideoTrack?.setEnabled(enabled)
    }

    fun switchCamera() {
        videoCapturer?.switchCamera(null)
    }

    fun setSpeakerphoneOn(enabled: Boolean) {
        audioManager?.let { manager ->
            manager.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            manager.isSpeakerphoneOn = enabled
        }
    }

    fun release() {
        runCatching {
            videoCapturer?.stopCapture()
            videoCapturer?.dispose()
        }
        videoCapturer = null
        runCatching { localVideoTrack?.dispose() }
        localVideoTrack = null
        runCatching { videoSource?.dispose() }
        videoSource = null
        runCatching { surfaceTextureHelper?.dispose() }
        surfaceTextureHelper = null
        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null
        runCatching { audioSource?.dispose() }
        audioSource = null
        runCatching { peerConnection?.close() }
        runCatching { peerConnection?.dispose() }
        peerConnection = null
        runCatching { localRenderer?.release() }
        runCatching { remoteRenderer?.release() }
        localRenderer = null
        remoteRenderer = null
        audioManager?.let { manager ->
            manager.mode = AudioManager.MODE_NORMAL
            @Suppress("DEPRECATION")
            manager.isSpeakerphoneOn = false
        }
    }

    private open class SdpObserverAdapter(
        private val action: String,
        private val onError: (String) -> Unit
    ) : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {
            Log.e(TAG, "$action create failure: $error")
            onError("$action failed: $error")
        }
        override fun onSetFailure(error: String?) {
            Log.e(TAG, "$action set failure: $error")
            onError("$action failed: $error")
        }
    }
}
