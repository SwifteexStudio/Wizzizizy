package com.swifteexstudio.wizzizizy

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketException
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class LanRadio(
    context: Context,
    initialName: String,
    private val onPeersUpdated: (List<Peer>) -> Unit,
    private val onStatus: (String) -> Unit
) {
    data class Peer(
        val id: String,
        val name: String,
        val address: InetAddress,
        val port: Int,
        val lastSeen: Long
    )

    private val appContext = context.applicationContext
    private val deviceId = appContext.getSharedPreferences("wizzizizy_settings", Context.MODE_PRIVATE)
        .getString("device_id", null)
        ?.takeIf { it.isNotBlank() }
        ?: UUID.randomUUID().toString().also {
            appContext.getSharedPreferences("wizzizizy_settings", Context.MODE_PRIVATE)
                .edit().putString("device_id", it).apply()
        }

    @Volatile private var displayName = sanitizeName(initialName)
    @Volatile private var running = false
    @Volatile private var discoverySocket: DatagramSocket? = null
    @Volatile private var audioSocket: DatagramSocket? = null
    @Volatile private var activeRecorder: AudioRecord? = null
    @Volatile private var audioTrack: AudioTrack? = null
    @Volatile var voiceEffect: String = "NORMAL"
    @Volatile var echoEnabled: Boolean = false

    private val recording = AtomicBoolean(false)
    private val discoveredPeers = ConcurrentHashMap<String, Peer>()
    private var discoveryThread: Thread? = null
    private var receiverThread: Thread? = null
    private var talkThread: Thread? = null
    private var lastPublishedSignature = ""

    fun setDisplayName(name: String) {
        displayName = sanitizeName(name)
    }

    @Synchronized
    fun start() {
        if (running) return
        running = true
        onStatus("Searching for radios on this Wi-Fi…")

        discoveryThread = Thread({ discoveryLoop() }, "Wizzizizy-Discovery").apply {
            isDaemon = true
            start()
        }
        receiverThread = Thread({ audioReceiveLoop() }, "Wizzizizy-Audio-RX").apply {
            isDaemon = true
            start()
        }
    }

    private fun discoveryLoop() {
        var socket: DatagramSocket? = null
        try {
            val activeSocket = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = DISCOVERY_TIMEOUT_MS
                bind(InetSocketAddress(DISCOVERY_PORT))
            }
            socket = activeSocket
            discoverySocket = activeSocket
            val broadcastAddress = InetAddress.getByName("255.255.255.255")
            var lastBeaconAt = 0L
            val buffer = ByteArray(512)

            while (running) {
                val now = System.currentTimeMillis()
                if (now - lastBeaconAt >= BEACON_INTERVAL_MS) {
                    val message = "WIZZIZIZY|1|" + deviceId + "|" + displayName + "|" + AUDIO_PORT
                    val bytes = message.toByteArray(StandardCharsets.UTF_8)
                    try {
                        activeSocket.send(DatagramPacket(bytes, bytes.size, broadcastAddress, DISCOVERY_PORT))
                    } catch (_: Exception) {
                        // A temporarily unavailable Wi-Fi interface should not kill discovery.
                    }
                    lastBeaconAt = now
                }

                try {
                    val incoming = DatagramPacket(buffer, buffer.size)
                    activeSocket.receive(incoming)
                    val raw = String(incoming.data, incoming.offset, incoming.length, StandardCharsets.UTF_8)
                    val fields = raw.split("|")
                    if (fields.size >= 5 && fields[0] == "WIZZIZIZY" && fields[1] == "1") {
                        val id = fields[2]
                        if (id != deviceId && id.isNotBlank()) {
                            val name = sanitizeName(fields[3])
                            val port = fields[4].toIntOrNull() ?: AUDIO_PORT
                            if (port in 1024..65535) {
                                discoveredPeers[id] = Peer(
                                    id = id,
                                    name = name,
                                    address = incoming.address,
                                    port = port,
                                    lastSeen = System.currentTimeMillis()
                                )
                            }
                        }
                    }
                } catch (_: SocketTimeoutException) {
                    // Continue beaconing and expire devices that have gone offline.
                } catch (_: SocketException) {
                    if (running) onStatus("Wi-Fi discovery was interrupted")
                }

                val cutoff = System.currentTimeMillis() - PEER_TIMEOUT_MS
                discoveredPeers.entries.removeIf { it.value.lastSeen < cutoff }
                publishPeersIfChanged()
            }
        } catch (error: Exception) {
            if (running) onStatus("Local discovery unavailable: " + (error.message ?: "socket error"))
        } finally {
            discoverySocket = null
            socket?.close()
        }
    }

    private fun publishPeersIfChanged() {
        val snapshot = discoveredPeers.values
            .sortedBy { it.name.lowercase() }
            .toList()
        val signature = snapshot.joinToString(";") {
            it.id + ":" + it.name + ":" + it.address.hostAddress + ":" + it.port
        }
        if (signature != lastPublishedSignature) {
            lastPublishedSignature = signature
            onPeersUpdated(snapshot)
        }
    }

    private fun audioReceiveLoop() {
        var socket: DatagramSocket? = null
        var track: AudioTrack? = null
        try {
            val activeSocket = DatagramSocket(null).apply {
                reuseAddress = true
                soTimeout = 1000
                bind(InetSocketAddress(AUDIO_PORT))
            }
            socket = activeSocket
            audioSocket = activeSocket

            val minimum = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufferSize = maxOf(minimum, PACKET_AUDIO_BYTES * 8)
            val activeTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            track = activeTrack

            if (activeTrack.state != AudioTrack.STATE_INITIALIZED) {
                throw IllegalStateException("Audio output could not be initialized")
            }
            activeTrack.play()
            audioTrack = activeTrack
            onStatus("Local radio ready • searching nearby")

            val packetBytes = ByteArray(1500)
            while (running) {
                try {
                    val packet = DatagramPacket(packetBytes, packetBytes.size)
                    activeSocket.receive(packet)
                    if (packet.length <= HEADER_BYTES) continue

                    val header = ByteBuffer.wrap(packet.data, packet.offset, packet.length)
                        .order(ByteOrder.BIG_ENDIAN)
                    if (header.int != VOICE_MAGIC) continue
                    header.int // Sequence number, reserved for packet ordering in a future version.

                    val payloadOffset = packet.offset + HEADER_BYTES
                    val payloadLength = packet.length - HEADER_BYTES
                    activeTrack.write(
                        packet.data,
                        payloadOffset,
                        payloadLength,
                        AudioTrack.WRITE_BLOCKING
                    )
                } catch (_: SocketTimeoutException) {
                    // Allows the loop to notice shutdown promptly.
                } catch (_: SocketException) {
                    if (running) onStatus("Voice connection interrupted")
                    break
                } catch (error: Exception) {
                    if (running) onStatus("Audio playback issue: " + (error.message ?: "unknown error"))
                }
            }
        } catch (error: Exception) {
            if (running) onStatus("Audio receiver unavailable: " + (error.message ?: "socket error"))
        } finally {
            audioSocket = null
            socket?.close()
            audioTrack = null
            try {
                track?.pause()
                track?.flush()
                track?.release()
            } catch (_: Exception) {
            }
        }
    }

    fun startTalking(peer: Peer): Boolean {
        if (!running || recording.get()) return false
        if (appContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            onStatus("Microphone permission is needed to talk")
            return false
        }

        val minimum = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minimum <= 0) {
            onStatus("This device does not support the required microphone format")
            return false
        }

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minimum * 2, PACKET_AUDIO_BYTES * 8)
            )
        } catch (error: Exception) {
            onStatus("Could not open microphone: " + (error.message ?: "audio error"))
            return false
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            onStatus("Microphone could not be initialized")
            return false
        }

        if (!recording.compareAndSet(false, true)) {
            recorder.release()
            return false
        }

        activeRecorder = recorder
        try {
            recorder.startRecording()
        } catch (error: Exception) {
            recording.set(false)
            activeRecorder = null
            recorder.release()
            onStatus("Microphone start failed: " + (error.message ?: "audio error"))
            return false
        }

        talkThread = Thread({
            val pcm = ByteArray(PACKET_AUDIO_BYTES)
            val outgoing = ByteArray(HEADER_BYTES + PACKET_AUDIO_BYTES)
            var sequence = 0
            val echoBuffer = ShortArray(SAMPLE_RATE / 5)
            var echoIndex = 0
            var robotPhase = 0.0
            var alienPhase = 0.0
            var beePhase = 0.0
            var lowPassState = 0.0
            try {
                while (running && recording.get()) {
                    val count = recorder.read(pcm, 0, pcm.size)
                    if (count < 0) {
                        throw IllegalStateException("Microphone read failed (" + count + ")")
                    }
                    if (count == 0 || !recording.get()) continue

                    val header = ByteBuffer.wrap(outgoing).order(ByteOrder.BIG_ENDIAN)
                    header.putInt(VOICE_MAGIC)
                    header.putInt(sequence++)
                    val effect = voiceEffect
                    val echo = echoEnabled
                    var sampleIndex = 0
                    while (sampleIndex + 1 < count) {
                        val raw = ((pcm[sampleIndex + 1].toInt() shl 8) or (pcm[sampleIndex].toInt() and 0xFF)).toShort()
                        var sample = raw.toInt()
                        when (effect) {
                            "ROBOT" -> {
                                val carrier = if (kotlin.math.sin(robotPhase) >= 0.0) 0.72 else -0.72
                                sample = (sample * carrier).toInt()
                                robotPhase += 2.0 * Math.PI * 38.0 / SAMPLE_RATE
                                if (robotPhase >= 2.0 * Math.PI) robotPhase -= 2.0 * Math.PI
                            }
                            "DISTORT" -> sample = (kotlin.math.tanh(sample / 6500.0) * 21000.0).toInt()
                            "WHISPER" -> sample = (kotlin.math.sign(sample.toDouble()) * kotlin.math.sqrt(kotlin.math.abs(sample).toDouble()) * 50.0).toInt()
                            "ALIEN" -> {
                                sample = (sample * kotlin.math.sin(alienPhase)).toInt()
                                alienPhase += 2.0 * Math.PI * 73.0 / SAMPLE_RATE
                                if (alienPhase >= 2.0 * Math.PI) alienPhase -= 2.0 * Math.PI
                            }
                            "MEGAPHONE" -> {
                                lowPassState += (sample - lowPassState) * 0.12
                                val band = sample - lowPassState
                                sample = (kotlin.math.tanh(band / 5200.0) * 24500.0).toInt()
                            }
                            "UNDERWATER" -> {
                                lowPassState += (sample - lowPassState) * 0.035
                                val pulse = 0.72 + 0.28 * kotlin.math.sin(alienPhase)
                                sample = (lowPassState * pulse).toInt()
                                alienPhase += 2.0 * Math.PI * 2.2 / SAMPLE_RATE
                                if (alienPhase >= 2.0 * Math.PI) alienPhase -= 2.0 * Math.PI
                            }
                            "BEE" -> {
                                val carrier = if (kotlin.math.sin(beePhase) >= 0.0) 1.0 else -1.0
                                sample = (sample * carrier * 0.8).toInt()
                                beePhase += 2.0 * Math.PI * 115.0 / SAMPLE_RATE
                                if (beePhase >= 2.0 * Math.PI) beePhase -= 2.0 * Math.PI
                            }
                        }
                        if (echo) {
                            val delayed = echoBuffer[echoIndex].toInt()
                            sample = (sample + delayed * 0.38).toInt()
                            echoBuffer[echoIndex] = sample.coerceIn(-32768, 32767).toShort()
                            echoIndex = (echoIndex + 1) % echoBuffer.size
                        }
                        val clipped = sample.coerceIn(-32768, 32767)
                        outgoing[HEADER_BYTES + sampleIndex] = (clipped and 0xFF).toByte()
                        outgoing[HEADER_BYTES + sampleIndex + 1] = ((clipped shr 8) and 0xFF).toByte()
                        sampleIndex += 2
                    }

                    val socket = audioSocket
                    if (socket != null && !socket.isClosed) {
                        socket.send(
                            DatagramPacket(
                                outgoing,
                                HEADER_BYTES + count,
                                peer.address,
                                peer.port
                            )
                        )
                    }
                }
            } catch (error: Exception) {
                if (running && recording.get()) {
                    onStatus("Voice sending stopped: " + (error.message ?: "network error"))
                }
            } finally {
                recording.set(false)
                try {
                    if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
                } catch (_: Exception) {
                }
                recorder.release()
                if (activeRecorder === recorder) activeRecorder = null
                if (running) onStatus("Local radio ready")
            }
        }, "Wizzizizy-Audio-TX").apply {
            isDaemon = true
            start()
        }

        onStatus("Transmitting to " + peer.name)
        return true
    }

    fun stopTalking() {
        if (!recording.getAndSet(false)) return
        try {
            activeRecorder?.stop()
        } catch (_: Exception) {
        }
        onStatus("Local radio ready")
    }

    @Synchronized
    fun shutdown() {
        if (!running) return
        stopTalking()
        running = false
        discoverySocket?.close()
        audioSocket?.close()
        try {
            discoveryThread?.join(400)
            receiverThread?.join(400)
            talkThread?.join(400)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        discoveryThread = null
        receiverThread = null
        talkThread = null
    }

    private fun sanitizeName(value: String): String {
        val cleaned = value.replace("|", " ").replace("\n", " ").trim().take(20)
        return cleaned.ifBlank { "Wizzizizy Radio" }
    }

    companion object {
        private const val DISCOVERY_PORT = 39471
        private const val AUDIO_PORT = 39472
        private const val SAMPLE_RATE = 16000
        private const val PACKET_AUDIO_BYTES = 640
        private const val HEADER_BYTES = 8
        private const val VOICE_MAGIC = 0x575A5631
        private const val BEACON_INTERVAL_MS = 1600L
        private const val DISCOVERY_TIMEOUT_MS = 650
        private const val PEER_TIMEOUT_MS = 6500L
    }
}
