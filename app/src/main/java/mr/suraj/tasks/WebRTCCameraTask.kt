package mr.suraj.tasks

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import io.socket.client.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mr.suraj.utils.Constants
import org.json.JSONObject
import org.webrtc.*

class WebRTCCameraTask(
    private val ctx: Context,
    private val socket: Socket,
    private val cameraType: String = "back"
) : BaseTask(ctx) {

    private var peerConnection: PeerConnection? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var videoSource: VideoSource? = null
    private var videoTrack: VideoTrack? = null

    suspend fun execute() = withContext(Dispatchers.Main) {
        try {
            Log.d(tag, "WebRTCCameraTask started - camera type: $cameraType")
            
            // Critical: Check camera permission before proceeding
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                Log.e(tag, "WebRTC: CAMERA permission not granted!")
                socket.emit("webrtc-error", JSONObject().apply {
                    put("error", "Camera permission not granted")
                })
                return@withContext
            }
            
            Log.d(tag, "WebRTC: Camera permission verified")
            
            // Initialize WebRTC
            val peerConnectionFactory = createPeerConnectionFactory()
            Log.d(tag, "WebRTC: PeerConnectionFactory created")
            
            // Create video capturer
            videoCapturer = createCameraVideoCapturer(cameraType)
            if (videoCapturer == null) {
                val errorMsg = "Failed to create camera capturer for $cameraType camera. Camera may be in use or unavailable."
                Log.e(tag, errorMsg)
                socket.emit("webrtc-error", JSONObject().apply {
                    put("error", errorMsg)
                })
                return@withContext
            }
            Log.d(tag, "WebRTC: Camera capturer created for $cameraType camera")
            
            // Create video source and track
            videoSource = peerConnectionFactory.createVideoSource(videoCapturer!!.isScreencast)
            videoCapturer!!.initialize(
                SurfaceTextureHelper.create("CameraThread", EglBase.create().eglBaseContext),
                ctx,
                videoSource!!.capturerObserver
            )
            
            videoTrack = peerConnectionFactory.createVideoTrack("videoTrack", videoSource)
            
            // Create peer connection
            val iceServers = listOf(
                PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
            )
            
            val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            }
            
            peerConnection = peerConnectionFactory.createPeerConnection(
                rtcConfig,
                object : PeerConnection.Observer {
                    override fun onIceCandidate(candidate: IceCandidate) {
                        Log.d(tag, "WebRTC: ICE candidate generated")
                        socket.emit("webrtc-ice-candidate", JSONObject().apply {
                            put("candidate", JSONObject().apply {
                                put("candidate", candidate.sdp)
                                put("sdpMLineIndex", candidate.sdpMLineIndex)
                                put("sdpMid", candidate.sdpMid)
                            })
                        })
                    }

                    override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
                        Log.d(tag, "WebRTC: ICE connection state: $state")
                    }

                    override fun onSignalingChange(state: PeerConnection.SignalingState) {
                        Log.d(tag, "WebRTC: Signaling state: $state")
                    }

                    override fun onIceConnectionReceivingChange(receiving: Boolean) {}
                    override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {}
                    override fun onAddStream(stream: MediaStream) {}
                    override fun onRemoveStream(stream: MediaStream) {}
                    override fun onDataChannel(channel: DataChannel) {}
                    override fun onRenegotiationNeeded() {}
                    override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) {}
                    override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
                }
            )
            
            // Add video track to peer connection
            peerConnection?.addTrack(videoTrack)
            
            // Create offer
            peerConnection?.createOffer(object : SdpObserver {
                override fun onCreateSuccess(sdp: SessionDescription) {
                    Log.d(tag, "WebRTC: Offer created successfully")
                    peerConnection?.setLocalDescription(object : SdpObserver {
                        override fun onSetSuccess() {
                            Log.d(tag, "WebRTC: Local description set")
                            // Send offer to server
                            val offerData = JSONObject().apply {
                                put("offer", JSONObject().apply {
                                    put("type", sdp.type.canonicalForm())
                                    put("sdp", sdp.description)
                                })
                                put("cameraType", cameraType)
                            }
                            Log.d(tag, "WebRTC: Emitting webrtc-offer to server...")
                            socket.emit("webrtc-offer", offerData)
                            Log.d(tag, "WebRTC: webrtc-offer emitted successfully")
                        }
                        override fun onSetFailure(error: String) {
                            Log.e(tag, "WebRTC: Failed to set local description: $error")
                        }
                        override fun onCreateSuccess(sdp: SessionDescription) {}
                        override fun onCreateFailure(error: String) {}
                    }, sdp)
                }

                override fun onSetSuccess() {}
                override fun onCreateFailure(error: String) {
                    Log.e(tag, "WebRTC: Failed to create offer: $error")
                }
                override fun onSetFailure(error: String) {}
            }, MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
            })
            
            // Start capturing
            videoCapturer?.startCapture(640, 480, 30)
            Log.d(tag, "WebRTC: Camera capture started")
            
            // Setup answer handler
            setupAnswerHandler()
            
        } catch (e: Exception) {
            Log.e(tag, "WebRTC error: ${e.message}")
            e.printStackTrace()
            
            // Send error to dashboard
            socket.emit("webrtc-error", JSONObject().apply {
                put("error", e.message ?: "Unknown error occurred")
                put("type", "initialization_error")
            })
            
            cleanup()
        }
    }

    private fun createPeerConnectionFactory(): PeerConnectionFactory {
        val options = PeerConnectionFactory.InitializationOptions.builder(ctx)
            .setEnableInternalTracer(false)
            .createInitializationOptions()
        PeerConnectionFactory.initialize(options)
        
        return PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(
                EglBase.create().eglBaseContext,
                true,
                true
            ))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(EglBase.create().eglBaseContext))
            .createPeerConnectionFactory()
    }

    private fun createCameraVideoCapturer(type: String): CameraVideoCapturer? {
        val enumerator = Camera2Enumerator(ctx)
        val deviceNames = enumerator.deviceNames
        
        // Find front or back camera
        for (deviceName in deviceNames) {
            if (type == "front" && enumerator.isFrontFacing(deviceName)) {
                return enumerator.createCapturer(deviceName, null)
            } else if (type == "back" && enumerator.isBackFacing(deviceName)) {
                return enumerator.createCapturer(deviceName, null)
            }
        }
        
        // Fallback to first available camera
        return if (deviceNames.isNotEmpty()) {
            enumerator.createCapturer(deviceNames[0], null)
        } else null
    }

    private fun setupAnswerHandler() {
        socket.on("webrtc-answer") { args ->
            try {
                val data = args[0] as JSONObject
                val answer = data.getJSONObject("answer")
                val sdpType = SessionDescription.Type.fromCanonicalForm(answer.getString("type"))
                val sdp = answer.getString("sdp")
                
                val remoteDescription = SessionDescription(sdpType, sdp)
                peerConnection?.setRemoteDescription(object : SdpObserver {
                    override fun onSetSuccess() {
                        Log.d(tag, "WebRTC: Remote description set successfully")
                    }
                    override fun onSetFailure(error: String) {
                        Log.e(tag, "WebRTC: Failed to set remote description: $error")
                    }
                    override fun onCreateSuccess(sdp: SessionDescription) {}
                    override fun onCreateFailure(error: String) {}
                }, remoteDescription)
            } catch (e: Exception) {
                Log.e(tag, "WebRTC: Error handling answer: ${e.message}")
            }
        }
        
        socket.on("webrtc-ice-candidate") { args ->
            try {
                val data = args[0] as JSONObject
                val candidate = data.getJSONObject("candidate")
                val iceCandidate = IceCandidate(
                    candidate.getString("sdpMid"),
                    candidate.getInt("sdpMLineIndex"),
                    candidate.getString("candidate")
                )
                peerConnection?.addIceCandidate(iceCandidate)
                Log.d(tag, "WebRTC: ICE candidate added")
            } catch (e: Exception) {
                Log.e(tag, "WebRTC: Error adding ICE candidate: ${e.message}")
            }
        }
    }

    fun stop() {
        cleanup()
    }

    private fun cleanup() {
        try {
            videoCapturer?.stopCapture()
            videoCapturer?.dispose()
            videoTrack?.dispose()
            videoSource?.dispose()
            peerConnection?.close()
            peerConnection = null
            Log.d(tag, "WebRTC: Cleanup completed")
        } catch (e: Exception) {
            Log.e(tag, "WebRTC cleanup error: ${e.message}")
        }
    }
}
