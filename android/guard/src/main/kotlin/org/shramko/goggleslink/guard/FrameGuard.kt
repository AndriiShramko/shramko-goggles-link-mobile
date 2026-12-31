/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The frame guard, ported from the main project's orchestrator/bridge_goggles2.py
 * (Shramko Goggles Link, AGPL-3.0-or-later): GuardedTransport's frame-size rules and its MAX_FRAME_BYTES
 * cap, drop-whole, keyframe resync and the three stop rules. A frame of about 65 KB or more can leave the
 * goggles' screen black until they are power-cycled, so the cap is 56 000 bytes and is never raised. The
 * clock is injected so the JVM tests do not sleep. As in the original, one write() asks the packet guard first
 * and measures then: there is no way to the wire with only one of the two.
 *
 * Pure Kotlin/JVM: no android.* imports, no UsbManager, no sockets (docs/tasks/aoa-guard.md).
 */
package org.shramko.goggleslink.guard

/**
 * The frame-size gate: it measures every video frame across writes and refuses the frames the goggles
 * accept badly. [write] returns the bytes that may go out (empty when the frame in progress is dropped) and
 * raises [FrameTooLarge] once the stream has stopped. The three stop rules (bridge_goggles2.py
 * GuardedTransport): three drops within [DROP_WINDOW_S], no keyframe within [RESYNC_LIMIT_S] of a drop, or
 * a frame that grows past the cap after part of it was written.
 *
 * @param guard the packet guard of this connection; [write] asks it before anything else.
 * @param clock monotonic seconds; injected so the tests do not sleep.
 * @param onEvent receives "frame_dropped" and "frame_guard" events with the frame's wire and encoded sizes.
 */
class FrameGuard(
    private val guard: Guard,
    private val clock: () -> Double = { System.nanoTime() / 1_000_000_000.0 },
    private val onEvent: (String, Map<String, Int>) -> Unit = { _, _ -> },
) {
    private val limit = MAX_FRAME_BYTES

    private var frameKey = false
    private var frameBytes = 0
    private var frameWritten = false
    private var frameDropping = false
    private var resync = false
    private var resyncSince: Double? = null
    private var resyncFrame = 0 to 0
    private val drops = ArrayList<Double>()
    private var stopped: String? = null
    private val sentCounts = LinkedHashMap<Pair<Int, Int>, Int>()

    /** Packets written per (cmd_set, cmd_id), for counting and logs. */
    val sent: Map<Pair<Int, Int>, Int> get() = sentCounts

    /** True once the guard has stopped the stream; every later [write] raises [FrameTooLarge]. */
    val isStopped: Boolean get() = stopped != null

    /**
     * One USB write: first the packet guard, which raises [ForbiddenPacket] or the refusal this connection ended
     * with. Control packets then pass through untouched; a video frame is measured across writes, and a
     * frame over the cap of which nothing went out is dropped whole (the frames after it are dropped until one
     * starts with a keyframe). Returns the bytes that may go out. Raises [FrameTooLarge] once the stream stops.
     */
    @Synchronized
    fun write(bytes: ByteArray): ByteArray {
        val stoppedMessage = stopped
        if (stoppedMessage != null) throw FrameTooLarge(stoppedMessage)
        val data = bytes.copyOf() // what is checked is what goes out, whatever the caller does with its array
        val pkts = guard.checkOutgoing(data)
        if (pkts.isEmpty() || pkts[0].cmd != VIDEO_CMD) {
            // A control write (never mixed with video): it goes out as-is.
            for (p in pkts) sentCounts[p.cmd] = (sentCounts[p.cmd] ?: 0) + 1
            return data
        }
        val spans = packetSpans(data)
        val keep = ArrayList<Int>()
        var frame = frameBytes
        var written = frameWritten
        var dropping = frameDropping
        var start = keep.size
        for ((i, p) in pkts.withIndex()) {
            if (frame == 0 && !dropping) {
                // A new frame starts with this packet.
                start = keep.size
                written = false
                val key = startsKeyframe(p.payload)
                frameKey = key
                if (resync) {
                    resyncBound()
                    if (!key) dropping = true
                }
            }
            frame += p.payload.size - VIDEO_HEADER
            if (!dropping && frame > limit) {
                if (written) {
                    // Bytes that went out can not be taken back: stop exactly as the first oversize frame did.
                    stop(data.size, frame, "A frame grew past $limit bytes after part of it was written")
                }
                while (keep.size > start) keep.removeAt(keep.size - 1) // nothing of this frame goes out
                dropping = true
                resync = true
                dropped(data.size, frame)
            }
            if (!dropping) keep.add(i)
            if (p.payload.size > VIDEO_LAST && p.payload[VIDEO_LAST] == 1.toByte()) {
                // The frame is complete.
                if (!dropping && resync) {
                    resync = false // this frame started with a keyframe and was sent whole
                    resyncSince = null
                }
                frame = 0
                written = false
                dropping = false
            }
        }
        val keptBytes =
            if (keep.isEmpty()) {
                ByteArray(0)
            } else {
                val out = ArrayList<Byte>(data.size)
                for (i in keep) {
                    val span = spans[i]
                    for (j in span[0] until span[1]) out.add(data[j])
                }
                val arr = ByteArray(out.size)
                for (j in out.indices) arr[j] = out[j]
                arr
            }
        for (i in keep) sentCounts[pkts[i].cmd] = (sentCounts[pkts[i].cmd] ?: 0) + 1
        frameBytes = frame
        frameDropping = dropping
        frameWritten = frame != 0 && !dropping && (written || keep.drop(start).isNotEmpty())
        return keptBytes
    }

    private fun resyncBound() {
        val since = resyncSince ?: return
        if (clock() - since < RESYNC_LIMIT_S) return
        stopped =
            "A frame larger than the goggles accept (over $limit bytes) reached the guard; it was not sent. " +
                "The stream stopped; lower the bitrate (--bridge-bitrate-mbps=16)"
        onEvent(
            "frame_guard",
            mapOf("wire_bytes" to resyncFrame.first, "frame_bytes" to resyncFrame.second, "limit" to limit, "dropped" to 1),
        )
        throw FrameTooLarge(stopped!!)
    }

    private fun dropped(wireBytes: Int, frameBytes: Int) {
        val now = clock()
        if (resyncSince == null) {
            resyncSince = now
            resyncFrame = wireBytes to frameBytes
        }
        drops.removeAll { now - it >= DROP_WINDOW_S }
        drops.add(now)
        onEvent(
            "frame_dropped",
            mapOf("wire_bytes" to wireBytes, "frame_bytes" to frameBytes, "limit" to limit, "dropped" to drops.size),
        )
        if (drops.size >= DROP_LIMIT) {
            stop(wireBytes, frameBytes, "${drops.size} frames over $limit bytes within ${DROP_WINDOW_S.toInt()} s")
        }
    }

    private fun stop(wireBytes: Int, frameBytes: Int, why: String) {
        stopped = "$why; they were not sent. The stream stopped; lower the bitrate (--bridge-bitrate-mbps=16)"
        onEvent(
            "frame_guard",
            mapOf(
                "wire_bytes" to wireBytes,
                "frame_bytes" to frameBytes,
                "limit" to limit,
                "dropped" to maxOf(1, drops.size),
            ),
        )
        throw FrameTooLarge(stopped!!)
    }

    companion object {
        /** Three drops within [DROP_WINDOW_S] stop the stream (bridge_goggles2.py DROP_LIMIT). */
        const val DROP_LIMIT = 3

        /** The window in which three drops stop the stream, in seconds (bridge_goggles2.py DROP_WINDOW_S). */
        const val DROP_WINDOW_S = 10.0

        /** A frame starting this many seconds or more after the drop, with no keyframe, stops the stream. */
        const val RESYNC_LIMIT_S = 3.0
    }
}
